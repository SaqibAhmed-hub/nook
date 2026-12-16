package com.nook.chat.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

    @Test
    fun parsesHeadingsListsCodeAndParagraphs() {
        val md = """
            # Plan
            Two lines that
            join into one paragraph.

            - first
            - second
            1. numbered

            ```python
            print("hi")
            ```
            > quoted
            ---
        """.trimIndent()

        val blocks = MarkdownParser.parseBlocks(md)

        assertEquals(MdBlock.Heading(1, "Plan"), blocks[0])
        assertEquals(MdBlock.Paragraph("Two lines that join into one paragraph."), blocks[1])
        assertEquals(MdBlock.ListItem("•", "first", 0), blocks[2])
        assertEquals(MdBlock.ListItem("•", "second", 0), blocks[3])
        assertEquals(MdBlock.ListItem("1.", "numbered", 0), blocks[4])
        assertEquals(MdBlock.Code("python", "print(\"hi\")"), blocks[5])
        assertEquals(MdBlock.Quote("quoted"), blocks[6])
        assertEquals(MdBlock.Rule, blocks[7])
    }

    @Test
    fun unclosedCodeFenceStillRendersWhileStreaming() {
        val blocks = MarkdownParser.parseBlocks("Text\n```\nval x = 1")
        assertEquals(MdBlock.Code("", "val x = 1"), blocks.last())
    }

    @Test
    fun nestedListIndentIsTracked() {
        val blocks = MarkdownParser.parseBlocks("- top\n  - nested")
        assertEquals(1, (blocks[1] as MdBlock.ListItem).indent)
    }

    @Test
    fun inlineBoldItalicAndCode() {
        val spans = MarkdownParser.parseInline("Use **bold**, *italic* and `code`.")
        assertEquals(
            listOf(
                InlineSpan("Use "),
                InlineSpan("bold", bold = true),
                InlineSpan(", "),
                InlineSpan("italic", italic = true),
                InlineSpan(" and "),
                InlineSpan("code", code = true),
                InlineSpan("."),
            ),
            spans,
        )
    }

    @Test
    fun unmatchedMarkersStayLiteral() {
        val spans = MarkdownParser.parseInline("2 * 3 = 6 and **open")
        assertEquals("2 * 3 = 6 and **open", spans.joinToString("") { it.text })
        assertTrue(spans.none { it.bold || it.italic })
    }

    @Test
    fun underscoresInsideWordsAreNotItalic() {
        val spans = MarkdownParser.parseInline("call snake_case_name now")
        assertEquals(listOf(InlineSpan("call snake_case_name now")), spans)
    }
}
