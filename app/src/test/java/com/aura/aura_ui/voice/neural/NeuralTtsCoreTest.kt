package com.aura.aura_ui.voice.neural

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeuralTtsCoreTest {

    @Test
    fun `every mode has a professional English label and blurb`() {
        assertEquals(3, TtsEngineMode.entries.size)
        for (mode in TtsEngineMode.entries) {
            assertTrue(mode.label.isNotBlank())
            assertTrue(mode.blurb.length > 20)
        }
    }

    @Test
    fun `speaking style parameters stay inside engine ranges`() {
        assertEquals(8, SpeakingStyle.entries.size)
        for (style in SpeakingStyle.entries) {
            assertTrue(style.label.isNotBlank())
            assertTrue(style.elevenLabsStability in 0.0..1.0)
            assertTrue(style.elevenLabsStyle in 0.0..1.0)
            assertTrue(style.elevenLabsSimilarityBoost in 0.0..1.0)
            assertTrue(style.piperSpeedFactor in 0.5f..2.0f)
            assertTrue(style.pauseFactor > 0f)
        }
    }

    @Test
    fun `neutral style matches the values ElevenLabsSpeaker already sends`() {
        val settings = SpeakingStyle.NEUTRAL.elevenLabsVoiceSettings()
        assertEquals(0.5, settings.stability, 0.0)
        assertEquals(0.75, settings.similarityBoost, 0.0)
        assertEquals(0.0, settings.style, 0.0)
        assertEquals(1.0f, SpeakingStyle.NEUTRAL.piperSpeed(1.0f), 0.0f)
    }

    @Test
    fun `styles actually differ in pace and pauses`() {
        assertTrue(SpeakingStyle.ENTHUSIASTIC.piperSpeedFactor > SpeakingStyle.CALM.piperSpeedFactor)
        assertTrue(SpeakingStyle.GENTLE.pauseFactor > SpeakingStyle.ENTHUSIASTIC.pauseFactor)
        assertTrue(SpeakingStyle.ENTHUSIASTIC.elevenLabsStyle > SpeakingStyle.PROFESSIONAL.elevenLabsStyle)
        assertEquals(260L, SpeakingStyle.CALM.scaledPauseMs(200))
        // Piper rate is clamped to what PiperSpeaker accepts.
        assertEquals(2.0f, SpeakingStyle.ENTHUSIASTIC.piperSpeed(2.0f), 0.0f)
        assertEquals(0.5f, SpeakingStyle.GENTLE.piperSpeed(0.4f), 0.0f)
    }

    @Test
    fun `catalog covers every category with real voices`() {
        for (category in VoiceCategory.entries) {
            assertTrue(
                "category $category is empty",
                NeuralVoiceCatalog.byCategory(category).isNotEmpty(),
            )
        }
        val ids = NeuralVoiceCatalog.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (voice in NeuralVoiceCatalog.all) {
            assertTrue(voice.displayName.isNotBlank())
            assertTrue(voice.description.isNotBlank())
            assertTrue(voice.modelInfo.isNotBlank())
            assertTrue(voice.sampleText.isNotBlank())
            assertTrue("voice ${voice.id} has neither side", voice.hasOnline || voice.hasOffline)
        }
    }

    @Test
    fun `catalog maps the existing ElevenLabs presets and Piper voices`() {
        val onlineIds = NeuralVoiceCatalog.all.mapNotNull { it.online }.toSet()
        // Rachel, Bella, Elli, Domi, Adam, Antoni, Josh, Sam from ElevenLabsSpeaker.
        val expectedOnline = setOf(
            "21m00Tcm4TlvDq8ikWAM", "EXAVITQu4vr4xnSDxMaL", "MF3mGyEYCl7XYWbV9V6O",
            "AZnzlk1XvdvUeBnXmlld", "pNInz6obpgDQGcFmaJgB", "ErXwobaYiN019PkySvjV",
            "TxGEqnHWrfWFTfGW9XjX", "yoZ06aMxZJJ28mfd3POQ",
        )
        assertEquals(expectedOnline, onlineIds)

        val offlineIds = NeuralVoiceCatalog.all.mapNotNull { it.offline }.toSet()
        // Lessac, Amy, Ryan, Joe, Cori, Alan + Hindi Priyamvada/Rohan from LocalVoices.
        val expectedOffline = setOf(
            "en-US-AriaNeural", "en-US-JennyNeural", "en-US-GuyNeural",
            "en-US-ChristopherNeural", "en-GB-SoniaNeural", "en-GB-RyanNeural",
            "hi-IN-PriyamvadaNeural", "hi-IN-RohanNeural",
        )
        assertEquals(expectedOffline, offlineIds)
    }

    @Test
    fun `hindi voices pair a hindi offline model and indian english is honestly online only`() {
        for (voice in NeuralVoiceCatalog.byCategory(VoiceCategory.HINDI)) {
            assertEquals("hi", voice.primaryLanguage)
            assertTrue(voice.offline!!.startsWith("hi-IN-"))
            assertTrue(voice.hasOnline)
        }
        val indianEnglish = NeuralVoiceCatalog.byCategory(VoiceCategory.INDIAN_ENGLISH).single()
        assertEquals("en-IN", indianEnglish.language)
        assertTrue(indianEnglish.hasOnline)
        assertTrue(!indianEnglish.hasOffline)
        assertTrue(indianEnglish.qualityNote.contains("not a native Indian English"))
    }

    @Test
    fun `quality notes never claim human level speech`() {
        for (voice in NeuralVoiceCatalog.all) {
            val note = voice.qualityNote.lowercase()
            assertTrue(note.isNotBlank())
            assertTrue(!note.contains("indistinguishable from a human") ||
                note.contains("not"))
            assertTrue(!note.contains("human-level"))
            assertTrue(!note.contains("exactly like a human"))
        }
    }

    @Test
    fun `byId falls back to the default voice`() {
        assertEquals(NeuralVoiceCatalog.DEFAULT_ID, NeuralVoiceCatalog.byId(null).id)
        assertEquals(NeuralVoiceCatalog.DEFAULT_ID, NeuralVoiceCatalog.byId("no-such-voice").id)
        assertEquals("iris-hindi-female", NeuralVoiceCatalog.byId("iris-hindi-female").id)
        assertTrue(
            NeuralVoiceCatalog.byOfflineVoiceId("hi-IN-RohanNeural")
                .all { it.category == VoiceCategory.HINDI },
        )
    }
}
