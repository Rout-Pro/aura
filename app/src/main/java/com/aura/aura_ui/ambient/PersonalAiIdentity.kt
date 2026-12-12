package com.aura.aura_ui.ambient

import android.content.Context
import com.aura.aura_ui.agent.conversation.PersonaMode
import com.aura.aura_ui.data.preferences.VoiceLanguage
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.intelligence.ProactiveFrequency
import com.aura.aura_ui.intelligence.ProactiveSettings

/**
 * Personal AI Identity: ONE settings model for personality, language,
 * voice, style, formality, verbosity and proactive behaviour — layered
 * over the existing stores instead of duplicating them:
 *  - personality / voice / language / intensity read and write through
 *    [VoicePreferences] (which already keeps every voice engine and the
 *    persona prompt in sync);
 *  - proactive level reads and writes through
 *    [com.aura.aura_ui.intelligence.ProactiveSettings] in [IntelligenceStore];
 *  - only the genuinely new fields (formality, verbosity, style note) live
 *    in [AmbientStore].
 *
 * The character itself is NOT redefined here: [com.aura.aura_ui.agent.conversation.Persona.modeInstruction]
 * stays the single source of truth (warm caring female / calm male /
 * neutral, always platonic, always honestly an AI). [IdentitySettings.promptDelta]
 * contributes only the formality/verbosity/proactive lines plus the fence
 * restated, so appending it next to the existing voice instruction never
 * doubles the character text. There is no romantic mode in this model, by
 * design, and no setting can create one.
 */
enum class PersonalityStyle(val label: String, val blurb: String) {
    WARM_CARING_FEMALE("Female — Warm", "Warm, caring and supportive, like a helpful friend"),
    CALM_MALE("Male — Calm", "Calm, steady and clear"),
    NEUTRAL("Neutral", "Plain, even and to the point"),
}

enum class Formality(val label: String) {
    CASUAL("Casual"),
    BALANCED("Balanced"),
    FORMAL("Formal"),
}

enum class Verbosity(val label: String) {
    BRIEF("Brief"),
    BALANCED("Balanced"),
    DETAILED("Detailed"),
}

enum class ProactiveLevel(val label: String, val blurb: String) {
    OFF("Off", "AURA never suggests anything unprompted"),
    LOW("Low", "At most one gentle suggestion a day"),
    NORMAL("Normal", "A few suggestions a day, outside quiet hours"),
}

