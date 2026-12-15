package com.aura.aura_ui.presentation.components

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.MicOff
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.delay

// ============================================================================
// IRIS POD (v30) — original Iris implementation of the floating-pod design
// Gyan approved 2026-12-15 ("ye wala chahiye") from a shared prototype:
// compact dark pill (+ · video · "Ask Iris..." · mic · X) with a blue-white
// plasma glow along the bottom edge, springing up into a ~256dp card whose
// content (Ask / Tools / Live Vision / Live Voice) sits above the persistent
// bottom bar. No prototype name, logo or code is used — branding is
// "Ask Iris" / "Iris Live", and every control is wired by the caller to real
// Iris work (brain chat + TTS, camera vision, pickers, voice session).
//
// Performance: glow/waveform/scan-line phases are read only inside draw
// lambdas, so animation invalidates the draw phase alone — no recomposition
// per frame, no per-frame allocations beyond small paths, amplitude follows
// the REAL voice level. Voice Intensity (Settings) scales the glow.
// ============================================================================

/** Which face the pod is showing. */
enum class PodMode { COMPACT, ASK, TOOLS, VISION, VOICE, MINIMIZED }

/** Live-voice sub-state, always derived from real session state by callers. */
enum class PodVoicePhase { LISTENING, THINKING, SPEAKING }

/** Tools-pod tiles. */
enum class PodTool { CAMERA, GALLERY, FILES, SCREEN, VOICE_NOTE, VIDEO_EDIT }

/** Ask-pod chips. */
enum class PodChip { EXPLAIN, SUMMARIZE, VOICE_MODE, BRAINSTORM }

internal fun podIsExpanded(mode: PodMode): Boolean =
    mode == PodMode.ASK || mode == PodMode.TOOLS ||
        mode == PodMode.VISION || mode == PodMode.VOICE

/** X behaviour: expanded → compact, compact → minimized orb. */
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
        PodMode.VISION -> "Live Vision"
        PodMode.VOICE -> when {
            muted -> "Voice paused"
            phase == PodVoicePhase.LISTENING -> "Live Voice"
            phase == PodVoicePhase.THINKING -> "Iris is thinking"
            else -> "Iris is speaking"
        }
        else -> "Ask Iris..."
    }

/** Heading inside the Live Voice pod. */
internal fun podVoiceHeading(phase: PodVoicePhase, muted: Boolean): String = when {
    muted -> "Voice paused"
    phase == PodVoicePhase.LISTENING -> "Iris is listening"
    phase == PodVoicePhase.THINKING -> "Iris is thinking"
    else -> "Iris is speaking"
}

