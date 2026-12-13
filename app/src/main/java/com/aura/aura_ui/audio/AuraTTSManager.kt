package com.aura.aura_ui.audio

import android.content.Context
import android.media.AudioAttributes
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.voice.ElevenLabsSpeaker
import com.aura.aura_ui.voice.PiperSpeaker
import com.aura.aura_ui.voice.SentenceSplitter
import com.aura.aura_ui.voice.SentenceTtsPipeline
import com.aura.aura_ui.voice.LocalVoices
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The one place AURA speaks outside a Gemini Live session (Live keeps its own natural
 * voice and never passes through here).
 *
 * Voice order — the phone's built-in voice is the last resort, never the default:
 * 1. ElevenLabs, when the user saved a key and switched it on (Settings → Voice).
 *    Speaks Hindi/Hinglish/English; any failure drops to Piper, honestly logged.
 * 2. The selected Piper voice (on-device neural) when downloaded — or any other
 *    downloaded Piper voice, so a missing download never means the system voice.
 *    English-only: Hindi/Devanagari text skips Piper rather than being mangled.
 * 3. Android TextToSpeech — "System voice (fallback only)".
 *
 * - Contract: [speak] replaces anything playing; `onStart` fires once when audio begins
 *   (or the utterance is skipped), `onComplete` when playback ends, never after [stop].
 *   `onOutcome` (when given) reports once whether anything was actually spoken and by
 *   which engine — the remote SAY command replies with it, so it must never fake success.
 *   Callbacks may run off the main thread.
 * - Change together: `voiceProfiles` with `LocalVoices.all` (same ids).
 */
class AuraTTSManager(context: Context) {

    private val appContext = context.applicationContext

    private val TAG = "AuraTTSManager"
    private var tts: TextToSpeech? = null
    @Volatile private var isReady = false
    @Volatile private var initFailed = false
    /** Bumped by every [speak]/[stop] so a queued fallback never speaks over a newer line. */
    private val utteranceGen = java.util.concurrent.atomic.AtomicInteger()
    /** System-voice utterance waiting for the engine to bind (fresh manager, e.g. SAY). */
    @Volatile private var pendingSystem: (() -> Unit)? = null
    private val pendingCallbacks = ConcurrentHashMap<String, () -> Unit>()
    /** Streaming-reply sentence queue, when [speakStream] is in use. [stop] cancels it. */
    @Volatile private var activeStream: SentenceTtsPipeline? = null
    private val pendingErrorCallbacks = ConcurrentHashMap<String, () -> Unit>()

