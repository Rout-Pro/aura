package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SttEnginePolicyTest {

    @Test
    fun `on-device wins on API 31 and above when the service exists`() {
        // API 31-32 included: createOnDeviceSpeechRecognizer exists since 31,
        // the old TIRAMISU (33) gate silently sent those phones online.
        assertEquals(SttEngine.ON_DEVICE, SttEnginePolicy.select(31, true, true))
        assertEquals(SttEngine.ON_DEVICE, SttEnginePolicy.select(32, true, true))
        assertEquals(SttEngine.ON_DEVICE, SttEnginePolicy.select(35, true, true))
    }

    @Test
    fun `fallback is the system recognizer, never a fake offline claim`() {
        // Older Android, or no on-device service on this phone.
        assertEquals(
            SttEngine.SYSTEM_PREFER_OFFLINE,
            SttEnginePolicy.select(30, true, true),
        )
        assertEquals(
            SttEngine.SYSTEM_PREFER_OFFLINE,
            SttEnginePolicy.select(35, false, true),
        )
        val label = SttEnginePolicy.label(SttEngine.SYSTEM_PREFER_OFFLINE, "hi-IN")
        assertTrue(label.contains("may use internet"))
        assertFalse(
            SttEnginePolicy.privacyNote(SttEngine.SYSTEM_PREFER_OFFLINE)
                .contains("does not leave"),
        )
        assertTrue(
            SttEnginePolicy.listeningCaption(SttEngine.SYSTEM_PREFER_OFFLINE, "hi-IN")
                .contains("may use internet"),
        )
    }

    @Test
    fun `no recognition service at all is unavailable`() {
        assertEquals(SttEngine.UNAVAILABLE, SttEnginePolicy.select(35, false, false))
        assertEquals(SttEngine.UNAVAILABLE, SttEnginePolicy.select(26, false, false))
    }

    @Test
    fun `on-device label promises privacy and offline use`() {
        val label = SttEnginePolicy.label(SttEngine.ON_DEVICE, "hi-IN")
        assertTrue(label.contains("On-device"))
        assertTrue(label.contains("Hindi"))
        assertTrue(label.contains("without internet"))
        assertTrue(
            SttEnginePolicy.privacyNote(SttEngine.ON_DEVICE)
                .contains("does not leave the device"),
        )
        assertEquals(
            "Listening on-device (Hindi)…",
            SttEnginePolicy.listeningCaption(SttEngine.ON_DEVICE, "hi-IN"),
        )
    }
}
