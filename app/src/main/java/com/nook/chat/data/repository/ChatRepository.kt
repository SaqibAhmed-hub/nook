package com.nook.chat.data.repository

import com.nook.chat.data.local.ConversationDao
import com.nook.chat.data.local.ConversationEntity
import com.nook.chat.data.local.MessageDao
import com.nook.chat.data.local.MessageEntity
import com.nook.chat.domain.ChatMessage
import com.nook.chat.domain.Conversation
import com.nook.chat.domain.NewMessage
import com.nook.chat.domain.Role
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface ChatRepository {
    fun observeConversations(): Flow<List<Conversation>>
    fun observeMessages(conversationId: Long): Flow<List<ChatMessage>>
    suspend fun getMessages(conversationId: Long): List<ChatMessage>
    suspend fun createConversation(title: String): Long
    suspend fun addMessage(message: NewMessage): Long

    /** Deletes the conversation and returns the image files it referenced. */
    suspend fun deleteConversation(id: Long): List<String>
}

class RoomChatRepository(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao,
    private val clock: () -> Long = System::currentTimeMillis,
) : ChatRepository {

    override fun observeConversations(): Flow<List<Conversation>> =
        conversationDao.observeAll().map { list -> list.map { Conversation(it.id, it.title, it.updatedAt) } }

    override fun observeMessages(conversationId: Long): Flow<List<ChatMessage>> =
        messageDao.observe(conversationId).map { list -> list.map { it.toDomain() } }

    override suspend fun getMessages(conversationId: Long): List<ChatMessage> =
        messageDao.getAll(conversationId).map { it.toDomain() }

    override suspend fun createConversation(title: String): Long {
        val now = clock()
        return conversationDao.insert(ConversationEntity(title = title, createdAt = now, updatedAt = now))
    }

    override suspend fun addMessage(message: NewMessage): Long {
        val now = clock()
        val id = messageDao.insert(
            MessageEntity(
                conversationId = message.conversationId,
                role = message.role.name,
                text = message.text,
                imagePath = message.imagePath,
                createdAt = now,
                fromCache = message.fromCache,
                firstTokenMs = message.firstTokenMs,
                totalMs = message.totalMs,
                stoppedEarly = message.stoppedEarly,
            ),
        )
        conversationDao.touch(message.conversationId, now)
        return id
    }

    override suspend fun deleteConversation(id: Long): List<String> {
        val images = messageDao.imagePaths(id)
        conversationDao.delete(id) // messages cascade
        return images
    }

    private fun MessageEntity.toDomain() = ChatMessage(
        id = id,
        conversationId = conversationId,
        role = Role.valueOf(role),
        text = text,
        imagePath = imagePath,
        createdAt = createdAt,
        fromCache = fromCache,
        firstTokenMs = firstTokenMs,
        totalMs = totalMs,
        stoppedEarly = stoppedEarly,
    )
}
