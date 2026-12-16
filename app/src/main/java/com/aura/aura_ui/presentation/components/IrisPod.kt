package com.aura.aura_ui.presentation.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FlipCameraAndroid
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.aura.aura_ui.livevision.CameraEngine
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// IRIS LIVE POD (v31) — original Iris implementation of the floating
// voice-bar/pod design Gyan approved 2026-12-15 ("ye wala pura dito
// chahiye, koi bhi chis miss na ho"): compact dark pill (+ · video ·
// "Ask Iris..." · mic · X) with liquid plasma ribbons along the bottom,
// springing up into a state-coloured pod — Listening (cyan sonar),
// Thinking (magenta), Speaking (amber plasma), Pause (frosted), Screen
// Share (green sonar frame), Camera Vision (pink optic viewfinder with
// the REAL camera preview), Tools 3x2 grid, Ask panel. Branding is
// "Iris Live • Ultra Pro Max" / "Ask Iris"; no prototype name, logo or
// code is used. Every control is wired by the caller to real Iris work:
// brain chat + TTS, real mic session, camera capture → vision reply,
// screen vision + annotate drawing, pickers, Deep Think. Detection
// labels come only from real ML Kit text recognition on the preview.
//
// Performance: plasma/waveform phases are read only inside draw lambdas,
// so animation invalidates the draw phase alone — no recomposition per
// frame. Amplitude follows the REAL voice level; Voice Intensity
// (Settings) scales the plasma; state colours cross-fade ~0.5s.
// ============================================================================

/** Which face the pod is showing. */
enum class PodMode { COMPACT, ASK, TOOLS, VISION, VOICE, SCREEN, CAMERA, MINIMIZED }

/** Live-voice sub-state, always derived from real session state by callers. */
enum class PodVoicePhase { LISTENING, THINKING, SPEAKING }

/** Tools-pod tiles. */
enum class PodTool {
    CAMERA, GALLERY, FILES, SCREEN, VOICE_NOTE, VIDEO_EDIT, LIVE_VOICE, DEEP_THINK,
}

/** Ask-pod chips. */
enum class PodChip { EXPLAIN, SUMMARIZE, VOICE_MODE, BRAINSTORM, DESIGN, PLASMA, SUMMARIZE_DAY }

internal fun podIsExpanded(mode: PodMode): Boolean =
    mode == PodMode.ASK || mode == PodMode.TOOLS || mode == PodMode.VISION ||
        mode == PodMode.VOICE || mode == PodMode.SCREEN || mode == PodMode.CAMERA

/** X behaviour: expanded → compact (Idle blue), compact → minimized orb. */
internal fun podModeOnClose(mode: PodMode): PodMode = when (mode) {
    PodMode.COMPACT -> PodMode.MINIMIZED
    PodMode.MINIMIZED -> PodMode.MINIMIZED
    else -> PodMode.COMPACT
}

/** Centre label for the persistent bottom bar. */
internal fun podBarLabel(mode: PodMode, phase: PodVoicePhase, muted: Boolean): String =
    when (mode) {
        PodMode.ASK -> "Ask Iris"
        PodMode.TOOLS -> "Add tools..."
        PodMode.VISION, PodMode.CAMERA -> "Camera Vision"
        PodMode.SCREEN -> "Screen Share"
        PodMode.VOICE -> when {
            muted -> "Voice paused"
            phase == PodVoicePhase.LISTENING -> "Listening…"
            phase == PodVoicePhase.THINKING -> "Thinking…"
            else -> "Speaking…"
        }
        else -> "Ask Iris…"
    }

/** Sub-label under the bar title (preview .ask small). */
internal fun podBarSubLabel(mode: PodMode, phase: PodVoicePhase, muted: Boolean): String =
    when (mode) {
        PodMode.VOICE -> when {
            muted -> "Mic is muted"
            phase == PodVoicePhase.LISTENING -> "Speak now"
            phase == PodVoicePhase.THINKING -> "Iris is working on it"
            else -> "Iris is replying"
        }
        PodMode.ASK -> "Type, or tap the mic"
        PodMode.TOOLS -> "Choose a tool"
        PodMode.VISION, PodMode.CAMERA -> "Point the camera"
        PodMode.SCREEN -> "Sharing your screen"
        else -> "Tap mic, or type here"
    }

/** Heading inside the Live Voice pod. */
internal fun podVoiceHeading(phase: PodVoicePhase, muted: Boolean): String = when {
    muted -> "Session Paused"
    phase == PodVoicePhase.LISTENING -> "Iris is listening"
    phase == PodVoicePhase.THINKING -> "Iris is thinking"
    else -> "Iris is speaking"
}

/** Subtext inside the Live Voice pod. [replyingTo] is the real user text. */
internal fun podVoiceSubtext(phase: PodVoicePhase, muted: Boolean, replyingTo: String): String =
    when {
        muted -> "Mic muted • Frosted standby"
        phase == PodVoicePhase.LISTENING -> "Speak naturally — interrupt anytime."
        phase == PodVoicePhase.THINKING -> "Working on your request..."
        replyingTo.isNotBlank() -> "Replying to: \"${replyingTo.take(60)}\""
        else -> "Interrupt anytime — tap stop or the mic."
    }

/**
 * Real prompt a chip sends. Uses the current context (last message / caption)
 * when there is one; otherwise asks the brain a sensible opening question —
 * never a fabricated result.
 */
internal fun podChipPrompt(chip: PodChip, context: String): String {
    val ctx = context.trim().take(600)
    return when (chip) {
        PodChip.EXPLAIN -> if (ctx.isNotBlank()) {
            "Explain this simply, in easy words:\n\n$ctx"
        } else {
            "I want something explained. Ask me what to explain, then explain it simply."
        }
        PodChip.SUMMARIZE -> if (ctx.isNotBlank()) {
            "Summarize this in a few short lines:\n\n$ctx"
        } else {
            "I want a summary. Ask me what to summarize (I can paste text or send a file/photo)."
        }
        PodChip.BRAINSTORM -> if (ctx.isNotBlank()) {
            "Brainstorm fresh ideas around this:\n\n$ctx"
        } else {
            "Let's brainstorm. Ask me the topic, then give me fresh ideas."
        }
        PodChip.DESIGN ->
            "Design a liquid glass UI for a floating voice assistant pod. " +
                "Describe the layout, colours, glass effect, glow and animations step by step."
        PodChip.PLASMA ->
            "Explain plasma shaders simply: how layered sine-wave ribbons, " +
                "gradients and glow make a liquid plasma effect in a UI."
        PodChip.SUMMARIZE_DAY -> if (ctx.isNotBlank()) {
            "Summarize my day from our chat so far in a few short lines:\n\n$ctx"
        } else {
            "Summarize my day: ask me what I did today, then give a short, warm summary."
        }
        PodChip.VOICE_MODE -> ""
    }
}

