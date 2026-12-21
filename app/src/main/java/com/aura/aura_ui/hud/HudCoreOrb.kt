package com.aura.aura_ui.hud

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.presentation.components.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// HUD CORE ORB (Iris v36) — original command-core Orb theme.
// A glowing orange core inside counter-rotating blue / orange dashed
// instrument rings, a fine tick dial and a soft grid-floor glow beneath.
// Drawn entirely with Canvas (no images, no copied artwork or branding).
// State language matches the rest of Iris: listening green, thinking
// faster rings, speaking core pulses with the live voice level.
// One Canvas; clock + level are read in the draw phase so frames never
// recompose the screen. Reduced motion draws it perfectly still.
// ============================================================================

private val CoreOrange = Color(0xFFFF7A1A)
private val CoreAmber = Color(0xFFFFB340)
private val RingBlue = Color(0xFF3FA9F5)
private val RingCyan = Color(0xFF35E0D4)
private val ListeningGreen = Color(0xFF2FD68F)
private val ThinkingViolet = Color(0xFF8B7CFF)
private val ErrorAmber = Color(0xFFF59E0B)

/** Accent ring colour per voice state (listening green, app-wide rule). */
fun hudCoreAccent(state: AuraOrbState): Color = when (state) {
    AuraOrbState.IDLE -> RingBlue
    AuraOrbState.LISTENING -> ListeningGreen
    AuraOrbState.PROCESSING -> ThinkingViolet
    AuraOrbState.SPEAKING -> CoreAmber
    AuraOrbState.ERROR -> ErrorAmber
}

/**
 * The HUD Core Orb itself — same sole voice control as every Orb theme.
 * [level] is the live 0f..1f voice level as [State], read in draw phase.
 */
