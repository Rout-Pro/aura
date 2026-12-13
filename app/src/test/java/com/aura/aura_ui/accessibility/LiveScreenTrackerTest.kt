package com.aura.aura_ui.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Realtime screen context: events keep it fresh, bursts coalesce, and a
 * summary from a screen the user already left is never quoted as current.
 */
class LiveScreenTrackerTest {

    private fun summary(pkg: String, atMs: Long) = ScreenDescription(
        packageName = pkg,
        appLabel = "App",
        headline = "Home",
        texts = listOf("Home"),
        buttons = emptyList(),
        fields = emptyList(),
        toggles = emptyList(),
        scrollable = false,
        passwordFieldPresent = false,
        elementCount = 10,
        labelledCount = 5,
        signature = "sig:5",
        capturedAtMs = atMs,
    )

    @Test
    fun `structural event moves the tracker and counts the change`() {
        val next = LiveScreenTracker.reduceEvent(
            LiveScreenState(), "com.whatsapp", "WhatsApp", "Chats",
            restricted = false, structural = true, nowMs = 1_000L,
        )
        assertEquals("com.whatsapp", next.packageName)
        assertEquals(1L, next.changeCount)
        assertEquals(1_000L, next.changedAtMs)
    }

    @Test
    fun `duplicate non-structural event is a no-op`() {
        val state = LiveScreenState(
            packageName = "com.whatsapp", windowTitle = "Chats", changedAtMs = 1_000L,
            changeCount = 3L,
        )
        val next = LiveScreenTracker.reduceEvent(
            state, "com.whatsapp", "WhatsApp", "Chats",
            restricted = false, structural = false, nowMs = 2_000L,
        )
        assertEquals(state, next)
    }

    @Test
    fun `structural burst for the same screen coalesces`() {
        val state = LiveScreenState(
            packageName = "com.whatsapp", windowTitle = "Chats", changedAtMs = 1_000L,
            changeCount = 3L,
        )
        val next = LiveScreenTracker.reduceEvent(
            state, "com.whatsapp", "WhatsApp", "Chats",
            restricted = false, structural = true, nowMs = 1_200L,
        )
        assertEquals(state, next)
    }

    @Test
    fun `switching app drops the old summary`() {
        val state = LiveScreenState(
            packageName = "com.whatsapp", changedAtMs = 1_000L, changeCount = 1L,
            summary = summary("com.whatsapp", 1_500L),
        )
        val next = LiveScreenTracker.reduceEvent(
            state, "com.instagram", "Instagram", null,
            restricted = false, structural = true, nowMs = 2_000L,
        )
        assertNull(next.summary)
    }

    @Test
    fun `restricted screen never carries a summary`() {
        val state = LiveScreenState(
            packageName = "com.bank", changedAtMs = 1_000L, changeCount = 1L,
            summary = summary("com.bank", 1_500L),
        )
        val next = LiveScreenTracker.reduceEvent(
            state, "com.bank", "Bank", "Login",
            restricted = true, structural = true, nowMs = 3_000L,
        )
        assertTrue(next.restricted)
        assertNull(next.summary)
        assertNull(next.freshSummary(3_100L))
    }

    @Test
    fun `fresh summary only while it still describes this screen`() {
        val state = LiveScreenState(
            packageName = "com.whatsapp", changedAtMs = 1_000L, changeCount = 1L,
            summary = summary("com.whatsapp", 2_000L),
        )
        assertTrue(state.freshSummary(3_000L) != null)
        // Screen moved after the summary was read.
        assertNull(state.copy(changedAtMs = 2_500L).freshSummary(3_000L))
        // Too old to quote as current.
        assertNull(state.freshSummary(2_000L + LiveScreenState.FRESH_SUMMARY_MAX_AGE_MS + 1))
    }

    @Test
    fun `summary refresh is due only for foreign unrestricted apps`() {
        val own = "com.aura.aura_ui.feature"
        assertFalse(
            LiveScreenTracker.summaryRefreshDue(
                LiveScreenState(packageName = own), own, 10_000L,
            ),
        )
        assertFalse(
            LiveScreenTracker.summaryRefreshDue(
                LiveScreenState(packageName = "com.bank", restricted = true), own, 10_000L,
            ),
        )
        assertTrue(
            LiveScreenTracker.summaryRefreshDue(
                LiveScreenState(packageName = "com.whatsapp", changedAtMs = 9_000L),
                own, 10_000L,
            ),
        )
        // Fresh summary already held: no re-read, no churn.
        assertFalse(
            LiveScreenTracker.summaryRefreshDue(
                LiveScreenState(
                    packageName = "com.whatsapp", changedAtMs = 1_000L,
                    summary = summary("com.whatsapp", 9_500L),
                ),
                own, 10_000L,
            ),
        )
    }
}
