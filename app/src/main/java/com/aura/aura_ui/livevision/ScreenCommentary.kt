package com.aura.aura_ui.livevision

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.BatteryManager
import android.os.PowerManager
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.accessibility.ScreenVisionResult
import com.aura.aura_ui.audio.AuraTTSManager
import com.aura.aura_ui.data.preferences.ScreenVisionStore
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.utils.AgentLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Screen Commentary controller (Iris v18) — "commentary chalu karo".
 *
 * A bounded loop over the existing Screen Vision System: tree look every
 * [CommentaryPolicy.TREE_INTERVAL_MS], screenshot+OCR at most every
 * [CommentaryPolicy.VISION_INTERVAL_MS] on thin-tree (game/video/canvas)
 * screens, speech only on meaningful change ([CommentaryPolicy.lineFor]).
 * Banking/restricted screens stop the session; password screens pause
 * narration; low battery, screen-off and the 30-minute cap stop it too.
 * Stopping is always one phrase ("commentary band karo") or one tap in
 * Live Vision — [stop] cancels the loop and silences speech immediately.
 *
 * No screenshots are saved and no screen content leaves the phone from
 * this loop: OCR is on-device and the spoken line is composed locally.
 */
object ScreenCommentary {

    /** Standard narration, or Game Hindi Dub andaaz (v19, [GameDubPolicy]). */
    enum class Mode { STANDARD, GAME_DUB_HINDI }

    data class State(
        val running: Boolean = false,
        val lastLine: String = "",
        val statusLine: String = "",
        val startedAtMs: Long = 0L,
        val mode: Mode = Mode.STANDARD,
        /** User asked Iris to duck the game's own audio while she speaks. */
        val duckGameAudio: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var job: Job? = null

    /**
     * Session generation: a loop iteration suspended in describe/speak
     * when the user stops (or restarts) must not speak into the new
     * session. Every start/stop bumps it; the loop captures its own.
     */
    @Volatile private var generation: Long = 0L
    private val lock = Any()
    @Volatile private var tts: AuraTTSManager? = null
    @Volatile private var appContext: Context? = null

    /**
     * Audio-focus request held while a dub line speaks, when the user
     * asked for ducking. AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK asks other
     * apps to lower their volume; whether the game obeys is the game's
     * choice — Android gives Iris no stronger lever, and the start
     * message says so instead of promising silence.
     */
    @Volatile private var duckRequest: AudioFocusRequest? = null

    val isRunning: Boolean get() = _state.value.running

    /**
     * Start commentary. Returns the honest reply to show/speak: started,
     * already running, or why it cannot start (accessibility off).
     */
    fun start(context: Context): String =
        start(context, Mode.STANDARD, duckGameAudio = false)

    /**
     * Start in [mode]. Game Hindi Dub speaks in dubbing andaaz with
     * tighter battery/session limits ([GameDubPolicy]); [duckGameAudio]
     * asks Android to lower the game's volume while Iris speaks.
     * Stopping is the same one phrase/button in both modes.
     */
    fun start(context: Context, mode: Mode, duckGameAudio: Boolean): String =
        synchronized(lock) { startLocked(context, mode, duckGameAudio) }

    private fun startLocked(
        context: Context,
        mode: Mode,
        duckGameAudio: Boolean,
    ): String {
        if (isRunning) {
            return "Commentary pehle se chalu hai. Band karna ho to bolo " +
                "\"commentary band karo\"."
        }
        if (AuraAccessibilityService.instance == null) {
            return "Commentary ke liye Accessibility on honi chahiye — abhi woh " +
                "band hai, isliye screen dekh hi nahi sakti. Settings → Check " +
                "Permissions se Iris ki Accessibility on kar do, phir bolo " +
                "\"commentary chalu karo\"."
        }
        val app = context.applicationContext
        appContext = app
        ScreenVisionStore.hydrate(app)
        val startedAt = System.currentTimeMillis()
        _state.value = State(
            running = true,
            statusLine = if (mode == Mode.GAME_DUB_HINDI) {
                "Game Hindi dub on — screen dekh rahi hoon"
            } else {
                "Commentary on — screen dekh rahi hoon"
            },
            startedAtMs = startedAt,
            mode = mode,
            duckGameAudio = duckGameAudio,
        )
        AgentStatusRegistry.setBeat(
            AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.WORK, "Commentary on"),
        )
        val gen = ++generation
        job = scope.launch { loop(app, startedAt, gen, mode, duckGameAudio) }
        return if (mode == Mode.GAME_DUB_HINDI) {
            GameDubPolicy.START_LINE +
                if (duckGameAudio) " " + GameDubPolicy.DUCK_NOTE else ""
        } else {
            "Commentary chalu kar di. Jo screen par badlega, woh bolti " +
                "rahungi. Band karna ho to bolo \"commentary band karo\" ya Live " +
                "Vision mein Stop dabao. Banking/password screen par khud band " +
                "ya chup ho jaungi."
        }
    }

