package com.aura.aura_ui.agent.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Screen par kya hai" is a deterministic look, not an agent task — and
 * screenshot capture commands stay refused. The two must never blur.
 */
class DescribeScreenCommandTest {

    private fun stepOf(utterance: String): CommandStep? =
        (NaturalCommandParser.parse(utterance) as? CommandParse.Plan)?.steps?.singleOrNull()

    @Test
    fun `screen par kya hai describes the current screen`() {
        assertEquals(
            CommandStep.DescribeScreen(focus = null, picture = false),
            stepOf("screen par kya hai"),
        )
        assertEquals(
            CommandStep.DescribeScreen(focus = null, picture = false),
            stepOf("ye kya dikh raha hai"),
        )
        assertEquals(
            CommandStep.DescribeScreen(focus = null, picture = false),
            stepOf("what is on the screen"),
        )
    }

    @Test
    fun `photo mein kya hai asks about the picture`() {
        assertEquals(
            CommandStep.DescribeScreen(focus = null, picture = true),
            stepOf("is photo mein kya hai"),
        )
        assertEquals(
            CommandStep.DescribeScreen(focus = null, picture = true),
            stepOf("video mein kya dikh raha hai"),
        )
    }

    @Test
    fun `named button locate keeps the name`() {
        assertEquals(
            CommandStep.DescribeScreen(focus = "send", picture = false),
            stepOf("send button kahan hai"),
        )
        assertEquals(
            CommandStep.DescribeScreen(focus = "search", picture = false),
            stepOf("search wala icon kahan hai"),
        )
    }

    @Test
    fun `unnamed button question describes instead of locating ye`() {
        assertEquals(
            CommandStep.DescribeScreen(focus = null, picture = false),
            stepOf("ye button kahan hai"),
        )
    }

    @Test
    fun `person location is not claimed as a screen locate`() {
        assertTrue(NaturalCommandParser.parse("Rahul kahan hai") is CommandParse.NotACommand)
    }

    @Test
    fun `screenshot capture stays refused`() {
        assertTrue(NaturalCommandParser.parse("screenshot lo") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("photo lo aur bhejo") is CommandParse.Refused)
    }
}
