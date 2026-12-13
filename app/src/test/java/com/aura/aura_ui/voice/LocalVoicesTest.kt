package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalVoicesTest {

    /**
     * Each Piper export names an espeak voice (`en-us`, `en-gb-x-rp` or `en`, from its `.onnx.json`)
     * and fails to load without that voice's `lang/gmw` file — the British voices need `en-GB-x-rp`.
     */
    @Test
    fun `every voice downloads its model, tokens and every English espeak lang file`() {
        for (voice in LocalVoices.all) {
            val files = voice.model.files
            assertEquals("${voice.piper}.onnx", files.first())
            assertTrue(voice.name, "tokens.txt" in files)
            for (lang in listOf("en", "en-US", "en-GB-x-rp")) {
                assertTrue("${voice.name} lacks $lang", "espeak-ng-data/lang/gmw/$lang" in files)
            }
        }
    }

    @Test
    fun `Hindi voices carry language hi and download Hindi plus English espeak data`() {
        val priyamvada = LocalVoices.byId("hi-IN-PriyamvadaNeural")
        val rohan = LocalVoices.byId("hi-IN-RohanNeural")
        assertEquals("Priyamvada", priyamvada.name)
        assertEquals("Female", priyamvada.gender)
        assertEquals("hi_IN-priyamvada-medium", priyamvada.piper)
        assertEquals("Rohan", rohan.name)
        assertEquals("Male", rohan.gender)
        assertEquals("hi_IN-rohan-medium", rohan.piper)
        for (voice in listOf(priyamvada, rohan)) {
            assertEquals("hi", voice.language)
            val files = voice.model.files
            assertEquals("${voice.piper}.onnx", files.first())
            assertTrue(voice.name, "espeak-ng-data/lang/inc/hi" in files)
            assertTrue(voice.name, "espeak-ng-data/hi_dict" in files)
            // Mixed Hindi/English replies still need the English subset.
            assertTrue(voice.name, "espeak-ng-data/en_dict" in files)
            assertTrue(voice.name, "espeak-ng-data/lang/gmw/en" in files)
        }
    }

    @Test
    fun `English voices default to language en and fetch no Hindi espeak data`() {
        val english = LocalVoices.all.filter { it.language == "en" }
        assertEquals(6, english.size)
        for (voice in english) {
            assertTrue(voice.name, voice.model.files.none { it.contains("hi_dict") || it.contains("lang/inc") })
        }
        // piper() without a language stays the old English-only file list.
        assertEquals(
            LocalVoiceModels.piper("en_US-lessac-medium").files,
            LocalVoices.byId(LocalVoices.DEFAULT_ID).model.files,
        )
    }

    @Test
    fun `unknown or retired saved ids fall back to the default voice`() {
        assertEquals(LocalVoices.DEFAULT_ID, LocalVoices.byId("en-AU-NatashaNeural").id)
        assertEquals(LocalVoices.DEFAULT_ID, LocalVoices.byId(null).id)
        assertEquals(LocalVoices.all.size, LocalVoices.all.map { it.id }.toSet().size)
    }
}
