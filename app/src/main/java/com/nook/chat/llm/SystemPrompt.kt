package com.nook.chat.llm

/**
 * Kept short: it is prefilled once per session, so every token here adds to
 * time-to-first-token for a new chat.
 *
 * It deliberately contains no A2UI example. A 2B model treats any example in
 * the system prompt as a template and repeats it in every reply. Layout
 * instructions are attached per message by [A2uiPolicy], only when a card helps.
 */
object SystemPrompt {
    /** Bump when the prompt changes so cached answers from the old prompt aren't reused. */
    const val VERSION = "2"

    val TEXT = """
You are Nook, a helpful assistant running offline on the user's phone. Be accurate and concise. Answer in Markdown.
Never output JSON, UI layouts or a2ui blocks unless the user's message contains a [layout] note.
""".trim()
}
