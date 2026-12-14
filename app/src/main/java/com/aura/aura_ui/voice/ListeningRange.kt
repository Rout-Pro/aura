package com.aura.aura_ui.voice

import android.content.Context

/**
 * Iris v23 — listening range (Settings → Voice → Listening range).
 *
 * Honest mechanics, no fake control. Android gives an app no microphone
 * gain knob: [android.media.AudioRecord] level is fixed by the device and
 * the system SpeechRecognizer does its own processing. What this setting
 * really changes, on the paths Iris owns:
 *
 *  - [vadThresholdScale] scales the energy threshold of Iris's own
 *    [com.aura.aura_ui.voice.SimpleVAD] (streaming capture): Across-the-room
 *    lowers it so a softer, farther voice still counts as speech instead of
 *    being discarded as silence. The adaptive noise floor still applies, so
 *    a loud room raises the bar again — far does not mean magic.
 *  - [silenceFrames] lengthens how long capture waits through a pause
 *    before auto-stopping, so a far voice that dips between words is not
 *    cut off mid-sentence.
 *  - [recognizerSilenceMs] is passed to the system recognizer as
 *    EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS /
 *    _POSSIBLY_COMPLETE_ (honoured by some recognizers, ignored by others —
 *    the Settings copy says so).
 *  - [wakeThreshold] lowers the sherpa-onnx keyword-spotter trigger
 *    threshold so "Wake up Iris" triggers from farther away, at the cost
 *    of more false accepts in noise (also stated in Settings).
 *  - Mic sensitivity (0..100, default 50) fine-tunes the same VAD scale
 *    multiplicatively; it is not a separate hardware gain.
 */
enum class ListeningRange(
    val label: String,
    val blurb: String,
    /** Multiplier on SimpleVAD's base energy threshold; lower = hears softer. */
    val vadThresholdScale: Float,
    /** 100 ms silence frames before streaming capture auto-stops. */
    val silenceFrames: Int,
    /** Silence length handed to the system recognizer, milliseconds. */
    val recognizerSilenceMs: Long,
    /** sherpa-onnx keyword threshold 0..1; lower = easier trigger. */
    val wakeThreshold: Float,
) {
    NEAR(
        "Near", "Up to ~1 m · phone in hand",
        vadThresholdScale = 1.0f, silenceFrames = 20,
        recognizerSilenceMs = 1_500L, wakeThreshold = 0.22f,
    ),
    ROOM(
        "Room", "Up to ~3 m · same room",
        vadThresholdScale = 0.65f, silenceFrames = 26,
        recognizerSilenceMs = 2_200L, wakeThreshold = 0.18f,
    ),
    ACROSS_ROOM(
        "Across the room", "Up to ~6 m · phone kept away",
        vadThresholdScale = 0.40f, silenceFrames = 34,
        recognizerSilenceMs = 3_000L, wakeThreshold = 0.14f,
    ),
    ;

    /**
     * Effective VAD threshold scale after the sensitivity slider.
     * Sensitivity 50 is neutral; 100 hears ~40% softer, 0 needs ~65% louder.
     */
    fun effectiveVadScale(sensitivity: Int): Float {
        val s = sensitivity.coerceIn(0, 100)
        val factor = when {
            s >= 50 -> 1f - (s - 50) / 50f * 0.4f
            else -> 1f + (50 - s) / 50f * 0.65f
        }
        return (vadThresholdScale * factor).coerceIn(0.15f, 2.0f)
    }
}

object ListeningRangePrefs {
    private const val PREFS = "aura_voice_settings"
    private const val KEY_RANGE = "listening_range"
    private const val KEY_SENSITIVITY = "mic_sensitivity"
    const val DEFAULT_SENSITIVITY = 50

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun range(context: Context): ListeningRange =
        runCatching { ListeningRange.valueOf(prefs(context).getString(KEY_RANGE, null) ?: "") }
            .getOrDefault(ListeningRange.ROOM)

    fun setRange(context: Context, range: ListeningRange) {
        prefs(context).edit().putString(KEY_RANGE, range.name).apply()
    }

    fun sensitivity(context: Context): Int =
        prefs(context).getInt(KEY_SENSITIVITY, DEFAULT_SENSITIVITY).coerceIn(0, 100)

    fun setSensitivity(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_SENSITIVITY, value.coerceIn(0, 100)).apply()
    }

    /** One call for capture paths: the VAD scale in force right now. */
    fun vadScale(context: Context): Float =
        range(context).effectiveVadScale(sensitivity(context))
}
