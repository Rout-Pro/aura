package com.aura.aura_ui.presentation.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ============================================================================
// ORB REACTIONS v28 — 21 more original Canvas reactions, inspired by
// references the user shared (no copied artwork). Several references
// were sexualised in the source; every reaction here is a tasteful
// face-focused version (face, hair, expression, hands; modest
// clothing). One parameterised renderer keeps the code maintainable
// and allocation-light: a spec per reaction, shared drawing helpers,
// smooth motion on the existing Orb clocks, still under reduced
// motion. Both Orbs (Home + Chat) draw through [drawOrbReactionFace].
// ============================================================================

private enum class Ear { NONE, CAT, WOLF, HOOD, HORNS }
private enum class HairStyle { LONG, TWINTAIL, BRAID, BUN, MESSY_BUN, SPREAD, PONYTAIL, TWIN_RIBBON }
private enum class EyeStyle { OPEN, HALF, CLOSED, SQUEEZED, SHUT, RUB_ONE, SIDE, DOWN, UP }
private enum class MouthStyle { SMILE, SMIRK, POUT, WAVY, YAWN, WAIL, SMALL, FLAT, TONGUE, CALM, OPEN_SMILE }
private enum class HandStyle { NONE, FISTS_HAIR, FOLDED, PAWS, CLUTCH, DANCE, UMBRELLA }
private enum class Scene { PLAIN, STARS, DESK, SUNSET, GOLDEN, CINEMA, PASTEL, CAFE, RAIN, PILLOW, HEARTS }

private data class ReactionSpec(
    val bg: List<Color>,
    val hair: Color,
    val hairShade: Color,
    val eye: Color,
    val eye2: Color = eye,
    val ear: Ear = Ear.NONE,
    val hairStyle: HairStyle = HairStyle.LONG,
    val eyes: EyeStyle = EyeStyle.OPEN,
    val mouth: MouthStyle = MouthStyle.SMILE,
    val hands: HandStyle = HandStyle.NONE,
    val scene: Scene = Scene.PLAIN,
    val outfit: Color = Color(0xFF3A3F55),
    val blush: Float = 0.8f,
    val tiltBase: Float = 0f,
    val brow: Int = 0, // 0 soft, 1 worried, 2 angry, 3 flat
    val scarf: Boolean = false,
    val pajama: Boolean = false,
    val hoodie: Boolean = false,
    val choker: Boolean = false,
    val tail: Boolean = false,
    val spadeTail: Boolean = false,
    val angerVein: Boolean = false,
    val steam: Boolean = false,
    val sweat: Boolean = false,
    val fang: Boolean = false,
    val bounce: Boolean = false,
    val dance: Boolean = false,
    val tremble: Boolean = false,
    val slowBlink: Boolean = false,
    val centrePart: Boolean = false,
)

private val SKIN = Color(0xFFFFE3D0)
private val INK = Color(0xFF33202B)