/** Waveform bar height fraction (0..1) for bar [index] of [count]. */
internal fun podWaveBarFraction(
    index: Int,
    count: Int,
    level: Float,
    phase: PodVoicePhase,
    tick: Float,
): Float {
    if (count <= 0) return 0f
    val t = index.toFloat() / count
    val envelope = sin(t * PI).toFloat().coerceAtLeast(0.12f)
    val dance = 0.55f + 0.45f * sin(tick + index * 0.85f)
    val base = when (phase) {
        PodVoicePhase.THINKING -> 0.16f
        else -> 0.10f
    }
    val voice = level.coerceIn(0f, 1f) * 0.85f
    return ((base + voice) * envelope * dance).coerceIn(0.05f, 1f)
}

/** Plasma glow strength: idle thin band, brighter expanded / with voice. */
internal fun podGlowStrength(expanded: Boolean, level: Float, intensity: Float): Float {
    val base = if (expanded) 0.75f else 0.5f
    val voice = level.coerceIn(0f, 1f) * 0.5f
    return ((base + voice) * intensity.coerceIn(0.3f, 2f)).coerceIn(0.08f, 1.6f)
}

/** Pod colours (deep, bright) per mode/phase — the seven state colours. */
internal fun podColors(mode: PodMode, phase: PodVoicePhase): Pair<Color, Color> = when {
    mode == PodMode.SCREEN -> Color(0xFF16A34A) to PodLiveState.SCREEN.color
    mode == PodMode.CAMERA || mode == PodMode.VISION ->
        Color(0xFFBE123C) to PodLiveState.CAMERA.color
    mode == PodMode.VOICE && phase == PodVoicePhase.THINKING ->
        Color(0xFFF59E0B) to Color(0xFFFCD34D)
    mode == PodMode.VOICE && phase == PodVoicePhase.SPEAKING ->
        Color(0xFF2DD4BF) to Color(0xFF99F6E4)
    mode == PodMode.VOICE && phase == PodVoicePhase.LISTENING ->
        Color(52, 255, 170) to Color(0xFF10B981)
    else -> Color(0xFF10B981) to Color(0xFF34D399)
}

/** Voice Intensity preference (Settings slider), default 1.0x. */
object PodGlowPrefs {
    const val KEY = "voice_intensity"
    const val MIN = 0.3f
    const val MAX = 2.0f

    fun get(context: Context): Float = runCatching {
        context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
            .getFloat(KEY, 1f).coerceIn(MIN, MAX)
    }.getOrDefault(1f)

    fun set(context: Context, value: Float) {
        runCatching {
            context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
                .edit().putFloat(KEY, value.coerceIn(MIN, MAX)).apply()
        }
    }
}

// v39 Plasma Core material — exact preview values, everywhere the
// voice floating bar appears: body #0D1F18, mic/orb #10B981, plasma
// #34D399, text #D9FFEC, rim rgba(52,255,170,.35).
private val PodBg = Color(0xFF0D1F18)
private val PodInk = Color(0xFFD9FFEC)
private val PodInkDim = Color(0xFF9FC7B4)
private val PodTile = Color(0xFF122A20)
private val PodRim = Color(52, 255, 170).copy(alpha = 0.35f)
private val PodMaroon = Color(0xFF7F1D2D)

/**
 * The pod. State ([mode], [phase], [level], [muted]) is hoisted so the
 * caller can dim/blur the background, collapse on outside tap, and drive
 * the voice sub-state from the real session. Callbacks must do real work.
 */
