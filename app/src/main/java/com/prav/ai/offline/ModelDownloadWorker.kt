package com.prav.ai.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class ModelDownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    companion object {
        private const val CHANNEL_ID = "prav_model_download"
        private const val NOTIFICATION_ID = 1001
        private const val WORK_NAME = "prav_model_download"

        fun enqueue(context: Context, modelUrl: String, sha256: String) {
            val request =
                androidx.work.OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                    .setConstraints(
                        Constraints.Builder()
                            .setRequiredNetworkType(NetworkType.CONNECTED)
                            .build()
                    )
                    .setInputData(
                        androidx.work.workDataOf(
                            "model_url" to modelUrl,
                            "model_sha256" to sha256
                        )
                    )
                    .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                androidx.work.ExistingWorkPolicy.KEEP,
                request
            )
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelUrl = inputData.getString("model_url")
            ?: return@withContext Result.failure()

        val expectedHash = inputData.getString("model_sha256") ?: ""

        if (modelUrl.isBlank()) return@withContext Result.failure()

        try {
            createNotificationChannel()
            setForeground(createForegroundInfo(0))

            val modelDir = File(applicationContext.filesDir, "models")
            if (!modelDir.exists()) modelDir.mkdirs()

            val partFile = File(modelDir, "model.gguf.part")
            val finalFile = File(modelDir, "model.gguf")

            var downloaded = if (partFile.exists()) partFile.length() else 0L
            var lastReportedPercent = -1

            val connection =
                (URL(modelUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 30000
                    requestMethod = "GET"

                    if (downloaded > 0) {
                        setRequestProperty("Range", "bytes=$downloaded-")
                    }
                }

            connection.connect()

            val code = connection.responseCode

            if (code !in 200..299) {
                connection.disconnect()
                return@withContext Result.retry()
            }

            if (downloaded > 0 && code == 200) {
                partFile.delete()
                downloaded = 0
            }

            val totalBytes = if (code == 206) {
                val range = connection.getHeaderField("Content-Range")
                range?.substringAfterLast("/")?.toLongOrNull() ?: -1L
            } else {
                connection.contentLengthLong
            }

            connection.inputStream.use { input ->
                RandomAccessFile(partFile, "rw").use { output ->
                    output.seek(downloaded)

                    val buffer = ByteArray(64 * 1024)
                    var count: Int

                    while (input.read(buffer).also { count = it } != -1) {
                        if (isStopped) {
                            connection.disconnect()
                            return@withContext Result.retry()
                        }

                        output.write(buffer, 0, count)
                        downloaded += count

                        val percent = if (totalBytes > 0) {
                            ((downloaded * 100) / totalBytes)
                                .toInt().coerceIn(0, 100)
                        } else {
                            0
                        }

                        if (percent != lastReportedPercent) {
                            lastReportedPercent = percent
                            setProgress(androidx.work.workDataOf("progress" to percent))
                            setForeground(createForegroundInfo(percent))
                        }
                    }
                }
            }

            connection.disconnect()

            if (expectedHash.isNotBlank()) {
                val actualHash = calculateSha256(partFile)

                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    partFile.delete()
                    return@withContext Result.failure()
                }
            }

            if (finalFile.exists()) finalFile.delete()

            if (!partFile.renameTo(finalFile)) {
                return@withContext Result.retry()
            }

            setForeground(createForegroundInfo(100))
            Result.success()

        } catch (e: Exception) {
            Result.retry()
        }
    }

    private fun calculateSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")

        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var count: Int

            while (input.read(buffer).also { count = it } != -1) {
                digest.update(buffer, 0, count)
            }
        }

        return digest.digest().joinToString("") {
            "%02x".format(it)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager

            val channel = NotificationChannel(
                CHANNEL_ID,
                "تنزيل نموذج PRAV AI",
                NotificationManager.IMPORTANCE_LOW
            )

            manager.createNotificationChannel(channel)
        }
    }

    private fun createForegroundInfo(progress: Int): ForegroundInfo {
        val notification: Notification =
            NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setContentTitle("PRAV AI")
                .setContentText("تنزيل النموذج: $progress%")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(progress < 100)
                .setProgress(100, progress, false)
                .build()

        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }
}
