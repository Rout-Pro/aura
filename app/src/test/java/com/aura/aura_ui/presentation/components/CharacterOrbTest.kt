package com.aura.aura_ui.presentation.components

import com.aura.aura_ui.agent.conversation.PersonaStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CharacterOrbTest {

    @Test fun `emotion follows the real voice state`() {
        assertEquals(
            OrbEmotion.HAPPY,
            orbEmotionFor(AuraOrbState.IDLE, PersonaStyle.PROFESSIONAL),
        )
        assertEquals(
            OrbEmotion.LISTENING,
            orbEmotionFor(AuraOrbState.LISTENING, PersonaStyle.PROFESSIONAL),
        )
        assertEquals(
            OrbEmotion.THINKING,
            orbEmotionFor(AuraOrbState.PROCESSING, PersonaStyle.PROFESSIONAL),
        )
        assertEquals(
            OrbEmotion.SPEAKING,
            orbEmotionFor(AuraOrbState.SPEAKING, PersonaStyle.PROFESSIONAL),
        )
        assertEquals(
            OrbEmotion.SURPRISED,
            orbEmotionFor(AuraOrbState.ERROR, PersonaStyle.PROFESSIONAL),
        )
    }

    @Test fun `ruby idle is shy with the strongest blush and most hearts`() {
        assertEquals(
            OrbEmotion.SHY,
            orbEmotionFor(AuraOrbState.IDLE, PersonaStyle.GF),
        )
        val shy = characterOrbLook(OrbEmotion.SHY, PersonaStyle.GF)
        OrbEmotion.entries.forEach { emotion ->
            PersonaStyle.entries.forEach { persona ->
                val look = characterOrbLook(emotion, persona)
                assertTrue(
                    "blush out of range for $emotion/$persona",
                    look.blush in 0f..1f,
                )
                assertTrue(
                    "shy Ruby must blush at least as much as $emotion/$persona",
                    shy.blush >= look.blush,
                )
            }
        }
        assertEquals(1f, shy.blush, 0.001f)
        assertTrue(shy.hearts > characterOrbLook(OrbEmotion.HAPPY, PersonaStyle.GF).hearts)
    }

    @Test fun `ruby always blushes deeper than other personas`() {
        OrbEmotion.entries.forEach { emotion ->
            val ruby = characterOrbLook(emotion, PersonaStyle.GF)
            val pro = characterOrbLook(emotion, PersonaStyle.PROFESSIONAL)
            assertTrue(ruby.blush >= pro.blush)
            assertTrue(ruby.hearts > pro.hearts)
        }
    }

    @Test fun `listening ring is green and every emotion has its own ring`() {
        val listening = characterOrbLook(OrbEmotion.LISTENING, PersonaStyle.STANDARD).ring
        assertTrue(listening.green > listening.red && listening.green > listening.blue)
        val rings = OrbEmotion.entries
            .map { characterOrbLook(it, PersonaStyle.STANDARD).ring }
            .toSet()
        assertEquals(OrbEmotion.entries.size, rings.size)
    }
}
