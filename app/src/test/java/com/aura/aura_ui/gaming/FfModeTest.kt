package com.aura.aura_ui.gaming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FfModeTest {
    @Test fun `voice on off commands`() {
        assertTrue(FfMode.isActivateCommand("FF mode active"))
        assertTrue(FfMode.isActivateCommand("free fire mode on karo"))
        assertTrue(FfMode.isDeactivateCommand("FF mode band"))
        assertTrue(FfMode.isDeactivateCommand("ff mode off kar do"))
        assertFalse(FfMode.isActivateCommand("ff mode band"))
    }

    @Test fun `casual replies and honest identity`() {
        assertTrue(FfMode.casualReply("medkit de na", R2Mood.SWEET)!!.contains("heal"))
        assertTrue(FfMode.casualReply("tu ai hai kya", R2Mood.SWEET)!!.contains("AI"))
        assertNull(FfMode.casualReply("whatsapp kholo", R2Mood.SWEET))
    }
}
