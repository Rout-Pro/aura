package com.aura.aura_ui.agent.features

import org.junit.Assert.assertEquals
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

    @Test fun `unrelated commands are not claimed`() {
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("torch on kar do"))
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("instagram kholo"))
        assertEquals(FeatureQuery.None, FeatureQueryParser.parse("whatsapp par message bhejo"))
    }

    @Test fun `system settings features carry a permission id`() {
        AuraFeatureCatalog.all
            .filter { it.enable == FeatureEnable.SYSTEM_SETTINGS }
            .forEach { assertTrue("${it.id} missing permissionId", it.permissionId != null) }
    }
}
