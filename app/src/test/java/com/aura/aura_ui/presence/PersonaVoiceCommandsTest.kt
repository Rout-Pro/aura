package com.aura.aura_ui.presence

import com.aura.aura_ui.agent.conversation.Persona
import com.aura.aura_ui.agent.conversation.PersonaMode
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.presence.persona.ExtraPersonaInstructions
import com.aura.aura_ui.presence.persona.PersonaCatalog
import com.aura.aura_ui.presence.persona.PersonaCommand
import com.aura.aura_ui.presence.persona.PersonaVoiceCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonaVoiceCommandsTest {

    @Test fun `new personas switch by voice`() {
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.BUTLER),
            PersonaVoiceCommands.parse("Butler mode on karo"),
        )
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.DOST),
            PersonaVoiceCommands.parse("dost mode chalu karo"),
        )
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.BUTLER),
            PersonaVoiceCommands.parse("butler ban jao"),
        )
    }

    @Test fun `dark mode and dark persona both mean the Dark persona`() {
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.DARK),
            PersonaVoiceCommands.parse("Dark mode on karo"),
        )
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.DARK),
            PersonaVoiceCommands.parse("Dark persona on karo"),
        )
    }

    @Test fun `dark theme is never claimed as a persona switch`() {
        assertEquals(
            PersonaCommand.DarkTheme,
            PersonaVoiceCommands.parse("dark theme on karo"),
        )
        assertEquals(
            PersonaCommand.DarkTheme,
            PersonaVoiceCommands.parse("dark theme mode on kar do"),
        )
    }

    @Test fun `persona names in ordinary commands do not switch`() {
        assertEquals(PersonaCommand.None, PersonaVoiceCommands.parse("dost ko call karo"))
        assertEquals(PersonaCommand.None, PersonaVoiceCommands.parse("dark room mein torch on karo"))
        assertEquals(PersonaCommand.None, PersonaVoiceCommands.parse("butler ko bulao"))
        assertEquals(PersonaCommand.None, PersonaVoiceCommands.parse("instagram kholo"))
    }

    @Test fun `negation declines instead of switching`() {
        assertEquals(
            PersonaCommand.Declined(PersonaStyle.BUTLER),
            PersonaVoiceCommands.parse("butler mode on mat karo"),
        )
    }

    @Test fun `existing personas still switch by voice`() {
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.GF),
            PersonaVoiceCommands.parse("ruby mode on karo"),
        )
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.PROFESSIONAL),
            PersonaVoiceCommands.parse("professional mode on kar do"),
        )
        assertEquals(
            PersonaCommand.Switch(PersonaStyle.STANDARD),
            PersonaVoiceCommands.parse("standard mode on karo"),
        )
    }

    @Test fun `every style has catalog metadata and a distinct voice feel`() {
        PersonaStyle.entries.forEach { style ->
            val info = PersonaCatalog.info(style)
            assertTrue(info.displayName.isNotBlank())
            assertTrue(info.personaName.isNotBlank())
            assertTrue(info.blurb.isNotBlank())
        }
        val butler = PersonaCatalog.info(PersonaStyle.BUTLER)
        val dark = PersonaCatalog.info(PersonaStyle.DARK)
        val dost = PersonaCatalog.info(PersonaStyle.DOST)
        assertTrue(dark.voicePitchFactor < butler.voicePitchFactor)
        assertTrue(dark.voiceRateFactor < butler.voiceRateFactor)
        assertTrue(dost.voiceRateFactor > 1f)
    }

    @Test fun `new persona instructions carry identity and fences`() {
        val butler = ExtraPersonaInstructions.instruction(PersonaStyle.BUTLER)!!
        val dark = ExtraPersonaInstructions.instruction(PersonaStyle.DARK)!!
        val dost = ExtraPersonaInstructions.instruction(PersonaStyle.DOST)!!
        assertTrue(butler.contains("your name is Butler"))
        assertTrue(dark.contains("your name is Dark"))
        assertTrue(dark.contains("not a screen theme"))
        assertTrue(dost.contains("your name is Dost"))
        listOf(butler, dark, dost).forEach { text ->
            assertTrue(text.contains("never claim to be human"))
            assertTrue(text.contains("platonic"))
            assertTrue(text.contains("never invent"))
            // Original characters: no borrowed franchise names.
            val lower = text.lowercase()
            assertFalse(lower.contains("jarvis"))
            assertFalse(lower.contains("venom"))
            assertFalse(lower.contains("ultron"))
            assertFalse(lower.contains("friday"))
        }
        assertNull(ExtraPersonaInstructions.instruction(PersonaStyle.PROFESSIONAL))
        assertNull(ExtraPersonaInstructions.instruction(PersonaStyle.GF))
        assertNull(ExtraPersonaInstructions.instruction(PersonaStyle.STANDARD))
    }

    @Test fun `persona prompt planes route new styles to their instruction`() {
        PersonaStyle.entries.forEach { style ->
            val text = Persona.modeInstruction(PersonaMode.FEMALE, 0.6f, style)
            assertTrue("$style instruction blank", text.length > 200)
        }
        assertTrue(
            Persona.modeInstruction(PersonaMode.MALE, 0.6f, PersonaStyle.BUTLER)
                .contains("Butler"),
        )
        // Ruby's boundary is untouched: deep romance, nothing explicit.
        val gf = Persona.modeInstruction(PersonaMode.FEMALE, 0.6f, PersonaStyle.GF)
        assertTrue(gf.contains("Ruby"))
        assertTrue(gf.contains("nothing explicit or erotic"))
        assertNotNull(Persona.text(ownerName = null, style = PersonaStyle.DARK))
    }


    @Test fun `persona off by voice and extra negations`() {
        assertEquals(
            PersonaCommand.SwitchOff(PersonaStyle.BUTLER),
            PersonaVoiceCommands.parse("butler mode band karo"),
        )
        assertEquals(
            PersonaCommand.SwitchOff(PersonaStyle.DOST),
            PersonaVoiceCommands.parse("dost mode off karo"),
        )
        // Off without the mode word must not switch anything.
        assertEquals(
            PersonaCommand.None,
            PersonaVoiceCommands.parse("butler band karo"),
        )
        assertEquals(
            PersonaCommand.Declined(PersonaStyle.BUTLER),
            PersonaVoiceCommands.parse("butler mode chalu mat karo"),
        )
        assertEquals(
            PersonaCommand.Declined(PersonaStyle.DOST),
            PersonaVoiceCommands.parse("dost mode nahi chahiye"),
        )
    }
}