@Composable
fun IrisPod(
    mode: PodMode,
    phase: PodVoicePhase,
    level: Float,
    muted: Boolean,
    replyingTo: String,
    lastContext: String,
    canSend: Boolean,
    glowIntensity: Float,
    externalToast: String,
    externalToastNonce: Int,
    onModeChange: (PodMode) -> Unit,
    onSend: (String) -> Unit,
    onTool: (PodTool) -> Unit,
    onMic: () -> Unit,
    onVisionOpen: () -> Unit,
    onInterrupt: () -> Unit,
    onToggleMute: () -> Unit,
    modifier: Modifier = Modifier,
    transcript: String = "",
    replyText: String = "",
    thinkingStep: Int = 0,
    screenShareOn: Boolean = false,
    screenElapsedSec: Long = 0L,
    annotateOn: Boolean = false,
    onStopSession: () -> Unit = {},
    onPause: () -> Unit = onToggleMute,
    onResume: () -> Unit = {},
    onStopShare: () -> Unit = {},
    onAnnotateToggle: () -> Unit = {},
    onCameraCapture: (Bitmap) -> Unit = {},
    onRequestCameraPermission: () -> Unit = {},
) {
    val context = LocalContext.current
    var toast by remember { mutableStateOf("") }
    var toastNonce by remember { mutableIntStateOf(0) }
    fun showToast(text: String) {
        toast = text
        toastNonce++
    }
    LaunchedEffect(toastNonce) {
        if (toast.isNotBlank()) {
            delay(3000)
            toast = ""
        }
    }
    LaunchedEffect(externalToastNonce) {
        if (externalToastNonce > 0 && externalToast.isNotBlank()) showToast(externalToast)
    }
    // Real soft SFX on expand/collapse (persisted toggle in the deck).
    var firstMode by remember { mutableStateOf(true) }
    LaunchedEffect(mode) {
        if (firstMode) {
            firstMode = false
        } else {
            PodSfx.play(
                context,
                if (podIsExpanded(mode)) PodSfx.Kind.EXPAND else PodSfx.Kind.COLLAPSE,
            )
        }
    }

    val state = podLiveState(mode, phase, muted, screenShareOn)
    // 7-state colour morph: 1.2s smooth RGB interpolation, spring-lift.
    val stateColor by animateColorAsState(
        targetValue = state.color,
        animationSpec = tween(1200, easing = IrisMotion.SpringLift),
        label = "podStateColor",
    )
    val palette = podPlasma(state)
    val plasmaC1 by animateColorAsState(
        palette.c1, tween(1200, easing = IrisMotion.SpringLift), label = "plasmaC1",
    )
    val plasmaC2 by animateColorAsState(
        palette.c2, tween(1200, easing = IrisMotion.SpringLift), label = "plasmaC2",
    )
    val plasmaC3 by animateColorAsState(
        palette.c3, tween(1200, easing = IrisMotion.SpringLift), label = "plasmaC3",
    )
    val plasmaSpeed by androidx.compose.animation.core.animateFloatAsState(
        palette.speed, tween(700, easing = IrisMotion.SmoothOut), label = "plasmaSpeed",
    )
    val plasmaAmp by androidx.compose.animation.core.animateFloatAsState(
        palette.amp, tween(700, easing = IrisMotion.SmoothOut), label = "plasmaAmp",
    )
    // Plasma phase advanced per frame (draw-phase read only, no recompose).
    val plasmaPhaseState = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameMillis { frame ->
                if (last > 0L) {
                    val dt = (frame - last).coerceIn(0L, 50L) / 16.7f
                    plasmaPhaseState.floatValue += plasmaSpeed * dt * 2.2f
                }
                last = frame
            }
        }
    }
    // Quote pill: real live transcript while listening, else the toast.
    val quote = when {
        state == PodLiveState.LISTENING && transcript.isNotBlank() -> transcript
        else -> toast
    }

    if (mode == PodMode.MINIMIZED) {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.End,
        ) {
            PodQuote(quote, stateColor)
            MinimizedOrb(level = level, glowIntensity = glowIntensity) {
                PodSfx.play(context, PodSfx.Kind.EXPAND)
                onModeChange(PodMode.COMPACT)
            }
        }
        return
    }

    val expanded = podIsExpanded(mode)
    // Pod lift: 420ms cubic-bezier(0.22,1,0.36,1), translateY -16 lifted.
    val height by animateDpAsState(
        targetValue = podHeightDp(mode, state).dp,
        animationSpec = tween(420, easing = IrisMotion.SpringLift),
        label = "podHeight",
    )
    val corner by animateDpAsState(
        targetValue = if (expanded) 32.dp else 999.dp,
        animationSpec = tween(420, easing = IrisMotion.SpringLift),
        label = "podCorner",
    )
    val lift by animateDpAsState(
        targetValue = if (expanded) (-16).dp else 0.dp,
        animationSpec = tween(440, easing = IrisMotion.SpringLift),
        label = "podLift",
    )
    val shape = RoundedCornerShape(corner)

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PodQuote(quote, stateColor)
        Box(modifier = Modifier.fillMaxWidth()) {
            // Big soft coloured nebula glow spilling below the pod.
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(0.92f)
                    .height(46.dp)
                    .offset(y = 20.dp)
                    .drawBehind {
                        val a = podGlowStrength(expanded, level, glowIntensity)
                            .coerceAtMost(1f)
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    stateColor.copy(alpha = 0.42f * a),
                                    stateColor.copy(alpha = 0.14f * a),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width / 2f, size.height * 0.25f),
                                radius = size.width * 0.52f,
                            ),
                            size = size,
                        )
                    },
            )
            Box(
                modifier = Modifier
                    .offset(y = lift)
                    .fillMaxWidth()
                    .height(height)
                    .clip(shape)
                    // Plasma Core body #0D1F18, rim rgba(52,255,170,.35)
                    // at idle, state colour while live, inset glow from
                    // the three liquid ribbons drawn behind.
                    .background(PodBg)
                    .border(
                        1.dp,
                        if (state == PodLiveState.IDLE) {
                            PodRim
                        } else {
                            stateColor.copy(alpha = 0.45f)
                        },
                        shape,
                    )
                    .specularTop()
                    .then(
                        if (expanded) {
                            Modifier.neonRim(cornerDp = 32f, alpha = 0.75f)
                        } else {
                            Modifier
                        },
                    )
                    .prismSheen(trigger = state)
                    .drawBehind {
                        // Liquid plasma, exact token formula: step 6px,
                        // edgeFade sin(pi*x/w), y = h-6-(sin(x*freq+
                        // phase+off)*0.55+cos(x*freq*1.7-phase*0.8+off)
                        // *0.45+0.85)*amp*scale*edge; gradient h-32→h
                        // alpha 0→.55→+.25, additive. Three ribbons
                        // (off/freq/scale/alpha): 0/.018/1/.55 c1,
                        // 2.1/.025/.78/.62 c2, 4.2/.032/.45/.72 c3.
                        // Zero particles; real amplitude modulates
                        // listening/speaking; Voice Intensity scales.
                        val w = size.width
                        val h = size.height
                        if (w <= 0f || h <= 0f) return@drawBehind
                        val phase = plasmaPhaseState.floatValue
                        val strength = podGlowStrength(expanded, level, glowIntensity)
                        val reactive = when (state) {
                            PodLiveState.LISTENING, PodLiveState.SPEAKING ->
                                0.7f + level.coerceIn(0f, 1f) * 1.1f
                            else -> 1f
                        }
                        val ampPx = plasmaAmp * density * reactive *
                            glowIntensity.coerceIn(0.3f, 2f) *
                            (0.75f + 0.45f * strength.coerceAtMost(1.2f))
                        fun ribbon(
                            off: Float,
                            freq: Float,
                            scale: Float,
                            alpha: Float,
                            color: Color,
                        ) {
                            val body = Path()
                            body.moveTo(0f, h)
                            var x = 0f
                            while (x <= w) {
                                val edge = sin(PI * x / w).toFloat()
                                    .coerceAtLeast(0f)
                                val y = h - 6f * density - (
                                    sin(x * freq + phase + off) * 0.55f +
                                        kotlin.math.cos(
                                            x * freq * 1.7f - phase * 0.8f + off,
                                        ) * 0.45f + 0.85f
                                    ) * ampPx * scale * edge
                                body.lineTo(x, y)
                                x += 6f
                            }
                            body.lineTo(w, h)
                            body.close()
                            drawPath(
                                body,
                                Brush.verticalGradient(
                                    colors = listOf(
                                        color.copy(alpha = 0f),
                                        color.copy(alpha = 0.55f * alpha),
                                        color.copy(
                                            alpha = (0.55f * alpha + 0.25f)
                                                .coerceAtMost(1f),
                                        ),
                                    ),
                                    startY = h - 32f * density,
                                    endY = h,
                                ),
                                blendMode = androidx.compose.ui.graphics.BlendMode.Plus,
                            )
                        }
                        ribbon(0f, 0.018f, 1f, 0.55f, plasmaC1)
                        ribbon(2.1f, 0.025f, 0.78f, 0.62f, plasmaC2)
                        ribbon(4.2f, 0.032f, 0.45f, 0.72f, plasmaC3)
                        if (state == PodLiveState.PAUSE) {
                            drawRect(Color(0x2EFFFFFF), size = size)
                        }
                    },
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (expanded) {
                        PodHandleAndStatus(
                            state = state,
                            stateColor = stateColor,
                            onDragCollapse = { onModeChange(PodMode.COMPACT) },
                        )
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            androidx.compose.animation.AnimatedContent(
                                targetState = mode,
                                transitionSpec = {
                                    (
                                        androidx.compose.animation.fadeIn(
                                            tween(300, easing = IrisMotion.SpringLift),
                                        ) + androidx.compose.animation.scaleIn(
                                            initialScale = 0.975f,
                                            animationSpec = tween(
                                                420, easing = IrisMotion.SpringLift,
                                            ),
                                        ) + androidx.compose.animation.slideInVertically(
                                            initialOffsetY = { it / 12 },
                                            animationSpec = tween(
                                                420, easing = IrisMotion.SpringLift,
                                            ),
                                        )
                                        ) togetherWith androidx.compose.animation.fadeOut(
                                        tween(180),
                                    )
                                },
                                label = "podContent",
                            ) { m ->
                                when (m) {
                                    PodMode.ASK -> AskPod(
                                        canSend = canSend,
                                        onSubmit = { text ->
                                            if (canSend) {
                                                showToast("Sent: \"${text.take(42)}\"")
                                                onSend(text)
                                                onModeChange(PodMode.VOICE)
                                            } else {
                                                showToast("Iris is already working on it")
                                            }
                                        },
                                        onChip = { chip ->
                                            if (canSend) {
                                                val prompt = podChipPrompt(chip, lastContext)
                                                showToast("Sent: \"${prompt.take(42)}\"")
                                                onSend(prompt)
                                                onModeChange(PodMode.VOICE)
                                            } else {
                                                showToast("Iris is already working on it")
                                            }
                                        },
                                    )
                                    PodMode.TOOLS -> ToolsPod(onTool = onTool)
                                    PodMode.VISION, PodMode.CAMERA -> CameraPod(
                                        onCapture = { bmp ->
                                            showToast("Photo captured — Iris is looking")
                                            onCameraCapture(bmp)
                                        },
                                        onRequestPermission = onRequestCameraPermission,
                                        onOpenFullVision = onVisionOpen,
                                        showToast = { showToast(it) },
                                    )
                                    PodMode.SCREEN -> ScreenPod(
                                        level = level,
                                        elapsedSec = screenElapsedSec,
                                        annotateOn = annotateOn,
                                        onAnnotateToggle = onAnnotateToggle,
                                        onStopShare = {
                                            showToast("Screen Share Stopped")
                                            onStopShare()
                                        },
                                    )
                                    PodMode.VOICE -> VoicePod(
                                        state = state,
                                        phase = phase,
                                        level = level,
                                        muted = muted,
                                        replyingTo = replyingTo,
                                        replyText = replyText,
                                        thinkingStep = thinkingStep,
                                        onInterrupt = onInterrupt,
                                        onPause = {
                                            onPause()
                                            showToast("Session paused")
                                        },
                                        onResume = {
                                            onResume()
                                            showToast("Listening resumed")
                                        },
                                        onStop = {
                                            PodSfx.play(context, PodSfx.Kind.STOP)
                                            onStopSession()
                                            onModeChange(PodMode.COMPACT)
                                            showToast("Session stopped")
                                        },
                                    )
                                    else -> Spacer(Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                    PodBottomBar(
                        mode = mode,
                        phase = phase,
                        level = level,
                        muted = muted,
                        stateColor = stateColor,
                        onPlus = {
                            onModeChange(
                                if (mode == PodMode.TOOLS) PodMode.COMPACT else PodMode.TOOLS,
                            )
                        },
                        onVideo = {
                            onModeChange(
                                if (mode == PodMode.CAMERA) PodMode.COMPACT else PodMode.CAMERA,
                            )
                        },
                        onLabel = {
                            onModeChange(
                                when {
                                    mode == PodMode.ASK -> PodMode.COMPACT
                                    phase == PodVoicePhase.SPEAKING &&
                                        mode == PodMode.COMPACT -> PodMode.VOICE
                                    else -> PodMode.ASK
                                },
                            )
                        },
                        onMic = {
                            if (mode == PodMode.VOICE) {
                                onModeChange(PodMode.COMPACT)
                            } else {
                                onModeChange(PodMode.VOICE)
                                onMic()
                            }
                        },
                        onClose = { onModeChange(podModeOnClose(mode)) },
                    )
                }
            }
        }
    }
}

