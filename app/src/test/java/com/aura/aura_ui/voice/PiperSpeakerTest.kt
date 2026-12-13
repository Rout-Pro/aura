package com.aura.aura_ui.voice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PiperSpeakerTest {

    @Test
    fun `volume scales samples and never clips`() {
        val input = floatArrayOf(0.5f, -0.5f, 1.0f, -1.0f, 0f)
        assertArrayEquals(
            floatArrayOf(0.25f, -0.25f, 0.5f, -0.5f, 0f),
            PiperSpeaker.scaleSamples(input, 0.5f),
            0.0001f,
        )
        // Out-of-range volume is clamped, and hot samples stay inside [-1, 1].
        val hot = PiperSpeaker.scaleSamples(floatArrayOf(2.0f, -2.0f), 5.0f)
        assertArrayEquals(floatArrayOf(1.0f, -1.0f), hot, 0.0001f)
        assertArrayEquals(
            floatArrayOf(0f, 0f),
            PiperSpeaker.scaleSamples(floatArrayOf(0.9f, -0.9f), 0f),
            0.0001f,
        )
        // Input is not mutated (cached audio must stay at full level).
        assertArrayEquals(floatArrayOf(0.5f, -0.5f, 1.0f, -1.0f, 0f), input, 0.0001f)
    }

    @Test
    fun `pause silence is real zero samples of the right length`() {
        val silence = PiperSpeaker.silenceSamples(sampleRate = 22_050, pauseMs = 500)
        assertEquals(22_050 / 2, silence.size)
        assertTrue(silence.all { it == 0f })
        assertEquals(0, PiperSpeaker.silenceSamples(22_050, 0).size)
        assertEquals(0, PiperSpeaker.silenceSamples(22_050, -100).size)
        // Absurd pauses are capped at 10 s rather than buffering minutes of zeros.
        assertEquals(22_050 * 10, PiperSpeaker.silenceSamples(22_050, 60_000).size)
    }
}
