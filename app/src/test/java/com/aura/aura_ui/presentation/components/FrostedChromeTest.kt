package com.aura.aura_ui.presentation.components

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the v16 frosted-chrome geometry/opacity: the dock and Home header
 * float over scrolling text, so their bases must stay near-opaque (the v15
 * dock was 38% alpha and screen text read straight through it), and the
 * scroll clearance must always cover the dock capsule plus the system
 * navigation-bar inset.
 */
class FrostedChromeTest {

    @Test
    fun `frosted dock base is near-opaque so text behind it is unreadable`() {
        assertTrue(
            "dock top alpha ${LiquidGlass.FrostedTop.alpha} must stay >= 0.85",
            LiquidGlass.FrostedTop.alpha >= 0.85f,
        )
        assertTrue(
            "dock bottom alpha ${LiquidGlass.FrostedBottom.alpha} must stay >= 0.85",
            LiquidGlass.FrostedBottom.alpha >= 0.85f,
        )
    }

    @Test
    fun `home header base is near-opaque over the status bar and scroll content`() {
        assertTrue(LiquidGlass.HeaderTop.alpha >= 0.90f)
        assertTrue(LiquidGlass.HeaderBottom.alpha >= 0.85f)
    }

    @Test
    fun `dock clearance covers capsule margins and navigation bar inset`() {
        // Dock footprint above the inset: bottom margin + capsule height.
        // Clearance must exceed it by the breathing gap.
        val footprint = DockGeometry.BottomMargin + DockGeometry.Height
        assertTrue(dockClearanceFor(0.dp) > footprint)
        assertEquals(footprint + DockGeometry.ClearanceGap, dockClearanceFor(0.dp))
        // Gesture bar (~20dp) and three-button bar (~48dp) both add through.
        assertEquals(dockClearanceFor(0.dp) + 20.dp, dockClearanceFor(20.dp))
        assertEquals(dockClearanceFor(0.dp) + 48.dp, dockClearanceFor(48.dp))
    }

    @Test
    fun `dock geometry matches the floating preview pill`() {
        // Preview .dock: inset 16 from both edges (never full width),
        // inner padding 6; height compact at 64 so nothing is oversized.
        assertEquals(16.dp, DockGeometry.SideMargin)
        assertEquals(64.dp, DockGeometry.Height)
        assertEquals(6.dp, DockGeometry.InnerPadding)
        assertEquals(52.dp, DockGeometry.PillHeight)
        assertTrue(DockGeometry.BottomMargin >= 12.dp)
    }
}
