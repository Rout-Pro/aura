package com.aura.aura_ui.presence.character

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.presentation.components.rememberReducedMotion
import com.aura.aura_ui.presence.persona.PersonaCatalog
import kotlin.math.PI
import kotlin.math.sin

/**
 * Iris v18 — the Character companion: an original little glass sprite that
 * sits beside the Orb. One luminous rounded body, two eyes that blink, a
 * mouth that follows the voice state, and one small accessory per persona
 * (Butler's bow tie, Dark's hood and crescent, Dost's cap, Ruby's bow,
 * Professional's star pin). Drawn entirely on Canvas — no borrowed
 * character, no image assets. Motion is a gentle bob plus state flourishes;
 * under the system reduced-motion setting it is a still sprite and costs
 * no frames.
 */
@Composable
fun IrisCharacter(
    persona: PersonaStyle,
    state: AuraOrbState,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
    /**
     * Live voice level 0f..1f as [State] (read in draw phase). When given,
     * the speaking mouth follows the real voice — lip-sync feel. Null keeps
     * the original gentle loop, so existing callers are unchanged.
     */
    voiceLevel: androidx.compose.runtime.State<Float>? = null,
) {
    val reducedMotion = rememberReducedMotion()
    val lipSync = androidx.compose.runtime.remember { LipSyncSmoother() }
    val accent = Color(PersonaCatalog.info(persona).accentArgb)
    val name = PersonaCatalog.info(persona).personaName

    val clock: Float = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "irisCharacter")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 4200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "irisCharacterClock",
        )
        value
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "$name companion" },
    ) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        // Bob: calm idle, livelier while listening/speaking.
        val bobAmp = when (state) {
            AuraOrbState.IDLE, AuraOrbState.ERROR -> h * 0.012f
            AuraOrbState.LISTENING -> h * 0.02f
            AuraOrbState.PROCESSING -> h * 0.008f
            AuraOrbState.SPEAKING -> h * 0.028f
        }
        val bob = sin(clock * 2f) * bobAmp
        val bodyR = w * 0.34f
        val bodyCentre = Offset(cx, h * 0.54f + bob)

        // Ground shadow + ambient glow in the persona accent.
        drawOval(
            color = Color.Black.copy(alpha = 0.28f),
            topLeft = Offset(cx - bodyR * 0.72f, h * 0.9f),
            size = Size(bodyR * 1.44f, h * 0.055f),
        )
        drawCircle(accent.copy(alpha = 0.20f), bodyR * 1.55f, bodyCentre)

        // Listening rings / speaking arcs — state reads without text.
        when (state) {
            AuraOrbState.LISTENING -> {
                val pulse = (sin(clock * 3f) * 0.5f + 0.5f)
                drawCircle(
                    color = accent.copy(alpha = 0.35f + 0.3f * pulse),
                    radius = bodyR * (1.18f + 0.1f * pulse),
                    center = bodyCentre,
                    style = Stroke(width = w * 0.016f),
                )
            }
            AuraOrbState.SPEAKING -> {
                for (i in 0..1) {
                    val r = bodyR * (1.16f + i * 0.16f)
                    drawArc(
                        color = accent.copy(alpha = 0.55f - i * 0.2f),
                        startAngle = -52f,
                        sweepAngle = 104f,
                        useCenter = false,
                        topLeft = Offset(bodyCentre.x - r, bodyCentre.y - r),
                        size = Size(r * 2, r * 2),
                        style = Stroke(width = w * 0.018f, cap = StrokeCap.Round),
                    )
                }
            }
            AuraOrbState.PROCESSING -> {
                // Three orbiting thought dots.
                for (i in 0..2) {
                    val a = clock * 1.6f + i * (2f * PI.toFloat() / 3f)
                    drawCircle(
                        color = accent.copy(alpha = 0.85f),
                        radius = w * 0.026f,
                        center = Offset(
                            bodyCentre.x + kotlin.math.cos(a) * bodyR * 1.3f,
                            bodyCentre.y + kotlin.math.sin(a) * bodyR * 0.52f,
                        ),
                    )
                }
            }
            AuraOrbState.IDLE, AuraOrbState.ERROR -> Unit
        }

        // Body: glass sphere, accent-tinted, bright heart upper-left.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.96f),
                    accent.copy(alpha = 0.88f),
                    Color(0xFF141B33),
                ),
                center = Offset(bodyCentre.x - bodyR * 0.35f, bodyCentre.y - bodyR * 0.4f),
                radius = bodyR * 1.65f,
            ),
            radius = bodyR,
            center = bodyCentre,
        )
        // Specular highlight.
        drawOval(
            color = Color.White.copy(alpha = 0.5f),
            topLeft = Offset(bodyCentre.x - bodyR * 0.52f, bodyCentre.y - bodyR * 0.78f),
            size = Size(bodyR * 0.52f, bodyR * 0.3f),
        )

        drawAccessory(persona, accent, bodyCentre, bodyR, w)

        // Face. Eyes blink on a slow cycle; Dark's are half-lidded, Dost's
        // wide, Ruby's soft. Mouth follows the voice state.
        val blinkPhase = (clock % (2f * PI.toFloat())) / (2f * PI.toFloat())
        val blinking = !reducedMotion && blinkPhase in 0.94f..0.985f
        val eyeY = bodyCentre.y - bodyR * 0.08f
        val eyeDx = bodyR * 0.36f
        val eyeR = bodyR * when (persona) {
            PersonaStyle.DOST -> 0.13f
            PersonaStyle.DARK -> 0.095f
            else -> 0.11f
        }
        val lookX = when (state) {
            AuraOrbState.PROCESSING -> sin(clock * 1.6f) * bodyR * 0.08f
            else -> 0f
        }
        listOf(-1f, 1f).forEach { side ->
            val eyeCentre = Offset(bodyCentre.x + side * eyeDx + lookX, eyeY)
            if (blinking) {
                drawLine(
                    color = Color(0xFF10182E),
                    start = Offset(eyeCentre.x - eyeR, eyeCentre.y),
                    end = Offset(eyeCentre.x + eyeR, eyeCentre.y),
                    strokeWidth = w * 0.014f,
                    cap = StrokeCap.Round,
                )
            } else {
                drawCircle(Color(0xFF10182E), eyeR, eyeCentre)
                drawCircle(
                    Color.White, eyeR * 0.36f,
                    Offset(eyeCentre.x - eyeR * 0.3f, eyeCentre.y - eyeR * 0.35f),
                )
                if (persona == PersonaStyle.DARK) {
                    // Heavy lid: a calm, unimpressed line over each eye.
                    drawLine(
                        color = Color(0xFF10182E),
                        start = Offset(eyeCentre.x - eyeR * 1.15f, eyeCentre.y - eyeR * 0.75f),
                        end = Offset(eyeCentre.x + eyeR * 1.15f, eyeCentre.y - eyeR * 0.75f),
                        strokeWidth = w * 0.016f,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        // Blush for the warm personas only.
        if (persona == PersonaStyle.GF || persona == PersonaStyle.DOST) {
            listOf(-1f, 1f).forEach { side ->
                drawOval(
                    color = Color(0xFFFF8FAB).copy(alpha = 0.45f),
                    topLeft = Offset(
                        bodyCentre.x + side * bodyR * 0.58f - bodyR * 0.16f,
                        bodyCentre.y + bodyR * 0.18f,
                    ),
                    size = Size(bodyR * 0.32f, bodyR * 0.18f),
                )
            }
        }
        val mouthY = bodyCentre.y + bodyR * 0.34f
        // Let the lip-sync mouth settle shut whenever Iris is not speaking.
        if (state != AuraOrbState.SPEAKING) lipSync.next(0f, speaking = false)
        when (state) {
            AuraOrbState.SPEAKING -> {
                // Lip-sync: mouth openness from the real voice level when the
                // caller provides it; the old soft loop otherwise. Under
                // reduced motion the mouth rests at a calm half-open instead
                // of chasing every syllable.
                val open = when {
                    reducedMotion -> 0.45f
                    voiceLevel != null -> lipSync.next(voiceLevel.value, speaking = true)
                    else -> 0.5f + 0.5f * sin(clock * 9f)
                }
                drawOval(
                    color = Color(0xFF10182E),
                    topLeft = Offset(
                        cx - bodyR * (0.09f + 0.05f * open),
                        mouthY - bodyR * 0.05f,
                    ),
                    size = Size(
                        bodyR * (0.18f + 0.1f * open),
                        bodyR * (0.06f + 0.2f * open),
                    ),
                )
            }
            AuraOrbState.LISTENING -> {
                // A small attentive "o", swelling a touch with your voice.
                val heard = if (reducedMotion) {
                    0f
                } else {
                    voiceLevel?.value?.coerceIn(0f, 1f) ?: 0f
                }
                drawCircle(
                    Color(0xFF10182E),
                    bodyR * (0.05f + 0.03f * heard),
                    Offset(cx, mouthY),
                )
            }
            AuraOrbState.PROCESSING -> drawLine(
                color = Color(0xFF10182E),
                start = Offset(cx - bodyR * 0.12f, mouthY),
                end = Offset(cx + bodyR * 0.12f, mouthY),
                strokeWidth = w * 0.014f,
                cap = StrokeCap.Round,
            )
            AuraOrbState.IDLE, AuraOrbState.ERROR -> {
                val smile = when (persona) {
                    PersonaStyle.DARK -> 0.06f
                    PersonaStyle.BUTLER -> 0.14f
                    PersonaStyle.DOST, PersonaStyle.GF -> 0.3f
                    else -> 0.22f
                }
                drawArc(
                    color = Color(0xFF10182E),
                    startAngle = 18f,
                    sweepAngle = 144f,
                    useCenter = false,
                    topLeft = Offset(cx - bodyR * 0.24f, mouthY - bodyR * smile),
                    size = Size(bodyR * 0.48f, bodyR * smile * 2f),
                    style = Stroke(width = w * 0.016f, cap = StrokeCap.Round),
                )
            }
        }
    }
}

/** One small original accessory per persona, drawn over the body. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAccessory(
    persona: PersonaStyle,
    accent: Color,
    centre: Offset,
    r: Float,
    canvasW: Float,
) {
    when (persona) {
        PersonaStyle.BUTLER -> {
            // Bow tie under the chin, gold on deep navy.
            val tieY = centre.y + r * 0.82f
            listOf(-1f, 1f).forEach { side ->
                val path = Path().apply {
                    moveTo(centre.x, tieY)
                    lineTo(centre.x + side * r * 0.42f, tieY - r * 0.2f)
                    lineTo(centre.x + side * r * 0.42f, tieY + r * 0.2f)
                    close()
                }
                drawPath(path, Color(0xFF1B2340))
                drawPath(path, accent, style = Stroke(width = canvasW * 0.008f))
            }
            drawCircle(accent, r * 0.1f, Offset(centre.x, tieY))
        }
        PersonaStyle.DARK -> {
            // Hood arc + crescent: deep violet, quiet, no menace.
            drawArc(
                color = Color(0xFF241145),
                startAngle = 155f,
                sweepAngle = 230f,
                useCenter = false,
                topLeft = Offset(centre.x - r * 1.08f, centre.y - r * 1.08f),
                size = Size(r * 2.16f, r * 2.16f),
                style = Stroke(width = r * 0.3f, cap = StrokeCap.Round),
            )
            val moon = Offset(centre.x + r * 0.52f, centre.y - r * 0.78f)
            drawCircle(Color(0xFFE9E4FF), r * 0.15f, moon)
            drawCircle(Color(0xFF241145), r * 0.13f, Offset(moon.x + r * 0.07f, moon.y - r * 0.03f))
        }
        PersonaStyle.DOST -> {
            // Cap worn forwards, brim to the side.
            drawArc(
                color = accent,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(centre.x - r * 0.78f, centre.y - r * 1.12f),
                size = Size(r * 1.56f, r * 1.1f),
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(centre.x + r * 0.3f, centre.y - r * 0.62f),
                size = Size(r * 0.72f, r * 0.16f),
                cornerRadius = CornerRadius(r * 0.08f),
            )
            drawCircle(Color.White, r * 0.09f, Offset(centre.x, centre.y - r * 1.08f))
        }
        PersonaStyle.GF -> {
            // Ruby's bow, top-right.
            val bow = Offset(centre.x + r * 0.55f, centre.y - r * 0.82f)
            listOf(-1f, 1f).forEach { side ->
                drawOval(
                    color = accent,
                    topLeft = Offset(bow.x + side * r * 0.3f - r * 0.3f, bow.y - r * 0.17f),
                    size = Size(r * 0.6f, r * 0.34f),
                )
            }
            drawCircle(Color(0xFFFFD1E3), r * 0.11f, bow)
        }
        PersonaStyle.PROFESSIONAL -> {
            // Small star pin, lower right.
            val pin = Offset(centre.x + r * 0.58f, centre.y + r * 0.52f)
            val path = Path()
            for (i in 0..9) {
                val angle = -PI.toFloat() / 2f + i * PI.toFloat() / 5f
                val rad = if (i % 2 == 0) r * 0.17f else r * 0.075f
                val x = pin.x + kotlin.math.cos(angle) * rad
                val y = pin.y + kotlin.math.sin(angle) * rad
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
            drawPath(path, Color(0xFFFFD166))
        }
        PersonaStyle.STANDARD -> {
            // A single orbiting spark — plain Iris, nothing worn.
            drawCircle(accent, r * 0.07f, Offset(centre.x + r * 0.92f, centre.y - r * 0.55f))
        }
    }
}