/** Drag handle (36x4) + centred status pill (28dp, pulsing dot). */
@Composable
private fun PodHandleAndStatus(
    state: PodLiveState,
    stateColor: Color,
    onDragCollapse: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "statusPulse")
    val pulse by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "statusDotPulse",
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        var dragTotal by remember { mutableStateOf(0f) }
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(18.dp)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { dragTotal = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            dragTotal += dragAmount
                            if (dragTotal > 90f) {
                                dragTotal = 0f
                                onDragCollapse()
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.width(36.dp).height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0x59FFFFFF)),
            )
        }
        Row(
            modifier = Modifier
                .height(28.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(PodBg)
                .border(1.dp, stateColor.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(7.dp).clip(CircleShape)
                    .background(stateColor.copy(alpha = pulse)),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                podStatusText(state).removePrefix("● ").removePrefix("✦ "),
                color = stateColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                maxLines = 1,
            )
        }
    }
}

/** Quote/toast pill above the pod: 36dp dark glass, state border. */
@Composable
private fun PodQuote(text: String, stateColor: Color) {
    AnimatedVisibility(
        visible = text.isNotBlank(),
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(320)),
    ) {
        Row(
            modifier = Modifier
                .padding(bottom = 12.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(PodBg)
                .border(1.dp, stateColor.copy(alpha = 0.65f), RoundedCornerShape(999.dp))
                .padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                tint = stateColor,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text,
                color = PodInk,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Minimized restore orb: 54dp Plasma Core emerald orb, white vector mic. */
@Composable
private fun MinimizedOrb(level: Float, glowIntensity: Float, onTap: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "podOrb")
    val pulse by transition.animateFloat(
        initialValue = 0.75f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "orbPulse",
    )
    Box(
        modifier = Modifier.size(66.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Emerald halo behind the orb, swelling with pulse/level.
        Box(
            modifier = Modifier.size(66.dp).drawBehind {
                val a = (pulse * podGlowStrength(false, level, glowIntensity))
                    .coerceIn(0.1f, 1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(
                            Color(52, 255, 170).copy(alpha = 0.35f * a),
                            Color(16, 185, 129).copy(alpha = 0.22f * a),
                            Color.Transparent,
                        ),
                    ),
                    radius = size.minDimension / 2f,
                )
            },
        )
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF34D399), Color(0xFF10B981), Color(0xFF0B6B4C)),
                    ),
                )
                .border(1.dp, PodRim, CircleShape)
                .clickable { onTap() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Mic,
                contentDescription = "Open Iris bar",
                tint = Color.White,
                modifier = Modifier.size(23.dp),
            )
        }
    }
}

