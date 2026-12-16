package com.nook.chat.model

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

sealed interface ModelState {
    data object Missing : ModelState
    data object Queued : ModelState
    data class Downloading(val downloadedBytes: Long, val totalBytes: Long) : ModelState {
        val fraction: Float get() = if (totalBytes > 0) (downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    }
    data class Failed(val message: String) : ModelState
    data class Ready(val path: String) : ModelState
}

class ModelManager(private val context: Context, val spec: ModelSpec) {

    private val workManager get() = WorkManager.getInstance(context)

    val modelDir: File get() = File(context.filesDir, MODEL_DIR).apply { mkdirs() }
    val modelFile: File get() = File(modelDir, spec.fileName)
    private val partialFile: File get() = File(modelDir, spec.fileName + ".part")

    /** The worker renames `.part` to the final name only after a complete download. */
    fun isModelReady(): Boolean = modelFile.isFile && modelFile.length() > 0

    fun initialState(): ModelState = if (isModelReady()) ModelState.Ready(modelFile.absolutePath) else ModelState.Missing

    val state: Flow<ModelState> = workManager.getWorkInfosForUniqueWorkFlow(WORK_NAME).map { infos ->
        if (isModelReady()) return@map ModelState.Ready(modelFile.absolutePath)
        val info = infos.firstOrNull() ?: return@map ModelState.Missing
        when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> ModelState.Queued
            WorkInfo.State.RUNNING -> ModelState.Downloading(
                downloadedBytes = info.progress.getLong(KEY_DOWNLOADED, partialFile.length()),
                totalBytes = info.progress.getLong(KEY_TOTAL, spec.approxSizeBytes),
            )
            WorkInfo.State.SUCCEEDED ->
                if (isModelReady()) ModelState.Ready(modelFile.absolutePath)
                else ModelState.Failed(context.getString(com.nook.chat.R.string.download_error_missing))
            WorkInfo.State.FAILED -> ModelState.Failed(
                info.outputData.getString(KEY_ERROR) ?: context.getString(com.nook.chat.R.string.download_error_io),
            )
            WorkInfo.State.CANCELLED -> ModelState.Missing
        }
    }

    /** Bytes still needed on disk (resumed downloads only need the remainder) plus headroom. */
    fun requiredFreeBytes(): Long = (spec.approxSizeBytes - partialFile.length()).coerceAtLeast(0) + HEADROOM_BYTES

    fun freeBytes(): Long = modelDir.usableSpace

    fun hasEnoughSpace(): Boolean = freeBytes() >= requiredFreeBytes()

    fun startDownload(hfToken: String?) {
        val input = Data.Builder()
            .putString(KEY_URL, spec.url)
            .putString(KEY_FILE, spec.fileName)
            .putLong(KEY_EXPECTED, spec.approxSizeBytes)
            .apply { if (!hfToken.isNullOrBlank()) putString(KEY_TOKEN, hfToken.trim()) }
            .build()
        val request = OneTimeWorkRequestBuilder<ModelDownloadWorker>()
            .setInputData(input)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresStorageNotLow(true)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        workManager.enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelDownload() {
        workManager.cancelUniqueWork(WORK_NAME)
    }

    companion object {
        const val WORK_NAME = "model-download"
        const val MODEL_DIR = "models"
        const val KEY_URL = "url"
        const val KEY_FILE = "file"
        const val KEY_TOKEN = "token"
        const val KEY_EXPECTED = "expected"
        const val KEY_DOWNLOADED = "downloaded"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        private const val HEADROOM_BYTES = 300L * 1024 * 1024
    }
}
