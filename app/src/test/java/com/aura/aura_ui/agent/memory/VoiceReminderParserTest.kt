package com.aura.aura_ui.agent.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The reminder fast-path. Two halves, same as VoiceControl: the shapes it must
 * catch (or the reminder silently depends on the model calling a tool), and
 * the shapes it must NOT swallow (or a real task turns into a notification
 * that rings later about nothing).
 */
class VoiceReminderParserTest {

    private fun parsed(utterance: String): VoiceReminderParser.Parsed {
        val result = VoiceReminderParser.parse(utterance)
        assertTrue("should parse: $utterance", result != null)
        return result!!
    }

    private fun rejected(utterance: String) =
        assertNull("should fall through to the agent: $utterance", VoiceReminderParser.parse(utterance))

    // ── Hinglish shapes ────────────────────────────────────────────────────

    @Test fun `minute baad yaad dilana`() {
        val p = parsed("10 minute baad mujhe paani peene ka yaad dilana")
        assertEquals(10 * 60_000L, p.delayMs)
        assertEquals("Paani peene", p.text)
        assertTrue(p.hindi)
    }

    @Test fun `spoken number words and ghante`() {
        val p = parsed("do ghante baad reminder lagao, mummy ko call karna hai")
        assertEquals(2 * 3_600_000L, p.delayMs)
        assertEquals("Mummy ko call karna hai", p.text)
    }

    @Test fun `aadha ghanta`() {
        val p = parsed("aadha ghanta baad yaad dila do dawai leni hai")
        assertEquals(30 * 60_000L, p.delayMs)
        assertEquals("Dawai leni hai", p.text)
    }

    @Test fun `devanagari`() {
        val p = parsed("दस मिनट बाद मुझे पानी पीने का याद दिलाना")
        assertEquals(10 * 60_000L, p.delayMs)
        assertTrue(p.hindi)
    }

    @Test fun `no body still rings as a plain reminder`() {
        val p = parsed("15 minute baad yaad dilana")
        assertEquals(15 * 60_000L, p.delayMs)
        assertEquals("Reminder", p.text)
    }

    // ── English shapes ─────────────────────────────────────────────────────

    @Test fun `remind me in minutes`() {
        val p = parsed("Remind me in 20 minutes to take medicine.")
        assertEquals(20 * 60_000L, p.delayMs)
        assertEquals("Take medicine", p.text)
        assertTrue(!p.hindi)
    }

    @Test fun `set a reminder after an hour`() {
        val p = parsed("set a reminder after 1 hour for the meeting")
        assertEquals(3_600_000L, p.delayMs)
    }

    // ── Must fall through to the agent ─────────────────────────────────────

    @Test fun `absolute time is the agent's job`() {
        // No relative duration — the set_reminder tool resolves "kal subah 7".
        rejected("kal subah 7 baje mujhe gym ka yaad dilana")
        rejected("remind me tomorrow at 9 to call the dentist")
    }

    @Test fun `trigger without duration`() {
        rejected("yaad dilana mujhe kal")
        rejected("reminder lagao")
    }

    @Test fun `duration without trigger is a task`() {
        rejected("10 minute baad WhatsApp kholo")
        rejected("play music for 30 minutes")
    }

    @Test fun `past reference is not a reminder`() {
        rejected("remind me what happened 10 minutes ago")
    }

    @Test fun `absurd durations are rejected`() {
        rejected("10000 ghante baad yaad dilana")
        rejected("0 minute baad yaad dilana")
    }

    @Test fun `spoken delay formatting`() {
        assertEquals("10 minute", VoiceReminderParser.spokenDelay(600_000L, hindi = true))
        assertEquals("1 ghanta", VoiceReminderParser.spokenDelay(3_600_000L, hindi = true))
        assertEquals("2 ghante", VoiceReminderParser.spokenDelay(7_200_000L, hindi = true))
        assertEquals("20 minutes", VoiceReminderParser.spokenDelay(1_200_000L, hindi = false))
    }
}
