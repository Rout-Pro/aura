package com.aura.aura_ui.presentation.screens.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v33 chat page: side-chat titles, drawer search, dashed choices. */
class IrisChatPageTest {

    @Test
    fun `side chat title comes from first message`() {
        assertEquals("New chat", chatThreadTitle("  "))
        assertEquals("Hello Iris", chatThreadTitle("  Hello   Iris "))
        assertTrue(chatThreadTitle("x".repeat(80)).endsWith("…"))
    }

    @Test
    fun `drawer search filters by title`() {
        val threads = listOf(
            ChatThread("main", "Main chat", 3, main = true),
            ChatThread("side_1", "Free Fire plan", 2),
            ChatThread("side_2", "Photo ideas", 1),
        )
        assertEquals(3, filterChatThreads(threads, "").size)
        assertEquals(
            listOf("side_1"),
            filterChatThreads(threads, "fire").map { it.id },
        )
        assertTrue(filterChatThreads(threads, "zzz").isEmpty())
    }

    @Test
    fun `dashed choices parse numbered options from Iris reply`() {
        val options = chatChoiceOptions(
            "Do options hain:\n1. Photo bhejo\n2. Video bhejo\n3. Voice note bhejo",
        )
        assertEquals(listOf("Photo bhejo", "Video bhejo", "Voice note bhejo"), options)
    }

    @Test
    fun `dashed choices fall back to follow-ups`() {
        assertEquals(
            listOf("Explain more", "Give an example", "Short mein batao"),
            chatChoiceOptions("Samajh gaya Boss."),
        )
        assertEquals(3, chatChoiceOptions(null).size)
    }
}
