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
}
