package com.aura.aura_ui.presentation.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.R
import com.aura.aura_ui.agent.conversation.PersonaStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// IRIS ORB CHARACTER (v20) — the approved 3D character model living inside
// the Orb, and Home's default voice control. The character artwork is a
// still image (res/drawable-nodpi/iris_orb_character.webp, cropped to the
// glass globe), so the life comes from honest animation around and over
// it, never from pretending the picture itself moves:
//   * gentle breathing bob + tilt, hearts and sparkles drifting up,
//   * a rotating glass ring whose colour follows the voice state,
//   * blush that deepens with emotion (strongest when shy / Ruby),
//   * while speaking, a soft glow at the mouth plus a waveform inside
//     the globe driven by the REAL published voice level — the lip-sync
//     feel a still image can honestly give.
// Performance follows AuraOrb's rules: one quantized clock (~20fps idle,
// ~60fps active), clock/level read only in draw and layer phases, cached
// brushes, no blur pass, and under reduced motion no clock at all.
// Tap behaviour and accessibility labels match AuraOrb exactly — this is
// the same sole voice control, dressed as the character. Classic Siri
// Orb and HUD Reactor remain selectable in Character & Wallpaper.
// ============================================================================

/** The face the character shows, derived from the real voice state. */
enum class OrbEmotion { HAPPY, SHY, THINKING, LISTENING, SURPRISED, SPEAKING }

/**
 * Emotion mapping. Idle is happy — or shy in Ruby (GF) mode, where the
 * blush and hearts run strongest. A setup problem reads as surprised,
 * never as a colour change alone (the badge + status text still speak).
 */
internal fun orbEmotionFor(state: AuraOrbState, persona: PersonaStyle): OrbEmotion =
    when (state) {
        AuraOrbState.IDLE ->
            if (persona == PersonaStyle.GF) OrbEmotion.SHY else OrbEmotion.HAPPY
        AuraOrbState.LISTENING -> OrbEmotion.LISTENING
        AuraOrbState.PROCESSING -> OrbEmotion.THINKING
        AuraOrbState.SPEAKING -> OrbEmotion.SPEAKING
        AuraOrbState.ERROR -> OrbEmotion.SURPRISED
    }

/** How an emotion is dressed: ring colour, blush strength, hearts. */
internal data class CharacterOrbLook(
    val ring: Color,
    val ringSecond: Color,
    val glow: Color,
    /** 0f..1f blush overlay strength; shy is always the strongest. */
    val blush: Float,
    val hearts: Int,
    val sparkles: Int,
)

internal fun characterOrbLook(emotion: OrbEmotion, persona: PersonaStyle): CharacterOrbLook {
    val ruby = persona == PersonaStyle.GF
    val base = when (emotion) {
        OrbEmotion.HAPPY -> CharacterOrbLook(
            ring = Color(0xFFFF7AC3), ringSecond = Color(0xFF38BDF8),
            glow = Color(0xFFFF5CA8), blush = 0.55f, hearts = 8, sparkles = 6,
        )
        OrbEmotion.SHY -> CharacterOrbLook(
            ring = Color(0xFFFF5CA8), ringSecond = Color(0xFFFFB3D9),
            glow = Color(0xFFFF4D94), blush = 1f, hearts = 14, sparkles = 8,
        )
        OrbEmotion.THINKING -> CharacterOrbLook(
            ring = Color(0xFF8B7CFF), ringSecond = Color(0xFFFF7AC3),
            glow = Color(0xFFA855F7), blush = 0.35f, hearts = 3, sparkles = 10,
        )
        OrbEmotion.LISTENING -> CharacterOrbLook(
            ring = Color(0xFF2FD68F), ringSecond = Color(0xFF22D3EE),
            glow = Color(0xFF2EE6C8), blush = 0.45f, hearts = 5, sparkles = 6,
        )
        OrbEmotion.SURPRISED -> CharacterOrbLook(
            ring = Color(0xFFFFB84D), ringSecond = Color(0xFFFF7AC3),
            glow = Color(0xFFFF9E4D), blush = 0.6f, hearts = 2, sparkles = 12,
        )
        OrbEmotion.SPEAKING -> CharacterOrbLook(
            ring = Color(0xFFF472B6), ringSecond = Color(0xFF8B5CF6),
            glow = Color(0xFFFF5CA8), blush = 0.7f, hearts = 9, sparkles = 7,
        )
    }
    // Ruby is always more loving: deeper blush, more hearts, any emotion.
    return if (ruby) {
        base.copy(
            blush = (base.blush + 0.25f).coerceAtMost(1f),
            hearts = base.hearts + 4,
        )
    } else {
        base
    }
}

