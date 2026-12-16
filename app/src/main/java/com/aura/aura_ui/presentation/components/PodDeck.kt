package com.aura.aura_ui.presentation.components

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================================
// IRIS LIVE QUICK STATE DECK + SFX (v31) — original Iris implementation of
// the floating-pod design Gyan approved 2026-12-15 ("ye wala pura dito
// chahiye, koi bhi chis miss na ho"): a dark navy glass card at the top
// with "Iris Live • Ultra Pro Max", a real SFX On/Off pill, and seven
// horizontally scrollable state pills (Idle / Listening / Thinking /
// Speaking / Pause / Screen Share / Camera Vision) in their state
// colours. Tapping a pill switches the pod to that state for real — the
// caller starts the mic, opens camera vision, starts screen vision, or
// pauses the session. No prototype name, logo or code is used.
// ============================================================================

/** The seven live states of the pod, each with its signature colour. */
enum class PodLiveState(val label: String, val color: Color) {
    // v39 Plasma Core state colours (preview STATES): idle emerald
    // #10B981, listening bright swell #34FFAA, thinking amber #F59E0B,
    // speaking teal #2DD4BF. Pause/screen/camera keep distinct hues.
    IDLE("Idle", Color(0xFF10B981)),
    LISTENING("Listening", Color(52, 255, 170)),
    THINKING("Thinking", Color(0xFFF59E0B)),
    SPEAKING("Speaking", Color(0xFF2DD4BF)),
    PAUSE("Pause", Color(0xFFE5E7EB)),
    SCREEN("Screen Share", Color(0xFF22C55E)),
    CAMERA("Camera Vision", Color(0xFFF43F5E)),
}

/**
 * Exact liquid-plasma palette per state (Iris Ultra Motion Reference
 * Kit): three ribbon colours, phase speed and amplitude. Colour/speed/
 * amp morph smoothly between states (lerp), zero particles.
 */
data class PodPlasma(
    val c1: Color,
    val c2: Color,
    val c3: Color,
    val speed: Float,
    val amp: Float,
)

internal fun podPlasma(state: PodLiveState): PodPlasma = when (state) {
    // Exact preview ribbon RGBA (plasma-core-final.html STATES), three
    // layered liquid ribbons, no dots. Speed/amp keep the pod's scale:
    // idle calm, listening bright swell, speaking lively teal.
    PodLiveState.IDLE -> PodPlasma(
        Color(52, 211, 153).copy(alpha = 0.44f),
        Color(16, 185, 129).copy(alpha = 0.38f),
        Color(110, 231, 183).copy(alpha = 0.28f), 0.028f, 5.5f,
    )
    PodLiveState.LISTENING -> PodPlasma(
        Color(52, 255, 170).copy(alpha = 0.58f),
        Color(16, 185, 129).copy(alpha = 0.48f),
        Color(167, 243, 208).copy(alpha = 0.36f), 0.065f, 12f,
    )
    PodLiveState.THINKING -> PodPlasma(
        Color(245, 158, 11).copy(alpha = 0.38f),
        Color(52, 211, 153).copy(alpha = 0.26f),
        Color(252, 211, 77).copy(alpha = 0.22f), 0.055f, 8.5f,
    )
    PodLiveState.SPEAKING -> PodPlasma(
        Color(45, 212, 191).copy(alpha = 0.46f),
        Color(52, 211, 153).copy(alpha = 0.36f),
        Color(153, 246, 228).copy(alpha = 0.28f), 0.072f, 13.5f,
    )
    PodLiveState.PAUSE -> PodPlasma(
        Color(148, 163, 184), Color(203, 213, 225), Color(248, 250, 252), 0.014f, 3f,
    )
    PodLiveState.SCREEN -> PodPlasma(
        Color(16, 185, 129), Color(52, 211, 153), Color(209, 250, 229), 0.048f, 9.5f,
    )
    PodLiveState.CAMERA -> PodPlasma(
        Color(236, 72, 153), Color(34, 211, 238), Color(252, 231, 243), 0.060f, 11f,
    )
}