/** Subtext inside the Live Voice pod. [replyingTo] is the real user text. */
internal fun podVoiceSubtext(phase: PodVoicePhase, muted: Boolean, replyingTo: String): String =
    when {
        muted -> "Tap the mic to resume listening."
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

/** Pod colours (deep, bright) per mode/phase — blue-white plasma family. */
internal fun podColors(mode: PodMode, phase: PodVoicePhase): Pair<Color, Color> = when {
    mode == PodMode.VOICE && phase == PodVoicePhase.THINKING ->
        Color(0xFF8B5CF6) to Color(0xFFFF6BD5)
    mode == PodMode.VOICE && phase == PodVoicePhase.SPEAKING ->
        Color(0xFF0EA5E9) to Color(0xFF67E8F9)
    else -> Color(0xFF2563EB) to Color(0xFFDBEAFE)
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

private val PodBg = Color(0xF20A0E1C)
private val PodBorder = Color(0x3DFFFFFF)
private val PodInk = Color(0xFFF4F6FF)
private val PodInkDim = Color(0xFF9AA3B8)
private val PodBlue = Color(0xFF2E7CF6)
private val PodTile = Color(0xFF161C2E)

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
) {
    var toast by remember { mutableStateOf("") }
    var toastNonce by remember { mutableStateOf(0) }
    fun showToast(text: String) {
        toast = text
        toastNonce++
    }
    LaunchedEffect(toastNonce) {
        if (toast.isNotBlank()) {
            delay(2600)
            toast = ""
        }
    }
    LaunchedEffect(externalToastNonce) {
        if (externalToastNonce > 0 && externalToast.isNotBlank()) showToast(externalToast)
    }

    if (mode == PodMode.MINIMIZED) {
        Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            PodToast(toast)
            MinimizedOrb(level = level, glowIntensity = glowIntensity) {
                onModeChange(PodMode.COMPACT)
            }
        }
        return
    }

    val expanded = podIsExpanded(mode)
    val height by animateDpAsState(
        targetValue = if (expanded) 256.dp else 64.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "podHeight",
    )
    val shape = RoundedCornerShape(if (expanded) 24.dp else 999.dp)
    val (deep, bright) = podColors(mode, phase)
    val transition = rememberInfiniteTransition(label = "podPlasma")
    val plasmaPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "plasmaPhase",
    )

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PodToast(toast)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(shape)
                .background(PodBg)
                .border(1.dp, PodBorder, shape)
                .drawBehind {
                    // Plasma glow along the bottom edge; aurora pooling in
                    // the bottom half while speaking. Draw-phase only.
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@drawBehind
                    val strength = podGlowStrength(expanded, level, glowIntensity)
                    val speaking = mode == PodMode.VOICE && phase == PodVoicePhase.SPEAKING
                    val amp = h * (if (speaking) 0.34f else 0.16f) *
                        (0.55f + 0.45f * strength.coerceAtMost(1.2f))
                    val baseY = h - amp * 0.5f
                    val steps = 48
                    fun waveY(t: Float): Float {
                        val pool = sin(t * PI).toFloat().coerceAtLeast(0f)
                        val wave = sin(t * 2f * PI.toFloat() * 1.4f - plasmaPhase) * 0.62f +
                            sin(t * 2f * PI.toFloat() * 2.7f - plasmaPhase * 1.7f) * 0.38f
                        return baseY - amp * pool * (0.55f + 0.45f * wave)
                    }
                    val body = Path()
                    body.moveTo(0f, h)
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        body.lineTo(w * t, waveY(t))
                    }
                    body.lineTo(w, h)
                    body.close()
                    val a = strength.coerceAtMost(1f)
                    drawPath(
                        body,
                        Brush.verticalGradient(
                            colors = listOf(
                                bright.copy(alpha = 0.04f * a),
                                deep.copy(alpha = 0.5f * a),
                                bright.copy(alpha = 0.95f * a),
                            ),
                            startY = baseY - amp,
                            endY = h,
                        ),
                    )
                    val crest = Path()
                    for (i in 0..steps) {
                        val t = i.toFloat() / steps
                        if (i == 0) crest.moveTo(w * t, waveY(t)) else crest.lineTo(w * t, waveY(t))
                    }
                    drawPath(
                        crest,
                        color = bright.copy(alpha = 0.9f * a),
                        style = Stroke(width = 2.4f),
                    )
                    // Soft halo spilling just inside the bottom edge.
                    drawLine(
                        brush = Brush.horizontalGradient(
                            listOf(
                                Color.Transparent,
                                bright.copy(alpha = 0.4f * a),
                                Color.Transparent,
                            ),
                        ),
                        start = Offset(w * 0.1f, h - 2f),
                        end = Offset(w * 0.9f, h - 2f),
                        strokeWidth = 7f,
                    )
                    if (speaking) {
                        // Aurora pool: a wide soft ellipse in the bottom half.
                        drawOval(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    bright.copy(alpha = 0.20f * a),
                                    Color.Transparent,
                                ),
                                center = Offset(w / 2f, h * 0.92f),
                                radius = w * 0.55f,
                            ),
                            topLeft = Offset(w * 0.05f, h * 0.42f),
                            size = Size(w * 0.9f, h * 0.62f),
                        )
                    }
                },
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (expanded) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Crossfade(targetState = mode, label = "podContent") { m ->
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
                                        if (chip == PodChip.VOICE_MODE) {
                                            onModeChange(PodMode.VOICE)
                                            onMic()
                                        } else if (canSend) {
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
                                PodMode.VISION -> VisionPod(onOpen = onVisionOpen)
                                PodMode.VOICE -> VoicePod(
                                    phase = phase,
                                    level = level,
                                    muted = muted,
                                    replyingTo = replyingTo,
                                    onInterrupt = onInterrupt,
                                    onToggleMute = {
                                        onToggleMute()
                                        showToast(
                                            if (muted) "Listening resumed" else "Voice paused",
                                        )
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
                    muted = muted,
                    onPlus = {
                        onModeChange(if (mode == PodMode.TOOLS) PodMode.COMPACT else PodMode.TOOLS)
                    },
                    onVideo = {
                        onModeChange(if (mode == PodMode.VISION) PodMode.COMPACT else PodMode.VISION)
                    },
                    onLabel = {
                        onModeChange(
                            when {
                                mode == PodMode.ASK -> PodMode.COMPACT
                                phase == PodVoicePhase.SPEAKING && mode == PodMode.COMPACT ->
                                    PodMode.VOICE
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

/** Small dark toast pill with a blue check, just above the pod. */
@Composable
private fun PodToast(text: String) {
    AnimatedVisibility(
        visible = text.isNotBlank(),
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(320)),
    ) {
        Row(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xE6141A2A))
                .border(1.dp, PodBorder, RoundedCornerShape(999.dp))
                .padding(horizontal = 14.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = null,
                tint = PodBlue,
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

/** Minimized glowing blue orb with the Iris eye mark; tap reopens the bar. */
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
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    listOf(Color(0xFF7DD3FC), PodBlue, Color(0xFF0B1E4B)),
                ),
            )
            .border(1.dp, Color(0x66FFFFFF), CircleShape)
            .drawBehind {
                val a = (pulse * podGlowStrength(false, level, glowIntensity))
                    .coerceIn(0.1f, 1f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFDBEAFE).copy(alpha = 0.55f * a), Color.Transparent),
                    ),
                    radius = size.minDimension * 0.52f,
                )
            }
            .clickable { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        // Original Iris eye mark: ring + pupil.
        Canvas(modifier = Modifier.size(26.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(Color.White, radius = size.minDimension * 0.36f, center = c,
                style = Stroke(width = 2.4f))
            drawCircle(Color.White, radius = size.minDimension * 0.13f, center = c)
        }
    }
}

@Composable
private fun PodIconButton(
    icon: ImageVector,
    desc: String,
    active: Boolean,
    mutedSlash: Boolean = false,
    onTap: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (active) PodBlue else Color.Transparent,
        animationSpec = tween(200),
        label = "podIconBg",
    )
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable { onTap() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = desc, tint = PodInk, modifier = Modifier.size(21.dp))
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

@Composable
private fun PodBottomBar(
    mode: PodMode,
    phase: PodVoicePhase,
    muted: Boolean,
    onPlus: () -> Unit,
    onVideo: () -> Unit,
    onLabel: () -> Unit,
    onMic: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PodIconButton(Icons.Outlined.Add, "Add tools", active = mode == PodMode.TOOLS, onTap = onPlus)
        PodIconButton(
            Icons.Outlined.Videocam,
            "Live Vision",
            active = mode == PodMode.VISION,
            onTap = onVideo,
        )
        Text(
            text = podBarLabel(mode, phase, muted),
            color = if (mode == PodMode.COMPACT) PodInkDim else PodInk,
            fontSize = 15.sp,
            fontWeight = if (mode == PodMode.COMPACT) FontWeight.Normal else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(999.dp))
                .clickable { onLabel() }
                .padding(horizontal = 6.dp, vertical = 12.dp),
        )
        PodIconButton(
            if (muted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
            "Live Voice",
            active = mode == PodMode.VOICE,
            mutedSlash = muted,
            onTap = onMic,
        )
        PodIconButton(Icons.Outlined.Close, "Close", active = false, onTap = onClose)
    }
}

@Composable
private fun AskPod(
    canSend: Boolean,
    onSubmit: (String) -> Unit,
    onChip: (PodChip) -> Unit,
) {
    var text by remember { mutableStateOf("") }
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
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text("Ask Iris", color = PodInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFF141A2C))
                .border(1.dp, PodBorder, RoundedCornerShape(999.dp))
                .padding(start = 16.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.weight(1f).focusRequester(focus),
                textStyle = TextStyle(color = PodInk, fontSize = 15.sp),
                cursorBrush = SolidColor(PodBlue),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                decorationBox = { inner ->
                    if (text.isEmpty()) {
                        Text("Type anything...", color = PodInkDim, fontSize = 15.sp)
                    }
                    inner()
                },
            )
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (text.isBlank()) Color(0xFF24304D) else PodBlue)
                    .clickable { submit() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.ArrowUpward,
                    contentDescription = "Send",
                    tint = Color.White,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PodChipButton("Explain this") { onChip(PodChip.EXPLAIN) }
            PodChipButton("Summarize") { onChip(PodChip.SUMMARIZE) }
            PodChipButton("Voice mode") { onChip(PodChip.VOICE_MODE) }
            PodChipButton("Brainstorm") { onChip(PodChip.BRAINSTORM) }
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
    Text(
        text = label,
        color = PodInk,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0xFF1A2138))
            .border(1.dp, PodBorder, RoundedCornerShape(999.dp))
            .clickable { onTap() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun ToolsPod(onTool: (PodTool) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ToolTile(Icons.Outlined.PhotoCamera, "Camera", Modifier.weight(1f)) {
                onTool(PodTool.CAMERA)
            }
            ToolTile(Icons.Outlined.PhotoLibrary, "Gallery", Modifier.weight(1f)) {
                onTool(PodTool.GALLERY)
            }
            ToolTile(Icons.Outlined.FolderOpen, "Files", Modifier.weight(1f)) {
                onTool(PodTool.FILES)
            }
            ToolTile(Icons.Outlined.ScreenShare, "Screen", Modifier.weight(1f)) {
                onTool(PodTool.SCREEN)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ToolTile(Icons.Outlined.Mic, "Voice note", Modifier.weight(1f), small = true) {
                onTool(PodTool.VOICE_NOTE)
            }
            ToolTile(Icons.Outlined.Movie, "Video edit", Modifier.weight(1f), small = true) {
                onTool(PodTool.VIDEO_EDIT)
            }
        }
    }
}

@Composable
private fun ToolTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    small: Boolean = false,
    onTap: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(if (small) 52.dp else 84.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(PodTile)
            .border(1.dp, PodBorder, RoundedCornerShape(18.dp))
            .clickable { onTap() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, contentDescription = label, tint = PodInk, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(5.dp))
        Text(label, color = PodInk, fontSize = 12.5.sp, maxLines = 1)
    }
}

