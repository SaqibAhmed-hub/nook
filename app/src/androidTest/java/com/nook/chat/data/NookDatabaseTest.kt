package com.nook.chat.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nook.chat.data.cache.CacheKeys
import com.nook.chat.data.cache.RoomResponseCache
import com.nook.chat.data.local.NookDatabase
import com.nook.chat.data.local.ResponseCacheEntity
import com.nook.chat.data.repository.RoomChatRepository
import com.nook.chat.domain.NewMessage
import com.nook.chat.domain.Role
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NookDatabaseTest {

    private lateinit var db: NookDatabase
    private var now = 1_000L
    private lateinit var repository: RoomChatRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, NookDatabase::class.java).allowMainThreadQueries().build()
        repository = RoomChatRepository(db.conversationDao(), db.messageDao(), clock = { now++ })
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun messagesAreStoredInOrderAndConversationMovesToTop() = runTest {
        val older = repository.createConversation("Older")
        val newer = repository.createConversation("Newer")
        repository.addMessage(NewMessage(older, Role.USER, "hi"))
        repository.addMessage(NewMessage(older, Role.ASSISTANT, "hello", fromCache = true))

        val conversations = repository.observeConversations().first()
        assertEquals(listOf(older, newer), conversations.map { it.id })

        val messages = repository.getMessages(older)
        assertEquals(listOf("hi", "hello"), messages.map { it.text })
        assertTrue(messages[1].fromCache)
    }

    @Test
    fun deletingConversationCascadesToMessagesAndReturnsImages() = runTest {
        val id = repository.createConversation("Photos")
        repository.addMessage(NewMessage(id, Role.USER, "look", imagePath = "/img/a.jpg"))
        repository.addMessage(NewMessage(id, Role.ASSISTANT, "nice"))

        val images = repository.deleteConversation(id)

        assertEquals(listOf("/img/a.jpg"), images)
        assertTrue(repository.getMessages(id).isEmpty())
        assertTrue(repository.observeConversations().first().isEmpty())
    }

    @Test
    fun cacheTrimKeepsMostRecentlyUsedRows() = runTest {
        val dao = db.responseCacheDao()
        listOf("a" to 1L, "b" to 3L, "c" to 2L).forEach { (key, access) ->
            dao.upsert(ResponseCacheEntity(key, key, "r-$key", createdAt = 0, lastAccessAt = access))
        }

        dao.trimTo(2)

        assertEquals(2, dao.count())
        assertNull(dao.get("a"))
    }

    @Test
    fun responseCacheRoundTripsThroughRoom() = runTest {
        val cache = RoomResponseCache(db.responseCacheDao(), clock = { now })
        val key = CacheKeys.build("m", "Capital of France?", null, emptyList())
        cache.put(key, "Capital of France?", "Paris.")

        val fresh = RoomResponseCache(db.responseCacheDao(), clock = { now })
        assertEquals("Paris.", fresh.get(key))
    }
}
