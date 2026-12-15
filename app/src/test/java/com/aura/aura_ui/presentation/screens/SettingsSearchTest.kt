package com.aura.aura_ui.presentation.screens

import com.aura.aura_ui.presentation.screens.settings.SettingsSearchIndex
import com.aura.aura_ui.presentation.screens.settings.SettingsSearchTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v24 Settings bottom search: Hindi/Hinglish words find real settings. */
class SettingsSearchTest {

    @Test
    fun `awaaz finds voice`() {
        val results = SettingsSearchIndex.search("awaaz")
        assertTrue(results.isNotEmpty())
        assertEquals(SettingsSearchTarget.VOICE, results.first().target)
    }

    @Test
    fun `wallpaper finds character wallpaper`() {
        val results = SettingsSearchIndex.search("wallpaper")
        assertEquals(
            SettingsSearchTarget.CHARACTER_WALLPAPER, results.first().target,
        )
    }

    @Test
    fun `permission finds check permissions`() {
        val results = SettingsSearchIndex.search("permission")
        assertEquals(SettingsSearchTarget.PERMISSIONS, results.first().target)
    }

    @Test
    fun `live character finds wallpaper`() {
        val results = SettingsSearchIndex.search("live character")
        assertTrue(
            results.any { it.target == SettingsSearchTarget.CHARACTER_WALLPAPER },
        )
    }

    // v29 must-pass: model/API key queries surface the API Keys hub.
    @Test
    fun `api key queries find api keys hub`() {
        val queries = listOf(
            "api key", "key", "model", "moddel", "brain", "provider",
            "gemini", "groq", "openrouter", "mistral", "elevenlabs",
            "tavily", "deepgram", "key daalna", "model key", "dimag",
        )
        for (q in queries) {
            val results = SettingsSearchIndex.search(q)
            assertTrue(
                "query '$q' must surface API Keys, got $results",
                results.any { it.target == SettingsSearchTarget.API_KEYS },
            )
        }
    }

    @Test
    fun `api key top result is api keys hub`() {
        assertEquals(
            SettingsSearchTarget.API_KEYS,
            SettingsSearchIndex.search("api key").first().target,
        )
        assertEquals(
            SettingsSearchTarget.API_KEYS,
            SettingsSearchIndex.search("moddel").first().target,
        )
    }

    @Test
    fun `empty query shows nothing`() {
        assertTrue(SettingsSearchIndex.search("").isEmpty())
        assertTrue(SettingsSearchIndex.search("   ").isEmpty())
    }

    @Test
    fun `unknown word finds nothing`() {
        assertTrue(SettingsSearchIndex.search("zzzzqq").isEmpty())
    }
}
