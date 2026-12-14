package com.aura.aura_ui.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Edge-glow window geometry across rotation (v22): maximumWindowMetrics
 * bounds stay in the natural orientation, so the window size must swap
 * axes in landscape or the glow parks as a portrait-width band on the
 * left of a landscape game (the user's Free Fire MAX screenshot).
 */
class EdgeGlowGeometryTest {

    @Test
    fun `portrait phone in portrait keeps natural size`() {
        assertEquals(
            1080 to 2400,
            edgeGlowWindowSize(1080, 2400, landscape = false),
        )
    }

    @Test
    fun `portrait phone rotated to landscape swaps axes`() {
        // The screenshot case: 1080-wide window on a 2400-wide landscape
        // display covered only the left ~45%. Swapped, it hugs all edges.
        assertEquals(
            2400 to 1080,
            edgeGlowWindowSize(1080, 2400, landscape = true),
        )
    }

    @Test
    fun `landscape-natural display is handled both ways`() {
        assertEquals(
            2400 to 1080,
            edgeGlowWindowSize(2400, 1080, landscape = true),
        )
        assertEquals(
            1080 to 2400,
            edgeGlowWindowSize(2400, 1080, landscape = false),
        )
    }

    @Test
    fun `square and degenerate sizes pass through untouched`() {
        assertEquals(1000 to 1000, edgeGlowWindowSize(1000, 1000, landscape = true))
        assertEquals(0 to 0, edgeGlowWindowSize(0, 0, landscape = true))
        assertEquals(0 to 2400, edgeGlowWindowSize(0, 2400, landscape = true))
    }
}