/** Status-pill text inside the expanded pod, per live state. */
internal fun podStatusText(state: PodLiveState): String = when (state) {
    PodLiveState.IDLE -> "● IRIS LIVE • READY"
    PodLiveState.LISTENING -> "● LISTENING"
    PodLiveState.THINKING -> "✦ THINKING"
    PodLiveState.SPEAKING -> "● SPEAKING"
    PodLiveState.PAUSE -> "● PAUSED"
    PodLiveState.SCREEN -> "● SCREEN SHARE • LIVE"
    PodLiveState.CAMERA -> "● CAMERA VISION • LIVE"
}

/**
 * Which live state the pod is really in, derived only from real session
 * state (mode, voice phase, mute, screen-vision switch). Camera/screen
 * modes win over the voice phase because that face is what is showing.
 */
internal fun podLiveState(
    mode: PodMode,
    phase: PodVoicePhase,
    muted: Boolean,
    screenShareOn: Boolean,
): PodLiveState = when {
    mode == PodMode.CAMERA || mode == PodMode.VISION -> PodLiveState.CAMERA
    mode == PodMode.SCREEN -> PodLiveState.SCREEN
    mode == PodMode.VOICE && muted -> PodLiveState.PAUSE
    mode == PodMode.VOICE && phase == PodVoicePhase.LISTENING ->
        PodLiveState.LISTENING
    mode == PodMode.VOICE && phase == PodVoicePhase.THINKING ->
        PodLiveState.THINKING
    mode == PodMode.VOICE && phase == PodVoicePhase.SPEAKING ->
        PodLiveState.SPEAKING
    screenShareOn && mode == PodMode.COMPACT -> PodLiveState.SCREEN
    else -> PodLiveState.IDLE
}

/** Expanded pod height (dp) per face; compact bar is always 64. */
internal fun podHeightDp(mode: PodMode, state: PodLiveState): Int = when (mode) {
    PodMode.COMPACT, PodMode.MINIMIZED -> 58
    PodMode.ASK -> 270
    PodMode.TOOLS -> 270
    PodMode.SCREEN -> 228
    PodMode.CAMERA -> 348
    PodMode.VISION -> 348
    PodMode.VOICE -> when (state) {
        PodLiveState.LISTENING -> 238
        PodLiveState.THINKING -> 250
        PodLiveState.SPEAKING -> 238
        PodLiveState.PAUSE -> 160
        else -> 238
    }
}

/** Thinking step (0 Analyzing, 1 Synthesizing, 2 Finalizing) from real progress. */
internal fun podThinkingStep(elapsedMs: Long, replyReady: Boolean): Int = when {
    replyReady -> 2
    elapsedMs >= 1500L -> 1
    else -> 0
}

/** Typewriter reveal: characters of [reply] shown after [elapsedMs] of speech. */
internal fun podTypewriterText(reply: String, elapsedMs: Long): String {
    if (reply.isEmpty() || elapsedMs <= 0L) return ""
    // ~14 chars/sec matches a natural speaking pace; never past the end.
    val chars = (elapsedMs / 70L).toInt().coerceIn(0, reply.length)
    return reply.take(chars)
}

/** mm:ss (or hh:mm:ss) for the Screen Share LIVE REC timer. */
internal fun podTimerText(elapsedSec: Long): String {
    val s = elapsedSec.coerceAtLeast(0L)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) {
        "%d:%02d:%02d".format(h, m, sec)
    } else {
        "%02d:%02d".format(m, sec)
    }
}

/**
 * Real soft UI sounds for the pod (click / expand / collapse / state
 * change / shutter), persisted on/off, silent when the phone is muted.
 * ToneGenerator at low volume — subtle, never a loud beep.
 */
object PodSfx {
    const val KEY = "pod_sfx_enabled"

    enum class Kind { CLICK, EXPAND, COLLAPSE, STATE, SHUTTER, STOP }

    fun isEnabled(context: Context): Boolean = runCatching {
        context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
            .getBoolean(KEY, true)
    }.getOrDefault(true)

    fun setEnabled(context: Context, enabled: Boolean) {
        runCatching {
            context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
                .edit().putBoolean(KEY, enabled).apply()
        }
    }