private fun specFor(kind: ReactionKind): ReactionSpec? = when (kind) {
    // 1. Frustrated: silver hair, wolf ears, blue scarf, fists in hair.
    ReactionKind.FRUSTRATED -> ReactionSpec(
        bg = listOf(Color(0xFFE8EEF7), Color(0xFFC9D6EA), Color(0xFFA9BEE0)),
        hair = Color(0xFFF0F0F5), hairShade = Color(0xFFCFCFDE),
        eye = Color(0xFF5B7FA6), ear = Ear.WOLF,
        eyes = EyeStyle.SQUEEZED, mouth = MouthStyle.WAVY,
        hands = HandStyle.FISTS_HAIR, outfit = Color(0xFF4A6FA5),
        blush = 0.9f, brow = 2, scarf = true, steam = true,
    )
    // 2. Sleepy / good-night: cat ears, moon-star pajamas, yawn, fang.
    ReactionKind.SLEEPY -> ReactionSpec(
        bg = listOf(Color(0xFF1B2340), Color(0xFF121830), Color(0xFF0B0F22)),
        hair = Color(0xFFF2F0FA), hairShade = Color(0xFFD9D2EE),
        eye = Color(0xFF7A6FD0), ear = Ear.CAT, scene = Scene.STARS,
        eyes = EyeStyle.CLOSED, mouth = MouthStyle.YAWN,
        outfit = Color(0xFFA8C8EC), blush = 0.8f, pajama = true, fang = true,
    )
    // 3. Angry: black hair, cream cat-ear hoodie, folded arms, puffed cheeks.
    ReactionKind.MAD -> ReactionSpec(
        bg = listOf(Color(0xFFFFF1E3), Color(0xFFFFDFC4), Color(0xFFF5C69A)),
        hair = Color(0xFF1D1A24), hairShade = Color(0xFF2E2A38),
        eye = Color(0xFF8A4B2A), ear = Ear.HOOD,
        eyes = EyeStyle.SHUT, mouth = MouthStyle.POUT,
        hands = HandStyle.FOLDED, outfit = Color(0xFFF3E5CE),
        blush = 1f, brow = 2, hoodie = true, angerVein = true, steam = true,
    )
    // 4. Study-stress: desk, math symbols, red-X paper, wailing.
    ReactionKind.STUDY -> ReactionSpec(
        bg = listOf(Color(0xFFFFF6E0), Color(0xFFFFE9BE), Color(0xFFF7D894)),
        hair = Color(0xFF4A2E22), hairShade = Color(0xFF38221A),
        eye = Color(0xFF6B3A2A), scene = Scene.DESK,
        eyes = EyeStyle.SQUEEZED, mouth = MouthStyle.WAIL,
        outfit = Color(0xFF7A9E7E), blush = 0.7f, brow = 2, angerVein = true,
    )
    // 5. Sad/calm: pink twin-tails, half-lidded, sunset glow (face only).
    ReactionKind.SAD_CALM -> ReactionSpec(
        bg = listOf(Color(0xFF3A2438), Color(0xFF241826), Color(0xFF140E18)),
        hair = Color(0xFFF2A7C3), hairShade = Color(0xFFD97FA3),
        eye = Color(0xFFE85D75), hairStyle = HairStyle.TWINTAIL,
        scene = Scene.SUNSET, eyes = EyeStyle.HALF, mouth = MouthStyle.CALM,
        outfit = Color(0xFF4A3049), blush = 0.55f, slowBlink = true,
    )
    // 6. Romantic teasing: salmon braid, amber eyes, smirk, golden hour.
    ReactionKind.ROMANTIC_TEASE -> ReactionSpec(
        bg = listOf(Color(0xFFFFE8C9), Color(0xFFF7C98B), Color(0xFFE8A45C)),
        hair = Color(0xFFF0A58E), hairShade = Color(0xFFD97F63),
        eye = Color(0xFFD98A2B), hairStyle = HairStyle.BRAID,
        scene = Scene.GOLDEN, eyes = EyeStyle.HALF, mouth = MouthStyle.SMIRK,
        outfit = Color(0xFF8A4B3A), blush = 0.95f, tiltBase = 6f,
    )
    // 7. Sulky pout: long black hair, red eyes, sage hoodie.
    ReactionKind.SULKY -> ReactionSpec(
        bg = listOf(Color(0xFFE6EFE4), Color(0xFFCBDCC6), Color(0xFFA9C4A2)),
        hair = Color(0xFF17141F), hairShade = Color(0xFF262033),
        eye = Color(0xFFE83A4D), eyes = EyeStyle.OPEN, mouth = MouthStyle.POUT,
        outfit = Color(0xFF9DB89A), blush = 0.95f, hoodie = true, brow = 1,
    )
    // 8. Good-morning: cat ears, rubbing one eye, sleepy blush (face only).
    ReactionKind.MORNING -> ReactionSpec(
        bg = listOf(Color(0xFFFFF3D6), Color(0xFFFFE0A8), Color(0xFFF7C873)),
        hair = Color(0xFF1D1A24), hairShade = Color(0xFF2E2A38),
        eye = Color(0xFFE83A4D), ear = Ear.CAT, scene = Scene.GOLDEN,
        eyes = EyeStyle.RUB_ONE, mouth = MouthStyle.SMALL,
        outfit = Color(0xFFF2C14E), blush = 1f, tiltBase = -4f,
    )
    // 9. Playful teasing: silver twin-tails, ribbons, tongue out, choker.
    ReactionKind.PLAYFUL -> ReactionSpec(
        bg = listOf(Color(0xFFF3E8FF), Color(0xFFE3D0FF), Color(0xFFC9A8F5)),
        hair = Color(0xFFF2F0FA), hairShade = Color(0xFFD9D2EE),
        eye = Color(0xFF8A7FE8), hairStyle = HairStyle.TWIN_RIBBON,
        scene = Scene.HEARTS, eyes = EyeStyle.HALF, mouth = MouthStyle.TONGUE,
        outfit = Color(0xFF3A2A4A), blush = 1f, tiltBase = 7f, choker = true,
    )
    // 10. Sleepy shy: hair spread on pillow, mismatched eyes (face only).
    ReactionKind.SLEEPY_SHY -> ReactionSpec(
        bg = listOf(Color(0xFF2A2440), Color(0xFF1D1830), Color(0xFF120E20)),
        hair = Color(0xFF17141F), hairShade = Color(0xFF262033),
        eye = Color(0xFFF2B84B), eye2 = Color(0xFFE83A4D),
        hairStyle = HairStyle.SPREAD, scene = Scene.PILLOW,
        eyes = EyeStyle.HALF, mouth = MouthStyle.SMALL,
        outfit = Color(0xFF5B4A7A), blush = 0.95f, slowBlink = true,
    )
    // 11. Aloof/serious: cat ears, fluffy tail, unimpressed side-down gaze.
    ReactionKind.ALOOF -> ReactionSpec(
        bg = listOf(Color(0xFF2A3248), Color(0xFF1A2033), Color(0xFF10141F)),
        hair = Color(0xFF17141F), hairShade = Color(0xFF262033),
        eye = Color(0xFF8FA3BF), ear = Ear.CAT,
        eyes = EyeStyle.DOWN, mouth = MouthStyle.FLAT,
        outfit = Color(0xFF23202B), blush = 0.35f, brow = 3, tail = true,
    )
    // 12. Shy selfie: looking up flustered, heavy blush (face only).
    ReactionKind.SHY_SELFIE -> ReactionSpec(
        bg = listOf(Color(0xFFFFE3F1), Color(0xFFFFC4DE), Color(0xFFF59EC4)),
        hair = Color(0xFF17141F), hairShade = Color(0xFF262033),
        eye = Color(0xFFE83A4D), scene = Scene.HEARTS,
        eyes = EyeStyle.UP, mouth = MouthStyle.SMALL,
        outfit = Color(0xFFFF8FA8), blush = 1f, brow = 1, tiltBase = -3f,
    )
    // 13. Cat-paw playful: grey ears, paws beside cheeks, black nails.
    ReactionKind.CAT_PAW -> ReactionSpec(
        bg = listOf(Color(0xFFE3F2FD), Color(0xFFBBDEFB), Color(0xFF90CAF9)),
        hair = Color(0xFFF2F0FA), hairShade = Color(0xFFD9D2EE),
        eye = Color(0xFF57A8E8), ear = Ear.CAT,
        eyes = EyeStyle.HALF, mouth = MouthStyle.SMALL,
        hands = HandStyle.PAWS, outfit = Color(0xFF3A3F55),
        blush = 0.95f, tiltBase = 4f,
    )
    // 14. Startled/gasp: blue-grey eyes, sweat drop, clutching hair, cinema.
    ReactionKind.STARTLED -> ReactionSpec(
        bg = listOf(Color(0xFF2E2A4A), Color(0xFF1E1B33), Color(0xFF12101F)),
        hair = Color(0xFF3A2418), hairShade = Color(0xFF2A1A10),
        eye = Color(0xFF6B8FBF), scene = Scene.CINEMA,
        eyes = EyeStyle.OPEN, mouth = MouthStyle.FLAT,
        hands = HandStyle.CLUTCH, outfit = Color(0xFF8A6FA8),
        blush = 1f, brow = 1, sweat = true, tremble = true, centrePart = true,
    )
    // 15. Shy sideways: pale-blonde messy bun, green eyes looking away.
    ReactionKind.SHY_SIDE -> ReactionSpec(
        bg = listOf(Color(0xFFF5EDE0), Color(0xFFE8DCC8), Color(0xFFD9C8A8)),
        hair = Color(0xFFF6E3B4), hairShade = Color(0xFFE8C98A),
        eye = Color(0xFF5B9E6B), hairStyle = HairStyle.MESSY_BUN,
        eyes = EyeStyle.SIDE, mouth = MouthStyle.FLAT,
        outfit = Color(0xFFF2A7C3), blush = 1f, brow = 1, tiltBase = 5f,
    )
    // 16. Coy soft: dark hair, red eyes, half-lidded, warm light (face only).
    ReactionKind.COY -> ReactionSpec(
        bg = listOf(Color(0xFFFFF0D6), Color(0xFFF7DCAC), Color(0xFFEBC27E)),
        hair = Color(0xFF1E2A24), hairShade = Color(0xFF2E4038),
        eye = Color(0xFFE83A4D), scene = Scene.GOLDEN,
        eyes = EyeStyle.HALF, mouth = MouthStyle.CALM,
        outfit = Color(0xFFF5F0E6), blush = 1f, tiltBase = 3f, slowBlink = true,
    )
    // 17. Bouncing toward camera: brown hair, red top, pastel shapes.
    ReactionKind.BOUNCE -> ReactionSpec(
        bg = listOf(Color(0xFFFFFFFF), Color(0xFFFFF0F5), Color(0xFFFFE3EC)),
        hair = Color(0xFF4A2C22), hairShade = Color(0xFF38201A),
        eye = Color(0xFFA85B4A), scene = Scene.PASTEL,
        eyes = EyeStyle.OPEN, mouth = MouthStyle.CALM,
        outfit = Color(0xFFC22A4A), blush = 0.8f, bounce = true,
    )
    // 18. Dance: platinum-gold hair, ponytail, amber eyes, cafe glow.
    ReactionKind.DANCE -> ReactionSpec(
        bg = listOf(Color(0xFFFFE8C9), Color(0xFFF2C98B), Color(0xFFD98A4B)),
        hair = Color(0xFFF7ECD2), hairShade = Color(0xFFF2C14E),
        eye = Color(0xFFD98A2B), hairStyle = HairStyle.PONYTAIL,
        scene = Scene.CAFE, eyes = EyeStyle.OPEN, mouth = MouthStyle.OPEN_SMILE,
        hands = HandStyle.DANCE, outfit = Color(0xFFF3E5CE),
        blush = 0.9f, dance = true,
    )
    // 19. Demon confident teasing: silver hair, horns, spade tail (modest).
    ReactionKind.DEMON -> ReactionSpec(
        bg = listOf(Color(0xFFF7E3C9), Color(0xFFEBC98B), Color(0xFFC99A5B)),
        hair = Color(0xFFF2F0FA), hairShade = Color(0xFFD9D2EE),
        eye = Color(0xFFE83A4D), ear = Ear.HORNS,
        eyes = EyeStyle.HALF, mouth = MouthStyle.SMIRK,
        outfit = Color(0xFF2E2A38), blush = 0.6f, tiltBase = 6f,
        spadeTail = true, choker = true,
    )
    // 20. Romantic calm: teal-streak hair, side bun, looking up, evening.
    ReactionKind.ROMANTIC -> ReactionSpec(
        bg = listOf(Color(0xFFFFE8C9), Color(0xFFD9B98A), Color(0xFF8A6F8E)),
        hair = Color(0xFF2A2226), hairShade = Color(0xFF2E7A7A),
        eye = Color(0xFF2E9E8A), hairStyle = HairStyle.BUN,
        scene = Scene.GOLDEN, eyes = EyeStyle.UP, mouth = MouthStyle.CALM,
        outfit = Color(0xFFF5F0E6), blush = 0.7f, slowBlink = true,
    )
    // 21. Rainy sad: blonde braid, violet downcast eyes, umbrella, rain.
    ReactionKind.RAINY -> ReactionSpec(
        bg = listOf(Color(0xFF8FA8BF), Color(0xFF5B7A99), Color(0xFF3A5570)),
        hair = Color(0xFFF6E3B4), hairShade = Color(0xFFE8C98A),
        eye = Color(0xFF8A6FD0), hairStyle = HairStyle.BRAID,
        scene = Scene.RAIN, eyes = EyeStyle.DOWN, mouth = MouthStyle.FLAT,
        hands = HandStyle.UMBRELLA, outfit = Color(0xFF3A5A7A),
        blush = 0.5f, brow = 1, tiltBase = -5f,
    )
    else -> null
}

/**
 * Draw any reaction face (v27 kinds delegate to their original
 * drawings; v28 kinds use the parameterised renderer). FUNNY is not
 * handled here — each Orb keeps its own dance chibi for it.
 */
fun DrawScope.drawOrbReactionFace(
    kind: ReactionKind,
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    when (kind) {
        ReactionKind.LOVE -> drawLoveFace(center, radius, phase, reducedMotion)
        ReactionKind.COOL -> drawCoolFace(center, radius, phase, reducedMotion)
        ReactionKind.SHOCK -> drawShockFace(center, radius, phase, reducedMotion)
        ReactionKind.ANGRY -> drawAngryFace(center, radius, phase, reducedMotion)
        ReactionKind.ROSE -> drawRoseChibi(center, radius, phase, reducedMotion)
        ReactionKind.SHY -> drawShyFace(center, radius, phase, reducedMotion)
        ReactionKind.CRY -> drawCryFace(center, radius, phase, reducedMotion)
        else -> specFor(kind)?.let { drawSpecReaction(it, center, radius, phase, reducedMotion) }
    }
}

private fun DrawScope.v28Blush(faceC: Offset, faceR: Float, strength: Float) {
    for (side in listOf(-1f, 1f)) {
        val c = Offset(faceC.x + side * faceR * 0.56f, faceC.y + faceR * 0.34f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFF6FA5).copy(alpha = 0.75f * strength),
                    Color.Transparent,
                ),
                center = c, radius = faceR * 0.30f,
            ),
            radius = faceR * 0.30f, center = c,
        )
    }
}

private fun DrawScope.heartShape(c: Offset, s: Float, color: Color, alpha: Float) {
    withTransform({ translate(c.x, c.y); scale(s, s, Offset.Zero) }) {
        val heart = Path().apply {
            moveTo(0f, 0.38f)
            cubicTo(-0.55f, 0.02f, -0.42f, -0.42f, -0.2f, -0.42f)
            cubicTo(-0.07f, -0.42f, 0f, -0.32f, 0f, -0.24f)
            cubicTo(0f, -0.32f, 0.07f, -0.42f, 0.2f, -0.42f)
            cubicTo(0.42f, -0.42f, 0.55f, 0.02f, 0f, 0.38f)
            close()
        }
        drawPath(heart, color, alpha = alpha)
    }
}

