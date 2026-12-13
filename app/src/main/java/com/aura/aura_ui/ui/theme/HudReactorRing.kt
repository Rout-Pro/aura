package com.aura.aura_ui.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.presentation.components.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// HUD REACTOR RING (Iris v19, Team K) — an original instrument-style ring
// drawn AROUND the Orb when the user picks the HUD Reactor theme. Three
// counter-rotating segmented rings, a tick dial and three orbiting nodes;
// the ring colour follows the voice state (listening stays green, like the
// Edge Light) and the glow swells with the live voice level.
//
// Performance: one Canvas, a few dozen arc/line draws, no images, no blur.
// The clock and level are read in the draw phase, so frames invalidate only
// this Canvas — never recompose the screen. Under the system reduced-motion
// setting the ring is drawn once, perfectly still.
// ============================================================================

/** Ring colour per voice state. Listening green matches the Edge Light rule. */
fun hudRingColor(state: AuraOrbState): Color = when (state) {
    AuraOrbState.IDLE -> Color(0xFF35E0D4)
    AuraOrbState.LISTENING -> Color(0xFF2FD68F)
    AuraOrbState.PROCESSING -> Color(0xFF8B7CFF)
    AuraOrbState.SPEAKING -> Color(0xFF6EC1FF)
    AuraOrbState.ERROR -> Color(0xFFF59E0B)
}

/**
 * Draw the HUD ring in a square of [size]; place the Orb centred on top of
 * it (the Orb should be roughly 62% of [size] so the rings clear it).
 * [level] is the live 0f..1f voice level as [State], read in draw phase.
 */
@Composable
fun HudReactorRing(
    state: AuraOrbState,
    level: State<Float>,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp,
) {
    val reducedMotion = rememberReducedMotion()
    val accent = hudRingColor(state)

    // One slow clock drives every ring; speeds are ratios of it, so the
    // whole instrument stays in mechanical sync. Idle turns slowest.
    val periodMs = when (state) {
        AuraOrbState.IDLE, AuraOrbState.ERROR -> 24000
        AuraOrbState.LISTENING -> 14000
        AuraOrbState.PROCESSING -> 8000
        AuraOrbState.SPEAKING -> 11000
    }
    val clock: Float = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "hudReactor")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = periodMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "hudReactorClock",
        )
        value
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "HUD reactor ring" },
    ) {
        val w = this.size.width
        val centre = Offset(w / 2f, w / 2f)
        val levelNow = level.value.coerceIn(0f, 1f)
        // The glow breathes with the voice; at rest it is a faint halo.
        val glowAlpha = 0.10f + 0.22f * levelNow
        drawCircle(accent.copy(alpha = glowAlpha * 0.5f), w * 0.47f, centre)
        drawCircle(accent.copy(alpha = glowAlpha), w * (0.40f + 0.02f * levelNow), centre)

        // Tick dial: 60 ticks, every fifth longer — the instrument face.
        val tickOuter = w * 0.485f
        for (i in 0 until 60) {
            val angle = (i * 6f + clock * 0.25f) * PI.toFloat() / 180f
            val long = i % 5 == 0
            val tickInner = tickOuter - w * if (long) 0.035f else 0.018f
            drawLine(
                color = accent.copy(alpha = if (long) 0.75f else 0.35f),
                start = Offset(
                    centre.x + cos(angle) * tickInner,
                    centre.y + sin(angle) * tickInner,
                ),
                end = Offset(
                    centre.x + cos(angle) * tickOuter,
                    centre.y + sin(angle) * tickOuter,
                ),
                strokeWidth = w * 0.006f,
                cap = StrokeCap.Round,
            )
        }

        // Outer segmented ring, turning clockwise: 3 long arcs + gaps.
        segmentedRing(
            centre = centre,
            radius = w * 0.435f,
            startAngle = clock,
            segments = 3,
            sweepEach = 84f,
            color = accent.copy(alpha = 0.9f),
            strokeWidth = w * 0.016f,
        )
        // Middle ring counter-rotates faster: 6 short segments.
        segmentedRing(
            centre = centre,
            radius = w * 0.395f,
            startAngle = -clock * 1.6f,
            segments = 6,
            sweepEach = 34f,
            color = accent.copy(alpha = 0.55f),
            strokeWidth = w * 0.010f,
        )
        // Inner hairline ring, slow reverse, nearly closed with one gap that
        // reads as a gauge needle rest position.
        segmentedRing(
            centre = centre,
            radius = w * 0.355f,
            startAngle = -clock * 0.5f - 90f,
            segments = 1,
            sweepEach = 318f,
            color = accent.copy(alpha = 0.8f),
            strokeWidth = w * 0.008f,
        )

        // Three orbiting nodes on the middle ring, swelling with the level.
        for (i in 0..2) {
            val angle = (-clock * 1.6f + i * 120f) * PI.toFloat() / 180f
            val nodeCentre = Offset(
                centre.x + cos(angle) * w * 0.395f,
                centre.y + sin(angle) * w * 0.395f,
            )
            drawCircle(accent.copy(alpha = 0.35f), w * (0.02f + 0.012f * levelNow), nodeCentre)
            drawCircle(Color.White.copy(alpha = 0.95f), w * 0.009f, nodeCentre)
        }

        // Cardinal markers: small diamonds at the four compass points.
        for (i in 0..3) {
            val angle = (i * 90f - 90f) * PI.toFloat() / 180f
            val p = Offset(
                centre.x + cos(angle) * w * 0.435f,
                centre.y + sin(angle) * w * 0.435f,
            )
            val r = w * 0.012f
            val diamond = androidx.compose.ui.graphics.Path().apply {
                moveTo(p.x, p.y - r)
                lineTo(p.x + r, p.y)
                lineTo(p.x, p.y + r)
                lineTo(p.x - r, p.y)
                close()
            }
            drawPath(diamond, accent)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.segmentedRing(
    centre: Offset,
    radius: Float,
    startAngle: Float,
    segments: Int,
    sweepEach: Float,
    color: Color,
    strokeWidth: Float,
) {
    val step = 360f / segments
    for (i in 0 until segments) {
        drawArc(
            color = color,
            startAngle = startAngle + i * step,
            sweepAngle = sweepEach,
            useCenter = false,
            topLeft = Offset(centre.x - radius, centre.y - radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
        )
    }
}
