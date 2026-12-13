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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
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
// same clock — no extra animation objects. Every brush is built once in
// remember (nominal geometry) and reused per frame: the draw block only
// translates/scales the canvas and varies draw alpha, so a frame allocates
// no brushes, shaders or paths. The clock is quantized (~20fps idle/error,
// ~60fps active) so
// redraws track the motion's real speed, not the panel refresh rate.
// Under the system reduced-motion setting no clock transition is created
// at all, so the orb is a still, fully-lit sphere and costs no frames.
//
// State is supplied by the caller from the real voice session
// (VoiceStatusRegistry); [level] is the live 0f..1f audio level from the
// same registry, passed as State so level updates never recompose.
// ============================================================================

enum class AuraOrbState { IDLE, LISTENING, PROCESSING, SPEAKING, ERROR }

/**
 * Internal flowing-light blobs: (colour, orbit radius factor, phase).
 * The Siri family — cyan, violet, pink, teal — present in EVERY state.
 * Orbits stay well inside the sphere so the colours pool within the glass
 * instead of sliding off its edge (v17 screenshot: the idle orb read as a
 * plain blue ball because the body gradient dominated and these blobs
 * were drawn too faint to see).
 */
internal val orbBlobs = listOf(
    Triple(Color(0xFF22D3EE), 0.44f, 0f),   // cyan
    Triple(Color(0xFF8B5CF6), 0.40f, 1.6f), // violet
    Triple(Color(0xFFFF5CA8), 0.38f, 3.1f), // pink
    Triple(Color(0xFF2EE6C8), 0.34f, 4.7f), // teal
)

/**
 * Palette per state: core (bright centre), accent (the second hue the
 * body gradient passes through), mid, edge, and glow tint. EVERY state —
 * idle and attention included — is the same cyan→violet→pink→teal family;
 * states shift which hue leads and how bright/fast the light flows, never
 * the identity. There is deliberately no single-colour palette here: the
 * v17 idle orb was a plain blue ball and the attention orb before it a
 * plain amber one, both rejected. [orbPaletteFor] is internal so the
 * multi-hue invariant is unit-tested for every state.
 */
internal data class OrbPalette(
    val core: Color,
    val accent: Color,
    val mid: Color,
    val edge: Color,
    val glow: Color,
)

