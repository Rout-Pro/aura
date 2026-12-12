package com.aura.aura_ui.presentation.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/** Daily Briefing labels: durations and reminder due times. */
class DailyBriefingFormatTest {

    private fun at(hour: Int, minute: Int = 0): Long = Calendar.getInstance().apply {
        set(2026, Calendar.DECEMBER, 12, hour, minute, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    @Test fun `durations`() {
        assertEquals("0m", formatDuration(0L))
        assertEquals("45m", formatDuration(45 * 60_000L))
        assertEquals("2h", formatDuration(2 * 60 * 60_000L))
        assertEquals("3h 12m", formatDuration((3 * 60 + 12) * 60_000L))
    }

    @Test fun `reminder labels`() {
        val now = at(18)
        assertTrue(reminderTimeLabel(at(19, 30), now).startsWith("today "))
        assertTrue(reminderTimeLabel(at(19, 30) + 24 * 60 * 60_000L, now).startsWith("tomorrow "))
        assertTrue(reminderTimeLabel(at(9), now).startsWith("overdue"))
        assertTrue(reminderTimeLabel(at(9) + 3 * 24 * 60 * 60_000L, now).startsWith("15 Dec"))
    }
}
