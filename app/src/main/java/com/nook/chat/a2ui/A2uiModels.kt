package com.nook.chat.a2ui

/**
 * Render tree for the subset of the A2UI basic catalog Nook supports.
 * The parser turns A2UI's flat, id-referenced component list into this tree.
 */
sealed interface A2uiNode {
    val id: String
}

enum class TextVariant { H1, H2, H3, H4, H5, BODY, CAPTION;
    companion object {
        fun from(value: String?): TextVariant = when (value?.lowercase()) {
            "h1" -> H1; "h2" -> H2; "h3" -> H3; "h4" -> H4; "h5" -> H5
            "caption" -> CAPTION
            else -> BODY
        }
    }
}

data class A2uiText(override val id: String, val text: String, val variant: TextVariant = TextVariant.BODY) : A2uiNode
data class A2uiColumn(override val id: String, val children: List<A2uiNode>) : A2uiNode
data class A2uiRow(override val id: String, val children: List<A2uiNode>) : A2uiNode
data class A2uiList(override val id: String, val children: List<A2uiNode>, val horizontal: Boolean = false) : A2uiNode
data class A2uiCard(override val id: String, val child: A2uiNode?) : A2uiNode
data class A2uiDivider(override val id: String) : A2uiNode
data class A2uiButton(
    override val id: String,
    val label: String,
    val action: A2uiAction,
    val primary: Boolean = false,
) : A2uiNode

data class A2uiAction(
    val name: String,
    val context: Map<String, String> = emptyMap(),
    val sourceComponentId: String = "",
) {
    /** The message sent to the model when the user taps the button. */
    val followUpPrompt: String
        get() = context["prompt"] ?: context["query"] ?: context["text"] ?: context["message"]
            ?: name.replace('_', ' ').replace('-', ' ').trim().replaceFirstChar { it.uppercase() }
}

data class A2uiSurface(val surfaceId: String, val root: A2uiNode)
