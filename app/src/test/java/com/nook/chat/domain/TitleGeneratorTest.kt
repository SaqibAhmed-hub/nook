package com.nook.chat.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TitleGeneratorTest {
    @Test
    fun shortPromptIsUsedAsIs() {
        assertEquals("Plan a picnic", TitleGenerator.from("  Plan a   picnic \n second line", hasImage = false))
    }

    @Test
    fun longPromptIsCutAtWordBoundary() {
        val title = TitleGenerator.from("Explain the difference between supervised and unsupervised learning", false)
        assertTrue(title.endsWith("…"))
        assertTrue(title.length <= 41)
        assertEquals("Explain the difference between…", title)
    }

    @Test
    fun imageOnlyPromptGetsPhotoTitle() {
        assertEquals("Photo question", TitleGenerator.from("", hasImage = true))
    }
}
