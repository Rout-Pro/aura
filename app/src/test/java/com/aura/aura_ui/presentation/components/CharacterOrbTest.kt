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

    @Test fun `lip-sync openness follows the real level monotonically`() {
        // Silence keeps a small floor (mouth alive between syllables),
        // loud speech opens fully, and louder never closes the mouth.
        assertEquals(0.12f, lipSyncOpenness(0f), 0.001f)
        assertEquals(1f, lipSyncOpenness(1f), 0.001f)
        var previous = 0f
        for (step in 0..20) {
            val openness = lipSyncOpenness(step / 20f)
            assertTrue(openness in 0f..1f)
            assertTrue("monotonic at step $step", openness >= previous)
            previous = openness
        }
        // Quiet speech still visibly moves the mouth.
        assertTrue(lipSyncOpenness(0.15f) > 0.35f)
        // Out-of-range levels clamp instead of exploding the mouth.
        assertEquals(1f, lipSyncOpenness(4f), 0.001f)
        assertEquals(0.12f, lipSyncOpenness(-1f), 0.001f)
    }

    @Test fun `level smoothing attacks fast and releases slow`() {
        val attacked = smoothVoiceLevel(0f, 1f)
        val released = smoothVoiceLevel(1f, 0f)
        assertTrue("attack snaps open", attacked > 0.4f)
        assertTrue("release closes gently", released > 0.7f)
        // Repeated steps converge on the target from either side.
        var level = 0f
        repeat(30) { level = smoothVoiceLevel(level, 0.8f) }
        assertEquals(0.8f, level, 0.01f)
        repeat(60) { level = smoothVoiceLevel(level, 0f) }
        assertEquals(0f, level, 0.01f)
    }

    @Test fun `blink is brief, bounded and mostly zero`() {
        var closedFrames = 0
        var t = 0f
        while (t < 36f) {
            val blink = blinkAmount(t)
            assertTrue(blink in 0f..1f)
            if (blink > 0.5f) closedFrames++
            t += 0.01f
        }
        // ~10 blinks (+ occasional doubles) in 36s, each ~0.1s over
        // half-closed: a small fraction of the time, never stuck shut.
        assertTrue("blinks happen", closedFrames > 40)
        assertTrue("eyes mostly open", closedFrames < 220)
        assertEquals(0f, blinkAmount(-1f), 0.001f)
    }

    @Test fun `wave tilt bursts then rests`() {
        // Inside the first wave window the tilt actually moves.
        var maxTilt = 0f
        var t = 0f
        while (t < 1.4f) {
            maxTilt = maxOf(maxTilt, kotlin.math.abs(waveTiltDegrees(t)))
            t += 0.01f
        }
        assertTrue("wave is visible", maxTilt > 2f)
        assertTrue("wave is gentle", maxTilt <= 3.2f)
        // Between waves she rests exactly upright.
        assertEquals(0f, waveTiltDegrees(3f), 0.001f)
        assertEquals(0f, waveTiltDegrees(6.9f), 0.001f)
    }

    @Test fun `thinking dots bounce in sequence within bounds`() {
        for (index in 0 until 3) {
            var maxLift = 0f
            var t = 0f
            while (t < 2f) {
                val lift = thinkingDotLift(t, index)
                assertTrue(lift in 0f..1f)
                maxLift = maxOf(maxLift, lift)
                t += 0.01f
            }
            assertTrue("dot $index reaches the top", maxLift > 0.95f)
        }
    }
}