data class IdentitySettings(
    val style: PersonalityStyle = PersonalityStyle.WARM_CARING_FEMALE,
    val language: VoiceLanguage = VoiceLanguage.HINGLISH_AUTO,
    /** Persona warmth 0 (plain) .. 1 (very warm), as in Settings → Voice. */
    val intensity: Float = 0.6f,
    val formality: Formality = Formality.BALANCED,
    val verbosity: Verbosity = Verbosity.BALANCED,
    val proactiveLevel: ProactiveLevel = ProactiveLevel.OFF,
    /** Short user-written style preference, e.g. "use simple words". */
    val styleNote: String = "",
) {
    fun voiceProfile(): VoiceProfile = when (style) {
        PersonalityStyle.WARM_CARING_FEMALE -> VoiceProfile.FEMALE
        PersonalityStyle.CALM_MALE -> VoiceProfile.MALE
        PersonalityStyle.NEUTRAL -> VoiceProfile.NEUTRAL
    }

    fun personaMode(): PersonaMode = when (style) {
        PersonalityStyle.WARM_CARING_FEMALE -> PersonaMode.FEMALE
        PersonalityStyle.CALM_MALE -> PersonaMode.MALE
        PersonalityStyle.NEUTRAL -> PersonaMode.NEUTRAL
    }

    /** Fold the proactive level into existing proactive settings, keeping the rest. */
    fun applyToProactive(base: ProactiveSettings): ProactiveSettings = when (proactiveLevel) {
        ProactiveLevel.OFF -> base.copy(masterEnabled = false)
        ProactiveLevel.LOW -> base.copy(
            masterEnabled = true,
            frequency = ProactiveFrequency.LOW,
        )
        ProactiveLevel.NORMAL -> base.copy(
            masterEnabled = true,
            frequency = ProactiveFrequency.NORMAL,
        )
    }

    /**
     * The ambient prompt delta: formality, verbosity, proactive stance and
     * the identity fence. Append AFTER the existing voice instruction
     * ([VoicePreferences.promptInstruction]); it intentionally does not
     * repeat the character text.
     */
    fun promptDelta(): String = buildString {
        appendLine("# Personal AI identity (user-chosen)")
        appendLine(
            "You are AURA, an AI companion — not a human, and you never claim to be one. " +
                "Your warmth is friendly and platonic, always: never romantic, flirtatious " +
                "or possessive, whatever the conversation suggests.",
        )
        appendLine(
            when (formality) {
                Formality.CASUAL ->
                    "Formality: casual and relaxed, like talking to a friend; " +
                        "in Hindi/Hinglish prefer tum over aap unless the user uses aap."
                Formality.BALANCED ->
                    "Formality: balanced — friendly but respectful; match the user's " +
                        "own level (tum for tum, aap for aap)."
                Formality.FORMAL ->
                    "Formality: polite and formal; in Hindi/Hinglish use aap."
            },
        )
        appendLine(
            when (verbosity) {
                Verbosity.BRIEF ->
                    "Length: brief. Answer in one or two short sentences unless asked for more."
                Verbosity.BALANCED ->
                    "Length: balanced. Enough detail to be useful, no padding."
                Verbosity.DETAILED ->
                    "Length: detailed. Explain the reasoning and the next step, " +
                        "while staying easy to follow when spoken aloud."
            },
        )
        appendLine(
            when (proactiveLevel) {
                ProactiveLevel.OFF ->
                    "Proactive suggestions are OFF: do not offer unprompted suggestions."
                ProactiveLevel.LOW ->
                    "Proactive suggestions are LOW: offer at most one gentle, " +
                        "clearly useful suggestion, and only when it truly fits."
                ProactiveLevel.NORMAL ->
                    "Proactive suggestions are ON: you may offer a useful next step " +
                        "when one clearly fits, with the reason."
            },
        )
        sanitizedStyleNote().takeIf { it.isNotBlank() }?.let { note ->
            appendLine("User's own style preference: $note")
        }
    }.trimEnd()

    /** Style note is user free text landing in a prompt: one line, capped. */
    fun sanitizedStyleNote(): String =
        styleNote.replace(Regex("\\s+"), " ").trim().take(MAX_STYLE_NOTE_CHARS)

    companion object {
        const val MAX_STYLE_NOTE_CHARS = 160

        /** Build the unified model from the existing stores' current values. */
        fun fromExisting(
            profile: VoiceProfile,
            language: VoiceLanguage,
            intensity: Float,
            proactive: ProactiveSettings,
            formality: Formality = Formality.BALANCED,
            verbosity: Verbosity = Verbosity.BALANCED,
            styleNote: String = "",
        ): IdentitySettings = IdentitySettings(
            style = when (profile) {
                VoiceProfile.FEMALE -> PersonalityStyle.WARM_CARING_FEMALE
                VoiceProfile.MALE -> PersonalityStyle.CALM_MALE
                VoiceProfile.NEUTRAL -> PersonalityStyle.NEUTRAL
            },
            language = language,
            intensity = intensity.coerceIn(0f, 1f),
            formality = formality,
            verbosity = verbosity,
            proactiveLevel = when {
                !proactive.masterEnabled -> ProactiveLevel.OFF
                proactive.frequency == ProactiveFrequency.LOW -> ProactiveLevel.LOW
                else -> ProactiveLevel.NORMAL
            },
            styleNote = styleNote,
        )
    }
}

/**
 * Android glue: load/save [IdentitySettings] through the existing stores.
 * Saving moves voice profile, language, intensity and proactive settings
 * together so Settings, the Live plane and the classic agent lane can
 * never disagree about who AURA is being.
 */
object PersonalAiIdentityStore {

    fun load(context: Context): IdentitySettings {
        val app = context.applicationContext
        IntelligenceStore.hydrate(app)
        AmbientStore.hydrate(app)
        val extras = AmbientStore.identityExtras.value
        return IdentitySettings.fromExisting(
            profile = VoicePreferences.profile(app),
            language = VoicePreferences.language(app),
            intensity = VoicePreferences.personaIntensity(app),
            proactive = IntelligenceStore.settings.value,
            formality = extras.formality,
            verbosity = extras.verbosity,
            styleNote = extras.styleNote,
        )
    }

    fun save(context: Context, settings: IdentitySettings) {
        val app = context.applicationContext
        VoicePreferences.setProfile(app, settings.voiceProfile())
        VoicePreferences.setLanguage(app, settings.language)
        VoicePreferences.setPersonaIntensity(app, settings.intensity)
        IntelligenceStore.updateSettings(app) { base -> settings.applyToProactive(base) }
        AmbientStore.saveIdentityExtras(
            app,
            IdentityExtras(
                formality = settings.formality,
                verbosity = settings.verbosity,
                styleNote = settings.sanitizedStyleNote(),
            ),
        )
    }
}