@Composable
fun HudCoreOrb(
    state: AuraOrbState,
    level: State<Float>,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 152.dp,
) {
    val reducedMotion = rememberReducedMotion()
    val accent = hudCoreAccent(state)
    val periodMs = when (state) {
        AuraOrbState.IDLE, AuraOrbState.ERROR -> 26000
        AuraOrbState.LISTENING -> 15000
        AuraOrbState.PROCESSING -> 8000
        AuraOrbState.SPEAKING -> 12000
    }
    val clock: Float = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "hudCore")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = periodMs, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "hudCoreClock",
        )
        value
    }
    val interaction = remember { MutableInteractionSource() }

    Canvas(
        modifier = modifier
            .size(size)
            .clickable(interactionSource = interaction, indication = null) { onTap() }
            .semantics {
                contentDescription = "Sora HUD Core orb — tap to talk"
                role = Role.Button
            },
    ) {
        val w = this.size.width
        val centre = Offset(w / 2f, w / 2f)
        val levelNow = level.value.coerceIn(0f, 1f)
        val pulse = when (state) {
            AuraOrbState.SPEAKING, AuraOrbState.LISTENING -> levelNow
            AuraOrbState.PROCESSING -> 0.35f
            else -> 0.12f
        }

        // Grid floor glow: concentric ellipse arcs + radial spokes under the
        // core, fading out — the "command floor" the Orb hovers over.
        val floorCentre = Offset(centre.x, centre.y + w * 0.34f)
        for (i in 1..4) {
            val rx = w * 0.11f * i
            val ry = rx * 0.30f
            drawArc(
                color = RingBlue.copy(alpha = 0.20f - i * 0.035f),
                startAngle = 0f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = Offset(floorCentre.x - rx, floorCentre.y - ry),
                size = Size(rx * 2, ry * 2),
                style = Stroke(width = w * 0.004f),
            )
        }
        for (i in 0..8) {
            val angle = (i * 22.5f) * PI.toFloat() / 180f
            drawLine(
                color = RingBlue.copy(alpha = 0.10f),
                start = floorCentre,
                end = Offset(
                    floorCentre.x + cos(angle) * w * 0.44f,
                    floorCentre.y + sin(angle) * w * 0.44f * 0.30f,
                ),
                strokeWidth = w * 0.003f,
            )
        }

        // Dark instrument disc + soft outer glow.
        drawCircle(accent.copy(alpha = 0.08f + 0.10f * pulse), w * 0.475f, centre)
        drawCircle(Color(0xFF0A0F1E).copy(alpha = 0.92f), w * 0.44f, centre)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    CoreOrange.copy(alpha = 0.20f + 0.18f * pulse),
                    Color.Transparent,
                ),
                center = centre,
                radius = w * 0.40f,
            ),
            radius = w * 0.40f,
            center = centre,
        )

        // Tick dial: 72 fine ticks, every sixth longer.
        val tickOuter = w * 0.435f
        for (i in 0 until 72) {
            val angle = (i * 5f + clock * 0.15f) * PI.toFloat() / 180f
            val long = i % 6 == 0
            val tickInner = tickOuter - w * if (long) 0.030f else 0.015f
            drawLine(
                color = accent.copy(alpha = if (long) 0.80f else 0.32f),
                start = Offset(
                    centre.x + cos(angle) * tickInner,
                    centre.y + sin(angle) * tickInner,
                ),
                end = Offset(
                    centre.x + cos(angle) * tickOuter,
                    centre.y + sin(angle) * tickOuter,
                ),
                strokeWidth = w * 0.005f,
                cap = StrokeCap.Round,
            )
        }

        // Outer blue dashed ring, clockwise.
        drawCircle(
            color = RingBlue.copy(alpha = 0.85f),
            radius = w * 0.385f,
            center = centre,
            style = Stroke(
                width = w * 0.014f,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(
                    floatArrayOf(w * 0.055f, w * 0.028f),
                    phase = -clock * w * 0.0067f,
                ),
            ),
        )
        // Orange segmented ring, counter-rotating.
        segmented(
            centre = centre,
            radius = w * 0.335f,
            startAngle = -clock * 1.4f,
            segments = 4,
            sweepEach = 62f,
            color = CoreOrange.copy(alpha = 0.92f),
            strokeWidth = w * 0.018f,
        )
        // Inner cyan hairline with one gap, slow reverse.
        segmented(
            centre = centre,
            radius = w * 0.285f,
            startAngle = -clock * 0.45f - 90f,
            segments = 1,
            sweepEach = 322f,
            color = RingCyan.copy(alpha = 0.75f),
            strokeWidth = w * 0.007f,
        )
        // Accent arc showing state energy, swelling with the voice level.
        segmented(
            centre = centre,
            radius = w * 0.245f,
            startAngle = clock * 0.8f - 90f,
            segments = 1,
            sweepEach = 90f + 200f * pulse,
            color = accent.copy(alpha = 0.90f),
            strokeWidth = w * 0.010f,
        )

        // Orbiting nodes on the blue ring.
        for (i in 0..2) {
            val angle = (clock + i * 120f) * PI.toFloat() / 180f
            val node = Offset(
                centre.x + cos(angle) * w * 0.385f,
                centre.y + sin(angle) * w * 0.385f,
            )
            drawCircle(RingBlue.copy(alpha = 0.35f), w * (0.018f + 0.010f * pulse), node)
            drawCircle(Color.White.copy(alpha = 0.95f), w * 0.0075f, node)
        }

        // The core: layered radial glow, hot centre, thin containment ring.
        val coreR = w * (0.150f + 0.028f * pulse)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFE3B3),
                    CoreAmber,
                    CoreOrange,
                    CoreOrange.copy(alpha = 0f),
                ),
                center = centre,
                radius = coreR * 1.9f,
            ),
            radius = coreR * 1.9f,
            center = centre,
        )
        drawCircle(Color(0xFFFFF3D6), coreR * 0.42f, centre)
        drawCircle(
            color = CoreAmber.copy(alpha = 0.85f),
            radius = coreR * 1.12f,
            center = centre,
            style = Stroke(width = w * 0.006f),
        )
        // Core spokes: four short instrument marks around the core.
        for (i in 0..3) {
            val angle = (i * 90f + clock * 0.6f) * PI.toFloat() / 180f
            drawLine(
                color = CoreAmber.copy(alpha = 0.8f),
                start = Offset(
                    centre.x + cos(angle) * coreR * 1.28f,
                    centre.y + sin(angle) * coreR * 1.28f,
                ),
                end = Offset(
                    centre.x + cos(angle) * coreR * 1.52f,
                    centre.y + sin(angle) * coreR * 1.52f,
                ),
                strokeWidth = w * 0.008f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.segmented(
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