    /**
     * Utterance watchdog executor. Every engine below can, in principle, never
     * call back (ElevenLabs player latch, Piper synth stall, system TTS
     * utterance lost, engine never binding) — and the caller sits in
     * THINKING/RESPONDING forever waiting for onComplete. The watchdog is the
     * guarantee that onComplete always eventually fires for the CURRENT
     * utterance. Daemon thread; one tiny scheduled task per utterance.
     */
    private val watchdog = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "aura-tts-watchdog").apply { isDaemon = true }
    }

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
                pendingSystem?.also { pendingSystem = null }?.invoke()
            } else {
                initFailed = true
                Log.e(TAG, "TTS init failed: status=$status")
                pendingSystem?.also { pendingSystem = null }?.invoke()
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) = fireCallback(utteranceId)
            @Deprecated("Deprecated in API level 21")
            override fun onError(utteranceId: String) = fireErrorCallback(utteranceId)
            override fun onError(utteranceId: String, errorCode: Int) =
                fireErrorCallback(utteranceId)
        })
    }

    /**
     * Speak [text] using the voice matching [voiceId], in the order documented above.
     * [cache] keeps Piper audio on disk for replay — only for a small fixed set of phrases.
     * [loud] plays on the alarm stream (remote SAY), whichever engine ends up speaking.
     */
    fun speak(
        text: String,
        voiceId: String,
        cache: Boolean = false,
        loud: Boolean = false,
        /**
         * Preview-only overrides (Settings → Voice profile preview): hear the profile being
         * previewed on every engine, not the currently saved one. Null = saved settings.
         */
        elevenLabsVoiceId: String? = null,
        rateOverride: Float? = null,
        pitchOverride: Float? = null,
        onStart: () -> Unit = {},
        onOutcome: ((spoken: Boolean, engine: String) -> Unit)? = null,
        onComplete: (() -> Unit)? = null,
    ) {
        stop()
        speakInternal(
            text, voiceId, cache, loud, elevenLabsVoiceId, rateOverride, pitchOverride,
            onStart, onOutcome, onComplete,
        )
    }

    /**
     * One utterance through the engine chain, without stopping anything first.
     * [speak] stops then delegates here; the sentence pipeline delegates per
     * sentence (stopping between sentences would discard the prefetched next
     * sentence and cut the queue it is feeding).
     */
    private fun speakInternal(
        text: String,
        voiceId: String,
        cache: Boolean = false,
        loud: Boolean = false,
        elevenLabsVoiceId: String? = null,
        rateOverride: Float? = null,
        pitchOverride: Float? = null,
        onStart: () -> Unit = {},
        onOutcome: ((spoken: Boolean, engine: String) -> Unit)? = null,
        onComplete: (() -> Unit)? = null,
    ) {
        if (released) {
            // Speaking after release parked pendingSystem forever (engine
            // gone, initFailed false) until the watchdog. Fail honestly now.
            onStart()
            onOutcome?.invoke(false, "none")
            onComplete?.invoke()
            return
        }
        val gen = utteranceGen.incrementAndGet()
        val started = AtomicBoolean(false)
        val finished = AtomicBoolean(false)
        val watchdogFuture =
            java.util.concurrent.atomic.AtomicReference<java.util.concurrent.ScheduledFuture<*>?>()
        fun startOnce() {
            if (started.compareAndSet(false, true)) onStart()
        }
        fun finishOnce(spoken: Boolean, engine: String) {
            if (finished.compareAndSet(false, true)) {
                watchdogFuture.get()?.cancel(false)
                onOutcome?.invoke(spoken, engine)
                onComplete?.invoke()
            }
        }
        if (text.isNotBlank()) {
            val deadlineMs =
                com.aura.aura_ui.agent.conversation.VoiceStallPolicy.ttsWatchdogMs(text.length)
            watchdogFuture.set(
                watchdog.schedule(
                    {
                        // Superseded/stopped utterances keep the documented
                        // contract: no callbacks after stop(). Only the current
                        // utterance is rescued.
                        if (gen == utteranceGen.get() && !finished.get()) {
                            Log.w(
                                TAG,
                                "TTS watchdog fired after ${deadlineMs}ms " +
                                    "(started=${started.get()}) — ending utterance",
                            )
                            // Silence whatever is wedged, then drive the normal
                            // start→complete sequence so phase/follow-up logic in
                            // callers runs exactly as for a finished utterance.
                            runCatching { ElevenLabsSpeaker.stop() }
                            runCatching { PiperSpeaker.stop() }
                            runCatching { tts?.stop() }
                            // Capture BEFORE startOnce: it flips started, so
                            // reading it after reported spoken=true for an
                            // utterance that never made a sound (fake success
                            // to the remote SAY outcome).
                            val wasStarted = started.get()
                            startOnce()
                            finishOnce(wasStarted, "watchdog")
                        }
                    },
                    deadlineMs,
                    java.util.concurrent.TimeUnit.MILLISECONDS,
                ),
            )
        }
        if (text.isBlank()) {
            startOnce()
            finishOnce(false, "none")
            return
        }
        // 1) ElevenLabs (opt-in, user's key). Failure before any audio → Piper below.
        val elevenLabsTried = ElevenLabsSpeaker.speak(
            appContext, text,
            loud = loud,
            speed = rateOverride ?: VoicePreferences.effectiveRate(appContext),
            voiceIdOverride = elevenLabsVoiceId,
            onStart = { startOnce() },
            onDone = { finishOnce(true, "ElevenLabs") },
            onFailure = { reason ->
                Log.w(TAG, "ElevenLabs unavailable ($reason); trying Piper")
                speakPiperOrSystem(text, voiceId, cache, loud, gen, started, rateOverride, pitchOverride, ::startOnce, ::finishOnce)
            },
        )
        if (elevenLabsTried) return
        // 2) Piper, then 3) system fallback.
        speakPiperOrSystem(text, voiceId, cache, loud, gen, started, rateOverride, pitchOverride, ::startOnce, ::finishOnce)
    }

    private fun speakPiperOrSystem(
        text: String,
        voiceId: String,
        cache: Boolean,
        loud: Boolean,
        gen: Int,
        started: AtomicBoolean,
        rateOverride: Float?,
        pitchOverride: Float?,
        startOnce: () -> Unit,
        finishOnce: (spoken: Boolean, engine: String) -> Unit,
    ) {
        // Hindi (mode or Devanagari text) must not go through an English Piper voice — it
        // would mangle it. ElevenLabs above already had its chance; what remains is the
        // system voice, which Settings labels as fallback only.
        if (!VoicePreferences.piperCannotSpeak(text)) {
            val selected = LocalVoices.byId(voiceId)
            // Selected voice first; any other downloaded Piper voice before the system
            // voice, so "not downloaded yet" never silently means the phone's voice.
            val candidates = listOf(selected) + LocalVoices.all.filter { it.id != selected.id }
            for (voice in candidates) {
                val startedPiper = PiperSpeaker.speak(
                    appContext, text, voice, cache,
                    speed = rateOverride ?: VoicePreferences.effectiveRate(appContext),
                    loud = loud,
                    onStart = startOnce,
                    onError = {
                        if (started.get()) {
                            // Audio already began; re-speaking from the top in another
                            // voice would repeat words. End honestly instead.
                            Log.w(TAG, "Piper stopped mid-utterance")
                            finishOnce(true, "Piper")
                        } else {
                            // Nothing heard yet: last-resort system voice, not silence.
                            Log.w(TAG, "Piper failed; using system voice (fallback only)")
                            speakSystem(text, voiceId, loud, gen, rateOverride, pitchOverride, startOnce, finishOnce)
                        }
                    },
                ) { finishOnce(true, "Piper") }
                if (startedPiper) return
            }
            Log.w(TAG, "No Piper voice downloaded; using system voice (fallback only)")
        }
        speakSystem(text, voiceId, loud, gen, rateOverride, pitchOverride, startOnce, finishOnce)
    }

    /** Last resort: the phone's built-in voice. Only reached when nothing above can speak. */
    private fun speakSystem(
        text: String,
        voiceId: String,
        loud: Boolean,
        gen: Int,
        rateOverride: Float?,
        pitchOverride: Float?,
        startOnce: () -> Unit,
        finishOnce: (spoken: Boolean, engine: String) -> Unit,
    ) {
        if (gen != utteranceGen.get()) return
        if (!isReady) {
            if (initFailed || tts == null) {
                startOnce()
                Log.w(TAG, "System TTS unavailable, skipping utterance")
                finishOnce(false, "system voice (fallback only)")
            } else {
                // Engine still binding (a fresh manager, e.g. remote SAY): speak as soon
                // as it is ready instead of dropping the line. Superseded lines are
                // dropped by the generation check above when the retry runs.
                pendingSystem = { speakSystem(text, voiceId, loud, gen, rateOverride, pitchOverride, startOnce, finishOnce) }
            }
            return
        }
        applyAudioRouting(loud)
        // System TTS starts within a few ms of the request, so "started" is signalled up front.
        startOnce()
        tts!!.stop()
        // The status strip shows what AURA *said*, and this is the one place every spoken
        // sentence passes through — publishing here rather than at the call sites is what
        // stops a future speech path from silently missing the strip.
        com.aura.aura_ui.services.AgentStatusRegistry.setSpoken(text)
        applyVoice(voiceId, text, rateOverride, pitchOverride)
        val utteranceId = UUID.randomUUID().toString()
        pendingCallbacks[utteranceId] = { finishOnce(true, "system voice (fallback only)") }
        pendingErrorCallbacks[utteranceId] =
            { finishOnce(false, "system voice (fallback only)") }
        val result = tts!!.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result != TextToSpeech.SUCCESS) {
            pendingCallbacks.remove(utteranceId)
            pendingErrorCallbacks.remove(utteranceId)
            Log.w(TAG, "System TTS rejected the utterance")
            finishOnce(false, "system voice (fallback only)")
        }
    }

    /**
     * Play as media: speaker output, media volume, full-band audio. Must match `PiperSpeaker`.
     * During a Live comm session, speak as voice-communication instead (see
     * [AudioOutputRouter.speechUsage]): media audio would take the A2DP route and force
     * the earbuds to switch profiles away from the session's SCO link mid-conversation.
     * Re-applied per utterance because a session can start/end between sentences.
     */
    private fun applyAudioRouting(loud: Boolean = false) {
        tts?.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(
                    if (loud) AudioAttributes.USAGE_ALARM
                    else AudioOutputRouter.speechUsage()
                )
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
    }

    /** Stop any ongoing utterance (and any streaming sentence queue) and clear pending callbacks. */
    fun stop() {
        // Cancel the stream first: its stopCurrent lands in stopEngines(),
        // and queued sentences must never start after this returns.
        activeStream?.also { activeStream = null }?.cancel()
        stopEngines()
    }

    private fun stopEngines() {
        utteranceGen.incrementAndGet()
        pendingSystem = null
        ElevenLabsSpeaker.stop()
        PiperSpeaker.stop()
        tts?.stop()
        pendingCallbacks.clear()
        pendingErrorCallbacks.clear()
    }

    /**
     * Speak a reply that is still streaming in, sentence by sentence: feed
     * text deltas as they arrive and the first complete sentence starts
     * speaking while the rest is still being generated. Sentences queue in
     * order through the same voice chain as [speak] (ElevenLabs → Piper →
     * system; Gemini Live never passes through here), the next sentence is
     * prefetched while the current one plays, and half a sentence is never
     * spoken. [SentenceStreamSession.finish] ends the stream;
     * [SentenceStreamSession.cancel] (or [stop]/a new [speak]) cuts the
     * current sentence and drops the queue with no completion callback.
     */
    fun speakStream(
        voiceId: String,
        loud: Boolean = false,
        onStart: () -> Unit = {},
        onOutcome: ((spoken: Boolean, engine: String) -> Unit)? = null,
        onComplete: (() -> Unit)? = null,
    ): SentenceStreamSession {
        stop()
        val splitter = SentenceSplitter()
        val started = AtomicBoolean(false)
        val spokenAny = AtomicBoolean(false)
        val firstEngine = java.util.concurrent.atomic.AtomicReference<String?>(null)
        lateinit var pipeline: SentenceTtsPipeline
        pipeline = SentenceTtsPipeline(
            speakOne = { sentence, onDone ->
                speakInternal(
                    sentence, voiceId, loud = loud,
                    onStart = { if (started.compareAndSet(false, true)) onStart() },
                    onOutcome = { spoken, engine ->
                        if (spoken) {
                            spokenAny.set(true)
                            firstEngine.compareAndSet(null, engine)
                        }
                    },
                    onComplete = onDone,
                )
            },
            stopCurrent = { stopEngines() },
            prefetch = { sentence ->
                ElevenLabsSpeaker.prefetch(
                    appContext, sentence,
                    speed = VoicePreferences.effectiveRate(appContext),
                )
            },
            onComplete = {
                if (activeStream === pipeline) activeStream = null
                if (started.compareAndSet(false, true)) onStart()
                onOutcome?.invoke(spokenAny.get(), firstEngine.get() ?: "none")
                onComplete?.invoke()
            },
        )
        activeStream = pipeline
        return SentenceStreamSession(splitter, pipeline)
    }

    @Volatile private var released = false

    /** Release the TTS engine. Call when the owning component is destroyed. */
    fun release() {
        released = true
        stop()
        tts?.shutdown()
        tts = null
        isReady = false
        // The watchdog executor was never shut down: one leaked thread per
        // manager instance.
        watchdog.shutdownNow()
    }

    // ─── Voice selection ──────────────────────────────────────────────────────

    private fun applyVoice(voiceId: String, text: String, rateOverride: Float?, pitchOverride: Float?) {
        // Profile pace/pitch + user sliders, read per utterance so a Settings change
        // applies to the very next sentence without restarting anything. Preview
        // overrides carry the previewed profile's own pace/pitch instead.
        tts?.setSpeechRate(rateOverride ?: VoicePreferences.effectiveRate(appContext))
        tts?.setPitch(pitchOverride ?: VoicePreferences.effectivePitch(appContext))
        val base = voiceProfiles[voiceId] ?: VoiceProfile(Locale.US, "female", 0)
        // Language choice wins over the voice's own locale (Hindi → hi-IN, Hinglish → en-IN),
        // and the persona profile wins over the voice's gender, so Male/Female/Neutral is
        // audible even when the system voice is the one speaking.
        val locale = VoicePreferences.ttsLocale(appContext, text) ?: base.locale
        // Preview (overrides present): the previewed voice's own gender, not the saved
        // profile's — otherwise previewing Male while Female is saved sounds female.
        val gender = if (pitchOverride != null) base.gender else when (VoicePreferences.profile(appContext)) {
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
        pendingErrorCallbacks.remove(utteranceId)
        pendingCallbacks.remove(utteranceId)?.invoke()
    }

    private fun fireErrorCallback(utteranceId: String) {
        pendingCallbacks.remove(utteranceId)
        pendingErrorCallbacks.remove(utteranceId)?.invoke()
    }
}

/**
 * Handle for one streaming reply being spoken sentence by sentence.
 * [feed] each generated delta, [finish] at end of stream, [cancel] to cut
 * speech immediately. Thread-safe via the pipeline; feed from one collector.
 */
class SentenceStreamSession internal constructor(
    private val splitter: SentenceSplitter,
    private val pipeline: SentenceTtsPipeline,
) {
    fun feed(delta: String) = pipeline.enqueueAll(splitter.feed(delta))

    /** Speak a complete reply through the sentence queue (same ordering/cancel rules). */
    fun feedAll(text: String) = pipeline.enqueueAll(SentenceSplitter.splitAll(text))

    fun finish() {
        pipeline.enqueueAll(splitter.flush())
        pipeline.finish()
    }

    fun cancel() {
        splitter.reset()
        pipeline.cancel()
    }
}
