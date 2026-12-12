package com.aura.aura_ui.audio

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.voice.PiperSpeaker
import com.aura.aura_ui.voice.LocalVoices
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The one place AURA speaks: the selected Piper voice (on-device neural) when downloaded, else Android TextToSpeech.
 *
 * - Contract: [speak] replaces anything playing; `onStart` fires when audio begins (or the utterance is
 *   skipped), `onComplete` when playback ends, never after [stop]. Both may run off the main thread.
 * - Fails: selected voice not downloaded → system TTS; system TTS not bound yet → utterance skipped, `onStart` and
 *   `onComplete` run.
 * - Change together: `voiceProfiles` with `LocalVoices.all` (same ids).
 */
class AuraTTSManager(context: Context) {

    private val appContext = context.applicationContext

    private val TAG = "AuraTTSManager"
    private var tts: TextToSpeech? = null
    private var isReady = false
    private val pendingCallbacks = ConcurrentHashMap<String, () -> Unit>()

    // (locale, gender, index-within-gender) per edge-tts voice ID
    private data class VoiceProfile(val locale: Locale, val gender: String, val index: Int)

    private val voiceProfiles = mapOf(
        "en-US-AriaNeural"        to VoiceProfile(Locale.US,              "female", 0),
        "en-US-JennyNeural"       to VoiceProfile(Locale.US,              "female", 1),
        "en-US-GuyNeural"         to VoiceProfile(Locale.US,              "male",   0),
        "en-US-ChristopherNeural" to VoiceProfile(Locale.US,              "male",   1),
        "en-GB-SoniaNeural"       to VoiceProfile(Locale("en", "GB"),     "female", 0),
        "en-GB-RyanNeural"        to VoiceProfile(Locale("en", "GB"),     "male",   0),
    )

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                applyAudioRouting()
                Log.i(TAG, "TTS ready — ${tts?.voices?.size ?: 0} voices available")
            } else {
                Log.e(TAG, "TTS init failed: status=$status")
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) = fireCallback(utteranceId)
            @Deprecated("Deprecated in API level 21")
            override fun onError(utteranceId: String) = fireCallback(utteranceId)
        })
    }

    /**
     * Speak [text] using the voice matching [voiceId]. [cache] keeps the neural audio on disk for
     * replay — only for a small fixed set of phrases (see `PiperSpeaker.speak`).
     */
    fun speak(
        text: String,
        voiceId: String,
        cache: Boolean = false,
        onStart: () -> Unit = {},
        onComplete: (() -> Unit)? = null,
    ) {
        tts?.stop()
        // PiperSpeaker publishes its own caption, word by word as it plays.
        val voice = LocalVoices.byId(voiceId)
        // Hindi (mode or Devanagari text) must not go through an English Piper voice — it
        // would mangle it. The system TTS speaks hi-IN; if the phone has no Hindi voice
        // installed it falls back to its default, which Settings labels honestly.
        if (!VoicePreferences.useSystemTts(appContext, text) &&
            PiperSpeaker.speak(
                appContext, text, voice, cache,
                speed = VoicePreferences.effectiveRate(appContext),
                onStart = onStart,
            ) { onComplete?.invoke() }
        ) return
        applyAudioRouting()
        // System TTS starts within a few ms of the request, so "started" is signalled up front.
        onStart()
        if (!isReady || tts == null) {
            Log.w(TAG, "TTS not ready, skipping utterance")
            onComplete?.invoke()
            return
        }
        tts!!.stop()
        // The status strip shows what AURA *said*, and this is the one place every spoken
        // sentence passes through — publishing here rather than at the call sites is what
        // stops a future speech path from silently missing the strip.
        com.aura.aura_ui.services.AgentStatusRegistry.setSpoken(text)
        applyVoice(voiceId, text)
        val utteranceId = UUID.randomUUID().toString()
        if (onComplete != null) pendingCallbacks[utteranceId] = onComplete
        tts!!.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    /**
     * Play as media: speaker output, media volume, full-band audio. Must match `PiperSpeaker`.
     * During a Live comm session, speak as voice-communication instead (see
     * [AudioOutputRouter.speechUsage]): media audio would take the A2DP route and force
     * the earbuds to switch profiles away from the session's SCO link mid-conversation.
     * Re-applied per utterance because a session can start/end between sentences.
     */
    private fun applyAudioRouting() {
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioOutputRouter.speechUsage())
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
    }

    /** Stop any ongoing utterance and clear pending callbacks. */
    fun stop() {
        PiperSpeaker.stop()
        tts?.stop()
        pendingCallbacks.clear()
    }

    /** Release the TTS engine. Call when the owning component is destroyed. */
    fun release() {
        stop()
        tts?.shutdown()
        tts = null
        isReady = false
    }

    // ─── Voice selection ──────────────────────────────────────────────────────

    private fun applyVoice(voiceId: String, text: String) {
        // Profile pace/pitch + user sliders, read per utterance so a Settings change
        // applies to the very next sentence without restarting anything.
        tts?.setSpeechRate(VoicePreferences.effectiveRate(appContext))
        tts?.setPitch(VoicePreferences.effectivePitch(appContext))
        val base = voiceProfiles[voiceId] ?: VoiceProfile(Locale.US, "female", 0)
        // Language choice wins over the voice's own locale (Hindi → hi-IN, Hinglish → en-IN),
        // and the persona profile wins over the voice's gender, so Male/Female/Neutral is
        // audible even when the system voice is the one speaking.
        val locale = VoicePreferences.ttsLocale(appContext, text) ?: base.locale
        val gender = when (VoicePreferences.profile(appContext)) {
            com.aura.aura_ui.data.preferences.VoiceProfile.FEMALE -> "female"
            com.aura.aura_ui.data.preferences.VoiceProfile.MALE -> "male"
            com.aura.aura_ui.data.preferences.VoiceProfile.NEUTRAL -> base.gender
        }
        val profile = VoiceProfile(locale, gender, base.index)
        val allVoices = tts?.voices
        if (allVoices.isNullOrEmpty()) {
            tts?.language = profile.locale
            return
        }

        // Candidates: match locale, prefer offline, require at least QUALITY_HIGH.
        // Hindi voices are often the only hi voice on the phone and may not clear the
        // quality/offline bar, so for a non-English locale relax step by step rather than
        // silently speaking Hindi text with an English voice.
        fun pool(exactCountry: Boolean, offlineOnly: Boolean, minQuality: Int) = allVoices
            .filter { v ->
                v.locale.language == profile.locale.language &&
                (!exactCountry || v.locale.country == profile.locale.country) &&
                (!offlineOnly || !v.isNetworkConnectionRequired) &&
                v.quality >= minQuality
            }
            .sortedByDescending { it.quality }
        val candidates = pool(true, offlineOnly = true, Voice.QUALITY_HIGH)
            .ifEmpty { pool(true, offlineOnly = false, Voice.QUALITY_NORMAL) }
            .ifEmpty { pool(false, offlineOnly = false, Voice.QUALITY_NORMAL) }

        // Try gender heuristic from voice name (not guaranteed by API but widespread)
        val genderMatches = candidates.filter { v ->
            val name = v.name.lowercase()
            if (profile.gender == "female")
                name.contains("female") || name.contains("#f") || name.contains("-f-")
            else
                (name.contains("male") && !name.contains("female")) ||
                name.contains("#m") || name.contains("-m-")
        }

        val pool = genderMatches.ifEmpty { candidates }
        val chosen = pool.getOrElse(profile.index) { pool.firstOrNull() }

        if (chosen != null) {
            tts?.voice = chosen
            Log.d(TAG, "Voice: ${chosen.name} quality=${chosen.quality} for $voiceId")
        } else {
            tts?.language = profile.locale
            Log.d(TAG, "Locale fallback: ${profile.locale} for $voiceId")
        }
    }

    private fun fireCallback(utteranceId: String) {
        pendingCallbacks.remove(utteranceId)?.invoke()
    }
}
