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
            val request = androidx.work.OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build()
                )
                .setBackoffCriteria(
                    androidx.work.BackoffPolicy.EXPONENTIAL,
                    30,
                    java.util.concurrent.TimeUnit.SECONDS
                )
                .setInputData(
                    androidx.work.workDataOf(
                        "model_url" to modelUrl,
                        "model_sha256" to sha256
                    )
                )
                .build()

            androidx.work.WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_NAME,
                androidx.work.ExistingWorkPolicy.KEEP,
                request
            )
        }

        fun isModelValid(file: File, expectedHash: String): Boolean {
            if (!file.isFile || file.length() <= 0L) return false
            if (expectedHash.isBlank()) return true
            return runCatching {
                val digest = MessageDigest.getInstance("SHA-256")
                file.inputStream().buffered().use { input ->
                    val buffer = ByteArray(1024 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        digest.update(buffer, 0, count)
                    }
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                actual.equals(expectedHash, ignoreCase = true)
            }.getOrDefault(false)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val modelUrl = inputData.getString("model_url")
            ?: return@withContext Result.failure()
        val expectedHash = inputData.getString("model_sha256") ?: ""
        if (modelUrl.isBlank()) return@withContext Result.failure()

        val modelDir = File(applicationContext.filesDir, "models")
        if (!modelDir.exists() && !modelDir.mkdirs()) return@withContext Result.retry()

        val partFile = File(modelDir, "model.gguf.part")
        val finalFile = File(modelDir, "model.gguf")

        if (isModelValid(finalFile, expectedHash)) {
            setProgress(androidx.work.workDataOf("progress" to 100))
            return@withContext Result.success()
        }

        var connection: HttpURLConnection? = null
        try {
            createNotificationChannel()
            setForeground(createForegroundInfo(0))

            var downloaded = if (partFile.isFile) partFile.length() else 0L
            connection = (URL(modelUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30000
                readTimeout = 60000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("Accept-Encoding", "identity")
                setRequestProperty("User-Agent", "PRAV-AI-Android")
                if (downloaded > 0L) setRequestProperty("Range", "bytes=$downloaded-")
            }

            connection.connect()
            val code = connection.responseCode

            if (code == HttpURLConnection.HTTP_REQUESTED_RANGE_NOT_SATISFIABLE) {
                connection.disconnect()
                connection = null
                partFile.delete()
                return@withContext Result.retry()
            }
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                return@withContext Result.retry()
            }

            if (code == HttpURLConnection.HTTP_OK) {
                // The server ignored Range; restart cleanly rather than appending duplicate bytes.
                downloaded = 0L
                if (partFile.exists()) partFile.delete()
            } else {
                val contentRange = connection.getHeaderField("Content-Range") ?: ""
                val rangeStart = Regex("^bytes\\s+(\\d+)-", RegexOption.IGNORE_CASE)
                    .find(contentRange)?.groupValues?.getOrNull(1)?.toLongOrNull()
                if (rangeStart == null || rangeStart != downloaded) {
                    partFile.delete()
                    return@withContext Result.retry()
                }
            }

            val totalBytes = if (code == HttpURLConnection.HTTP_PARTIAL) {
                connection.getHeaderField("Content-Range")
                    ?.substringAfterLast("/")?.toLongOrNull() ?: -1L
            } else {
                connection.contentLengthLong
            }
            val expectedResponseBytes = connection.contentLengthLong
            var lastReportedPercent = -1

            connection.inputStream.use { input ->
                RandomAccessFile(partFile, "rw").use { output ->
                    output.seek(downloaded)
                    val buffer = ByteArray(256 * 1024)
                    var responseBytes = 0L
                    while (true) {
                        if (isStopped) return@withContext Result.retry()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        responseBytes += count

                        val percent = if (totalBytes > 0L) {
                            ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 99)
                        } else 0

                        if (percent != lastReportedPercent) {
                            lastReportedPercent = percent
                            setProgress(androidx.work.workDataOf("progress" to percent))
                            setForeground(createForegroundInfo(percent))
                        }
                    }
                    output.fd.sync()
                    if (expectedResponseBytes > 0L && responseBytes != expectedResponseBytes) {
                        return@withContext Result.retry()
                    }
                }
            }

            connection.disconnect()
            connection = null

            if (totalBytes > 0L && downloaded != totalBytes) return@withContext Result.retry()

            if (!isModelValid(partFile, expectedHash)) {
                // A complete but invalid file must never be passed to the native model loader.
                partFile.delete()
                return@withContext Result.retry()
            }

            if (finalFile.exists() && !finalFile.delete()) return@withContext Result.retry()
            if (!partFile.renameTo(finalFile)) return@withContext Result.retry()

            setProgress(androidx.work.workDataOf("progress" to 100))
            setForeground(createForegroundInfo(100))
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        } finally {
            connection?.disconnect()
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = applicationContext.getSystemService(
                Context.NOTIFICATION_SERVICE
            ) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "تنزيل نموذج PRAV AI",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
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
