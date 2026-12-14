package com.aura.aura_ui.data.preferences

import android.content.Context
import com.aura.aura_ui.agent.conversation.Persona
import com.aura.aura_ui.agent.conversation.PersonaMode
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.agent.conversation.PersonaOwner
import com.aura.aura_ui.agent.memory.UserProfileStore
import com.aura.aura_ui.voice.ElevenLabsSettings
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

/**
 * Where AURA's voice plays. AUTO prefers a connected Bluetooth/wired headset and falls back
 * to the phone speaker; PHONE_SPEAKER always uses the loudspeaker even with earbuds connected.
 * Read by AudioOutputRouter on every routing decision, so a change applies to the next reply.
 */
enum class AudioOutputMode(val label: String, val blurb: String) {
    AUTO("Auto", "Bluetooth first, phone speaker otherwise"),
    PHONE_SPEAKER("Phone speaker", "Always the loudspeaker"),
}

/** Reply/listening language the user picked in Settings → Voice (or onboarding quick setup). */
enum class VoiceLanguage(val label: String, val blurb: String) {
    ENGLISH("English", "Speak and reply in English"),
    HINDI("Hindi", "हिंदी में सुनो और हिंदी में जवाब दो"),
    HINGLISH_AUTO("Hinglish auto", "Follow the user's mix of Hindi and English"),
}

/**
 * Voice persona presets — one calm, clear voice per profile on every engine, so picking a
 * profile moves them all at once instead of leaving them disagreeing.
 *
 * - [pitch]/[rate] shape only the system TTS voice (fallback only).
 * - [localVoiceId] is the downloadable Piper voice (see `LocalVoices`): Lessac (warm, clear
 *   female) for FEMALE, Alan (calm, measured British male) for MALE, Amy for NEUTRAL.
 * - [geminiVoice] is the Gemini Live voice: Sulafat (warm) for FEMALE, Schedar (even and
 *   composed — the calmest male voice in the Live set) for MALE, Achird for NEUTRAL.
 * - [elevenLabsPresetId] is the ElevenLabs premade preset (see `ElevenLabsSettings.presets`):
 *   Rachel (calm female) for FEMALE/NEUTRAL, Sam (relaxed male) for MALE.
 * - [label] stays short for onboarding chips; [displayLabel] is the Settings row title.
 */
enum class VoiceProfile(
    val label: String,
    val blurb: String,
    val pitch: Float,
    val rate: Float,
    val localVoiceId: String,
    val geminiVoice: String,
    val elevenLabsPresetId: String,
) {
    FEMALE(
        "Female", "Warm, soft and caring", 1.08f, 0.94f,
        "en-US-AriaNeural", "Sulafat", "21m00Tcm4TlvDq8ikWAM",
    ),
    MALE(
        "Male", "Calm, clear and friendly", 0.88f, 0.95f,
        "en-GB-RyanNeural", "Schedar", "yoZ06aMxZJJ28mfd3POQ",
    ),
    NEUTRAL(
        "Neutral", "Plain and even", 1.0f, 1.0f,
        "en-US-JennyNeural", "Achird", "21m00Tcm4TlvDq8ikWAM",
    ),
    ;

    /** Settings → Voice row title, e.g. "Male — Calm". */
    val displayLabel: String
        get() = when (this) {
            FEMALE -> "Female — Warm"
            MALE -> "Male — Calm"
            NEUTRAL -> "Neutral"
        }
}

/**
 * Single store for the voice feature set: language, profile/persona, speed/pitch, continuous
 * (hands-free) mode. Lives in the existing `aura_voice_settings` file next to
 * `selected_voice_id` / `gemini_live_voice`, which [setProfile] keeps in sync.
 *
 * - Contract: every setter persists immediately and refreshes the saved persona prompt, so the
 *   prompt the model receives ([promptInstruction]) is always the one Settings shows.
 * - [setLanguage] also writes the shared profile language list ([UserProfileStore]) — that list
 *   is what both prompt planes already read, so the reply-language rule binds everywhere.
 */
object VoicePreferences {

    private const val PREFS = "aura_voice_settings"
    private const val KEY_LANGUAGE = "voice_language"
    private const val KEY_PROFILE = "voice_profile"
    private const val KEY_SPEED = "voice_speed"
    private const val KEY_PITCH = "voice_pitch"
    private const val KEY_INTENSITY = "persona_intensity"
    private const val KEY_PERSONA_STYLE = "persona_style"
    private const val KEY_CONTINUOUS = "continuous_mode"
    private const val KEY_AUDIO_OUTPUT = "audio_output_mode"
    private const val KEY_PERSONA_PROMPT = "persona_prompt"
    private const val KEY_PERSONA_PROMPT_VERSION = "persona_prompt_version"

