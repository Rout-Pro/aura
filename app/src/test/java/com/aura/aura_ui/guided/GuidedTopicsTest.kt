package com.aura.aura_ui.guided

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v19 show-me-how (Team J): topic matching + teaching-intent gate. */
class GuidedTopicsTest {

    @Test
    fun `text size teach request matches`() {
        val request = "text size bada karna sikhao"
        assertTrue(GuidedTopics.isTeachRequest(request))
        assertEquals("text_size", GuidedTopics.match(request)?.id)
    }

    @Test
    fun `hinglish variants match their topics`() {
        assertEquals("wifi", GuidedTopics.match("wifi se judna sikhao")?.id)
        assertEquals("battery_saver", GuidedTopics.match("battery saver on karna sikha do")?.id)
        assertEquals("dark_mode", GuidedTopics.match("dark mode kaise karu")?.id)
        assertEquals("bluetooth", GuidedTopics.match("earbuds jodna sikhao")?.id)
        assertEquals("language", GuidedTopics.match("phone ki bhasha badalna sikhao")?.id)
    }

    @Test
    fun `do it for me is not a teach request`() {
        // The lesson must never hijack a plain command.
        assertFalse(GuidedTopics.isTeachRequest("wifi on kar do"))
        assertFalse(GuidedTopics.isTeachRequest("brightness badha do"))
        assertFalse(GuidedTopics.isTeachRequest("text size bada kar do"))
    }

    @Test
    fun `unknown topic does not match`() {
        assertNull(GuidedTopics.match("rocket banana sikhao"))
        assertNull(GuidedTopics.match(""))
    }

    @Test
    fun `every topic has a page labels and steps`() {
        for (topic in GuidedTopics.all) {
            assertTrue(topic.id, topic.settingsAction.isNotBlank())
            assertTrue(topic.id, topic.targetLabels.isNotEmpty())
            assertTrue(topic.id, topic.spokenSteps.isNotBlank())
            assertTrue(topic.id, topic.aliases.isNotEmpty())
        }
        assertEquals(
            GuidedTopics.all.size,
            GuidedTopics.all.map { it.id }.distinct().size,
        )
    }

    @Test
    fun `settings package check`() {
        assertTrue(GuidedMode.isSettingsPackage("com.android.settings"))
        assertTrue(GuidedMode.isSettingsPackage("com.miui.settings"))
        assertFalse(GuidedMode.isSettingsPackage("com.whatsapp"))
        assertFalse(GuidedMode.isSettingsPackage("com.aura.aura_ui"))
    }
}
