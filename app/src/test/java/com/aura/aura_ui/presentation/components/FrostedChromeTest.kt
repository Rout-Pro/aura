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
    fun `dock geometry is the split liquid island design`() {
        // v23 final (user design #06 Split Liquid Island, Zero-Clip):
        // 60dp islands, 48dp tabs, 10dp gap, selected flex 2.35.
        assertEquals(16.dp, DockGeometry.SideMargin)
        assertEquals(60.dp, DockGeometry.Height)
        assertEquals(6.dp, DockGeometry.InnerPadding)
        assertEquals(48.dp, DockGeometry.PillHeight)
        assertEquals(10.dp, DockGeometry.IslandGap)
        assertEquals(10.dp, DockGeometry.BottomMargin)
        assertEquals(2.35f, DockGeometry.SelectedFlex, 0.001f)
        assertEquals(1f, DockGeometry.UnselectedFlex, 0.001f)
    }

    @Test
    fun `islands plus gap always sum to dock width, zero clip`() {
        val total = 360f
        // Each tab selected in turn, plus a mid-spring flex mix.
        val cases = listOf(
            listOf(2.35f, 1f, 1f, 1f),
            listOf(1f, 2.35f, 1f, 1f),
            listOf(1f, 1f, 2.35f, 1f),
            listOf(1f, 1f, 1f, 2.35f),
            listOf(1.7f, 1.65f, 1f, 1f),
        )
        for (flexes in cases) {
            val (left, right) = DockGeometry.islandWidths(total, flexes)
            assertEquals(total, left + DockGeometry.IslandGap.value + right, 0.01f)
            // Tab widths + island padding rebuild each island exactly.
            val leftTabs = (0..2).sumOf {
                DockGeometry.tabWidth(total, flexes, it).toDouble()
            }.toFloat()
            assertEquals(left, leftTabs + DockGeometry.InnerPadding.value * 2, 0.01f)
            assertEquals(
                right,
                DockGeometry.tabWidth(total, flexes, 3) +
                    DockGeometry.InnerPadding.value * 2,
                0.01f,
            )
        }
    }

    @Test
    fun `selected tab expands and settings expands the right island`() {
        val total = 360f
        val home = listOf(2.35f, 1f, 1f, 1f)
        assertTrue(
            DockGeometry.tabWidth(total, home, 0) >
                DockGeometry.tabWidth(total, home, 1) * 2f,
        )
        val settings = listOf(1f, 1f, 1f, 2.35f)
        val (leftHome, rightHome) = DockGeometry.islandWidths(total, home)
        val (leftSettings, rightSettings) = DockGeometry.islandWidths(total, settings)
        assertTrue("right island expands for Settings", rightSettings > rightHome)
        assertTrue("left island shrinks for Settings", leftSettings < leftHome)
        // At design width the unselected Settings island is exactly
        // 60x60 round: 48dp tab + 12dp padding, never clipped.
        val (_, rightDesign) = DockGeometry.islandWidths(
            DockGeometry.DesignWidth, home,
        )
        assertEquals(DockGeometry.Height.value, rightDesign, 0.01f)
        assertEquals(290.8f, DockGeometry.DesignWidth, 0.01f)
    }
}
