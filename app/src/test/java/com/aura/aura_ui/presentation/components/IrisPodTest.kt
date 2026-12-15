package com.aura.aura_ui.presentation.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v30 Iris Pod state logic: modes, labels, chips, waveform, glow. */
class IrisPodTest {

    @Test
    fun `expanded modes are ask tools vision voice only`() {
        assertTrue(podIsExpanded(PodMode.ASK))
        assertTrue(podIsExpanded(PodMode.TOOLS))
        assertTrue(podIsExpanded(PodMode.VISION))
        assertTrue(podIsExpanded(PodMode.VOICE))
        assertFalse(podIsExpanded(PodMode.COMPACT))
        assertFalse(podIsExpanded(PodMode.MINIMIZED))
    }

    @Test
    fun `close collapses expanded and minimizes compact`() {
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.ASK))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.TOOLS))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.VISION))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.VOICE))
        assertEquals(PodMode.MINIMIZED, podModeOnClose(PodMode.COMPACT))
        assertEquals(PodMode.MINIMIZED, podModeOnClose(PodMode.MINIMIZED))
    }

    @Test
    fun `bar labels match prototype states with Iris branding`() {
        assertEquals(
            "Ask Iris...",
            podBarLabel(PodMode.COMPACT, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Ask Iris",
            podBarLabel(PodMode.ASK, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Add tools...",
            podBarLabel(PodMode.TOOLS, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Live Vision",
            podBarLabel(PodMode.VISION, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Live Voice",
            podBarLabel(PodMode.VOICE, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Iris is speaking",
            podBarLabel(PodMode.VOICE, PodVoicePhase.SPEAKING, muted = false),
        )
        assertEquals(
            "Voice paused",
            podBarLabel(PodMode.VOICE, PodVoicePhase.LISTENING, muted = true),
        )
    }

    @Test
    fun `voice heading and subtext follow real phase`() {
        assertEquals(
            "Iris is listening",
            podVoiceHeading(PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Speak naturally — interrupt anytime.",
            podVoiceSubtext(PodVoicePhase.LISTENING, muted = false, replyingTo = ""),
        )
        assertEquals(
            "Working on your request...",
            podVoiceSubtext(PodVoicePhase.THINKING, muted = false, replyingTo = "hi"),
        )
        assertEquals(
            "Replying to: \"weather kaisa hai\"",
            podVoiceSubtext(
                PodVoicePhase.SPEAKING, muted = false,
                replyingTo = "weather kaisa hai",
            ),
        )
        assertEquals(
            "Voice paused",
            podVoiceHeading(PodVoicePhase.LISTENING, muted = true),
        )
    }

    @Test
    fun `chips seed real prompts from context or ask honestly`() {
        assertTrue(
            podChipPrompt(PodChip.EXPLAIN, "photosynthesis").contains("photosynthesis"),
        )
        assertTrue(
            podChipPrompt(PodChip.SUMMARIZE, "long text here").contains("long text here"),
        )
        assertTrue(
            podChipPrompt(PodChip.BRAINSTORM, "birthday party").contains("birthday party"),
        )
        // No context: asks what to work on instead of faking a result.
        assertTrue(podChipPrompt(PodChip.EXPLAIN, "").contains("Ask me"))
        assertTrue(podChipPrompt(PodChip.SUMMARIZE, "  ").contains("Ask me"))
        assertEquals("", podChipPrompt(PodChip.VOICE_MODE, "anything"))
    }

    @Test
    fun `waveform bars bounded and grow with real level`() {
        for (i in 0 until 25) {
            val quiet = podWaveBarFraction(i, 25, 0f, PodVoicePhase.LISTENING, 1f)
            val loud = podWaveBarFraction(i, 25, 1f, PodVoicePhase.LISTENING, 1f)
            assertTrue(quiet in 0.05f..1f)
            assertTrue(loud in 0.05f..1f)
            assertTrue(loud >= quiet)
        }
        assertEquals(0f, podWaveBarFraction(0, 0, 1f, PodVoicePhase.SPEAKING, 0f))
    }

    @Test
    fun `glow brighter expanded and with voice, intensity scales`() {
        val idle = podGlowStrength(expanded = false, level = 0f, intensity = 1f)
        val expanded = podGlowStrength(expanded = true, level = 0f, intensity = 1f)
        val loud = podGlowStrength(expanded = true, level = 1f, intensity = 1f)
        assertTrue(expanded > idle)
        assertTrue(loud > expanded)
        assertTrue(
            podGlowStrength(true, 0.5f, 2f) > podGlowStrength(true, 0.5f, 0.3f),
        )
        assertTrue(podGlowStrength(true, 1f, 99f) <= 1.6f)
        assertTrue(podGlowStrength(false, 0f, 0f) >= 0.08f)
    }

    @Test
    fun `voice phase colours are distinct`() {
        val listening = podColors(PodMode.VOICE, PodVoicePhase.LISTENING)
        val thinking = podColors(PodMode.VOICE, PodVoicePhase.THINKING)
        val speaking = podColors(PodMode.VOICE, PodVoicePhase.SPEAKING)
        assertTrue(listening != thinking)
        assertTrue(thinking != speaking)
        assertTrue(listening != speaking)
    }
}