    /**
     * Bump whenever [Persona.modeInstruction] changes. The persona prompt is cached in prefs
     * (Settings shows the saved copy), so without a version an upgraded character would never
     * reach existing installs until the user happened to move a slider.
     */
    private const val PERSONA_PROMPT_VERSION = 6 // v23: Ruby natural andaaz + R2 cue
    // Owned by VoiceSettingsScreen / CompanionConfig; written here only to keep engines in sync.
    private const val KEY_SELECTED_VOICE = "selected_voice_id"
    private const val KEY_GEMINI_VOICE = "gemini_live_voice"

    const val SPEED_MIN = 0.7f
    const val SPEED_MAX = 1.4f
    const val PITCH_MIN = 0.7f
    const val PITCH_MAX = 1.3f

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun language(context: Context): VoiceLanguage =
        runCatching { VoiceLanguage.valueOf(prefs(context).safeString(KEY_LANGUAGE, null) ?: "") }
            .getOrDefault(VoiceLanguage.ENGLISH)

    fun setLanguage(context: Context, language: VoiceLanguage) {
        prefs(context).edit().putString(KEY_LANGUAGE, language.name).apply()
        // The shared "languages AURA may speak" list drives Persona (Live) and ProfileBlock
        // (classic agent). Writing it here is what makes the choice take effect in both.
        val spoken = when (language) {
            VoiceLanguage.ENGLISH -> listOf("English")
            VoiceLanguage.HINDI -> listOf("Hindi", "English")
            VoiceLanguage.HINGLISH_AUTO -> listOf("Hindi", "English")
        }
        runCatching { UserProfileStore(context).setLanguages(spoken) }
        refreshPersonaPrompt(context)
    }

    fun profile(context: Context): VoiceProfile =
        runCatching { VoiceProfile.valueOf(prefs(context).safeString(KEY_PROFILE, null) ?: "") }
            .getOrDefault(VoiceProfile.FEMALE)

    fun setProfile(context: Context, profile: VoiceProfile) {
        prefs(context).edit()
            .putString(KEY_PROFILE, profile.name)
            .putString(KEY_SELECTED_VOICE, profile.localVoiceId)
            .putString(KEY_GEMINI_VOICE, profile.geminiVoice)
            .apply()
        // ElevenLabs follows the profile too. A custom voice id the user typed in is
        // left untouched (it still wins over the preset in ElevenLabsSettings.voiceId).
        ElevenLabsSettings.setPresetId(context, profile.elevenLabsPresetId)
        refreshPersonaPrompt(context)
    }

    /** User speed multiplier (slider), on top of the profile's own pace. */
    fun speed(context: Context): Float =
        prefs(context).safeFloat(KEY_SPEED, 1.0f).finiteCoerceIn(SPEED_MIN, SPEED_MAX, 1.0f)

