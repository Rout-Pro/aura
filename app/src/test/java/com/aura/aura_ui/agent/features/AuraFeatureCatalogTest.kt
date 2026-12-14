package com.aura.aura_ui.agent.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuraFeatureCatalogTest {

    @Test fun `catalog ids and aliases are unique`() {
        assertEquals(AuraFeatureCatalog.all.size, AuraFeatureCatalog.all.map { it.id }.toSet().size)
        AuraFeatureCatalog.all.forEach { f ->
            assertTrue("${f.id} has no alias", f.aliases.isNotEmpty())
            assertTrue("${f.id} description blank", f.description.length > 10)
            assertTrue("${f.id} howTo blank", f.howTo.isNotBlank())
        }
    }

    @Test fun `spoken list labels not-configured features honestly`() {
        val list = AuraFeatureCatalog.spokenList()
        assertTrue(list.contains("Professional Mode"))
        assertTrue(list.contains("Edge Light"))
        assertTrue(list.contains("NOT CONFIGURED"))
        assertTrue(list.contains("Telegram Remote"))
    }

    @Test fun `list questions in hinglish and english`() {
        assertEquals(FeatureQuery.ListAll, FeatureQueryParser.parse("tumhare andar kya-kya add hua hai"))
        assertEquals(FeatureQuery.ListAll, FeatureQueryParser.parse("saare features batao"))
        assertEquals(FeatureQuery.ListAll, FeatureQueryParser.parse("what features do you have"))
        assertEquals(FeatureQuery.ListAll, FeatureQueryParser.parse("tum kya kar sakti ho"))
    }

    @Test fun `explain a named feature`() {
        val q = FeatureQueryParser.parse("Edge Light kya hai")
        assertTrue(q is FeatureQuery.Explain)
        assertEquals("edge_light", (q as FeatureQuery.Explain).feature.id)
        val q2 = FeatureQueryParser.parse("ruby mode kaise kaam karta hai")
        assertEquals("ruby_mode", (q2 as FeatureQuery.Explain).feature.id)
    }

    @Test fun `enable a named feature and pronoun reference`() {
        val q = FeatureQueryParser.parse("hands-free on kar do")
        assertEquals("hands_free", (q as FeatureQuery.Enable).feature?.id)
        val pronoun = FeatureQueryParser.parse("use on kar do")
        assertTrue(pronoun is FeatureQuery.Enable)
        assertEquals(null, (pronoun as FeatureQuery.Enable).feature)
    }

    @Test fun `wo active karo is a pronoun enable of her own feature`() {
        // v22 user report: after hearing the feature list, "wo active
        // karo" opened the phone Settings. "active karo" was not an
        // enable word and "wo" was not a pronoun — both now are, so the
        // request resolves inside Iris (or asks which feature).
        for (phrase in listOf("wo active karo", "ye active kar do", "use active karo")) {
            val q = FeatureQueryParser.parse(phrase)
            assertTrue("$phrase -> $q", q is FeatureQuery.Enable)
            assertEquals(null, (q as FeatureQuery.Enable).feature)
        }
        val named = FeatureQueryParser.parse("edge light active karo")
        assertEquals("edge_light", (named as FeatureQuery.Enable).feature?.id)
    }

    @Test fun `unrelated commands are not claimed`() {
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("torch on kar do"))
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("instagram kholo"))
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("whatsapp par message bhejo"))
    }

    /**
     * v16 audit: promptSection named the dead `drive_phone` tool and its setup labels primed
     * general refusals. Setup labels guard only their own features, and the real accessibility
     * state is stated with what still works when it is off.
     */
    @Test fun `prompt section routes through ask_aura and guards the setup labels`() {
        val section = AuraFeatureCatalog.promptSection(accessibilityOn = false)
        assertFalse(section.contains("drive_phone"))
        assertTrue(section.contains("route the user's exact words through ask_aura"))
        assertTrue(section.contains("never a reason to refuse or delay opening an app"))
        assertTrue(section.contains("Accessibility is currently OFF"))
        assertTrue(section.contains("Opening apps, volume, torch, alarms and timers still work"))
        assertTrue(AuraFeatureCatalog.promptSection(accessibilityOn = true)
            .contains("Accessibility is currently ON"))
        assertFalse(AuraFeatureCatalog.promptSection().contains("Accessibility is currently"))
    }

    @Test fun `system settings features carry a permission id`() {
        AuraFeatureCatalog.all
            .filter { it.enable == FeatureEnable.SYSTEM_SETTINGS }
            .forEach { assertTrue("${it.id} missing permissionId", it.permissionId != null) }
    }
}