    /** Stop now — voice, button, or the loop's own safety rules. */
    fun stop(reasonLine: String? = null): String = synchronized(lock) {
        stopLocked(reasonLine)
    }

    private fun stopLocked(reasonLine: String?): String {
        val wasRunning = isRunning
        generation++
        job?.cancel()
        job = null
        runCatching { tts?.stop() }
        runCatching { tts?.release() }
        tts = null
        abandonDuck()
        _state.value = State(
            running = false,
            lastLine = _state.value.lastLine,
            statusLine = reasonLine ?: "Commentary band",
            mode = _state.value.mode,
            duckGameAudio = _state.value.duckGameAudio,
        )
        if (wasRunning) {
            AgentStatusRegistry.setBeat(
                AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.DONE, "Commentary band"),
            )
        }
        return if (wasRunning) {
            reasonLine ?: "Commentary band kar di."
        } else {
            "Commentary chalu hi nahi thi."
        }
    }

    private suspend fun loop(
        app: Context,
        startedAtMs: Long,
        gen: Long,
        mode: Mode,
        duckGameAudio: Boolean,
    ) {
        val dub = mode == Mode.GAME_DUB_HINDI
        var prev: CommentaryPolicy.Snapshot? = null
        var lastLookAtMs = 0L
        var lastVisionAtMs = 0L
        var lastSpokenAtMs = 0L
        var lastTreeWasThin = false
        var passwordAnnounced = false
        var pendingLine: String? = null
        var lineCount = 0
        // currentCoroutineContext, not the `job` field: the body can start
        // before scope.launch returns and the field is assigned.
        while (kotlinx.coroutines.currentCoroutineContext().isActive &&
            isRunning && gen == generation
        ) {
            val now = System.currentTimeMillis()
            val (batteryPct, charging) = battery(app)
            val interactive = runCatching {
                (app.getSystemService(Context.POWER_SERVICE) as? PowerManager)
                    ?.isInteractive == true
            }.getOrDefault(true)
            when (
                val decision = CommentaryPolicy.decideTick(
                    nowMs = now,
                    startedAtMs = startedAtMs,
                    lastLookAtMs = lastLookAtMs,
                    lastVisionAtMs = lastVisionAtMs,
                    lastTreeWasThin = lastTreeWasThin,
                    visionEnabled = ScreenVisionStore.enabled.value,
                    batteryPct = batteryPct,
                    charging = charging,
                    screenInteractive = interactive,
                    maxSessionMs = if (dub) GameDubPolicy.MAX_SESSION_MS
                    else CommentaryPolicy.MAX_SESSION_MS,
                    lowBatteryPct = if (dub) GameDubPolicy.LOW_BATTERY_PCT
                    else CommentaryPolicy.LOW_BATTERY_PCT,
                    treeIntervalMs = if (dub) GameDubPolicy.TREE_INTERVAL_MS
                    else CommentaryPolicy.TREE_INTERVAL_MS,
                    visionIntervalMs = if (dub) GameDubPolicy.VISION_INTERVAL_MS
                    else CommentaryPolicy.VISION_INTERVAL_MS,
                )
            ) {
                is CommentaryPolicy.TickDecision.Stop -> {
                    speak(app, decision.userMessage, duckGameAudio)
                    stop(decision.userMessage)
                    return
                }
                is CommentaryPolicy.TickDecision.Skip -> {
                    // A queued line may become speakable between looks.
                    val minGap = if (dub) GameDubPolicy.MIN_SPEAK_GAP_MS
                    else CommentaryPolicy.MIN_SPEAK_GAP_MS
                    val line = pendingLine
                    if (line != null &&
                        CommentaryPolicy.canSpeak(now, lastSpokenAtMs, minGap)
                    ) {
                        speak(app, line, duckGameAudio)
                        lastSpokenAtMs = now
                        lineCount++
                        pendingLine = null
                    } else if (dub && line == null && prev != null &&
                        !prev!!.passwordFieldPresent
                    ) {
                        // Quiet stretch: generic filler, never an invented
                        // event, and never on a password screen.
                        val filler = GameDubPolicy.fillerLine(
                            now, lastSpokenAtMs, lineCount,
                        )
                        if (filler != null) {
                            speak(app, filler, duckGameAudio)
                            lastSpokenAtMs = now
                            lineCount++
                        }
                    }
                    delay(500L)
                }
                is CommentaryPolicy.TickDecision.Look -> {
                    val service = AuraAccessibilityService.instance
                    if (service == null) {
                        val msg = "Accessibility band ho gayi, isliye commentary " +
                            "band kar di. On karke phir \"commentary chalu karo\" bolo."
                        speak(app, msg, duckGameAudio)
                        stop(msg)
                        return
                    }
                    lastLookAtMs = now
                    val visionLook = decision.kind == CommentaryPolicy.LookKind.VISION
                    if (visionLook) lastVisionAtMs = now
                    val result = service.describeCurrentScreen(
                        userAskedVision = false,
                        allowVisionCapture = visionLook,
                    )
                    // Stopped/restarted while looking: say nothing.
                    if (gen != generation || !isRunning) return
                    when (result) {
                        is ScreenVisionResult.Blocked -> {
                            speak(app, CommentaryPolicy.BLOCKED_STOP_LINE, duckGameAudio)
                            stop(CommentaryPolicy.BLOCKED_STOP_LINE)
                            return
                        }
                        is ScreenVisionResult.Unavailable -> {
                            // Transient (app switching): wait, do not narrate
                            // a guess and do not kill the session on one miss.
                            delay(CommentaryPolicy.TREE_INTERVAL_MS)
                        }
                        is ScreenVisionResult.Described -> {
                            val d = result.description
                            lastTreeWasThin = d.thinTree
                            val snapshot = CommentaryPolicy.Snapshot(
                                packageName = d.packageName,
                                appLabel = d.appLabel,
                                headline = d.headline,
                                texts = d.texts,
                                signature = d.signature,
                                passwordFieldPresent = d.passwordFieldPresent,
                                thinTree = d.thinTree,
                                ocrTexts = result.ocrTexts.map { it.text },
                            )
                            if (snapshot.passwordFieldPresent) {
                                if (!passwordAnnounced) {
                                    passwordAnnounced = true
                                    speak(app, CommentaryPolicy.PASSWORD_PAUSE_LINE, duckGameAudio)
                                    lastSpokenAtMs = System.currentTimeMillis()
                                }
                                // Keep prev untouched so narration resumes
                                // from the last narrated screen.
                            } else {
                                passwordAnnounced = false
                                val line = if (dub) {
                                    GameDubPolicy.lineFor(prev, snapshot, lineCount)
                                } else {
                                    CommentaryPolicy.lineFor(prev, snapshot)
                                }
                                prev = snapshot
                                if (line != null) {
                                    val minGap = if (dub) {
                                        GameDubPolicy.MIN_SPEAK_GAP_MS
                                    } else {
                                        CommentaryPolicy.MIN_SPEAK_GAP_MS
                                    }
                                    if (CommentaryPolicy.canSpeak(
                                            now, lastSpokenAtMs, minGap,
                                        )
                                    ) {
                                        speak(app, line, duckGameAudio)
                                        lastSpokenAtMs = now
                                        lineCount++
                                        pendingLine = null
                                    } else {
                                        // Latest change wins; stale lines drop.
                                        pendingLine = line
                                    }
                                }
                            }
                            delay(500L)
                        }
                    }
                }
            }
        }
    }

    private fun speak(app: Context, line: String, duckGameAudio: Boolean) {
        _state.value = _state.value.copy(
            lastLine = line,
            statusLine = if (_state.value.running) {
                if (_state.value.mode == Mode.GAME_DUB_HINDI) {
                    "Game Hindi dub on — screen dekh rahi hoon"
                } else {
                    "Commentary on — screen dekh rahi hoon"
                }
            } else {
                _state.value.statusLine
            },
        )
        AgentStatusRegistry.setBeat(
            AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.WORK, "Commentary on"),
        )
        // Ask Android to duck the game while this line speaks; the focus
        // is handed back when the utterance completes (and on stop).
        if (duckGameAudio) requestDuck(app)
        runCatching {
            val manager = tts ?: AuraTTSManager(app).also { tts = it }
            manager.speak(
                line,
                VoicePreferences.profile(app).localVoiceId,
                onComplete = { if (duckGameAudio) abandonDuck() },
            )
        }.onFailure {
            if (duckGameAudio) abandonDuck()
            AgentLogger.Screen.w("Commentary speak failed: ${it.message}")
        }
    }

    private fun requestDuck(app: Context) {
        runCatching {
            val audioManager =
                app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    ?: return
            val request = duckRequest ?: AudioFocusRequest.Builder(
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            ).setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            ).setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener { /* ducking only; nothing to do */ }
                .build()
                .also { duckRequest = it }
            // A denied request is not fatal: Iris still speaks, and the
            // start message already told the user the game may not obey.
            audioManager.requestAudioFocus(request)
        }.onFailure {
            AgentLogger.Screen.w("Duck request failed: ${it.message}")
        }
    }

    private fun abandonDuck() {
        val request = duckRequest ?: return
        duckRequest = null
        runCatching {
            val app = appContext ?: return
            val audioManager =
                app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    ?: return
            audioManager.abandonAudioFocusRequest(request)
        }
    }

    /** (percent or -1 when unknown, charging) from the sticky battery intent. */
    private fun battery(app: Context): Pair<Int, Boolean> = runCatching {
        val intent = app.registerReceiver(
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        ) ?: return -1 to false
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        pct to charging
    }.getOrDefault(-1 to false)
}
