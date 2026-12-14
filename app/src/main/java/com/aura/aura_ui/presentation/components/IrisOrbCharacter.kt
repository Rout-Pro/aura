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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

// ============================================================================
// IRIS ORB CHARACTER (v20; funny-reaction chibi since v27) — Home's
// default voice control. Normally the globe holds the approved
// character girl (still artwork, honest animation over it: blush,
// blinks, lip-sync mouth on the real voice level). When the chat
// turns funny, she is replaced for a few seconds by Iris's own
// original dancing chibi (ChibiCharacters.kt): swaying, closed-eye
// smile, deep blush, tongue peeking out, look morphing as she dances
// — hair colour, cat ears, neon bow/clips. Inspired by a reference
// dance the user shared; no copied artwork. State still reads honestly:
// listening leans in with sound arcs, thinking tilts with bouncing
// dots, speaking opens her mouth with the smoothed REAL voice level
// and shows the waveform. Performance follows AuraOrb's rules: one
// quantized clock (~20fps idle, ~60fps active), clock/level read only
// in draw phase, no blur pass, still under reduced motion. Tap
// behaviour and accessibility labels match AuraOrb exactly — the same
// sole voice control. Classic Siri Orb and HUD Reactor remain
// selectable in Character & Wallpaper.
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
private const val CHEEK_LEFT_X = 0.45f
private const val CHEEK_LEFT_Y = 0.545f
private const val CHEEK_RIGHT_X = 0.66f
private const val CHEEK_RIGHT_Y = 0.53f
private const val MOUTH_X = 0.569f
private const val MOUTH_Y = 0.569f
private const val EYE_LEFT_X = 0.456f
private const val EYE_LEFT_Y = 0.506f
private const val EYE_RIGHT_X = 0.644f
private const val EYE_RIGHT_Y = 0.494f

/**
 * Mouth openness 0f..1f for a voice [level] 0f..1f while speaking.
 * A small floor keeps the mouth visibly alive between syllables; the
 * power curve makes quiet speech still read as movement while loud
 * speech opens fully. Monotonic in level — the mouth follows the real
 * amplitude, never a timer.
 */
internal fun lipSyncOpenness(level: Float): Float {
    val l = level.coerceIn(0f, 1f)
    if (l <= 0.02f) return 0.12f
    return (0.15f + 0.85f * l.pow(0.65f)).coerceIn(0f, 1f)
}

/**
 * One smoothing step toward [target]: fast attack so syllable onsets
 * snap the mouth open, slower release so it closes like a mouth, not
 * a switch. Pure so the envelope is unit-testable.
 */
internal fun smoothVoiceLevel(previous: Float, target: Float): Float {
    val t = target.coerceIn(0f, 1f)
    val factor = if (t > previous) 0.45f else 0.22f
    return (previous + (t - previous) * factor).coerceIn(0f, 1f)
}

/**
 * Eyelid closure 0f..1f at time [tSeconds]: a blink every ~3.6s
 * lasting ~0.16s, with an occasional double-blink (every third cycle)
 * so it never feels metronomic. Zero almost everywhere.
 */
internal fun blinkAmount(tSeconds: Float): Float {
    if (tSeconds < 0f) return 0f
    val period = 3.6f
    val cycle = tSeconds % period
    val blinkLen = 0.16f
    fun pulse(at: Float): Float =
        if (at in 0f..blinkLen) sin(at / blinkLen * PI.toFloat()) else 0f
    var amount = pulse(cycle)
    if (floor(tSeconds / period).toInt() % 3 == 2) {
        amount = maxOf(amount, pulse(cycle - 0.30f))
    }
    return amount.coerceIn(0f, 1f)
}

/**
 * Wave-tilt in degrees at time [tSeconds]: she waves in the artwork,
 * so every ~7s the whole character rocks side to side for ~1.4s with
 * a soft envelope — a hello, not a constant sway. Zero between waves.
 */
