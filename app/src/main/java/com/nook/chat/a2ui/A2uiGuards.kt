package com.nook.chat.a2ui

/**
 * Last line of defence against cards that shouldn't be shown: copies of a
 * prompt template, and the same card repeated later in a chat.
 */
object A2uiGuards {
    /** Filler from the first prompt version; already-saved chats may contain it. */
    private val legacyTemplateTexts = setOf("title", "short detail", "tell me more", "tell me more about the title")
    private val placeholder = Regex("^<[^<>]{1,60}>$")
    private val whitespace = Regex("\\s+")

    /** All user-visible strings in the surface, plus button prompts. */
    fun texts(surface: A2uiSurface): List<String> {
        val out = mutableListOf<String>()
        fun visit(node: A2uiNode?) {
            when (node) {
                null -> Unit
                is A2uiText -> out += node.text
                is A2uiButton -> {
                    out += node.label
                    node.action.context["prompt"]?.let(out::add)
                }
                is A2uiCard -> visit(node.child)
                is A2uiColumn -> node.children.forEach(::visit)
                is A2uiRow -> node.children.forEach(::visit)
                is A2uiList -> node.children.forEach(::visit)
                is A2uiDivider -> Unit
            }
        }
        visit(surface.root)
        return out.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** True when the card has no real content, or at least half of it is template filler. */
    fun isTemplateEcho(surface: A2uiSurface): Boolean {
        val texts = texts(surface).map { it.lowercase() }
        if (texts.isEmpty()) return true
        val filler = texts.count { it in legacyTemplateTexts || placeholder.matches(it) }
        return filler * 2 >= texts.size
    }

    /** Content fingerprint used to spot the same card repeated in one chat. */
    fun signature(surface: A2uiSurface): String =
        texts(surface).joinToString("\u0001") { it.lowercase().replace(whitespace, " ") }
}
