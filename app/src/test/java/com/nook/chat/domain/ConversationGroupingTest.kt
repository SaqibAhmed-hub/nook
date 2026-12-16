package com.nook.chat.domain

import java.time.LocalDateTime
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class ConversationGroupingTest {
    private val zone = ZoneOffset.UTC
    private fun at(day: Int, hour: Int = 12) =
        LocalDateTime.of(2026, 11, day, hour, 0).toInstant(zone).toEpochMilli()

    @Test
    fun groupsByRecencyInOrder() {
        val now = at(19, 18)
        val conversations = listOf(
            Conversation(1, "today", at(19, 9)),
            Conversation(2, "yesterday", at(18)),
            Conversation(3, "this week", at(14)),
            Conversation(4, "old", at(2)),
        )

        val groups = groupConversations(conversations, now, zone)

        assertEquals(
            listOf(HistoryGroup.TODAY, HistoryGroup.YESTERDAY, HistoryGroup.PREVIOUS_WEEK, HistoryGroup.OLDER),
            groups.map { it.first },
        )
        assertEquals(listOf(4L), groups.last().second.map { it.id })
    }
}
