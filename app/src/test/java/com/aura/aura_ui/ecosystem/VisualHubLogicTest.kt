package com.aura.aura_ui.ecosystem

import com.aura.aura_ui.agent.commands.CommandParse
import com.aura.aura_ui.agent.commands.CommandStep
import com.aura.aura_ui.agent.commands.InternalScreen
import com.aura.aura_ui.agent.commands.NaturalCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualHubLogicTest {

    @Test
    fun `examples cover the promised topics`() {
        val joined = VisualHubLogic.EXAMPLES.joinToString(" ").lowercase()
        assertTrue("rocket" in joined)
        assertTrue("black hole" in joined)
        assertTrue("fusion reactor" in joined)
        assertTrue("heart" in joined)
        assertTrue("solar system" in joined)
    }

    @Test
    fun `prompts carry the topic and honest style`() {
        assertTrue("black hole" in VisualHubLogic.imagePrompt("black hole"))
        assertTrue("Hinglish" in VisualHubLogic.explanationPrompt("black hole"))
        assertTrue("6 short sentences" in VisualHubLogic.explanationPrompt("black hole"))
    }

    @Test
    fun `sentences split for speech and reveal`() {
        val parts = VisualHubLogic.sentences(
            "Pehli baat ye hai. Dusri baat samjho! Teesri bhi hai? Chhoti.",
        )
        assertEquals(4, parts.size)
        assertEquals(0f, VisualHubLogic.revealFraction(0, 4), 0.001f)
        assertEquals(0.5f, VisualHubLogic.revealFraction(2, 4), 0.001f)
        assertEquals(1f, VisualHubLogic.revealFraction(4, 4), 0.001f)
        assertEquals(1f, VisualHubLogic.revealFraction(0, 0), 0.001f)
    }

    @Test
    fun `visual hub request phrases`() {
        assertTrue(VisualHubLogic.isVisualHubRequest("Visual Hub kholo"))
        assertTrue(VisualHubLogic.isVisualHubRequest("tasveer bana kar samjhao"))
        assertFalse(VisualHubLogic.isVisualHubRequest("YouTube kholo"))
    }

    @Test
    fun `voice command routes to visual hub screen`() {
        val parse = NaturalCommandParser.parse("visual hub kholo")
        assertTrue(parse is CommandParse.Plan)
        val steps = (parse as CommandParse.Plan).steps
        assertTrue(
            steps.any {
                it is CommandStep.OpenInternalScreen &&
                    it.screen == InternalScreen.VISUAL_HUB
            },
        )
    }
}
