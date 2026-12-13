package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceSplitterTest {

    @Test
    fun `first sentence is emitted as soon as it completes, rest stays buffered`() {
        val splitter = SentenceSplitter()
        assertEquals(emptyList<String>(), splitter.feed("WhatsApp khol diya"))
        assertEquals(listOf("WhatsApp khol diya hai."), splitter.feed(" hai. Ab "))
        assertEquals(emptyList<String>(), splitter.feed("message bhejun"))
        assertEquals(listOf("Ab message bhejun?"), splitter.feed("?") + splitter.flush())
    }

    @Test
    fun `half a sentence is never emitted`() {
        val splitter = SentenceSplitter()
        // Terminator at the very end of the buffer is held: the next delta
        // could continue the sentence.
        assertEquals(emptyList<String>(), splitter.feed("Ho gaya."))
        assertEquals(listOf("Ho gaya."), splitter.feed(" Aur kuch?") )
        assertEquals(listOf("Aur kuch?"), splitter.flush())
    }

    @Test
    fun `devanagari danda ends sentences`() {
        assertEquals(
            listOf("नमस्ते बॉस।", "आज मैं आपकी क्या मदद करूँ?", "बताइए।"),
            SentenceSplitter.splitAll("नमस्ते बॉस। आज मैं आपकी क्या मदद करूँ? बताइए।"),
        )
    }

    @Test
    fun `decimals abbreviations and initials do not split`() {
        assertEquals(
            listOf(
                "Dr. Sharma ne 3.5 ghante mein Rs. 500 diye.",
                "A. P. J. Abdul Kalam ka quote sunau?",
            ),
            SentenceSplitter.splitAll(
                "Dr. Sharma ne 3.5 ghante mein Rs. 500 diye. " +
                    "A. P. J. Abdul Kalam ka quote sunau?",
            ),
        )
    }

    @Test
    fun `ellipsis mid-sentence does not split, before a capital it does`() {
        assertEquals(
            listOf("Wait... phir kya hua?", "Ruko…", "Ab samjha."),
            SentenceSplitter.splitAll("Wait... phir kya hua? Ruko… Ab samjha."),
        )
    }

    @Test
    fun `newlines and markdown are handled`() {
        assertEquals(
            listOf("Done.", "Settings khol diya hai!", "Anything else?"),
            SentenceSplitter.splitAll("**Done.**\nSettings `khol` diya hai!\n\nAnything else?"),
        )
    }

    @Test
    fun `quoted sentence end keeps the quote`() {
        assertEquals(
            listOf("Usne kaha \"ho gaya.\"", "Phir chala gaya."),
            SentenceSplitter.splitAll("Usne kaha \"ho gaya.\" Phir chala gaya."),
        )
    }

    @Test
    fun `streamed deltas reassemble the whole reply in order`() {
        val reply = "Boss, kaam ho gaya hai. Maine WhatsApp khol kar message bhej diya. " +
            "Aur kuch karna hai to bas bol dijiye!"
        val splitter = SentenceSplitter()
        val out = mutableListOf<String>()
        // Feed in awkward 7-char deltas, like a token stream.
        reply.chunked(7).forEach { out += splitter.feed(it) }
        out += splitter.flush()
        assertEquals(SentenceSplitter.splitAll(reply), out)
        assertEquals(reply, out.joinToString(" "))
    }

    @Test
    fun `blank and punctuation-only input emit nothing speakable`() {
        assertEquals(emptyList<String>(), SentenceSplitter.splitAll("   \n\n  "))
        assertTrue(SentenceSplitter.splitAll("**  **").isEmpty())
    }

    @Test
    fun `etc ending a sentence still splits before a capital`() {
        assertEquals(
            listOf("Khana, kapde etc.", "Sab pack ho gaya."),
            SentenceSplitter.splitAll("Khana, kapde etc. Sab pack ho gaya."),
        )
    }
}
