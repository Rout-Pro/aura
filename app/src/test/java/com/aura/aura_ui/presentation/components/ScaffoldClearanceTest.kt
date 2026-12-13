package com.aura.aura_ui.presentation.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The scaffold body carries imePadding(), so its bottom padding must give
 * back whatever the keyboard already covers — full dock clearance with the
 * keyboard closed, just a breathing gap with it open.
 */
class ScaffoldClearanceTest {

    @Test
    fun `keyboard closed keeps the full dock clearance`() {
        assertEquals(112.dp, effectiveBottomClearance(112.dp, 0.dp))
    }

    @Test
    fun `keyboard opening gives the clearance back dp for dp`() {
        assertEquals(62.dp, effectiveBottomClearance(112.dp, 50.dp))
    }

    @Test
    fun `tall keyboard never pushes padding below the breathing gap`() {
        assertEquals(16.dp, effectiveBottomClearance(112.dp, 320.dp))
        assertEquals(16.dp, effectiveBottomClearance(40.dp, 320.dp))
    }
}
