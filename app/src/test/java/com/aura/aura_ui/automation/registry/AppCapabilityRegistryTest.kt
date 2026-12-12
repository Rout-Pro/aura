package com.aura.aura_ui.automation.registry

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCapabilityRegistryTest {

    @Test
    fun `android category wins when declared`() {
        assertEquals(
            AppCategory.SOCIAL,
            AppCapabilityRegistry.categorize("com.example.x", "X", ApplicationInfo.CATEGORY_SOCIAL, false),
        )
        assertEquals(
            AppCategory.VIDEO,
            AppCapabilityRegistry.categorize("com.example.x", "X", ApplicationInfo.CATEGORY_VIDEO, false),
        )
    }

    @Test
    fun `keyword heuristic when undeclared`() {
        assertEquals(
            AppCategory.MESSAGING,
            AppCapabilityRegistry.categorize("com.whatsapp", "WhatsApp", -1, false),
        )
        assertEquals(
            AppCategory.BROWSER,
            AppCapabilityRegistry.categorize("com.android.chrome", "Chrome", -1, true),
        )
        assertEquals(
            AppCategory.AI,
            AppCapabilityRegistry.categorize("com.openai.chatgpt", "ChatGPT", -1, false),
        )
        assertEquals(
            AppCategory.SYSTEM,
            AppCapabilityRegistry.categorize("com.oem.tool", "Tool", -1, true),
        )
        assertEquals(
            AppCategory.OTHER,
            AppCapabilityRegistry.categorize("com.example.thing", "Thing", -1, false),
        )
    }

    @Test
    fun `known apps carry actions and aliases, camera is launch-only`() {
        val insta = KnownApps.forPackage("com.instagram.android")!!
        assertTrue("insta" in insta.aliases)
        assertTrue(insta.actions.any { it.id == "open_reels" })
        assertTrue(insta.actions.any { it.id == "like" })

        // No capture capability exists anywhere in the catalog.
        val camera = KnownApps.forPackage("com.android.camera")!!
        assertTrue(camera.actions.isEmpty())

        // WhatsApp is navigation-only: no read action, send needs confirmation.
        val whatsapp = KnownApps.forPackage("com.whatsapp")!!
        assertTrue(whatsapp.actions.none { it.id.contains("read") })
        assertTrue(whatsapp.actions.single { it.id == "send" }.requiresConfirmation)

        assertNull(KnownApps.forPackage("com.unknown.app"))
    }
}
