package com.aura.aura_ui.presentation.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FunnyReactionTest {

    @Test
    fun `laughter and emoji are funny`() {
        assertTrue(FunnyChatDetector.isFunny("hahaha ye kya tha"))
        assertTrue(FunnyChatDetector.isFunny("hehehe mast"))
        assertTrue(FunnyChatDetector.isFunny("bahut funny hai 😂"))
        assertTrue(FunnyChatDetector.isFunny("🤣🤣"))
    }

    @Test
    fun `mazaak words are funny`() {
        assertTrue(FunnyChatDetector.isFunny("ek joke sunao"))
        assertTrue(FunnyChatDetector.isFunny("mazaak kar rahi ho kya"))
        assertTrue(FunnyChatDetector.isFunny("hasi aa gayi mujhe"))
        assertTrue(FunnyChatDetector.isFunny("मजाक मत करो"))
    }

    @Test
    fun `love chat is love`() {
        assertTrue(LoveChatDetector.isLove("I love you Iris"))
        assertTrue(LoveChatDetector.isLove("tum bahut pyaari ho ❤️"))
        assertTrue(LoveChatDetector.isLove("mera dil khush ho gaya"))
        assertFalse(LoveChatDetector.isLove("kal subah utha dena"))
    }

    @Test
    fun `cool chat is cool`() {
        assertTrue(CoolChatDetector.isCool("bahut cool lag rahi ho 😎"))
        assertTrue(CoolChatDetector.isCool("full swag attitude"))
        assertFalse(CoolChatDetector.isCool("kal subah utha dena"))
    }

    @Test
    fun `shock chat is shock`() {
        assertTrue(ShockChatDetector.isShock("kya?! sach mein?! 😱"))
        assertTrue(ShockChatDetector.isShock("main hairan ho gayi"))
        assertFalse(ShockChatDetector.isShock("kal subah utha dena"))
    }

    @Test
    fun `abusive chat is angry`() {
        assertTrue(AngryChatDetector.isAngry("bewakoof ho kya"))
        assertTrue(AngryChatDetector.isAngry("shut up idiot"))
        assertFalse(AngryChatDetector.isAngry("kal subah utha dena"))
    }

    @Test
    fun `rose and shy chat`() {
        assertTrue(RoseChatDetector.isRose("I love you Iris"))
        assertTrue(RoseChatDetector.isRose("main tumse pyaar karta hoon"))
        assertTrue(ShyChatDetector.isShy("tum bahut sundar ho"))
        assertTrue(ShyChatDetector.isShy("kitni cute ho 🥺"))
        assertFalse(RoseChatDetector.isRose("kal subah utha dena"))
        assertFalse(ShyChatDetector.isShy("kal subah utha dena"))
    }

    @Test
    fun `sad chat is cry`() {
        assertTrue(CryChatDetector.isCry("main bahut dukhi hoon 😭"))
        assertTrue(CryChatDetector.isCry("rona aa raha hai"))
        assertFalse(CryChatDetector.isCry("kal subah utha dena"))
    }

    @Test
    fun `normal chat is not funny`() {
        assertFalse(FunnyChatDetector.isFunny("kal subah 7 baje utha dena"))
        assertFalse(FunnyChatDetector.isFunny("YouTube open karo"))
        assertFalse(FunnyChatDetector.isFunny(""))
        assertFalse(FunnyChatDetector.isFunny("battery kitni hai"))
    }

    // ---- v28 detectors ----

    @Test
    fun `v28 mood detectors fire`() {
        assertTrue(FrustratedChatDetector.isFrustrated("bahut pareshan ho gaya hoon"))
        assertTrue(FrustratedChatDetector.isFrustrated("tang aa gaya is kaam se"))
        assertTrue(SleepyChatDetector.isSleepy("good night Iris, sone ja raha hoon"))
        assertTrue(SleepyChatDetector.isSleepy("neend aa rahi hai 😴"))
        assertTrue(MadChatDetector.isMad("mujhe bahut gussa aa raha hai"))
        assertTrue(StudyChatDetector.isStudy("kal exam hai, padhai ka stress hai"))
        assertTrue(SadCalmChatDetector.isSadCalm("aaj bahut thak gaya hoon"))
        assertTrue(RomanticTeaseChatDetector.isRomanticTease("flirt kar rahi ho kya 😏"))
        assertTrue(SulkyChatDetector.isSulky("main naraz hoon, manaao mujhe"))
        assertTrue(MorningChatDetector.isMorning("good morning Iris, uth gaya"))
        assertTrue(PlayfulChatDetector.isPlayful("masti karo na 😛"))
        assertTrue(AloofChatDetector.isAloof("whatever, ignore karo 🙄"))
        assertTrue(ShySelfieChatDetector.isShySelfie("ek selfie bhej do 📸"))
        assertTrue(CatPawChatDetector.isCatPaw("nyaa, billi jaise panja dikhao 🐾"))
        assertTrue(StartledChatDetector.isStartled("main chaunk gaya achanak"))
        assertTrue(StartledChatDetector.isStartled("dar gaya main 😨"))
        assertTrue(ShySideChatDetector.isShySide("nazar chura rahi ho, awkward lag raha"))
        assertTrue(CoyChatDetector.isCoy("kitni pyaari lag rahi ho aaj"))
        assertTrue(BounceChatDetector.isBounce("paas aa jao, aa gayi main 🤗"))
        assertTrue(DanceChatDetector.isDance("dance karo, gaana bajao 💃"))
        assertTrue(DemonChatDetector.isDemon("shaitan ho tum, shararti 😈"))
        assertTrue(RomanticChatDetector.isRomantic("kuch romantic baat karo"))
        assertTrue(RainyChatDetector.isRainy("baarish mein udaas hoon"))
        assertTrue(RainyChatDetector.isRainy("aaj mood off hai"))
        assertTrue(SleepyShyChatDetector.isSleepyShy("late night baat karte hain"))
    }

    @Test
    fun `v28 detectors stay quiet on normal chat`() {
        val normal = "kal subah 7 baje utha dena"
        assertFalse(FrustratedChatDetector.isFrustrated(normal))
        assertFalse(SleepyChatDetector.isSleepy(normal))
        assertFalse(MadChatDetector.isMad(normal))
        assertFalse(StudyChatDetector.isStudy(normal))
        assertFalse(SadCalmChatDetector.isSadCalm(normal))
        assertFalse(SulkyChatDetector.isSulky(normal))
        assertFalse(MorningChatDetector.isMorning(normal))
        assertFalse(DanceChatDetector.isDance(normal))
        assertFalse(DemonChatDetector.isDemon(normal))
        assertFalse(RomanticChatDetector.isRomantic(normal))
        assertFalse(RainyChatDetector.isRainy("baarish ho rahi hai bahar"))
        assertFalse(CatPawChatDetector.isCatPaw(normal))
    }

    @Test
    fun `negation guard blocks v28 reactions`() {
        assertFalse(MadChatDetector.isMad("gussa nahi hai mujhe"))
        assertFalse(SleepyChatDetector.isSleepy("neend nahi aa rahi"))
        assertFalse(FrustratedChatDetector.isFrustrated("pareshan nahi hoon main"))
        assertFalse(SulkyChatDetector.isSulky("naraz nahi hoon tumse"))
    }

    @Test
    fun `every reaction kind has a label except none`() {
        for (kind in ReactionKind.values()) {
            if (kind == ReactionKind.NONE) {
                assertTrue(reactionLabel(kind) == null)
            } else {
                assertTrue(reactionLabel(kind)!!.isNotBlank())
            }
        }
    }

    @Test
    fun `ni-ni sound only for romantic reactions when enabled and unmuted`() {
        val romantic = listOf(
            ReactionKind.LOVE, ReactionKind.ROSE,
            ReactionKind.ROMANTIC, ReactionKind.ROMANTIC_TEASE,
        )
        for (kind in romantic) {
            assertTrue(
                com.aura.aura_ui.voice.RomanticNiNiSound
                    .shouldPlay(kind, enabled = true, muted = false),
            )
            // Toggle off = silent.
            assertFalse(
                com.aura.aura_ui.voice.RomanticNiNiSound
                    .shouldPlay(kind, enabled = false, muted = false),
            )
            // BIG MUTE = silent.
            assertFalse(
                com.aura.aura_ui.voice.RomanticNiNiSound
                    .shouldPlay(kind, enabled = true, muted = true),
            )
        }
        for (kind in ReactionKind.values()) {
            if (kind !in romantic) {
                assertFalse(
                    com.aura.aura_ui.voice.RomanticNiNiSound
                        .shouldPlay(kind, enabled = true, muted = false),
                )
            }
        }
    }
}
