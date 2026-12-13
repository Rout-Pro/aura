package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElevenLabsChunkTest {

    @Test
    fun `first chunk is the first sentence so speech starts after a short download`() {
        val reply = "Ho gaya Boss. " + "Ye doosra vakya thoda lamba hai aur ismein " +
            "kaafi saari baatein hain jo ek saath boli jayengi bina ruke hue. " +
            "Teesra vakya bhi yahin hai."
        val chunks = ElevenLabsSpeaker.chunk(reply)
        assertEquals("Ho gaya Boss.", chunks.first())
        assertEquals(reply, chunks.joinToString(" "))
    }

    @Test
    fun `short reply stays one chunk, markdown stripped`() {
        assertEquals(
            listOf("Namaste Boss, kaam ho gaya."),
            ElevenLabsSpeaker.chunk("**Namaste** Boss, kaam ho gaya."),
        )
        assertEquals(emptyList<String>(), ElevenLabsSpeaker.chunk("  **  "))
    }

    @Test
    fun `hindi danda sentences pack without exceeding the request cap`() {
        val sentence = "ये एक लंबा वाक्य है जो बार बार दोहराया जाएगा ताकि कुल लंबाई बढ़ जाए।"
        val reply = List(60) { sentence }.joinToString(" ")
        val chunks = ElevenLabsSpeaker.chunk(reply)
        assertTrue(chunks.size > 1)
        chunks.forEach { assertTrue(it.length <= 1500) }
        assertEquals(reply, chunks.joinToString(" "))
    }

    @Test
    fun `one huge sentence is cut under the cap`() {
        val reply = "word ".repeat(600).trim() + "."
        val chunks = ElevenLabsSpeaker.chunk(reply)
        assertTrue(chunks.size > 1)
        chunks.forEach { assertTrue(it.length <= 1500) }
    }
}
