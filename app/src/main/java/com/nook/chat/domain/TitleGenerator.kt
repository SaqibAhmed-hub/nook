package com.nook.chat.domain

object TitleGenerator {
    private const val MAX_LENGTH = 40

    fun from(prompt: String, hasImage: Boolean): String {
        val firstLine = prompt.lineSequence().firstOrNull { it.isNotBlank() }
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()
        if (firstLine.isEmpty()) return if (hasImage) "Photo question" else "New chat"
        if (firstLine.length <= MAX_LENGTH) return firstLine
        val cut = firstLine.take(MAX_LENGTH)
        val lastSpace = cut.lastIndexOf(' ')
        val base = if (lastSpace > MAX_LENGTH / 2) cut.substring(0, lastSpace) else cut
        return base.trimEnd(',', '.', ';', ':', ' ') + "…"
    }
}