@Composable
private fun VisionPod(onOpen: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "visionScan")
    val scan by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "scanLine",
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(8.dp).clip(CircleShape).background(Color(0xFFFF4D4D)),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                "LIVE VISION",
                color = PodInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .size(86.dp)
                .clickable { onOpen() },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val inset = 4f
                // Dashed focus square.
                drawRoundRect(
                    color = Color(0xFF7DD3FC),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2, size.height - inset * 2),
                    cornerRadius = CornerRadius(14f, 14f),
                    style = Stroke(
                        width = 2.2f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)),
                    ),
                )
                // Crosshair.
                val c = Offset(size.width / 2f, size.height / 2f)
                drawLine(Color(0xAA7DD3FC), Offset(c.x - 14f, c.y), Offset(c.x + 14f, c.y), 2f)
                drawLine(Color(0xAA7DD3FC), Offset(c.x, c.y - 14f), Offset(c.x, c.y + 14f), 2f)
                // Scan line travelling through the square.
                val y = inset + scan * (size.height - inset * 2)
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(Color.Transparent, Color(0xFF67E8F9), Color.Transparent),
                    ),
                    start = Offset(inset + 6f, y),
                    end = Offset(size.width - inset - 6f, y),
                    strokeWidth = 3f,
                )
            }
            Icon(
                Icons.Outlined.Videocam,
                contentDescription = "Open Live Vision",
                tint = PodInk,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Point camera at anything — Iris will describe it live.",
            color = PodInkDim,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Open Live Vision",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(PodBlue)
                .clickable { onOpen() }
                .padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}

