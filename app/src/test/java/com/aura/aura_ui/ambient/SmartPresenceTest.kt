package com.aura.aura_ui.ambient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SmartPresenceTest {
    private val utc = ZoneId.of("UTC")

    // Monday 14 Dec 2026.
    private fun at(hour: Int, minute: Int = 0, dayOfMonth: Int = 14): Long =
        ZonedDateTime.of(2026, 12, dayOfMonth, hour, minute, 0, 0, utc)
            .toInstant().toEpochMilli()

    @Test fun `manual state applies when nothing else is set`() {
        val settings = PresenceSettings(manualState = PresenceState.BUSY)
        val result = SmartPresence.resolve(settings, at(10), utc)
        assertEquals(PresenceState.BUSY, result.state)
        assertEquals(PresenceSource.MANUAL, result.source)
    }

    @Test fun `user override always wins over schedule and quiet hours`() {
        val settings = PresenceSettings(
            manualState = PresenceState.AVAILABLE,
            quietHoursEnabled = true,
            quietStartMinute = 22 * 60,
            quietEndMinute = 7 * 60,
            schedules = listOf(
                PresenceSchedule("s1", PresenceState.FOCUS.name, 0, 23 * 60 + 59),
            ),
        ).withOverride(PresenceState.AVAILABLE, untilEpochMs = at(23, 30))
        val result = SmartPresence.resolve(settings, at(23), utc)
        assertEquals(PresenceState.AVAILABLE, result.state)
        assertEquals(PresenceSource.OVERRIDE, result.source)
    }

    @Test fun `expired override falls back to schedule then quiet hours then manual`() {
        val base = PresenceSettings(
            manualState = PresenceState.AVAILABLE,
            quietHoursEnabled = true,
            quietStartMinute = 22 * 60,
            quietEndMinute = 7 * 60,
            schedules = listOf(
                PresenceSchedule("s1", PresenceState.FOCUS.name, 9 * 60, 18 * 60),
            ),
        ).withOverride(PresenceState.BUSY, untilEpochMs = at(8))

        val scheduled = SmartPresence.resolve(base, at(10), utc)
        assertEquals(PresenceState.FOCUS, scheduled.state)
        assertEquals(PresenceSource.SCHEDULE, scheduled.source)

        val quiet = SmartPresence.resolve(base, at(23), utc)
        assertEquals(PresenceState.DND, quiet.state)
        assertEquals(PresenceSource.QUIET_HOURS, quiet.source)

        val manual = SmartPresence.resolve(base, at(20), utc)
        assertEquals(PresenceState.AVAILABLE, manual.state)
        assertEquals(PresenceSource.MANUAL, manual.source)
    }

    @Test fun `setting manual state cancels an override`() {
        val settings = PresenceSettings()
            .withOverride(PresenceState.FOCUS, untilEpochMs = at(23))
            .withManual(PresenceState.AVAILABLE)
        val result = SmartPresence.resolve(settings, at(10), utc)
        assertEquals(PresenceState.AVAILABLE, result.state)
        assertEquals(PresenceSource.MANUAL, result.source)
    }

    @Test fun `schedule respects weekdays and wraps past midnight`() {
        // Weekday Focus 09:00-18:00 (Mon-Fri mask = bits 0..4).
        val weekday = PresenceSchedule(
            "s1", PresenceState.FOCUS.name, 9 * 60, 18 * 60, daysMask = 0b0011111,
        )
        assertTrue(weekday.isActiveAt(at(10), utc)) // Monday
        assertFalse(weekday.isActiveAt(at(10, dayOfMonth = 19), utc)) // Saturday
        assertFalse(weekday.isActiveAt(at(19), utc))

        // Night DND 22:00-07:00 every day.
        val night = PresenceSchedule("s2", PresenceState.DND.name, 22 * 60, 7 * 60)
        assertTrue(night.isActiveAt(at(23), utc))
        assertTrue(night.isActiveAt(at(3, dayOfMonth = 15), utc))
        assertFalse(night.isActiveAt(at(12), utc))
    }

    @Test fun `disabled schedule never applies and invalid schedules are rejected`() {
        val disabled = PresenceSchedule(
            "s1", PresenceState.FOCUS.name, 0, 23 * 60, enabled = false,
        )
        assertFalse(disabled.isActiveAt(at(10), utc))
        assertTrue(
            SmartPresence.validateSchedule(
                PresenceSchedule("s2", PresenceState.FOCUS.name, 600, 600),
            ).isNotEmpty(),
        )
        assertTrue(
            SmartPresence.validateSchedule(
                PresenceSchedule("s3", PresenceState.FOCUS.name, 9 * 60, 18 * 60),
            ).isEmpty(),
        )
    }

    @Test fun `interruption rules per state`() {
        assertTrue(SmartPresence.canInterrupt(PresenceState.AVAILABLE))
        assertFalse(SmartPresence.canInterrupt(PresenceState.BUSY))
        assertTrue(SmartPresence.canInterrupt(PresenceState.BUSY, urgent = true))
        assertTrue(SmartPresence.canInterrupt(PresenceState.AWAY, urgent = true))
        for (state in listOf(PresenceState.FOCUS, PresenceState.DND, PresenceState.OFFLINE)) {
            assertFalse(SmartPresence.canInterrupt(state))
            assertFalse(SmartPresence.canInterrupt(state, urgent = true))
        }
    }
}