// Face landmarks inside the cropped artwork, as fractions of its square.
// Measured on iris_orb_character.webp (800x800 crop of the approved
// render): cheeks sit under the eyes, mouth just below centre-right.
private const val CHEEK_LEFT_X = 0.45f
private const val CHEEK_LEFT_Y = 0.545f
private const val CHEEK_RIGHT_X = 0.66f
private const val CHEEK_RIGHT_Y = 0.53f
private const val MOUTH_X = 0.565f
private const val MOUTH_Y = 0.555f

@Composable
fun IrisOrbCharacter(
    state: AuraOrbState,
    level: State<Float>,
    persona: PersonaStyle,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 196.dp,
) {
    val reducedMotion = rememberReducedMotion()
    val emotion = orbEmotionFor(state, persona)
    val look = characterOrbLook(emotion, persona)

    // Same quantized 24s clock as AuraOrb: ~20fps at rest, ~60fps active,
    // and no transition at all under reduced motion (still, fully lit).
    val clockSteps = when (state) {
        AuraOrbState.IDLE, AuraOrbState.ERROR -> 480
        AuraOrbState.LISTENING, AuraOrbState.PROCESSING, AuraOrbState.SPEAKING -> 1440
    }
    val clockState: State<Float> = if (reducedMotion) {
        rememberUpdatedState(0.125f)
    } else {
        val transition = rememberInfiniteTransition(label = "orbCharacterClock")
        val rawClock = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 24_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "orbCharacterClockValue",
        )
        remember(clockSteps) {
            derivedStateOf { (rawClock.value * clockSteps).toInt() / clockSteps.toFloat() }
        }
    }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 400f),
        label = "orbCharacterPress",
    )

    val sizePx = with(LocalDensity.current) { size.toPx() }
    // Globe diameter inside the touch box; the rest is glow/ring/hearts.
    val globePx = sizePx * 0.84f
    val brushes = remember(look.ring, look.ringSecond, look.glow, sizePx) {
        val c = Offset(sizePx / 2f, sizePx / 2f)
        val r = globePx / 2f
        CharacterOrbBrushes(
            centre = c,
            globeRadius = r,
            glow = Brush.radialGradient(
                colors = listOf(look.glow, Color.Transparent),
                center = c, radius = r * 1.5f,
            ),
            ring = Brush.sweepGradient(
                colors = listOf(
                    look.ring, look.ringSecond, Color.White.copy(alpha = 0.85f),
                    look.ringSecond, look.ring,
                ),
                center = c,
            ),
            blushLeft = Brush.radialGradient(
                colors = listOf(Color(0xFFFF4D94), Color.Transparent),
                center = Offset(
                    c.x + (CHEEK_LEFT_X - 0.5f) * globePx,
                    c.y + (CHEEK_LEFT_Y - 0.5f) * globePx,
                ),
                radius = globePx * 0.11f,
            ),
            blushRight = Brush.radialGradient(
                colors = listOf(Color(0xFFFF4D94), Color.Transparent),
                center = Offset(
                    c.x + (CHEEK_RIGHT_X - 0.5f) * globePx,
                    c.y + (CHEEK_RIGHT_Y - 0.5f) * globePx,
                ),
                radius = globePx * 0.11f,
            ),
            mouthGlow = Brush.radialGradient(
                colors = listOf(Color(0xFFFFD9EC), Color.Transparent),
                center = Offset(
                    c.x + (MOUTH_X - 0.5f) * globePx,
                    c.y + (MOUTH_Y - 0.5f) * globePx,
                ),
                radius = globePx * 0.09f,
            ),
            specular = Brush.linearGradient(
                colors = listOf(
                    Color.Transparent,
                    Color.White.copy(alpha = 0.5f),
                    Color.Transparent,
                ),
                start = Offset(c.x - r * 0.7f, c.y - r),
                end = Offset(c.x + r * 0.35f, c.y - r),
            ),
            heartPath = unitHeartPath(),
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
        contentAlignment = Alignment.Center,
    ) {
        // ── Behind the globe: glow, rotating ring, drifting hearts ──────
        Canvas(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
        ) {
            val t = clockState.value
            val lvl = when (state) {
                AuraOrbState.LISTENING, AuraOrbState.SPEAKING ->
                    level.value.coerceIn(0f, 1f)
                else -> 0f
            }
            val speakPulse = if (state == AuraOrbState.SPEAKING && lvl < 0.03f) {
                0.3f + 0.2f * sin(t * 2f * PI.toFloat() * 12f)
            } else {
                0f
            }
            val energy = (lvl + speakPulse).coerceIn(0f, 1f)
            val c = brushes.centre
            val r = brushes.globeRadius
            val breath = sin(t * 2f * PI.toFloat() * 4f)

            // Ambient glow, breathing with the state.
            drawCircle(
                brush = brushes.glow,
                radius = r * 1.5f,
                center = c,
                alpha = (0.34f + breath * 0.05f + energy * 0.3f).coerceIn(0f, 0.8f),
            )

            if (!reducedMotion) {
                // Expanding voice ripples while speaking/listening.
                if (state == AuraOrbState.SPEAKING || state == AuraOrbState.LISTENING) {
                    for (ring in 0 until 2) {
                        val phase = (t * 4f + ring / 2f) % 1f
                        drawCircle(
                            color = look.ring.copy(
                                alpha = (1f - phase) * (0.14f + energy * 0.3f),
                            ),
                            radius = r * (1.06f + phase * (0.16f + energy * 0.22f)),
                            center = c,
                            style = Stroke(width = 1.5f),
                        )
                    }
                }
                // Hearts drifting up around the globe; count follows the
                // emotion (shy/Ruby rains the most). Deterministic lanes
                // from the index — no per-frame allocation.
                for (i in 0 until look.hearts) {
                    val lane = (i * 0.618f) % 1f
                    val rise = (t * (2f + (i % 3)) + i * 0.37f) % 1f
                    val hx = c.x + (lane - 0.5f) * r * 2.15f +
                        sin(t * 2f * PI.toFloat() * 3f + i * 1.9f) * r * 0.05f
                    val hy = c.y + r * 0.95f - rise * r * 2.0f
                    val heartSize = r * (0.07f + (i % 3) * 0.025f)
                    val alpha = sin(rise * PI.toFloat()).coerceIn(0f, 1f) * 0.75f
                    withTransform({
                        translate(hx, hy)
                        scale(heartSize, heartSize, Offset.Zero)
                    }) {
                        drawPath(
                            path = brushes.heartPath,
                            color = if (i % 3 == 2) Color(0xFF7AC7FF) else Color(0xFFFF6FA5),
                            alpha = alpha,
                        )
                    }
                }
                // Sparkles twinkling on a slow orbit.
                for (i in 0 until look.sparkles) {
                    val angle = i * (2f * PI.toFloat() / look.sparkles) +
                        t * 2f * PI.toFloat() * 0.5f
                    val twinkle = 0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 6f + i * 2.3f)
                    val sx = c.x + cos(angle) * r * 1.12f
                    val sy = c.y + sin(angle) * r * 1.12f
                    val arm = r * 0.035f * (0.6f + twinkle * 0.7f)
                    val sparkleColor = Color.White.copy(alpha = 0.25f + twinkle * 0.55f)
                    drawLine(
                        sparkleColor, Offset(sx - arm, sy), Offset(sx + arm, sy),
                        strokeWidth = 1.4f, cap = StrokeCap.Round,
                    )
                    drawLine(
                        sparkleColor, Offset(sx, sy - arm), Offset(sx, sy + arm),
                        strokeWidth = 1.4f, cap = StrokeCap.Round,
                    )
                }
            }

            // Rotating glass ring hugging the globe; thinking spins fast,
            // speaking/listening swell with the real voice level.
            val spin = if (reducedMotion) {
                0f
            } else {
                val cycles = when (state) {
                    AuraOrbState.PROCESSING -> 6f
                    AuraOrbState.LISTENING, AuraOrbState.SPEAKING -> 2f
                    else -> 1f
                }
                t * 360f * cycles
            }
            rotate(degrees = spin, pivot = c) {
                drawCircle(
                    brush = brushes.ring,
                    radius = r * (1.015f + energy * 0.02f),
                    center = c,
                    style = Stroke(width = r * 0.035f),
                    alpha = 0.9f,
                )
            }
            // Thin inner glass rim, always still, keeps the globe crisp.
            drawCircle(
                color = Color.White.copy(alpha = 0.35f),
                radius = r * 0.995f,
                center = c,
                style = Stroke(width = 1.2f),
            )
        }

        // ── The character herself, alive inside the globe ───────────────
        Image(
            painter = painterResource(R.drawable.iris_orb_character),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.84f)
                .graphicsLayer {
                    // Read in the layer phase only: breathing bob, a shy
                    // tilt, and a voice-driven swell while speaking. No
                    // recomposition per frame.
                    val t = clockState.value
                    val lvl = if (state == AuraOrbState.SPEAKING) {
                        level.value.coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    val bob = if (reducedMotion) {
                        0f
                    } else {
                        sin(t * 2f * PI.toFloat() * 4f) * sizePx * 0.008f
                    }
                    translationY = bob
                    rotationZ = if (reducedMotion) {
                        0f
                    } else {
                        val tiltAmp = when (emotion) {
                            OrbEmotion.SHY -> 2.2f
                            OrbEmotion.THINKING -> 1.6f
                            OrbEmotion.SURPRISED -> 0f
                            else -> 1.1f
                        }
                        sin(t * 2f * PI.toFloat() * 2f) * tiltAmp
                    }
                    val swell = 1f + lvl * 0.025f +
                        if (emotion == OrbEmotion.SURPRISED) 0.02f else 0f
                    scaleX = pressScale * swell
                    scaleY = pressScale * swell
                }
                .clip(CircleShape),
        )

        // ── Over the globe: blush, mouth glow, waveform ─────────────────
        Canvas(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                },
        ) {
            val t = clockState.value
            val c = brushes.centre
            val r = brushes.globeRadius
            val lvl = when (state) {
                AuraOrbState.LISTENING, AuraOrbState.SPEAKING ->
                    level.value.coerceIn(0f, 1f)
                else -> 0f
            }
            val speakPulse = if (state == AuraOrbState.SPEAKING && lvl < 0.03f) {
                0.3f + 0.2f * sin(t * 2f * PI.toFloat() * 12f)
            } else {
                0f
            }
            val energy = (lvl + speakPulse).coerceIn(0f, 1f)

            // Blush deepens with emotion and pulses gently; shy/Ruby is
            // unmistakable, exactly as asked. Screen blend so it tints
            // the cheeks instead of painting over them.
            val blushPulse = if (reducedMotion) {
                1f
            } else {
                0.85f + 0.15f * sin(t * 2f * PI.toFloat() * 4f)
            }
            val blushAlpha = (look.blush * 0.5f * blushPulse).coerceIn(0f, 0.55f)
            val cheekLeft = Offset(
                c.x + (CHEEK_LEFT_X - 0.5f) * r * 2f,
                c.y + (CHEEK_LEFT_Y - 0.5f) * r * 2f,
            )
            val cheekRight = Offset(
                c.x + (CHEEK_RIGHT_X - 0.5f) * r * 2f,
                c.y + (CHEEK_RIGHT_Y - 0.5f) * r * 2f,
            )
            drawCircle(
                brush = brushes.blushLeft, radius = r * 0.22f,
                center = cheekLeft, alpha = blushAlpha, blendMode = BlendMode.Screen,
            )
            drawCircle(
                brush = brushes.blushRight, radius = r * 0.22f,
                center = cheekRight, alpha = blushAlpha, blendMode = BlendMode.Screen,
            )

            // Lip-sync feel: the mouth glows and swells with the real
            // voice level while speaking. The artwork is a still image,
            // so this glow + the waveform below are the honest signal.
            if (state == AuraOrbState.SPEAKING) {
                val mouth = Offset(
                    c.x + (MOUTH_X - 0.5f) * r * 2f,
                    c.y + (MOUTH_Y - 0.5f) * r * 2f,
                )
                drawCircle(
                    brush = brushes.mouthGlow,
                    radius = r * (0.10f + energy * 0.10f),
                    center = mouth,
                    alpha = 0.25f + energy * 0.55f,
                    blendMode = BlendMode.Screen,
                )
            }

            // Waveform inside the bottom of the globe while listening or
            // speaking, bars following the real level.
            if (state == AuraOrbState.SPEAKING || state == AuraOrbState.LISTENING) {
                val bars = 9
                val barWidth = r * 0.045f
                val gap = r * 0.05f
                val totalWidth = bars * barWidth + (bars - 1) * gap
                val baseY = c.y + r * 0.78f
                for (i in 0 until bars) {
                    val centreWeight = 1f - kotlin.math.abs(i - (bars - 1) / 2f) /
                        ((bars - 1) / 2f) * 0.55f
                    val wobble = if (reducedMotion) {
                        0.5f
                    } else {
                        0.5f + 0.5f * sin(t * 2f * PI.toFloat() * 12f + i * 1.1f)
                    }
                    val height = r * (0.05f + energy * 0.22f * centreWeight * wobble)
                    val x = c.x - totalWidth / 2f + i * (barWidth + gap)
                    drawRoundRect(
                        color = look.ring.copy(alpha = 0.85f),
                        topLeft = Offset(x, baseY - height / 2f),
                        size = Size(barWidth, height),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                    )
                }
            }

            // Glass specular sweep, top-left, same language as AuraOrb.
            rotate(degrees = -24f, pivot = c) {
                drawArc(
                    brush = brushes.specular,
                    startAngle = 195f,
                    sweepAngle = 95f,
                    useCenter = false,
                    topLeft = Offset(c.x - r * 0.9f, c.y - r * 0.9f),
                    size = Size(r * 1.8f, r * 1.8f),
                    style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/** A heart centred on the origin, spanning roughly -0.5..0.5 both axes. */
private fun unitHeartPath(): Path = Path().apply {
    moveTo(0f, 0.38f)
    cubicTo(-0.55f, 0.02f, -0.42f, -0.42f, -0.2f, -0.42f)
    cubicTo(-0.07f, -0.42f, 0f, -0.32f, 0f, -0.24f)
    cubicTo(0f, -0.32f, 0.07f, -0.42f, 0.2f, -0.42f)
    cubicTo(0.42f, -0.42f, 0.55f, 0.02f, 0f, 0.38f)
    close()
}

/** Cached brushes for one (look, size) pair — see IrisOrbCharacter. */
private class CharacterOrbBrushes(
    val centre: Offset,
    val globeRadius: Float,
    val glow: Brush,
    val ring: Brush,
    val blushLeft: Brush,
    val blushRight: Brush,
    val mouthGlow: Brush,
    val specular: Brush,
    val heartPath: Path,
)
