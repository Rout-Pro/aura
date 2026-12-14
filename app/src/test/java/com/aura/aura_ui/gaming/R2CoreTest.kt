package com.aura.aura_ui.gaming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v23 R2 Command: trigger parsing, spoken-line rules, echo lock, sliders. */
class R2CoreTest {

    @Test fun `user exact phrase parses to the directive`() {
        assertEquals("medkit de", R2Core.parseTrigger("R2 usko bol medkit de"))
        assertEquals("medkit de", R2Core.parseTrigger("R2, usko bol medkit de."))
    }

    @Test fun `trigger variants with instruction parse`() {
        assertEquals("cover karo", R2Core.parseTrigger("r 2 cover karo"))
        assertEquals("loot de", R2Core.parseTrigger("artu usko bol loot de"))
        assertEquals("aa jao", R2Core.parseTrigger("aar tu bolo aa jao"))
        assertEquals("revive karo", R2Core.parseTrigger("are two revive karo"))
        assertEquals("medkit de", R2Core.parseTrigger("suno r2 usko bol medkit de"))
    }

    @Test fun `no trigger or no instruction is not a command`() {
        assertNull(R2Core.parseTrigger("medkit de do yaar"))
        assertNull(R2Core.parseTrigger("R2"))
        assertNull(R2Core.parseTrigger("R2 usko bol"))
        assertNull(R2Core.parseTrigger("R2 ok"))
        assertNull(R2Core.parseTrigger(""))
        // Trigger mentioned mid-sentence is squad chatter, not steering.
        assertNull(R2Core.parseTrigger("bhai r2 wala banda aa gaya"))
    }

    @Test fun `spoken line never carries trigger or confirmation`() {
        val line = R2Core.toSpokenLine("medkit de", R2Mood.SWEET)
        assertEquals("Suno na, mujhe medkit de do na please!", line)
        for (mood in R2Mood.entries) {
            val out = R2Core.toSpokenLine("r2 ok loot de", mood).lowercase()
            assertFalse(out.contains("r2"))
            assertFalse(out.startsWith("ok"))
            assertFalse(out.contains("theek hai"))
            assertFalse(out.contains("samajh gayi"))
        }
    }

    @Test fun `mood changes the andaaz`() {
        val directive = "medkit de"
        assertTrue(R2Core.toSpokenLine(directive, R2Mood.NAKHRE).contains("baat nahi karungi"))
        assertTrue(R2Core.toSpokenLine(directive, R2Mood.SHY).startsWith("Um"))
        assertTrue(R2Core.toSpokenLine(directive, R2Mood.TEASING).startsWith("Oyee"))
        assertTrue(R2Core.toSpokenLine("cover karo", R2Mood.SWEET).contains("cover kar do"))
    }

    @Test fun `identity question gets the honest AI answer`() {
        assertTrue(R2Core.isIdentityQuestion("tu AI hai kya?"))
        assertTrue(R2Core.isIdentityQuestion("tum asli ladki ho?"))
        assertTrue(R2Core.isIdentityQuestion("ye recording hai kya"))
        assertFalse(R2Core.isIdentityQuestion("medkit de do"))
        for (mood in R2Mood.entries) {
            val answer = R2Core.identityAnswer(mood)
            assertTrue(answer.contains("AI companion"))
            assertTrue(answer.contains("asli ladki nahi"))
        }
    }

    @Test fun `game noise fragments are ignored`() {
        assertTrue(R2Core.isLikelyNoise("boom"))
        assertTrue(R2Core.isLikelyNoise("aa aa aa"))
        assertFalse(R2Core.isLikelyNoise("R2 usko bol medkit de"))
    }

    @Test fun `echo lock mutes while speaking plus 500ms cooldown`() {
        val lock = EchoLock()
        assertTrue(lock.canListen(0L))
        lock.onSpeakStart()
        assertFalse(lock.canListen(1_000L))
        lock.onSpeakEnd(2_000L)
        assertFalse(lock.canListen(2_499L))
        assertEquals(1L, lock.cooldownRemainingMs(2_499L))
        assertTrue(lock.canListen(2_500L))
        assertEquals(EchoLock.State.LISTENING, lock.state)
    }

    @Test fun `sliders map to real rate pitch and style`() {
        // Speed slider is the real rate; Sexy style slows it further.
        assertEquals(1.03f, R2Core.rateOverride(1.03f, R2VoiceStyle.LOVELY_SWEET), 0.001f)
        assertTrue(
            R2Core.rateOverride(1.03f, R2VoiceStyle.SEXY) <
                R2Core.rateOverride(1.03f, R2VoiceStyle.LOVELY_SWEET),
        )
        // Sweetness raises pitch; Sexy lowers it.
        assertTrue(R2Core.sweetnessPitch(100) > R2Core.sweetnessPitch(0))
        assertTrue(
            R2Core.pitchOverride(75, R2VoiceStyle.SEXY) <
                R2Core.pitchOverride(75, R2VoiceStyle.LOVELY_SWEET),
        )
        assertEquals(
            com.aura.aura_ui.voice.neural.SpeakingStyle.GENTLE,
            R2Core.sweetnessStyle(75, R2VoiceStyle.LOVELY_SWEET),
        )
        assertEquals(
            com.aura.aura_ui.voice.neural.SpeakingStyle.CONVERSATIONAL,
            R2Core.sweetnessStyle(75, R2VoiceStyle.SEXY),
        )
        // Lovely Sweet is the default voice identity.
        assertEquals("lovely-sweet", R2VoiceStyle.LOVELY_SWEET.identityId)
        assertTrue(
            com.aura.aura_ui.voice.neural.NeuralVoiceCatalog
                .byId("lovely-sweet").hasOnline,
        )
    }

    @Test fun `cue lines are clean spoken lines`() {
        for (cue in R2Cue.entries) {
            for (mood in R2Mood.entries) {
                val line = R2Core.cueLine(cue, mood)
                assertTrue(line.isNotBlank())
                assertFalse(line.lowercase().contains("r2"))
            }
        }
    }
}
