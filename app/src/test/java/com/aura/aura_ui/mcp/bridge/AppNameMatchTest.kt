package com.aura.aura_ui.mcp.bridge

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNameMatchTest {

    private val maps = "Maps" to "com.google.android.apps.maps"
    private val google = "Google" to "com.google.android.googlequicksearchbox"

    private fun score(query: String, app: Pair<String, String>) = AppNameMatch.score(query, app.first, app.second)

    @Test fun `"Google Maps" finds the app labelled Maps - its package supplies the brand`() {
        // 2026-09-24 Maps run: launch_app("Google Maps") failed because only the label was checked.
        assertTrue(score("Google Maps", maps) > 0)
        assertEquals("Google alone does not say maps", 0, score("Google Maps", google))
    }

    @Test fun `the old tiers still rank above a word match`() {
        assertEquals(100, score("maps", maps))
        assertTrue(score("Maps", maps) > score("google maps", maps))
        assertTrue("a word match beats a bare package substring", score("google maps", maps) > score("apps.ma", maps))
        assertEquals(40, score("apps.ma", maps))
    }

    @Test fun `blank query matches nothing`() {
        assertEquals(0, score("  ", maps))
    }

    @Test fun `words covered counts the goal words an app accounts for`() {
        val goal = "Open Google Maps and add stops"
        assertEquals(2, AppNameMatch.wordsCovered(goal, maps.first, maps.second))
        assertEquals(1, AppNameMatch.wordsCovered(goal, google.first, google.second))
    }

    @Test fun `spoken near misses still find the app`() {
        assertTrue(score("whats app", "WhatsApp" to "com.whatsapp") > 0)
        assertTrue(score("watsapp", "WhatsApp" to "com.whatsapp") > 0)
        assertTrue(score("instgram", "Instagram" to "com.instagram.android") > 0)
        assertTrue(score("you tube", "YouTube" to "com.google.android.youtube") > 0)
        assertTrue(score("spotfy", "Spotify" to "com.spotify.music") > 0)
    }

    @Test fun `fuzzy never beats exact and short names do not fuzzy match`() {
        assertTrue(
            score("whatsapp", "WhatsApp" to "com.whatsapp") >
                score("watsapp", "WhatsApp" to "com.whatsapp"),
        )
        assertEquals(0, score("gpay", "PhonePe" to "com.phonepe.app"))
        assertEquals(0, score("telegram", "WhatsApp" to "com.whatsapp"))
    }

    @Test fun `substring needs a word boundary for the strong tier`() {
        // "app" inside WhatsApp is mid-word: weak 30, below the registry's
        // match threshold, so "app kholo" launches nothing.
        assertEquals(30, score("app", "WhatsApp" to "com.whatsapp"))
        // "max" stands as its own word in the label: strong tier.
        assertEquals(60, score("max", "Free Fire MAX" to "com.dts.freefiremax"))
        // Short fragments do not match package segments either
        // (com.google.android.apps.* contains "app" everywhere).
        assertEquals(0, score("app", "Gemini" to "com.google.android.apps.bard"))
    }

    @Test fun `transpositions cost one edit`() {
        assertTrue(score("gamil", "Gmail" to "com.google.android.gm") > 0)
        assertTrue(score("instagarm", "Instagram" to "com.instagram.android") > 0)
        assertTrue(score("whatsppa", "WhatsApp" to "com.whatsapp") > 0)
        assertEquals(1, AppNameMatch.editDistance("gamil", "gmail", 2))
    }

    @Test fun `devanagari query matches roman label`() {
        assertEquals(100, score("इंस्टाग्राम", "Instagram" to "com.instagram.android"))
        assertEquals(100, score("यूट्यूब", "YouTube" to "com.google.android.youtube"))
    }
}
