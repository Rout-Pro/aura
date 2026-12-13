package com.aura.aura_ui.voice.neural

import java.util.Locale

/**
 * Pure routing policy for Iris v21 neural TTS: given the user's mode, the language of the
 * text and what is actually available right now, decide the ordered list of engines to try.
 *
 * Rules that never bend:
 * - ONLINE mode never falls back to Piper or the system voice. If the online voice cannot
 *   speak (no key, no network), the route is empty and [TtsRoute.explanation] says why.
 * - OFFLINE mode never uses the online voice.
 * - AUTO tries the premium online voice first, then the offline voice, then the system
 *   voice (only when the user allowed system fallback).
 * - Devanagari Hindi (including [SpeechLanguage.MIXED], which contains Devanagari) is never
 *   sent to an English Piper voice; it needs a Hindi Piper voice. Roman Hinglish goes to an
 *   English Piper voice, which reads Latin script intelligibly, not to a Hindi model that
 *   expects Devanagari.
 */

/** Everything routing needs to know about the world right now. */
data class TtsRouteInput(
    val mode: TtsEngineMode,
    val language: SpeechLanguage,
    /** User has entered an ElevenLabs API key. */
    val hasElevenLabsKey: Boolean,
    /** Device currently has internet connectivity. */
    val networkOnline: Boolean,
    /** The selected offline Piper voice model is downloaded and ready. */
    val offlineDownloaded: Boolean,
    /**
     * Primary language of the downloaded offline voice ("en", "hi"), or null when no
     * offline voice is selected/downloaded. BCP-47 tags ("en-US", "hi-IN") are accepted.
     */
    val offlineLanguage: String?,
    /** User allows the Android system voice as a last resort. */
    val allowSystemFallback: Boolean,
) {
    /** Online voice can actually be attempted right now. */
    val onlineAvailable: Boolean get() = hasElevenLabsKey && networkOnline

    /** Offline voice is downloaded and can pronounce [language]. */
    val offlineAvailable: Boolean
        get() = offlineDownloaded &&
            NeuralTtsRouting.offlineLanguageMatches(language, offlineLanguage)
}

/**
 * The decided route.
 *
 * @property engines Engines to try, in order. Empty means Iris cannot speak this text under
 *   the current mode; [explanation] gives the user-facing reason.
 * @property skipped Why each engine that is not in [engines] was left out (for settings UI
 *   and debugging; honest reasons, never a silent substitution).
 */
data class TtsRoute(
    val engines: List<TtsEngineId>,
    val explanation: String,
    val skipped: Map<TtsEngineId, String>,
) {
    val primary: TtsEngineId? get() = engines.firstOrNull()
    val canSpeak: Boolean get() = engines.isNotEmpty()
}

object NeuralTtsRouting {

    /**
     * Can an offline Piper voice trained for [offlineLanguage] pronounce [language]?
     * ElevenLabs multilingual and the system voice are not checked here: the online model
     * covers Hindi/Hinglish/English, and system voice language support depends on the
     * device, which routing cannot know.
     */
    fun offlineLanguageMatches(language: SpeechLanguage, offlineLanguage: String?): Boolean {
        val offline = offlineLanguage?.substringBefore('-')?.lowercase() ?: return false
        return when (language) {
            SpeechLanguage.DEVANAGARI_HINDI, SpeechLanguage.MIXED -> offline == "hi"
            SpeechLanguage.ROMAN_HINGLISH, SpeechLanguage.ENGLISH -> offline == "en"
        }
    }

    fun route(input: TtsRouteInput): TtsRoute {
        val skipped = LinkedHashMap<TtsEngineId, String>()

        fun skipOnline() {
            skipped[TtsEngineId.ELEVENLABS] = when {
                input.mode == TtsEngineMode.OFFLINE ->
                    "Offline mode never uses the online voice."
                !input.hasElevenLabsKey ->
                    "No ElevenLabs key is saved, so the online voice cannot be used."
                !input.networkOnline ->
                    "No internet connection, so the online voice cannot be reached."
                else -> "Online voice not used."
            }
        }

        fun skipPiper() {
            skipped[TtsEngineId.PIPER] = when {
                input.mode == TtsEngineMode.ONLINE ->
                    "Online mode does not fall back to the offline voice."
                !input.offlineDownloaded ->
                    "The offline voice is not downloaded yet."
                else ->
                    "The downloaded offline voice cannot pronounce this language " +
                        "(${languageName(input.language)} text needs a " +
                        "${requiredOfflineLanguageName(input.language)} offline voice)."
            }
        }

        fun skipSystem() {
            skipped[TtsEngineId.SYSTEM] = when {
                input.mode == TtsEngineMode.ONLINE ->
                    "Online mode never falls back to the system voice."
                !input.allowSystemFallback ->
                    "System voice fallback is turned off."
                else -> "System voice not needed."
            }
        }

        val engines = mutableListOf<TtsEngineId>()
        when (input.mode) {
            TtsEngineMode.ONLINE -> {
                if (input.onlineAvailable) {
                    engines += TtsEngineId.ELEVENLABS
                } else {
                    skipOnline()
                }
                skipPiper()
                skipSystem()
            }
            TtsEngineMode.OFFLINE -> {
                skipOnline()
                if (input.offlineAvailable) {
                    engines += TtsEngineId.PIPER
                } else {
                    skipPiper()
                }
                if (input.allowSystemFallback) {
                    engines += TtsEngineId.SYSTEM
                } else {
                    skipSystem()
                }
            }
            TtsEngineMode.AUTO -> {
                if (input.onlineAvailable) engines += TtsEngineId.ELEVENLABS else skipOnline()
                if (input.offlineAvailable) engines += TtsEngineId.PIPER else skipPiper()
                if (input.allowSystemFallback) engines += TtsEngineId.SYSTEM else skipSystem()
            }
        }

        return TtsRoute(
            engines = engines,
            explanation = explanation(input, engines, skipped),
            skipped = skipped,
        )
    }

