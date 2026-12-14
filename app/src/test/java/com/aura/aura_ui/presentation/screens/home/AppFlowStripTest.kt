package com.aura.aura_ui.presentation.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure app-flow logic: selection order, loop period, offset advance/wrap. */
class AppFlowStripTest {

    private fun app(label: String, pkg: String = "com.example.${label.lowercase()}") =
        FlowApp(label, pkg)

    @Test
    fun `priority apps lead in priority order, rest alphabetical`() {
        val selected = selectFlowApps(
            listOf(
                app("Zoom"), app("Instagram"), app("Calculator"),
                app("WhatsApp"), app("YouTube"), app("Telegram"),
            ),
            ownPackage = "com.aura.aura_ui.feature",
        )
        assertEquals(
            listOf("WhatsApp", "YouTube", "Instagram", "Telegram", "Calculator", "Zoom"),
            selected.map { it.label },
        )
    }

    @Test
    fun `own app blanks and duplicate packages are dropped`() {
        val selected = selectFlowApps(
            listOf(
                FlowApp("Iris", "com.aura.aura_ui.feature"),
                FlowApp("", "com.example.blank"),
                FlowApp("NoPackage", ""),
                app("WhatsApp", "com.whatsapp"),
                app("WhatsApp Business", "com.whatsapp"),
            ),
            ownPackage = "com.aura.aura_ui.feature",
        )
        assertEquals(listOf("WhatsApp"), selected.map { it.label })
    }

    @Test
    fun `selection is capped and priority survives the cap`() {
        val many = (1..40).map { app("App%02d".format(it)) } + app("WhatsApp")
        val selected = selectFlowApps(many, ownPackage = "com.aura.aura_ui.feature")
        assertEquals(FLOW_MAX_APPS, selected.size)
        assertEquals("WhatsApp", selected.first().label)
    }

    @Test
    fun `period is count times pitch and zero when empty`() {
        assertEquals(680f, flowPeriodPx(10, 68f), 0.001f)
        assertEquals(0f, flowPeriodPx(0, 68f), 0.001f)
        assertEquals(0f, flowPeriodPx(10, 0f), 0.001f)
    }

    @Test
    fun `advance moves gently and wraps inside the period`() {
        // 26dp/s at density 2 = 52px/s; one 60fps frame ≈ 0.87px.
        val step = flowAdvance(0f, 1f / 60f, 52f, 680f)
        assertTrue(step in 0.8f..0.95f)
        // Crossing the period wraps to the identical visual position.
        assertEquals(5f, flowAdvance(675f, 0.1f, 100f, 680f), 0.001f)
        // A huge dt (resume hitch) is clamped, never a teleport.
        val clamped = flowAdvance(0f, 5f, 52f, 680f)
        assertEquals(5.2f, clamped, 0.001f)
        // No period / no speed: parked at zero.
        assertEquals(0f, flowAdvance(10f, 0.016f, 52f, 0f), 0.001f)
    }

    @Test
    fun `tiling makes one period at least as wide as the viewport`() {
        // 18 apps at 68dp pitch on a 360dp strip: one pass already covers.
        assertEquals(1, flowTileRepeats(18, 68f, 360f))
        // 6 apps = 408dp period on a 720dp-wide (landscape) strip: tile twice.
        assertEquals(2, flowTileRepeats(6, 68f, 720f))
        // Degenerate inputs never tile.
        assertEquals(1, flowTileRepeats(0, 68f, 360f))
        assertEquals(1, flowTileRepeats(6, 68f, 0f))
        // The tiled period really covers the viewport in every case.
        for (count in 6..18) {
            for (viewport in listOf(320f, 360f, 412f, 720f, 1080f)) {
                val repeats = flowTileRepeats(count, 68f, viewport)
                assertTrue(
                    "period must cover viewport count=$count viewport=$viewport",
                    flowPeriodPx(count * repeats, 68f) >= viewport,
                )
            }
        }
    }

    @Test
    fun `copies span viewport plus one period so the wrap has no gap`() {
        // Period wider than viewport: two copies (the common case).
        assertEquals(2, flowCopiesNeeded(1224f, 360f))
        // Period exactly the viewport: still two.
        assertEquals(2, flowCopiesNeeded(360f, 360f))
        // Short period needs more copies to cover viewport + travel.
        assertEquals(3, flowCopiesNeeded(300f, 360f))
        assertEquals(1, flowCopiesNeeded(0f, 360f))
        // Coverage invariant: copies * period >= viewport + period.
        for (period in listOf(200f, 300f, 408f, 680f, 1224f)) {
            for (viewport in listOf(320f, 360f, 720f)) {
                val copies = flowCopiesNeeded(period, viewport)
                assertTrue(
                    "coverage period=$period viewport=$viewport copies=$copies",
                    copies * period >= viewport + period - 0.001f,
                )
            }
        }
    }
}
