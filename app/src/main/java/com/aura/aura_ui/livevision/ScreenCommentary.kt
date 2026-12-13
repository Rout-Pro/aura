package com.aura.aura_ui.livevision

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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

    data class State(
        val running: Boolean = false,
        val lastLine: String = "",
        val statusLine: String = "",
        val startedAtMs: Long = 0L,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var job: Job? = null
    @Volatile private var tts: AuraTTSManager? = null
    @Volatile private var appContext: Context? = null

    val isRunning: Boolean get() = _state.value.running

    /**
     * Start commentary. Returns the honest reply to show/speak: started,
     * already running, or why it cannot start (accessibility off).
     */
    fun start(context: Context): String {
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
            statusLine = "Commentary on — screen dekh rahi hoon",
            startedAtMs = startedAt,
        )
        AgentStatusRegistry.setBeat(
            AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.WORK, "Commentary on"),
        )
        job = scope.launch { loop(app, startedAt) }
        return "Commentary chalu kar di. Jo screen par badlega, woh bolti " +
            "rahungi. Band karna ho to bolo \"commentary band karo\" ya Live " +
            "Vision mein Stop dabao. Banking/password screen par khud band " +
            "ya chup ho jaungi."
    }

    /** Stop now — voice, button, or the loop's own safety rules. */
    fun stop(reasonLine: String? = null): String {
        val wasRunning = isRunning
        job?.cancel()
        job = null
        runCatching { tts?.stop() }
        _state.value = State(
            running = false,
            lastLine = _state.value.lastLine,
            statusLine = reasonLine ?: "Commentary band",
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

    private suspend fun loop(app: Context, startedAtMs: Long) {
        var prev: CommentaryPolicy.Snapshot? = null
        var lastLookAtMs = 0L
        var lastVisionAtMs = 0L
        var lastSpokenAtMs = 0L
        var lastTreeWasThin = false
        var passwordAnnounced = false
        var pendingLine: String? = null
        // currentCoroutineContext, not the `job` field: the body can start
        // before scope.launch returns and the field is assigned.
        while (kotlinx.coroutines.currentCoroutineContext().isActive && isRunning) {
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
                )
            ) {
                is CommentaryPolicy.TickDecision.Stop -> {
                    speak(app, decision.userMessage)
                    stop(decision.userMessage)
                    return
                }
                is CommentaryPolicy.TickDecision.Skip -> {
                    // A queued line may become speakable between looks.
                    val line = pendingLine
                    if (line != null && CommentaryPolicy.canSpeak(now, lastSpokenAtMs)) {
                        speak(app, line)
                        lastSpokenAtMs = now
                        pendingLine = null
                    }
                    delay(500L)
                }
                is CommentaryPolicy.TickDecision.Look -> {
                    val service = AuraAccessibilityService.instance
                    if (service == null) {
                        val msg = "Accessibility band ho gayi, isliye commentary " +
                            "band kar di. On karke phir \"commentary chalu karo\" bolo."
                        speak(app, msg)
                        stop(msg)
                        return
                    }
                    lastLookAtMs = now
                    val visionLook = decision.kind == CommentaryPolicy.LookKind.VISION
                    if (visionLook) lastVisionAtMs = now
                    when (
                        val result = service.describeCurrentScreen(
                            userAskedVision = false,
                            allowVisionCapture = visionLook,
                        )
                    ) {
                        is ScreenVisionResult.Blocked -> {
                            speak(app, CommentaryPolicy.BLOCKED_STOP_LINE)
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
                                    speak(app, CommentaryPolicy.PASSWORD_PAUSE_LINE)
                                    lastSpokenAtMs = System.currentTimeMillis()
                                }
                                // Keep prev untouched so narration resumes
                                // from the last narrated screen.
                            } else {
                                passwordAnnounced = false
                                val line = CommentaryPolicy.lineFor(prev, snapshot)
                                prev = snapshot
                                if (line != null) {
                                    if (CommentaryPolicy.canSpeak(now, lastSpokenAtMs)) {
                                        speak(app, line)
                                        lastSpokenAtMs = now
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

    private fun speak(app: Context, line: String) {
        _state.value = _state.value.copy(
            lastLine = line,
            statusLine = if (_state.value.running) {
                "Commentary on — screen dekh rahi hoon"
            } else {
                _state.value.statusLine
            },
        )
        AgentStatusRegistry.setBeat(
            AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.WORK, "Commentary on"),
        )
        runCatching {
            val manager = tts ?: AuraTTSManager(app).also { tts = it }
            manager.speak(line, VoicePreferences.profile(app).localVoiceId)
        }.onFailure {
            AgentLogger.Screen.w("Commentary speak failed: ${it.message}")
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
