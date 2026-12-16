package com.nook.chat.model

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nook.chat.R
import com.nook.chat.model.ModelManager.Companion.KEY_DOWNLOADED
import com.nook.chat.model.ModelManager.Companion.KEY_ERROR
import com.nook.chat.model.ModelManager.Companion.KEY_EXPECTED
import com.nook.chat.model.ModelManager.Companion.KEY_FILE
import com.nook.chat.model.ModelManager.Companion.KEY_TOKEN
import com.nook.chat.model.ModelManager.Companion.KEY_TOTAL
import com.nook.chat.model.ModelManager.Companion.KEY_URL
import com.nook.chat.model.ModelManager.Companion.MODEL_DIR
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Downloads the model as a foreground job. Writes to `<name>.part` and resumes
 * with an HTTP Range request after network drops or process death; the file is
 * renamed to its final name only when every byte has arrived.
 */
class ModelDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) { download() }

    private suspend fun download(): Result {
        val url = inputData.getString(KEY_URL) ?: return failure(R.string.download_error_io)
        val fileName = inputData.getString(KEY_FILE) ?: return failure(R.string.download_error_io)
        val token = inputData.getString(KEY_TOKEN)
        val expected = inputData.getLong(KEY_EXPECTED, -1L)

        val dir = File(applicationContext.filesDir, MODEL_DIR).apply { mkdirs() }
        val target = File(dir, fileName)
        val part = File(dir, "$fileName.part")
        if (target.isFile && target.length() > 0) return Result.success()

        runCatching { setForeground(foregroundInfo(part.length(), expected)) }

        val alreadyHave = if (part.exists()) part.length() else 0L
        val request = Request.Builder().url(url).apply {
            if (!token.isNullOrBlank()) header("Authorization", "Bearer $token")
            if (alreadyHave > 0) header("Range", "bytes=$alreadyHave-")
        }.build()

        return try {
            client.newCall(request).execute().use { response ->
                when {
                    response.code == 401 || response.code == 403 -> return failure(R.string.download_error_access)
                    response.code == 416 && alreadyHave > 0 -> {
                        // Server says there is nothing left to send: the partial file is complete.
                        return finish(part, target)
                    }
                    !response.isSuccessful -> {
                        return if (response.code >= 500 && runAttemptCount < MAX_ATTEMPTS) Result.retry()
                        else failure(applicationContext.getString(R.string.download_error_http, response.code))
                    }
                }
                val append = response.code == 206
                val body = response.body ?: return failure(R.string.download_error_io)
                val length = body.contentLength()
                val total = when {
                    length > 0 && append -> alreadyHave + length
                    length > 0 -> length
                    else -> expected
                }
                var downloaded = if (append) alreadyHave else 0L
                var lastUpdate = 0L
                FileOutputStream(part, append).use { out ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive() // keeps .part for resume on cancel
                            val read = input.read(buffer)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            downloaded += read
                            val now = SystemClock.elapsedRealtime()
                            if (now - lastUpdate >= PROGRESS_INTERVAL_MS) {
                                lastUpdate = now
                                setProgress(workDataOf(KEY_DOWNLOADED to downloaded, KEY_TOTAL to total))
                                runCatching { setForeground(foregroundInfo(downloaded, total)) }
                            }
                        }
                    }
                }
                if (total > 0 && downloaded < total) {
                    return if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else failure(R.string.download_error_io)
                }
                finish(part, target)
            }
        } catch (e: IOException) {
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else failure(R.string.download_error_io)
        }
    }

    private fun finish(part: File, target: File): Result =
        if (part.renameTo(target)) Result.success() else failure(R.string.download_error_storage)

    private fun failure(messageRes: Int): Result = failure(applicationContext.getString(messageRes))

    private fun failure(message: String): Result = Result.failure(Data.Builder().putString(KEY_ERROR, message).build())

    private fun foregroundInfo(downloaded: Long, total: Long): ForegroundInfo {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    applicationContext.getString(R.string.notification_channel_downloads),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            )
        }
        val percent = if (total > 0) ((downloaded * 100) / total).toInt() else 0
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(applicationContext.getString(R.string.notification_download_title))
            .setProgress(100, percent, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private companion object {
        const val CHANNEL_ID = "model_download"
        const val NOTIFICATION_ID = 42
        const val BUFFER_SIZE = 256 * 1024
        const val PROGRESS_INTERVAL_MS = 750L
        const val MAX_ATTEMPTS = 5
    }
}
