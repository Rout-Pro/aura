package com.aura.aura_ui.presentation.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

// ============================================================================
// FLOW BAR (v29) — Iris's flowing-glow pill, inspired by the reference
// video Gyan sent (a dark pill with luminous light flowing along its
// bottom inner edge), drawn originally in Canvas. One shared component
// for the Chat Hub message bar; the overlay Floating Bar mirrors the
// same wave in its own custom View (overlay windows cannot host Compose
// without lifecycle owners).
//
// Performance: the travelling phase is read only inside drawBehind, so
// animation invalidates the draw phase alone — no recomposition, no
// per-frame allocations (paths are rebuilt from primitive math into a
// reused Path), and amplitude follows the REAL voice level published by
// VoiceStatusRegistry (mic while listening, playback while speaking).
// ============================================================================

/** What Iris is doing, as the flow light shows it. */
enum class FlowBarState { IDLE, LISTENING, THINKING, SPEAKING, ACTING }

/** Pure state → colours, split out for unit tests. */
internal fun flowColors(state: FlowBarState): Pair<Color, Color> = when (state) {
    // Idle / speaking: the reference's blue → cyan flow.
    FlowBarState.IDLE -> Color(0xFF10B981) to Color(0xFF34D399)
    FlowBarState.SPEAKING -> Color(0xFF2DD4BF) to Color(0xFF99F6E4)
    // Listening: green-cyan, matching Iris's listening green.
    FlowBarState.LISTENING -> Color(52, 255, 170) to Color(0xFF10B981)
    // Thinking: violet → pink.
    FlowBarState.THINKING -> Color(0xFFF59E0B) to Color(0xFFFCD34D)
    // Acting on the phone: deeper blue.
    FlowBarState.ACTING -> Color(0xFF34D399) to Color(0xFF10B981)
}

/**
 * Wave amplitude in px for a bar of [heightPx]: a gentle idle flow that
 * grows with the real voice [level] (0..1). Pure and unit-tested.
 */
internal fun flowAmplitudePx(state: FlowBarState, level: Float, heightPx: Float): Float {
    // Ditto to the approved preview: a thin luminous wave hugging the
    // bottom inner edge, swelling only with real voice level.
    val base = when (state) {
        FlowBarState.IDLE -> 0.07f
        FlowBarState.THINKING -> 0.10f
        FlowBarState.ACTING -> 0.11f
        FlowBarState.LISTENING, FlowBarState.SPEAKING -> 0.11f
    }
    val voice = level.coerceIn(0f, 1f) * 0.26f
    return heightPx * (base + voice).coerceAtMost(0.42f)
}

/** Brightness of the crest line: calm at idle, alive with voice. */
internal fun flowBrightness(state: FlowBarState, level: Float): Float {
    val base = if (state == FlowBarState.IDLE) 0.55f else 0.8f
    return (base + level.coerceIn(0f, 1f) * 0.45f).coerceAtMost(1f)
}

/** Caption shows only when there is real text to show. */
internal fun flowCaptionVisible(caption: String): Boolean = caption.isNotBlank()

/**
 * The pill itself: frosted dark glass with the flowing light along the
 * bottom inner edge and a soft reflection of the glow beneath it.
 * [expanded] rounds the corners less (input-card shape) — size animation
 * is the caller's (animateContentSize with a spring).
 */
@Composable
fun FlowingGlowPill(
    state: FlowBarState,
    level: Float,
    expanded: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(if (expanded) 30.dp else 999.dp)
    val transition = rememberInfiniteTransition(label = "flowBar")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "flowPhase",
    )
    val (deep, bright) = flowColors(state)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0xE612141E))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0x1FFFFFFF), Color(0x05FFFFFF), Color(0x00000000)),
                ),
            )
            .border(1.dp, Color(0x2EFFFFFF), shape)
            .drawBehind {
                // Phase + level read in draw phase only.
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@drawBehind
                val amp = flowAmplitudePx(state, level, h)
                val brightAlpha = flowBrightness(state, level)
                val baseY = h - amp * 0.55f
                val path = Path()
                // Filled wave body: two travelling sine layers summed,
                // brightest near the centre like light pooling.
                val steps = 48
                path.moveTo(0f, h)
                for (i in 0..steps) {
                    val x = w * i / steps
                    val t = i.toFloat() / steps
                    val pool = sin(t * PI).toFloat().coerceAtLeast(0f)
                    val wave = sin(t * 2f * PI.toFloat() * 1.35f - phase) * 0.62f +
                        sin(t * 2f * PI.toFloat() * 2.6f - phase * 1.7f) * 0.38f
                    val y = baseY - amp * pool * (0.55f + 0.45f * wave)
                    path.lineTo(x, y)
                }
                path.lineTo(w, h)
                path.close()
                drawPath(
                    path,
                    Brush.verticalGradient(
                        colors = listOf(
                            bright.copy(alpha = 0.05f * brightAlpha),
                            deep.copy(alpha = 0.55f * brightAlpha),
                            bright.copy(alpha = 0.95f * brightAlpha),
                        ),
                        startY = baseY - amp,
                        endY = h,
                    ),
                )
                // Bright crest line riding the wave.
                val crest = Path()
                for (i in 0..steps) {
                    val x = w * i / steps
                    val t = i.toFloat() / steps
                    val pool = sin(t * PI).toFloat().coerceAtLeast(0f)
                    val wave = sin(t * 2f * PI.toFloat() * 1.35f - phase) * 0.62f +
                        sin(t * 2f * PI.toFloat() * 2.6f - phase * 1.7f) * 0.38f
                    val y = baseY - amp * pool * (0.55f + 0.45f * wave)
                    if (i == 0) crest.moveTo(x, y) else crest.lineTo(x, y)
                }
                drawPath(
                    crest,
                    color = bright.copy(alpha = 0.85f * brightAlpha),
                    style = Stroke(width = 2.2f),
                )
                // Soft reflection of the glow just below the pill edge.
                drawLine(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color.Transparent,
                            bright.copy(alpha = 0.35f * brightAlpha),
                            Color.Transparent,
                        ),
                    ),
                    start = Offset(w * 0.12f, h - 1f),
                    end = Offset(w * 0.88f, h - 1f),
                    strokeWidth = 5f,
                )
            },
    ) {
        content()
    }
}

/**
 * Live transcript caption above the bar — soft yellow italic, as in the
 * reference. Renders nothing when there is no real caption text.
 */
@Composable
fun FlowCaption(caption: String, modifier: Modifier = Modifier) {
    if (!flowCaptionVisible(caption)) return
    Text(
        text = caption,
        color = Color(0xFFF5E37A),
        fontSize = 14.sp,
        fontStyle = FontStyle.Italic,
        modifier = modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 4.dp),
        maxLines = 2,
    )
}