    fun setSpeed(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_SPEED, value.finiteCoerceIn(SPEED_MIN, SPEED_MAX, 1.0f)).apply()
    }

    /** User pitch multiplier (slider), on top of the profile's own pitch. System voice only. */
    fun pitch(context: Context): Float =
        prefs(context).safeFloat(KEY_PITCH, 1.0f).finiteCoerceIn(PITCH_MIN, PITCH_MAX, 1.0f)

    fun setPitch(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_PITCH, value.finiteCoerceIn(PITCH_MIN, PITCH_MAX, 1.0f)).apply()
    }

    /** How strongly the caring/friendly persona shows, 0 (plain) .. 1 (very warm). */
    fun personaIntensity(context: Context): Float =
        prefs(context).safeFloat(KEY_INTENSITY, 0.6f).finiteCoerceIn(0f, 1f, 0.6f)

    fun setPersonaIntensity(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_INTENSITY, value.finiteCoerceIn(0f, 1f, 0.6f)).apply()
        refreshPersonaPrompt(context)
    }

    /**
     * Conversation mode (Settings → Voice → Conversation mode), layered on the voice
     * profile: STANDARD (the original friendly companion, the default), PROFESSIONAL
     * (formal, expert-like) or GF (romantic, caring, playful). The voice itself is never
     * changed by the mode; only the manner of speaking is.
     */
    fun personaStyle(context: Context): PersonaStyle =
        runCatching { PersonaStyle.valueOf(prefs(context).safeString(KEY_PERSONA_STYLE, null) ?: "") }
            .getOrElse {
                // No saved choice yet: with the female voice the two active modes are
                // Professional (the default) and GF Mode; other voices keep Standard.
                if (profile(context) == VoiceProfile.FEMALE) PersonaStyle.PROFESSIONAL
                else PersonaStyle.STANDARD
            }

    fun setPersonaStyle(context: Context, style: PersonaStyle) {
        prefs(context).edit().putString(KEY_PERSONA_STYLE, style.name).apply()
        refreshPersonaPrompt(context)
    }

    /** Hands-free continuous mode: after each reply the mic re-opens and stays open. */
    fun continuousMode(context: Context): Boolean =
        prefs(context).safeBoolean(KEY_CONTINUOUS, false)

    fun setContinuousMode(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_CONTINUOUS, enabled).apply()
    }

    /** Voice output routing choice (Settings → Voice → Audio output). Default Auto. */
    fun audioOutputMode(context: Context): AudioOutputMode =
        runCatching { AudioOutputMode.valueOf(prefs(context).safeString(KEY_AUDIO_OUTPUT, null) ?: "") }
            .getOrDefault(AudioOutputMode.AUTO)

    fun setAudioOutputMode(context: Context, mode: AudioOutputMode) {
        prefs(context).edit().putString(KEY_AUDIO_OUTPUT, mode.name).apply()
    }

    // Persona voice feel (v18): Butler measured, Dark deep and slow, Dost
    // quick. Shapes the system TTS voice only; Gemini Live / ElevenLabs
    // keep the voice profile the user picked.
    fun effectiveRate(context: Context): Float =
        (profile(context).rate * speed(context) *
            com.aura.aura_ui.presence.persona.PersonaCatalog.info(personaStyle(context))
                .voiceRateFactor).coerceIn(0.5f, 2.0f)

    fun effectivePitch(context: Context): Float =
        (profile(context).pitch * pitch(context) *
            com.aura.aura_ui.presence.persona.PersonaCatalog.info(personaStyle(context))
                .voicePitchFactor).coerceIn(0.5f, 2.0f)

    /**
     * BCP-47 tag for Android SpeechRecognizer, or null to leave the device default (English
     * behaviour unchanged). Hindi and Hinglish both recognise best as hi-IN; the on-device
     * Moonshine model is English-only, so callers must not use it for these two.
     */
    fun sttLanguageTag(context: Context): String? = when (language(context)) {
        VoiceLanguage.ENGLISH -> null
        VoiceLanguage.HINDI, VoiceLanguage.HINGLISH_AUTO -> "hi-IN"
    }

    fun containsDevanagari(text: String): Boolean = text.any { it in 'ऀ'..'ॿ' }

    /**
     * True when an English Piper voice cannot speak this reply: Devanagari text (an
     * English neural voice reading Hindi script is gibberish). Such replies go to
     * ElevenLabs when it is switched on (its multilingual model speaks Hindi);
     * otherwise the system voice is the last-resort fallback. Roman Hinglish and
     * English lines in Hindi mode still go through Piper, so the phone's built-in
     * voice is not heard just because Hindi mode is on.
     */
    fun piperCannotSpeak(text: String): Boolean = containsDevanagari(text)

    /** Locale for the system TTS voice, or null to keep the selected voice's own locale. */
    fun ttsLocale(context: Context, text: String): Locale? = when {
        containsDevanagari(text) || language(context) == VoiceLanguage.HINDI ->
            Locale.Builder().setLanguage("hi").setRegion("IN").build()
        language(context) == VoiceLanguage.HINGLISH_AUTO ->
            Locale.Builder().setLanguage("en").setRegion("IN").build()
        else -> null
    }

    /**
     * Fixed sample line for the Settings profile preview buttons. Roman Hindi-English on
     * purpose: ElevenLabs speaks it naturally, and the English Piper voices can still read
     * it (Devanagari would skip Piper and land on the system fallback).
     */
    const val PROFILE_PREVIEW_TEXT =
        "Namaste, main Iris hoon. Main aapki madad ke liye yahan hoon."

    /** Sample line for the ElevenLabs test button, in the chosen language. */
    fun previewText(context: Context): String {
        val name = safeName(PersonaOwner.get(context))
        return when (language(context)) {
            VoiceLanguage.HINDI ->
                if (name != null) "नमस्ते $name, मैं आइरिस हूँ। बताइए, आज मैं आपकी क्या मदद करूँ?"
                else "नमस्ते, मैं आइरिस हूँ। बताइए, आज मैं आपकी क्या मदद करूँ?"
            VoiceLanguage.HINGLISH_AUTO ->
                if (name != null) "Hi $name, main Iris hoon. Batao, aaj main tumhari kya help karoon?"
                else "Hi, main Iris hoon. Batao, aaj main tumhari kya help karoon?"
            VoiceLanguage.ENGLISH ->
                if (name != null) "Hi $name, I'm Iris. Tell me what you need and I'll take care of it."
                else "Hi, I'm Iris. Tell me what you need and I'll take care of it."
        }
    }

    /** One honest line for when the network/model is unreachable, in the chosen language. */
    fun offlineFallback(context: Context): String = when (language(context)) {
        VoiceLanguage.HINDI -> "माफ़ कीजिए, अभी नेटवर्क नहीं मिल रहा। थोड़ी देर में फिर कोशिश कीजिए।"
        VoiceLanguage.HINGLISH_AUTO -> "Sorry, abhi network nahi mil raha. Thodi der mein phir try karo."
        VoiceLanguage.ENGLISH -> "Sorry, I can't reach the network right now. Please try again in a bit."
    }

    /** True when [t] (or a cause) looks like a connectivity failure rather than a logic error. */
    fun isNetworkFailure(t: Throwable?): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            if (cur is UnknownHostException || cur is SocketTimeoutException ||
                cur is ConnectException
            ) return true
            val msg = cur.message?.lowercase().orEmpty()
            if (cur is IOException && (
                    "network" in msg || "timeout" in msg || "timed out" in msg ||
                        "unable to resolve" in msg || "connection" in msg || "offline" in msg
                    )
            ) return true
            cur = cur.cause
        }
        return false
    }

    // ── Persona prompt ───────────────────────────────────────────────────────

    /** The saved persona prompt (Settings shows it; the model receives it via [promptInstruction]). */
    fun personaPrompt(context: Context): String {
        val cached = prefs(context).safeString(KEY_PERSONA_PROMPT, null)?.takeIf { it.isNotBlank() }
        val current = prefs(context).safeInt(KEY_PERSONA_PROMPT_VERSION, 0) == PERSONA_PROMPT_VERSION
        if (cached != null && current) return cached
        return buildPersonaPrompt(context).also { savePersonaPrompt(context, it) }
    }

    /** Rebuild + save the persona prompt after any input (profile/intensity/name/language) changes. */
    fun refreshPersonaPrompt(context: Context) {
        savePersonaPrompt(context, buildPersonaPrompt(context))
    }

    private fun savePersonaPrompt(context: Context, prompt: String) {
        prefs(context).edit()
            .putString(KEY_PERSONA_PROMPT, prompt)
            .putInt(KEY_PERSONA_PROMPT_VERSION, PERSONA_PROMPT_VERSION)
            .apply()
    }

    /**
     * Language rule + persona, appended to the system instruction by both prompt planes.
     * Kept short: Persona/ProfileBlock already carry identity and the allowed-language list;
     * this only adds the reply-language behaviour and the chosen voice character.
     */
    fun promptInstruction(context: Context): String {
        val languageRule = when (language(context)) {
            VoiceLanguage.ENGLISH ->
                "Reply in English. If the user speaks Hindi or Hinglish, still answer in simple English."
            VoiceLanguage.HINDI ->
                "Reply in Hindi, the way it is spoken every day. If the user mixes in English " +
                    "words, you may keep those words, but the reply stays Hindi."
            VoiceLanguage.HINGLISH_AUTO ->
                "Follow the user's language exactly: if they speak Hindi, reply in Hindi; if " +
                    "they speak Hinglish (Hindi and English mixed in one sentence), reply in the " +
                    "same Hinglish mix and proportion; if they speak English, reply in English. " +
                    "Never force pure Hindi or pure English on a Hinglish speaker."
        }
        return "# Voice language and character\n$languageRule\n${personaPrompt(context)}"
    }

    private fun buildPersonaPrompt(context: Context): String {
        val name = safeName(PersonaOwner.get(context))
        val style = personaStyle(context)
        // Professional and GF carry their own forms of address (formal Sir/Ma'am/name, or
        // affectionate nicknames); the plain name line belongs to the standard companion.
        val address = if (name != null && style == PersonaStyle.STANDARD) {
            " Address the user as $name now and then, naturally, not in every sentence."
        } else {
            ""
        }
        // The character itself lives in Persona.modeInstruction (single source of truth,
        // including the platonic / not-a-real-person / no-dependence fences and the
        // intensity tiers). This store only maps the saved profile to a mode and adds the
        // one device-specific fact Persona cannot know: what to call the user.
        val mode = when (profile(context)) {
            VoiceProfile.FEMALE -> PersonaMode.FEMALE
            VoiceProfile.MALE -> PersonaMode.MALE
            VoiceProfile.NEUTRAL -> PersonaMode.NEUTRAL
        }
        return Persona.modeInstruction(
            mode, personaIntensity(context), style,
            assistantName = com.aura.aura_ui.personal.AssistantIdentity.current(context),
        ) + address
    }

    /** Same untrusted-name guard as Persona: letters/spaces only, short, few words. */
    private fun safeName(raw: String?): String? {
        val cleaned = raw
            ?.replace(Regex("""\s+"""), " ")
            ?.filter { it.isLetter() || it == ' ' || it == '\'' || it == '-' }
            ?.trim()
            ?.ifBlank { null }
            ?: return null
        if (cleaned.length > 40) return null
        val words = cleaned.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > 3) return null
        return words.joinToString(" ")
    }
}
