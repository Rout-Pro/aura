package com.aura.aura_ui.ui.theme

import com.aura.aura_ui.presence.character.LipSync
import com.aura.aura_ui.presence.character.LipSyncSmoother
import com.aura.aura_ui.presentation.components.AuraOrbState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbThemeAndLipSyncTest {

    @Test fun `character is the default and unknown values fall back to it`() {
        assertEquals(OrbTheme.CHARACTER, OrbTheme.fromStored(null))
        assertEquals(OrbTheme.CHARACTER, OrbTheme.fromStored(""))
        assertEquals(OrbTheme.CHARACTER, OrbTheme.fromStored("something-else"))
        assertEquals(OrbTheme.CLASSIC, OrbTheme.fromStored("CLASSIC"))
        assertEquals(OrbTheme.HUD_REACTOR, OrbTheme.fromStored("HUD_REACTOR"))
        assertEquals(OrbTheme.CHARACTER, OrbTheme.entries.first())
    }

    @Test fun `hud ring listening colour is green`() {
        val green = hudRingColor(AuraOrbState.LISTENING)
        assertTrue(green.green > green.red && green.green > green.blue)
        // Every state has its own colour so state reads without text.
        val colours = AuraOrbState.entries.map { hudRingColor(it) }.toSet()
        assertEquals(AuraOrbState.entries.size, colours.size)
    }

    @Test fun `mouth follows voice level only while speaking`() {
        assertEquals(0f, LipSync.mouthOpenForLevel(1f, speaking = false), 0.001f)
        val quiet = LipSync.mouthOpenForLevel(0f, speaking = true)
        val mid = LipSync.mouthOpenForLevel(0.25f, speaking = true)
        val loud = LipSync.mouthOpenForLevel(1f, speaking = true)
        assertTrue(quiet in 0.1f..0.3f)
        assertTrue(mid > quiet)
        assertTrue(loud > mid && loud <= 1f)
        // Out-of-range levels are clamped, never explode the drawing.
        assertEquals(loud, LipSync.mouthOpenForLevel(5f, speaking = true), 0.001f)
        assertEquals(quiet, LipSync.mouthOpenForLevel(-2f, speaking = true), 0.001f)
    }

    @Test fun `smoother attacks fast releases slow and settles shut`() {
        val smoother = LipSyncSmoother()
        val opened = smoother.next(1f, speaking = true)
        assertTrue(opened > 0.3f)
        var value = opened
        repeat(10) { value = smoother.next(1f, speaking = true) }
        assertTrue(value > 0.85f)
        // One silent frame does not snap the mouth shut.
        val closing = smoother.next(0f, speaking = true)
        assertTrue(closing > 0.5f)
        repeat(30) { value = smoother.next(0f, speaking = false) }
        assertEquals(0f, value, 0.001f)
    }
}
