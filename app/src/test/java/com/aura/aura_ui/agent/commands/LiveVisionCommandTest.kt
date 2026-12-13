package com.aura.aura_ui.agent.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v18 voice entries: commentary on/off and camera vision claim their
 * exact phrases — and the refused capture family stays refused.
 */
class LiveVisionCommandTest {

    private fun stepOf(utterance: String): CommandStep? =
        (NaturalCommandParser.parse(utterance) as? CommandParse.Plan)?.steps?.singleOrNull()

    @Test
    fun `commentary chalu and band map to the commentary step`() {
        assertEquals(CommandStep.Commentary(on = true), stepOf("commentary chalu karo"))
        assertEquals(CommandStep.Commentary(on = true), stepOf("screen ki commentary karo"))
        assertEquals(CommandStep.Commentary(on = false), stepOf("commentary band karo"))
        assertEquals(CommandStep.Commentary(on = false), stepOf("stop commentary"))
    }

    @Test
    fun `camera se dekho opens camera vision with the question kept`() {
        assertEquals(
            CommandStep.CameraVision("Ye kya hai?"),
            stepOf("camera se dekho"),
        )
        val step = stepOf("camera se dekho ye kya hai")
        assertTrue(step is CommandStep.CameraVision)
        assertTrue((step as CommandStep.CameraVision).question.contains("kya hai"))
        assertEquals(
            CommandStep.CameraVision("Is cheez par kya likha hai?"),
            stepOf("is cheez par kya likha hai"),
        )
        assertEquals(
            CommandStep.CameraVision("Saamne kya hai?"),
            stepOf("saamne kya hai"),
        )
    }

    @Test
    fun `bare ye kya hai is not stolen from the screen lane`() {
        // No camera word: the deterministic parser must not claim it as
        // camera vision (it stays with describe/agent handling).
        val step = stepOf("ye kya hai")
        assertTrue(step !is CommandStep.CameraVision)
    }

    @Test
    fun `capture commands stay refused even with camera words`() {
        assertTrue(
            NaturalCommandParser.parse("camera se photo lo") is CommandParse.Refused,
        )
        assertTrue(
            NaturalCommandParser.parse("screenshot bhejo") is CommandParse.Refused,
        )
    }
}