@Composable
private fun VoicePod(
    phase: PodVoicePhase,
    level: Float,
    muted: Boolean,
    replyingTo: String,
    onInterrupt: () -> Unit,
    onToggleMute: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "podWave")
    val tick by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "waveTick",
    )
    val (deep, bright) = podColors(PodMode.VOICE, phase)
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(8.dp).clip(CircleShape)
                    .background(if (muted) Color(0xFFFF4D4D) else bright),
            )
            Spacer(Modifier.width(7.dp))
            Text(
                podVoiceHeading(phase, muted),
                color = PodInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            podVoiceSubtext(phase, muted, replyingTo),
            color = PodInkDim,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        // Waveform: ~25 thin rounded bars dancing with the real level.
        // Tapping it while speaking interrupts (barge-in).
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(vertical = 6.dp)
                .clickable { if (phase == PodVoicePhase.SPEAKING) onInterrupt() },
        ) {
            val bars = 25
            val gap = size.width / bars
            val barW = gap * 0.42f
            for (i in 0 until bars) {
                val frac = podWaveBarFraction(i, bars, if (muted) 0f else level, phase, tick)
                val barH = (size.height * frac).coerceAtLeast(5f)
                val x = gap * i + (gap - barW) / 2f
                val y = (size.height - barH) / 2f
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(bright, deep)),
                    topLeft = Offset(x, y),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Sub-state pills (auto from real state; display only).
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xFF141A2C))
                    .border(1.dp, PodBorder, RoundedCornerShape(999.dp))
                    .padding(3.dp),
            ) {
                PhasePill("Listening", phase == PodVoicePhase.LISTENING && !muted)
                PhasePill("Thinking", phase == PodVoicePhase.THINKING)
                PhasePill("Speaking", phase == PodVoicePhase.SPEAKING)
            }
            // Mute / resume (real session mute).
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(if (muted) Color(0xFF4D1420) else Color(0xFF1A2138))
                    .border(1.dp, PodBorder, CircleShape)
                    .clickable { onToggleMute() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (muted) Icons.Outlined.MicOff else Icons.Outlined.Mic,
                    contentDescription = if (muted) "Resume listening" else "Pause voice",
                    tint = if (muted) Color(0xFFFF6B6B) else PodInk,
                    modifier = Modifier.size(17.dp),
                )
            }
            if (phase == PodVoicePhase.SPEAKING) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(PodBlue)
                        .clickable { onInterrupt() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Stop,
                        contentDescription = "Stop speaking",
                        tint = Color.White,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun PhasePill(label: String, active: Boolean) {
    Text(
        text = label,
        color = if (active) Color.White else PodInkDim,
        fontSize = 11.5.sp,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) PodBlue else Color.Transparent)
            .padding(horizontal = 11.dp, vertical = 5.dp),
    )
}