@Composable
private fun PodIconButton(
    icon: ImageVector,
    desc: String,
    active: Boolean,
    activeColor: Color,
    sizeDp: Int = 36,
    iconDp: Int = 19,
    mutedSlash: Boolean = false,
    brush: Brush? = null,
    onTap: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (active) {
            activeColor.copy(alpha = 0.18f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(240, easing = IrisMotion.SpringBounce),
        label = "podIconBg",
    )
    val interaction = remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    Box(
        modifier = Modifier
            .auraPressScale(interaction, pressedScale = 0.88f)
            .size(sizeDp.dp)
            .clip(CircleShape)
            .then(
                if (brush != null) Modifier.background(brush)
                else Modifier.background(bg),
            )
            .clickable(interactionSource = interaction, indication = null) { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = desc,
            tint = if (brush != null) Color.White else PodInk,
            modifier = Modifier.size(iconDp.dp),
        )
        if (mutedSlash) {
            Box(
                modifier = Modifier
                    .width(26.dp)
                    .height(2.5.dp)
                    .rotate(-45f)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(0xFFFF4D4D)),
            )
        }
    }
}

/**
 * Plasma Core bar (preview dito): 58dp, 6dp padding — 44dp emerald
 * mic with white vector icon, title/sub label, 5-bar waveform while
 * listening/speaking, then + · video · X (36dp, mint icons).
 */
@Composable
private fun PodBottomBar(
    mode: PodMode,
    phase: PodVoicePhase,
    level: Float,
    muted: Boolean,
    stateColor: Color,
    onPlus: () -> Unit,
    onVideo: () -> Unit,
    onLabel: () -> Unit,
    onMic: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Mic: 44dp emerald radial (preview #34D399 → #10B981 → #0B8A63).
        PodIconButton(
            if (muted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
            "Live Voice",
            active = true,
            activeColor = stateColor,
            sizeDp = 44,
            iconDp = 21,
            mutedSlash = muted,
            brush = if (muted) {
                Brush.radialGradient(
                    listOf(Color(0xFF6B7A72), Color(0xFF47554F), Color(0xFF2E3A35)),
                )
            } else {
                Brush.radialGradient(
                    listOf(Color(0xFF34D399), Color(0xFF10B981), Color(0xFF0B8A63)),
                )
            },
            onTap = onMic,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(999.dp))
                .clickable { onLabel() }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = podBarLabel(mode, phase, muted),
                color = PodInk,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = podBarSubLabel(mode, phase, muted),
                color = PodInk.copy(alpha = 0.72f),
                fontSize = 10.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Waveform: 5 bars, preview heights, live level swell.
        if (mode == PodMode.VOICE && !muted &&
            phase != PodVoicePhase.THINKING
        ) {
            Row(
                modifier = Modifier.height(22.dp).padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(9f, 17f, 22f, 13f, 18f).forEach { base ->
                    val h = (base * (0.55f + level.coerceIn(0f, 1f) * 0.65f))
                        .coerceIn(4f, 22f)
                    Box(
                        Modifier.width(3.5.dp).height(h.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (phase == PodVoicePhase.SPEAKING) {
                                    Color(0xFF5EEAD4)
                                } else {
                                    Color(52, 255, 170)
                                },
                            ),
                    )
                }
            }
        }
        PodIconButton(
            Icons.Outlined.Add, "Add tools",
            active = mode == PodMode.TOOLS, activeColor = stateColor, onTap = onPlus,
        )
        PodIconButton(
            Icons.Outlined.Videocam, "Camera Vision",
            active = mode == PodMode.CAMERA, activeColor = PodLiveState.CAMERA.color,
            onTap = onVideo,
        )
        PodIconButton(
            Icons.Outlined.Close, "Close",
            active = false, activeColor = stateColor, onTap = onClose,
        )
    }
}

@Composable
private fun AskPod(
    canSend: Boolean,
    onSubmit: (String) -> Unit,
    onChip: (PodChip) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var inputFocused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun submit() {
        val clean = text.trim()
        if (clean.isEmpty()) return
        text = ""
        focusManager.clearFocus()
        onSubmit(clean)
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp),
    ) {
        Text("Ask Iris", color = PodInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PodTile)
                    .border(
                        width = if (inputFocused) 1.2.dp else 1.dp,
                        brush = if (inputFocused) {
                            Brush.horizontalGradient(
                                listOf(
                                    Color(0xE660A5FA),
                                    Color(0x66A855F7),
                                    Color(0x00A855F7),
                                ),
                            )
                        } else {
                            Brush.horizontalGradient(
                                listOf(Color(0x33FFFFFF), Color(0x33FFFFFF)),
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.weight(1f).focusRequester(focus)
                        .onFocusChanged {
                            inputFocused = it.isFocused
                        },
                    textStyle = TextStyle(color = PodInk, fontSize = 15.sp),
                    cursorBrush = SolidColor(PodLiveState.LISTENING.color),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    decorationBox = { inner ->
                        if (text.isEmpty()) {
                            Text("Ask Iris anything...", color = PodInkDim, fontSize = 15.sp)
                        }
                        inner()
                    },
                )
            }
            Spacer(Modifier.width(9.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (text.isBlank()) {
                            PodTile
                        } else {
                            PodLiveState.LISTENING.color
                        },
                    )
                    .clickable { submit() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.ArrowUpward,
                    contentDescription = "Send",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PodChipButton("Design a liquid glass UI") { onChip(PodChip.DESIGN) }
            PodChipButton("Explain plasma shaders") { onChip(PodChip.PLASMA) }
            PodChipButton("Summarize my day") { onChip(PodChip.SUMMARIZE_DAY) }
        }
        if (!canSend) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Iris is working on your last request...",
                color = PodInkDim,
                fontSize = 12.5.sp,
            )
        }
    }
}

