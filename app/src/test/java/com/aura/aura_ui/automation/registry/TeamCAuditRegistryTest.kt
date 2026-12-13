package com.aura.aura_ui.automation.registry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v19 Team C: alias matching uses the same folded form as the query. */
class TeamCAuditRegistryTest {

    private fun app(label: String, pkg: String, aliases: List<String>) =
        RegisteredApp(
            label = label,
            packageName = pkg,
            category = AppCategory.OTHER,
            isSystemApp = false,
            versionName = null,
            aliases = aliases,
        )

    @Test
    fun aliasCaseAndScriptFoldBeforeExactMatch() {
        val apps = listOf(
            app("Chat", "com.example.chat", listOf("WhatsApp")),
            app("Other", "com.example.other", emptyList()),
        )
        val result = AppCapabilityRegistry.resolveIn(apps, "whatsapp")
        assertTrue(result is AppResolution.Found)
        assertEquals(
            "com.example.chat",
            (result as AppResolution.Found).app.packageName,
        )
    }

    @Test
    fun rankedTiesAreDeterministic() {
        val apps = listOf(
            app("Beta", "com.example.beta", listOf("chat")),
            app("Alpha", "com.example.alpha", listOf("chat")),
        )
        val ranked = AppCapabilityRegistry.ranked(apps, "chat")
        assertEquals(
            listOf("Alpha", "Beta"),
            ranked.map { it.second.label },
        )
        // A tie at the top is Ambiguous, never a coin flip.
        assertTrue(
            AppCapabilityRegistry.resolveIn(apps, "chat")
                is AppResolution.Ambiguous,
        )
    }
}