    fun play(context: Context, kind: Kind) {
        if (!isEnabled(context)) return
        runCatching {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            // Respect the phone's mute: silent/vibrate = no pod sounds.
            if (audio != null &&
                audio.ringerMode != AudioManager.RINGER_MODE_NORMAL
            ) {
                return
            }
            val (tone, ms) = when (kind) {
                Kind.CLICK -> ToneGenerator.TONE_PROP_BEEP to 45
                Kind.EXPAND -> ToneGenerator.TONE_PROP_ACK to 70
                Kind.COLLAPSE -> ToneGenerator.TONE_PROP_NACK to 60
                Kind.STATE -> ToneGenerator.TONE_PROP_BEEP2 to 65
                Kind.SHUTTER -> ToneGenerator.TONE_PROP_PROMPT to 90
                Kind.STOP -> ToneGenerator.TONE_PROP_NACK to 80
            }
            val gen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 28)
            gen.startTone(tone, ms)
            // Release shortly after the tone ends; leaking a ToneGenerator
            // per tap would eventually exhaust audio resources.
            android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed({ runCatching { gen.release() } }, ms + 120L)
        }
    }
}

/** Original Iris eye mark: ring + pupil, used in the deck and orb. */
@Composable
fun IrisMark(sizeDp: Int = 22, tint: Color = Color.White) {
    Canvas(modifier = Modifier.size(sizeDp.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            tint, radius = size.minDimension * 0.36f, center = c,
            style = Stroke(width = 2.2f),
        )
        drawCircle(tint, radius = size.minDimension * 0.13f, center = c)
    }
}

/**
 * Quick State Deck: floating dark navy glass card (radius 22), row 1
 * Iris mark + "Iris Live • Ultra Pro Max" + SFX pill, row 2 the seven
 * state pills (32dp, dot + label, active = brighter border + glow).
 */
@Composable
fun IrisStateDeck(
    active: PodLiveState,
    sfxOn: Boolean,
    onSfxToggle: (Boolean) -> Unit,
    onState: (PodLiveState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .irisMaterialize()
            .shadow(
                18.dp, shape,
                ambientColor = Color(0x383B82F6), spotColor = Color(0x383B82F6),
            )
            .clip(shape)
            .background(IrisMotion.Glass)
            .border(1.dp, IrisMotion.GlassBorder, shape)
            .specularTop()
            .neonRim(cornerDp = 22f, alpha = 0.55f)
            .prismSheen(trigger = active)
            .padding(horizontal = 14.dp, vertical = 11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(Color(0xFF7DD3FC), Color(0xFF2F7BFF), Color(0xFF0B1E4B)),
                        ),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                IrisMark(sizeDp = 15)
            }
            Spacer(Modifier.width(9.dp))
            Text(
                "Iris Live • Ultra Pro Max",
                color = Color(0xFFF4F6FF),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            // SFX On/Off (real sounds, persisted): label + rubber toggle.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (sfxOn) "SFX On" else "SFX Off",
                    color = IrisMotion.Ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.width(8.dp))
                AuraSwitch(
                    checked = sfxOn,
                    onCheckedChange = { onSfxToggle(it) },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PodLiveState.entries.forEach { state ->
                StatePill(state = state, active = state == active) { onState(state) }
            }
        }
    }
}

@Composable
private fun StatePill(state: PodLiveState, active: Boolean, onTap: () -> Unit) {
    val interaction = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    val border by animateColorAsState(
        targetValue = if (active) state.color else Color(0x2EFFFFFF),
        animationSpec = tween(300),
        label = "deckPillBorder",
    )
    Row(
        modifier = Modifier
            .auraPressScale(interaction, pressedScale = 0.965f)
            .height(32.dp)
            .then(
                if (active) {
                    Modifier.shadow(
                        10.dp, RoundedCornerShape(999.dp),
                        ambientColor = state.color, spotColor = state.color,
                    )
                } else {
                    Modifier
                },
            )
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (active) state.color.copy(alpha = 0.22f) else Color(0xFF141A2C),
            )
            .border(if (active) 1.5.dp else 1.dp, border, RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interaction,
                indication = null,
            ) { onTap() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(8.dp).clip(CircleShape).background(state.color),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            state.label,
            color = if (active) Color.White else Color(0xFFC7CEDD),
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
