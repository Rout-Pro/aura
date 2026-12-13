package com.aura.aura_ui.data.preferences

import android.content.Context
import com.aura.aura_ui.agent.conversation.PersonaStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Conversation mode (Standard / Professional / GF): the choice must persist across
 * restarts, reach the prompt both planes receive, and never move the voice profile.
 */
@RunWith(RobolectricTestRunner::class)
class VoicePreferencesStyleTest {

    private val ctx: Context = RuntimeEnvironment.getApplication()

    @Test fun `default conversation mode is standard`() {
        assertEquals(PersonaStyle.STANDARD, VoicePreferences.personaStyle(ctx))
    }

    @Test fun `professional mode persists and reaches the prompt`() {
        VoicePreferences.setPersonaStyle(ctx, PersonaStyle.PROFESSIONAL)
        assertEquals(PersonaStyle.PROFESSIONAL, VoicePreferences.personaStyle(ctx))
        val prompt = VoicePreferences.promptInstruction(ctx).lowercase()
        assertTrue(prompt.contains("professional mode"))
        assertTrue(prompt.contains("lead with the answer"))
    }

    @Test fun `gf mode persists and reaches the prompt with its fences`() {
        VoicePreferences.setPersonaStyle(ctx, PersonaStyle.GF)
        assertEquals(PersonaStyle.GF, VoicePreferences.personaStyle(ctx))
        val prompt = VoicePreferences.promptInstruction(ctx).lowercase()
        assertTrue(prompt.contains("gf mode"))
        assertTrue(prompt.contains("sona, babu or jaan"))
        assertTrue(prompt.contains("never a real girlfriend"))
    }

    @Test fun `changing the mode never changes the voice profile`() {
        VoicePreferences.setProfile(ctx, VoiceProfile.MALE)
        VoicePreferences.setPersonaStyle(ctx, PersonaStyle.GF)
        assertEquals(VoiceProfile.MALE, VoicePreferences.profile(ctx))
        VoicePreferences.setPersonaStyle(ctx, PersonaStyle.PROFESSIONAL)
        assertEquals(VoiceProfile.MALE, VoicePreferences.profile(ctx))
    }
}
