package com.aura.aura_ui.agent.conversation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStallPolicyTest {

    @Test fun `tts watchdog has a floor for short lines`() {
        assertEquals(15_000L, VoiceStallPolicy.ttsWatchdogMs(0))
        assertEquals(15_000L, VoiceStallPolicy.ttsWatchdogMs(10))
        assertEquals(15_000L, VoiceStallPolicy.ttsWatchdogMs(-5))
    }

    @Test fun `tts watchdog scales with text length`() {
        // 10s base + 70ms/char
        assertEquals(17_000L, VoiceStallPolicy.ttsWatchdogMs(100))
        assertEquals(80_000L, VoiceStallPolicy.ttsWatchdogMs(1_000))
    }

    @Test fun `tts watchdog is capped so thinking can never wedge forever`() {
        assertEquals(180_000L, VoiceStallPolicy.ttsWatchdogMs(100_000))
    }

    @Test fun `elevenlabs chunk cap scales but caps lower than the whole utterance`() {
        assertEquals(15_000L, VoiceStallPolicy.elevenLabsChunkCapMs(0))
        assertEquals(115_000L, VoiceStallPolicy.elevenLabsChunkCapMs(1_500))
        assertEquals(120_000L, VoiceStallPolicy.elevenLabsChunkCapMs(100_000))
        assertTrue(
            VoiceStallPolicy.elevenLabsChunkCapMs(100_000) <
                VoiceStallPolicy.ttsWatchdogMs(100_000),
        )
    }

    @Test fun `watchdog constants are sane`() {
        assertEquals(12_000L, VoiceStallPolicy.LIVE_SETUP_WATCHDOG_MS)
        assertEquals(15_000L, VoiceStallPolicy.SPEECH_RECOGNIZER_WATCHDOG_MS)
        assertEquals(30_000L, VoiceStallPolicy.BACKEND_REPLY_WATCHDOG_MS)
        assertTrue(VoiceStallPolicy.MAX_QUEUED_AGENT_COMMANDS > 0)
        assertTrue(VoiceStallPolicy.MAX_LIVE_AUDIO_CHUNKS > 0)
        assertTrue(VoiceStallPolicy.PIPER_SYNTH_STALL_MS > 0)
    }
}
