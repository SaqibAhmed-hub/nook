package com.nook.chat.a2ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ResponseParserTest {

    private val block = """
        ```a2ui
        {"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
        {"id":"root","component":"Text","text":"Card body"}]}}
        ```
    """.trimIndent()

    @Test
    fun plainMarkdownIsOneSegment() {
        val segments = ResponseParser.parse("Hello **there**")
        assertEquals(listOf(ResponseSegment.Markdown("Hello **there**")), segments)
    }

    @Test
    fun splitsTextAndA2uiBlock() {
        val segments = ResponseParser.parse("Here is a summary.\n\n$block\n\nAnything else?")
        assertEquals(3, segments.size)
        assertEquals(ResponseSegment.Markdown("Here is a summary."), segments[0])
        assertTrue(segments[1] is ResponseSegment.Ui)
        assertEquals(ResponseSegment.Markdown("Anything else?"), segments[2])
    }

    @Test
    fun jsonFenceWithA2uiMessageIsRendered() {
        val text = "Result:\n```json\n{\"updateComponents\":{\"components\":[{\"id\":\"root\",\"component\":\"Text\",\"text\":\"x\"}]}}\n```"
        val segments = ResponseParser.parse(text)
        assertTrue(segments.last() is ResponseSegment.Ui)
    }

    @Test
    fun ordinaryCodeBlocksStayInMarkdown() {
        val text = "Use this:\n```kotlin\nval x = 1\n```\nDone."
        val segments = ResponseParser.parse(text)
        assertEquals(1, segments.size)
        assertTrue((segments[0] as ResponseSegment.Markdown).text.contains("val x = 1"))
    }

    @Test
    fun brokenA2uiBlockIsHiddenNotShownAsJson() {
        val text = "Intro\n```a2ui\n{ this is not json }\n```"
        val segments = ResponseParser.parse(text)
        assertEquals(listOf(ResponseSegment.Markdown("Intro")), segments)
    }

    @Test
    fun unfinishedBlockWhileStreamingShowsPlaceholder() {
        val text = "Intro\n```a2ui\n{\"updateComponents\":{\"components\":[{\"id\":\"root\""
        val segments = ResponseParser.parse(text, streaming = true)
        assertEquals(ResponseSegment.Markdown("Intro"), segments[0])
        assertEquals(ResponseSegment.PendingUi, segments[1])
    }

    @Test
    fun unclosedFenceIsParsedWhenStreamingEnds() {
        val text = "Intro\n```a2ui\n{\"updateComponents\":{\"components\":[{\"id\":\"root\",\"component\":\"Text\",\"text\":\"t\"}]}}\nThanks"
        val segments = ResponseParser.parse(text, streaming = false)
        assertTrue(segments.any { it is ResponseSegment.Ui })
    }

    @Test
    fun bareJsonWithoutFenceIsDetected() {
        val text = "Here you go:\n{\"version\":\"v0.9\",\"updateComponents\":{\"components\":[{\"id\":\"root\",\"component\":\"Text\",\"text\":\"t\"}]}}\nEnjoy!"
        val segments = ResponseParser.parse(text)
        assertEquals(ResponseSegment.Markdown("Here you go:"), segments[0])
        assertTrue(segments[1] is ResponseSegment.Ui)
        assertEquals(ResponseSegment.Markdown("Enjoy!"), segments[2])
    }

    @Test
    fun plainTextDropsA2ui() {
        assertEquals("Here is a summary.\n\nAnything else?", ResponseParser.plainText("Here is a summary.\n$block\nAnything else?"))
    }

    @Test
    fun extractJsonObjectRespectsBracesInsideStrings() {
        val text = """prefix {"a":"}{","b":{"c":1}} suffix"""
        assertEquals("""{"a":"}{","b":{"c":1}}""", ResponseParser.extractJsonObject(text, text.indexOf('{')))
    }

    private fun card(vararg texts: String): String {
        val ids = texts.indices.map { "t$it" }
        val comps = texts.mapIndexed { i, t -> """{"id":"t$i","component":"Text","text":"$t"}""" }
        return "```a2ui\n{\"updateComponents\":{\"components\":[" +
            """{"id":"root","component":"Column","children":[${ids.joinToString(",") { "\"$it\"" }}]},""" +
            comps.joinToString(",") + "]}}\n```"
    }

    @Test
    fun copiedPromptTemplateIsHidden() {
        val legacy = "Sure.\n" + card("Title", "Short detail", "Tell me more")
        assertEquals(listOf(ResponseSegment.Markdown("Sure.")), ResponseParser.parse(legacy))

        val placeholders = "Ok.\n" + card("<heading>", "<detail>")
        assertEquals(listOf(ResponseSegment.Markdown("Ok.")), ResponseParser.parse(placeholders))
    }

    @Test
    fun realCardWithOneGenericWordIsKept() {
        val text = card("Green tea", "Less caffeine than coffee", "Tell me more")
        assertTrue(ResponseParser.parse(text).single() is ResponseSegment.Ui)
    }

    @Test
    fun repeatedCardInAThreadIsShownOnlyOnce() {
        val repeated = card("Green tea", "Less caffeine")
        val (parsed, seen) = ResponseParser.parseThread(
            listOf("First.\n$repeated", "Second.\n$repeated", "Third.\n" + card("Coffee", "More caffeine")),
        )
        assertTrue(parsed[0].any { it is ResponseSegment.Ui })
        assertEquals(listOf(ResponseSegment.Markdown("Second.")), parsed[1])
        assertTrue(parsed[2].any { it is ResponseSegment.Ui })
        assertEquals(2, seen.size)

        // A streaming reply that repeats an earlier card doesn't show it either.
        assertEquals(
            listOf(ResponseSegment.Markdown("Again.")),
            ResponseParser.parse("Again.\n$repeated", hideSignatures = seen),
        )
    }
}
