package com.prav.ai.offline

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class ModelDownloadWorker(appContext: Context, params: WorkerParameters) :
    CoroutineWorker(appContext, params) {

    companion object {
        const val UNIQUE_WORK = "prav_model_download"
        const val KEY_PROGRESS = "progress"
        const val KEY_ERROR = "error"
        private const val CHANNEL = "prav_model_downloads"
        private const val NOTIFICATION_ID = 501
        private const val BUFFER_SIZE = 256 * 1024

        fun enqueue(context: Context, url: String, sha256: String) {
            val data = Data.Builder()
                .putString("url", url)
                .putString("sha256", sha256)
                .build()
            val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
                .setInputData(data)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK, ExistingWorkPolicy.KEEP, request)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val url = inputData.getString("url") ?: return@withContext failure("رابط النموذج غير موجود")
        val expectedHash = inputData.getString("sha256").orEmpty().lowercase()
        val dir = File(applicationContext.getExternalFilesDir(null), "models").apply { mkdirs() }
        val partial = File(dir, "prav-model.gguf.part")
        val target = File(dir, "prav-model.gguf")
        try {
            setForeground(createForegroundInfo(0, "بدء تنزيل نموذج PRAV AI"))
            var downloaded = partial.length()
            var total = -1L
            var finished = false

            while (!finished && !isStopped) {
                val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                    if (downloaded > 0) setRequestProperty("Range", "bytes=$downloaded-")
                }
                try {
                    connection.connect()
                    val code = connection.responseCode
                    if (downloaded > 0 && code == HttpURLConnection.HTTP_OK) {
                        // Server ignored Range: restart safely rather than corrupting the file.
                        partial.delete()
                        downloaded = 0
                    } else if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                        throw IllegalStateException("HTTP $code")
                    }
                    val contentRange = connection.getHeaderField("Content-Range")
                    total = if (contentRange != null && contentRange.contains("/")) {
                        contentRange.substringAfterLast("/").toLongOrNull() ?: -1L
                    } else {
                        val length = connection.getHeaderFieldLong("Content-Length", -1L)
                        if (length >= 0) downloaded + length else -1L
                    }
                    RandomAccessFile(partial, "rw").use { out ->
                        out.seek(downloaded)
                        connection.inputStream.use { input ->
                            val buffer = ByteArray(BUFFER_SIZE)
                            while (true) {
                                if (isStopped) return@withContext Result.retry()
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                downloaded += n
                                val pct = if (total > 0) ((downloaded * 100) / total).toInt().coerceIn(0, 99) else 0
                                setProgress(Data.Builder().putInt(KEY_PROGRESS, pct).build())
                                setForeground(createForegroundInfo(pct, "تنزيل نموذج PRAV AI: $pct%"))
                            }
                        }
                    }
                    finished = true
                } finally {
                    connection.disconnect()
                }
            }
            if (isStopped) return@withContext Result.retry()
            if (expectedHash.isNotBlank()) {
                val actual = sha256(partial)
                if (!actual.equals(expectedHash, true)) {
                    partial.delete()
                    return@withContext failure("فشل التحقق من سلامة النموذج")
                }
            }
            if (target.exists()) target.delete()
            if (!partial.renameTo(target)) return@withContext failure("تعذر حفظ ملف النموذج")
            setProgress(Data.Builder().putInt(KEY_PROGRESS, 100).build())
            updateNotification(100, "اكتمل تنزيل نموذج PRAV AI")
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    private fun failure(message: String) = Result.failure(
        Data.Builder().putString(KEY_ERROR, message).build()
    )

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(BUFFER_SIZE)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun createForegroundInfo(progress: Int, text: String): ForegroundInfo {
        ensureChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("PRAV AI")
            .setContentText(text)
            .setProgress(100, progress, progress == 0)
            .setOngoing(progress < 100)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= 29) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(progress: Int, text: String) {
        ensureChannel()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("PRAV AI")
            .setContentText(text)
            .setProgress(100, progress, false)
            .setOngoing(false)
            .build()
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "تنزيل نموذج PRAV AI", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }
}
