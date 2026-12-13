package com.aura.aura_ui.presentation.screens

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Smart auto-scroll rule for the live thinking stream: follow new output
 * only while the user is at/near the bottom; scrolled up to read means the
 * list must not be yanked away.
 */
class OverlayScrollFollowTest {

    @Test
    fun `at the last row follows the stream`() {
        assertTrue(isNearListBottom(lastVisibleIndex = 9, totalItems = 10))
    }

    @Test
    fun `one row above the bottom still follows`() {
        assertTrue(isNearListBottom(lastVisibleIndex = 8, totalItems = 10))
    }

    @Test
    fun `scrolled up to read does not follow`() {
        assertFalse(isNearListBottom(lastVisibleIndex = 3, totalItems = 10))
        assertFalse(isNearListBottom(lastVisibleIndex = 0, totalItems = 10))
    }

    @Test
    fun `empty or single row list follows`() {
        assertTrue(isNearListBottom(lastVisibleIndex = -1, totalItems = 0))
        assertTrue(isNearListBottom(lastVisibleIndex = 0, totalItems = 1))
    }
}
