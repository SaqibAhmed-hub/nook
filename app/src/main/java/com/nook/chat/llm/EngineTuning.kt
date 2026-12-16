package com.nook.chat.llm

/**
 * Latency-oriented defaults for a ~2B on-device model.
 *
 * - topK 40 / topP 0.95 / temperature 0.7: focused answers without the loops
 *   that very low temperatures cause in small models.
 * - maxNumTokens 4096: room for the system prompt, trimmed history, a photo
 *   and a long reply, while keeping the KV cache small enough for 8 GB phones.
 * - historyCharBudget: when a chat has to be rebuilt (switching chats, app
 *   restart), only the most recent ~1,500 tokens are replayed. Prefill time
 *   grows linearly with context, so this caps the cost of a rebuild.
 */
data class EngineTuning(
    val topK: Int = 40,
    val topP: Double = 0.95,
    val temperature: Double = 0.7,
    val historyCharBudget: Int = 6_000,
    /** Context window (prompt + reply). An image costs ~256 tokens on Gemma 3n. */
    val maxNumTokens: Int = 4_096,
    val preferGpu: Boolean = true,
)
