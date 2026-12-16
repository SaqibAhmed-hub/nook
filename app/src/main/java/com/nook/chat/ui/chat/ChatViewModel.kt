package com.nook.chat.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nook.chat.a2ui.A2uiAction
import com.nook.chat.data.cache.CacheKeys
import com.nook.chat.data.cache.ResponseCache
import com.nook.chat.data.image.ImageStore
import com.nook.chat.data.repository.ChatRepository
import com.nook.chat.di.AppContainer
import com.nook.chat.domain.ChatMessage
import com.nook.chat.domain.Conversation
import com.nook.chat.domain.NewMessage
import com.nook.chat.domain.Role
import com.nook.chat.domain.TitleGenerator
import com.nook.chat.domain.toHistoryTurn
import com.nook.chat.llm.A2uiPolicy
import com.nook.chat.llm.EngineStatus
import com.nook.chat.llm.GenerationRequest
import com.nook.chat.llm.LlmEngine
import com.nook.chat.llm.SystemPrompt
import com.nook.chat.util.sha256
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StreamingReply(
    val text: String,
    val startedAt: Long,
    val firstTokenAt: Long? = null,
)

data class ChatUiState(
    val conversations: List<Conversation> = emptyList(),
    val activeConversationId: Long? = null,
    val messages: List<ChatMessage> = emptyList(),
    val streaming: StreamingReply? = null,
    val pendingImagePath: String? = null,
    val isImportingImage: Boolean = false,
    val engineStatus: EngineStatus = EngineStatus.Idle,
    val error: String? = null,
) {
    val isGenerating: Boolean get() = streaming != null
    val activeTitle: String? get() = conversations.firstOrNull { it.id == activeConversationId }?.title
}

