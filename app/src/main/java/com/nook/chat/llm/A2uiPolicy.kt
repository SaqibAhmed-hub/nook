package com.nook.chat.llm

/**
 * Decides, per message, whether the model may answer with an A2UI card.
 *
 * Cards help for comparisons, steps, plans, options and summaries; for ordinary
 * questions they are noise. Gating the layout instructions per message keeps
 * the model from adding a card to every answer, and only gated turns pay the
 * extra prompt tokens.
 */
object A2uiPolicy {
    private val triggers = listOf(
        "\\bcompar(e|es|ed|ing|ison|isons)\\b",
        "\\bvs\\.?(?=\\s|$)",
        "\\bversus\\b",
        "\\bdifferences?\\b",
        "\\bpros and cons\\b",
        "\\bstep[- ]by[- ]step\\b",
        "\\bsteps\\b",
        "\\bchecklist\\b",
        "\\bitinerary\\b",
        "\\bschedule\\b",
        "\\b(plan|planner)\\b",
        "\\boptions\\b",
        "\\bchoices\\b",
        "\\bsummar(y|ize|ise|ies)\\b",
        "\\brecipe\\b",
        "\\b(routine|workout)\\b",
        "\\btable\\b",
        "\\b(card|layout|dashboard)\\b",
    ).map { Regex(it, RegexOption.IGNORE_CASE) }

    /** The format, described without filler content the model could copy verbatim. */
    const val LAYOUT_NOTE = "[layout] After your Markdown answer you may add ONE ```a2ui block if a card makes " +
        "this specific answer clearer. Fill it only with real content from your answer, never placeholder words. " +
        "Format: {\"version\":\"v0.9\",\"updateComponents\":{\"surfaceId\":\"s1\",\"components\":[...]}}. " +
        "Each component is {\"id\":...,\"component\":\"Card|Column|Row|List|Text|Divider|Button\",...}; the first has id \"root\". " +
        "Card has \"child\"; Column, Row and List have \"children\" (a list of ids); Text has \"text\" and optional " +
        "\"variant\" (h3, body or caption); Button has \"child\" (the id of its Text) and " +
        "\"action\":{\"event\":{\"name\":\"ask\",\"context\":{\"prompt\":\"<a follow-up question>\"}}}."

    fun shouldOfferUi(prompt: String): Boolean = prompt.isNotBlank() && triggers.any { it.containsMatchIn(prompt) }

    /** What the model sees for this turn. The saved message keeps the user's original text. */
    fun decorate(prompt: String): String = if (shouldOfferUi(prompt)) "$prompt\n\n$LAYOUT_NOTE" else prompt
}
