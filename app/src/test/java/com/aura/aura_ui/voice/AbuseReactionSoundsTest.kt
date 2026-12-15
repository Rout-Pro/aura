package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AbuseReactionSoundsTest {

    @Test
    fun `slots play in order and cycle`() {
        val assigned = listOf(0, 1, 2)
        var index = 0
        var last = 0L
        val now = AbuseReactionSounds.CALM_RESET_MS + 1
        val played = mutableListOf<Int>()
        repeat(4) {
            val (slot, next) = AbuseReactionSounds.nextSlot(assigned, index, last, now)!!
            played += slot
            index = next
            last = now
        }
        assertEquals(listOf(0, 1, 2, 0), played)
    }

    @Test
    fun `calm period resets to first slot`() {
        val assigned = listOf(0, 2, 4)
        val result = AbuseReactionSounds.nextSlot(
            assigned, index = 2, lastMs = 0L,
            nowMs = AbuseReactionSounds.CALM_RESET_MS + 1,
        )
        assertEquals(0 to 1, result)
    }

    @Test
    fun `no assigned audio plays nothing`() {
        assertNull(AbuseReactionSounds.nextSlot(emptyList(), 0, 0L, 0L))
    }
}

class NaughtySoundSlotsTest {
    @org.junit.Test
    fun `naughty command detector`() {
        org.junit.Assert.assertTrue(NaughtySoundSlots.isNaughtyCommand("naughty suna do"))
        org.junit.Assert.assertTrue(NaughtySoundSlots.isNaughtyCommand("Naughty wala chalao"))
        org.junit.Assert.assertTrue(NaughtySoundSlots.isNaughtyCommand("naughty sunao"))
        org.junit.Assert.assertFalse(NaughtySoundSlots.isNaughtyCommand("naughty girl"))
        org.junit.Assert.assertFalse(NaughtySoundSlots.isNaughtyCommand("gaana suna do"))
    }
}
