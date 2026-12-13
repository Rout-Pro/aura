package com.aura.aura_ui.presentation.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.data.preferences.EdgeLightPreset
import com.aura.aura_ui.data.preferences.EdgeLightSettings
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

// ============================================================================
// EDGE LIGHT — animated glow border drawn just inside the screen edges,
// inside AURA's own window (Compose Canvas, one draw pass of layered
// rounded-rect strokes with a rotating sweep gradient).
//
// This is NOT the pre-existing white automation glow
// (com.aura.aura_ui.overlay.EdgeGlow), which is a system overlay window shown
// over other apps while the agent works. Edge Light only exists inside the
// app UI, is fully touch-transparent (a Canvas with no pointer input never
// consumes touches, and semantics are cleared so accessibility ignores it),
// and costs nothing when disabled: the composable returns before creating
// any animation. While enabled it is a single Canvas redrawing 5 strokes
// per quantized ~30fps phase step (derivedStateOf — a slow glow needs no
// more, even on 90/120Hz panels); the phase is read inside the draw
// block, so steps invalidate drawing only, not composition/layout. Under
// reduced motion no transition is created and the glow is static.
// ============================================================================

/**
 * Agent activity as Edge Light's auto mode understands it. The host maps the
 * app's real status onto this (see integration notes): AuraStatus.Listening
 * -> LISTENING, Thinking -> THINKING, Speaking -> SPEAKING,
 * Acting/Verifying -> ACTING, Idle -> IDLE.
 */
enum class EdgeLightAgentState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ACTING,
}

private enum class EdgeLightMotion { SWEEP, BREATHE, PULSE, LEVEL }

/** Glow layers as (widthFraction, alphaFraction) of the max glow width. */
private val edgeLightPasses = listOf(
    1.00f to 0.08f,
    0.66f to 0.14f,
    0.40f to 0.26f,
    0.20f to 0.55f,
    0.09f to 0.95f,
)

private data class EdgeLightStyle(
    /** Cyclic palette: the last colour blends back into the first. */
    val palette: List<Color>,
    /** One full animation cycle at speed 1.0. */
    val baseDurationMs: Int,
    val motion: EdgeLightMotion,
    /** Overall alpha multiplier (idle auto mode stays deliberately dim). */
    val alphaFactor: Float = 1f,
)

private fun presetStyle(preset: EdgeLightPreset): EdgeLightStyle = when (preset) {
    EdgeLightPreset.AURORA -> EdgeLightStyle(
        palette = listOf(
            Color(0xFF2EE6A8), Color(0xFF22D3EE), Color(0xFF818CF8),
            Color(0xFFC084FC), Color(0xFFF472B6),
        ),
        baseDurationMs = 9_000,
        motion = EdgeLightMotion.SWEEP,
    )
    EdgeLightPreset.NEON_PULSE -> EdgeLightStyle(
        palette = listOf(Color(0xFFFF2EA6), Color(0xFF00E5FF), Color(0xFF7C4DFF)),
        baseDurationMs = 1_600,
        motion = EdgeLightMotion.PULSE,
    )
    EdgeLightPreset.BREATHING_GLOW -> EdgeLightStyle(
        palette = listOf(Color(0xFFFFFFFF), Color(0xFF93C5FD), Color(0xFFC4B5FD)),
        baseDurationMs = 4_200,
        motion = EdgeLightMotion.BREATHE,
    )
    EdgeLightPreset.RAINBOW_SWEEP -> EdgeLightStyle(
        palette = listOf(
            Color(0xFFFF3B30), Color(0xFFFF9500), Color(0xFFFFCC00),
            Color(0xFF34C759), Color(0xFF00C7BE), Color(0xFF007AFF),
            Color(0xFFAF52DE),
        ),
        baseDurationMs = 5_000,
        motion = EdgeLightMotion.SWEEP,
    )
    EdgeLightPreset.ICE_BLUE -> EdgeLightStyle(
        palette = listOf(
            Color(0xFFE0F7FF), Color(0xFF38BDF8), Color(0xFF2563EB), Color(0xFF67E8F9),
        ),
        baseDurationMs = 8_000,
        motion = EdgeLightMotion.SWEEP,
    )
    EdgeLightPreset.SUNSET -> EdgeLightStyle(
        palette = listOf(
            Color(0xFFFF8A3D), Color(0xFFFF4E7A), Color(0xFFB04DFF),
            Color(0xFFFFC24B),
        ),
        baseDurationMs = 7_000,
        motion = EdgeLightMotion.SWEEP,
    )
    EdgeLightPreset.OCEAN -> EdgeLightStyle(
        palette = listOf(
            Color(0xFF1565D8), Color(0xFF00B4C8), Color(0xFF0E7C86),
            Color(0xFF38E1C6),
        ),
        baseDurationMs = 8_500,
        motion = EdgeLightMotion.SWEEP,
    )
    EdgeLightPreset.MONO_WHITE -> EdgeLightStyle(
        // Two near-identical whites: a one-colour sweep gradient is not
        // legal, and the hair of warmth keeps the breathing visible.
        palette = listOf(Color(0xFFFFFFFF), Color(0xFFE9E9EE)),
        baseDurationMs = 4_200,
        motion = EdgeLightMotion.BREATHE,
    )
    EdgeLightPreset.MUSIC_SYNC -> EdgeLightStyle(
        palette = listOf(
            Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFFF97316), Color(0xFFD946EF),
        ),
        baseDurationMs = 6_000,
        motion = EdgeLightMotion.LEVEL,
    )
}

