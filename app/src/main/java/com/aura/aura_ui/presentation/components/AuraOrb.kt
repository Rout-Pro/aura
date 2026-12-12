package com.aura.aura_ui.presentation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// AURA ORB — the home screen's voice control. One luminous sphere drawn
// entirely on Canvas: layered radial gradients for the body, slowly
// orbiting internal light blobs for the "flowing light", a specular glass
// reflection, and a soft ambient glow behind it. No blur pass and no
// per-frame recomposition: the clock and the audio level are read inside
// the draw phase only, so each frame invalidates drawing, nothing else.
//
// Ambient extras are draw-only and cheap: one expanding pulse ring (preview
// `ring-pulse`) and a dozen tiny orbiting particles, both derived from the
// same clock — no extra animation objects, no allocation per frame beyond
// brushes. Under the system reduced-motion setting the clock is never read,
// so the orb is a still, fully-lit sphere and costs no frames at rest.
//
// State is supplied by the caller from the real voice session
// (VoiceStatusRegistry); [level] is the live 0f..1f audio level from the
// same registry, passed as State so level updates never recompose.
// ============================================================================

enum class AuraOrbState { IDLE, LISTENING, PROCESSING, SPEAKING, ERROR }

/** Palette per state: core (bright centre), mid, edge, and glow tint. */
private data class OrbPalette(
    val core: Color,
    val mid: Color,
    val edge: Color,
    val glow: Color,
)

private fun paletteFor(state: AuraOrbState): OrbPalette = when (state) {
    AuraOrbState.IDLE -> OrbPalette(
        core = Color(0xFFD9D2FF), mid = Color(0xFF7A6CFF),
        edge = Color(0xFF2A2358), glow = Color(0xFF7A6CFF),
    )
    AuraOrbState.LISTENING -> OrbPalette(
        core = Color(0xFFD8FFE9), mid = Color(0xFF2EE6A8),
        edge = Color(0xFF0B4A3A), glow = Color(0xFF2EE6A8),
    )
    AuraOrbState.PROCESSING -> OrbPalette(
        core = Color(0xFFF3D9FF), mid = Color(0xFFC084FC),
        edge = Color(0xFF3B1D63), glow = Color(0xFFC084FC),
    )
    AuraOrbState.SPEAKING -> OrbPalette(
        core = Color(0xFFFFE7D1), mid = Color(0xFFF97316),
        edge = Color(0xFF5C2410), glow = Color(0xFFF97316),
    )
    AuraOrbState.ERROR -> OrbPalette(
        core = Color(0xFFFFE3C2), mid = Color(0xFFF59E0B),
        edge = Color(0xFF5C3410), glow = Color(0xFFF59E0B),
    )
}

