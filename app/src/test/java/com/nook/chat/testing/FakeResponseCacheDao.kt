package com.nook.chat.testing

import com.nook.chat.data.local.ResponseCacheDao
import com.nook.chat.data.local.ResponseCacheEntity

/** In-memory stand-in for the Room DAO with the same eviction semantics. */
class FakeResponseCacheDao : ResponseCacheDao {
    val rows = LinkedHashMap<String, ResponseCacheEntity>()

    override suspend fun get(key: String) = rows[key]
    override suspend fun upsert(entry: ResponseCacheEntity) { rows[entry.cacheKey] = entry }
    override suspend fun markHit(key: String, timestamp: Long) {
        rows[key]?.let { rows[key] = it.copy(lastAccessAt = timestamp, hitCount = it.hitCount + 1) }
    }
    override suspend fun delete(key: String) { rows.remove(key) }
    override suspend fun deleteOlderThan(olderThan: Long) { rows.values.removeAll { it.createdAt < olderThan } }
    override suspend fun trimTo(keep: Int) {
        val keepKeys = rows.values.sortedByDescending { it.lastAccessAt }.take(keep).map { it.cacheKey }.toSet()
        rows.keys.retainAll(keepKeys)
    }
    override suspend fun count() = rows.size
    override suspend fun clear() = rows.clear()
}
