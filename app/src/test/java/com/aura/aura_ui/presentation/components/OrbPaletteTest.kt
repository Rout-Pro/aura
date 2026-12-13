package com.aura.aura_ui.presentation.components

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The Orb is multi-colour in EVERY state (v17 screenshot: idle was a
 * plain blue ball; before that, attention was a plain amber one — both
 * rejected). Each state's palette plus the shared flowing blobs must
 * span at least four distinct hue families, and no state may be led by
 * amber/orange.
 */
class OrbPaletteTest {

    /** Hue in degrees 0..360, or -1 for near-grey/white/black. */
    private fun hue(color: Color): Float {
        val r = color.red; val g = color.green; val b = color.blue
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val delta = mx - mn
        if (delta < 0.08f) return -1f
        val h = when (mx) {
            r -> 60f * (((g - b) / delta) % 6f)
            g -> 60f * ((b - r) / delta + 2f)
            else -> 60f * ((r - g) / delta + 4f)
        }
        return if (h < 0f) h + 360f else h
    }

    private fun hueFamilies(colors: List<Color>): Set<Int> =
        colors.map { hue(it) }.filter { it >= 0f }.map { (it / 45f).toInt() }.toSet()

    @Test
    fun `every orb state spans at least four hue families`() {
        val blobColors = orbBlobs.map { it.first }
        for (state in AuraOrbState.entries) {
            val palette = orbPaletteFor(state)
            val families = hueFamilies(
                listOf(palette.accent, palette.mid, palette.edge, palette.glow) + blobColors,
            )
            assertTrue(
                "$state spans only $families hue families",
                families.size >= 4,
            )
        }
    }

    @Test
    fun `no orb state is led by amber or plain blue`() {
        for (state in AuraOrbState.entries) {
            val palette = orbPaletteFor(state)
            val accentHue = hue(palette.accent)
            val midHue = hue(palette.mid)
            // Amber/orange lives at ~20-50 degrees: never the lead hues.
            assertTrue("$state accent is amber", accentHue !in 15f..55f)
            assertTrue("$state mid is amber", midHue !in 15f..55f)
            // Accent and mid must be visibly different hues, so the body
            // gradient itself travels across colours.
            assertTrue(
                "$state accent/mid hues too close: $accentHue vs $midHue",
                abs(accentHue - midHue) >= 25f,
            )
        }
    }

    @Test
    fun `flowing blobs carry cyan violet pink and teal`() {
        val hues = orbBlobs.map { hue(it.first) }
        assertTrue("cyan blob missing: $hues", hues.any { it in 180f..205f })
        assertTrue("teal blob missing: $hues", hues.any { it in 150f..180f })
        assertTrue("violet blob missing: $hues", hues.any { it in 250f..285f })
        assertTrue("pink blob missing: $hues", hues.any { it in 315f..345f })
    }
}