private fun DrawScope.starShape(c: Offset, s: Float, color: Color, alpha: Float) {
    val path = Path()
    for (i in 0 until 8) {
        val a = i * PI.toFloat() / 4f - PI.toFloat() / 2f
        val r = if (i % 2 == 0) s else s * 0.42f
        val x = c.x + cos(a) * r
        val y = c.y + sin(a) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path, color, alpha = alpha)
}

private fun DrawScope.drawScene(spec: ReactionSpec, center: Offset, radius: Float, p: Float) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = spec.bg,
            center = Offset(center.x, center.y - radius * 0.3f),
            radius = radius * 1.35f,
        ),
        radius = radius, center = center,
    )
    when (spec.scene) {
        Scene.PLAIN -> Unit
        Scene.STARS -> {
            // Crescent moon top-right + twinkling stars.
            val moon = Offset(center.x + radius * 0.62f, center.y - radius * 0.62f)
            drawCircle(Color(0xFFFFE9A8), radius * 0.16f, moon)
            drawCircle(spec.bg[0], radius * 0.14f,
                Offset(moon.x + radius * 0.07f, moon.y - radius * 0.04f))
            for (i in 0 until 14) {
                val lane = (i * 0.618f) % 1f
                val x = center.x + (lane - 0.5f) * radius * 1.8f
                val y = center.y + (((i * 0.37f) % 1f) - 0.5f) * radius * 1.8f
                val tw = 0.4f + 0.6f * abs(sin(p * 1.5f + i * 1.7f))
                starShape(Offset(x, y), radius * 0.035f, Color.White, tw * 0.9f)
            }
        }
        Scene.DESK -> {
            // Floating math symbols (drawn, not text): divide, multiply, ?
            val sym = Color(0xFF8A5A2B)
            for (i in 0 until 6) {
                val lane = (i * 0.618f) % 1f
                val rise = ((p * 0.16f) + i * 0.31f) % 1f
                val x = center.x + (lane - 0.5f) * radius * 1.65f
                val y = center.y + radius * 0.55f - rise * radius * 1.5f
                val s = radius * 0.07f
                val alpha = sin(rise * PI.toFloat()).coerceIn(0f, 1f)
                when (i % 3) {
                    0 -> { // divide
                        drawLine(sym.copy(alpha = alpha),
                            Offset(x - s, y), Offset(x + s, y),
                            strokeWidth = radius * 0.025f, cap = StrokeCap.Round)
                        drawCircle(sym.copy(alpha = alpha), radius * 0.022f,
                            Offset(x, y - s * 0.75f))
                        drawCircle(sym.copy(alpha = alpha), radius * 0.022f,
                            Offset(x, y + s * 0.75f))
                    }
                    1 -> { // multiply
                        drawLine(sym.copy(alpha = alpha),
                            Offset(x - s * 0.7f, y - s * 0.7f),
                            Offset(x + s * 0.7f, y + s * 0.7f),
                            strokeWidth = radius * 0.025f, cap = StrokeCap.Round)
                        drawLine(sym.copy(alpha = alpha),
                            Offset(x + s * 0.7f, y - s * 0.7f),
                            Offset(x - s * 0.7f, y + s * 0.7f),
                            strokeWidth = radius * 0.025f, cap = StrokeCap.Round)
                    }
                    else -> { // question mark
                        drawArc(sym.copy(alpha = alpha),
                            startAngle = 180f, sweepAngle = 270f, useCenter = false,
                            topLeft = Offset(x - s * 0.6f, y - s),
                            size = Size(s * 1.2f, s * 1.2f),
                            style = Stroke(width = radius * 0.025f, cap = StrokeCap.Round))
                        drawCircle(sym.copy(alpha = alpha), radius * 0.025f,
                            Offset(x, y + s * 0.75f))
                    }
                }
            }
        }
        Scene.SUNSET -> {
            // Warm sunset glow low behind her.
            val glowC = Offset(center.x, center.y + radius * 0.55f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFF9E5C).copy(alpha = 0.85f),
                        Color(0xFFFF6FA5).copy(alpha = 0.35f),
                        Color.Transparent,
                    ),
                    center = glowC, radius = radius * 1.1f,
                ),
                radius = radius * 1.1f, center = glowC,
            )
            drawCircle(Color(0xFFFFC98B).copy(alpha = 0.9f), radius * 0.20f,
                Offset(center.x - radius * 0.55f, center.y + radius * 0.42f))
        }
        Scene.GOLDEN -> {
            val glowC = Offset(center.x - radius * 0.4f, center.y - radius * 0.35f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE9A8).copy(alpha = 0.8f), Color.Transparent,
                    ),
                    center = glowC, radius = radius * 1.15f,
                ),
                radius = radius * 1.15f, center = glowC,
            )
            for (i in 0 until 8) {
                val lane = (i * 0.618f) % 1f
                val rise = ((p * 0.14f) + i * 0.29f) % 1f
                val x = center.x + (lane - 0.5f) * radius * 1.7f
                val y = center.y + radius * 0.8f - rise * radius * 1.7f
                val alpha = sin(rise * PI.toFloat()).coerceIn(0f, 1f) * 0.8f
                starShape(Offset(x, y), radius * 0.04f, Color(0xFFFFD97A), alpha)
            }
        }
        Scene.CINEMA -> {
            // Dim red cinema seat backs along the bottom.
            for (row in 0..1) {
                val y = center.y + radius * (0.52f + row * 0.30f)
                val seatW = radius * 0.42f
                for (i in -2..2) {
                    val x = center.x + i * seatW * 1.08f + row * radius * 0.1f
                    drawRoundRect(
                        color = if (row == 0) Color(0xFF6E2438) else Color(0xFF8A2F47),
                        topLeft = Offset(x - seatW / 2f, y),
                        size = Size(seatW, radius * 0.34f),
                        cornerRadius = CornerRadius(radius * 0.09f, radius * 0.09f),
                    )
                }
            }
        }
        Scene.PASTEL -> {
            val tri = Path().apply {
                moveTo(center.x - radius, center.y - radius * 0.2f)
                lineTo(center.x - radius * 0.35f, center.y - radius)
                lineTo(center.x - radius * 0.35f, center.y + radius * 0.35f)
                close()
            }
            drawPath(tri, Color(0xFFFFD1E3).copy(alpha = 0.85f))
            drawCircle(Color(0xFFBBDEFB), radius * 0.09f,
                Offset(center.x + radius * 0.68f, center.y - radius * 0.66f))
            drawCircle(Color(0xFFFFF0C9), radius * 0.13f,
                Offset(center.x + radius * 0.72f, center.y + radius * 0.55f))
        }
        Scene.CAFE -> {
            // Warm cafe windows + sofa hints.
            for (side in listOf(-1f, 1f)) {
                drawRoundRect(
                    color = Color(0xFFFFF3D6).copy(alpha = 0.75f),
                    topLeft = Offset(
                        center.x + side * radius * 0.72f - radius * 0.20f,
                        center.y - radius * 0.85f,
                    ),
                    size = Size(radius * 0.40f, radius * 0.95f),
                    cornerRadius = CornerRadius(radius * 0.06f, radius * 0.06f),
                )
                drawRoundRect(
                    color = Color(0xFFB85C33).copy(alpha = 0.85f),
                    topLeft = Offset(
                        center.x + side * radius * 0.78f - radius * 0.24f,
                        center.y + radius * 0.42f,
                    ),
                    size = Size(radius * 0.48f, radius * 0.42f),
                    cornerRadius = CornerRadius(radius * 0.10f, radius * 0.10f),
                )
            }
            for (i in 0 until 6) {
                val lane = (i * 0.618f) % 1f
                val rise = ((p * 0.18f) + i * 0.33f) % 1f
                val x = center.x + (lane - 0.5f) * radius * 1.6f
                val y = center.y + radius * 0.8f - rise * radius * 1.6f
                val alpha = sin(rise * PI.toFloat()).coerceIn(0f, 1f) * 0.7f
                starShape(Offset(x, y), radius * 0.035f, Color(0xFFFFE9A8), alpha)
            }
        }
        Scene.RAIN -> {
            // Hydrangea clusters in the lower corners (rain drawn later).
            for (side in listOf(-1f, 1f)) {
                for (i in 0 until 7) {
                    val a = i * 2.4f
                    val hx = center.x + side * radius * 0.78f + cos(a) * radius * 0.13f
                    val hy = center.y + radius * 0.72f + sin(a) * radius * 0.11f
                    drawCircle(
                        if (i % 2 == 0) Color(0xFF7AA8E8) else Color(0xFFB79CFF),
                        radius * 0.075f, Offset(hx, hy),
                    )
                }
            }
        }
        Scene.PILLOW -> {
            drawRoundRect(
                color = Color(0xFFF5F0FA),
                topLeft = Offset(center.x - radius * 0.92f, center.y - radius * 0.55f),
                size = Size(radius * 1.84f, radius * 1.35f),
                cornerRadius = CornerRadius(radius * 0.30f, radius * 0.30f),
            )
            drawRoundRect(
                color = Color(0xFFE3D7F5),
                topLeft = Offset(center.x - radius * 0.92f, center.y + radius * 0.45f),
                size = Size(radius * 1.84f, radius * 0.35f),
                cornerRadius = CornerRadius(radius * 0.17f, radius * 0.17f),
            )
        }
        Scene.HEARTS -> {
            for (i in 0 until 8) {
                val lane = (i * 0.618f) % 1f
                val rise = ((p * 0.20f) + i * 0.37f) % 1f
                val x = center.x + (lane - 0.5f) * radius * 1.7f +
                    sin(p + i * 1.9f) * radius * 0.04f
                val y = center.y + radius * 0.85f - rise * radius * 1.8f
                val alpha = sin(rise * PI.toFloat()).coerceIn(0f, 1f) * 0.75f
                heartShape(Offset(x, y), radius * (0.05f + (i % 3) * 0.018f),
                    Color(0xFFFF5CA8), alpha)
            }
        }
    }
}

