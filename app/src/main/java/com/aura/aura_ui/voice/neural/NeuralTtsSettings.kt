package com.aura.aura_ui.voice.neural

import android.content.Context

/**
 * Persisted Neural TTS choices (Settings → Voice → Neural TTS).
 *
 * - Contract: every setter writes immediately; [AuraTTSManager] reads per
 *   utterance, so a change applies to the next sentence with no restart.
 * - Defaults preserve the pre-v21 behaviour: AUTO routing (ElevenLabs when
 *   switched on, then Piper, system voice last), natural style, full volume,
 *   auto-speak on. Nothing here silently changes the selected voice.
 * - The pronunciation dictionary is the user's own word → spoken-form map,
 *   stored as plain lines "word=spoken form"; it never leaves the phone.
 */
object NeuralTtsSettings {

    private const val PREFS = "aura_voice_settings"
    private const val KEY_MODE = "neural_tts_mode"
    private const val KEY_STYLE = "neural_tts_style"
    private const val KEY_VOLUME = "neural_tts_volume"
    private const val KEY_PAUSE = "neural_tts_pause_ms"
    private const val KEY_AUTO_SPEAK = "neural_tts_auto_speak"
    private const val KEY_HISTORY = "neural_tts_history_enabled"
    private const val KEY_DICTIONARY = "neural_tts_dictionary"
    private const val KEY_ALLOW_SYSTEM = "neural_tts_allow_system_fallback"
    private const val KEY_LAST_ENGINE = "neural_tts_last_engine"
    private const val KEY_IDENTITY = "neural_tts_voice_identity"

    const val VOLUME_MIN = 0.1f
    const val VOLUME_MAX = 1.0f
    const val PAUSE_MIN_MS = 0
    const val PAUSE_MAX_MS = 600

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(context: Context): TtsEngineMode =
        runCatching { TtsEngineMode.valueOf(prefs(context).getString(KEY_MODE, null) ?: "") }
            .getOrDefault(TtsEngineMode.AUTO)

    fun setMode(context: Context, mode: TtsEngineMode) {
        prefs(context).edit().putString(KEY_MODE, mode.name).apply()
    }

    fun style(context: Context): SpeakingStyle =
        runCatching { SpeakingStyle.valueOf(prefs(context).getString(KEY_STYLE, null) ?: "") }
            .getOrDefault(SpeakingStyle.CONVERSATIONAL)

    fun setStyle(context: Context, style: SpeakingStyle) {
        prefs(context).edit().putString(KEY_STYLE, style.name).apply()
    }

    /** Playback volume 0.1..1.0 applied to neural engines (ElevenLabs/Piper). */
    fun volume(context: Context): Float =
        prefs(context).getFloat(KEY_VOLUME, 1.0f)
            .takeIf { it.isFinite() }?.coerceIn(VOLUME_MIN, VOLUME_MAX) ?: 1.0f

    fun setVolume(context: Context, value: Float) {
        prefs(context).edit()
            .putFloat(KEY_VOLUME, value.takeIf { it.isFinite() }?.coerceIn(VOLUME_MIN, VOLUME_MAX) ?: 1.0f)
            .apply()
    }

    /** Extra silence between spoken sentences, milliseconds. */
    fun pauseMs(context: Context): Int =
        prefs(context).getInt(KEY_PAUSE, 120).coerceIn(PAUSE_MIN_MS, PAUSE_MAX_MS)

    fun setPauseMs(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_PAUSE, value.coerceIn(PAUSE_MIN_MS, PAUSE_MAX_MS)).apply()
    }

    /** Speak assistant replies aloud. Off = text-only replies (previews still play). */
    fun autoSpeak(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTO_SPEAK, true)

    fun setAutoSpeak(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_SPEAK, enabled).apply()
    }

    /**
     * Whether AUTO mode may end at the phone's system voice when no neural
     * voice can speak. Default on (pre-v21 behaviour); turning it off means
     * honest silence plus a status note instead of the robotic voice.
     */
    fun allowSystemFallback(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ALLOW_SYSTEM, true)

    fun setAllowSystemFallback(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ALLOW_SYSTEM, enabled).apply()
    }

    /** Opt-in spoken-history metadata (engine/voice/time only, never text or audio). */
    fun historyEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HISTORY, false)

    fun setHistoryEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_HISTORY, enabled).apply()
    }

    /** User pronunciation dictionary: word (lowercase) → spoken form. */
    fun dictionary(context: Context): Map<String, String> =
        parseDictionary(prefs(context).getString(KEY_DICTIONARY, null).orEmpty())

    fun dictionaryText(context: Context): String =
        prefs(context).getString(KEY_DICTIONARY, null).orEmpty()

    fun setDictionaryText(context: Context, text: String) {
        // Cap the stored size; a dictionary is a word list, not a document.
        prefs(context).edit().putString(KEY_DICTIONARY, text.take(8_000)).apply()
    }

    internal fun parseDictionary(raw: String): Map<String, String> =
        raw.lineSequence()
            .mapNotNull { line ->
                val eq = line.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val word = line.substring(0, eq).trim().lowercase()
                val spoken = line.substring(eq + 1).trim()
                if (word.isEmpty() || spoken.isEmpty() || word.length > 40 || spoken.length > 80) {
                    null
                } else {
                    word to spoken
                }
            }
            .take(200)
            .toMap()

    /** Selected voice identity (catalog id). Default: Pyari Female. */
    fun identityId(context: Context): String =
        prefs(context).getString(KEY_IDENTITY, null)?.takeIf { it.isNotBlank() }
            ?: NeuralVoiceCatalog.DEFAULT_ID

    fun setIdentityId(context: Context, id: String) {
        prefs(context).edit().putString(KEY_IDENTITY, id).apply()
    }

    fun identity(context: Context): NeuralVoiceIdentity =
        NeuralVoiceCatalog.byId(identityId(context))

    /** Last engine that actually spoke, for the honest Settings status line. */
    fun lastEngine(context: Context): String? =
        prefs(context).getString(KEY_LAST_ENGINE, null)?.takeIf { it.isNotBlank() }

    fun setLastEngine(context: Context, engine: String) {
        prefs(context).edit().putString(KEY_LAST_ENGINE, engine).apply()
    }

    /** Reset Neural TTS choices to defaults. Keys, voices and downloads are untouched. */
    fun reset(context: Context) {
        prefs(context).edit()
            .remove(KEY_MODE).remove(KEY_STYLE).remove(KEY_VOLUME).remove(KEY_PAUSE)
            .remove(KEY_AUTO_SPEAK).remove(KEY_ALLOW_SYSTEM).remove(KEY_HISTORY)
            .remove(KEY_DICTIONARY)
            .apply()
    }
}
