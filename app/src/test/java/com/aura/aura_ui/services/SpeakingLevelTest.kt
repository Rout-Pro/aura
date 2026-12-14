package com.aura.aura_ui.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The speaking-level RMS that drives the character Orb's lip-sync from
 * real Piper PCM: silence is zero, louder PCM reads louder, and the
 * result always stays inside 0f..1f.
 */
class SpeakingLevelTest {

    @Test
    fun `silence and empty input read zero`() {
        assertEquals(0f, pcmLevelRms(FloatArray(1024), 0, 1024), 0.001f)
        assertEquals(0f, pcmLevelRms(FloatArray(0), 0, 0), 0.001f)
        assertEquals(0f, pcmLevelRms(FloatArray(16), 0, 0), 0.001f)
    }

    @Test
    fun `louder pcm reads louder and clamps at one`() {
        val quiet = FloatArray(1024) { 0.05f }
        val speech = FloatArray(1024) { 0.25f }
        val loud = FloatArray(1024) { 0.9f }
        val quietLevel = pcmLevelRms(quiet, 0, quiet.size)
        val speechLevel = pcmLevelRms(speech, 0, speech.size)
        val loudLevel = pcmLevelRms(loud, 0, loud.size)
        assertTrue(quietLevel > 0f)
        assertTrue(speechLevel > quietLevel)
        assertTrue(loudLevel > speechLevel)
        assertEquals(1f, loudLevel, 0.001f)
        // Typical speech RMS lands mid-range, not pinned or invisible.
        assertTrue(speechLevel in 0.4f..0.85f)
    }

    @Test
    fun `window offset and length are respected and clamped`() {
        val samples = FloatArray(2048) { if (it < 1024) 0f else 0.5f }
        assertEquals(0f, pcmLevelRms(samples, 0, 1024), 0.001f)
        assertTrue(pcmLevelRms(samples, 1024, 1024) > 0.5f)
        // Over-long windows clamp to the array instead of crashing.
        assertTrue(pcmLevelRms(samples, 2000, 100_000) in 0f..1f)
        assertEquals(0f, pcmLevelRms(samples, 5000, 100), 0.001f)
    }
}
