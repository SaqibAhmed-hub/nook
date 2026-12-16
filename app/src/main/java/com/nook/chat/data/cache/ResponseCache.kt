package com.nook.chat.data.cache

import com.nook.chat.data.local.ResponseCacheDao
import com.nook.chat.data.local.ResponseCacheEntity
import com.nook.chat.domain.HistoryTurn
import com.nook.chat.util.sha256
import java.util.concurrent.TimeUnit

@JvmInline
value class CacheKey(val value: String)

interface ResponseCache {
    suspend fun get(key: CacheKey): String?
    suspend fun put(key: CacheKey, prompt: String, response: String)
    suspend fun clear()
}

object CacheKeys {
    private val whitespace = Regex("\\s+")

    /** Case, spacing and trailing punctuation don't change the question. */
    fun normalize(prompt: String): String =
        prompt.trim().lowercase().replace(whitespace, " ").trimEnd('?', '!', '.', ' ')

    /**
     * The key covers the model, the normalized prompt, the image (if any) and the
     * last exchange of the conversation. A first question hits across chats; a
     * follow-up only hits when it follows the same previous exchange.
     */
    fun build(
        modelId: String,
        prompt: String,
        imageHash: String?,
        history: List<HistoryTurn>,
        contextTurns: Int = 2,
    ): CacheKey {
        val context = history.takeLast(contextTurns)
            .joinToString("\u0001") { "${it.role}:${normalize(it.text)}:${it.hadImage}" }
        val raw = listOf(modelId, normalize(prompt), imageHash.orEmpty(), context).joinToString("\u0000")
        return CacheKey(sha256(raw))
    }
}

/**
 * Two-level cache: a small in-memory LRU for the current session in front of a
 * Room table that survives restarts. Entries expire after [ttlMillis] and the
 * table is trimmed to [maxEntries] by last access.
 */
class RoomResponseCache(
    private val dao: ResponseCacheDao,
    private val clock: () -> Long = System::currentTimeMillis,
    private val maxEntries: Int = 500,
    private val ttlMillis: Long = TimeUnit.DAYS.toMillis(30),
    memoryCapacity: Int = 64,
) : ResponseCache {

    private data class MemoryEntry(val response: String, val createdAt: Long)

    private val memory = LruMap<String, MemoryEntry>(memoryCapacity)

    override suspend fun get(key: CacheKey): String? {
        val now = clock()
        memory[key.value]?.let { entry ->
            if (now - entry.createdAt <= ttlMillis) {
                dao.markHit(key.value, now)
                return entry.response
            }
            memory.remove(key.value)
        }
        val row = dao.get(key.value) ?: return null
        if (now - row.createdAt > ttlMillis) {
            dao.delete(key.value)
            return null
        }
        dao.markHit(key.value, now)
        memory[key.value] = MemoryEntry(row.response, row.createdAt)
        return row.response
    }

    override suspend fun put(key: CacheKey, prompt: String, response: String) {
        if (response.isBlank()) return
        val now = clock()
        dao.upsert(
            ResponseCacheEntity(
                cacheKey = key.value,
                prompt = prompt,
                response = response,
                createdAt = now,
                lastAccessAt = now,
            ),
        )
        memory[key.value] = MemoryEntry(response, now)
        dao.deleteOlderThan(now - ttlMillis)
        dao.trimTo(maxEntries)
    }

    override suspend fun clear() {
        memory.clear()
        dao.clear()
    }
}

/** Thread-safe access-ordered LRU map. */
class LruMap<K, V>(private val capacity: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > capacity
    }

    @Synchronized operator fun get(key: K): V? = map[key]
    @Synchronized operator fun set(key: K, value: V) { map[key] = value }
    @Synchronized fun remove(key: K): V? = map.remove(key)
    @Synchronized fun clear() = map.clear()
    @get:Synchronized val size: Int get() = map.size
}