private data class InputExtras(
    val pendingImagePath: String?,
    val importing: Boolean,
    val error: String?,
    val engineStatus: EngineStatus,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(
    private val repository: ChatRepository,
    private val engine: LlmEngine,
    private val cache: ResponseCache,
    private val imageStore: ImageStore,
    private val modelPath: String,
    private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val activeId = MutableStateFlow<Long?>(null)
    private val streaming = MutableStateFlow<StreamingReply?>(null)
    private val pendingImage = MutableStateFlow<String?>(null)
    private val importing = MutableStateFlow(false)
    private val error = MutableStateFlow<String?>(null)
    private var generationJob: Job? = null

    private val messages = activeId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observeMessages(id)
    }

    private val extras = combine(pendingImage, importing, error, engine.status) { image, busy, err, status ->
        InputExtras(image, busy, err, status)
    }

    val uiState: StateFlow<ChatUiState> = combine(
        repository.observeConversations(),
        activeId,
        messages,
        streaming,
        extras,
    ) { conversations, active, msgs, stream, x ->
        ChatUiState(
            conversations = conversations,
            activeConversationId = active,
            messages = msgs,
            streaming = stream,
            pendingImagePath = x.pendingImagePath,
            isImportingImage = x.importing,
            engineStatus = x.engineStatus,
            error = x.error,
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ChatUiState())

    init {
        viewModelScope.launch { engine.load(modelPath) }
    }

    fun send(text: String) {
        val prompt = text.trim()
        val imagePath = pendingImage.value
        if (streaming.value != null || importing.value) return
        if (prompt.isEmpty() && imagePath == null) return
        error.value = null

        generationJob = viewModelScope.launch {
            val conversationId = activeId.value
                ?: repository.createConversation(TitleGenerator.from(prompt, imagePath != null))
                    .also { activeId.value = it }
            val history = repository.getMessages(conversationId).map { it.toHistoryTurn() }
            repository.addMessage(NewMessage(conversationId, Role.USER, prompt, imagePath))
            pendingImage.value = null

            val imageBytes = imagePath?.let { imageStore.readForModel(it) }
            val cacheKey = CacheKeys.build(
                modelId = "${engine.modelId}:${SystemPrompt.VERSION}",
                prompt = prompt,
                imageHash = imageBytes?.let(::sha256),
                history = history,
            )

            // 1) Response cache: identical question in the same context answers instantly.
            cache.get(cacheKey)?.let { cached ->
                repository.addMessage(
                    NewMessage(conversationId, Role.ASSISTANT, cached, fromCache = true, totalMs = 0),
                )
                return@launch
            }

            // 2) Stream from the on-device model.
            val startedAt = clock()
            val reply = StringBuilder()
            var firstTokenAt: Long? = null
            streaming.value = StreamingReply("", startedAt)
            try {
                val modelPrompt = A2uiPolicy.decorate(prompt) // layout format only when a card helps
                engine.generate(GenerationRequest(conversationId, history, modelPrompt, imageBytes)).collect { chunk ->
                    if (firstTokenAt == null) firstTokenAt = clock()
                    reply.append(chunk)
                    streaming.value = StreamingReply(reply.toString(), startedAt, firstTokenAt)
                }
                val answer = reply.toString().trim()
                repository.addMessage(
                    NewMessage(
                        conversationId = conversationId,
                        role = Role.ASSISTANT,
                        text = answer,
                        firstTokenMs = firstTokenAt?.minus(startedAt),
                        totalMs = clock() - startedAt,
                    ),
                )
                if (answer.isNotEmpty()) cache.put(cacheKey, prompt, answer)
            } catch (e: CancellationException) {
                withContext(NonCancellable) { savePartial(conversationId, reply, startedAt, firstTokenAt) }
                throw e
            } catch (e: Exception) {
                savePartial(conversationId, reply, startedAt, firstTokenAt)
                error.value = e.message?.takeIf { it.isNotBlank() } ?: GENERIC_ERROR
            } finally {
                streaming.value = null
            }
        }
    }

    /** Partial replies are kept in history (marked as stopped) but never cached. */
    private suspend fun savePartial(conversationId: Long, reply: StringBuilder, startedAt: Long, firstTokenAt: Long?) {
        val partial = reply.toString().trim()
        if (partial.isEmpty()) return
        repository.addMessage(
            NewMessage(
                conversationId = conversationId,
                role = Role.ASSISTANT,
                text = partial,
                firstTokenMs = firstTokenAt?.minus(startedAt),
                totalMs = clock() - startedAt,
                stoppedEarly = true,
            ),
        )
    }

    fun stop() {
        val job = generationJob ?: return
        if (!job.isActive) return
        viewModelScope.launch { engine.stop() }
        job.cancel()
    }

    fun onA2uiAction(action: A2uiAction) = send(action.followUpPrompt)

    fun newChat() {
        stop()
        activeId.value = null
        error.value = null
    }

    fun selectConversation(id: Long) {
        if (id == activeId.value) return
        stop()
        activeId.value = id
        error.value = null
    }

    fun deleteConversation(id: Long) {
        if (id == activeId.value) {
            stop()
            activeId.value = null
        }
        viewModelScope.launch {
            val images = repository.deleteConversation(id)
            imageStore.delete(images)
        }
    }

    fun attachImage(uriString: String) {
        if (importing.value) return
        viewModelScope.launch {
            importing.value = true
            try {
                val previous = pendingImage.value
                pendingImage.value = imageStore.import(uriString)
                previous?.let { imageStore.delete(listOf(it)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error.value = IMAGE_ERROR
            } finally {
                importing.value = false
            }
        }
    }

    fun removePendingImage() {
        val path = pendingImage.value ?: return
        pendingImage.value = null
        viewModelScope.launch { imageStore.delete(listOf(path)) }
    }

    fun dismissError() {
        error.value = null
    }

    fun retryLoad() {
        viewModelScope.launch { engine.load(modelPath) }
    }

    companion object {
        const val GENERIC_ERROR = "The model couldn't answer."
        const val IMAGE_ERROR = "Couldn't open that photo."

        fun factory(container: AppContainer, modelPath: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ChatViewModel(
                    repository = container.chatRepository,
                    engine = container.llmEngine,
                    cache = container.responseCache,
                    imageStore = container.imageStore,
                    modelPath = modelPath,
                )
            }
        }
    }
}
