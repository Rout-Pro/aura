package com.aura.aura_ui.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Home's "Aaj ki baatein" time labels. */
class RecentCommandTimeTest {

    private val now: Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 12, 18, 0, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun `just now and minutes`() {
        assertEquals("abhi", RecentCommandTime.label(now - 30_000L, now))
        assertEquals("5 min pehle", RecentCommandTime.label(now - 5 * 60_000L, now))
    }

    @Test fun `hours`() {
        assertEquals("1 ghanta pehle", RecentCommandTime.label(now - 70 * 60_000L, now))
        assertEquals("3 ghante pehle", RecentCommandTime.label(now - 3 * 60 * 60_000L, now))
    }

    @Test fun `earlier today shows clock time`() {
        val label = RecentCommandTime.label(now - 8 * 60 * 60_000L, now)
        assertTrue(label, label.startsWith("aaj "))
    }

    @Test fun `yesterday and older`() {
        val yesterday = RecentCommandTime.label(now - 26 * 60 * 60_000L, now)
        assertTrue(yesterday, yesterday.startsWith("kal "))
        val older = RecentCommandTime.label(now - 4 * 24 * 60 * 60_000L, now)
        assertTrue(older, older.startsWith("8 Dec"))
    }
}