private fun autoStyle(state: EdgeLightAgentState): EdgeLightStyle = when (state) {
    EdgeLightAgentState.LISTENING -> EdgeLightStyle(
        palette = listOf(Color(0xFF2EE6A8), Color(0xFF22D3EE), Color(0xFF34D399)),
        baseDurationMs = 1_800,
        motion = EdgeLightMotion.BREATHE,
    )
    EdgeLightAgentState.THINKING -> EdgeLightStyle(
        palette = listOf(Color(0xFF818CF8), Color(0xFFC084FC), Color(0xFFF472B6)),
        baseDurationMs = 2_600,
        motion = EdgeLightMotion.SWEEP,
    )
    EdgeLightAgentState.SPEAKING -> EdgeLightStyle(
        palette = listOf(Color(0xFFFBBF24), Color(0xFFFB7185), Color(0xFFF97316)),
        baseDurationMs = 1_300,
        motion = EdgeLightMotion.PULSE,
    )
    EdgeLightAgentState.ACTING -> EdgeLightStyle(
        palette = listOf(Color(0xFF38BDF8), Color(0xFF2563EB), Color(0xFF22D3EE)),
        baseDurationMs = 2_000,
        motion = EdgeLightMotion.SWEEP,
    )
    EdgeLightAgentState.IDLE -> EdgeLightStyle(
        palette = listOf(Color(0xFFFFFFFF), Color(0xFF94A3B8)),
        baseDurationMs = 5_200,
        motion = EdgeLightMotion.BREATHE,
        alphaFactor = 0.32f,
    )
}

/** Palette colours for settings-screen swatches. */
val EdgeLightPreset.swatchColors: List<Color>
    get() = presetStyle(this).palette

/** Representative colour for the auto-mode legend in settings. */
val EdgeLightAgentState.swatchColor: Color
    get() = autoStyle(this).palette.first()

/** Cyclic palette lookup: [t] wraps, last colour blends into the first. */
private fun paletteColorAt(palette: List<Color>, t: Float): Color {
    if (palette.size == 1) return palette[0]
    val wrapped = ((t % 1f) + 1f) % 1f
    val scaled = wrapped * palette.size
    val index = floor(scaled).toInt() % palette.size
    val fraction = scaled - floor(scaled)
    return lerp(palette[index], palette[(index + 1) % palette.size], fraction)
}

