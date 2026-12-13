package com.aura.aura_ui.voice.neural

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class TtsHistoryTest {

    private val ctx: Context = RuntimeEnvironment.getApplication()

    @Before
    fun reset() {
        TtsHistory.setEnabled(ctx, false)
        TtsHistory.clear(ctx)
    }

    @Test
    fun `nothing is recorded until the user opts in`() {
        assertFalse(TtsHistory.isEnabled(ctx))
        assertFalse(TtsHistory.record(ctx, "ElevenLabs", "Rachel", 42, 3_000, nowMs = 1_000))
        assertTrue(TtsHistory.entries(ctx).isEmpty())

        TtsHistory.setEnabled(ctx, true)
        assertTrue(TtsHistory.record(ctx, "ElevenLabs", "Rachel", 42, 3_000, nowMs = 1_000))
        val entries = TtsHistory.entries(ctx)
        assertEquals(1, entries.size)
        assertEquals(
            TtsHistory.Entry(1_000, "ElevenLabs", "Rachel", 42, 3_000),
            entries.first(),
        )
    }

    @Test
    fun `newest first, capped at fifty, delete and clear work`() {
        TtsHistory.setEnabled(ctx, true)
        repeat(60) { i ->
            TtsHistory.record(ctx, "Piper", "voice", i, 100, nowMs = i.toLong())
        }
        val entries = TtsHistory.entries(ctx)
        assertEquals(TtsHistory.MAX_ENTRIES, entries.size)
        assertEquals(59L, entries.first().timestampMs)
        assertEquals(10L, entries.last().timestampMs)

        assertTrue(TtsHistory.delete(ctx, entries.first()))
        assertEquals(58L, TtsHistory.entries(ctx).first().timestampMs)
        assertFalse(TtsHistory.delete(ctx, entries.first()))

        TtsHistory.clear(ctx)
        assertTrue(TtsHistory.entries(ctx).isEmpty())
        assertTrue(TtsHistory.isEnabled(ctx))
    }

    @Test
    fun `turning history off erases what was collected`() {
        TtsHistory.setEnabled(ctx, true)
        TtsHistory.record(ctx, "ElevenLabs", "Bella", 10, 500, nowMs = 5)
        assertEquals(1, TtsHistory.entries(ctx).size)
        TtsHistory.setEnabled(ctx, false)
        assertTrue(TtsHistory.entries(ctx).isEmpty())
    }

    @Test
    fun `stored form holds metadata only and survives a round trip`() {
        val entry = TtsHistory.Entry(123, "ElevenLabs", "Rachel", 42, 3_000)
        val json = TtsHistory.encode(listOf(entry))
        assertEquals(listOf(entry), TtsHistory.decode(json))
        // No text/audio-shaped field exists in the stored form.
        assertFalse(json.contains("text"))
        assertFalse(json.contains("audio"))
    }

    @Test
    fun `corrupt storage decodes to empty and values are sanitized`() {
        assertTrue(TtsHistory.decode(null).isEmpty())
        assertTrue(TtsHistory.decode("").isEmpty())
        assertTrue(TtsHistory.decode("not json").isEmpty())
        assertTrue(TtsHistory.decode("[{\"t\":1},42]").size == 1)

        val dirty = TtsHistory.sanitize(
            TtsHistory.Entry(1, "  ElevenLabs  ", "x".repeat(200), -5, -9),
        )
        assertEquals("ElevenLabs", dirty.engine)
        assertEquals(64, dirty.voice.length)
        assertEquals(0, dirty.charCount)
        assertEquals(0L, dirty.durationMs)
    }
}
