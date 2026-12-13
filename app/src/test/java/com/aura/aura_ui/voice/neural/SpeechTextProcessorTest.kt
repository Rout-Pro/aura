package com.aura.aura_ui.voice.neural

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechTextProcessorTest {

    private fun spoken(text: String, dict: Map<String, String> = emptyMap()): String =
        SpeechTextProcessor.process(text, dict).spokenText

    // ---------------------------------------------------------- language detection

    @Test
    fun `detects devanagari hindi, roman hinglish, english and mixed`() {
        assertEquals(
            SpeechLanguage.DEVANAGARI_HINDI,
            SpeechTextProcessor.detectLanguage("नमस्ते बॉस, आज का काम हो गया है।"),
        )
        assertEquals(
            SpeechLanguage.ROMAN_HINGLISH,
            SpeechTextProcessor.detectLanguage("Boss, kaam ho gaya hai, abhi batao kya karna hai."),
        )
        assertEquals(
            SpeechLanguage.ENGLISH,
            SpeechTextProcessor.detectLanguage("Your meeting is scheduled for tomorrow morning."),
        )
        assertEquals(
            SpeechLanguage.MIXED,
            SpeechTextProcessor.detectLanguage("Please check this message: कल सुबह आना है, ठीक है?"),
        )
        // A Hindi sentence quoting an English app name is still Hindi.
        assertEquals(
            SpeechLanguage.DEVANAGARI_HINDI,
            SpeechTextProcessor.detectLanguage("मैंने WhatsApp पर संदेश भेज दिया है।"),
        )
        assertEquals(SpeechLanguage.ENGLISH, SpeechTextProcessor.detectLanguage("12345"))
        assertEquals(SpeechLanguage.ROMAN_HINGLISH, SpeechTextProcessor.detectLanguage("Accha."))
    }

    @Test
    fun `detects language per sentence`() {
        val result = SpeechTextProcessor.detectSentences(
            "Kaam ho gaya hai. Your report is ready. कल मिलते हैं।",
        )
        assertEquals(3, result.size)
        assertEquals(SpeechLanguage.ROMAN_HINGLISH, result[0].language)
        assertEquals(SpeechLanguage.ENGLISH, result[1].language)
        assertEquals(SpeechLanguage.DEVANAGARI_HINDI, result[2].language)
    }

    // ---------------------------------------------------------- markdown & clutter

    @Test
    fun `strips markdown but keeps the words`() {
        assertEquals(
            "Namaste Boss, kaam ho gaya.",
            spoken("**Namaste** Boss, *kaam* ho gaya."),
        )
        assertEquals("Plan ready hai.", spoken("# Plan\nready hai."))
        assertEquals(
            "Settings, Voice mein jao.",
            spoken("Settings → Voice mein jao."),
        )
    }

    @Test
    fun `code blocks are announced, not read`() {
        val result = SpeechTextProcessor.process(
            "Ye raha code:\n```kotlin\nfun main() { println(\"hi\") }\n```\nBas itna hi.",
        )
        assertEquals(1, result.codeBlocksSkipped)
        assertTrue(result.spokenText.contains("Code block."))
        assertFalse(result.spokenText.contains("println"))
        assertFalse(result.spokenText.contains("fun main"))
    }

    @Test
    fun `json is summarised instead of spelled out`() {
        val result = spoken("""Result: {"name": "Iris", "count": 3} done.""")
        assertTrue(result.contains("structured data"))
        assertFalse(result.contains("count"))
    }

    @Test
    fun `urls and emails become spoken domains`() {
        val result = SpeechTextProcessor.process(
            "Video dekho https://www.youtube.com/watch?v=abc aur mail karo boss@gmail.com par.",
        )
        assertEquals(2, result.urlsSimplified)
        // Dictionary respelling also applies inside the spoken domain.
        assertTrue(result.spokenText.contains("You Tube dot com"))
        assertTrue(result.spokenText.contains("boss at gmail dot com"))
        assertFalse(result.spokenText.contains("https"))
    }

    @Test
    fun `bullets and tables become separate spoken items`() {
        val bullets = spoken("- Pehla kaam\n- Doosra kaam\n- Teesra kaam")
        assertEquals("Pehla kaam. Doosra kaam. Teesra kaam.", bullets)
        val table = spoken("| Naam | Kaam |\n|---|---|\n| Iris | Voice |")
        assertTrue(table.contains("Naam, Kaam"))
        assertTrue(table.contains("Iris, Voice"))
        assertFalse(table.contains("|"))
    }

    @Test
    fun `emoji are removed without touching the sentence`() {
        assertEquals("Great job Boss!", spoken("Great job Boss! 🎉🔥"))
        assertEquals("Kaam ho gaya.", spoken("Kaam ho gaya 👍🏽."))
    }

    // ---------------------------------------------------------- numbers

    @Test
    fun `english numbers use the indian system`() {
        assertEquals("five", spoken("5"))
        assertEquals("twenty-one", spoken("21"))
        assertEquals("one hundred fifty", spoken("150"))
        assertEquals("one thousand five hundred", spoken("1,500"))
        assertEquals("one lakh fifty thousand", spoken("1,50,000"))
        assertEquals("two crore", spoken("2,00,00,000"))
        assertEquals("three point one four", spoken("3.14"))
        assertEquals("minus five", spoken("-5"))
        assertEquals("five to ten", spoken("5-10"))
        assertEquals("one half", spoken("1/2"))
    }

    @Test
    fun `ordinals and versions are spoken naturally`() {
        assertEquals("first", spoken("1st"))
        assertEquals("twenty-first", spoken("21st"))
        assertEquals("third floor", spoken("3rd floor"))
        assertEquals("version two point one point zero", spoken("version 2.1.0"))
    }

    @Test
    fun `currency and percent expand in english and hindi`() {
        assertEquals("five hundred rupees", spoken("₹500"))
        assertEquals("one rupee", spoken("₹1"))
        assertEquals("ninety-nine rupees fifty paise", spoken("₹99.50"))
        assertEquals("two thousand rupees", spoken("Rs 2000"))
        assertEquals("fifty percent", spoken("50%"))
        assertEquals("पाँच सौ रुपये हैं", spoken("₹५०० हैं"))
        assertEquals("पचास प्रतिशत काम हुआ", spoken("५०% काम हुआ"))
    }

    @Test
    fun `devanagari digits become hindi words`() {
        assertEquals("पाँच सौ", spoken("५००"))
        assertEquals("इक्कीस", spoken("२१"))
        assertEquals("एक लाख", spoken("१,००,०००"))
        assertEquals(
            "कुल एक हज़ार पाँच सौ रुपये हुए।",
            spoken("कुल ₹१,५०० हुए।"),
        )
    }

    @Test
    fun `dates and times are spoken as dates and times`() {
        assertEquals(
            "fourteenth December twenty twenty-six",
            spoken("14/12/2026"),
        )
        assertEquals(
            "fourteenth December twenty twenty-six",
            spoken("2026-12-14"),
        )
        assertEquals("ten thirty P M", spoken("10:30 PM"))
        assertEquals("ten oh five", spoken("10:05"))
        assertEquals("ten o'clock", spoken("10:00"))
        assertEquals("nine A M", spoken("9 AM"))
        assertTrue(spoken("मीटिंग १०:३० PM पर है।").contains("शाम दस बजकर तीस मिनट"))
    }

    @Test
    fun `hindi date and time words`() {
        assertEquals("चौदहवाँ दिसंबर दो हज़ार छब्बीस", spoken("१४/१२/२०२६"))
        assertTrue(spoken("मीटिंग ९ AM पर है।").contains("सुबह नौ बजे"))
        assertTrue(spoken("मीटिंग १०:३० पर है।").contains("दस बजकर तीस मिनट"))
    }

    @Test
    fun `phone numbers are read digit by digit`() {
        assertEquals(
            "nine eight seven six five four three two one zero",
            spoken("9876543210"),
        )
        assertTrue(
            spoken("Call +91 98765 43210 now").contains(
                "plus nine one nine eight seven six five four three two one zero",
            ),
        )
        // A year range is not a phone number.
        assertEquals("two thousand twenty to two thousand twenty-six", spoken("2020-2026"))
    }

    @Test
    fun `abbreviations and units expand`() {
        assertEquals("Doctor Sharma", spoken("Dr. Sharma"))
        assertEquals("Mister Verma", spoken("Mr. Verma"))
        assertEquals("approximately five kilometres", spoken("approx. 5 km"))
        assertEquals("two kilograms", spoken("2 kg"))
        assertEquals("number five", spoken("No. 5"))
        assertEquals("for example this", spoken("e.g. this"))
    }

    // ---------------------------------------------------------- dictionary

    @Test
    fun `built in pronunciation dictionary fixes known mispronunciations`() {
        val result = spoken("WhatsApp aur YouTube par kya hai, abhi batao.")
        assertTrue(result.contains("Whats App"))
        assertTrue(result.contains("You Tube"))
        assertTrue(result.contains("kyaa"))
        assertTrue(result.contains("abhee"))
        assertEquals("A I voice ready hai.", spoken("AI voice ready hai."))
        // Lowercase "ai" is not the acronym and stays untouched.
        assertEquals("ai ai", spoken("ai ai"))
    }

    @Test
    fun `user dictionary overrides built ins and matches whole words`() {
        assertEquals(
            "Boss, Watsap kholo.",
            spoken("Boss, WhatsApp kholo.", mapOf("WhatsApp" to "Watsap")),
        )
        assertEquals("Gyaan ka phone.", spoken("Gyan ka phone.", mapOf("Gyan" to "Gyaan")))
        // Partial words are not replaced.
        assertEquals("Kyaan", spoken("Kyaan", mapOf("kya" to "kyaa")))
    }

    // ---------------------------------------------------------- pauses & sentences

    @Test
    fun `pause hints mark commas, sentences, ellipsis and paragraphs`() {
        val result = SpeechTextProcessor.process("Ruko, socho... phir bolo.\n\nNaya paragraph hai?")
        val reasons = result.pauseHints.map { it.reason }
        assertTrue(reasons.contains("comma"))
        assertTrue(reasons.contains("ellipsis"))
        assertTrue(reasons.contains("sentence"))
        assertTrue(reasons.contains("paragraph"))
        assertTrue(reasons.contains("question"))
        for (hint in result.pauseHints) {
            assertTrue(hint.pauseMs > 0)
            assertTrue(hint.position in 0..result.spokenText.length)
        }
        assertEquals(3, result.sentences.size)
    }

    @Test
    fun `meaning survives processing`() {
        val result = SpeechTextProcessor.process(
            "Boss, kal 9 AM par Dr. Sharma se meeting hai. Budget ₹50,000 hai, 20% advance dena hai.",
        )
        assertTrue(result.spokenText.contains("nine A M"))
        assertTrue(result.spokenText.contains("Doctor Sharma"))
        assertTrue(result.spokenText.contains("fifty thousand rupees"))
        assertTrue(result.spokenText.contains("twenty percent"))
        assertEquals(SpeechLanguage.ROMAN_HINGLISH, result.language)
        assertEquals(2, result.sentences.size)
    }

    @Test
    fun `blank and symbol only text stay blank`() {
        assertTrue(SpeechTextProcessor.process("").isBlank)
        assertTrue(SpeechTextProcessor.process("   \n  ").isBlank)
        assertTrue(SpeechTextProcessor.process("🎉🎉").isBlank)
    }
}
