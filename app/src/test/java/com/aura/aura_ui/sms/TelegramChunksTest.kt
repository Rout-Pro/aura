package com.aura.aura_ui.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v15 slice D: Telegram reply chunking never splits a surrogate pair. */
class TelegramChunksTest {

    @Test fun `chunks reassemble and respect the limit`() {
        val text = "a".repeat(100) + "😀".repeat(50) + "b".repeat(100)
        val chunks = telegramChunks(text, 64)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.all { it.length <= 64 })
    }

    @Test fun `no chunk ends on a lone high surrogate`() {
        // Emoji straddling every boundary.
        val text = "x" + "😀".repeat(40)
        val chunks = telegramChunks(text, 10)
        assertEquals(text, chunks.joinToString(""))
        assertTrue(chunks.none { it.isNotEmpty() && it.last().isHighSurrogate() })
        assertTrue(chunks.none { it.isNotEmpty() && it.first().isLowSurrogate() })
    }

    @Test fun `empty and short text`() {
        assertEquals(emptyList<String>(), telegramChunks("", 10))
        assertEquals(listOf("hi"), telegramChunks("hi", 10))
    }
}
