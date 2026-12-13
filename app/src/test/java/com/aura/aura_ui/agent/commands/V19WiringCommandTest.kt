package com.aura.aura_ui.agent.commands

import com.aura.aura_ui.agent.features.AuraFeatureCatalog
import com.aura.aura_ui.agent.features.FeatureEnable
import com.aura.aura_ui.agent.features.FeatureQuery
import com.aura.aura_ui.agent.features.FeatureQueryParser
import com.aura.aura_ui.guided.GuidedTopics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v19 integration wiring: AI khabar before generic news, video edit,
 * game Hindi dub, Agent-tab screens, the guided teach gate, and the
 * catalog entries — including that a working voice command is never
 * claimed as a feature question first (FeatureCommands runs before
 * the parser, so alias choice is part of the wiring).
 */
class V19WiringCommandTest {

    private fun stepOf(utterance: String): CommandStep? =
        (NaturalCommandParser.parse(utterance) as? CommandParse.Plan)?.steps?.singleOrNull()

    // --- AI khabar --------------------------------------------------------

    @Test
    fun `ai khabar claims the digest before generic news`() {
        assertEquals(CommandStep.AiNews, stepOf("aaj ki ai khabar batao"))
        assertEquals(CommandStep.AiNews, stepOf("ai khabar batao"))
        assertEquals(CommandStep.AiNews, stepOf("ai news sunao"))
        assertEquals(CommandStep.AiNews, stepOf("latest ai news"))
        assertEquals(CommandStep.AiNews, stepOf("mujhe aaj ki ai khabar batao"))
        // Half-folded Devanagari still reaches the digest.
        assertEquals(CommandStep.AiNews, stepOf("आज की एआई खबर बताओ"))
    }

    @Test
    fun `generic khabar and ai news app are not stolen by the digest`() {
        assertEquals(CommandStep.LatestNews, stepOf("aaj ki taaza khabar batao"))
        assertEquals(CommandStep.LatestNews, stepOf("khabar batao"))
        // Opening an app is not a digest request.
        assertEquals(CommandStep.OpenApp("ai news"), stepOf("ai news app kholo"))
    }

    // --- video edit / game dub ---------------------------------------------

