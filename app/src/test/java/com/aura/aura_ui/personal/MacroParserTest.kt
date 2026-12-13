package com.aura.aura_ui.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** One-line macro/proposal/rename understanding (v18). */
class MacroParserTest {

    @Test
    fun `named routine creation in one line`() {
        val intent = MacroParser.parse(
            "Subah wala routine banao: alarm band karo, khabar sunao, WhatsApp kholo, volume badhao",
        )
        assertTrue(intent is MacroIntent.CreateMacro)
        intent as MacroIntent.CreateMacro
        assertEquals("subah", intent.name)
        assertTrue(intent.stepsText.contains("khabar sunao"))
        assertTrue(intent.stepsText.contains("volume badhao"))
    }

    @Test
    fun `routine creation with explicit name clause`() {
        val intent = MacroParser.parse(
            "routine banao jiska naam subah ho jisme khabar sunao aur volume badhao",
        )
        assertTrue(intent is MacroIntent.CreateMacro)
        assertEquals("subah", (intent as MacroIntent.CreateMacro).name)
    }

    @Test
    fun `run list and delete by name`() {
        assertEquals(
            MacroIntent.RunMacro("subah"),
            MacroParser.parse("subah wala routine chalao"),
        )
        assertEquals(
            MacroIntent.RunMacro("subah"),
            MacroParser.parse("routine subah chalao"),
        )
        assertEquals(MacroIntent.ListMacros, MacroParser.parse("mere routines batao"))
        assertEquals(
            MacroIntent.DeleteMacro("subah"),
            MacroParser.parse("subah routine delete karo"),
        )
    }

    @Test
    fun `tool proposal goes through approval, not straight to a routine`() {
        val intent = MacroParser.parse(
            "ek naya tool banao jo subah weather aur khabar sunaye",
        )
        assertTrue(intent is MacroIntent.ProposeTool)
        assertEquals(MacroIntent.ApproveProposal, MacroParser.parse("prastaav approve karo"))
        assertEquals(MacroIntent.RejectProposal, MacroParser.parse("prastaav reject karo"))
    }

    @Test
    fun `rename and name query`() {
        assertEquals(
            MacroIntent.RenameAssistant("zoya"),
            MacroParser.parse("tumhara naam zoya rakho"),
        )
        assertEquals(
            MacroIntent.RenameAssistant("zoya"),
            MacroParser.parse("apna naam badal kar zoya kar do"),
        )
        assertEquals(
            MacroIntent.AssistantNameQuery,
            MacroParser.parse("tumhara naam kya hai"),
        )
        assertEquals(
            MacroIntent.ResetAssistantName,
            MacroParser.parse("naam wapas iris kar do"),
        )
    }

    @Test
    fun `ordinary commands are not claimed`() {
        assertEquals(MacroIntent.NotMacro, MacroParser.parse("WhatsApp kholo"))
        assertEquals(MacroIntent.NotMacro, MacroParser.parse("volume badhao"))
        assertEquals(MacroIntent.NotMacro, MacroParser.parse("aaj ki taaza khabar batao"))
        assertEquals(MacroIntent.NotMacro, MacroParser.parse("Instagram kholo aur reels dikhao"))
    }


    @Test
    fun `negated rename and routine commands are not claimed`() {
        // "naam zoya mat rakho" is a refusal, not a rename to "Zoya Mat".
        assertEquals(MacroIntent.NotMacro, MacroParser.parse("naam zoya mat rakho"))
        assertEquals(
            MacroIntent.NotMacro,
            MacroParser.parse("tumhara naam zoya mat rakho"),
        )
        assertEquals(
            MacroIntent.NotMacro,
            MacroParser.parse("subah wala routine mat chalao"),
        )
        assertEquals(
            MacroIntent.NotMacro,
            MacroParser.parse("prastaav approve mat karo"),
        )
    }
}