private fun DrawScope.drawEars(spec: ReactionSpec, faceC: Offset, faceR: Float) {
    when (spec.ear) {
        Ear.NONE -> Unit
        Ear.CAT, Ear.WOLF -> {
            val outer = if (spec.ear == Ear.WOLF) Color(0xFF9AA3B5) else spec.hair
            val inner = if (spec.ear == Ear.WOLF) Color(0xFFD9DEE8) else Color(0xFFFFB3D9)
            val tall = if (spec.ear == Ear.WOLF) 0.78f else 0.62f
            for (side in listOf(-1f, 1f)) {
                val baseX = faceC.x + side * faceR * 0.60f
                val baseY = faceC.y - faceR * 0.78f
                val ear = Path().apply {
                    moveTo(baseX - faceR * 0.34f, baseY + faceR * 0.20f)
                    lineTo(baseX + side * faceR * 0.08f, baseY - faceR * tall)
                    lineTo(baseX + faceR * 0.38f, baseY + faceR * 0.12f)
                    close()
                }
                drawPath(ear, outer)
                val innerEar = Path().apply {
                    moveTo(baseX - faceR * 0.15f, baseY + faceR * 0.08f)
                    lineTo(baseX + side * faceR * 0.07f, baseY - faceR * tall * 0.55f)
                    lineTo(baseX + faceR * 0.19f, baseY + faceR * 0.03f)
                    close()
                }
                drawPath(innerEar, inner)
            }
        }
        Ear.HOOD -> {
            // Cream hood arc over the hair + hood cat ears.
            for (side in listOf(-1f, 1f)) {
                val baseX = faceC.x + side * faceR * 0.62f
                val baseY = faceC.y - faceR * 0.88f
                val ear = Path().apply {
                    moveTo(baseX - faceR * 0.30f, baseY + faceR * 0.22f)
                    lineTo(baseX + side * faceR * 0.06f, baseY - faceR * 0.48f)
                    lineTo(baseX + faceR * 0.34f, baseY + faceR * 0.14f)
                    close()
                }
                drawPath(ear, spec.outfit)
                val innerEar = Path().apply {
                    moveTo(baseX - faceR * 0.13f, baseY + faceR * 0.10f)
                    lineTo(baseX + side * faceR * 0.05f, baseY - faceR * 0.26f)
                    lineTo(baseX + faceR * 0.17f, baseY + faceR * 0.05f)
                    close()
                }
                drawPath(innerEar, Color(0xFFFFB3D9))
            }
            drawArc(
                color = spec.outfit,
                startAngle = 180f, sweepAngle = 180f, useCenter = false,
                topLeft = Offset(faceC.x - faceR * 1.06f, faceC.y - faceR * 1.30f),
                size = Size(faceR * 2.12f, faceR * 1.85f),
                style = Stroke(width = faceR * 0.20f, cap = StrokeCap.Round),
            )
        }
        Ear.HORNS -> {
            for (side in listOf(-1f, 1f)) {
                val base = Offset(faceC.x + side * faceR * 0.58f, faceC.y - faceR * 0.82f)
                val horn = Path().apply {
                    moveTo(base.x - faceR * 0.16f, base.y + faceR * 0.14f)
                    quadraticTo(
                        base.x + side * faceR * 0.34f, base.y - faceR * 0.30f,
                        base.x + side * faceR * 0.30f, base.y - faceR * 0.72f,
                    )
                    quadraticTo(
                        base.x + side * faceR * 0.02f, base.y - faceR * 0.34f,
                        base.x + faceR * 0.18f, base.y + faceR * 0.16f,
                    )
                    close()
                }
                drawPath(horn, Color(0xFF23202B))
            }
        }
    }
}

private fun DrawScope.drawEye(
    spec: ReactionSpec,
    ex: Float,
    eyeY: Float,
    faceR: Float,
    side: Float,
    p: Float,
) {
    val iris = if (side < 0f) spec.eye else spec.eye2
    // Blink: brief periodic close; slow blink eases half-lidded eyes.
    val blink = if (spec.slowBlink) {
        0.55f + 0.45f * sin(p * 0.9f)
    } else if (sin(p * 2.3f) > 0.975f) {
        0.12f
    } else {
        1f
    }
    when (spec.eyes) {
        EyeStyle.CLOSED -> {
            drawArc(
                color = INK, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(ex - faceR * 0.18f, eyeY - faceR * 0.13f),
                size = Size(faceR * 0.36f, faceR * 0.28f),
                style = Stroke(width = faceR * 0.065f, cap = StrokeCap.Round),
            )
        }
        EyeStyle.SHUT -> {
            drawArc(
                color = INK, startAngle = 15f, sweepAngle = 150f, useCenter = false,
                topLeft = Offset(ex - faceR * 0.18f, eyeY - faceR * 0.16f),
                size = Size(faceR * 0.36f, faceR * 0.26f),
                style = Stroke(width = faceR * 0.065f, cap = StrokeCap.Round),
            )
        }
        EyeStyle.SQUEEZED -> {
            // "><" squeezed-shut chevrons.
            val dir = if (side < 0f) 1f else -1f
            val w = faceR * 0.17f
            val h = faceR * 0.16f
            drawLine(INK, Offset(ex - dir * w, eyeY - h), Offset(ex + dir * w, eyeY),
                strokeWidth = faceR * 0.065f, cap = StrokeCap.Round)
            drawLine(INK, Offset(ex + dir * w, eyeY), Offset(ex - dir * w, eyeY + h),
                strokeWidth = faceR * 0.065f, cap = StrokeCap.Round)
        }
        EyeStyle.RUB_ONE -> {
            if (side < 0f) {
                // Rubbed eye: closed arc (hand drawn over it later).
                drawArc(
                    color = INK, startAngle = 15f, sweepAngle = 150f, useCenter = false,
                    topLeft = Offset(ex - faceR * 0.18f, eyeY - faceR * 0.16f),
                    size = Size(faceR * 0.36f, faceR * 0.26f),
                    style = Stroke(width = faceR * 0.065f, cap = StrokeCap.Round),
                )
            } else {
                drawOpenEye(iris, ex, eyeY, faceR, blink, 0f, 0f)
            }
        }
        else -> {
            val lookX = when (spec.eyes) {
                EyeStyle.SIDE -> faceR * 0.07f
                EyeStyle.DOWN -> faceR * 0.04f
                else -> 0f
            }
            val lookY = when (spec.eyes) {
                EyeStyle.DOWN -> faceR * 0.07f
                EyeStyle.UP -> -faceR * 0.06f
                else -> 0f
            }
            val openAmt = when (spec.eyes) {
                EyeStyle.HALF, EyeStyle.DOWN -> 0.55f * blink.coerceAtLeast(0.35f)
                else -> blink
            }
            drawOpenEye(iris, ex, eyeY, faceR, openAmt, lookX, lookY)
            if (spec.eyes == EyeStyle.HALF || spec.eyes == EyeStyle.DOWN) {
                // Heavy upper lid line.
                drawArc(
                    color = INK, startAngle = 195f, sweepAngle = 150f, useCenter = false,
                    topLeft = Offset(ex - faceR * 0.20f, eyeY - faceR * 0.24f),
                    size = Size(faceR * 0.40f, faceR * 0.36f),
                    style = Stroke(width = faceR * 0.055f, cap = StrokeCap.Round),
                )
            }
        }
    }
}

private fun DrawScope.drawOpenEye(
    iris: Color,
    ex: Float,
    eyeY: Float,
    faceR: Float,
    openAmt: Float,
    lookX: Float,
    lookY: Float,
) {
    val h = faceR * 0.46f * openAmt.coerceIn(0.1f, 1f)
    drawArc(
        color = INK, startAngle = 190f, sweepAngle = 160f, useCenter = false,
        topLeft = Offset(ex - faceR * 0.20f, eyeY - h * 0.62f),
        size = Size(faceR * 0.40f, h * 1.15f),
        style = Stroke(width = faceR * 0.045f, cap = StrokeCap.Round),
    )
    drawOval(
        brush = Brush.verticalGradient(
            colors = listOf(iris.copy(alpha = 0.75f), iris),
            startY = eyeY - h / 2f, endY = eyeY + h / 2f,
        ),
        topLeft = Offset(ex - faceR * 0.16f + lookX, eyeY - h / 2f + lookY),
        size = Size(faceR * 0.32f, h),
    )
    drawOval(
        color = INK,
        topLeft = Offset(
            ex - faceR * 0.065f + lookX,
            eyeY - h * 0.30f + lookY,
        ),
        size = Size(faceR * 0.13f, h * 0.60f),
    )
    drawCircle(Color.White.copy(alpha = 0.95f), faceR * 0.045f,
        Offset(ex - faceR * 0.05f + lookX, eyeY - h * 0.22f + lookY))
    drawCircle(Color.White.copy(alpha = 0.7f), faceR * 0.028f,
        Offset(ex + faceR * 0.07f + lookX, eyeY + h * 0.18f + lookY))
}

