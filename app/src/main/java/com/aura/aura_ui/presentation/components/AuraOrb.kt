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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
// AURA ORB (v12, Siri-like feel, original render) — the home screen's voice
// control. One luminous sphere drawn
// entirely on Canvas: layered radial gradients for the body, slowly
// orbiting internal light blobs for the "flowing light", a specular glass
// reflection, and a soft ambient glow behind it. No blur pass and no
// per-frame recomposition: the clock and the audio level are read inside
// the draw phase only, so each frame invalidates drawing, nothing else.
//
// Ambient extras are draw-only and cheap: one expanding pulse ring (preview
// `ring-pulse`) and a dozen tiny orbiting particles, both derived from the
// same clock — no extra animation objects, no allocation per frame beyond
// brushes. The clock is quantized (~20fps idle/error, ~60fps active) so
// redraws track the motion's real speed, not the panel refresh rate.
// Under the system reduced-motion setting no clock transition is created
// at all, so the orb is a still, fully-lit sphere and costs no frames.
//
// State is supplied by the caller from the real voice session
// (VoiceStatusRegistry); [level] is the live 0f..1f audio level from the
// same registry, passed as State so level updates never recompose.
// ============================================================================

enum class AuraOrbState { IDLE, LISTENING, PROCESSING, SPEAKING, ERROR }

/** Internal flowing-light blobs: (colour, orbit radius factor, phase). */
private val orbBlobs = listOf(
    Triple(Color(0xFF2E7CF6), 0.54f, 0f),
    Triple(Color(0xFF8B5CF6), 0.46f, 1.6f),
    Triple(Color(0xFFFF5CA8), 0.42f, 3.1f),
    Triple(Color(0xFF37E0C8), 0.36f, 4.7f),
)

/** Palette per state: core (bright centre), mid, edge, and glow tint. */
private data class OrbPalette(
    val core: Color,
    val mid: Color,
    val edge: Color,
    val glow: Color,
)

