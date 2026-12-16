package com.nook.chat.llm

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.SamplerConfig
import com.nook.chat.a2ui.ResponseParser
import com.nook.chat.domain.Role
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [LlmEngine] backed by Google AI Edge LiteRT-LM.
 *
 * Latency work done here:
 * 1. **Warm engine.** Weights load once at app start ([load]) with `cacheDir`
 *    set, which LiteRT-LM uses to speed up every later load.
 * 2. **GPU first.** GPU decode and GPU vision encoding, falling back to CPU decode
 *    (vision stays on the GPU, which Gemma 3n requires) and finally text-only.
 * 3. **Session reuse.** The live [Conversation] keeps its KV cache. When the next
 *    message continues the same chat, only the new turn is prefilled instead
 *    of replaying the whole transcript.
 * 4. **Pre-created session.** A fresh conversation (system prompt included) is
 *    created right after loading, so a new chat's first message skips that setup.
 * 5. **Bounded rebuilds.** When a chat must be rebuilt, history is trimmed to
 *    [EngineTuning.historyCharBudget].
 *
 * All native calls run on one dedicated thread, as LiteRT-LM requires.
 */
class LiteRtLlmEngine(
    private val context: Context,
    override val modelId: String,
    private val tuning: EngineTuning = EngineTuning(),
) : LlmEngine {

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "litert-lm").apply { priority = Thread.NORM_PRIORITY + 2 }
    }.asCoroutineDispatcher()

    private val mutex = Mutex()
    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Idle)
    override val status: StateFlow<EngineStatus> = _status.asStateFlow()

    private var engine: Engine? = null
    private var loadedPath: String? = null
    private var backendName: String = "CPU"
    private var visionEnabled: Boolean = false

    private var conversation: Conversation? = null
    /** Which chat the live [conversation] belongs to and how many turns it has seen. */
    private var session: SessionState? = null

    private data class SessionState(val conversationId: Long, val syncedTurns: Int)

    override suspend fun load(modelPath: String) = withContext(dispatcher) {
        mutex.withLock {
            if (engine != null && loadedPath == modelPath) return@withLock
            releaseLocked()
            _status.value = EngineStatus.Loading
            val ladder = if (tuning.preferGpu) BackendChoice.ALL else BackendChoice.CPU_ONLY
            val error = loadFirstWorkingLocked(modelPath, ladder)
            _status.value = if (engine != null) EngineStatus.Ready(backendName) else
                EngineStatus.Failed(error?.message ?: "Could not load the model file.")
        }
    }

    override fun generate(request: GenerationRequest): Flow<String> = flow {
        mutex.withLock {
            var emitted = false
            try {
                streamLocked(request) { emitted = true }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Some devices initialise the GPU backend fine and then fail on the
                // first decode (e.g. missing OpenCL). Fall back to CPU once.
                if (!emitted && backendName == "GPU") {
                    Log.w(TAG, "GPU generation failed, retrying on CPU", e)
                    switchToCpuLocked()
                    streamLocked(request) {}
                } else {
                    throw e
                }
            }
        }
    }.flowOn(dispatcher)

    override suspend fun stop() = withContext(dispatcher) {
        runCatching { conversation?.cancelProcess() }
        Unit
    }

    // --- internals (call only on [dispatcher] while holding [mutex]) ---

    private suspend fun FlowCollector<String>.streamLocked(
        request: GenerationRequest,
        onFirstChunk: () -> Unit,
    ) {
        check(request.imageBytes == null || visionEnabled) {
            "Photos need GPU support for the vision model, which this phone doesn't provide."
        }
        val conv = ensureConversationLocked(request)
        val parts = buildList {
            request.imageBytes?.let { add(Content.ImageBytes(it)) }
            add(Content.Text(request.prompt.ifBlank { "Describe this photo." }))
        }
        var completed = false
        try {
            conv.sendMessageAsync(Contents.of(*parts.toTypedArray())).collect { message ->
                val chunk = message.toString()
                if (chunk.isNotEmpty()) {
                    onFirstChunk()
                    emit(chunk)
                }
            }
            completed = true
            session = SessionState(request.conversationId, request.history.size + 2)
        } finally {
            if (!completed) {
                // Stopped, failed or cancelled mid-reply: the native session now holds
                // a partial turn, so force a clean rebuild on the next message.
                runCatching { conv.cancelProcess() }
                session = null
            }
        }
    }

    private fun ensureConversationLocked(request: GenerationRequest): Conversation {
        val current = conversation
        val state = session
        if (current != null && state != null) {
            if (state.conversationId == request.conversationId && state.syncedTurns == request.history.size) {
                return current // fast path: same chat, KV cache still valid
            }
            if (state.conversationId == PREWARMED && request.history.isEmpty()) {
                session = state.copy(conversationId = request.conversationId)
                return current // adopt the pre-created session for a new chat
            }
        }
        closeConversationLocked()
        val e = checkNotNull(engine) { "The model is not loaded yet." }
        val replay = HistoryTrimmer.trim(request.history, tuning.historyCharBudget).map { turn ->
            if (turn.role == Role.USER) {
                Message.user(turn.asModelText())
            } else {
                // Replay answers without their cards so the model doesn't learn to repeat them.
                Message.model(ResponseParser.plainText(turn.text).ifBlank { "[Showed a card]" })
            }
        }
        val created = e.createConversation(conversationConfig(replay))
        conversation = created
        session = SessionState(request.conversationId, request.history.size)
        return created
    }

    private fun conversationConfig(initialMessages: List<Message>) = ConversationConfig(
        systemInstruction = Contents.of(SystemPrompt.TEXT),
        initialMessages = initialMessages,
        samplerConfig = SamplerConfig(topK = tuning.topK, topP = tuning.topP, temperature = tuning.temperature),
    )

    private fun prewarmLocked() {
        val e = engine ?: return
        runCatching {
            conversation = e.createConversation(conversationConfig(emptyList()))
            session = SessionState(PREWARMED, 0)
        }.onFailure { Log.w(TAG, "Prewarm failed", it) }
    }

    /**
     * Gemma 3n's vision encoder only runs on the GPU, so the ladder keeps vision
     * on the GPU for as long as possible:
     * 1. GPU text + GPU vision  2. CPU text + GPU vision  3. CPU text, no photos.
     */
    private enum class BackendChoice(val gpuText: Boolean, val vision: Boolean) {
        GPU_FULL(gpuText = true, vision = true),
        CPU_WITH_GPU_VISION(gpuText = false, vision = true),
        CPU_TEXT_ONLY(gpuText = false, vision = false);

        companion object {
            val ALL = listOf(GPU_FULL, CPU_WITH_GPU_VISION, CPU_TEXT_ONLY)
            val CPU_ONLY = listOf(CPU_WITH_GPU_VISION, CPU_TEXT_ONLY)
        }
    }

    /** Tries each choice in order; returns the last error if none worked. */
    private fun loadFirstWorkingLocked(path: String, ladder: List<BackendChoice>): Throwable? {
        var lastError: Throwable? = null
        for (choice in ladder) {
            val created = runCatching { createEngine(path, choice) }
            created.onFailure {
                Log.w(TAG, "Backend $choice failed", it)
                lastError = it
            }
            val e = created.getOrNull() ?: continue
            engine = e
            loadedPath = path
            backendName = if (choice.gpuText) "GPU" else "CPU"
            visionEnabled = choice.vision
            prewarmLocked()
            return null
        }
        return lastError
    }

    private fun createEngine(path: String, choice: BackendChoice): Engine {
        val config = EngineConfig(
            modelPath = path,
            backend = if (choice.gpuText) Backend.GPU() else Backend.CPU(),
            visionBackend = if (choice.vision) Backend.GPU() else null,
            maxNumTokens = tuning.maxNumTokens,
            cacheDir = context.cacheDir.path,
        )
        // Never close an engine whose initialize() threw; just drop it.
        return Engine(config).also { it.initialize() }
    }

    private fun switchToCpuLocked() {
        val path = checkNotNull(loadedPath)
        releaseLocked()
        _status.value = EngineStatus.Loading
        val error = loadFirstWorkingLocked(path, BackendChoice.CPU_ONLY)
        _status.value = if (engine != null) EngineStatus.Ready(backendName) else
            EngineStatus.Failed(error?.message ?: "Could not load the model on the CPU.")
        if (engine == null) throw IllegalStateException(error?.message ?: "Could not load the model on the CPU.", error)
    }

    private fun closeConversationLocked() {
        conversation?.let { conv ->
            runCatching { conv.cancelProcess() }
            runCatching { conv.close() }
        }
        conversation = null
        session = null
    }

    private fun releaseLocked() {
        closeConversationLocked()
        engine?.let { runCatching { it.close() } }
        engine = null
        loadedPath = null
    }

    private companion object {
        const val TAG = "LiteRtLlmEngine"
        const val PREWARMED = -1L
    }
}
