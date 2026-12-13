package com.aura.aura_ui.voice.neural

import android.media.AudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsAudioSessionTest {

    @Test
    fun `transient focus loss ducks, permanent loss stops, gain unducks`() {
        assertEquals(
            TtsAudioSession.FocusAction.DUCK,
            TtsAudioSession.focusAction(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK),
        )
        assertEquals(
            TtsAudioSession.FocusAction.DUCK,
            TtsAudioSession.focusAction(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT),
        )
        assertEquals(
            TtsAudioSession.FocusAction.STOP,
            TtsAudioSession.focusAction(AudioManager.AUDIOFOCUS_LOSS),
        )
        assertEquals(
            TtsAudioSession.FocusAction.UNDUCK,
            TtsAudioSession.focusAction(AudioManager.AUDIOFOCUS_GAIN),
        )
        assertEquals(
            TtsAudioSession.FocusAction.NONE,
            TtsAudioSession.focusAction(999),
        )
    }

    @Test
    fun `only telecom call modes stop speech, VoIP mode does not`() {
        assertTrue(TtsAudioSession.isCallMode(AudioManager.MODE_RINGTONE))
        assertTrue(TtsAudioSession.isCallMode(AudioManager.MODE_IN_CALL))
        // Our own Live session sets MODE_IN_COMMUNICATION; speech must survive it.
        assertFalse(TtsAudioSession.isCallMode(AudioManager.MODE_IN_COMMUNICATION))
        assertFalse(TtsAudioSession.isCallMode(AudioManager.MODE_NORMAL))
    }
}
