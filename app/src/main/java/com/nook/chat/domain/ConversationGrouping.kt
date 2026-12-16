package com.nook.chat.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class HistoryGroup { TODAY, YESTERDAY, PREVIOUS_WEEK, OLDER }

/** Groups conversations (already sorted newest first) for the history drawer. */
fun groupConversations(
    conversations: List<Conversation>,
    nowMillis: Long,
    zone: ZoneId = ZoneId.systemDefault(),
): List<Pair<HistoryGroup, List<Conversation>>> {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    fun groupOf(c: Conversation): HistoryGroup {
        val day: LocalDate = Instant.ofEpochMilli(c.updatedAt).atZone(zone).toLocalDate()
        return when {
            !day.isBefore(today) -> HistoryGroup.TODAY
            day == today.minusDays(1) -> HistoryGroup.YESTERDAY
            day.isAfter(today.minusDays(8)) -> HistoryGroup.PREVIOUS_WEEK
            else -> HistoryGroup.OLDER
        }
    }
    return conversations.groupBy(::groupOf)
        .toSortedMap(compareBy { it.ordinal })
        .map { (group, items) -> group to items }
}
