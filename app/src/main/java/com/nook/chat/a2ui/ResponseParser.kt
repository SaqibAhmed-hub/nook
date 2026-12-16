package com.nook.chat.a2ui

/** One visual piece of an assistant reply. */
sealed interface ResponseSegment {
    data class Markdown(val text: String) : ResponseSegment
    data class Ui(val surface: A2uiSurface) : ResponseSegment
    /** An A2UI block that is still streaming in; shown as a placeholder instead of raw JSON. */
    data object PendingUi : ResponseSegment
}

/**
 * Splits a reply into Markdown text and A2UI surfaces.
 *
 * A block counts as A2UI when it is fenced as ```a2ui, or fenced as ```json (or
 * unlabelled) and contains an A2UI message. Broken ```a2ui blocks are dropped
 * rather than shown as JSON; anything else that fails to parse stays as text.
 */
object ResponseParser {
    private val closedFence = Regex("```[ \\t]*([A-Za-z0-9_-]*)[ \\t]*\\n([\\s\\S]*?)```")
    private val openFence = Regex("```[ \\t]*([A-Za-z0-9_-]*)[ \\t]*\\n")
    private val markers = listOf("\"updateComponents\"", "\"surfaceUpdate\"", "\"beginRendering\"", "\"createSurface\"")

    /**
     * @param hideSignatures cards already shown earlier in the chat (see [A2uiGuards.signature]);
     *   a reply that repeats one of them shows only its text.
     */
    fun parse(
        text: String,
        streaming: Boolean = false,
        hideSignatures: Set<String> = emptySet(),
    ): List<ResponseSegment> =
        parseRaw(text, streaming).filterNot { segment ->
            segment is ResponseSegment.Ui &&
                (A2uiGuards.isTemplateEcho(segment.surface) || A2uiGuards.signature(segment.surface) in hideSignatures)
        }

    /**
     * Parses every assistant reply of a chat in order and hides cards that repeat
     * an earlier one. Returns the segments per reply and the signatures seen.
     */
    fun parseThread(replies: List<String>): Pair<List<List<ResponseSegment>>, Set<String>> {
        val seen = mutableSetOf<String>()
        val parsed = replies.map { reply ->
            parse(reply, hideSignatures = seen.toSet()).also { segments -> seen += signatures(segments) }
        }
        return parsed to seen
    }

    fun signatures(segments: List<ResponseSegment>): Set<String> =
        segments.filterIsInstance<ResponseSegment.Ui>().map { A2uiGuards.signature(it.surface) }.toSet()

    private fun parseRaw(text: String, streaming: Boolean): List<ResponseSegment> {
        val segments = mutableListOf<ResponseSegment>()
        var cursor = 0

        for (match in closedFence.findAll(text)) {
            val lang = match.groupValues[1].lowercase()
            val body = match.groupValues[2]
            if (!looksLikeA2ui(lang, body)) continue // ordinary code block: leave it in the Markdown
            addMarkdown(segments, text.substring(cursor, match.range.first))
            val surface = A2uiParser.parse(body)
            when {
                surface != null -> segments += ResponseSegment.Ui(surface)
                lang != "a2ui" -> addMarkdown(segments, match.value)
            }
            cursor = match.range.last + 1
        }

        val rest = text.substring(cursor)
        val open = lastUnclosedFence(rest)
        if (open != null) {
            val lang = open.groupValues[1].lowercase()
            val tail = rest.substring(open.range.last + 1)
            val a2uiLike = lang == "a2ui" || (lang in JSON_LANGS && (markers.any { it in tail }))
            if (a2uiLike || (streaming && lang == "a2ui")) {
                addMarkdown(segments, rest.substring(0, open.range.first))
                if (streaming) {
                    segments += ResponseSegment.PendingUi
                } else {
                    val surface = extractJsonObject(tail, tail.indexOf('{'))?.let(A2uiParser::parse)
                    when {
                        surface != null -> segments += ResponseSegment.Ui(surface)
                        lang != "a2ui" -> addMarkdown(segments, rest.substring(open.range.first))
                    }
                }
                return segments
            }
        }

        val bare = if (!streaming) findBareA2ui(rest) else null
        if (bare != null) {
            addMarkdown(segments, rest.substring(0, bare.first))
            segments += ResponseSegment.Ui(bare.second)
            addMarkdown(segments, rest.substring(bare.third))
        } else {
            addMarkdown(segments, rest)
        }
        return segments
    }

    /** Readable prose only (A2UI removed), used for copying. */
    fun plainText(text: String): String =
        parseRaw(text, streaming = false).filterIsInstance<ResponseSegment.Markdown>().joinToString("\n\n") { it.text }

    private fun looksLikeA2ui(lang: String, body: String) =
        lang == "a2ui" || (lang in JSON_LANGS && markers.any { it in body })

    /** A fence opened after the last closed fence (odd number of ``` markers). */
    private fun lastUnclosedFence(text: String): MatchResult? {
        val fenceCount = Regex("```").findAll(text).count()
        if (fenceCount % 2 == 0) return null
        return openFence.findAll(text).lastOrNull()
    }

    /** Some small models skip the fence and print the JSON directly. Returns (start, surface, end). */
    private fun findBareA2ui(text: String): Triple<Int, A2uiSurface, Int>? {
        if (markers.none { it in text }) return null
        var start = text.indexOf('{')
        while (start >= 0) {
            val json = extractJsonObject(text, start)
            if (json != null) {
                A2uiParser.parse(json)?.let { return Triple(start, it, start + json.length) }
            }
            start = text.indexOf('{', start + 1)
        }
        return null
    }

    /** Returns the balanced `{...}` starting at [start], respecting strings and escapes. */
    internal fun extractJsonObject(text: String, start: Int): String? = JsonScanner.objectAt(text, start)

    private fun addMarkdown(into: MutableList<ResponseSegment>, text: String) {
        val trimmed = text.trim()
        if (trimmed.isNotEmpty()) into += ResponseSegment.Markdown(trimmed)
    }

    private val JSON_LANGS = setOf("json", "")
}
