package com.aura.aura_ui.presentation.screens.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Agent hub's honesty rules, pinned: the Command Center badge only ever
 * states a real working count, the Brain rows never invent a model name,
 * and every intro sheet carries its NOT CONFIGURED / workspace caveat.
 */
class AgentHubLogicTest {

    @Test fun `badge is IDLE at zero and the real count while working`() {
        assertEquals("IDLE", commandCenterBadgeLabel(0))
        assertEquals("1 WORKING", commandCenterBadgeLabel(1))
        assertEquals("4 WORKING", commandCenterBadgeLabel(4))
    }

    private fun provider(
        id: String,
        name: String = id,
        builtIn: Boolean = true,
        requiresKey: Boolean = true,
        defaultModel: String = "",
    ) = BrainProviderInput(id, name, builtIn, requiresKey, defaultModel)

    @Test fun `unconfigured provider says NOT CONFIGURED and invents no model`() {
        val rows = buildBrainProviderRows(
            providers = listOf(provider("openai", "OpenAI")),
            selectedId = "groq",
            configuredIds = emptySet(),
            chosenModels = emptyMap(),
        )
        assertEquals("NOT CONFIGURED — key chahiye", rows.single().statusLabel)
        assertNull(rows.single().modelLabel)
    }

    @Test fun `selected unconfigured provider is flagged, not hidden`() {
        val rows = buildBrainProviderRows(
            providers = listOf(provider("groq", "Groq", defaultModel = "llama-x")),
            selectedId = "groq",
            configuredIds = emptySet(),
            chosenModels = emptyMap(),
        )
        assertEquals("SELECTED · NOT CONFIGURED — key chahiye", rows.single().statusLabel)
        assertEquals("Default: llama-x", rows.single().modelLabel)
        assertEquals("Groq · NOT CONFIGURED — key chahiye", brainCardLine(rows.single()))
    }

    @Test fun `chosen model wins over default and configured states are distinct`() {
        val rows = buildBrainProviderRows(
            providers = listOf(
                provider("groq", "Groq", defaultModel = "llama-x"),
                provider("gemini", "Gemini", defaultModel = "gemini-y"),
                provider("custom:local", "Local", builtIn = false, requiresKey = false),
            ),
            selectedId = "groq",
            configuredIds = setOf("groq", "gemini"),
            chosenModels = mapOf("groq" to "picked-model"),
        )
        assertEquals("SELECTED", rows[0].statusLabel)
        assertEquals("picked-model", rows[0].modelLabel)
        assertEquals("KEY SAVED", rows[1].statusLabel)
        assertEquals("Default: gemini-y", rows[1].modelLabel)
        assertEquals("NO KEY NEEDED", rows[2].statusLabel)
        assertTrue(rows[2].isCustom)
        assertEquals("Groq · picked-model", brainCardLine(rows[0]))
    }

    @Test fun `brain card line covers loading and no-model-chosen`() {
        assertEquals("Loading current provider…", brainCardLine(null))
        val rows = buildBrainProviderRows(
            providers = listOf(provider("openai", "OpenAI")),
            selectedId = "openai",
            configuredIds = setOf("openai"),
            chosenModels = emptyMap(),
        )
        assertEquals("OpenAI · no model chosen yet", brainCardLine(rows.single()))
    }

    @Test fun `every studio has an entry with its honesty caveat`() {
        assertEquals(8, AGENT_HUB_ENTRIES.size)
        assertEquals(
            AgentHubSheet.entries.toSet() - AgentHubSheet.BRAIN,
            AGENT_HUB_ENTRIES.map { it.sheet }.toSet(),
        )
        fun description(sheet: AgentHubSheet) =
            AGENT_HUB_ENTRIES.first { it.sheet == sheet }.description
        assertTrue(description(AgentHubSheet.MARKETPLACE).contains("profile"))
        assertTrue(description(AgentHubSheet.MARKETPLACE).contains("no agent starts"))
        assertTrue(description(AgentHubSheet.AMBIENT).contains("NOT CONFIGURED"))
        assertTrue(description(AgentHubSheet.PRIVACY).contains("NOT CONFIGURED"))
        assertTrue(description(AgentHubSheet.REASONING).contains("chat"))
        assertTrue(description(AgentHubSheet.REASONING).contains("saved"))
        assertTrue(description(AgentHubSheet.SIMULATION).contains("labelled estimate"))
        assertTrue(description(AgentHubSheet.CREATION).contains("Creator Studio"))
        assertTrue(description(AgentHubSheet.CREATION).contains("prototype"))
        AGENT_HUB_ENTRIES.forEach {
            assertTrue(it.title.isNotBlank() && it.launchLabel.isNotBlank())
        }
    }
}