@Composable
private fun PodChipButton(label: String, onTap: () -> Unit) {
    val interaction = remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    Text(
        text = label,
        color = PodInk,
        fontSize = 12.sp,
        maxLines = 1,
        modifier = Modifier
            .auraPressScale(interaction, pressedScale = 0.965f)
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(999.dp))
            .clickable(interactionSource = interaction, indication = null) { onTap() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

@Composable
private fun ToolsPod(onTool: (PodTool) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ToolTile(
                Icons.Outlined.PhotoCamera, "Camera Vision",
                PodLiveState.CAMERA.color, Modifier.weight(1f),
            ) { onTool(PodTool.CAMERA) }
            ToolTile(
                Icons.Outlined.ScreenShare, "Screen Share",
                PodLiveState.SCREEN.color, Modifier.weight(1f),
            ) { onTool(PodTool.SCREEN) }
            ToolTile(
                Icons.Outlined.GraphicEq, "Live Voice",
                PodLiveState.LISTENING.color, Modifier.weight(1f),
            ) { onTool(PodTool.LIVE_VOICE) }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ToolTile(
                Icons.Outlined.PhotoLibrary, "Gallery",
                PodLiveState.IDLE.color, Modifier.weight(1f),
            ) { onTool(PodTool.GALLERY) }
            ToolTile(
                Icons.Outlined.FolderOpen, "Files",
                Color(0xFFEAB308), Modifier.weight(1f),
            ) { onTool(PodTool.FILES) }
            ToolTile(
                Icons.Outlined.Psychology, "Deep Think",
                Color(0xFFA855F7), Modifier.weight(1f),
            ) { onTool(PodTool.DEEP_THINK) }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ToolTile(
                Icons.Outlined.Mic, "Voice note",
                PodInkDim, Modifier.weight(1f), small = true,
            ) { onTool(PodTool.VOICE_NOTE) }
            ToolTile(
                Icons.Outlined.Movie, "Video edit",
                PodInkDim, Modifier.weight(1f), small = true,
            ) { onTool(PodTool.VIDEO_EDIT) }
        }
    }
}

@Composable
private fun ToolTile(
    icon: ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    onTap: () -> Unit,
) {
    val interaction = remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    Column(
        modifier = modifier
            .auraPressScale(interaction, pressedScale = 0.965f)
            .height(if (small) 44.dp else 62.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(PodTile)
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = null) { onTap() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = PodInk, fontSize = 11.5.sp, maxLines = 1)
    }
}

/** ~17 waveform bars, centre tallest, real level, colour ramp across bars. */
@Composable
private fun PodWaveform(
    level: Float,
    phase: PodVoicePhase,
    from: Color,
    to: Color,
    mid: Color? = null,
    bars: Int = 17,
    heightDp: Int = 52,
    onTap: (() -> Unit)? = null,
) {
    val transition = rememberInfiniteTransition(label = "podWave")
    val tick by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "waveTick",
    )
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp.dp)
            .then(if (onTap != null) Modifier.clickable { onTap() } else Modifier),
    ) {
        val gap = size.width / bars
        val barW = (gap * 0.46f).coerceAtMost(7f * density)
        for (i in 0 until bars) {
            val frac = podWaveBarFraction(i, bars, level, phase, tick)
            val barH = (size.height * frac).coerceAtLeast(5f)
            val x = gap * i + (gap - barW) / 2f
            val y = (size.height - barH) / 2f
            val t = if (bars <= 1) 0f else i.toFloat() / (bars - 1)
            val color = if (mid == null) {
                lerp(from, to, t)
            } else if (t < 0.5f) {
                lerp(from, mid, t * 2f)
            } else {
                lerp(mid, to, (t - 0.5f) * 2f)
            }
            drawRoundRect(
                brush = Brush.verticalGradient(
                    listOf(lerp(color, Color.White, 0.35f), color),
                ),
                topLeft = Offset(x, y),
                size = Size(barW, barH),
                cornerRadius = CornerRadius(barW / 2f, barW / 2f),
            )
        }
    }
}

