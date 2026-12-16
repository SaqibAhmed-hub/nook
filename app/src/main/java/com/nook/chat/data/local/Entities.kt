package com.nook.chat.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = ConversationEntity::class,
            parentColumns = ["id"],
            childColumns = ["conversationId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("conversationId")],
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,
    val text: String,
    val imagePath: String?,
    val createdAt: Long,
    val fromCache: Boolean = false,
    val firstTokenMs: Long? = null,
    val totalMs: Long? = null,
    val stoppedEarly: Boolean = false,
)

/** Persistent answer cache. `cacheKey` is a SHA-256 of model, prompt, image and recent context. */
@Entity(tableName = "response_cache", indices = [Index("lastAccessAt")])
data class ResponseCacheEntity(
    @PrimaryKey val cacheKey: String,
    val prompt: String,
    val response: String,
    val createdAt: Long,
    val lastAccessAt: Long,
    val hitCount: Int = 0,
)