/**
 * The Edge Light overlay. Compose it as the LAST child of a full-screen
 * [androidx.compose.foundation.layout.Box] so it draws above the content;
 * it never blocks touches.
 *
 * @param settings current prefs snapshot; when [EdgeLightSettings.enabled]
 *   is false nothing is composed and no animation runs.
 * @param agentState live agent state, only used when
 *   [EdgeLightSettings.autoMode] is on.
 * @param audioLevel microphone level 0f..1f for the Music Sync preset.
 *   This composable never opens the mic itself — the host feeds a real
 *   level if it has one. With no level (0f) Music Sync stays at a dim
 *   resting glow instead of faking a beat.
 * @param cornerRadius radius the glow follows at the corners; ~30.dp hugs
 *   most phone displays, match the container radius for previews.
 */
@Composable
fun EdgeLightOverlay(
    settings: EdgeLightSettings,
    agentState: EdgeLightAgentState = EdgeLightAgentState.IDLE,
    audioLevel: Float = 0f,
    cornerRadius: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    EdgeLightOverlay(
        settings = settings,
        agentState = agentState,
        audioLevel = rememberUpdatedState(audioLevel),
        cornerRadius = cornerRadius,
        modifier = modifier,
    )
}

/**
 * [audioLevel] as [State]: the live level changes many times a second while
 * listening/speaking, and reading it as a plain Float in the app shell
 * recomposed the whole shell (NavHost included) on every update. Passing
 * the State through confines recomposition to this overlay alone.
 */
