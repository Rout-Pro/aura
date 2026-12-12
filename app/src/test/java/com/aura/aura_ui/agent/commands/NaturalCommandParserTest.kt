package com.aura.aura_ui.agent.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalCommandParserTest {

    private fun plan(utterance: String): List<CommandStep> =
        (NaturalCommandParser.parse(utterance) as CommandParse.Plan).steps

    @Test
    fun `open app in Hinglish Hindi and English`() {
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram kholo"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("instagram khol do"))
        assertEquals(listOf(CommandStep.OpenApp("youtube")), plan("Open YouTube"))
        assertEquals(listOf(CommandStep.OpenApp("whatsapp")), plan("WhatsApp open karo"))
        assertEquals(listOf(CommandStep.OpenApp("google maps")), plan("Google Maps kholo"))
    }

    @Test
    fun `sections are taps not app launches`() {
        assertEquals("open_reels", (plan("Reels kholo").single() as CommandStep.TapKnownAction).actionId)
        assertEquals("open_reels", (plan("reels mein jao").single() as CommandStep.TapKnownAction).actionId)
        assertEquals("open_shorts", (plan("Shorts kholo").single() as CommandStep.TapKnownAction).actionId)
    }

    @Test
    fun `feed and navigation commands`() {
        assertEquals(listOf(CommandStep.NextItem), plan("Agli reel"))
        assertEquals(listOf(CommandStep.NextItem), plan("next video"))
        assertEquals(listOf(CommandStep.PreviousItem), plan("pichli reel"))
        assertEquals(listOf(CommandStep.Back), plan("Back jao"))
        assertEquals(listOf(CommandStep.Home), plan("home par jao"))
        assertEquals(listOf(CommandStep.Stop), plan("Ruk jao"))
        assertEquals(listOf(CommandStep.Stop), plan("stop"))
    }

    @Test
    fun `like current item`() {
        val step = plan("Isko like kar do").single() as CommandStep.TapKnownAction
        assertEquals("like", step.actionId)
    }

    @Test
    fun `multi-step command decomposes in order`() {
        val steps = plan("Instagram kholo, Reels mein jao aur next reel chalao")
        assertEquals(3, steps.size)
        assertEquals(CommandStep.OpenApp("instagram"), steps[0])
        assertEquals("open_reels", (steps[1] as CommandStep.TapKnownAction).actionId)
        assertEquals(CommandStep.NextItem, steps[2])
    }

    @Test
    fun `one unknown segment unclaims the whole utterance`() {
        // The second half is a real task; half-executing it would be worse
        // than handing the whole thing to the agent.
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("Instagram kholo aur Rahul ko message bhejo"),
        )
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("open Instagram and find the reel I saved yesterday"),
        )
    }

    @Test
    fun `send post delete require confirmation`() {
        assertTrue(plan("bhej do").single() is CommandStep.ConfirmTap)
        assertTrue(plan("post kar do").single() is CommandStep.ConfirmTap)
        assertTrue(plan("delete kar do").single() is CommandStep.ConfirmTap)
    }

    @Test
    fun `ambiguous reference asks instead of guessing`() {
        assertTrue(NaturalCommandParser.parse("isko kholo") is CommandParse.Clarify)
    }

    @Test
    fun `lock variants lock, bare band karo stays stop`() {
        assertEquals(listOf(CommandStep.LockScreen), plan("screen lock karo"))
        assertEquals(listOf(CommandStep.LockScreen), plan("device lock karo"))
        assertEquals(listOf(CommandStep.LockScreen), plan("mobile lock karo"))
        assertEquals(listOf(CommandStep.LockScreen), plan("lock the phone"))
        assertEquals(listOf(CommandStep.LockScreen), plan("screen band karo"))
        // Existing VoiceControl semantics: bare "band karo" = stop what you
        // are doing, never a surprise phone lock.
        assertEquals(listOf(CommandStep.Stop), plan("band karo"))
    }

    @Test
    fun `unlock only wakes to lock screen`() {
        assertEquals(listOf(CommandStep.WakeToLockScreen), plan("unlock karo"))
        assertEquals(listOf(CommandStep.WakeToLockScreen), plan("phone unlock karo"))
        assertEquals(listOf(CommandStep.WakeToLockScreen), plan("unlock the phone"))
    }

    @Test
    fun `capture and background reading are refused not delegated`() {
        assertTrue(NaturalCommandParser.parse("screenshot lo") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("photo kheecho") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("meri location bhejo") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("notifications padho") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("whatsapp message padho") is CommandParse.Refused)
        assertTrue(
            NaturalCommandParser.parse("screenshot lo aur Instagram kholo") is CommandParse.Refused,
        )
    }

    @Test
    fun `ordinary tasks are not claimed`() {
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("kal subah 7 baje ka alarm lagao"),
        )
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("pause the video"),
        )
        assertEquals(CommandParse.NotACommand, NaturalCommandParser.parse(""))
    }
}
