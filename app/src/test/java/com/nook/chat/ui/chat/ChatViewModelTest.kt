package com.nook.chat.ui.chat

import com.nook.chat.a2ui.A2uiAction
import com.nook.chat.data.cache.RoomResponseCache
import com.nook.chat.domain.Role
import com.nook.chat.testing.FakeChatRepository
import com.nook.chat.testing.FakeImageStore
import com.nook.chat.testing.FakeLlmEngine
import com.nook.chat.testing.FakeResponseCacheDao
import com.nook.chat.testing.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModelTest {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val repository = FakeChatRepository()
    private val engine = FakeLlmEngine()
    private val cacheDao = FakeResponseCacheDao()
    private val cache = RoomResponseCache(cacheDao)
    private val images = FakeImageStore()
    private var now = 0L

    private fun viewModel() = ChatViewModel(repository, engine, cache, images, "/models/m.litertlm", clock = { now += 100; now })

    @Test
    fun loadsModelOnStart() = runTest {
        viewModel()
        assertEquals("/models/m.litertlm", engine.loadedPath)
    }

    @Test
    fun sendCreatesChatStreamsAndStoresReply() = runTest {
        val vm = viewModel()

        vm.send("  Hi  ")
        advanceUntilIdle()

        val state = vm.uiState.value
        val id = state.activeConversationId!!
        val messages = repository.messagesOf(id)
        assertEquals(listOf(Role.USER, Role.ASSISTANT), messages.map { it.role })
        assertEquals("Hi", messages[0].text)
        assertEquals("Hello there", messages[1].text)
        assertNotNull(messages[1].firstTokenMs)
        assertFalse(state.isGenerating)
        assertEquals("Hi", state.conversations.single().title)
        assertEquals(1, cacheDao.rows.size)
    }

    @Test
    fun repeatedQuestionIsServedFromCacheWithoutTheModel() = runTest {
        val vm = viewModel()
        vm.send("What is AI?")
        advanceUntilIdle()

        vm.newChat()
        vm.send("what is ai")
        advanceUntilIdle()

        assertEquals(1, engine.requests.size)
        val second = repository.messagesOf(vm.uiState.value.activeConversationId!!)
        assertTrue(second.last().fromCache)
        assertEquals("Hello there", second.last().text)
    }

    @Test
    fun followUpCarriesHistoryToTheEngine() = runTest {
        val vm = viewModel()
        vm.send("first")
        advanceUntilIdle()
        vm.send("second")
        advanceUntilIdle()

        val followUp = engine.requests.last()
        assertEquals(listOf("first", "Hello there"), followUp.history.map { it.text })
        assertEquals(engine.requests.first().conversationId, followUp.conversationId)
    }

    @Test
    fun stopKeepsPartialReplyAndDoesNotCacheIt() = runTest {
        engine.hangAfterFirstChunk = true
        val vm = viewModel()

        vm.send("Tell me a long story")
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isGenerating)
        assertEquals("Hello", vm.uiState.value.streaming?.text)

        vm.stop()
        advanceUntilIdle()

        val messages = repository.messagesOf(vm.uiState.value.activeConversationId!!)
        assertEquals("Hello", messages.last().text)
        assertTrue(messages.last().stoppedEarly)
        assertEquals(1, engine.stopCalls)
        assertFalse(vm.uiState.value.isGenerating)
        assertTrue(cacheDao.rows.isEmpty())
    }

    @Test
    fun engineErrorIsShownAndNoReplyIsSaved() = runTest {
        engine.failWith = IllegalStateException("Out of memory")
        val vm = viewModel()

        vm.send("Hi")
        advanceUntilIdle()

        assertEquals("Out of memory", vm.uiState.value.error)
        val messages = repository.messagesOf(vm.uiState.value.activeConversationId!!)
        assertEquals(listOf(Role.USER), messages.map { it.role })

        vm.dismissError()
        assertNull(vm.uiState.value.error)
    }

    @Test
    fun attachedImageIsSentToTheModelAndCleared() = runTest {
        val vm = viewModel()
        vm.attachImage("content://media/photo1")
        advanceUntilIdle()
        assertEquals("/images/photo1.jpg", vm.uiState.value.pendingImagePath)

        vm.send("What is this?")
        advanceUntilIdle()

        assertNotNull(engine.requests.single().imageBytes)
        assertNull(vm.uiState.value.pendingImagePath)
        val user = repository.messagesOf(vm.uiState.value.activeConversationId!!).first()
        assertEquals("/images/photo1.jpg", user.imagePath)
    }

    @Test
    fun imageOnlyMessageIsAllowed() = runTest {
        val vm = viewModel()
        vm.attachImage("content://media/p")
        advanceUntilIdle()
        vm.send("")
        advanceUntilIdle()
        assertEquals(1, engine.requests.size)
        assertEquals("Photo question", vm.uiState.value.activeTitle)
    }

    @Test
    fun emptyMessageWithoutImageIsIgnored() = runTest {
        val vm = viewModel()
        vm.send("   ")
        advanceUntilIdle()
        assertTrue(engine.requests.isEmpty())
        assertNull(vm.uiState.value.activeConversationId)
    }

    @Test
    fun failedImageImportShowsError() = runTest {
        images.failImport = true
        val vm = viewModel()
        vm.attachImage("content://bad")
        advanceUntilIdle()
        assertEquals(ChatViewModel.IMAGE_ERROR, vm.uiState.value.error)
        assertNull(vm.uiState.value.pendingImagePath)
    }

    @Test
    fun deletingActiveChatClearsSelectionAndImages() = runTest {
        val vm = viewModel()
        vm.attachImage("content://media/p")
        advanceUntilIdle()
        vm.send("Look")
        advanceUntilIdle()
        val id = vm.uiState.value.activeConversationId!!

        vm.deleteConversation(id)
        advanceUntilIdle()

        assertNull(vm.uiState.value.activeConversationId)
        assertTrue(vm.uiState.value.conversations.isEmpty())
        assertEquals(listOf("/images/p.jpg"), images.deleted)
    }

    @Test
    fun a2uiButtonSendsItsPrompt() = runTest {
        val vm = viewModel()
        vm.onA2uiAction(A2uiAction("ask", mapOf("prompt" to "How do I brew green tea?")))
        advanceUntilIdle()
        assertEquals("How do I brew green tea?", engine.requests.single().prompt)
    }

    @Test
    fun plainQuestionIsSentWithoutLayoutInstructions() = runTest {
        val vm = viewModel()
        vm.send("What is the capital of France?")
        advanceUntilIdle()
        assertEquals("What is the capital of France?", engine.requests.single().prompt)
    }

    @Test
    fun structuredQuestionGetsLayoutNoteButHistoryKeepsOriginalText() = runTest {
        val vm = viewModel()
        vm.send("Compare tea and coffee")
        advanceUntilIdle()

        val sent = engine.requests.single().prompt
        assertTrue(sent.startsWith("Compare tea and coffee"))
        assertTrue(sent.contains("[layout]"))
        val saved = repository.messagesOf(vm.uiState.value.activeConversationId!!).first()
        assertEquals("Compare tea and coffee", saved.text)
    }

    @Test
    fun switchingChatsShowsThatChatsMessages() = runTest {
        val vm = viewModel()
        vm.send("chat one")
        advanceUntilIdle()
        val first = vm.uiState.value.activeConversationId!!
        vm.newChat()
        vm.send("chat two")
        advanceUntilIdle()

        vm.selectConversation(first)
        advanceUntilIdle()

        assertEquals("chat one", vm.uiState.value.messages.first().text)
        assertEquals(2, vm.uiState.value.conversations.size)
    }
}
