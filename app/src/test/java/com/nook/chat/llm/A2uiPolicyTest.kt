package com.nook.chat.llm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class A2uiPolicyTest {

    @Test
    fun ordinaryQuestionsGetNoLayoutInstructions() {
        listOf(
            "Hi",
            "What is the capital of France?",
            "Explain how vaccines train the immune system",
            "Write a short poem about rain",
            "Describe this photo.",
            "",
        ).forEach { prompt ->
            assertFalse(prompt, A2uiPolicy.shouldOfferUi(prompt))
            assertEquals(prompt, A2uiPolicy.decorate(prompt))
        }
    }

    @Test
    fun structuredRequestsGetTheLayoutNote() {
        listOf(
            "Compare tea and coffee",
            "iPhone vs Pixel",
            "What are the differences between TCP and UDP?",
            "Give me step-by-step instructions to change a tyre",
            "Plan a 3 day trip",
            "Summarize this article",
            "Give me a 20-minute bodyweight workout",
        ).forEach { prompt ->
            assertTrue(prompt, A2uiPolicy.shouldOfferUi(prompt))
            val decorated = A2uiPolicy.decorate(prompt)
            assertTrue(decorated.startsWith(prompt))
            assertTrue(decorated.contains("[layout]"))
        }
    }

    @Test
    fun systemPromptHasNoCopyableExample() {
        assertFalse(SystemPrompt.TEXT.contains("updateComponents"))
        assertFalse(SystemPrompt.TEXT.contains("```"))
    }

    @Test
    fun layoutNoteHasNoFillerContentToCopy() {
        listOf("Title", "Short detail", "Tell me more").forEach {
            assertFalse(it, A2uiPolicy.LAYOUT_NOTE.contains("\"$it\""))
        }
    }
}
