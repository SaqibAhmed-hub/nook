package com.nook.chat.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.nook.chat.a2ui.A2uiAction
import com.nook.chat.domain.ChatMessage
import com.nook.chat.domain.Conversation
import com.nook.chat.domain.Role
import com.nook.chat.ui.chat.AssistantMessage
import com.nook.chat.ui.chat.ChatInputBar
import com.nook.chat.ui.chat.MessageItem
import com.nook.chat.ui.drawer.ChatHistoryDrawer
import com.nook.chat.ui.theme.NookTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatComponentsTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun sendIsDisabledUntilTextIsTypedThenClearsInput() {
        var sent: String? = null
        compose.setContent {
            NookTheme {
                ChatInputBar(
                    isGenerating = false, pendingImagePath = null, isImportingImage = false,
                    onSend = { sent = it }, onStop = {}, onPickImage = {}, onTakePhoto = {}, onRemoveImage = {},
                )
            }
        }
        compose.onNodeWithTag("send_button").assertIsNotEnabled()
        compose.onNodeWithTag("chat_input").performTextInput("Hello Nook")
        compose.onNodeWithTag("send_button").assertIsEnabled().performClick()
        assertEquals("Hello Nook", sent)
        compose.onNodeWithTag("send_button").assertIsNotEnabled()
    }

    @Test
    fun stopButtonReplacesSendWhileGenerating() {
        var stopped = false
        compose.setContent {
            NookTheme {
                ChatInputBar(
                    isGenerating = true, pendingImagePath = null, isImportingImage = false,
                    onSend = {}, onStop = { stopped = true }, onPickImage = {}, onTakePhoto = {}, onRemoveImage = {},
                )
            }
        }
        compose.onNodeWithTag("send_button").assertDoesNotExist()
        compose.onNodeWithTag("stop_button").performClick()
        assertEquals(true, stopped)
    }

    @Test
    fun cachedReplyShowsBadgeAndTimedReplyShowsTiming() {
        compose.setContent {
            NookTheme {
                androidx.compose.foundation.layout.Column {
                    MessageItem(ChatMessage(1, 1, Role.ASSISTANT, "From cache", fromCache = true, totalMs = 0), {})
                    MessageItem(ChatMessage(2, 1, Role.ASSISTANT, "Fresh", firstTokenMs = 800, totalMs = 4100), {})
                }
            }
        }
        compose.onNodeWithTag("cache_badge").assertExists()
        compose.onNodeWithTag("message_timing").assertExists()
        compose.onNodeWithText("Fresh").assertExists()
    }

    @Test
    fun a2uiCardRendersAndButtonSendsAction() {
        var action: A2uiAction? = null
        val reply = """
            Here is a summary.
            ```a2ui
            {"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
            {"id":"root","component":"Card","child":"col"},
            {"id":"col","component":"Column","children":["h","b"]},
            {"id":"h","component":"Text","text":"Green tea","variant":"h3"},
            {"id":"b","component":"Button","child":"bl","action":{"event":{"name":"ask","context":{"prompt":"How do I brew it?"}}}},
            {"id":"bl","component":"Text","text":"Brewing tips"}]}}
            ```
        """.trimIndent()
        compose.setContent {
            NookTheme { AssistantMessage(text = reply, streaming = false, onA2uiAction = { action = it }) }
        }
        compose.onNodeWithText("Here is a summary.").assertExists()
        compose.onNodeWithTag("a2ui_surface").assertExists()
        compose.onNodeWithText("Green tea").assertExists()
        compose.onNodeWithTag("a2ui_button_b").performClick()
        assertEquals("How do I brew it?", action?.followUpPrompt)
    }

    @Test
    fun streamingA2uiShowsPlaceholderInsteadOfJson() {
        compose.setContent {
            NookTheme {
                AssistantMessage(
                    text = "Working on it\n```a2ui\n{\"updateComponents\":{\"components\":[",
                    streaming = true,
                    onA2uiAction = {},
                )
            }
        }
        compose.onNodeWithTag("a2ui_pending").assertExists()
        compose.onNodeWithText("updateComponents", substring = true).assertDoesNotExist()
    }

    @Test
    fun drawerSelectsAndDeletesAfterConfirmation() {
        var selected: Long? = null
        var deleted: Long? = null
        val now = System.currentTimeMillis()
        compose.setContent {
            NookTheme {
                ChatHistoryDrawer(
                    conversations = listOf(Conversation(7, "Trip ideas", now), Conversation(8, "Recipes", now - 1)),
                    activeConversationId = 7,
                    onNewChat = {},
                    onSelect = { selected = it },
                    onDelete = { deleted = it },
                    nowMillis = now,
                )
            }
        }
        compose.onNodeWithText("Recipes").performClick()
        assertEquals(8L, selected)

        compose.onNodeWithTag("delete_7").performClick()
        compose.onNodeWithTag("confirm_delete").performClick()
        assertEquals(7L, deleted)
    }
}
