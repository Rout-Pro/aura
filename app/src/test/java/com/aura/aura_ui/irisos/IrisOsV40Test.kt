package com.aura.aura_ui.irisos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrisOsV40Test {

    @Test
    fun glassStudio_neverTransparent() {
        val clamped = GlassStudioSettings(opacity = 0.2f, blurDp = 200f, radiusDp = 2f)
            .clamped()
        assertEquals(GlassStudioSettings.OPACITY_MIN, clamped.opacity, 0.001f)
        assertTrue(clamped.opacity >= 0.80f)
        assertEquals(GlassStudioSettings.BLUR_MAX_DP, clamped.blurDp, 0.001f)
        assertEquals(GlassStudioSettings.RADIUS_MIN_DP, clamped.radiusDp, 0.001f)
    }

    @Test
    fun glassStudio_defaultsMatchLook10() {
        val d = GlassStudioSettings()
        assertEquals(38f, d.blurDp, 0.001f)
        assertEquals(0.88f, d.opacity, 0.001f)
        assertEquals(30f, d.radiusDp, 0.001f)
    }

    @Test
    fun emotionPad_labelsAndIntensity() {
        assertEquals("Calm · Executive", EmotionPadState(0.8f, -0.8f).label())
        assertEquals("Energetic · Playful", EmotionPadState(-0.8f, 0.8f).label())
        assertEquals("Steady · Balanced", EmotionPadState(0f, 0f).label())
        assertTrue(
            EmotionPadState(-1f, 1f).personaIntensity() >
                EmotionPadState(1f, -1f).personaIntensity(),
        )
        assertTrue(EmotionPadState(5f, -5f).clamped().x == 1f)
    }

    @Test
    fun spotlight_ranksTitleFirst() {
        val items = listOf(
            SpotlightItem("Chat with Iris", "chat", "baat", route = "chat_hub"),
            SpotlightItem("API Keys", "model keys", "api key moddel", route = "settings/api_keys"),
            SpotlightItem("Visual Hub", "tasveer", "image", route = "agent/visual_hub"),
        )
        assertEquals("API Keys", spotlightSearch(items, "api").first().title)
        assertEquals("API Keys", spotlightSearch(items, "moddel").first().title)
        assertTrue(spotlightSearch(items, "zzzz").isEmpty())
        assertEquals(3, spotlightSearch(items, "").size)
    }
}