internal fun orbPaletteFor(state: AuraOrbState): OrbPalette = when (state) {
    // At rest: violet body lit by cyan, pink/teal blobs drifting inside.
    AuraOrbState.IDLE -> OrbPalette(
        core = Color(0xFFE6F4FF), accent = Color(0xFF38BDF8),
        mid = Color(0xFF7C5CFF), edge = Color(0xFF241047),
        glow = Color(0xFF8B5CF6),
    )
    // Listening leads with cyan-blue; pink and teal still flow inside.
    AuraOrbState.LISTENING -> OrbPalette(
        core = Color(0xFFEAFBFF), accent = Color(0xFF22D3EE),
        mid = Color(0xFF4F6CF5), edge = Color(0xFF2A1660),
        glow = Color(0xFF38BDF8),
    )
    // Thinking leads violet, accent pink.
    AuraOrbState.PROCESSING -> OrbPalette(
        core = Color(0xFFF3E8FF), accent = Color(0xFFFF7AC3),
        mid = Color(0xFF8B5CF6), edge = Color(0xFF33155E),
        glow = Color(0xFFA855F7),
    )
    // Speaking leads pink, accent violet, teal blob still present.
    AuraOrbState.SPEAKING -> OrbPalette(
        core = Color(0xFFFFE9F4), accent = Color(0xFFF472B6),
        mid = Color(0xFFA855F7), edge = Color(0xFF3B1450),
        glow = Color(0xFFF472B6),
    )
    // Attention keeps the SAME family, a shade deeper — never amber,
    // never plain blue. The "needs attention" signal is the badge +
    // status text the caller shows, not a colour change.
    AuraOrbState.ERROR -> OrbPalette(
        core = Color(0xFFF0E6FF), accent = Color(0xFF38BDF8),
        mid = Color(0xFF7C4DFF), edge = Color(0xFF2A1454),
        glow = Color(0xFFB45CFF),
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
    val palette = orbPaletteFor(state)
    // Colour cross-fade on state change. Read in composition so the cached
    // brushes below rebuild during the 600ms fade (a tiny subtree); at rest
    // nothing recomposes and frames are draw-only.
    val core by animateColorAsState(palette.core, tween(600), label = "orbCore")
    val accent by animateColorAsState(palette.accent, tween(600), label = "orbAccent")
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

    // ── Cached brushes (nominal geometry) ───────────────────────────────
    // Built for the resting orb: centre C, base radius R. Per frame the
    // canvas is translated by the float offset and scaled by radius/R
    // around C, which moves every gradient exactly as recomputing it at
    // the animated centre/radius would; per-frame alpha goes through the
    // draw calls' alpha parameter (multiplies the brush colours, same as
    // the old copy(alpha = …)). Blob/heart energy swelling is a nested
    // scale around their own centres. Colours are the remember keys, so
    // the state cross-fade rebuilds them; size changes do too.
    val sizePx = with(LocalDensity.current) { size.toPx() }
    val brushes = remember(core, accent, mid, edge, glow, sizePx) {
        val c = Offset(sizePx / 2f, sizePx / 2f)
        val r = sizePx * 0.335f
        OrbBrushes(
            centre = c,
            baseRadius = r,
            bloom = Brush.radialGradient(
                colors = listOf(Color(0xFF7A5CFF), Color.Transparent),
                center = c, radius = r * 2.05f,
            ),
            bloomPink = Brush.radialGradient(
                colors = listOf(Color(0xFFFF5CA8), Color.Transparent),
                center = Offset(c.x + r * 0.55f, c.y + r * 0.45f),
                radius = r * 1.5f,
            ),
            bloomTeal = Brush.radialGradient(
                colors = listOf(Color(0xFF2EE6C8), Color.Transparent),
                center = Offset(c.x - r * 0.60f, c.y + r * 0.30f),
                radius = r * 1.45f,
            ),
            glow = Brush.radialGradient(
                colors = listOf(glow, Color.Transparent),
                center = c, radius = r * 1.55f,
            ),
            // Four stops so the body itself travels cyan/accent → mid →
            // edge across the sphere; a two-hue body is what read as a
            // plain blue ball in the v17 screenshot.
            body = Brush.radialGradient(
                colorStops = arrayOf(
                    0f to core, 0.36f to accent, 0.68f to mid, 1f to edge,
                ),
                center = Offset(c.x - r * 0.38f, c.y - r * 0.42f),
                radius = r * 1.65f,
            ),
            blobs = orbBlobs.map { (colour, _, _) ->
                Brush.radialGradient(
                    colors = listOf(colour, Color.Transparent),
                    center = c, radius = r * 0.78f,
                )
            },
            heart = Brush.radialGradient(
                colors = listOf(Color.White, Color.Transparent),
                center = c, radius = r * 0.42f,
            ),
            shadow = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.22f)),
                center = Offset(c.x, c.y - r * 0.25f),
                radius = r * 1.35f,
            ),
            rim = Brush.linearGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.65f),
                    Color.White.copy(alpha = 0.08f),
                    glow.copy(alpha = 0.45f),
                ),
                start = Offset(c.x - r, c.y - r),
                end = Offset(c.x + r, c.y + r),
            ),
            specular = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.75f),
                    Color.Transparent,
                ),
                start = Offset(c.x - r * 0.7f, c.y - r),
                end = Offset(c.x + r * 0.35f, c.y - r),
            ),
            dot = Brush.radialGradient(
                colors = listOf(Color.White.copy(alpha = 0.9f), Color.Transparent),
                center = Offset(c.x - r * 0.42f, c.y - r * 0.52f),
                radius = r * 0.20f,
            ),
            spherePath = androidx.compose.ui.graphics.Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        c.x - r, c.y - r, c.x + r, c.y + r,
                    ),
                )
            },
        )
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                role = Role.Button
                contentDescription = when (state) {
                    AuraOrbState.IDLE -> "Start talking to Iris"
                    AuraOrbState.ERROR -> "Start talking to Iris. A setup step needs attention"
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
            val c = brushes.centre
            val r = brushes.baseRadius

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

            val radiusScale = when (state) {
                AuraOrbState.IDLE -> 1f + breath * 0.018f
                AuraOrbState.LISTENING, AuraOrbState.SPEAKING -> 1f + energy * 0.07f
                AuraOrbState.PROCESSING -> 1f + breath * 0.012f
                AuraOrbState.ERROR -> 1f + breath * 0.008f
            }
            val glowAlpha = when (state) {
                AuraOrbState.IDLE -> 0.38f + breath * 0.05f
                AuraOrbState.LISTENING -> 0.45f + energy * 0.35f
                AuraOrbState.PROCESSING -> 0.40f + breath * 0.08f
                AuraOrbState.SPEAKING -> 0.42f + energy * 0.33f
                AuraOrbState.ERROR -> 0.34f + breath * 0.06f
            }.coerceIn(0f, 0.85f)

            // Nominal-space drawing: translate by the float, scale by the
            // breathing/energy radius factor around the centre.
            withTransform({
                translate(0f, floatY)
                scale(radiusScale, radiusScale, c)
            }) {
                // ── Ambient glow behind the sphere ──────────────────────
                // Colour bloom: a wide violet halo plus a pink shoulder,
                // breathing with the state — the orb lights the space
                // around it like the edge light lights the screen rim.
                drawCircle(
                    brush = brushes.bloom, radius = r * 2.05f, center = c,
                    alpha = glowAlpha * 0.34f,
                )
                drawCircle(
                    brush = brushes.bloomPink, radius = r * 1.5f,
                    center = Offset(c.x + r * 0.55f, c.y + r * 0.45f),
                    alpha = glowAlpha * 0.30f,
                )
                drawCircle(
                    brush = brushes.bloomTeal, radius = r * 1.45f,
                    center = Offset(c.x - r * 0.60f, c.y + r * 0.30f),
                    alpha = glowAlpha * 0.26f,
                )
                drawCircle(
                    brush = brushes.glow, radius = r * 1.55f, center = c,
                    alpha = glowAlpha,
                )

                // ── Pulse ring + orbiting particles (ambient) ───────────
                if (!reducedMotion) {
                    // Expanding waves: speaking ripples with the voice
                    // level, listening pulses gently, idle barely breathes.
                    // 4 cycles per clock loop so it never jumps on restart.
                    val waveAmp = when (state) {
                        AuraOrbState.SPEAKING -> 0.22f + energy * 0.38f
                        AuraOrbState.LISTENING -> 0.16f + energy * 0.26f
                        AuraOrbState.PROCESSING -> 0.18f
                        else -> 0.10f
                    }
                    val ringCount = if (state == AuraOrbState.SPEAKING) 3 else 1
                    for (ring in 0 until ringCount) {
                        val ringPhase = (t * 4f + ring / 3f) % 1f
                        val ringRadius = r * (1.04f + ringPhase * (0.18f + waveAmp))
                        drawCircle(
                            color = glow.copy(alpha = (1f - ringPhase) * (0.16f + waveAmp * 0.5f)),
                            radius = ringRadius,
                            center = c,
                            style = Stroke(width = 1.5f / radiusScale),
                        )
                    }
                    // Twelve dust motes on two slow orbits, twinkling out
                    // of phase. Fixed angles/phases — no per-frame alloc.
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
                            radius = r * 0.016f * (0.7f + twinkle * 0.6f),
                            center = Offset(
                                c.x + cos(angle) * r * orbit,
                                c.y + sin(angle) * r * orbit * 0.94f,
                            ),
                        )
                    }
                }

                // ── Sphere body: light falls from the upper-left ────────
                drawCircle(brush = brushes.body, radius = r, center = c)

                // ── Flowing internal light, clipped inside the sphere ───
                clipPath(brushes.spherePath) {
                    // Thinking swirls fast; listening/speaking flow with
                    // the voice; idle drifts like slow breathing.
                    val spinCycles = when (state) {
                        AuraOrbState.PROCESSING -> 8f
                        AuraOrbState.LISTENING, AuraOrbState.SPEAKING -> 3f
                        else -> 1f
                    }
                    // Strong in every state — idle included. At the old
                    // 0.30 idle alpha the flowing colour was invisible
                    // and only the blue body showed (v17 screenshot).
                    val blobAlpha = when (state) {
                        AuraOrbState.IDLE -> 0.58f
                        AuraOrbState.LISTENING -> 0.62f + energy * 0.28f
                        AuraOrbState.SPEAKING -> 0.60f + energy * 0.28f
                        AuraOrbState.PROCESSING -> 0.66f
                        AuraOrbState.ERROR -> 0.56f
                    }.coerceIn(0f, 0.9f)
                    // The Siri-like colour family: blue, violet, pink, cyan
                    // light flowing inside one glass sphere. Each cached
                    // blob brush is translated to its orbit position and
                    // scaled for the energy swell.
                    val blobScale = (0.78f + energy * 0.16f) / 0.78f
                    orbBlobs.forEachIndexed { index, (_, orbit, phase) ->
                        val angle = t * 2f * PI.toFloat() * spinCycles *
                            (if (index % 2 == 1) -1f else 1f) + phase
                        val dx = cos(angle) * r * orbit
                        val dy = sin(angle) * r * orbit * 0.82f
                        withTransform({
                            translate(dx, dy)
                            scale(blobScale, blobScale, c)
                        }) {
                            drawCircle(
                                brush = brushes.blobs[index],
                                radius = r * 0.78f,
                                center = c,
                                alpha = blobAlpha,
                                blendMode = BlendMode.Screen,
                            )
                        }
                    }

                    // Bright heart of the orb, swelling with the level.
                    val heartScale = (0.42f + energy * 0.22f) / 0.42f
                    withTransform({ scale(heartScale, heartScale, c) }) {
                        drawCircle(
                            brush = brushes.heart,
                            radius = r * 0.42f,
                            center = c,
                            alpha = 0.38f + energy * 0.3f,
                            blendMode = BlendMode.Screen,
                        )
                    }

                    // Soft shadow pooling at the bottom of the sphere.
                    drawCircle(
                        brush = brushes.shadow,
                        radius = r * 1.4f,
                        center = Offset(c.x, c.y + r * 0.3f),
                    )
                }

                // ── Glass rim + specular reflection ─────────────────────
                drawCircle(
                    brush = brushes.rim,
                    radius = r - 0.75f / radiusScale,
                    center = c,
                    style = Stroke(width = 1.5f / radiusScale),
                )
                rotate(degrees = -24f, pivot = c) {
                    drawArc(
                        brush = brushes.specular,
                        startAngle = 195f,
                        sweepAngle = 95f,
                        useCenter = false,
                        topLeft = Offset(c.x - r * 0.86f, c.y - r * 0.86f),
                        size = Size(r * 1.72f, r * 1.72f),
                        style = Stroke(width = r * 0.10f, cap = StrokeCap.Round),
                    )
                }
                // Small sharp highlight dot, top-left.
                drawCircle(
                    brush = brushes.dot,
                    radius = r * 0.20f,
                    center = Offset(c.x - r * 0.42f, c.y - r * 0.52f),
                )
            }
        }
    }
}

/** All orb brushes for one (colours, size) pair — see AuraOrb. */
private class OrbBrushes(
    val centre: Offset,
    val baseRadius: Float,
    val bloom: Brush,
    val bloomPink: Brush,
    val bloomTeal: Brush,
    val glow: Brush,
    val body: Brush,
    val blobs: List<Brush>,
    val heart: Brush,
    val shadow: Brush,
    val rim: Brush,
    val specular: Brush,
    val dot: Brush,
    val spherePath: androidx.compose.ui.graphics.Path,
)