private fun DrawScope.drawMouth(spec: ReactionSpec, mouthC: Offset, faceR: Float, p: Float) {
    when (spec.mouth) {
        MouthStyle.SMILE, MouthStyle.CALM -> {
            val w = if (spec.mouth == MouthStyle.CALM) 0.15f else 0.19f
            drawArc(
                color = INK, startAngle = 25f, sweepAngle = 130f, useCenter = false,
                topLeft = Offset(mouthC.x - faceR * w, mouthC.y - faceR * w),
                size = Size(faceR * w * 2f, faceR * w * 1.8f),
                style = Stroke(width = faceR * 0.05f, cap = StrokeCap.Round),
            )
        }
        MouthStyle.SMIRK -> {
            val path = Path().apply {
                moveTo(mouthC.x - faceR * 0.16f, mouthC.y + faceR * 0.02f)
                quadraticTo(
                    mouthC.x + faceR * 0.02f, mouthC.y + faceR * 0.13f,
                    mouthC.x + faceR * 0.20f, mouthC.y - faceR * 0.07f,
                )
            }
            drawPath(path, INK,
                style = Stroke(width = faceR * 0.05f, cap = StrokeCap.Round))
        }
        MouthStyle.POUT -> {
            drawOval(
                color = Color(0xFFE87A9A),
                topLeft = Offset(mouthC.x - faceR * 0.11f, mouthC.y - faceR * 0.07f),
                size = Size(faceR * 0.22f, faceR * 0.15f),
            )
            drawArc(
                color = INK, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(mouthC.x - faceR * 0.11f, mouthC.y - faceR * 0.08f),
                size = Size(faceR * 0.22f, faceR * 0.16f),
                style = Stroke(width = faceR * 0.04f, cap = StrokeCap.Round),
            )
        }
        MouthStyle.WAVY -> {
            val path = Path().apply {
                val w = faceR * 0.20f
                moveTo(mouthC.x - w, mouthC.y)
                quadraticTo(mouthC.x - w * 0.5f, mouthC.y - faceR * 0.09f,
                    mouthC.x, mouthC.y)
                quadraticTo(mouthC.x + w * 0.5f, mouthC.y + faceR * 0.09f,
                    mouthC.x + w, mouthC.y)
            }
            drawPath(path, INK,
                style = Stroke(width = faceR * 0.05f, cap = StrokeCap.Round))
        }
        MouthStyle.YAWN -> {
            val open = 0.65f + 0.35f * sin(p * 1.1f)
            drawOval(
                color = Color(0xFF8A3B4D),
                topLeft = Offset(mouthC.x - faceR * 0.14f,
                    mouthC.y - faceR * 0.17f * open),
                size = Size(faceR * 0.28f, faceR * 0.34f * open),
            )
            drawOval(
                color = Color(0xFFFF8FA8),
                topLeft = Offset(mouthC.x - faceR * 0.09f,
                    mouthC.y + faceR * 0.17f * open - faceR * 0.10f),
                size = Size(faceR * 0.18f, faceR * 0.10f),
            )
        }
        MouthStyle.WAIL, MouthStyle.OPEN_SMILE -> {
            val open = if (spec.mouth == MouthStyle.WAIL) {
                0.8f + 0.2f * sin(p * 6f)
            } else {
                0.55f + 0.45f * abs(sin(p * 2.2f))
            }
            val w = if (spec.mouth == MouthStyle.WAIL) 0.22f else 0.17f
            drawOval(
                color = Color(0xFF8A3B4D),
                topLeft = Offset(mouthC.x - faceR * w,
                    mouthC.y - faceR * 0.20f * open),
                size = Size(faceR * w * 2f, faceR * 0.40f * open),
            )
            drawOval(
                color = Color(0xFFFF8FA8),
                topLeft = Offset(mouthC.x - faceR * w * 0.6f,
                    mouthC.y + faceR * 0.20f * open - faceR * 0.11f),
                size = Size(faceR * w * 1.2f, faceR * 0.11f),
            )
        }
        MouthStyle.SMALL -> {
            drawOval(
                color = Color(0xFF8A3B4D),
                topLeft = Offset(mouthC.x - faceR * 0.07f, mouthC.y - faceR * 0.08f),
                size = Size(faceR * 0.14f, faceR * 0.17f),
            )
        }
        MouthStyle.FLAT -> {
            val path = Path().apply {
                moveTo(mouthC.x - faceR * 0.14f, mouthC.y + faceR * 0.03f)
                quadraticTo(mouthC.x, mouthC.y - faceR * 0.04f,
                    mouthC.x + faceR * 0.14f, mouthC.y + faceR * 0.03f)
            }
            drawPath(path, INK,
                style = Stroke(width = faceR * 0.05f, cap = StrokeCap.Round))
        }
        MouthStyle.TONGUE -> {
            drawArc(
                color = INK, startAngle = 20f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(mouthC.x - faceR * 0.17f, mouthC.y - faceR * 0.15f),
                size = Size(faceR * 0.34f, faceR * 0.30f),
                style = Stroke(width = faceR * 0.05f, cap = StrokeCap.Round),
            )
            val peek = 0.6f + 0.4f * sin(p * 2.4f)
            drawOval(
                color = Color(0xFFFF8FA8),
                topLeft = Offset(mouthC.x - faceR * 0.02f, mouthC.y + faceR * 0.08f),
                size = Size(faceR * 0.15f, faceR * 0.20f * peek),
            )
        }
    }
    if (spec.fang) {
        val fang = Path().apply {
            moveTo(mouthC.x + faceR * 0.10f, mouthC.y - faceR * 0.02f)
            lineTo(mouthC.x + faceR * 0.16f, mouthC.y - faceR * 0.02f)
            lineTo(mouthC.x + faceR * 0.13f, mouthC.y + faceR * 0.10f)
            close()
        }
        drawPath(fang, Color.White)
    }
}

