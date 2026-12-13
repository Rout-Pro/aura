package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsExpressiveTest {

    private val defaults = ElevenLabsSpeaker.ExpressiveParams()

    @Test
    fun `defaults reproduce the pre-v21 voice settings`() {
        val body = ElevenLabsSpeaker.buildRequestBody("Namaste", 1.0f, defaults.normalized())
        val settings = body.getJSONObject("voice_settings")
        assertEquals(0.5, settings.getDouble("stability"), 0.0001)
        assertEquals(0.0, settings.getDouble("style"), 0.0001)
        assertEquals(0.75, settings.getDouble("similarity_boost"), 0.0001)
        assertTrue(settings.getBoolean("use_speaker_boost"))
        assertFalse(body.has("language_code"))
    }

    @Test
    fun `expressive parameters reach the request body`() {
        val params = ElevenLabsSpeaker.ExpressiveParams(
            stability = 0.3f, style = 0.8f, similarityBoost = 0.9f,
            volume = 0.4f, languageCode = "hi",
        ).normalized()
        val body = ElevenLabsSpeaker.buildRequestBody("Namaste", 1.1f, params)
        val settings = body.getJSONObject("voice_settings")
        assertEquals(0.3, settings.getDouble("stability"), 0.0001)
        assertEquals(0.8, settings.getDouble("style"), 0.0001)
        assertEquals(0.9, settings.getDouble("similarity_boost"), 0.0001)
        assertEquals(1.1, settings.getDouble("speed"), 0.0001)
        assertEquals("hi", body.getString("language_code"))
        // Volume is playback gain only; it must not leak into the API body.
        assertFalse(body.toString().contains("volume"))
    }

    @Test
    fun `normalization clamps out-of-range and NaN values`() {
        val p = ElevenLabsSpeaker.ExpressiveParams(
            stability = 2f, style = -1f, similarityBoost = Float.NaN,
            volume = 5f, languageCode = " EN ",
        ).normalized()
        assertEquals(1.0f, p.stability)
        assertEquals(0.0f, p.style)
        assertEquals(0.75f, p.similarityBoost)
        assertEquals(1.0f, p.volume)
        assertEquals("en", p.languageCode)
    }

    @Test
    fun `malformed language codes are omitted, not sent`() {
        listOf(null, "", "  ", "h", "hindi!", "en-US", "12").forEach { code ->
            assertNull(
                "code=$code",
                ElevenLabsSpeaker.ExpressiveParams(languageCode = code)
                    .normalized().languageCode,
            )
        }
        assertEquals(
            "hi",
            ElevenLabsSpeaker.ExpressiveParams(languageCode = "HI")
                .normalized().languageCode,
        )
    }

    @Test
    fun `prefetch key separates styles so wrong-style audio never plays`() {
        val text = "Ho gaya Boss."
        val base = ElevenLabsSpeaker.prefetchKey("voice1", 1.0f, text, defaults.normalized())
        val styled = ElevenLabsSpeaker.prefetchKey(
            "voice1", 1.0f, text,
            defaults.copy(style = 0.8f).normalized(),
        )
        val hindi = ElevenLabsSpeaker.prefetchKey(
            "voice1", 1.0f, text,
            defaults.copy(languageCode = "hi").normalized(),
        )
        val unstable = ElevenLabsSpeaker.prefetchKey(
            "voice1", 1.0f, text,
            defaults.copy(stability = 0.2f).normalized(),
        )
        assertNotEquals(base, styled)
        assertNotEquals(base, hindi)
        assertNotEquals(base, unstable)
        // Same request (volume differs only) reuses the warmed download:
        // volume is playback gain, not part of the audio.
        val quieter = ElevenLabsSpeaker.prefetchKey(
            "voice1", 1.0f, text,
            defaults.copy(volume = 0.3f).normalized(),
        )
        assertEquals(base, quieter)
    }
}
