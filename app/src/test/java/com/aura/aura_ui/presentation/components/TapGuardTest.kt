package com.aura.aura_ui.presentation.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Locks the double-tap window used by the Orb, overlay mic/send and capsule back. */
class TapGuardTest {

    @Test
    fun `first tap is accepted and an immediate repeat is dropped`() {
        var now = 1_000L
        val guard = TapGuard(windowMs = 600L, clockMs = { now })
        assertTrue(guard.tryAcquire())
        now += 120L // a human double-tap
        assertFalse(guard.tryAcquire())
        now += 200L // still inside the window from the accepted tap
        assertFalse(guard.tryAcquire())
    }

    @Test
    fun `tap after the window is a new intent`() {
        var now = 0L
        val guard = TapGuard(windowMs = 600L, clockMs = { now })
        assertTrue(guard.tryAcquire())
        now = 600L
        assertTrue(guard.tryAcquire())
        now = 1_199L
        assertFalse(guard.tryAcquire())
        now = 1_200L
        assertTrue(guard.tryAcquire())
    }

    @Test
    fun `dropped taps do not extend the window`() {
        var now = 0L
        val guard = TapGuard(windowMs = 600L, clockMs = { now })
        assertTrue(guard.tryAcquire())
        now = 500L
        assertFalse(guard.tryAcquire())
        // 650ms after the ACCEPTED tap (only 150 after the dropped one):
        // must be accepted, or frantic tapping would lock the control.
        now = 650L
        assertTrue(guard.tryAcquire())
    }

    @Test
    fun `backwards clock never locks the control`() {
        var now = 5_000L
        val guard = TapGuard(windowMs = 600L, clockMs = { now })
        assertTrue(guard.tryAcquire())
        now = 10L
        assertTrue(guard.tryAcquire())
    }
}
