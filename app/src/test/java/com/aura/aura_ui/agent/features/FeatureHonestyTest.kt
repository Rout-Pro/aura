package com.aura.aura_ui.agent.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v15 slice D: negation guard, notes hijack, live-configured honesty. */
class FeatureHonestyTest {

    @Test fun `negated enable never enables`() {
        val q = FeatureQueryParser.parse("Edge Light on mat karo")
        assertTrue(q is FeatureQuery.DeclinedEnable)
        assertEquals("edge_light", (q as FeatureQuery.DeclinedEnable).feature?.id)
        assertTrue(
            FeatureQueryParser.parse("don't turn on hands-free")
                is FeatureQuery.DeclinedEnable,
        )
        assertTrue(
            FeatureQueryParser.parse("ruby mode enable mat karo")
                is FeatureQuery.DeclinedEnable,
        )
    }

    @Test fun `plain enable still enables`() {
        val q = FeatureQueryParser.parse("Edge Light on kar do")
        assertEquals("edge_light", (q as FeatureQuery.Enable).feature?.id)
    }

    @Test fun `notes content question is not a feature question`() {
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("mere notes mein kya hai"))
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("meri memory mein kya hai"))
        // …but asking what the feature is still explains it.
        val q = FeatureQueryParser.parse("quick notes kya hai")
        assertEquals("quick_notes", (q as FeatureQuery.Explain).feature.id)
    }

    @Test fun `previously missing real features are in the catalog`() {
        listOf(
            "ambient", "privacy_center", "identity", "device_intelligence",
            "security", "agent_network", "mcp_servers", "skills", "tools",
            "hooks", "activity_log", "restricted_apps", "trusted_devices",
        ).forEach { id ->
            assertTrue("missing $id", AuraFeatureCatalog.byId(id) != null)
        }
    }

    @Test fun `v18 features are all in the catalog`() {
        listOf(
            "voice_guardian", "call_control", "routines_macros", "tool_proposals",
            "assistant_name", "guided_setup", "memory_graph", "live_wallpaper",
            "character_mode", "butler_mode", "dark_persona", "dost_mode",
            "screen_commentary", "camera_vision", "photo_post", "mcp_guide",
            "home_control",
        ).forEach { id ->
            assertTrue("missing $id", AuraFeatureCatalog.byId(id) != null)
        }
        // The new entries answer explain questions by name, longest alias wins.
        val q = FeatureQueryParser.parse("photo post kya hai")
        assertEquals("photo_post", (q as FeatureQuery.Explain).feature.id)
        val q2 = FeatureQueryParser.parse("mcp guide kya hai")
        assertEquals("mcp_guide", (q2 as FeatureQuery.Explain).feature.id)
    }

    @Test fun `spoken list moves live-configured features out of not configured`() {
        val list = AuraFeatureCatalog.spokenList(configuredIds = setOf("telegram"))
        val notConfiguredPart = list.substringAfter("NOT CONFIGURED")
        assertFalse(notConfiguredPart.contains("Telegram Remote"))
        assertTrue(notConfiguredPart.contains("Web Research"))
    }

    @Test fun `explain uses the live configured check`() {
        val telegram = AuraFeatureCatalog.byId("telegram")!!
        assertTrue(AuraFeatureCatalog.explain(telegram, configured = true)
            .contains("configured hai"))
        assertTrue(AuraFeatureCatalog.explain(telegram, configured = false)
            .contains("NOT CONFIGURED"))
    }
}
