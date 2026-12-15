package com.aura.aura_ui.audio

import android.content.Context
import android.util.Log
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.voice.ElevenLabsSpeaker
import com.aura.aura_ui.voice.PiperSpeaker
import com.aura.aura_ui.voice.SentenceSplitter
import com.aura.aura_ui.voice.SentenceTtsPipeline
import com.aura.aura_ui.voice.LocalVoices
import com.aura.aura_ui.voice.ElevenLabsSettings
import com.aura.aura_ui.voice.LocalVoiceModels
import com.aura.aura_ui.voice.neural.NeuralTtsRouting
import com.aura.aura_ui.voice.neural.NeuralTtsSettings
import com.aura.aura_ui.voice.neural.SpeechLanguage
import com.aura.aura_ui.voice.neural.SpeechTextProcessor
import com.aura.aura_ui.voice.neural.TtsAudioSession
import com.aura.aura_ui.voice.neural.TtsEngineId
import com.aura.aura_ui.voice.neural.TtsHistory
import com.aura.aura_ui.voice.neural.TtsRouteInput
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The one place AURA speaks outside a Gemini Live session (Live keeps its own natural
 * voice and never passes through here).
 *
 * Neural TTS routing (Settings → Voice → Neural TTS): AUTO tries the
 * online neural voice (ElevenLabs, user's key) first, then a downloaded
 * language-matching Piper voice (Hindi voices for Devanagari, English voices
 * for Roman Hinglish/English). ONLINE mode never switches voices silently;
 * OFFLINE never sends text out.
 *
 * v35 hard rule: Iris NEVER speaks in the phone/device system TTS voice.
 * There is no Android TextToSpeech engine in this class at all — every
 * speech path in the app (chat, voice session, FF typed line, R2
 * Companion, routines, Visual Hub, notifications, remote SAY) funnels
 * through here, so none of them can reach the device voice. When neither
 * ElevenLabs nor Piper can speak, Iris stays silent, the reply stays as
 * text, and the status line prompts for an ElevenLabs key in
 * Settings → Voice or a downloaded offline Piper voice.
 * Default voice identity is Pyari Female (warm female online, Hindi female
 * offline). Text passes through SpeechTextProcessor first.
 *
 * - Contract: [speak] replaces anything playing; `onStart` fires once when audio begins
 *   (or the utterance is skipped), `onComplete` when playback ends, never after [stop].
 *   `onOutcome` (when given) reports once whether anything was actually spoken and by
 *   which engine — the remote SAY command replies with it, so it must never fake success.
 *   Callbacks may run off the main thread.
 */
class AuraTTSManager(context: Context) {

    private val appContext = context.applicationContext

    private val TAG = "AuraTTSManager"
    /** Bumped by every [speak]/[stop] so a queued fallback never speaks over a newer line. */
    private val utteranceGen = java.util.concurrent.atomic.AtomicInteger()
    /** Streaming-reply sentence queue, when [speakStream] is in use. [stop] cancels it. */
    @Volatile private var activeStream: SentenceTtsPipeline? = null
    @Volatile private var audioSession: TtsAudioSession? = null
    @Volatile private var lastMetrics: com.aura.aura_ui.voice.neural.TtsSpeechMetrics? = null

    /** Most recent utterance measurements (first-audio latency, duration, engine). */
    fun lastSpeechMetrics() = lastMetrics
    /**
     * Utterance watchdog executor. Every engine below can, in principle, never
     * call back (ElevenLabs player latch, Piper synth stall) — and the caller sits in
     * THINKING/RESPONDING forever waiting for onComplete. The watchdog is the
     * guarantee that onComplete always eventually fires for the CURRENT
     * utterance. Daemon thread; one tiny scheduled task per utterance.
     */
    private val watchdog = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "aura-tts-watchdog").apply { isDaemon = true }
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
        /**
         * Kept for caller compatibility (profile previews pass it, and its
         * presence marks a preview). Neural voices keep their own pitch;
         * there is no system voice left for pitch to shape.
         */
        pitchOverride: Float? = null,
        /** Previews and explicit test lines speak even when auto-speak is off. */
        bypassAutoSpeak: Boolean = false,
        /** Per-utterance speaking style (R2 sweetness); null = saved style.
         *  Before the callbacks so trailing-lambda callers keep binding
         *  [onComplete]. */
        styleOverride: com.aura.aura_ui.voice.neural.SpeakingStyle? = null,
        onStart: () -> Unit = {},
        onOutcome: ((spoken: Boolean, engine: String) -> Unit)? = null,
        onComplete: (() -> Unit)? = null,
    ) {
        stop()
        speakInternal(
            text, voiceId, cache, loud, elevenLabsVoiceId, rateOverride, pitchOverride,
            onStart, onOutcome, onComplete, bypassAutoSpeak, styleOverride,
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
        bypassAutoSpeak: Boolean = false,
        styleOverride: com.aura.aura_ui.voice.neural.SpeakingStyle? = null,
    ) {
        if (released) {
            // Fail honestly now instead of parking the utterance.
            onStart()
            onOutcome?.invoke(false, "none")
            onComplete?.invoke()
            return
        }
        val gen = utteranceGen.incrementAndGet()
        val started = AtomicBoolean(false)
        val finished = AtomicBoolean(false)
        val utteranceStartMs = System.currentTimeMillis()
        val firstAudioMs = java.util.concurrent.atomic.AtomicLong(-1L)
        val watchdogFuture =
            java.util.concurrent.atomic.AtomicReference<java.util.concurrent.ScheduledFuture<*>?>()
        fun startOnce() {
            if (started.compareAndSet(false, true)) {
                firstAudioMs.set(System.currentTimeMillis() - utteranceStartMs)
                onStart()
            }
        }
        fun finishOnce(spoken: Boolean, engine: String) {
            if (finished.compareAndSet(false, true)) {
                watchdogFuture.get()?.cancel(false)
                audioSession?.also { audioSession = null }?.stop()
                if (spoken) {
                    val duration = System.currentTimeMillis() - utteranceStartMs
                    val engineId = when {
                        engine.startsWith("ElevenLabs") -> TtsEngineId.ELEVENLABS
                        engine.startsWith("Piper") -> TtsEngineId.PIPER
                        // Watchdog/interrupted with audio already started:
                        // the engine is one of the two above but unnamed —
                        // record no metrics rather than inventing one.
                        else -> null
                    }
                    if (engineId != null) lastMetrics =
                        com.aura.aura_ui.voice.neural.TtsSpeechMetrics(
                        engine = engineId,
                        characterCount = text.length,
                        sentenceCount = SpeechTextProcessor.splitSentences(text).size.coerceAtLeast(1),
                        timeToFirstAudioMs = firstAudioMs.get().takeIf { it >= 0 },
                        totalDurationMs = duration,
                        interruptionCount = 0,
                        )
                    val previous = NeuralTtsSettings.lastEngine(appContext)
                    if (previous != null && previous != engine) {
                        com.aura.aura_ui.services.AgentStatusRegistry.setStatus(
                            "Voice engine changed: $engine",
                        )
                    }
                    NeuralTtsSettings.setLastEngine(appContext, engine)
                    if (NeuralTtsSettings.historyEnabled(appContext)) {
                        TtsHistory.setEnabled(appContext, true)
                        TtsHistory.record(
                            appContext, engine,
                            NeuralTtsSettings.identity(appContext).displayName,
                            text.length, duration,
                        )
                    }
                }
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
        // Auto-speak off = text-only replies. Previews/tests bypass; loud
        // remote SAY always speaks (that is its whole purpose).
        if (!bypassAutoSpeak && !loud && !NeuralTtsSettings.autoSpeak(appContext)) {
            startOnce()
            finishOnce(false, "auto-speak off")
            return
        }
        // Neural text processing: markdown/code/JSON/URLs simplified, numbers,
        // dates and abbreviations written as pronounced, user dictionary applied.
        val processed = SpeechTextProcessor.process(
            text, NeuralTtsSettings.dictionary(appContext),
        )
        val spokenText = processed.spokenText.ifBlank { text }
        val identity = NeuralTtsSettings.identity(appContext)
        val preview = elevenLabsVoiceId != null || rateOverride != null || bypassAutoSpeak
        val style = styleOverride ?: NeuralTtsSettings.style(appContext)
        val volume = NeuralTtsSettings.volume(appContext)
        val pauseMs = style.scaledPauseMs(NeuralTtsSettings.pauseMs(appContext)).toInt()

        // Offline candidates: language-matching downloaded Piper voices only.
        // Devanagari needs a Hindi voice; Roman Hinglish/English needs English.
        val needsHindi = processed.language == SpeechLanguage.DEVANAGARI_HINDI ||
            processed.language == SpeechLanguage.MIXED
        val wantedLang = if (needsHindi) "hi" else "en"
        val preferredIds = listOfNotNull(
            if (preview) null else identity.offline,
            voiceId,
            if (needsHindi) "hi-IN-PriyamvadaNeural" else "en-US-AriaNeural",
        ).distinct()
        val piperCandidates = (preferredIds.map { LocalVoices.byId(it) } +
            LocalVoices.all).distinctBy { it.id }
            .filter { it.language == wantedLang && LocalVoiceModels.isReady(appContext, it.model) }

        val route = NeuralTtsRouting.route(
            TtsRouteInput(
                mode = NeuralTtsSettings.mode(appContext),
                language = processed.language,
                hasElevenLabsKey = ElevenLabsSettings.isActive(appContext),
                networkOnline = hasNetwork(),
                offlineDownloaded = piperCandidates.isNotEmpty(),
                offlineLanguage = piperCandidates.firstOrNull()?.language,
            ),
        )
        if (!route.canSpeak) {
            Log.w(TAG, route.explanation)
            com.aura.aura_ui.services.AgentStatusRegistry.setStatus(route.explanation)
            startOnce()
            finishOnce(false, "none")
            return
        }

        // Audio focus + interruption watchers for this utterance. If focus is
        // denied (call in progress), stay silent honestly rather than talk over it.
        val session = TtsAudioSession(
            appContext,
            object : TtsAudioSession.Listener {
                override fun onDuck() { Log.i(TAG, "TTS ducked by another app") }
                override fun onUnduck() { Log.i(TAG, "TTS unducked") }
                override fun onStop(reason: TtsAudioSession.StopReason) {
                    if (gen == utteranceGen.get() && !finished.get()) {
                        Log.i(TAG, "TTS interrupted: $reason")
                        val wasStarted = started.get()
                        stopEngines()
                        startOnce()
                        finishOnce(wasStarted, "interrupted")
                    }
                }
            },
            usage = if (loud) android.media.AudioAttributes.USAGE_ALARM
            else AudioOutputRouter.speechUsage(),
        )
        audioSession = session
        if (!session.start()) {
            audioSession = null
            Log.w(TAG, "Audio focus unavailable; not speaking")
            startOnce()
            finishOnce(false, "audio focus unavailable")
            return
        }

        fun tryEngine(index: Int) {
            if (gen != utteranceGen.get() || finished.get()) return
            val engine = route.engines.getOrNull(index)
            if (engine == null) {
                // Every neural engine failed: stay silent (never the
                // device voice), keep the reply as text, and say how to
                // get a voice back.
                com.aura.aura_ui.services.AgentStatusRegistry.setStatus(
                    "Voice unavailable — add your ElevenLabs key in " +
                        "Settings \u2192 Voice, or download the offline Piper " +
                        "voice there. Iris stays silent; the device voice " +
                        "is never used.",
                )
                startOnce()
                finishOnce(false, "none")
                return
            }
            when (engine) {
                TtsEngineId.ELEVENLABS -> {
                    val langCode = when (processed.language) {
                        SpeechLanguage.DEVANAGARI_HINDI, SpeechLanguage.MIXED -> "hi"
                        else -> "en"
                    }
                    val tried = ElevenLabsSpeaker.speak(
                        appContext, spokenText,
                        loud = loud,
                        speed = ((rateOverride ?: VoicePreferences.effectiveRate(appContext)) *
                            if (rateOverride == null) identity.speedFactor else 1.0f)
                            .coerceIn(0.5f, 2.0f),
                        voiceIdOverride = elevenLabsVoiceId
                            ?: if (preview) null else identity.online,
                        stability = style.elevenLabsStability.toFloat(),
                        style = style.elevenLabsStyle.toFloat(),
                        similarityBoost = style.elevenLabsSimilarityBoost.toFloat(),
                        volume = volume,
                        languageCode = langCode,
                        onStart = { startOnce() },
                        onDone = { finishOnce(true, "ElevenLabs") },
                        onFailure = { reason ->
                            Log.w(TAG, "ElevenLabs unavailable ($reason)")
                            if (started.get()) finishOnce(true, "ElevenLabs")
                            else tryEngine(index + 1)
                        },
                    )
                    if (!tried) tryEngine(index + 1)
                }
                TtsEngineId.PIPER -> {
                    speakPiperCandidates(
                        spokenText, piperCandidates, cache, loud, gen, started,
                        rateOverride, style.piperSpeedFactor, volume, pauseMs,
                        ::startOnce, ::finishOnce,
                    ) { tryEngine(index + 1) }
                }
            }
        }
        tryEngine(0)
    }

    private fun hasNetwork(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun speakPiperCandidates(
        text: String,
        candidates: List<LocalVoices.Voice>,
        cache: Boolean,
        loud: Boolean,
        gen: Int,
        started: AtomicBoolean,
        rateOverride: Float?,
        styleSpeedFactor: Float,
        volume: Float,
        pauseMs: Int,
        startOnce: () -> Unit,
        finishOnce: (spoken: Boolean, engine: String) -> Unit,
        onAllFailed: () -> Unit,
    ) {
        for (voice in candidates) {
            val startedPiper = PiperSpeaker.speak(
                appContext, text, voice, cache,
                speed = ((rateOverride ?: VoicePreferences.effectiveRate(appContext)) *
                    styleSpeedFactor *
                    if (rateOverride == null) {
                        NeuralTtsSettings.identity(appContext).speedFactor
                    } else {
                        1.0f
                    }).coerceIn(0.5f, 2.0f),
                loud = loud,
                volume = volume,
                pauseMs = pauseMs,
                onStart = startOnce,
                onError = {
                    if (started.get()) finishOnce(true, "Piper")
                    else onAllFailed()
                },
            ) { finishOnce(true, "Piper") }
            if (startedPiper) return
        }
        onAllFailed()
    }

    /** Stop any ongoing utterance (and any streaming sentence queue) and clear pending callbacks. */
    fun stop() {
        // Cancel the stream first: its stopCurrent lands in stopEngines(),
        // and queued sentences must never start after this returns.
        activeStream?.also { activeStream = null }?.cancel()
        stopEngines()
    }

    private fun stopEngines() {
        audioSession?.also { audioSession = null }?.stop()
        utteranceGen.incrementAndGet()
        ElevenLabsSpeaker.stop()
        PiperSpeaker.stop()
    }

    /**
     * Speak a reply that is still streaming in, sentence by sentence: feed
     * text deltas as they arrive and the first complete sentence starts
     * speaking while the rest is still being generated. Sentences queue in
     * order through the same voice chain as [speak] (ElevenLabs → Piper;
     * Gemini Live never passes through here, and the device voice is never
     * used), the next sentence is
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
                val style = NeuralTtsSettings.style(appContext)
                val processed = SpeechTextProcessor.process(
                    sentence, NeuralTtsSettings.dictionary(appContext),
                )
                ElevenLabsSpeaker.prefetch(
                    appContext, processed.spokenText.ifBlank { sentence },
                    speed = VoicePreferences.effectiveRate(appContext),
                    voiceIdOverride = NeuralTtsSettings.identity(appContext).online,
                    stability = style.elevenLabsStability.toFloat(),
                    style = style.elevenLabsStyle.toFloat(),
                    similarityBoost = style.elevenLabsSimilarityBoost.toFloat(),
                    languageCode = if (
                        processed.language == SpeechLanguage.DEVANAGARI_HINDI ||
                        processed.language == SpeechLanguage.MIXED
                    ) "hi" else "en",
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

    /** Release speech resources. Call when the owning component is destroyed. */
    fun release() {
        released = true
        stop()
        // The watchdog executor was never shut down: one leaked thread per
        // manager instance.
        watchdog.shutdownNow()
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
