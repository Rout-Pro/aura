package com.aura.aura_ui.presence.persona

import com.aura.aura_ui.agent.conversation.PersonaStyle

/**
 * Iris v18 — display + voice metadata for every conversation style, in one
 * place. Settings, the character companion and the live wallpaper all read
 * from here so a persona's name, accent and voice feel can never disagree
 * between surfaces. Pure data (ARGB as Long) so it unit-tests without Android.
 *
 * [voiceRateFactor] shapes neural speaking pace; [voicePitchFactor] is legacy
 * (the fallback engine); Gemini Live and ElevenLabs keep the voice the user
 * picked in Settings → Voice. [suggestedVoiceProfile] is a hint shown in
 * Settings, never applied behind the user's back.
 */
data class PersonaInfo(
    val style: PersonaStyle,
    /** Settings row title, e.g. "Butler Mode". */
    val displayName: String,
    /** The name the persona answers to in conversation. */
    val personaName: String,
    /** One professional-English line for Settings. */
    val blurb: String,
    /** Accent colour (ARGB) for the character companion and wallpaper. */
    val accentArgb: Long,
    val voiceRateFactor: Float = 1f,
    val voicePitchFactor: Float = 1f,
    /** VoiceProfile name that suits this persona, as a Settings hint only. */
    val suggestedVoiceProfile: String? = null,
)

object PersonaCatalog {

    val all: List<PersonaInfo> = listOf(
        PersonaInfo(
            style = PersonaStyle.STANDARD,
            displayName = "Standard",
            personaName = "Iris",
            blurb = "Warm, friendly companion",
            accentArgb = 0xFF5B6FE0,
        ),
        PersonaInfo(
            style = PersonaStyle.PROFESSIONAL,
            displayName = "Professional Mode",
            personaName = "Iris",
            blurb = "Sharp, warm assistant in Hinglish; calls you Boss",
            accentArgb = 0xFF2E7CF6,
        ),
        PersonaInfo(
            style = PersonaStyle.GF,
            displayName = "GF Mode",
            personaName = "Ruby",
            blurb = "Ruby — romantic, caring and playful Hinglish",
            accentArgb = 0xFFEC4899,
        ),
        PersonaInfo(
            style = PersonaStyle.BUTLER,
            displayName = "Butler Mode",
            personaName = "Butler",
            blurb = "Calm, loyal household aide; measured, dry wit, calls you Sir",
            accentArgb = 0xFFC9A227,
            voiceRateFactor = 0.92f,
            voicePitchFactor = 0.85f,
            suggestedVoiceProfile = "MALE",
        ),
        PersonaInfo(
            style = PersonaStyle.DARK,
            displayName = "Dark Persona",
            personaName = "Dark",
            blurb = "Deep, heavy, slow-spoken presence; few words, full weight",
            accentArgb = 0xFF7C3AED,
            voiceRateFactor = 0.86f,
            voicePitchFactor = 0.74f,
            suggestedVoiceProfile = "MALE",
        ),
        PersonaInfo(
            style = PersonaStyle.DOST,
            displayName = "Dost Mode",
            personaName = "Dost",
            blurb = "Fast, warm best-friend energy in Hinglish",
            accentArgb = 0xFF22C55E,
            voiceRateFactor = 1.1f,
            voicePitchFactor = 1.04f,
            suggestedVoiceProfile = "MALE",
        ),
    )

    fun info(style: PersonaStyle): PersonaInfo = all.first { it.style == style }

    fun displayName(style: PersonaStyle): String = info(style).displayName
}
