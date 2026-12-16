package com.nook.chat.data.cache

import com.nook.chat.domain.HistoryTurn
import com.nook.chat.domain.Role
import com.nook.chat.testing.FakeResponseCacheDao
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ResponseCacheTest {

    private var now = 1_000_000L
    private val dao = FakeResponseCacheDao()
    private fun cache(maxEntries: Int = 500, ttl: Long = 10_000L, memory: Int = 64) =
        RoomResponseCache(dao, clock = { now }, maxEntries = maxEntries, ttlMillis = ttl, memoryCapacity = memory)

    @Test
    fun normalizationIgnoresCaseSpacingAndTrailingPunctuation() {
        val a = CacheKeys.build("m", "What is AI?", null, emptyList())
        val b = CacheKeys.build("m", "  what   is ai ", null, emptyList())
        assertEquals(a, b)
    }

    @Test
    fun keyDependsOnModelImageAndRecentContext() {
        val base = CacheKeys.build("m", "why?", null, emptyList())
        assertNotEquals(base, CacheKeys.build("other-model", "why?", null, emptyList()))
        assertNotEquals(base, CacheKeys.build("m", "why?", "imagehash", emptyList()))
        val context = listOf(HistoryTurn(Role.USER, "Is the sky blue"), HistoryTurn(Role.ASSISTANT, "Yes"))
        assertNotEquals(base, CacheKeys.build("m", "why?", null, context))
    }

    @Test
    fun onlyTheLastExchangeCountsAsContext() {
        val older = listOf(HistoryTurn(Role.USER, "old"), HistoryTurn(Role.ASSISTANT, "old answer"))
        val recent = listOf(HistoryTurn(Role.USER, "Is the sky blue"), HistoryTurn(Role.ASSISTANT, "Yes"))
        assertEquals(
            CacheKeys.build("m", "why?", null, recent),
            CacheKeys.build("m", "why?", null, older + recent),
        )
    }

    @Test
    fun storesAndReturnsResponses() = runBlocking {
        val cache = cache()
        val key = CacheKeys.build("m", "hello", null, emptyList())
        assertNull(cache.get(key))
        cache.put(key, "hello", "Hi there")
        assertEquals("Hi there", cache.get(key))
        assertEquals(1, dao.rows.values.single().hitCount)
    }

    @Test
    fun survivesRestartThroughPersistentLayer() = runBlocking {
        val key = CacheKeys.build("m", "hello", null, emptyList())
        cache().put(key, "hello", "Hi there")
        assertEquals("Hi there", cache().get(key)) // new instance = empty memory LRU
    }

    @Test
    fun expiredEntriesAreDropped() = runBlocking {
        val cache = cache(ttl = 1_000L)
        val key = CacheKeys.build("m", "hello", null, emptyList())
        cache.put(key, "hello", "Hi")
        now += 1_001L
        assertNull(cache.get(key))
        assertEquals(0, dao.count())
    }

    @Test
    fun evictsLeastRecentlyUsedBeyondCapacity() = runBlocking {
        val cache = cache(maxEntries = 2, memory = 0)
        val k1 = CacheKeys.build("m", "one", null, emptyList())
        val k2 = CacheKeys.build("m", "two", null, emptyList())
        val k3 = CacheKeys.build("m", "three", null, emptyList())
        cache.put(k1, "one", "1"); now += 1
        cache.put(k2, "two", "2"); now += 1
        cache.get(k1); now += 1          // k1 is now more recent than k2
        cache.put(k3, "three", "3")

        assertEquals(2, dao.count())
        assertNull(cache.get(k2))
        assertEquals("1", cache.get(k1))
        assertEquals("3", cache.get(k3))
    }

    @Test
    fun blankResponsesAreNotCached() = runBlocking {
        val cache = cache()
        val key = CacheKeys.build("m", "x", null, emptyList())
        cache.put(key, "x", "   ")
        assertNull(cache.get(key))
    }

    @Test
    fun lruMapEvictsEldestAccess() {
        val map = LruMap<String, Int>(2)
        map["a"] = 1
        map["b"] = 2
        map["a"]            // touch a
        map["c"] = 3        // evicts b
        assertNull(map["b"])
        assertEquals(1, map["a"])
        assertEquals(2, map.size)
    }
}
