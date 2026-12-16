package com.nook.chat.llm

import com.nook.chat.domain.HistoryTurn
import com.nook.chat.domain.Role

object HistoryTrimmer {
    /**
     * Keeps the newest turns that fit in [charBudget], always starting on a user
     * turn so the replayed transcript alternates user → model correctly.
     */
    fun trim(history: List<HistoryTurn>, charBudget: Int): List<HistoryTurn> {
        if (history.isEmpty()) return history
        var used = 0
        var start = history.size
        for (i in history.indices.reversed()) {
            val cost = history[i].asModelText().length
            if (used + cost > charBudget) break
            used += cost
            start = i
        }
        var kept = history.subList(start, history.size)
        while (kept.isNotEmpty() && kept.first().role != Role.USER) kept = kept.drop(1)
        return kept
    }
}
