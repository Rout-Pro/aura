package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v23 listening range: farther = softer VAD threshold, longer pause, easier wake. */
class ListeningRangeTest {

    @Test fun `farther range lowers every real threshold`() {
        val near = ListeningRange.NEAR
        val room = ListeningRange.ROOM
        val far = ListeningRange.ACROSS_ROOM
        assertTrue(far.vadThresholdScale < room.vadThresholdScale)
        assertTrue(room.vadThresholdScale < near.vadThresholdScale)
        assertTrue(far.silenceFrames > room.silenceFrames)
        assertTrue(room.silenceFrames > near.silenceFrames)
        assertTrue(far.recognizerSilenceMs > room.recognizerSilenceMs)
        assertTrue(far.wakeThreshold < room.wakeThreshold)
        assertTrue(room.wakeThreshold < near.wakeThreshold)
    }

    @Test fun `sensitivity fine-tunes the vad scale around neutral`() {
        val room = ListeningRange.ROOM
        assertEquals(room.vadThresholdScale, room.effectiveVadScale(50), 0.001f)
        assertTrue(room.effectiveVadScale(100) < room.effectiveVadScale(50))
        assertTrue(room.effectiveVadScale(0) > room.effectiveVadScale(50))
        // Clamped, never absurd in either direction.
        assertTrue(ListeningRange.ACROSS_ROOM.effectiveVadScale(100) >= 0.15f)
        assertTrue(ListeningRange.NEAR.effectiveVadScale(0) <= 2.0f)
        assertEquals(
            ListeningRange.ROOM.effectiveVadScale(100),
            ListeningRange.ROOM.effectiveVadScale(500),
            0.001f,
        )
    }

    @Test fun `vad actually hears softer speech at far range`() {
        // A quiet frame: RMS energy ~250 (below Near's dynamic threshold,
        // above Across-the-room's scaled threshold).
        val quiet = ByteArray(3200) { i ->
            val sample = if ((i / 2) % 2 == 0) 250 else -250
            if (i % 2 == 0) (sample and 0xFF).toByte() else (sample shr 8).toByte()
        }
        val nearVad = SimpleVAD().apply { thresholdScale = ListeningRange.NEAR.vadThresholdScale }
        val farVad = SimpleVAD().apply {
            thresholdScale = ListeningRange.ACROSS_ROOM.vadThresholdScale
        }
        var nearSpeech = false
        var farSpeech = false
        repeat(10) {
            nearSpeech = nearVad.isSpeech(quiet, quiet.size)
            farSpeech = farVad.isSpeech(quiet, quiet.size)
        }
        assertTrue("far range must count the quiet voice as speech", farSpeech)
        assertTrue("near range must not count it", !nearSpeech)
    }
}
