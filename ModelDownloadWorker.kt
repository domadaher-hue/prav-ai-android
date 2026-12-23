package com.prav.ai.offline

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.ExistingWorkPolicy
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
        const val UNIQUE_WORK = "prav_model_download"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"

        private const val KEY_URL = "model_url"
        private const val KEY_SHA256 = "model_sha256"
        private const val CHANNEL_ID = "prav_model_download"
        private const val NOTIFICATION_ID = 1001

        fun enqueue(
            context: Context,
            url: String,
            sha256: String
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val data = Data.Builder()
                .putString(KEY_URL, url)
                .putString(KEY_SHA256, sha256)
                .build()

            val request =
                OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                    .setConstraints(constraints)
                    .setInputData(data)
                    .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(
                    UNIQUE_WORK,
                    ExistingWorkPolicy.KEEP,
                    request
                )
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val modelUrl = inputData.getString(KEY_URL)
                ?: return@withContext Result.failure()

            val expectedHash = inputData.getString(KEY_SHA256) ?: ""

            val directory = File(applicationContext.filesDir, "models")
            if (!directory.exists()) directory.mkdirs()

            val partialFile = File(directory, "model.gguf.part")
            val finalFile = File(directory, "model.gguf")

            var downloaded = if (partialFile.exists()) {
                partialFile.length()
            } else {
                0L
            }

            val connection = URL(modelUrl)
                .openConnection() as HttpURLConnection

            connection.connectTimeout = 30000
            connection.readTimeout = 60000
            connection.requestMethod = "GET"

            if (downloaded > 0) {
                connection.setRequestProperty(
                    "Range",
                    "bytes=$downloaded-"
                )
            }

            connection.connect()

            val response = connection.responseCode

            if (response != HttpURLConnection.HTTP_OK &&
                response != HttpURLConnection.HTTP_PARTIAL
            ) {
                connection.disconnect()
                return@withContext Result.retry()
            }

            if (response == HttpURLConnection.HTTP_OK && downloaded > 0) {
                partialFile.delete()
                downloaded = 0L
            }

            val totalSize = if (response == HttpURLConnection.HTTP_PARTIAL) {
                val range = connection.getHeaderField("Content-Range")
                range?.substringAfter("/")?.toLongOrNull() ?: -1L
            } else {
                connection.contentLengthLong
            }

            setForeground(createForegroundInfo(0))

            val input = connection.inputStream
            val output = RandomAccessFile(partialFile, "rw")

            output.seek(downloaded)

            val buffer = ByteArray(64 * 1024)
            var count: Int
            var lastProgress = -1

            while (input.read(buffer).also { count = it } != -1) {
                if (isStopped) {
                    input.close()
                    output.close()
                    connection.disconnect()
                    return@withContext Result.retry()
                }

                output.write(buffer, 0, count)
                downloaded += count

                if (totalSize > 0) {
                    val percent =
                        ((downloaded * 100) / totalSize).toInt()
                            .coerceIn(0, 100)

                    if (percent != lastProgress) {
                        lastProgress = percent

                        setProgress(
                            Data.Builder()
                                .putInt(KEY_PROGRESS, percent)
                                .build()
                        )

                        setForeground(createForegroundInfo(percent))
                    }
                }
            }

            input.close()
            output.close()
            connection.disconnect()

            if (expectedHash.isNotBlank()) {
                val actualHash = calculateSha256(partialFile)

                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    partialFile.delete()

                    return@withContext Result.failure(
                        Data.Builder()
                            .putString(KEY_ERROR, "فشل التحقق من النموذج")
                            .build()
                    )
                }
            }

            if (!partialFile.renameTo(finalFile)) {
                return@withContext Result.failure(
                    Data.Builder()
                        .putString(KEY_ERROR, "تعذر حفظ النموذج")
                        .build()
                )
            }

            setProgress(
                Data.Builder()
                    .putInt(KEY_PROGRESS, 100)
                    .build()
            )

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

    private fun createForegroundInfo(percent: Int): ForegroundInfo {
        createNotificationChannel()

        val notification: Notification =
            NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setContentTitle("PRAV AI")
                .setContentText("تنزيل النموذج: $percent%")
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setOngoing(true)
                .setProgress(100, percent, false)
                .build()

        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager =
                applicationContext.getSystemService(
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
}
