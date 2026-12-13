package com.aura.aura_ui.agent.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v19 Team C audit regressions for the deterministic command parser. */
class TeamCAuditParserTest {

    private fun plan(utterance: String): List<CommandStep> =
        (NaturalCommandParser.parse(utterance) as CommandParse.Plan).steps

    @Test
    fun `paune means quarter to the spoken hour`() {
        // "paune aath" = 7:45, not 8:45.
        assertEquals(
            listOf(CommandStep.SetAlarm(7, 45)),
            plan("paune aath baje alarm lagao"),
        )
        assertEquals(
            listOf(CommandStep.SetAlarm(19, 45)),
            plan("shaam paune aath baje alarm lagao"),
        )
        // "saade saat" keeps the spoken hour: 7:30.
        assertEquals(
            listOf(CommandStep.SetAlarm(7, 30)),
            plan("saade saat baje alarm lagao"),
        )
    }

    @Test
    fun `recents is a deterministic step`() {
        assertEquals(listOf(CommandStep.Recents), plan("recents kholo"))
        assertEquals(listOf(CommandStep.Recents), plan("recent apps dikhao"))
    }

    @Test
    fun `purchase tap requires confirmation`() {
        val step = plan("buy kar do").single() as CommandStep.ConfirmTap
        assertEquals("purchase", step.actionId)
        assertTrue(step.confirmQuestion.contains("paise"))
        val pay = plan("payment kar do").single() as CommandStep.ConfirmTap
        assertEquals("purchase", pay.actionId)
    }

    @Test
    fun `describe picture is not refused as capture`() {
        val step = plan("is tasveer mein kya hai batao").single()
        assertTrue(step is CommandStep.DescribeScreen)
        // Real capture commands stay refused.
        assertTrue(
            NaturalCommandParser.parse("screenshot lo aur bhejo")
                is CommandParse.Refused,
        )
        assertTrue(
            NaturalCommandParser.parse("tasveer kheecho")
                is CommandParse.Refused,
        )
    }

    @Test
    fun `hyphenated domain survives normalization`() {
        assertEquals(
            listOf(CommandStep.OpenWebsite("my-site.com")),
            plan("my-site.com kholo"),
        )
    }
}