@Composable
private fun PodPillButton(
    label: String,
    icon: ImageVector?,
    background: Color,
    borderColor: Color,
    textColor: Color = Color.White,
    onTap: () -> Unit,
) {
    val interaction = remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    Row(
        modifier = Modifier
            .auraPressScale(interaction, pressedScale = 0.965f)
            .height(38.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(background)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .clickable(interactionSource = interaction, indication = null) { onTap() }
            .padding(horizontal = 17.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = textColor, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(label, color = textColor, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun VoicePod(
    state: PodLiveState,
    phase: PodVoicePhase,
    level: Float,
    muted: Boolean,
    replyingTo: String,
    replyText: String,
    thinkingStep: Int,
    onInterrupt: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit,
) {
    when (state) {
        PodLiveState.PAUSE -> PauseFace(onResume = onResume)
        PodLiveState.THINKING -> ThinkingFace(step = thinkingStep)
        PodLiveState.SPEAKING -> SpeakingFace(
            level = level,
            replyText = replyText,
            replyingTo = replyingTo,
            onInterrupt = onInterrupt,
            onPause = onPause,
        )
        else -> ListeningFace(
            level = level,
            phase = phase,
            onPause = onPause,
            onStop = onStop,
        )
    }
}

@Composable
private fun ListeningFace(
    level: Float,
    phase: PodVoicePhase,
    onPause: () -> Unit,
    onStop: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PodWaveform(
            level = level,
            phase = phase,
            from = PodLiveState.LISTENING.color,
            to = PodLiveState.IDLE.color,
            heightDp = 54,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Speak naturally — interrupt anytime.",
            color = PodInkDim, fontSize = 12.5.sp, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PodPillButton(
                "Pause", Icons.Outlined.Pause,
                background = PodTile,
                borderColor = PodLiveState.LISTENING.color.copy(alpha = 0.6f),
                onTap = onPause,
            )
            PodPillButton(
                "Stop", Icons.Outlined.Stop,
                background = PodMaroon,
                borderColor = Color(0xFFEF4444).copy(alpha = 0.7f),
                onTap = onStop,
            )
        }
    }
}

@Composable
private fun ThinkingFace(step: Int) {
    val transition = rememberInfiniteTransition(label = "thinkOrb")
    val pulse by transition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "thinkOrbPulse",
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(64.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier.size((56 * pulse).dp).drawBehind {
                    drawCircle(
                        brush = Brush.radialGradient(
                            listOf(
                                PodLiveState.THINKING.color.copy(alpha = 0.5f),
                                Color(0xFF7C3AED).copy(alpha = 0.25f),
                                Color.Transparent,
                            ),
                        ),
                        radius = size.minDimension / 2f,
                    )
                },
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                Color(0xFFF5D0FE),
                                PodLiveState.THINKING.color,
                                Color(0xFF581C87),
                            ),
                        ),
                    ),
            )
        }
        Spacer(Modifier.height(8.dp))
        val steps = listOf(
            "Analyzing intent", "Synthesizing architecture", "Finalizing answer",
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            steps.forEachIndexed { i, label ->
                val active = i == step.coerceIn(0, 2)
                val done = i < step
                Text(
                    label,
                    color = when {
                        active -> Color.White
                        done -> Color(0xFFF5D0FE)
                        else -> PodInkDim
                    },
                    fontSize = 11.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (active) {
                                PodLiveState.THINKING.color.copy(alpha = 0.35f)
                            } else {
                                PodTile
                            },
                        )
                        .border(
                            1.dp,
                            if (active || done) {
                                PodLiveState.THINKING.color.copy(alpha = 0.8f)
                            } else {
                                Color(0x33FFFFFF)
                            },
                            RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SpeakingFace(
    level: Float,
    replyText: String,
    replyingTo: String,
    onInterrupt: () -> Unit,
    onPause: () -> Unit,
) {
    // Typewriter reply, paced like speech from when speaking started.
    var startedAt by remember { mutableLongStateOf(0L) }
    var nowMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(replyText) {
        startedAt = System.currentTimeMillis()
        nowMs = startedAt
        while (true) {
            delay(90)
            nowMs = System.currentTimeMillis()
            if (podTypewriterText(replyText, nowMs - startedAt).length >= replyText.length) {
                break
            }
        }
    }
    val shown = podTypewriterText(replyText, nowMs - startedAt)
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PodWaveform(
            level = level,
            phase = PodVoicePhase.SPEAKING,
            from = Color(0xFFFACC15),
            mid = Color(0xFFF97316),
            to = Color(0xFFEC4899),
            heightDp = 46,
            onTap = onInterrupt,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = shown.ifBlank {
                if (replyingTo.isNotBlank()) {
                    "Replying to: \"${replyingTo.take(60)}\""
                } else {
                    "Iris is speaking..."
                }
            },
            style = TextStyle(
                brush = Brush.horizontalGradient(
                    listOf(PodInk, PodInk.copy(alpha = 0.85f), Color.Transparent),
                ),
                fontSize = 13.sp,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().height(34.dp),
        )
        Spacer(Modifier.height(7.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PodPillButton(
                "Interrupt", Icons.Outlined.GraphicEq,
                background = PodLiveState.SPEAKING.color,
                borderColor = Color(0xFFFDE68A),
                textColor = Color(0xFF2A1503),
                onTap = onInterrupt,
            )
            PodPillButton(
                "Pause", Icons.Outlined.Pause,
                background = PodTile,
                borderColor = PodLiveState.SPEAKING.color.copy(alpha = 0.6f),
                onTap = onPause,
            )
        }
    }
}

@Composable
private fun PauseFace(onResume: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0x33FFFFFF))
                .border(1.dp, Color(0x66FFFFFF), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.MicOff,
                contentDescription = "Mic muted",
                tint = Color(0xFFE5E7EB),
                modifier = Modifier.size(25.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Session Paused",
                color = PodInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Mic muted • Frosted standby",
                color = PodInkDim, fontSize = 12.5.sp,
            )
        }
        PodPillButton(
            "Resume", Icons.Outlined.PlayArrow,
            background = Color.White,
            borderColor = Color.White,
            textColor = Color(0xFF0B1020),
            onTap = onResume,
        )
    }
}

@Composable
private fun ScreenPod(
    level: Float,
    elapsedSec: Long,
    annotateOn: Boolean,
    onAnnotateToggle: () -> Unit,
    onStopShare: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "recBlink")
    val blink by transition.animateFloat(
        initialValue = 0.15f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 700, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "recDotBlink",
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0B1A12))
                .border(
                    1.dp,
                    PodLiveState.SCREEN.color.copy(alpha = 0.5f),
                    RoundedCornerShape(16.dp),
                )
                .padding(horizontal = 14.dp, vertical = 9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(9.dp).clip(CircleShape)
                        .background(Color(0xFFEF4444).copy(alpha = blink)),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "LIVE REC",
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    podTimerText(elapsedSec),
                    color = PodInk,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            PodWaveform(
                level = level,
                phase = PodVoicePhase.LISTENING,
                from = PodLiveState.SCREEN.color,
                to = Color(0xFF86EFAC),
                bars = 21,
                heightDp = 34,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PodPillButton(
                if (annotateOn) "Annotating…" else "Annotate",
                Icons.Outlined.Draw,
                background = if (annotateOn) {
                    PodLiveState.SCREEN.color.copy(alpha = 0.35f)
                } else {
                    PodTile
                },
                borderColor = PodLiveState.SCREEN.color.copy(alpha = 0.7f),
                onTap = onAnnotateToggle,
            )
            PodPillButton(
                "Stop Share", Icons.Outlined.Stop,
                background = PodMaroon,
                borderColor = Color(0xFFEF4444).copy(alpha = 0.7f),
                onTap = onStopShare,
            )
        }
    }
}

/**
 * Camera Vision pod: REAL Camera2 preview in a thirds-grid viewfinder,
 * tap-to-focus, Flip Camera, gradient Shutter → capture → vision reply.
 * Detection labels only from real ML Kit text recognition on the preview.
 */
