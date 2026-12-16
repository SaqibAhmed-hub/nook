package com.nook.chat.llm

import com.nook.chat.domain.HistoryTurn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

sealed interface EngineStatus {
    data object Idle : EngineStatus
    data object Loading : EngineStatus
    data class Ready(val backend: String) : EngineStatus
    data class Failed(val message: String) : EngineStatus
}

class GenerationRequest(
    /** Stable id of the chat. Lets the engine reuse the live session (and its KV cache). */
    val conversationId: Long,
    /** Everything said in this chat before [prompt]. */
    val history: List<HistoryTurn>,
    val prompt: String,
    val imageBytes: ByteArray? = null,
)

interface LlmEngine {
    val status: StateFlow<EngineStatus>
    val modelId: String

    /** Loads the weights. Safe to call repeatedly; a second call with the same path is a no-op. */
    suspend fun load(modelPath: String)

    /** Streams the reply in text chunks. Cancelling the collector stops generation. */
    fun generate(request: GenerationRequest): Flow<String>

    /** Asks the native runtime to stop the reply that is currently streaming. */
    suspend fun stop()
}