@Composable
fun EdgeLightOverlay(
    settings: EdgeLightSettings,
    agentState: EdgeLightAgentState = EdgeLightAgentState.IDLE,
    audioLevel: State<Float>,
    cornerRadius: Dp = 30.dp,
    modifier: Modifier = Modifier,
) {
    if (!settings.enabled) return

    // An active agent state ALWAYS wins over the chosen preset: listening
    // must read green, thinking purple-pink, speaking orange — even if the
    // user picked a decorative preset or turned auto mode off. Only the
    // idle glow follows the preset/auto choice. (User report 2026-12-12:
    // white edge while listening.)
    val style = if (settings.autoMode || agentState != EdgeLightAgentState.IDLE) {
        autoStyle(agentState)
    } else {
        presetStyle(settings.preset)
    }
    val durationMs = (style.baseDurationMs / settings.speed.coerceIn(0.25f, 2.5f))
        .toInt()
        .coerceAtLeast(300)
    val reducedMotion = rememberReducedMotion()

    // Smooth the raw mic level so the glow swells instead of jittering.
    // Only the LEVEL (Music Sync) motion reads the level: for every other
    // motion the target stays 0f and [audioLevel] is never read here, so
    // level updates while listening/speaking neither recompose this
    // overlay nor keep a level animation running behind a preset that
    // ignores it.
    val level by animateFloatAsState(
        targetValue = if (style.motion == EdgeLightMotion.LEVEL) {
            audioLevel.value.coerceIn(0f, 1f)
        } else {
            0f
        },
        animationSpec = tween(durationMillis = 90, easing = LinearEasing),
        label = "edgeLightLevel",
    )

    // Restart the cycle cleanly when the look or its tempo changes.
    key(style, durationMs) {
        // Reduced motion: no infinite transition at all — a static phase
        // parks the glow lit (breath ≈ 0.85) and costs no frames. The
        // LEVEL motion still follows the real audio level above.
        // Otherwise the phase is quantized to ~30fps steps via
        // derivedStateOf: the raw clock ticks at refresh rate, but the
        // Canvas below only redraws when the quantized step changes.
        // A slow edge glow loses nothing at 30fps and halves (or better,
        // on 90/120Hz panels) the full-screen redraw cost.
        val phaseState: State<Float> = if (reducedMotion) {
            rememberUpdatedState(0.125f)
        } else {
            val transition = rememberInfiniteTransition(label = "edgeLight")
            val rawPhase = transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = durationMs, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "edgeLightPhase",
            )
            val steps = (durationMs / 33).coerceAtLeast(30)
            remember(steps) {
                derivedStateOf { (rawPhase.value * steps).toInt() / steps.toFloat() }
            }
        }

        // Reused every frame: the 16 palette samples (rotation only) and
        // one stops array per glow pass (alpha differs per pass). The old
        // code allocated 5 arrays and re-interpolated the palette 80 times
        // per frame; now it interpolates 16 times and mutates in place.
        // Brush.sweepGradient copies the stops into the shader at draw
        // time, so mutating the arrays next frame cannot corrupt a frame
        // already recorded.
        val samples = 16
        val sampleColors = remember { Array(samples) { Color.Transparent } }
        val passStops = remember {
            Array(edgeLightPasses.size) {
                Array(samples) { i -> (i.toFloat() / samples) to Color.Transparent }
            }
        }

        Canvas(
            modifier = modifier
                .fillMaxSize()
                .clearAndSetSemantics { },
        ) {
            // Read inside the draw block: per-frame invalidation is draw-only.
            val phase = phaseState.value
            val breath = 0.5f + 0.5f * sin(phase * 2f * Math.PI.toFloat())

            val rotation: Float
            val alphaScale: Float
            val widthScale: Float
            when (style.motion) {
                EdgeLightMotion.SWEEP -> {
                    rotation = phase
                    alphaScale = 0.82f + 0.18f * breath
                    widthScale = 1f
                }
                EdgeLightMotion.BREATHE -> {
                    rotation = phase * 0.15f
                    alphaScale = 0.45f + 0.55f * breath
                    widthScale = 0.8f + 0.35f * breath
                }
                EdgeLightMotion.PULSE -> {
                    val pulse = breath.pow(3)
                    rotation = phase * 0.5f
                    alphaScale = 0.35f + 0.65f * pulse
                    widthScale = 0.85f + 0.45f * pulse
                }
                EdgeLightMotion.LEVEL -> {
                    // Real level only: silence = dim resting glow, no fake beat.
                    rotation = phase * (0.3f + level)
                    alphaScale = 0.10f + 0.90f * level.pow(0.7f)
                    widthScale = 0.55f + 0.90f * level
                }
            }

            val intensity = settings.intensity.coerceIn(0.1f, 1f)
            val intensityAlpha = 0.35f + 0.65f * intensity
            val maxGlowPx = (14.dp + 30.dp * intensity).toPx() * widthScale
            val cornerPx = cornerRadius.toPx()
            val center = Offset(size.width / 2f, size.height / 2f)

            // Layered strokes fake the blur: wide+faint outside, thin+bright
            // core. Pass table is a top-level constant — no per-frame list.
            // 16 sweep samples keep the palette blend smooth (the stops are
            // interpolated by the shader) at ~40% less stop/brush work
            // than the old 28.
            for (i in 0 until samples) {
                val stop = i.toFloat() / samples
                sampleColors[i] = paletteColorAt(style.palette, stop - rotation)
            }
            for ((passIndex, pass) in edgeLightPasses.withIndex()) {
                val (widthFraction, alphaFraction) = pass
                val strokeWidth = (maxGlowPx * widthFraction).coerceAtLeast(1f)
                val inset = strokeWidth / 2f
                val alpha = (alphaFraction * alphaScale * intensityAlpha * style.alphaFactor)
                    .coerceIn(0f, 1f)
                val stops = passStops[passIndex]
                for (i in 0 until samples) {
                    stops[i] = stops[i].first to sampleColors[i].copy(alpha = alpha)
                }
                drawRoundRect(
                    brush = Brush.sweepGradient(colorStops = stops, center = center),
                    topLeft = Offset(inset, inset),
                    size = Size(
                        width = (size.width - inset * 2f).coerceAtLeast(0f),
                        height = (size.height - inset * 2f).coerceAtLeast(0f),
                    ),
                    cornerRadius = CornerRadius(
                        x = (cornerPx - inset).coerceAtLeast(0f),
                        y = (cornerPx - inset).coerceAtLeast(0f),
                    ),
                    style = Stroke(width = strokeWidth),
                )
            }
        }
    }
}