private fun DrawScope.drawHands(
    spec: ReactionSpec,
    faceC: Offset,
    faceR: Float,
    radius: Float,
    p: Float,
) {
    when (spec.hands) {
        HandStyle.NONE -> {
            if (spec.eyes == EyeStyle.RUB_ONE) {
                // Hand rubbing the closed eye.
                val rub = Offset(
                    faceC.x - faceR * 0.38f + sin(p * 5f) * faceR * 0.05f,
                    faceC.y - faceR * 0.02f + cos(p * 5f) * faceR * 0.03f,
                )
                drawLine(SKIN, Offset(faceC.x - faceR * 0.95f, faceC.y + faceR * 0.95f),
                    rub, strokeWidth = faceR * 0.22f, cap = StrokeCap.Round)
                drawCircle(SKIN, faceR * 0.21f, rub)
                for (i in -1..1) {
                    drawArc(
                        color = INK.copy(alpha = 0.3f),
                        startAngle = 200f, sweepAngle = 140f, useCenter = false,
                        topLeft = Offset(rub.x + i * faceR * 0.11f - faceR * 0.06f,
                            rub.y - faceR * 0.14f),
                        size = Size(faceR * 0.12f, faceR * 0.12f),
                        style = Stroke(width = faceR * 0.022f, cap = StrokeCap.Round),
                    )
                }
            }
        }
        HandStyle.FISTS_HAIR -> {
            for (side in listOf(-1f, 1f)) {
                val fist = Offset(
                    faceC.x + side * faceR * 0.92f,
                    faceC.y - faceR * 0.55f + sin(p * 7f + side) * faceR * 0.04f,
                )
                drawLine(SKIN, Offset(faceC.x + side * faceR * 0.85f, faceC.y + faceR * 1.05f),
                    fist, strokeWidth = faceR * 0.22f, cap = StrokeCap.Round)
                // Pulled hair strands into the fist.
                for (i in 0..2) {
                    drawLine(spec.hairShade,
                        Offset(faceC.x + side * faceR * (0.45f + i * 0.14f),
                            faceC.y - faceR * (0.85f - i * 0.12f)),
                        fist, strokeWidth = faceR * 0.05f, cap = StrokeCap.Round)
                }
                drawCircle(SKIN, faceR * 0.22f, fist)
                for (i in -1..1) {
                    drawArc(
                        color = INK.copy(alpha = 0.3f),
                        startAngle = 200f, sweepAngle = 140f, useCenter = false,
                        topLeft = Offset(fist.x + i * faceR * 0.12f - faceR * 0.065f,
                            fist.y - faceR * 0.15f),
                        size = Size(faceR * 0.13f, faceR * 0.13f),
                        style = Stroke(width = faceR * 0.024f, cap = StrokeCap.Round),
                    )
                }
            }
        }
        HandStyle.FOLDED -> {
            // Arms folded across the chest, puffed-cheek sulk.
            val y = faceC.y + faceR * 1.18f
            drawLine(spec.outfit, Offset(faceC.x - faceR * 0.78f, y - faceR * 0.18f),
                Offset(faceC.x + faceR * 0.62f, y + faceR * 0.16f),
                strokeWidth = faceR * 0.30f, cap = StrokeCap.Round)
            drawLine(spec.outfit, Offset(faceC.x + faceR * 0.78f, y - faceR * 0.18f),
                Offset(faceC.x - faceR * 0.62f, y + faceR * 0.16f),
                strokeWidth = faceR * 0.30f, cap = StrokeCap.Round)
            drawCircle(SKIN, faceR * 0.15f, Offset(faceC.x + faceR * 0.66f, y + faceR * 0.17f))
            drawCircle(SKIN, faceR * 0.15f, Offset(faceC.x - faceR * 0.66f, y + faceR * 0.17f))
        }
        HandStyle.PAWS -> {
            for (side in listOf(-1f, 1f)) {
                val paw = Offset(
                    faceC.x + side * faceR * 0.86f,
                    faceC.y + faceR * 0.38f + sin(p * 3.2f + side * 1.6f) * faceR * 0.05f,
                )
                drawLine(SKIN, Offset(faceC.x + side * faceR * 0.80f, faceC.y + faceR * 1.05f),
                    paw, strokeWidth = faceR * 0.20f, cap = StrokeCap.Round)
                drawCircle(SKIN, faceR * 0.23f, paw)
                // Curled fingers with black nails.
                for (i in -1..1) {
                    val fx = paw.x + i * faceR * 0.13f
                    val fy = paw.y - faceR * 0.16f
                    drawCircle(SKIN, faceR * 0.085f, Offset(fx, fy))
                    drawCircle(Color(0xFF23202B), faceR * 0.038f,
                        Offset(fx, fy - faceR * 0.055f))
                }
                drawCircle(Color(0xFFFF9EBB), faceR * 0.09f,
                    Offset(paw.x, paw.y + faceR * 0.05f))
            }
        }
        HandStyle.CLUTCH -> {
            // Fist at chest clutching a strand of hair.
            val fist = Offset(faceC.x + faceR * 0.42f, faceC.y + faceR * 0.92f)
            drawLine(spec.hair,
                Offset(faceC.x + faceR * 0.72f, faceC.y - faceR * 0.30f), fist,
                strokeWidth = faceR * 0.09f, cap = StrokeCap.Round)
            drawLine(SKIN, Offset(faceC.x + faceR * 0.85f, faceC.y + faceR * 1.25f),
                fist, strokeWidth = faceR * 0.20f, cap = StrokeCap.Round)
            drawCircle(SKIN, faceR * 0.20f, fist)
        }
        HandStyle.DANCE -> {
            // Arm poses cycle: wide up -> crossed -> peace near face.
            val seg = ((p * 0.55f) % 3f).toInt()
            val sway = sin(p * 3.4f) * faceR * 0.06f
            for (side in listOf(-1f, 1f)) {
                val shoulder = Offset(faceC.x + side * faceR * 0.72f, faceC.y + faceR * 0.95f)
                val hand = when (seg) {
                    0 -> Offset(faceC.x + side * faceR * 1.28f,
                        faceC.y + faceR * 0.10f + sway * side)
                    1 -> Offset(faceC.x - side * faceR * 0.42f,
                        faceC.y + faceR * 0.88f + sway)
                    else -> if (side > 0f) {
                        Offset(faceC.x + faceR * 0.88f, faceC.y + faceR * 0.28f)
                    } else {
                        Offset(faceC.x - faceR * 1.15f, faceC.y + faceR * 0.55f - sway)
                    }
                }
                drawLine(SKIN, shoulder, hand,
                    strokeWidth = faceR * 0.20f, cap = StrokeCap.Round)
                drawCircle(SKIN, faceR * 0.16f, hand)
                if (seg == 2 && side > 0f) {
                    // Peace sign fingers.
                    drawLine(SKIN, hand,
                        Offset(hand.x - faceR * 0.08f, hand.y - faceR * 0.30f),
                        strokeWidth = faceR * 0.07f, cap = StrokeCap.Round)
                    drawLine(SKIN, hand,
                        Offset(hand.x + faceR * 0.10f, hand.y - faceR * 0.28f),
                        strokeWidth = faceR * 0.07f, cap = StrokeCap.Round)
                }
            }
        }
        HandStyle.UMBRELLA -> {
            // Closed umbrella held low in both hands, dripping.
            val top = Offset(faceC.x + faceR * 0.55f, faceC.y + faceR * 0.55f)
            val tip = Offset(faceC.x - faceR * 0.15f, faceC.y + faceR * 1.55f)
            val canopy = Path().apply {
                moveTo(top.x, top.y)
                quadraticTo(top.x + faceR * 0.30f, top.y + faceR * 0.55f, tip.x, tip.y)
                quadraticTo(top.x - faceR * 0.05f, top.y + faceR * 0.55f, top.x, top.y)
                close()
            }
            drawPath(canopy, Color(0xFF23202B))
            drawLine(Color(0xFF23202B), top,
                Offset(top.x + faceR * 0.10f, top.y - faceR * 0.28f),
                strokeWidth = faceR * 0.05f, cap = StrokeCap.Round)
            // Curved handle.
            drawArc(
                color = Color(0xFF8A5A2B), startAngle = 0f, sweepAngle = 200f,
                useCenter = false,
                topLeft = Offset(tip.x - faceR * 0.16f, tip.y - faceR * 0.05f),
                size = Size(faceR * 0.32f, faceR * 0.32f),
                style = Stroke(width = faceR * 0.055f, cap = StrokeCap.Round),
            )
            val grip = Offset(faceC.x + faceR * 0.28f, faceC.y + faceR * 1.12f)
            for (side in listOf(-1f, 1f)) {
                drawLine(SKIN,
                    Offset(faceC.x + side * faceR * 0.80f, faceC.y + faceR * 1.10f),
                    Offset(grip.x + side * faceR * 0.10f, grip.y),
                    strokeWidth = faceR * 0.19f, cap = StrokeCap.Round)
                drawCircle(SKIN, faceR * 0.15f,
                    Offset(grip.x + side * faceR * 0.10f, grip.y))
            }
            // Drips from the tip.
            for (i in 0 until 3) {
                val dropPhase = ((p * 0.8f) + i * 0.33f) % 1f
                val dy = tip.y + dropPhase * radius * 0.28f
                drawCircle(Color(0xFFBBDEFB).copy(alpha = 1f - dropPhase),
                    faceR * 0.04f, Offset(tip.x, dy))
            }
        }
    }
}

