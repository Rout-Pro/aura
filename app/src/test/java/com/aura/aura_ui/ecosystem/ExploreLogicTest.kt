package com.aura.aura_ui.ecosystem

import com.aura.aura_ui.agent.commands.CommandParse
import com.aura.aura_ui.agent.commands.CommandStep
import com.aura.aura_ui.agent.commands.InternalScreen
import com.aura.aura_ui.agent.commands.NaturalCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExploreLogicTest {

    @Test
    fun `your world puts interest matches first and caps at three`() {
        val picks = ExploreLogic.pickForWorld(
            headlines = listOf(
                "Cricket team wins final",
                "New rocket launch scheduled",
                "Monsoon arrives early",
                "Cricket star breaks record",
            ),
            interestKeywords = listOf("cricket"),
        )
        assertEquals(3, picks.size)
        assertTrue(picks[0].contains("Cricket"))
        assertTrue(picks[1].contains("Cricket"))
    }

    @Test
    fun `awareness is off by default and respects quiet hours call and dnd`() {
        assertFalse(
            ExploreLogic.awarenessMaySpeak(
                optedIn = false, hour = 12, inCall = false, dndOn = false,
            ),
        )
        assertTrue(
            ExploreLogic.awarenessMaySpeak(
                optedIn = true, hour = 12, inCall = false, dndOn = false,
            ),
        )
        assertFalse(
            ExploreLogic.awarenessMaySpeak(
                optedIn = true, hour = 23, inCall = false, dndOn = false,
            ),
        )
        assertFalse(
            ExploreLogic.awarenessMaySpeak(
                optedIn = true, hour = 3, inCall = false, dndOn = false,
            ),
        )
        assertFalse(
            ExploreLogic.awarenessMaySpeak(
                optedIn = true, hour = 12, inCall = true, dndOn = false,
            ),
        )
        assertFalse(
            ExploreLogic.awarenessMaySpeak(
                optedIn = true, hour = 12, inCall = false, dndOn = true,
            ),
        )
        assertTrue(ExploreLogic.inQuietHours(22, 22, 7))
        assertFalse(ExploreLogic.inQuietHours(7, 22, 7))
    }

    @Test
    fun `noise policy tolerates pauses and ignores cough bursts`() {
        assertFalse(ExploreLogic.pauseEndsTurn(400))
        assertTrue(ExploreLogic.pauseEndsTurn(ExploreLogic.PAUSE_TOLERANCE_MS))
        assertTrue(ExploreLogic.isNoiseBurst(150, hasWords = false))
        assertFalse(ExploreLogic.isNoiseBurst(150, hasWords = true))
        assertFalse(ExploreLogic.isNoiseBurst(900, hasWords = false))
    }

    @Test
    fun `ambient addressing needs the name`() {
        assertTrue(ExploreLogic.addressedToIris("Iris, gaana chalao"))
        assertTrue(ExploreLogic.addressedToIris("suno iris ye dekho"))
        assertFalse(ExploreLogic.addressedToIris("kal match hai kya"))
    }

    @Test
    fun `tour and whats new are complete`() {
        assertTrue(ExploreLogic.TOUR_STEPS.size >= 6)
        assertTrue(ExploreLogic.TOUR_STEPS.all { it.title.isNotBlank() && it.body.isNotBlank() })
        assertTrue(ExploreLogic.WHATS_NEW.isNotEmpty())
    }

    @Test
    fun `persona presets and looks cover the promised set`() {
        val labels = ExploreLogic.PERSONA_PRESETS.map { it.label }
        assertTrue("Best Friend" in labels)
        assertTrue("Listener" in labels)
        assertTrue("Mentor" in labels)
        assertTrue("Butler" in labels)
        assertTrue(ExploreLogic.LOOK_ACCESSORIES.contains("Bow"))
        assertTrue(ExploreLogic.LOOK_TINTS.size >= 3)
    }

    @Test
    fun `player commands parse hindi and english`() {
        assertEquals(
            ExploreLogic.PlayerCommand.PAUSE,
            ExploreLogic.playerCommand("gaana roko"),
        )
        assertEquals(
            ExploreLogic.PlayerCommand.NEXT,
            ExploreLogic.playerCommand("agla gaana chalao"),
        )
        assertEquals(
            ExploreLogic.PlayerCommand.PREVIOUS,
            ExploreLogic.playerCommand("previous song"),
        )
        assertEquals(
            ExploreLogic.PlayerCommand.PLAY,
            ExploreLogic.playerCommand("play karo"),
        )
        assertEquals(
            ExploreLogic.PlayerCommand.NONE,
            ExploreLogic.playerCommand("aaj mausam kaisa hai"),
        )
    }

    @Test
    fun `setup guides never ask for keys in chat`() {
        val joined = ExploreLogic.SETUP_GUIDES
            .flatMap { it.steps }.joinToString(" ").lowercase()
        assertTrue("never send" in joined)
        assertTrue(ExploreLogic.SETUP_GUIDES.size >= 3)
    }

    @Test
    fun `explore voice phrases route to explore screen`() {
        for (phrase in listOf("explore kholo", "your world dikhao", "guided tour chalao")) {
            val parse = NaturalCommandParser.parse(phrase)
            val steps = (parse as? CommandParse.Plan)?.steps ?: emptyList()
            assertTrue(
                "phrase=$phrase steps=$steps",
                steps.any {
                    it is CommandStep.OpenInternalScreen &&
                        it.screen == InternalScreen.EXPLORE
                },
            )
        }
    }
}
