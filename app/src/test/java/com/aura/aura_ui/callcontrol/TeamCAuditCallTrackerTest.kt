package com.aura.aura_ui.callcontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v19 Team C: call-waiting must not clobber the ongoing call. */
class TeamCAuditCallTrackerTest {

    @Test
    fun secondRingingWhileInCallDoesNotClobberSummary() {
        val tracker = CallTracker()
        assertTrue(tracker.onRinging("111", "Rahul", 1_000L))
        tracker.onOffHook(5_000L)
        // Call waiting rings during the conversation.
        assertFalse(tracker.onRinging("222", "Priya", 65_000L))
        val finished = tracker.onIdle(125_000L)!!
        assertEquals("Rahul", finished.name)
        assertTrue(finished.answered)
        assertEquals(120L, finished.durationSeconds)
        assertTrue(finished.incoming)
    }
}
