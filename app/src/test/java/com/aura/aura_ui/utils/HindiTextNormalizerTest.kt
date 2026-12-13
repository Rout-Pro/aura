package com.aura.aura_ui.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HindiTextNormalizerTest {

    @Test
    fun `devanagari app commands fold to roman`() {
        assertEquals("instagram kholo", HindiTextNormalizer.toRoman("इंस्टाग्राम खोलो"))
        assertEquals("youtube kholo", HindiTextNormalizer.toRoman("यूट्यूब खोलो"))
        assertEquals("whatsapp kholo", HindiTextNormalizer.toRoman("व्हाट्सएप खोलो"))
        assertEquals("gallery kholo", HindiTextNormalizer.toRoman("गैलरी खोलो"))
        assertEquals("settings kholo", HindiTextNormalizer.toRoman("सेटिंग्स खोलो"))
        assertEquals("camera kholo", HindiTextNormalizer.toRoman("कैमरा खोलो"))
    }

    @Test
    fun `multi word app names fold as phrases`() {
        assertEquals("file manager kholo", HindiTextNormalizer.toRoman("फ़ाइल मैनेजर खोलो"))
        assertEquals("play store kholo", HindiTextNormalizer.toRoman("प्ले स्टोर खोलो"))
        assertEquals("free fire max kholo", HindiTextNormalizer.toRoman("फ़्री फ़ायर मैक्स खोलो"))
    }

    @Test
    fun `verbs and device words fold`() {
        assertEquals("instagram band karo", HindiTextNormalizer.toRoman("इंस्टाग्राम बंद करो"))
        assertEquals("awaaz badhao", HindiTextNormalizer.toRoman("आवाज़ बढ़ाओ"))
        assertEquals("torch jalao", HindiTextNormalizer.toRoman("टॉर्च जलाओ"))
        assertEquals(
            "subah saat baje alarm lagao",
            HindiTextNormalizer.toRoman("सुबह सात बजे अलार्म लगाओ"),
        )
        assertEquals("youtube par gaana dhundho", HindiTextNormalizer.toRoman("यूट्यूब पर गाना ढूँढो"))
    }

    @Test
    fun `devanagari digits become ascii, number words stay words`() {
        assertEquals("7 baje", HindiTextNormalizer.toRoman("७ बजे"))
        // दो is also the particle in "खोल दो"; digit conversion is contextual.
        assertEquals("instagram khol do", HindiTextNormalizer.toRoman("इंस्टाग्राम खोल दो"))
    }

    @Test
    fun `unknown devanagari and roman pass through untouched`() {
        assertEquals("instagram kholo", HindiTextNormalizer.toRoman("instagram kholo"))
        // Only matched words fold; unknown words keep their script so a
        // dictated message is not silently rewritten.
        assertEquals("mujhe घर जाना hai", HindiTextNormalizer.toRoman("मुझे घर जाना है"))
        assertTrue(HindiTextNormalizer.hasDevanagari("इंस्टाग्राम"))
        assertFalse(HindiTextNormalizer.hasDevanagari("instagram"))
    }
}
