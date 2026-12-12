package com.aura.aura_ui.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Quick Notes persistence encoding: round-trip, junk tolerance, cap. */
class QuickNotesStoreTest {

    @Test fun `encode then decode round-trips newest first`() {
        val notes = listOf(
            QuickNote(id = "b", text = "Call the bank", atEpochMs = 2_000L),
            QuickNote(id = "a", text = "Buy milk", atEpochMs = 1_000L),
        )
        assertEquals(notes, QuickNotesStore.decode(QuickNotesStore.encode(notes)))
    }

    @Test fun `decode skips malformed entries and survives junk`() {
        val raw = """[{"id":"x","t":"Keep me","at":5},{"id":"","t":"no id","at":6},""" +
            """{"id":"y","t":"  ","at":7},{"id":"z","t":"no time","at":0},42]"""
        assertEquals(
            listOf(QuickNote(id = "x", text = "Keep me", atEpochMs = 5L)),
            QuickNotesStore.decode(raw),
        )
        assertTrue(QuickNotesStore.decode("not json").isEmpty())
        assertTrue(QuickNotesStore.decode("[]").isEmpty())
    }

    @Test fun `decode caps at MAX_STORED`() {
        val many = (1..QuickNotesStore.MAX_STORED + 10).map {
            QuickNote(id = "n$it", text = "Note $it", atEpochMs = it.toLong())
        }
        assertEquals(QuickNotesStore.MAX_STORED, QuickNotesStore.decode(QuickNotesStore.encode(many)).size)
    }
}
