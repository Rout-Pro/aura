package com.aura.aura_ui.presentation.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

// ============================================================================
// TAP GUARD — double-tap / rapid-tap protection for consequential controls.
//
// Several controls fire an action whose visible state only catches up a
// frame (or a service round-trip) later: the Home Orb (start vs end session
// is decided from the live status, which lags the tap), the overlay mic and
// send buttons (the send button even stays composed and clickable through
// its exit animation), and the capsule back button (two fast taps popped
// two screens). A second tap inside the window is the same intent, not a
// new one, so it is dropped. The window is short enough that a deliberate
// second action still works.
//
// The clock is injectable so the window logic is unit-testable without
// Compose or Android time.
// ============================================================================

/** Default guard window: long enough to swallow a double-tap, short enough to feel instant. */
internal const val TAP_GUARD_WINDOW_MS = 600L

internal class TapGuard(
    private val windowMs: Long = TAP_GUARD_WINDOW_MS,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var lastAcceptedMs: Long? = null

    /**
     * True (and records the tap) when at least [windowMs] has passed since
     * the last accepted tap; false for a repeat inside the window. A clock
     * that moves backwards (never with elapsedRealtime, possible in tests)
     * is treated as a fresh tap rather than locking the control forever.
     */
    fun tryAcquire(): Boolean {
        val now = clockMs()
        val last = lastAcceptedMs
        if (last != null && now >= last && now - last < windowMs) return false
        lastAcceptedMs = now
        return true
    }
}

/** One guard per call site, surviving recomposition but not navigation away. */
@Composable
internal fun rememberTapGuard(windowMs: Long = TAP_GUARD_WINDOW_MS): TapGuard =
    remember(windowMs) { TapGuard(windowMs) }
