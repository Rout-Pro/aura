package com.aura.aura_ui.presentation.screens

import com.aura.aura_ui.voice.SttEngine
import com.aura.aura_ui.voice.SttEngineInfo
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSttSectionTest {

    private fun info(tag: String?, ready: Boolean?) =
        SttEngineInfo(SttEngine.ON_DEVICE, tag, ready)

    @Test
    fun `installed hindi pack is reported installed`() {
        val line = hindiVoicePackLine(info("hi-IN", true), packCheckDone = true)
        assertTrue(line.contains("installed"))
    }

    @Test
    fun `missing hindi pack is reported missing, never installed`() {
        val line = hindiVoicePackLine(info("hi-IN", false), packCheckDone = true)
        assertTrue(line.contains("not installed"))
    }

    @Test
    fun `unknown pack state is checking, then cannot-report after the check`() {
        assertTrue(
            hindiVoicePackLine(info("hi-IN", null), packCheckDone = false)
                .contains("checking"),
        )
        assertTrue(
            hindiVoicePackLine(info("hi-IN", null), packCheckDone = true)
                .contains("cannot report"),
        )
    }

    @Test
    fun `non-hindi language asks for hindi instead of guessing`() {
        val line = hindiVoicePackLine(info(null, null), packCheckDone = true)
        assertTrue(line.contains("Hindi or Hinglish"))
    }

    @Test
    fun `no engine info yet is checking`() {
        assertTrue(hindiVoicePackLine(null, packCheckDone = false).contains("checking"))
    }
}
