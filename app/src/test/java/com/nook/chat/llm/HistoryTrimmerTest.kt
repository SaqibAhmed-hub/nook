package com.nook.chat.llm

import com.nook.chat.domain.HistoryTurn
import com.nook.chat.domain.Role
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HistoryTrimmerTest {

    private fun turns(vararg texts: String) = texts.mapIndexed { i, t ->
        HistoryTurn(if (i % 2 == 0) Role.USER else Role.ASSISTANT, t)
    }

    @Test
    fun keepsEverythingWithinBudget() {
        val history = turns("a", "b", "c", "d")
        assertEquals(history, HistoryTrimmer.trim(history, charBudget = 100))
    }

    @Test
    fun keepsNewestTurnsAndStartsOnUserTurn() {
        val history = turns("u1-xxxxxxxx", "a1-xxxxxxxx", "u2", "a2")
        // Budget fits a1 + u2 + a2 but the transcript must not start with the model.
        val trimmed = HistoryTrimmer.trim(history, charBudget = 15)
        assertEquals(listOf("u2", "a2"), trimmed.map { it.text })
        assertEquals(Role.USER, trimmed.first().role)
    }

    @Test
    fun emptyWhenNothingFits() {
        assertTrue(HistoryTrimmer.trim(turns("a very long message"), charBudget = 3).isEmpty())
    }

    @Test
    fun imageTurnsGetAMarker() {
        val turn = HistoryTurn(Role.USER, "What is this?", hadImage = true)
        assertTrue(turn.asModelText().startsWith("[The user shared a photo]"))
    }
}