internal fun waveTiltDegrees(tSeconds: Float): Float {
    if (tSeconds < 0f) return 0f
    val period = 7f
    val cycle = tSeconds % period
    val waveLen = 1.4f
    if (cycle > waveLen) return 0f
    val envelope = sin(cycle / waveLen * PI.toFloat())
    return sin(cycle * 2f * PI.toFloat() * 2.2f) * 3.2f * envelope
}

/** Thinking-dot lift 0f..1f: three dots bounce in sequence. */
internal fun thinkingDotLift(tSeconds: Float, index: Int): Float {
    val phase = (tSeconds * 1.6f - index * 0.22f) % 1f
    val wrapped = if (phase < 0f) phase + 1f else phase
    return sin(wrapped * PI.toFloat()).coerceIn(0f, 1f)
}

/** Plain holder for the smoothed level, mutated in the draw phase. */
private class SmoothedLevel {
    var value: Float = 0f
}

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
    // Funny chat -> dancing chibi, love chat -> heart-eyes close-up;
    // either replaces the normal girl for a few seconds.
    val reactionKind by OrbReaction.kind.collectAsState()
    val funnyReaction = reactionKind == ReactionKind.FUNNY
    val loveReaction = reactionKind == ReactionKind.LOVE
    val coolReaction = reactionKind == ReactionKind.COOL
    val shockReaction = reactionKind == ReactionKind.SHOCK
    val angryReaction = reactionKind == ReactionKind.ANGRY
    val roseReaction = reactionKind == ReactionKind.ROSE
    val shyReaction = reactionKind == ReactionKind.SHY
    val cryReaction = reactionKind == ReactionKind.CRY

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

    // Smoothed real voice level for lip-sync/head-bob, advanced in the
    // behind-globe canvas draw (which runs before the image layer and
    // the overlay canvas read it). Plain field: no recomposition.
    val smoothedLevel = remember { SmoothedLevel() }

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
            // Real amplitude only (v22): the old fake speakPulse timer
            // is gone — engines now publish a real speaking level, and
            // the smoothing envelope shapes it like a mouth.
            smoothedLevel.value = if (reducedMotion) {
                lvl
            } else {
                smoothVoiceLevel(smoothedLevel.value, lvl)
            }
            val energy = smoothedLevel.value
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

        // ── Normal: approved character girl. Funny chat: the dancing
        // morphing chibi reaction takes her place for a few seconds. ──
        if (cryReaction) {
            Canvas(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                val c = brushes.centre
                val r = brushes.globeRadius
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawCryFace(
                        center = c,
                        radius = r,
                        phase = clockState.value * 24f * 1.4f,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else if (roseReaction) {
            Canvas(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                val c = brushes.centre
                val r = brushes.globeRadius
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawRoseChibi(
                        center = c,
                        radius = r,
                        phase = clockState.value * 24f * 1.3f,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else if (shyReaction) {
            Canvas(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                val c = brushes.centre
                val r = brushes.globeRadius
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawShyFace(
                        center = c,
                        radius = r,
                        phase = clockState.value * 24f * 1.3f,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else if (angryReaction) {
            Canvas(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                val c = brushes.centre
                val r = brushes.globeRadius
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawAngryFace(
                        center = c,
                        radius = r,
                        phase = clockState.value * 24f * 1.3f,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else if (shockReaction) {
            Canvas(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                val c = brushes.centre
                val r = brushes.globeRadius
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawShockFace(
                        center = c,
                        radius = r,
                        phase = clockState.value * 24f * 1.5f,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else if (coolReaction) {
            Canvas(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                val c = brushes.centre
                val r = brushes.globeRadius
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawCoolFace(
                        center = c,
                        radius = r,
                        phase = clockState.value * 24f * 1.2f,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else if (loveReaction) {
            Canvas(
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    },
            ) {
                val c = brushes.centre
                val r = brushes.globeRadius
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawLoveFace(
                        center = c,
                        radius = r,
                        phase = clockState.value * 24f * 1.4f,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else if (funnyReaction) {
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
                // Soft pale globe so the chibi pops, glassy at the rim.
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFFFFF4FA), Color(0xFFF3E8FF), Color(0xFFE3D7FF),
                        ),
                        center = Offset(c.x - r * 0.3f, c.y - r * 0.35f),
                        radius = r * 1.45f,
                    ),
                    radius = r, center = c,
                )
                val mood = when (state) {
                    AuraOrbState.LISTENING -> ChibiMood.LISTENING
                    AuraOrbState.PROCESSING -> ChibiMood.THINKING
                    AuraOrbState.SPEAKING -> ChibiMood.SPEAKING
                    AuraOrbState.IDLE, AuraOrbState.ERROR -> ChibiMood.DANCE
                }
                clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - r, c.y - r, c.x + r, c.y + r)) }) {
                    drawDancingChibi(
                        center = c,
                        radius = r,
                        tSec = t * 24f,
                        mood = mood,
                        level = smoothedLevel.value,
                        reducedMotion = reducedMotion,
                    )
                }
            }
        } else {
            Image(
                painter = painterResource(R.drawable.iris_orb_character),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size * 0.84f)
                    .graphicsLayer {
                        val t = clockState.value
                        val tSec = t * 24f
                        val lvl = smoothedLevel.value
                        if (reducedMotion) {
                            translationY = 0f
                            translationX = 0f
                            rotationZ = 0f
                            scaleX = pressScale
                            scaleY = pressScale
                        } else {
                            val breathBob =
                                sin(t * 2f * PI.toFloat() * 4f) * sizePx * 0.011f
                            val speakBob = if (state == AuraOrbState.SPEAKING) {
                                -lvl * sizePx * 0.014f
                            } else {
                                0f
                            }
                            val thinkSway = if (emotion == OrbEmotion.THINKING) {
                                sin(t * 2f * PI.toFloat() * 3f) * sizePx * 0.010f
                            } else {
                                0f
                            }
                            translationY = breathBob + speakBob
                            translationX = thinkSway
                            val tiltAmp = when (emotion) {
                                OrbEmotion.SHY -> 2.4f
                                OrbEmotion.THINKING -> 2.0f
                                OrbEmotion.LISTENING -> 1.6f
                                OrbEmotion.SURPRISED -> 0f
                                else -> 1.2f
                            }
                            val wave = when (emotion) {
                                OrbEmotion.HAPPY, OrbEmotion.SHY ->
                                    waveTiltDegrees(tSec)
                                else -> 0f
                            }
                            val lean = if (emotion == OrbEmotion.LISTENING) {
                                2.2f + lvl * 1.5f
                            } else {
                                0f
                            }
                            rotationZ = sin(t * 2f * PI.toFloat() * 2f) * tiltAmp +
                                wave + lean
                            val swell = 1f + lvl * 0.03f +
                                if (emotion == OrbEmotion.SURPRISED) 0.02f else 0f +
                                if (emotion == OrbEmotion.LISTENING) 0.025f else 0f
                            scaleX = pressScale * swell
                            scaleY = pressScale * swell
                        }
                    }
                    .clip(CircleShape),
            )
        }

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
            val tSec = t * 24f
            val c = brushes.centre
            val r = brushes.globeRadius
            // Smoothed real level, advanced by the behind-globe canvas.
            val energy = smoothedLevel.value

            if (!funnyReaction && !loveReaction && !coolReaction && !shockReaction && !angryReaction && !roseReaction && !shyReaction && !cryReaction) {
                // Blush deepens with emotion and pulses gently.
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
                // Lip-sync mouth on the smoothed REAL voice level.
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
                    val openness = lipSyncOpenness(energy)
                    val mouthW = r * 0.16f * (0.85f + openness * 0.3f)
                    val mouthH = r * 0.13f * openness
                    drawOval(
                        color = Color(0xFF7A2436),
                        topLeft = Offset(mouth.x - mouthW / 2f, mouth.y - mouthH / 2f),
                        size = Size(mouthW, mouthH),
                    )
                    if (openness > 0.3f) {
                        val tongueH = mouthH * 0.45f
                        drawOval(
                            color = Color(0xFFFF8FA8),
                            topLeft = Offset(
                                mouth.x - mouthW * 0.32f,
                                mouth.y + mouthH / 2f - tongueH,
                            ),
                            size = Size(mouthW * 0.64f, tongueH),
                        )
                    }
                    drawOval(
                        color = Color(0xFFE56B8C),
                        topLeft = Offset(mouth.x - mouthW / 2f, mouth.y - mouthH / 2f),
                        size = Size(mouthW, mouthH),
                        style = Stroke(width = r * 0.012f),
                    )
                }
                // Eyelid blinks over the painted eyes.
                if (!reducedMotion && state != AuraOrbState.SPEAKING) {
                    val blink = blinkAmount(tSec)
                    if (blink > 0.02f) {
                        val skin = Color(0xFFFFE7D6)
                        for ((eyeX, eyeY) in listOf(
                            EYE_LEFT_X to EYE_LEFT_Y,
                            EYE_RIGHT_X to EYE_RIGHT_Y,
                        )) {
                            val eye = Offset(
                                c.x + (eyeX - 0.5f) * r * 2f,
                                c.y + (eyeY - 0.5f) * r * 2f,
                            )
                            val eyeW = r * 0.19f
                            val eyeH = r * 0.20f * blink
                            drawOval(
                                color = skin.copy(alpha = 0.96f),
                                topLeft = Offset(eye.x - eyeW / 2f, eye.y - r * 0.10f),
                                size = Size(eyeW, eyeH),
                            )
                            if (blink > 0.45f) {
                                drawArc(
                                    color = Color(0xFF3A2A33).copy(alpha = blink),
                                    startAngle = 15f,
                                    sweepAngle = 150f,
                                    useCenter = false,
                                    topLeft = Offset(eye.x - eyeW / 2f, eye.y - r * 0.10f),
                                    size = Size(eyeW, eyeH),
                                    style = Stroke(
                                        width = r * 0.014f,
                                        cap = StrokeCap.Round,
                                    ),
                                )
                            }
                        }
                    }
                }
            }


            // Thinking: three dots bounce above her head in sequence.
            if (!reducedMotion && emotion == OrbEmotion.THINKING) {
                for (i in 0 until 3) {
                    val lift = thinkingDotLift(tSec, i)
                    drawCircle(
                        color = Color(0xFFB7A6FF).copy(alpha = 0.45f + lift * 0.55f),
                        radius = r * (0.030f + lift * 0.016f),
                        center = Offset(
                            c.x + r * (0.34f + i * 0.17f),
                            c.y - r * 0.78f - lift * r * 0.10f,
                        ),
                    )
                }
            }

            // Listening: sound arcs ripple in from both sides, sized by
            // the real microphone level — she is visibly hearing you.
            if (!reducedMotion && state == AuraOrbState.LISTENING) {
                for (side in listOf(-1f, 1f)) {
                    for (arc in 0 until 2) {
                        val phase = (t * 6f + arc * 0.5f) % 1f
                        val arcR = r * (0.86f + phase * 0.22f)
                        drawArc(
                            color = look.ring.copy(
                                alpha = (1f - phase) * (0.25f + energy * 0.55f),
                            ),
                            startAngle = if (side < 0f) 140f else -40f,
                            sweepAngle = 80f,
                            useCenter = false,
                            topLeft = Offset(c.x - arcR, c.y - arcR),
                            size = Size(arcR * 2f, arcR * 2f),
                            style = Stroke(
                                width = r * 0.020f,
                                cap = StrokeCap.Round,
                            ),
                        )
                    }
                }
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