private fun DrawScope.drawSpecReaction(
    spec: ReactionSpec,
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean,
) {
    val p = if (reducedMotion) 0.9f else phase
    drawScene(spec, center, radius, p)

    // Motion: gentle bob + tilt; bounce scales toward the viewer;
    // dance sways wider; tremble jitters.
    val bounceScale = if (spec.bounce) 1f + sin(p * 2.6f) * 0.10f else 1f
    val faceR = radius * 0.70f * bounceScale
    val swayX = when {
        spec.dance -> sin(p * 3.4f) * radius * 0.07f
        spec.bounce -> sin(p * 2.6f) * radius * 0.02f
        else -> sin(p * 1.1f) * radius * 0.02f
    }
    val bobY = when {
        spec.bounce -> -abs(sin(p * 2.6f)) * radius * 0.07f
        spec.dance -> -abs(sin(p * 3.4f)) * radius * 0.05f
        else -> sin(p * 1.6f) * radius * 0.025f
    }
    val jitter = if (spec.tremble) sin(p * 11f) * radius * 0.012f else 0f
    val faceC = Offset(center.x + swayX + jitter, center.y + radius * 0.06f + bobY)
    val tilt = spec.tiltBase + when {
        spec.dance -> sin(p * 3.4f) * 6f
        spec.bounce -> sin(p * 2.6f) * 3f
        else -> sin(p * 1.1f) * 2.5f
    }

    withTransform({ rotate(tilt, faceC) }) {
        // Tails behind the hair.
        if (spec.tail || spec.spadeTail) {
            val tailSway = sin(p * 2.0f) * faceR * 0.12f
            val tail = Path().apply {
                moveTo(faceC.x + faceR * 0.55f, faceC.y + faceR * 1.25f)
                quadraticTo(
                    faceC.x + faceR * 1.45f + tailSway, faceC.y + faceR * 1.05f,
                    faceC.x + faceR * 1.38f + tailSway, faceC.y + faceR * 0.25f,
                )
            }
            drawPath(tail, Color(0xFF23202B),
                style = Stroke(width = faceR * 0.20f, cap = StrokeCap.Round))
            val tipC = Offset(faceC.x + faceR * 1.38f + tailSway, faceC.y + faceR * 0.25f)
            if (spec.spadeTail) {
                val spade = Path().apply {
                    moveTo(tipC.x, tipC.y - faceR * 0.30f)
                    cubicTo(tipC.x - faceR * 0.30f, tipC.y - faceR * 0.02f,
                        tipC.x - faceR * 0.10f, tipC.y + faceR * 0.16f,
                        tipC.x, tipC.y + faceR * 0.08f)
                    cubicTo(tipC.x + faceR * 0.10f, tipC.y + faceR * 0.16f,
                        tipC.x + faceR * 0.30f, tipC.y - faceR * 0.02f,
                        tipC.x, tipC.y - faceR * 0.30f)
                    close()
                }
                drawPath(spade, Color(0xFF23202B))
            } else {
                drawCircle(Color(0xFF23202B), faceR * 0.17f, tipC)
            }
        }

        // Hair back mass by style.
        val hairSway = sin(p * 1.6f - 0.6f) * faceR * 0.05f
        when (spec.hairStyle) {
            HairStyle.TWINTAIL, HairStyle.TWIN_RIBBON -> {
                for (side in listOf(-1f, 1f)) {
                    val sway = sin(p * 2.0f + side) * faceR * 0.08f
                    drawOval(
                        color = spec.hair,
                        topLeft = Offset(
                            faceC.x + side * faceR * 1.02f - faceR * 0.34f + sway,
                            faceC.y - faceR * 0.85f,
                        ),
                        size = Size(faceR * 0.68f, faceR * 2.35f),
                    )
                    drawOval(
                        color = spec.hairShade.copy(alpha = 0.55f),
                        topLeft = Offset(
                            faceC.x + side * faceR * 1.02f - faceR * 0.34f + sway,
                            faceC.y + faceR * 0.85f,
                        ),
                        size = Size(faceR * 0.68f, faceR * 0.65f),
                    )
                }
                drawOval(
                    color = spec.hair,
                    topLeft = Offset(faceC.x - faceR * 1.08f, faceC.y - faceR * 1.18f),
                    size = Size(faceR * 2.16f, faceR * 2.30f),
                )
            }
            HairStyle.SPREAD -> {
                // Hair spread out like on a pillow.
                drawOval(
                    color = spec.hair,
                    topLeft = Offset(faceC.x - faceR * 1.55f, faceC.y - faceR * 1.05f),
                    size = Size(faceR * 3.10f, faceR * 2.45f),
                )
                for (i in -3..3) {
                    if (i == 0) continue
                    drawLine(spec.hairShade.copy(alpha = 0.6f),
                        Offset(faceC.x + i * faceR * 0.30f, faceC.y - faceR * 0.75f),
                        Offset(faceC.x + i * faceR * 0.46f, faceC.y + faceR * 0.95f),
                        strokeWidth = faceR * 0.045f, cap = StrokeCap.Round)
                }
            }
            HairStyle.PONYTAIL -> {
                // Long golden ponytail swinging behind.
                val sway = sin(p * 3.4f - 0.8f) * faceR * 0.16f
                val pony = Path().apply {
                    moveTo(faceC.x + faceR * 0.35f, faceC.y - faceR * 1.05f)
                    quadraticTo(
                        faceC.x + faceR * 1.35f + sway, faceC.y - faceR * 0.35f,
                        faceC.x + faceR * 1.05f + sway, faceC.y + faceR * 1.55f,
                    )
                    quadraticTo(
                        faceC.x + faceR * 0.70f + sway, faceC.y + faceR * 0.45f,
                        faceC.x + faceR * 0.10f, faceC.y - faceR * 0.80f,
                    )
                    close()
                }
                drawPath(pony, spec.hairShade)
                drawOval(
                    color = spec.hair,
                    topLeft = Offset(faceC.x - faceR * 1.12f + hairSway,
                        faceC.y - faceR * 1.20f),
                    size = Size(faceR * 2.24f, faceR * 2.55f),
                )
                // Golden streak band on top.
                drawArc(
                    color = Color(0xFFF2C14E),
                    startAngle = 195f, sweepAngle = 130f, useCenter = false,
                    topLeft = Offset(faceC.x - faceR * 0.95f, faceC.y - faceR * 1.28f),
                    size = Size(faceR * 1.90f, faceR * 1.15f),
                    style = Stroke(width = faceR * 0.13f, cap = StrokeCap.Round),
                )
            }
            else -> {
                drawOval(
                    color = spec.hair,
                    topLeft = Offset(faceC.x - faceR * 1.18f + hairSway,
                        faceC.y - faceR * 1.24f),
                    size = Size(faceR * 2.36f, faceR * 2.85f),
                )
                drawOval(
                    color = spec.hairShade.copy(alpha = 0.5f),
                    topLeft = Offset(faceC.x - faceR * 1.18f + hairSway,
                        faceC.y + faceR * 0.75f),
                    size = Size(faceR * 2.36f, faceR * 0.85f),
                )
            }
        }

        // Shoulders / outfit (modest, face-focused framing).
        val outfit = Path().apply {
            moveTo(faceC.x - faceR * 0.95f, faceC.y + faceR * 1.75f)
            quadraticTo(faceC.x - faceR * 0.90f, faceC.y + faceR * 0.95f,
                faceC.x - faceR * 0.38f, faceC.y + faceR * 0.88f)
            lineTo(faceC.x + faceR * 0.38f, faceC.y + faceR * 0.88f)
            quadraticTo(faceC.x + faceR * 0.90f, faceC.y + faceR * 0.95f,
                faceC.x + faceR * 0.95f, faceC.y + faceR * 1.75f)
            close()
        }
        drawPath(outfit, spec.outfit)
        drawPath(
            outfit,
            Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.28f), Color.Transparent),
                startY = faceC.y + faceR * 0.85f, endY = faceC.y + faceR * 1.75f,
            ),
        )
        if (spec.scarf) {
            drawRoundRect(
                color = Color(0xFF5B8FD6),
                topLeft = Offset(faceC.x - faceR * 0.52f, faceC.y + faceR * 0.78f),
                size = Size(faceR * 1.04f, faceR * 0.34f),
                cornerRadius = CornerRadius(faceR * 0.16f, faceR * 0.16f),
            )
            drawRoundRect(
                color = Color(0xFF4A7AB8),
                topLeft = Offset(faceC.x + faceR * 0.18f, faceC.y + faceR * 1.02f),
                size = Size(faceR * 0.30f, faceR * 0.55f),
                cornerRadius = CornerRadius(faceR * 0.10f, faceR * 0.10f),
            )
        }
        if (spec.pajama) {
            // Moon + star on the pajama chest, soft collar.
            drawArc(
                color = Color.White.copy(alpha = 0.85f),
                startAngle = 20f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(faceC.x - faceR * 0.34f, faceC.y + faceR * 0.78f),
                size = Size(faceR * 0.68f, faceR * 0.50f),
                style = Stroke(width = faceR * 0.07f, cap = StrokeCap.Round),
            )
            val moonC = Offset(faceC.x - faceR * 0.28f, faceC.y + faceR * 1.32f)
            drawCircle(Color(0xFFFFE9A8), faceR * 0.14f, moonC)
            drawCircle(spec.outfit, faceR * 0.12f,
                Offset(moonC.x + faceR * 0.06f, moonC.y - faceR * 0.04f))
            starShape(Offset(faceC.x + faceR * 0.30f, faceC.y + faceR * 1.30f),
                faceR * 0.13f, Color(0xFFFFE9A8), 1f)
            starShape(Offset(faceC.x + faceR * 0.05f, faceC.y + faceR * 1.52f),
                faceR * 0.09f, Color.White, 0.9f)
        }
        if (spec.hoodie) {
            // Hoodie drawstrings + pocket hint.
            for (side in listOf(-1f, 1f)) {
                drawLine(Color.White.copy(alpha = 0.8f),
                    Offset(faceC.x + side * faceR * 0.16f, faceC.y + faceR * 0.95f),
                    Offset(faceC.x + side * faceR * 0.20f, faceC.y + faceR * 1.30f),
                    strokeWidth = faceR * 0.045f, cap = StrokeCap.Round)
                drawCircle(Color.White.copy(alpha = 0.9f), faceR * 0.045f,
                    Offset(faceC.x + side * faceR * 0.20f, faceC.y + faceR * 1.33f))
            }
        }
        if (spec.choker) {
            drawArc(
                color = Color(0xFF23202B),
                startAngle = 25f, sweepAngle = 130f, useCenter = false,
                topLeft = Offset(faceC.x - faceR * 0.36f, faceC.y + faceR * 0.62f),
                size = Size(faceR * 0.72f, faceR * 0.55f),
                style = Stroke(width = faceR * 0.09f, cap = StrokeCap.Round),
            )
            heartShape(Offset(faceC.x, faceC.y + faceR * 0.98f),
                faceR * 0.16f, Color(0xFFE83A4D), 1f)
        }

        drawEars(spec, faceC, faceR)

        // Face.
        drawOval(
            color = SKIN,
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.96f),
            size = Size(faceR * 1.68f, faceR * 1.98f),
        )

        // Fringe: centre parting or scalloped bangs.
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.90f, faceC.y - faceR * 0.28f)
            quadraticTo(faceC.x - faceR * 0.88f, faceC.y - faceR * 1.20f,
                faceC.x, faceC.y - faceR * 1.14f)
            quadraticTo(faceC.x + faceR * 0.88f, faceC.y - faceR * 1.20f,
                faceC.x + faceR * 0.90f, faceC.y - faceR * 0.28f)
            if (spec.centrePart || spec.hairStyle == HairStyle.BRAID) {
                quadraticTo(faceC.x + faceR * 0.50f, faceC.y - faceR * 0.70f,
                    faceC.x + faceR * 0.18f, faceC.y - faceR * 0.44f)
                quadraticTo(faceC.x + faceR * 0.05f, faceC.y - faceR * 0.74f,
                    faceC.x, faceC.y - faceR * 0.60f)
                quadraticTo(faceC.x - faceR * 0.05f, faceC.y - faceR * 0.74f,
                    faceC.x - faceR * 0.18f, faceC.y - faceR * 0.44f)
                quadraticTo(faceC.x - faceR * 0.50f, faceC.y - faceR * 0.70f,
                    faceC.x - faceR * 0.90f, faceC.y - faceR * 0.28f)
            } else {
                quadraticTo(faceC.x + faceR * 0.52f, faceC.y - faceR * 0.55f,
                    faceC.x + faceR * 0.26f, faceC.y - faceR * 0.30f)
                quadraticTo(faceC.x, faceC.y - faceR * 0.58f,
                    faceC.x - faceR * 0.26f, faceC.y - faceR * 0.30f)
                quadraticTo(faceC.x - faceR * 0.52f, faceC.y - faceR * 0.55f,
                    faceC.x - faceR * 0.90f, faceC.y - faceR * 0.28f)
            }
            close()
        }
        drawPath(fringe, spec.hair)
        // Teal streaks for the romantic-calm hair.
        if (spec.hairShade == Color(0xFF2E7A7A)) {
            for (side in listOf(-1f, 1f)) {
                drawLine(Color(0xFF2E9E8A).copy(alpha = 0.85f),
                    Offset(faceC.x + side * faceR * 0.30f, faceC.y - faceR * 1.02f),
                    Offset(faceC.x + side * faceR * 0.62f, faceC.y - faceR * 0.45f),
                    strokeWidth = faceR * 0.07f, cap = StrokeCap.Round)
            }
        }
        // Side locks.
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = spec.hair,
                topLeft = Offset(faceC.x + side * faceR * 0.86f - faceR * 0.16f,
                    faceC.y - faceR * 0.52f),
                size = Size(faceR * 0.32f, faceR * 1.45f),
            )
        }
        // Hair-style extras.
        when (spec.hairStyle) {
            HairStyle.BRAID -> {
                // Braided section down one side + ribbon.
                for (i in 0 until 5) {
                    val bx = faceC.x + faceR * (0.88f + if (i % 2 == 0) 0.05f else -0.05f)
                    val by = faceC.y + faceR * (0.05f + i * 0.30f)
                    drawCircle(spec.hair, faceR * 0.17f, Offset(bx, by))
                    drawCircle(spec.hairShade.copy(alpha = 0.5f), faceR * 0.17f,
                        Offset(bx, by + faceR * 0.07f))
                }
                drawCircle(Color(0xFF23202B), faceR * 0.09f,
                    Offset(faceC.x + faceR * 0.88f, faceC.y + faceR * 1.58f))
            }
            HairStyle.BUN -> {
                drawCircle(spec.hair, faceR * 0.34f,
                    Offset(faceC.x + faceR * 0.72f, faceC.y - faceR * 0.92f))
                drawCircle(spec.hairShade.copy(alpha = 0.55f), faceR * 0.34f,
                    Offset(faceC.x + faceR * 0.72f, faceC.y - faceR * 0.80f))
            }
            HairStyle.MESSY_BUN -> {
                val bunC = Offset(faceC.x - faceR * 0.66f, faceC.y - faceR * 1.02f)
                drawCircle(spec.hair, faceR * 0.32f, bunC)
                for (i in 0 until 4) {
                    val a = i * 1.7f
                    drawLine(spec.hair, bunC,
                        Offset(bunC.x + cos(a) * faceR * 0.42f,
                            bunC.y + sin(a) * faceR * 0.36f),
                        strokeWidth = faceR * 0.06f, cap = StrokeCap.Round)
                }
            }
            HairStyle.TWIN_RIBBON -> {
                for (side in listOf(-1f, 1f)) {
                    val bowC = Offset(faceC.x + side * faceR * 0.92f, faceC.y - faceR * 0.78f)
                    for (wing in listOf(-1f, 1f)) {
                        drawOval(
                            color = Color(0xFF23202B),
                            topLeft = Offset(bowC.x + wing * faceR * 0.16f - faceR * 0.15f,
                                bowC.y - faceR * 0.10f),
                            size = Size(faceR * 0.30f, faceR * 0.20f),
                        )
                    }
                    drawCircle(Color(0xFF3A3F55), faceR * 0.07f, bowC)
                }
            }
            else -> Unit
        }

        v28Blush(faceC, faceR, spec.blush)
        // Puffed cheeks for the angry hoodie sulk.
        if (spec.mouth == MouthStyle.POUT && spec.hoodie) {
            for (side in listOf(-1f, 1f)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFFFF8FA8).copy(alpha = 0.55f),
                            Color.Transparent),
                        center = Offset(faceC.x + side * faceR * 0.52f,
                            faceC.y + faceR * 0.42f),
                        radius = faceR * 0.34f,
                    ),
                    radius = faceR * 0.34f,
                    center = Offset(faceC.x + side * faceR * 0.52f,
                        faceC.y + faceR * 0.42f),
                )
            }
        }

        // Brows.
        val eyeY = faceC.y - faceR * 0.02f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.38f
            val browY = eyeY - faceR * 0.36f
            when (spec.brow) {
                1 -> drawLine(INK,
                    Offset(ex - side * faceR * 0.20f, browY - faceR * 0.06f),
                    Offset(ex + side * faceR * 0.20f, browY + faceR * 0.08f),
                    strokeWidth = faceR * 0.05f, cap = StrokeCap.Round)
                2 -> drawLine(INK,
                    Offset(ex - side * faceR * 0.20f, browY - faceR * 0.10f),
                    Offset(ex + side * faceR * 0.20f, browY + faceR * 0.10f),
                    strokeWidth = faceR * 0.06f, cap = StrokeCap.Round)
                3 -> drawLine(INK,
                    Offset(ex - faceR * 0.20f, browY),
                    Offset(ex + faceR * 0.20f, browY),
                    strokeWidth = faceR * 0.05f, cap = StrokeCap.Round)
                else -> drawArc(
                    color = INK, startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(ex - faceR * 0.20f, browY - faceR * 0.10f),
                    size = Size(faceR * 0.40f, faceR * 0.24f),
                    style = Stroke(width = faceR * 0.045f, cap = StrokeCap.Round),
                )
            }
            drawEye(spec, ex, eyeY, faceR, side, p)
        }

        drawMouth(spec, Offset(faceC.x, faceC.y + faceR * 0.52f), faceR, p)
        drawHands(spec, faceC, faceR, radius, p)

        // Desk + paper with red X marks (study-stress).
        if (spec.scene == Scene.DESK) {
            drawRoundRect(
                color = Color(0xFFB85C33),
                topLeft = Offset(faceC.x - faceR * 1.35f, faceC.y + faceR * 1.42f),
                size = Size(faceR * 2.70f, faceR * 0.42f),
                cornerRadius = CornerRadius(faceR * 0.08f, faceR * 0.08f),
            )
            val paper = Offset(faceC.x - faceR * 0.55f, faceC.y + faceR * 1.18f)
            drawRoundRect(
                color = Color.White,
                topLeft = paper,
                size = Size(faceR * 1.10f, faceR * 0.62f),
                cornerRadius = CornerRadius(faceR * 0.05f, faceR * 0.05f),
            )
            for (i in 0 until 3) {
                val x = paper.x + faceR * (0.22f + i * 0.34f)
                val y = paper.y + faceR * 0.30f
                val s = faceR * 0.11f
                drawLine(Color(0xFFE83A4D), Offset(x - s, y - s), Offset(x + s, y + s),
                    strokeWidth = faceR * 0.05f, cap = StrokeCap.Round)
                drawLine(Color(0xFFE83A4D), Offset(x + s, y - s), Offset(x - s, y + s),
                    strokeWidth = faceR * 0.05f, cap = StrokeCap.Round)
            }
        }

        // Anger vein mark.
        if (spec.angerVein) {
            val veinC = Offset(faceC.x + faceR * 0.78f, faceC.y - faceR * 0.72f)
            val pulse = 1f + 0.15f * sin(p * 6f)
            for (i in 0 until 4) {
                val a = i * PI.toFloat() / 2f + PI.toFloat() / 4f
                drawCircle(Color(0xFFE83A4D), faceR * 0.085f * pulse,
                    Offset(veinC.x + cos(a) * faceR * 0.11f,
                        veinC.y + sin(a) * faceR * 0.11f))
            }
        }
        // Steam puffs rising from the head.
        if (spec.steam) {
            for (i in 0 until 4) {
                val side = if (i % 2 == 0) -1f else 1f
                val rise = ((p * 0.45f) + i * 0.27f) % 1f
                val sx = faceC.x + side * faceR * (0.55f + rise * 0.25f)
                val sy = faceC.y - faceR * (1.05f + rise * 0.55f)
                drawCircle(Color.White.copy(alpha = (1f - rise) * 0.75f),
                    faceR * (0.10f + rise * 0.10f), Offset(sx, sy))
            }
        }
        // Sweat drop on the cheek + tremble lines.
        if (spec.sweat) {
            val dropC = Offset(faceC.x + faceR * 0.66f, faceC.y + faceR * 0.18f)
            val drop = Path().apply {
                moveTo(dropC.x, dropC.y - faceR * 0.16f)
                quadraticTo(dropC.x + faceR * 0.10f, dropC.y + faceR * 0.02f,
                    dropC.x, dropC.y + faceR * 0.12f)
                quadraticTo(dropC.x - faceR * 0.10f, dropC.y + faceR * 0.02f,
                    dropC.x, dropC.y - faceR * 0.16f)
                close()
            }
            drawPath(drop, Color(0xFF57C7E8).copy(alpha = 0.9f))
        }
        if (spec.tremble) {
            for (side in listOf(-1f, 1f)) {
                for (i in 0 until 3) {
                    val x = faceC.x + side * faceR * (1.12f + i * 0.14f)
                    val y = faceC.y - faceR * 0.55f + i * faceR * 0.38f
                    val wob = sin(p * 11f + i * 2f) * faceR * 0.03f
                    drawLine(Color.White.copy(alpha = 0.8f),
                        Offset(x + wob, y), Offset(x + wob, y + faceR * 0.22f),
                        strokeWidth = faceR * 0.04f, cap = StrokeCap.Round)
                }
            }
        }
    }

    // Rain streaks in front (rainy sad).
    if (spec.scene == Scene.RAIN) {
        for (i in 0 until 26) {
            val lane = (i * 0.618f) % 1f
            val fall = ((p * 0.85f) + i * 0.173f) % 1f
            val x = center.x + (lane - 0.5f) * radius * 1.9f
            val y = center.y - radius + fall * radius * 2f
            drawLine(Color(0xFFD6EAF8).copy(alpha = 0.55f),
                Offset(x, y), Offset(x - radius * 0.03f, y + radius * 0.16f),
                strokeWidth = radius * 0.016f, cap = StrokeCap.Round)
        }
    }
}