@Composable
fun AuraOrb(
    state: AuraOrbState,
    level: State<Float>,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 196.dp,
) {
    val reducedMotion = rememberReducedMotion()
    val palette = paletteFor(state)
    // Colour cross-fade on state change; read in the draw phase below.
    val core by animateColorAsState(palette.core, tween(600), label = "orbCore")
    val mid by animateColorAsState(palette.mid, tween(600), label = "orbMid")
    val edge by animateColorAsState(palette.edge, tween(600), label = "orbEdge")
    val glow by animateColorAsState(palette.glow, tween(600), label = "orbGlow")

    // One seamless 24s clock; every motion below is an integer number of
    // cycles per loop, so the restart never jumps.
    val transition = rememberInfiniteTransition(label = "orbClock")
    val clock by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 24_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbClockValue",
    )

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "orbPress",
    )

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                role = Role.Button
                contentDescription = when (state) {
                    AuraOrbState.IDLE -> "Start talking to AURA"
                    AuraOrbState.ERROR -> "Start talking to AURA. A setup step needs attention"
                    AuraOrbState.LISTENING -> "Listening. Tap to end the voice session"
                    AuraOrbState.PROCESSING -> "Working on it. Tap to end the voice session"
                    AuraOrbState.SPEAKING -> "Speaking. Tap to end the voice session"
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onTap),
    ) {
        Canvas(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
        ) {
            // Everything below reads snapshot state in the draw phase only.
            // Reduced motion: never read the clock, so no frame invalidation
            // at rest; 0.125 parks the internal light at a lit angle.
            val t = if (reducedMotion) 0.125f else clock
            val lvl = level.value.coerceIn(0f, 1f)
            val centre = Offset(this.size.width / 2f, this.size.height / 2f)

            // Motion per state.
            val breath = sin(t * 2f * PI.toFloat() * 4f) // 6s breathing cycle
            val floatY = sin(t * 2f * PI.toFloat() * 3f) * this.size.height * 0.012f
            val reactive = when (state) {
                AuraOrbState.LISTENING, AuraOrbState.SPEAKING -> lvl
                else -> 0f
            }
            // Speaking with no published output level still pulses gently.
            val speakPulse = if (state == AuraOrbState.SPEAKING && lvl < 0.03f) {
                0.25f + 0.2f * sin(t * 2f * PI.toFloat() * 12f)
            } else {
                0f
            }
            val energy = (reactive + speakPulse).coerceIn(0f, 1f)

            val baseRadius = this.size.minDimension * 0.335f
            val radius = baseRadius * when (state) {
                AuraOrbState.IDLE -> 1f + breath * 0.018f
                AuraOrbState.LISTENING, AuraOrbState.SPEAKING -> 1f + energy * 0.07f
                AuraOrbState.PROCESSING -> 1f + breath * 0.012f
                AuraOrbState.ERROR -> 1f + breath * 0.008f
            }
            val orbCentre = Offset(centre.x, centre.y + floatY)

            // ── Ambient glow behind the sphere ──────────────────────────
            val glowAlpha = when (state) {
                AuraOrbState.IDLE -> 0.30f + breath * 0.05f
                AuraOrbState.LISTENING -> 0.45f + energy * 0.35f
                AuraOrbState.PROCESSING -> 0.40f + breath * 0.08f
                AuraOrbState.SPEAKING -> 0.42f + energy * 0.33f
                AuraOrbState.ERROR -> 0.34f + breath * 0.06f
            }.coerceIn(0f, 0.85f)
            val glowRadius = radius * 1.55f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(glow.copy(alpha = glowAlpha), Color.Transparent),
                    center = orbCentre,
                    radius = glowRadius,
                ),
                radius = glowRadius,
                center = orbCentre,
            )

            // ── Pulse ring + orbiting particles (ambient, draw-only) ────
            if (!reducedMotion) {
                // Preview ring-pulse: a hairline ring breathing outward,
                // 4 cycles per clock loop so it never jumps on restart.
                val ringPhase = (t * 4f) % 1f
                val ringRadius = radius * (1.04f + ringPhase * 0.30f)
                drawCircle(
                    color = glow.copy(alpha = (1f - ringPhase) * 0.35f),
                    radius = ringRadius,
                    center = orbCentre,
                    style = Stroke(width = 1.5f),
                )
                // Twelve dust motes on two slow orbits, twinkling out of
                // phase. Fixed angles/phases — nothing allocated per frame.
                for (i in 0 until 12) {
                    val orbit = if (i % 2 == 0) 1.28f else 1.44f
                    val direction = if (i % 2 == 0) 1f else -1f
                    val angle = i * (2f * PI.toFloat() / 12f) +
                        t * 2f * PI.toFloat() * direction
                    val twinkle = 0.5f + 0.5f * sin(
                        t * 2f * PI.toFloat() * 6f + i * 1.7f,
                    )
                    drawCircle(
                        color = glow.copy(alpha = 0.10f + twinkle * 0.30f),
                        radius = radius * 0.016f * (0.7f + twinkle * 0.6f),
                        center = Offset(
                            orbCentre.x + cos(angle) * radius * orbit,
                            orbCentre.y + sin(angle) * radius * orbit * 0.94f,
                        ),
                    )
                }
            }

            // ── Sphere body: light falls from the upper-left ────────────
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(core, mid, edge),
                    center = Offset(
                        orbCentre.x - radius * 0.38f,
                        orbCentre.y - radius * 0.42f,
                    ),
                    radius = radius * 1.65f,
                ),
                radius = radius,
                center = orbCentre,
            )

            // ── Flowing internal light, clipped inside the sphere ───────
            val spherePath = androidx.compose.ui.graphics.Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        orbCentre.x - radius, orbCentre.y - radius,
                        orbCentre.x + radius, orbCentre.y + radius,
                    ),
                )
            }
            clipPath(spherePath) {
                // Processing spins the inner light faster; idle drifts.
                val spinCycles = when (state) {
                    AuraOrbState.PROCESSING -> 6f
                    AuraOrbState.LISTENING, AuraOrbState.SPEAKING -> 3f
                    else -> 1f
                }
                val blobs = listOf(
                    Triple(Color(0xFF37E0C8), 0.52f, 0f),
                    Triple(Color(0xFFFF6BC0), 0.44f, 2.1f),
                    Triple(Color.White, 0.36f, 4.2f),
                )
                blobs.forEachIndexed { index, (colour, orbit, phase) ->
                    val angle = t * 2f * PI.toFloat() * spinCycles *
                        (if (index == 1) -1f else 1f) + phase
                    val blobCentre = Offset(
                        orbCentre.x + cos(angle) * radius * orbit,
                        orbCentre.y + sin(angle) * radius * orbit * 0.82f,
                    )
                    val blobRadius = radius * (0.62f + energy * 0.18f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colour.copy(alpha = 0.34f + energy * 0.22f),
                                Color.Transparent,
                            ),
                            center = blobCentre,
                            radius = blobRadius,
                        ),
                        radius = blobRadius,
                        center = blobCentre,
                        blendMode = BlendMode.Screen,
                    )
                }

                // Bright heart of the orb, swelling with the audio level.
                val heartRadius = radius * (0.42f + energy * 0.22f)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.55f + energy * 0.3f),
                            Color.Transparent,
                        ),
                        center = orbCentre,
                        radius = heartRadius,
                    ),
                    radius = heartRadius,
                    center = orbCentre,
                    blendMode = BlendMode.Screen,
                )

                // Soft shadow pooling at the bottom of the sphere.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.34f)),
                        center = Offset(orbCentre.x, orbCentre.y - radius * 0.25f),
                        radius = radius * 1.35f,
                    ),
                    radius = radius * 1.4f,
                    center = Offset(orbCentre.x, orbCentre.y + radius * 0.3f),
                )
            }

            // ── Glass rim + specular reflection ─────────────────────────
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color.White.copy(alpha = 0.08f),
                        glow.copy(alpha = 0.45f),
                    ),
                    start = Offset(orbCentre.x - radius, orbCentre.y - radius),
                    end = Offset(orbCentre.x + radius, orbCentre.y + radius),
                ),
                radius = radius - 0.75f,
                center = orbCentre,
                style = Stroke(width = 1.5f),
            )
            rotate(degrees = -24f, pivot = orbCentre) {
                drawArc(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.75f),
                            Color.Transparent,
                        ),
                        start = Offset(orbCentre.x - radius * 0.7f, orbCentre.y - radius),
                        end = Offset(orbCentre.x + radius * 0.35f, orbCentre.y - radius),
                    ),
                    startAngle = 195f,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = Offset(orbCentre.x - radius * 0.86f, orbCentre.y - radius * 0.86f),
                    size = Size(radius * 1.72f, radius * 1.72f),
                    style = Stroke(width = radius * 0.10f, cap = StrokeCap.Round),
                )
            }
            // Small sharp highlight dot, top-left.
            val dotCentre = Offset(
                orbCentre.x - radius * 0.42f,
                orbCentre.y - radius * 0.52f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = 0.9f), Color.Transparent),
                    center = dotCentre,
                    radius = radius * 0.20f,
                ),
                radius = radius * 0.20f,
                center = dotCentre,
            )
        }
    }
}
