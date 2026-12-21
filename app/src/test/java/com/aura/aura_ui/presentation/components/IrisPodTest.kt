package com.aura.aura_ui.presentation.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v30 Iris Pod state logic: modes, labels, chips, waveform, glow. */
class IrisPodTest {

    @Test
    fun `expanded modes are ask tools vision voice screen camera`() {
        assertTrue(podIsExpanded(PodMode.ASK))
        assertTrue(podIsExpanded(PodMode.TOOLS))
        assertTrue(podIsExpanded(PodMode.VISION))
        assertTrue(podIsExpanded(PodMode.VOICE))
        assertTrue(podIsExpanded(PodMode.SCREEN))
        assertTrue(podIsExpanded(PodMode.CAMERA))
        assertFalse(podIsExpanded(PodMode.COMPACT))
        assertFalse(podIsExpanded(PodMode.MINIMIZED))
    }

    @Test
    fun `close collapses expanded and minimizes compact`() {
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.ASK))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.TOOLS))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.VISION))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.VOICE))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.SCREEN))
        assertEquals(PodMode.COMPACT, podModeOnClose(PodMode.CAMERA))
        assertEquals(PodMode.MINIMIZED, podModeOnClose(PodMode.COMPACT))
        assertEquals(PodMode.MINIMIZED, podModeOnClose(PodMode.MINIMIZED))
    }

    @Test
    fun `bar labels match prototype states with Iris branding`() {
        assertEquals(
            "Ask Sora…",
            podBarLabel(PodMode.COMPACT, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Ask Sora",
            podBarLabel(PodMode.ASK, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Add tools...",
            podBarLabel(PodMode.TOOLS, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Camera Vision",
            podBarLabel(PodMode.VISION, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Listening…",
            podBarLabel(PodMode.VOICE, PodVoicePhase.LISTENING, muted = false),
        )
        assertEquals(
            "Speaking…",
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
            "Sora is listening",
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
            "Session Paused",
            podVoiceHeading(PodVoicePhase.LISTENING, muted = true),
        )
        assertEquals(
            "Mic muted • Frosted standby",
            podVoiceSubtext(PodVoicePhase.LISTENING, muted = true, replyingTo = ""),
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
        // v31 Ask chips send real prompts.
        assertTrue(podChipPrompt(PodChip.DESIGN, "").contains("liquid glass"))
        assertTrue(podChipPrompt(PodChip.PLASMA, "").contains("plasma"))
        assertTrue(
            podChipPrompt(PodChip.SUMMARIZE_DAY, "gym gaya tha")
                .contains("gym gaya tha"),
        )
    }

    @Test
    fun `live state derives from real mode phase mute and share`() {
        assertEquals(
            PodLiveState.IDLE,
            podLiveState(PodMode.COMPACT, PodVoicePhase.LISTENING, false, false),
        )
        assertEquals(
            PodLiveState.LISTENING,
            podLiveState(PodMode.VOICE, PodVoicePhase.LISTENING, false, false),
        )
        assertEquals(
            PodLiveState.THINKING,
            podLiveState(PodMode.VOICE, PodVoicePhase.THINKING, false, false),
        )
        assertEquals(
            PodLiveState.SPEAKING,
            podLiveState(PodMode.VOICE, PodVoicePhase.SPEAKING, false, false),
        )
        assertEquals(
            PodLiveState.PAUSE,
            podLiveState(PodMode.VOICE, PodVoicePhase.LISTENING, true, false),
        )
        assertEquals(
            PodLiveState.SCREEN,
            podLiveState(PodMode.SCREEN, PodVoicePhase.LISTENING, false, true),
        )
        assertEquals(
            PodLiveState.CAMERA,
            podLiveState(PodMode.CAMERA, PodVoicePhase.LISTENING, false, false),
        )
        // Share running behind the compact bar still shows green.
        assertEquals(
            PodLiveState.SCREEN,
            podLiveState(PodMode.COMPACT, PodVoicePhase.LISTENING, false, true),
        )
    }

    @Test
    fun `state colours heights and status match the approved design`() {
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFF10B981),
            PodLiveState.IDLE.color,
        )
        assertEquals(
            androidx.compose.ui.graphics.Color(52, 255, 170),
            PodLiveState.LISTENING.color,
        )
        assertEquals(
            androidx.compose.ui.graphics.Color(0xFFF43F5E),
            PodLiveState.CAMERA.color,
        )
        assertEquals(7, PodLiveState.entries.size)
        assertEquals(7, PodLiveState.entries.map { it.color }.distinct().size)
        assertEquals(58, podHeightDp(PodMode.COMPACT, PodLiveState.IDLE))
        assertEquals(238, podHeightDp(PodMode.VOICE, PodLiveState.LISTENING))
        assertEquals(250, podHeightDp(PodMode.VOICE, PodLiveState.THINKING))
        assertEquals(238, podHeightDp(PodMode.VOICE, PodLiveState.SPEAKING))
        assertEquals(160, podHeightDp(PodMode.VOICE, PodLiveState.PAUSE))
        assertEquals(228, podHeightDp(PodMode.SCREEN, PodLiveState.SCREEN))
        assertEquals(270, podHeightDp(PodMode.TOOLS, PodLiveState.IDLE))
        assertEquals(270, podHeightDp(PodMode.ASK, PodLiveState.IDLE))
        assertTrue(podStatusText(PodLiveState.LISTENING).contains("LISTENING"))
        assertTrue(podStatusText(PodLiveState.THINKING).contains("THINKING"))
        assertTrue(podStatusText(PodLiveState.SPEAKING).contains("SPEAKING"))
        assertTrue(podStatusText(PodLiveState.SCREEN).contains("SCREEN SHARE"))
        assertTrue(podStatusText(PodLiveState.CAMERA).contains("CAMERA VISION"))
    }

    @Test
    fun `thinking step typewriter and timer follow real progress`() {
        assertEquals(0, podThinkingStep(0L, replyReady = false))
        assertEquals(1, podThinkingStep(2000L, replyReady = false))
        assertEquals(2, podThinkingStep(2000L, replyReady = true))
        assertEquals("", podTypewriterText("hello", 0L))
        assertEquals("hell", podTypewriterText("hello world", 280L))
        assertEquals("hello", podTypewriterText("hello", 999999L))
        assertEquals("00:00", podTimerText(0L))
        assertEquals("01:05", podTimerText(65L))
        assertEquals("1:01:01", podTimerText(3661L))
        assertEquals("00:00", podTimerText(-5L))
    }

    @Test
    fun `plasma palettes match motion token kit`() {
        val idle = podPlasma(PodLiveState.IDLE)
        assertEquals(androidx.compose.ui.graphics.Color(52, 211, 153).copy(alpha = 0.44f), idle.c1)
        assertEquals(0.028f, idle.speed)
        assertEquals(5.5f, idle.amp)
        val speaking = podPlasma(PodLiveState.SPEAKING)
        assertEquals(androidx.compose.ui.graphics.Color(45, 212, 191).copy(alpha = 0.46f), speaking.c1)
        assertEquals(androidx.compose.ui.graphics.Color(52, 211, 153).copy(alpha = 0.36f), speaking.c2)
        assertTrue(speaking.speed > idle.speed)
        assertTrue(podPlasma(PodLiveState.PAUSE).amp < idle.amp)
        assertEquals(
            androidx.compose.ui.graphics.Color(236, 72, 153),
            podPlasma(PodLiveState.CAMERA).c1,
        )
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
