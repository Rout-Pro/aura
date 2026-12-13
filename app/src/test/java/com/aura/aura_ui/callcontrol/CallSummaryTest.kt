package com.aura.aura_ui.callcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Call Control announcements/summary: privacy defaults + honest state. */
class CallSummaryTest {

    @Test
    fun incomingNameIsAnnounced() {
        assertEquals(
            "Boss, Rahul ka call aa raha hai.",
            CallAnnouncements.incoming("Rahul", "9876543210", speakUnknownNumber = false),
        )
    }

    @Test
    fun unknownNumberIsNotSpokenByDefault() {
        val text = CallAnnouncements.incoming(null, "9876543210", speakUnknownNumber = false)
        assertEquals("Boss, unknown number se call aa raha hai.", text)
        assertFalse(text.contains("98765"))
    }

    @Test
    fun unknownNumberSpokenOnlyWhenOptedIn() {
        val text = CallAnnouncements.incoming(null, "98765", speakUnknownNumber = true)
        assertTrue(text.contains("9 8 7 6 5"))
    }

    @Test
    fun missingNumberIsHonest() {
        assertEquals(
            "Boss, ek call aa raha hai — number nahi dikh raha.",
            CallAnnouncements.incoming(null, null, speakUnknownNumber = true),
        )
    }

    @Test
    fun summaryUsesRealDurationAndAnswerState() {
        assertEquals(
            "Call khatm. Rahul se 2 minute 10 second baat hui.",
            CallAnnouncements.summary("Rahul", "98765", false, answered = true, 130),
        )
        assertEquals(
            "Rahul ka call utha nahi — miss ya cut ho gaya.",
            CallAnnouncements.summary("Rahul", "98765", false, answered = false, 0),
        )
        // Unknown caller summary never leaks the number by default.
        val unknown = CallAnnouncements.summary(null, "9876543210", false, true, 45)
        assertFalse(unknown.contains("98765"))
        assertTrue(unknown.contains("45 second"))
    }

    @Test
    fun durationFormatting() {
        assertEquals("0 second", CallAnnouncements.formatDuration(0))
        assertEquals("45 second", CallAnnouncements.formatDuration(45))
        assertEquals("1 minute", CallAnnouncements.formatDuration(60))
        assertEquals("2 minute 5 second", CallAnnouncements.formatDuration(125))
        assertEquals("1 ghanta 5 minute", CallAnnouncements.formatDuration(3900))
        assertEquals("1 ghanta", CallAnnouncements.formatDuration(3600))
    }

    @Test
    fun trackerAnsweredCall() {
        val tracker = CallTracker()
        assertTrue(tracker.onRinging("98765", "Rahul", 1_000))
        // Duplicate broadcast does not re-announce.
        assertFalse(tracker.onRinging("98765", "Rahul", 1_500))
        tracker.onOffHook(5_000)
        val finished = tracker.onIdle(65_000)
        assertEquals("Rahul", finished?.name)
        assertEquals(true, finished?.answered)
        assertEquals(60L, finished?.durationSeconds)
        assertEquals(true, finished?.incoming)
        // Nothing tracked after idle.
        assertNull(tracker.onIdle(70_000))
    }

    @Test
    fun trackerMissedCall() {
        val tracker = CallTracker()
        assertTrue(tracker.onRinging(null, null, 1_000))
        val finished = tracker.onIdle(20_000)
        assertEquals(false, finished?.answered)
        assertEquals(0L, finished?.durationSeconds)
    }

    @Test
    fun trackerOutgoingCallIsNotIncoming() {
        val tracker = CallTracker()
        tracker.onOffHook(1_000)
        val finished = tracker.onIdle(31_000)
        assertEquals(false, finished?.incoming)
        assertEquals(30L, finished?.durationSeconds)
    }
}