@Composable
private fun CameraPod(
    onCapture: (Bitmap) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenFullVision: () -> Unit,
    showToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var permissionTick by remember { mutableIntStateOf(0) }
    val hasPermission = remember(permissionTick) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }
    // Re-check when the pod recomposes after the permission dialog.
    LaunchedEffect(Unit) {
        repeat(20) {
            delay(700)
            permissionTick++
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
            ) {
                return@LaunchedEffect
            }
        }
    }
    if (!hasPermission) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                Icons.Outlined.PhotoCamera,
                contentDescription = null,
                tint = PodLiveState.CAMERA.color,
                modifier = Modifier.size(30.dp),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Camera permission is off, Boss — Iris cannot see yet.",
                color = PodInk, fontSize = 13.5.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PodPillButton(
                    "Allow camera", null,
                    background = PodLiveState.CAMERA.color,
                    borderColor = Color(0xFFFDA4AF),
                    onTap = onRequestPermission,
                )
                PodPillButton(
                    "Open Live Vision", null,
                    background = PodTile,
                    borderColor = PodLiveState.CAMERA.color.copy(alpha = 0.6f),
                    onTap = onOpenFullVision,
                )
            }
        }
        return
    }

    val engine = remember { CameraEngine(context.applicationContext) }
    var front by remember { mutableStateOf(false) }
    var textureRef by remember { mutableStateOf<TextureView?>(null) }
    var cameraError by remember { mutableStateOf("") }
    var detectedText by remember { mutableStateOf("") }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var capturing by remember { mutableStateOf(false) }

    fun startEngine(view: TextureView) {
        cameraError = ""
        engine.start(view, front = front) { err ->
            scope.launch(Dispatchers.Main) { cameraError = err }
        }
    }
    DisposableEffect(Unit) {
        onDispose { engine.close() }
    }
    LaunchedEffect(front) {
        val view = textureRef ?: return@LaunchedEffect
        engine.close()
        delay(120)
        if (view.isAvailable) startEngine(view)
    }
    // Real ML Kit text detection on the live preview, ~every 2.5s.
    LaunchedEffect(Unit) {
        while (true) {
            delay(2500)
            val view = textureRef ?: continue
            if (!engine.isOpen) continue
            val bmp = runCatching { view.getBitmap(360, 270) }.getOrNull() ?: continue
            runCatching {
                val recognizer = com.google.mlkit.vision.text.TextRecognition.getClient(
                    com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS,
                )
                recognizer.process(
                    com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0),
                ).addOnSuccessListener { result ->
                    val first = result.textBlocks.firstOrNull()?.text
                        ?.replace("\n", " ")?.trim().orEmpty()
                    detectedText = if (first.isBlank()) {
                        ""
                    } else {
                        "Text detected: \"${first.take(34)}\""
                    }
                }.addOnCompleteListener { recognizer.close() }
            }
        }
    }
    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            delay(900)
            focusPoint = null
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0A0A12))
                .border(
                    1.dp,
                    PodLiveState.CAMERA.color.copy(alpha = 0.55f),
                    RoundedCornerShape(18.dp),
                )
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        focusPoint = offset
                        engine.focusAt(
                            offset.x / size.width.toFloat(),
                            offset.y / size.height.toFloat(),
                        )
                    }
                },
        ) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        textureRef = this
                        surfaceTextureListener =
                            object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(
                                    surface: android.graphics.SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) {
                                    startEngine(this@apply)
                                }

                                override fun onSurfaceTextureSizeChanged(
                                    surface: android.graphics.SurfaceTexture,
                                    width: Int,
                                    height: Int,
                                ) = Unit

                                override fun onSurfaceTextureDestroyed(
                                    surface: android.graphics.SurfaceTexture,
                                ): Boolean {
                                    engine.close()
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(
                                    surface: android.graphics.SurfaceTexture,
                                ) = Unit
                            }
                        if (isAvailable) startEngine(this)
                    }
                },
                update = { view ->
                    // Mirror the front preview like every selfie camera.
                    view.scaleX = if (front) -1f else 1f
                },
                modifier = Modifier.fillMaxSize(),
            )
            // Thirds grid.
            Canvas(modifier = Modifier.fillMaxSize()) {
                val line = Color.White.copy(alpha = 0.22f)
                for (i in 1..2) {
                    drawLine(
                        line,
                        Offset(size.width * i / 3f, 0f),
                        Offset(size.width * i / 3f, size.height),
                        strokeWidth = 1f,
                    )
                    drawLine(
                        line,
                        Offset(0f, size.height * i / 3f),
                        Offset(size.width, size.height * i / 3f),
                        strokeWidth = 1f,
                    )
                }
            }
            focusPoint?.let { p ->
                Box(
                    modifier = Modifier
                        .offset { IntOffset(p.x.roundToInt() - 26, p.y.roundToInt() - 26) }
                        .size(52.dp)
                        .border(1.6.dp, Color(0xFFFDE68A), RoundedCornerShape(8.dp)),
                )
            }
            if (detectedText.isNotBlank()) {
                Text(
                    detectedText,
                    color = Color.White,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xB3000000))
                        .border(
                            1.dp,
                            PodLiveState.CAMERA.color.copy(alpha = 0.7f),
                            RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
            if (cameraError.isNotBlank()) {
                Text(
                    cameraError,
                    color = Color(0xFFFCA5A5),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 18.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PodPillButton(
                "Flip Camera", Icons.Outlined.FlipCameraAndroid,
                background = PodTile,
                borderColor = PodLiveState.CAMERA.color.copy(alpha = 0.6f),
                onTap = {
                    front = !front
                    PodSfx.play(context, PodSfx.Kind.CLICK)
                    showToast(if (front) "Front camera" else "Back camera")
                },
            )
            // Gradient shutter: capture → Thinking → Speaking vision reply.
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFF43F5E), Color(0xFFEC4899), Color(0xFFF59E0B)),
                        ),
                    )
                    .border(2.dp, Color.White.copy(alpha = 0.85f), CircleShape)
                    .clickable {
                        if (capturing) return@clickable
                        capturing = true
                        PodSfx.play(context, PodSfx.Kind.SHUTTER)
                        engine.capture { bmp ->
                            scope.launch(Dispatchers.Main) {
                                capturing = false
                                if (bmp != null) {
                                    onCapture(bmp)
                                } else {
                                    showToast("Photo nahi aayi — phir try karo")
                                }
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.PhotoCamera,
                    contentDescription = "Shutter",
                    tint = Color.White,
                    modifier = Modifier.size(23.dp),
                )
            }
            PodPillButton(
                "Full Vision", Icons.Outlined.Videocam,
                background = PodTile,
                borderColor = PodLiveState.CAMERA.color.copy(alpha = 0.6f),
                onTap = onOpenFullVision,
            )
        }
    }
}
