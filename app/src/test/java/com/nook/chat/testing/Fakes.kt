package com.nook.chat.testing

import com.nook.chat.data.image.ImageStore
import com.nook.chat.data.repository.ChatRepository
import com.nook.chat.domain.ChatMessage
import com.nook.chat.domain.Conversation
import com.nook.chat.domain.NewMessage
import com.nook.chat.llm.EngineStatus
import com.nook.chat.llm.GenerationRequest
import com.nook.chat.llm.LlmEngine
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

class FakeChatRepository : ChatRepository {
    private var nextConversationId = 1L
    private var nextMessageId = 1L
    private var clock = 0L
    private val conversations = MutableStateFlow<List<Conversation>>(emptyList())
    private val messages = MutableStateFlow<List<ChatMessage>>(emptyList())

    fun messagesOf(conversationId: Long) = messages.value.filter { it.conversationId == conversationId }

    override fun observeConversations(): Flow<List<Conversation>> =
        conversations.map { list -> list.sortedByDescending { it.updatedAt } }

    override fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        messages.map { all -> all.filter { it.conversationId == conversationId } }

    override suspend fun getMessages(conversationId: Long) = messagesOf(conversationId)

    override suspend fun createConversation(title: String): Long {
        val id = nextConversationId++
        conversations.value = conversations.value + Conversation(id, title, ++clock)
        return id
    }

    override suspend fun addMessage(message: NewMessage): Long {
        val id = nextMessageId++
        messages.value = messages.value + ChatMessage(
            id = id,
            conversationId = message.conversationId,
            role = message.role,
            text = message.text,
            imagePath = message.imagePath,
            createdAt = ++clock,
            fromCache = message.fromCache,
            firstTokenMs = message.firstTokenMs,
            totalMs = message.totalMs,
            stoppedEarly = message.stoppedEarly,
        )
        conversations.value = conversations.value.map {
            if (it.id == message.conversationId) it.copy(updatedAt = clock) else it
        }
        return id
    }

    override suspend fun deleteConversation(id: Long): List<String> {
        val images = messagesOf(id).mapNotNull { it.imagePath }
        conversations.value = conversations.value.filterNot { it.id == id }
        messages.value = messages.value.filterNot { it.conversationId == id }
        return images
    }
}

class FakeLlmEngine(var chunks: List<String> = listOf("Hello", " there")) : LlmEngine {
    override val status = MutableStateFlow<EngineStatus>(EngineStatus.Ready("CPU"))
    override val modelId = "fake-model"

    val requests = mutableListOf<GenerationRequest>()
    var loadedPath: String? = null
    var failWith: Throwable? = null
    /** When true, emits the first chunk and then waits until cancelled. */
    var hangAfterFirstChunk = false
    var stopCalls = 0

    override suspend fun load(modelPath: String) {
        loadedPath = modelPath
    }

    override fun generate(request: GenerationRequest): Flow<String> = flow {
        requests += request
        failWith?.let { throw it }
        chunks.forEachIndexed { index, chunk ->
            emit(chunk)
            if (hangAfterFirstChunk && index == 0) awaitCancellation()
        }
    }

    override suspend fun stop() {
        stopCalls++
    }
}

class FakeImageStore : ImageStore {
    val deleted = mutableListOf<String>()
    var failImport = false

    override suspend fun import(uriString: String): String {
        if (failImport) error("cannot read")
        return "/images/${uriString.substringAfterLast('/')}.jpg"
    }

    override suspend fun readForModel(path: String) = path.toByteArray()

    override suspend fun delete(paths: List<String>) {
        deleted += paths
    }
}
