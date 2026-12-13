package com.aura.aura_ui.presentation.screens

import com.aura.aura_ui.agent.llm.LocalModelClient
import com.aura.aura_ui.agent.llm.LocalModelConfig
import com.aura.aura_ui.agent.llm.LocalModelKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalModelSectionTest {

    @Test
    fun `kind flip swaps only the old default port`() {
        assertEquals(
            "192.168.1.5:1234",
            swapDefaultPort(
                "192.168.1.5:11434",
                LocalModelKind.OLLAMA,
                LocalModelKind.LM_STUDIO,
            ),
        )
        assertEquals(
            "192.168.1.5:11434",
            swapDefaultPort(
                "192.168.1.5:1234",
                LocalModelKind.LM_STUDIO,
                LocalModelKind.OLLAMA,
            ),
        )
    }

    @Test
    fun `custom port and bare address are never rewritten`() {
        assertEquals(
            "192.168.1.5:9999",
            swapDefaultPort(
                "192.168.1.5:9999",
                LocalModelKind.OLLAMA,
                LocalModelKind.LM_STUDIO,
            ),
        )
        assertEquals(
            "my-pc.local",
            swapDefaultPort(
                "my-pc.local",
                LocalModelKind.OLLAMA,
                LocalModelKind.LM_STUDIO,
            ),
        )
    }

    @Test
    fun `short labels fit the segmented control`() {
        assertEquals("Ollama", localKindShortLabel(LocalModelKind.OLLAMA))
        assertEquals("LM Studio", localKindShortLabel(LocalModelKind.LM_STUDIO))
    }

    @Test
    fun `pc off error says so and names the fallback`() {
        val config = LocalModelConfig(LocalModelKind.OLLAMA, "192.168.1.5", 11434)
        val text = localModelErrorText(LocalModelClient.LocalModelError.Unreachable(config))
        assertTrue(text.contains("192.168.1.5:11434"))
        assertTrue(text.contains("off"))
        assertTrue(text.contains("switch back"))
    }
}