    private fun explanation(
        input: TtsRouteInput,
        engines: List<TtsEngineId>,
        skipped: Map<TtsEngineId, String>,
    ): String {
        if (engines.isEmpty()) {
            val reasons = skipped.values.joinToString(" ")
            return "Iris cannot speak in ${input.mode.label} mode right now. $reasons"
        }
        val chain = engines.joinToString(", then ") { it.label }
        return when (input.mode) {
            TtsEngineMode.ONLINE -> "Speaking with $chain."
            TtsEngineMode.OFFLINE -> "Speaking offline with $chain."
            TtsEngineMode.AUTO -> "Speaking with $chain."
        }
    }

    private fun languageName(language: SpeechLanguage): String = when (language) {
        SpeechLanguage.DEVANAGARI_HINDI -> "Hindi (Devanagari)"
        SpeechLanguage.ROMAN_HINGLISH -> "Roman Hinglish"
        SpeechLanguage.ENGLISH -> "English"
        SpeechLanguage.MIXED -> "mixed Hindi and English"
    }

    private fun requiredOfflineLanguageName(language: SpeechLanguage): String = when (language) {
        SpeechLanguage.DEVANAGARI_HINDI, SpeechLanguage.MIXED -> "Hindi"
        SpeechLanguage.ROMAN_HINGLISH, SpeechLanguage.ENGLISH -> "English"
    }
}

// ---------------------------------------------------------------------- metrics

/**
 * Measurements from one spoken reply. [timeToFirstAudioMs] is null when it was not measured
 * (for example a cached phrase); summaries say so instead of inventing a number.
 */
data class TtsSpeechMetrics(
    val engine: TtsEngineId,
    val characterCount: Int,
    val sentenceCount: Int,
    val timeToFirstAudioMs: Long?,
    val totalDurationMs: Long,
    val interruptionCount: Int,
    val completed: Boolean = true,
) {
    /** Spoken characters per second, or null when duration is unknown/zero. */
    val charactersPerSecond: Double?
        get() = if (totalDurationMs > 0) characterCount * 1000.0 / totalDurationMs else null

    /** One professional English line for logs, settings and diagnostics. */
    fun summary(): String {
        val firstAudio = timeToFirstAudioMs?.let { "first audio in $it ms" }
            ?: "first audio not measured"
        val total = "total ${formatSeconds(totalDurationMs)}"
        val interruptions = when (interruptionCount) {
            0 -> "no interruptions"
            1 -> "1 interruption"
            else -> "$interruptionCount interruptions"
        }
        val status = if (completed) "" else " · stopped early"
        return "${engine.label} · $characterCount characters · $sentenceCount " +
            "${if (sentenceCount == 1) "sentence" else "sentences"} · $firstAudio · " +
            "$total · $interruptions$status"
    }

    companion object {
        internal fun formatSeconds(ms: Long): String =
            if (ms < 1000) "$ms ms" else String.format(Locale.US, "%.1f s", ms / 1000.0)
    }
}

/** Aggregate over several spoken replies. */
data class TtsMetricsSummary(
    val replyCount: Int,
    val totalCharacters: Int,
    val averageTimeToFirstAudioMs: Long?,
    val totalInterruptions: Int,
    val repliesByEngine: Map<TtsEngineId, Int>,
) {
    fun summaryLine(): String {
        if (replyCount == 0) return "No speech measured yet."
        val firstAudio = averageTimeToFirstAudioMs
            ?.let { "average first audio in $it ms" }
            ?: "first audio not measured"
        val engines = repliesByEngine.entries
            .sortedByDescending { it.value }
            .joinToString(", ") { "${it.key.label}: ${it.value}" }
        return "$replyCount ${if (replyCount == 1) "reply" else "replies"} · " +
            "$totalCharacters characters · $firstAudio · " +
            "$totalInterruptions ${if (totalInterruptions == 1) "interruption" else "interruptions"} · $engines"
    }
}

fun List<TtsSpeechMetrics>.summarize(): TtsMetricsSummary {
    val measured = mapNotNull { it.timeToFirstAudioMs }
    return TtsMetricsSummary(
        replyCount = size,
        totalCharacters = sumOf { it.characterCount },
        averageTimeToFirstAudioMs = if (measured.isEmpty()) null else measured.average().toLong(),
        totalInterruptions = sumOf { it.interruptionCount },
        repliesByEngine = groupingBy { it.engine }.eachCount(),
    )
}