    @Test
    fun `video edit karo opens the editor step`() {
        assertEquals(CommandStep.VideoEdit, stepOf("video edit karo"))
        assertEquals(CommandStep.VideoEdit, stepOf("video edit kar do"))
        assertEquals(CommandStep.VideoEdit, stepOf("video editor kholo"))
        // A richer editing task stays with the agent, not the fast-path.
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("video edit karke kal wali reel jaisa bana do"),
        )
    }

    @Test
    fun `game dubbing phrases start the dub and commentary band stops it`() {
        assertEquals(CommandStep.GameDub, stepOf("game dubbing chalu karo"))
        assertEquals(CommandStep.GameDub, stepOf("hindi dubbing chalu karo"))
        assertEquals(CommandStep.GameDub, stepOf("hindi dubbing"))
        assertEquals(CommandStep.GameDub, stepOf("game commentary chalu karo"))
        assertEquals(CommandStep.GameDub, stepOf("game commentary"))
        // Band: the existing commentary phrase, and the mode-named form.
        assertEquals(CommandStep.Commentary(on = false), stepOf("commentary band karo"))
        assertEquals(CommandStep.Commentary(on = false), stepOf("hindi dubbing band karo"))
        // Plain commentary is unchanged.
        assertEquals(CommandStep.Commentary(on = true), stepOf("commentary chalu karo"))
        // Bare dubbing could mean dubbing a video — not claimed.
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("dubbing chalu karo"),
        )
    }

    // --- Agent-tab screens ---------------------------------------------------

    @Test
    fun `agent tab screens claim their voice names`() {
        assertEquals(
            CommandStep.OpenInternalScreen(InternalScreen.WORLD_MONITOR),
            stepOf("world monitor kholo"),
        )
        assertEquals(
            CommandStep.OpenInternalScreen(InternalScreen.WORLD_MONITOR),
            stepOf("khabar naksha kholo"),
        )
        assertEquals(
            CommandStep.OpenInternalScreen(InternalScreen.FILE_TOOLS),
            stepOf("file tools kholo"),
        )
        assertEquals(
            CommandStep.OpenInternalScreen(InternalScreen.BACKGROUND_JOBS),
            stepOf("background jobs kholo"),
        )
    }

    // --- guided gate ---------------------------------------------------------

    @Test
    fun `guided gate needs teach intent and a known topic`() {
        // The executor's gate: isTeachRequest && match != null.
        assertTrue(GuidedTopics.isTeachRequest("wifi jodna sikhao"))
        assertEquals("wifi", GuidedTopics.match("wifi jodna sikhao")?.id)
        // "Do it for me" is never hijacked into a lesson.
        assertFalse(GuidedTopics.isTeachRequest("wifi on kar do"))
        // Teach intent about an unknown topic falls through.
        assertTrue(GuidedTopics.isTeachRequest("khana banana sikhao"))
        assertEquals(null, GuidedTopics.match("khana banana sikhao"))
    }

    // --- catalog -------------------------------------------------------------

    @Test
    fun `v19 features are all in the catalog with honest enable kinds`() {
        val expected = mapOf(
            "on_device_hindi_stt" to FeatureEnable.INFO_ONLY,
            "sentence_pipeline_tts" to FeatureEnable.INFO_ONLY,
            "video_auto_edit" to FeatureEnable.INFO_ONLY,
            "game_hindi_dub" to FeatureEnable.INFO_ONLY,
            "research_pdf_export" to FeatureEnable.INFO_ONLY,
            "ai_news_digest" to FeatureEnable.INFO_ONLY,
            "world_monitor" to FeatureEnable.INFO_ONLY,
            "local_model" to FeatureEnable.NOT_CONFIGURED,
            "show_me_how" to FeatureEnable.INFO_ONLY,
            "share_to_iris" to FeatureEnable.INFO_ONLY,
            "file_tools" to FeatureEnable.INFO_ONLY,
            "hud_reactor_theme" to FeatureEnable.INFO_ONLY,
            "background_jobs" to FeatureEnable.INFO_ONLY,
        )
        expected.forEach { (id, enable) ->
            val feature = AuraFeatureCatalog.byId(id)
            assertTrue("missing $id", feature != null)
            assertEquals(id, enable, feature!!.enable)
            assertTrue("$id aliases", feature.aliases.isNotEmpty())
            assertTrue("$id howTo", feature.howTo.isNotBlank())
        }
        // Local Model is labelled NOT CONFIGURED in the spoken list.
        val list = AuraFeatureCatalog.spokenList()
        assertTrue(list.substringAfter("NOT CONFIGURED").contains("Local Model"))
    }

    @Test
    fun `v19 voice commands are not claimed as feature questions`() {
        // FeatureCommands runs before the parser; these must fall through.
        listOf(
            "ai khabar batao",
            "aaj ki ai khabar batao",
            "game dubbing chalu karo",
            "hindi dubbing chalu karo",
            // "game commentary chalu karo" DOES match the Screen
            // Commentary alias + enable word here; the executor's
            // GameDub pre-check runs before FeatureCommands for it.
            "video edit karo",
            "world monitor kholo",
            "khabar naksha kholo",
            "file tools kholo",
            "background jobs kholo",
        ).forEach { phrase ->
            assertEquals(phrase, FeatureQuery.None, FeatureQueryParser.parse(phrase))
        }
    }

    @Test
    fun `v19 features answer explain questions by name`() {
        val q = FeatureQueryParser.parse("world monitor kya hai")
        assertEquals("world_monitor", (q as FeatureQuery.Explain).feature.id)
        val q2 = FeatureQueryParser.parse("local model kya hai")
        assertEquals("local_model", (q2 as FeatureQuery.Explain).feature.id)
        val q3 = FeatureQueryParser.parse("hud reactor kya hai")
        assertEquals("hud_reactor_theme", (q3 as FeatureQuery.Explain).feature.id)
        val q4 = FeatureQueryParser.parse("share to iris kya hai")
        assertEquals("share_to_iris", (q4 as FeatureQuery.Explain).feature.id)
    }
}
