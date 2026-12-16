package com.nook.chat.domain

enum class Role { USER, ASSISTANT }

data class Conversation(
    val id: Long,
    val title: String,
    val updatedAt: Long,
)

data class ChatMessage(
    val id: Long,
    val conversationId: Long,
    val role: Role,
    val text: String,
    val imagePath: String? = null,
    val createdAt: Long = 0L,
    val fromCache: Boolean = false,
    val firstTokenMs: Long? = null,
    val totalMs: Long? = null,
    val stoppedEarly: Boolean = false,
)

data class NewMessage(
    val conversationId: Long,
    val role: Role,
    val text: String,
    val imagePath: String? = null,
    val fromCache: Boolean = false,
    val firstTokenMs: Long? = null,
    val totalMs: Long? = null,
    val stoppedEarly: Boolean = false,
)

/** A single turn as the model sees it when a conversation is rebuilt. */
data class HistoryTurn(
    val role: Role,
    val text: String,
    val hadImage: Boolean = false,
) {
    /** Images from earlier turns are not re-encoded; the model gets a short marker instead. */
    fun asModelText(): String = if (hadImage) "[The user shared a photo]\n$text".trim() else text
}

fun ChatMessage.toHistoryTurn() = HistoryTurn(role, text, hadImage = imagePath != null)
