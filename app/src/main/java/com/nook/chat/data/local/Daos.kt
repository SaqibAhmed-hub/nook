package com.nook.chat.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :id")
    suspend fun get(id: Long): ConversationEntity?

    @Insert
    suspend fun insert(conversation: ConversationEntity): Long

    @Query("UPDATE conversations SET updatedAt = :timestamp WHERE id = :id")
    suspend fun touch(id: Long, timestamp: Long)

    @Query("DELETE FROM conversations WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    fun observe(conversationId: Long): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY createdAt ASC, id ASC")
    suspend fun getAll(conversationId: Long): List<MessageEntity>

    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("SELECT imagePath FROM messages WHERE conversationId = :conversationId AND imagePath IS NOT NULL")
    suspend fun imagePaths(conversationId: Long): List<String>
}

@Dao
interface ResponseCacheDao {
    @Query("SELECT * FROM response_cache WHERE cacheKey = :key")
    suspend fun get(key: String): ResponseCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: ResponseCacheEntity)

    @Query("UPDATE response_cache SET lastAccessAt = :timestamp, hitCount = hitCount + 1 WHERE cacheKey = :key")
    suspend fun markHit(key: String, timestamp: Long)

    @Query("DELETE FROM response_cache WHERE cacheKey = :key")
    suspend fun delete(key: String)

    @Query("DELETE FROM response_cache WHERE createdAt < :olderThan")
    suspend fun deleteOlderThan(olderThan: Long)

    /** Least-recently-used eviction: keep only the [keep] most recently accessed rows. */
    @Query(
        "DELETE FROM response_cache WHERE cacheKey NOT IN " +
            "(SELECT cacheKey FROM response_cache ORDER BY lastAccessAt DESC LIMIT :keep)",
    )
    suspend fun trimTo(keep: Int)

    @Query("SELECT COUNT(*) FROM response_cache")
    suspend fun count(): Int

    @Query("DELETE FROM response_cache")
    suspend fun clear()
}
