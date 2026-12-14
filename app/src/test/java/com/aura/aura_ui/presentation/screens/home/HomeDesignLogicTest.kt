package com.aura.aura_ui.presentation.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure Home logic: health-banner routing, Orb hint, Try Saying entries. */
class HomeDesignLogicTest {

    @Test
    fun `accessibility issue goes straight to system settings`() {
        val health = HomeHealth(
            accessibilityEnabled = false,
            overlayGranted = true,
            micGranted = true,
        )
        assertEquals(
            HomeHealthFixTarget.ACCESSIBILITY_SYSTEM_SETTINGS,
            homeHealthFixTarget(health),
        )
        // Accessibility wins even when other permissions are also broken:
        // it is the first issue the banner names.
        val allBroken = HomeHealth(
            accessibilityEnabled = false,
            overlayGranted = false,
            micGranted = false,
        )
        assertEquals(
            HomeHealthFixTarget.ACCESSIBILITY_SYSTEM_SETTINGS,
            homeHealthFixTarget(allBroken),
        )
    }

    @Test
    fun `overlay or mic issue keeps the in-app check permissions route`() {
        assertEquals(
            HomeHealthFixTarget.CHECK_PERMISSIONS,
            homeHealthFixTarget(
                HomeHealth(accessibilityEnabled = true, overlayGranted = false, micGranted = true),
            ),
        )
        assertEquals(
            HomeHealthFixTarget.CHECK_PERMISSIONS,
            homeHealthFixTarget(
                HomeHealth(accessibilityEnabled = true, overlayGranted = true, micGranted = false),
            ),
        )
    }

    @Test
    fun `orb hint never claims tap pauses`() {
        assertEquals("Tap the Orb to end the session", orbHintText(sessionActive = true))
        assertTrue(orbHintText(sessionActive = false).isNotBlank())
        assertTrue(!orbHintText(sessionActive = true).contains("pause", ignoreCase = true))
        assertTrue(!orbHintText(sessionActive = false).contains("pause", ignoreCase = true))
    }

    @Test
    fun `try saying is exactly the three fixed apps in order`() {
        assertEquals(
            listOf("WhatsApp", "YouTube", "Instagram"),
            TRY_SAYING_APPS.map { it.label },
        )
        assertEquals(
            listOf(
                "Message on WhatsApp that I'm on my way",
                "Play lo-fi music and set a 25 minute focus timer",
                "Open my latest reels insights",
            ),
            TRY_SAYING_APPS.map { it.prompt },
        )
    }

    @Test
    fun `try saying line rotates through the examples and wraps`() {
        assertEquals(0, trySayingIndexAt(0, 3))
        assertEquals(1, trySayingIndexAt(1, 3))
        assertEquals(2, trySayingIndexAt(2, 3))
        assertEquals(0, trySayingIndexAt(3, 3))
        assertEquals(2, trySayingIndexAt(101, 3))
        assertEquals(-1, trySayingIndexAt(0, 0))
    }

    @Test
    fun `try saying prompts carry no hardcoded contact name and packages are sane`() {
        TRY_SAYING_APPS.forEach { app ->
            assertTrue(app.prompt.isNotBlank())
            assertTrue(!app.prompt.contains("Rahul"))
            assertTrue(app.packages.isNotEmpty())
            assertTrue(app.packages.all { it.contains('.') })
        }
        val packages = TRY_SAYING_APPS.flatMap { it.packages }
        assertEquals(packages.size, packages.toSet().size)
        val ids = TRY_SAYING_APPS.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }
}
