package com.nook.chat.markdown

/** Block-level Markdown, covering what chat models actually emit. */
sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    /** [marker] is "•" for bullets or "3." for numbered items. */
    data class ListItem(val marker: String, val text: String, val indent: Int) : MdBlock
    data class Code(val language: String, val code: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data object Rule : MdBlock
}

data class InlineSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
)

object MarkdownParser {
    private val heading = Regex("^(#{1,6})\\s+(.*)$")
    private val bullet = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val numbered = Regex("^(\\s*)(\\d+)[.)]\\s+(.*)$")
    private val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")

    fun parseBlocks(markdown: String): List<MdBlock> {
        val blocks = mutableListOf<MdBlock>()
        val paragraph = StringBuilder()
        fun flushParagraph() {
            if (paragraph.isNotBlank()) blocks += MdBlock.Paragraph(paragraph.toString().trim())
            paragraph.clear()
        }

        val lines = markdown.replace("\r\n", "\n").split('\n')
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    flushParagraph()
                    val language = trimmed.removePrefix("```").trim()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        if (code.isNotEmpty()) code.append('\n')
                        code.append(lines[i])
                        i++
                    }
                    blocks += MdBlock.Code(language, code.toString()) // unclosed fences (streaming) still render
                }
                trimmed.isEmpty() -> flushParagraph()
                rule.matches(line) -> { flushParagraph(); blocks += MdBlock.Rule }
                heading.matches(trimmed) -> {
                    flushParagraph()
                    val m = heading.find(trimmed)!!
                    blocks += MdBlock.Heading(m.groupValues[1].length, m.groupValues[2].trimEnd('#', ' '))
                }
                bullet.matches(line) -> {
                    flushParagraph()
                    val m = bullet.find(line)!!
                    blocks += MdBlock.ListItem("•", m.groupValues[2], indentOf(m.groupValues[1]))
                }
                numbered.matches(line) -> {
                    flushParagraph()
                    val m = numbered.find(line)!!
                    blocks += MdBlock.ListItem("${m.groupValues[2]}.", m.groupValues[3], indentOf(m.groupValues[1]))
                }
                trimmed.startsWith(">") -> {
                    flushParagraph()
                    blocks += MdBlock.Quote(trimmed.removePrefix(">").trim())
                }
                else -> {
                    if (paragraph.isNotEmpty()) paragraph.append(' ')
                    paragraph.append(trimmed)
                }
            }
            i++
        }
        flushParagraph()
        return blocks
    }

    /** Parses `**bold**`, `*italic*`, `_italic_` and `` `code` ``. Unmatched markers stay literal. */
    fun parseInline(text: String): List<InlineSpan> {
        val spans = mutableListOf<InlineSpan>()
        val buffer = StringBuilder()
        var bold = false
        var italicMarker: Char? = null
        fun flush() {
            if (buffer.isNotEmpty()) spans += InlineSpan(buffer.toString(), bold, italicMarker != null)
            buffer.clear()
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '`' && text.indexOf('`', i + 1) > i -> {
                    val end = text.indexOf('`', i + 1)
                    flush()
                    spans += InlineSpan(text.substring(i + 1, end), bold, italicMarker != null, code = true)
                    i = end
                }
                text.startsWith("**", i) && (bold || text.indexOf("**", i + 2) > i + 2) -> {
                    flush()
                    bold = !bold
                    i++ // skip the second '*'
                }
                (c == '*' || c == '_') && italicMarker == c -> {
                    flush()
                    italicMarker = null
                }
                (c == '*' || c == '_') && italicMarker == null && canOpenItalic(text, i) -> {
                    flush()
                    italicMarker = c
                }
                else -> buffer.append(c)
            }
            i++
        }
        flush()
        return spans
    }

    private fun canOpenItalic(text: String, index: Int): Boolean {
        val marker = text[index]
        val next = text.getOrNull(index + 1) ?: return false
        if (next.isWhitespace() || next == marker) return false
        // `_` inside words (snake_case) is not emphasis.
        if (marker == '_' && index > 0 && text[index - 1].isLetterOrDigit()) return false
        val close = text.indexOf(marker, index + 1)
        return close > index + 1
    }

    private fun indentOf(whitespace: String) = whitespace.replace("\t", "  ").length / 2
}