private fun paletteFor(state: AuraOrbState): OrbPalette = when (state) {
    // Siri-like flowing colour in EVERY state (blue → violet → pink);
    // states change brightness/speed, not identity. Idle is the same orb
    // at rest — calmer and dimmer, never grey.
    AuraOrbState.IDLE -> OrbPalette(
        core = Color(0xFFB9C8FF), mid = Color(0xFF5B6FE0),
        edge = Color(0xFF241B4D), glow = Color(0xFF7A5CFF),
    )
    AuraOrbState.LISTENING -> OrbPalette(
        core = Color(0xFFE3F2FF), mid = Color(0xFF2E7CF6),
        edge = Color(0xFF2A1B63), glow = Color(0xFF4D7CFE),
    )
    AuraOrbState.PROCESSING -> OrbPalette(
        core = Color(0xFFF0E4FF), mid = Color(0xFF8B5CF6),
        edge = Color(0xFF33155E), glow = Color(0xFFA855F7),
    )
    AuraOrbState.SPEAKING -> OrbPalette(
        core = Color(0xFFFFE9F4), mid = Color(0xFFEC4899),
        edge = Color(0xFF3B1450), glow = Color(0xFFF472B6),
    )
    // Attention/setup state keeps the SAME Siri-like colour family —
    // the orb never turns into a plain amber ball (v12 video verdict).
    // It is the idle orb, slightly deeper violet-pink and calmer; the
    // "needs attention" signal is the small badge + status text the
    // caller shows, not a colour change.
    AuraOrbState.ERROR -> OrbPalette(
        core = Color(0xFFF3E8FF), mid = Color(0xFF7C4DFF),
        edge = Color(0xFF2A1454), glow = Color(0xFFB45CFF),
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
    // cycles per loop, so the restart never jumps. The clock is quantized
    // via derivedStateOf so the Canvas redraws at ~20fps while idle/error
    // (480 steps over 24s — the drift/breathing is slow enough that this
    // is indistinguishable) and ~60fps while listening/processing/
    // speaking (1440 steps), instead of at panel refresh rate always.
    // Reduced motion creates no infinite transition at all: a static
    // clock parks the internal light at a lit angle, zero frames at rest.
    val clockSteps = when (state) {
        AuraOrbState.IDLE, AuraOrbState.ERROR -> 480
        AuraOrbState.LISTENING, AuraOrbState.PROCESSING, AuraOrbState.SPEAKING -> 1440
    }
    val clockState: State<Float> = if (reducedMotion) {
        rememberUpdatedState(0.125f)
    } else {
        val transition = rememberInfiniteTransition(label = "orbClock")
        val rawClock = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 24_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbClockValue",
        )
        remember(clockSteps) {
            derivedStateOf { (rawClock.value * clockSteps).toInt() / clockSteps.toFloat() }
        }
    }
    val clock by clockState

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
            // Reduced motion: [clock] is a static 0.125 (no transition was
            // created), so reading it invalidates nothing. The audio level
            // is only read in the states that react to it, so level updates
            // never redraw an idle/processing/error orb.
            val t = clock
            val lvl = when (state) {
                AuraOrbState.LISTENING, AuraOrbState.SPEAKING ->
                    level.value.coerceIn(0f, 1f)
                else -> 0f
            }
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
            // Colour bloom: a wide violet halo plus a pink shoulder,
            // breathing with the state — the orb lights the space around
            // it like the edge light lights the screen rim.
            val bloomRadius = radius * 2.05f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF7A5CFF).copy(alpha = glowAlpha * 0.34f),
                        Color.Transparent,
                    ),
                    center = orbCentre,
                    radius = bloomRadius,
                ),
                radius = bloomRadius,
                center = orbCentre,
            )
            val bloomCentre = Offset(
                orbCentre.x + radius * 0.55f,
                orbCentre.y + radius * 0.45f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF5CA8).copy(alpha = glowAlpha * 0.26f),
                        Color.Transparent,
                    ),
                    center = bloomCentre,
                    radius = radius * 1.5f,
                ),
                radius = radius * 1.5f,
                center = bloomCentre,
            )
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
                // Expanding waves: speaking ripples with the voice level,
                // listening pulses gently, idle barely breathes. 4 cycles
                // per clock loop so it never jumps on restart.
                val waveAmp = when (state) {
                    AuraOrbState.SPEAKING -> 0.22f + energy * 0.38f
                    AuraOrbState.LISTENING -> 0.16f + energy * 0.26f
                    AuraOrbState.PROCESSING -> 0.18f
                    else -> 0.10f
                }
                val ringCount = if (state == AuraOrbState.SPEAKING) 3 else 1
                for (ring in 0 until ringCount) {
                    val ringPhase = (t * 4f + ring / 3f) % 1f
                    val ringRadius = radius * (1.04f + ringPhase * (0.18f + waveAmp))
                    drawCircle(
                        color = glow.copy(alpha = (1f - ringPhase) * (0.16f + waveAmp * 0.5f)),
                        radius = ringRadius,
                        center = orbCentre,
                        style = Stroke(width = 1.5f),
                    )
                }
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
                // Thinking swirls fast; listening/speaking flow with the
                // voice; idle drifts like slow breathing.
                val spinCycles = when (state) {
                    AuraOrbState.PROCESSING -> 8f
                    AuraOrbState.LISTENING, AuraOrbState.SPEAKING -> 3f
                    else -> 1f
                }
                val blobAlpha = when (state) {
                    AuraOrbState.IDLE -> 0.30f
                    AuraOrbState.LISTENING -> 0.52f + energy * 0.30f
                    AuraOrbState.SPEAKING -> 0.50f + energy * 0.30f
                    AuraOrbState.PROCESSING -> 0.55f
                    AuraOrbState.ERROR -> 0.46f
                }
                // The Siri-like colour family: blue, violet, pink, cyan
                // light flowing inside one glass sphere (top-level
                // constant — no list/Triple allocation per frame).
                orbBlobs.forEachIndexed { index, (colour, orbit, phase) ->
                    val angle = t * 2f * PI.toFloat() * spinCycles *
                        (if (index % 2 == 1) -1f else 1f) + phase
                    val blobCentre = Offset(
                        orbCentre.x + cos(angle) * radius * orbit,
                        orbCentre.y + sin(angle) * radius * orbit * 0.82f,
                    )
                    val blobRadius = radius * (0.62f + energy * 0.18f)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                colour.copy(alpha = blobAlpha.coerceIn(0f, 0.9f)),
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
