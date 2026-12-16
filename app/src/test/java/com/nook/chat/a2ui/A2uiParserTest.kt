package com.nook.chat.a2ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A2uiParserTest {

    @Test
    fun parsesV09FlatComponentsIntoTree() {
        val payload = """
            {"version":"v0.9","updateComponents":{"surfaceId":"s1","components":[
              {"id":"root","component":"Card","child":"col"},
              {"id":"col","component":"Column","children":["h","p"]},
              {"id":"h","component":"Text","text":"Tea vs coffee","variant":"h3"},
              {"id":"p","component":"Text","text":"Tea has less caffeine."}
            ]}}
        """.trimIndent()

        val surface = A2uiParser.parse(payload)

        assertNotNull(surface)
        assertEquals("s1", surface!!.surfaceId)
        val card = surface.root as A2uiCard
        val column = card.child as A2uiColumn
        assertEquals(2, column.children.size)
        val heading = column.children[0] as A2uiText
        assertEquals("Tea vs coffee", heading.text)
        assertEquals(TextVariant.H3, heading.variant)
    }

    @Test
    fun parsesV08WrappedComponentsWithBeginRendering() {
        val payload = """
            [
              {"surfaceUpdate":{"surfaceId":"main","components":[
                {"id":"main-column","component":{"Column":{"children":{"explicitList":["title"]}}}},
                {"id":"title","component":{"Text":{"text":{"literalString":"Dashboard"},"usageHint":"h1"}}}
              ]}},
              {"beginRendering":{"surfaceId":"main","root":"main-column"}}
            ]
        """.trimIndent()

        val surface = A2uiParser.parse(payload)!!
        val column = surface.root as A2uiColumn
        val title = column.children.single() as A2uiText
        assertEquals("Dashboard", title.text)
        assertEquals(TextVariant.H1, title.variant)
    }

    @Test
    fun resolvesDataModelPathBindings() {
        val payload = """
            {"updateDataModel":{"surfaceId":"main","path":"/","value":{"user":{"name":"Asha"}}}}
            {"updateComponents":{"surfaceId":"main","components":[
              {"id":"root","component":"Text","text":{"path":"/user/name"}}
            ]}}
        """.trimIndent()

        val root = A2uiParser.parse(payload)!!.root as A2uiText
        assertEquals("Asha", root.text)
    }

    @Test
    fun buttonUsesChildTextAsLabelAndContextPromptAsFollowUp() {
        val payload = """
            {"updateComponents":{"surfaceId":"s","components":[
              {"id":"root","component":"Button","child":"lbl","primary":true,
               "action":{"event":{"name":"ask","context":{"prompt":"Tell me more about tea"}}}},
              {"id":"lbl","component":"Text","text":"More"}
            ]}}
        """.trimIndent()

        val button = A2uiParser.parse(payload)!!.root as A2uiButton
        assertEquals("More", button.label)
        assertTrue(button.primary)
        assertEquals("Tell me more about tea", button.action.followUpPrompt)
        assertEquals("root", button.action.sourceComponentId)
    }

    @Test
    fun v08ActionContextListIsRead() {
        val payload = """
            {"surfaceUpdate":{"components":[
              {"id":"root","component":{"Button":{"child":"t","action":{"name":"confirm",
                "context":[{"key":"prompt","value":{"literalString":"Yes, book it"}}]}}}},
              {"id":"t","component":{"Text":{"text":{"literalString":"Confirm"}}}}
            ]}}
        """.trimIndent()

        val button = A2uiParser.parse(payload)!!.root as A2uiButton
        assertEquals("Yes, book it", button.action.followUpPrompt)
    }

    @Test
    fun actionWithoutPromptFallsBackToHumanizedName() {
        val action = A2uiAction(name = "show_recipe")
        assertEquals("Show recipe", action.followUpPrompt)
    }

    @Test
    fun rootFallsBackToFirstUnreferencedComponent() {
        val payload = """
            {"updateComponents":{"components":[
              {"id":"a","component":"Text","text":"child"},
              {"id":"wrapper","component":"Column","children":["a"]}
            ]}}
        """.trimIndent()

        val root = A2uiParser.parse(payload)!!.root
        assertEquals("wrapper", root.id)
    }

    @Test
    fun cyclesAreBrokenInsteadOfOverflowing() {
        val payload = """
            {"updateComponents":{"components":[
              {"id":"root","component":"Column","children":["loop"]},
              {"id":"loop","component":"Column","children":["root","t"]},
              {"id":"t","component":"Text","text":"ok"}
            ]}}
        """.trimIndent()

        val root = A2uiParser.parse(payload)!!.root as A2uiColumn
        val loop = root.children.single() as A2uiColumn
        assertEquals(listOf("t"), loop.children.map { it.id })
    }

    @Test
    fun unknownComponentsAreDroppedAndMissingChildrenIgnored() {
        val payload = """
            {"updateComponents":{"components":[
              {"id":"root","component":"Column","children":["v","t","missing"]},
              {"id":"v","component":"Video","url":"https://example.com/x.mp4"},
              {"id":"t","component":"Text","text":"kept"}
            ]}}
        """.trimIndent()

        val root = A2uiParser.parse(payload)!!.root as A2uiColumn
        assertEquals(listOf("t"), root.children.map { it.id })
    }

    @Test
    fun malformedJsonReturnsNull() {
        assertNull(A2uiParser.parse("""{"updateComponents": {"components": [ {"id": "root", """))
        assertNull(A2uiParser.parse("not json at all"))
        assertNull(A2uiParser.parse("""{"updateComponents":{"components":[]}}"""))
    }
}
