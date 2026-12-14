package com.aura.aura_ui.presentation.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

// ============================================================================
// CHIBI CHARACTERS (v27) — Iris's own original Canvas chibi girls,
// inspired by reference dances the user shared (no copied artwork/video).
//
//  * drawDancingChibi — Home's main Orb: a tiny big-head chibi dancing
//    and swaying inside the globe, closed-eye smile, deep blush, tongue
//    peeking out, and her look morphing as she dances — hair colour,
//    cat ears appearing, neon bow/clips cycling cyan → pink → yellow.
//  * drawCatChibi — Chat Hub Orb: blonde chibi in a black cat hat (ears
//    + tiny cat face), black dress with a red bow, cat tail, white
//    socks and red shoes, doing a paw dance — bouncing side to side,
//    paws up, fingers on cheeks, closed-eye smile.
//
// Both are pure vector drawing on the existing Orb clocks: no image
// assets, no per-frame allocation beyond paths, smooth at the Orb's
// quantized frame rate, still under reduced motion.
// ============================================================================

/** Mood shared by both chibis, mapped from each surface's real state. */
enum class ChibiMood { DANCE, LISTENING, THINKING, SPEAKING, SEARCHING, WORKING }

private data class DanceForm(
    val hair: Color,
    val bow: Color,
    val dress: Color,
    val ears: Boolean,
)

private val DANCE_FORMS = listOf(
    DanceForm(Color(0xFF4A2C3A), Color(0xFF22D3EE), Color(0xFFFF7AC3), ears = false),
    DanceForm(Color(0xFFFF8FC7), Color(0xFFFFE14D), Color(0xFF8B7CFF), ears = true),
    DanceForm(Color(0xFF57C7E8), Color(0xFFFF5CA8), Color(0xFF2FD68F), ears = false),
    DanceForm(Color(0xFFB79CFF), Color(0xFF2EE6C8), Color(0xFFFFB84D), ears = true),
    DanceForm(Color(0xFFF2C14E), Color(0xFFFF6FA5), Color(0xFF38BDF8), ears = false),
)

/** Cross-faded dance form at [tSec]: a new look every ~3 seconds. */
private fun danceFormAt(tSec: Float): DanceForm {
    val cycle = 3f
    val pos = (tSec / cycle) % DANCE_FORMS.size
    val idx = floor(pos).toInt()
    val frac = pos - idx
    // Hold each form, morph in the last 25% of its slot.
    val mix = ((frac - 0.75f) / 0.25f).coerceIn(0f, 1f)
    val a = DANCE_FORMS[idx]
    val b = DANCE_FORMS[(idx + 1) % DANCE_FORMS.size]
    return DanceForm(
        hair = lerp(a.hair, b.hair, mix),
        bow = lerp(a.bow, b.bow, mix),
        dress = lerp(a.dress, b.dress, mix),
        ears = if (mix < 0.5f) a.ears else b.ears,
    )
}

private fun DrawScope.drawBow(center: Offset, r: Float, color: Color, glow: Boolean) {
    if (glow) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = 0.55f), Color.Transparent),
                center = center, radius = r * 2.6f,
            ),
            radius = r * 2.6f, center = center,
        )
    }
    for (side in listOf(-1f, 1f)) {
        drawOval(
            color = color,
            topLeft = Offset(
                center.x + side * r * 0.95f - r * 0.85f,
                center.y - r * 0.55f,
            ),
            size = Size(r * 1.7f, r * 1.1f),
        )
    }
    drawCircle(color = Color.White.copy(alpha = 0.85f), radius = r * 0.42f, center = center)
    drawCircle(color = color, radius = r * 0.30f, center = center)
}

private fun DrawScope.drawCatEars(
    headCenter: Offset,
    headR: Float,
    outer: Color,
    inner: Color,
) {
    for (side in listOf(-1f, 1f)) {
        val baseX = headCenter.x + side * headR * 0.62f
        val baseY = headCenter.y - headR * 0.72f
        val ear = Path().apply {
            moveTo(baseX - headR * 0.34f, baseY + headR * 0.18f)
            lineTo(baseX + side * headR * 0.10f, baseY - headR * 0.62f)
            lineTo(baseX + headR * 0.38f, baseY + headR * 0.10f)
            close()
        }
        drawPath(ear, outer)
        val innerEar = Path().apply {
            moveTo(baseX - headR * 0.16f, baseY + headR * 0.08f)
            lineTo(baseX + side * headR * 0.08f, baseY - headR * 0.34f)
            lineTo(baseX + headR * 0.20f, baseY + headR * 0.02f)
            close()
        }
        drawPath(innerEar, inner)
    }
}

private fun DrawScope.drawBlush(headCenter: Offset, headR: Float, strength: Float) {
    for (side in listOf(-1f, 1f)) {
        val c = Offset(
            headCenter.x + side * headR * 0.58f,
            headCenter.y + headR * 0.34f,
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFF6FA5).copy(alpha = 0.75f * strength),
                    Color.Transparent,
                ),
                center = c, radius = headR * 0.30f,
            ),
            radius = headR * 0.30f, center = c,
        )
    }
}

/**
 * The dancing, morphing chibi for Home's main Orb. [radius] is the
 * globe radius; she fills most of it. [level] is the smoothed real
 * voice level (mouth + bounce while speaking).
 */
fun DrawScope.drawDancingChibi(
    center: Offset,
    radius: Float,
    tSec: Float,
    mood: ChibiMood,
    level: Float,
    reducedMotion: Boolean,
) {
    val form = danceFormAt(if (reducedMotion) 0f else tSec)
    val rate = when (mood) {
        ChibiMood.SPEAKING -> 7.5f
        ChibiMood.WORKING -> 6.5f
        ChibiMood.LISTENING -> 3.2f
        ChibiMood.THINKING -> 2.4f
        ChibiMood.SEARCHING -> 4.5f
        ChibiMood.DANCE -> 5.2f
    }
    val p = if (reducedMotion) 0.6f else tSec * rate
    val bounce = abs(sin(p)) * radius * (0.05f + level * 0.05f)
    val swayX = sin(p) * radius * 0.10f
    val tilt = sin(p) * 7f + if (mood == ChibiMood.THINKING) sin(tSec * 1.4f) * 4f else 0f
    val cx = center.x + swayX
    val baseY = center.y + radius * 0.78f - bounce
    val headR = radius * 0.40f
    val headC = Offset(cx, baseY - radius * 1.06f)
    val skin = Color(0xFFFFE3D0)
    val ink = Color(0xFF33202B)

    withTransform({
        rotate(tilt, Offset(cx, baseY))
    }) {
        // Hair back mass flowing behind her, swinging against the sway.
        val hairSwing = sin(p - 0.7f) * radius * 0.08f
        drawOval(
            color = form.hair,
            topLeft = Offset(
                headC.x - headR * 1.18f + hairSwing,
                headC.y - headR * 1.05f,
            ),
            size = Size(headR * 2.36f, headR * 2.9f),
        )
        // Legs stepping alternately + shoes.
        for (side in listOf(-1f, 1f)) {
            val lift = maxOf(0f, sin(p + if (side < 0f) 0f else PI.toFloat())) *
                radius * 0.09f
            val hip = Offset(cx + side * radius * 0.13f, baseY - radius * 0.30f)
            val foot = Offset(
                cx + side * radius * 0.20f + sin(p) * radius * 0.04f,
                baseY - lift,
            )
            drawLine(skin, hip, foot, strokeWidth = radius * 0.11f, cap = StrokeCap.Round)
            drawOval(
                color = form.bow,
                topLeft = Offset(foot.x - radius * 0.10f, foot.y - radius * 0.045f),
                size = Size(radius * 0.20f, radius * 0.09f),
            )
        }
        // Dress: a twirling trapezoid, hem swinging with the dance.
        val hemSwing = sin(p - 0.5f) * radius * 0.07f
        val dress = Path().apply {
            moveTo(cx - radius * 0.20f, headC.y + headR * 0.92f)
            lineTo(cx + radius * 0.20f, headC.y + headR * 0.92f)
            lineTo(cx + radius * 0.42f + hemSwing, baseY - radius * 0.24f)
            quadraticTo(
                cx + hemSwing, baseY - radius * 0.13f,
                cx - radius * 0.42f + hemSwing, baseY - radius * 0.24f,
            )
            close()
        }
        drawPath(dress, form.dress)
        drawPath(
            dress,
            Brush.verticalGradient(
                colors = listOf(Color.White.copy(alpha = 0.35f), Color.Transparent),
                startY = headC.y, endY = baseY,
            ),
        )
        // Arms waving up/down in counter-rhythm (paw-like happy dance).
        for (side in listOf(-1f, 1f)) {
            val shoulder = Offset(
                cx + side * radius * 0.19f, headC.y + headR * 1.02f,
            )
            val wave = sin(p + if (side < 0f) 0f else PI.toFloat())
            val hand = Offset(
                cx + side * radius * 0.52f,
                shoulder.y - radius * (0.10f + 0.22f * (0.5f + 0.5f * wave)),
            )
            drawLine(skin, shoulder, hand, strokeWidth = radius * 0.10f, cap = StrokeCap.Round)
            drawCircle(skin, radius * 0.075f, hand)
        }
        // Cat ears in morph forms that have them.
        if (form.ears) {
            drawCatEars(headC, headR, form.hair, Color(0xFFFFB3D9))
        }
        // Head.
        drawCircle(skin, headR, headC)
        // Fringe: scalloped bangs across the forehead.
        val fringe = Path().apply {
            moveTo(headC.x - headR, headC.y - headR * 0.15f)
            quadraticTo(
                headC.x - headR * 0.95f, headC.y - headR * 1.12f,
                headC.x, headC.y - headR * 1.08f,
            )
            quadraticTo(
                headC.x + headR * 0.95f, headC.y - headR * 1.12f,
                headC.x + headR, headC.y - headR * 0.15f,
            )
            quadraticTo(
                headC.x + headR * 0.55f, headC.y - headR * 0.52f,
                headC.x + headR * 0.28f, headC.y - headR * 0.28f,
            )
            quadraticTo(
                headC.x, headC.y - headR * 0.55f,
                headC.x - headR * 0.28f, headC.y - headR * 0.28f,
            )
            quadraticTo(
                headC.x - headR * 0.55f, headC.y - headR * 0.52f,
                headC.x - headR, headC.y - headR * 0.15f,
            )
            close()
        }
        drawPath(fringe, form.hair)
        // Side locks.
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = form.hair,
                topLeft = Offset(
                    headC.x + side * headR * 0.92f - headR * 0.20f,
                    headC.y - headR * 0.45f,
                ),
                size = Size(headR * 0.40f, headR * 1.25f),
            )
        }
        // Neon bow + clip, glowing in the form's colour.
        drawBow(
            Offset(headC.x + headR * 0.62f, headC.y - headR * 0.92f),
            headR * 0.30f, form.bow, glow = true,
        )
        drawCircle(
            form.bow, headR * 0.09f,
            Offset(headC.x - headR * 0.72f, headC.y - headR * 0.55f),
        )
        drawBlush(headC, headR, strength = 1f)
        // Face: closed happy eyes while dancing; open while listening /
        // searching; mouth opens with the real level while speaking,
        // tongue peeks out on the happy beats.
        val eyeY = headC.y + headR * 0.12f
        val openEyes = mood == ChibiMood.LISTENING || mood == ChibiMood.SEARCHING
        for (side in listOf(-1f, 1f)) {
            val ex = headC.x + side * headR * 0.38f
            if (openEyes) {
                drawOval(
                    ink,
                    topLeft = Offset(ex - headR * 0.10f, eyeY - headR * 0.16f),
                    size = Size(headR * 0.20f, headR * 0.32f),
                )
                drawCircle(
                    Color.White, headR * 0.045f,
                    Offset(ex - headR * 0.03f, eyeY - headR * 0.07f),
                )
            } else {
                drawArc(
                    color = ink,
                    startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(ex - headR * 0.17f, eyeY - headR * 0.14f),
                    size = Size(headR * 0.34f, headR * 0.28f),
                    style = Stroke(width = headR * 0.07f, cap = StrokeCap.Round),
                )
            }
        }
        val mouthC = Offset(headC.x, headC.y + headR * 0.48f)
        if (mood == ChibiMood.SPEAKING) {
            val open = 0.25f + 0.75f * level.coerceIn(0f, 1f)
            drawOval(
                Color(0xFF8A3B4D),
                topLeft = Offset(
                    mouthC.x - headR * 0.14f, mouthC.y - headR * 0.16f * open,
                ),
                size = Size(headR * 0.28f, headR * 0.32f * open),
            )
            drawOval(
                Color(0xFFFF8FA8),
                topLeft = Offset(
                    mouthC.x - headR * 0.09f,
                    mouthC.y + headR * 0.16f * open - headR * 0.10f,
                ),
                size = Size(headR * 0.18f, headR * 0.10f),
            )
        } else {
            drawArc(
                color = ink,
                startAngle = 25f, sweepAngle = 130f, useCenter = false,
                topLeft = Offset(mouthC.x - headR * 0.16f, mouthC.y - headR * 0.16f),
                size = Size(headR * 0.32f, headR * 0.30f),
                style = Stroke(width = headR * 0.06f, cap = StrokeCap.Round),
            )
            // Tongue peek on alternate beats of the dance.
            if (sin(p * 0.5f) > 0.55f && mood == ChibiMood.DANCE) {
                drawOval(
                    Color(0xFFFF8FA8),
                    topLeft = Offset(mouthC.x - headR * 0.08f, mouthC.y + headR * 0.10f),
                    size = Size(headR * 0.16f, headR * 0.20f),
                )
            }
        }
    }
}

/**
 * The cat-hat chibi for the Chat Hub Orb. [phase] is a dance phase in
 * radians (the hub clock); [radius] is the orb radius she fills.
 */
fun DrawScope.drawCatChibi(
    center: Offset,
    radius: Float,
    phase: Float,
    mood: ChibiMood,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 0.6f else phase
    val bounce = abs(sin(p)) * radius * 0.07f
    val swayX = sin(p) * radius * 0.09f
    val tilt = sin(p) * 6f
    val cx = center.x + swayX
    val baseY = center.y + radius * 0.82f - bounce
    val headR = radius * 0.42f
    val headC = Offset(cx, baseY - radius * 1.08f)
    val skin = Color(0xFFFFE3D0)
    // Morphing look like the main Orb dance: hair and bow cycle neon
    // colours smoothly while she dances (blonde/red is home base).
    val form = danceFormAt(if (reducedMotion) 0f else phase / 4f)
    val blonde = lerp(Color(0xFFF6D47C), form.hair, 0.45f)
    val blondeDark = lerp(Color(0xFFE8B84B), form.hair, 0.55f)
    val black = Color(0xFF23202B)
    val red = lerp(Color(0xFFE83A4D), form.bow, 0.45f)
    val ink = Color(0xFF33202B)
    // Fingers-on-cheeks pose for a slice of each dance cycle.
    val cheekPose = sin(p * 0.5f) > 0.45f && mood == ChibiMood.DANCE

    withTransform({
        rotate(tilt, Offset(cx, baseY))
    }) {
        // Cat tail curling out behind, swaying.
        val tailSway = sin(p - 0.8f) * radius * 0.10f
        val tail = Path().apply {
            moveTo(cx + radius * 0.24f, baseY - radius * 0.34f)
            quadraticTo(
                cx + radius * 0.72f + tailSway, baseY - radius * 0.30f,
                cx + radius * 0.66f + tailSway, baseY - radius * 0.78f,
            )
        }
        drawPath(
            tail, black,
            style = Stroke(width = radius * 0.11f, cap = StrokeCap.Round),
        )
        drawCircle(black, radius * 0.075f,
            Offset(cx + radius * 0.66f + tailSway, baseY - radius * 0.78f))
        // Blonde hair mass behind her.
        drawOval(
            color = blonde,
            topLeft = Offset(headC.x - headR * 1.16f, headC.y - headR * 1.02f),
            size = Size(headR * 2.32f, headR * 2.75f),
        )
        // Legs: white socks, red shoes, alternating steps.
        for (side in listOf(-1f, 1f)) {
            val lift = maxOf(0f, sin(p + if (side < 0f) 0f else PI.toFloat())) *
                radius * 0.09f
            val hip = Offset(cx + side * radius * 0.13f, baseY - radius * 0.30f)
            val foot = Offset(cx + side * radius * 0.20f, baseY - lift)
            drawLine(skin, hip, foot, strokeWidth = radius * 0.11f, cap = StrokeCap.Round)
            // Sock band.
            drawLine(
                Color.White,
                Offset(foot.x, foot.y - radius * 0.16f),
                Offset(foot.x, foot.y - radius * 0.03f),
                strokeWidth = radius * 0.115f, cap = StrokeCap.Round,
            )
            drawOval(
                color = red,
                topLeft = Offset(foot.x - radius * 0.11f, foot.y - radius * 0.05f),
                size = Size(radius * 0.22f, radius * 0.10f),
            )
        }
        // Black dress with white hem trim.
        val hemSwing = sin(p - 0.5f) * radius * 0.06f
        val dress = Path().apply {
            moveTo(cx - radius * 0.20f, headC.y + headR * 0.92f)
            lineTo(cx + radius * 0.20f, headC.y + headR * 0.92f)
            lineTo(cx + radius * 0.44f + hemSwing, baseY - radius * 0.24f)
            quadraticTo(
                cx + hemSwing, baseY - radius * 0.13f,
                cx - radius * 0.44f + hemSwing, baseY - radius * 0.24f,
            )
            close()
        }
        drawPath(dress, black)
        drawArc(
            color = Color.White.copy(alpha = 0.9f),
            startAngle = 15f, sweepAngle = 150f, useCenter = false,
            topLeft = Offset(
                cx - radius * 0.40f + hemSwing, baseY - radius * 0.42f,
            ),
            size = Size(radius * 0.80f, radius * 0.30f),
            style = Stroke(width = radius * 0.035f, cap = StrokeCap.Round),
        )
        // Red bow at the chest.
        drawBow(Offset(cx, headC.y + headR * 1.08f), radius * 0.11f, red, glow = false)
        // Paw arms: raised paws bouncing, or fingers on cheeks.
        for (side in listOf(-1f, 1f)) {
            val shoulder = Offset(
                cx + side * radius * 0.19f, headC.y + headR * 1.02f,
            )
            val hand = if (cheekPose) {
                Offset(
                    headC.x + side * headR * 0.78f,
                    headC.y + headR * 0.42f,
                )
            } else {
                val wave = sin(p + if (side < 0f) 0f else PI.toFloat())
                Offset(
                    cx + side * radius * 0.54f,
                    shoulder.y - radius * (0.16f + 0.24f * (0.5f + 0.5f * wave)),
                )
            }
            drawLine(black, shoulder, hand, strokeWidth = radius * 0.13f, cap = StrokeCap.Round)
            // Paw: skin circle with toe beans.
            drawCircle(skin, radius * 0.095f, hand)
            drawCircle(
                Color(0xFFFF9EBB), radius * 0.038f,
                Offset(hand.x, hand.y + radius * 0.02f),
            )
            for (toe in -1..1) {
                drawCircle(
                    Color(0xFFFF9EBB), radius * 0.020f,
                    Offset(
                        hand.x + toe * radius * 0.05f,
                        hand.y - radius * 0.055f,
                    ),
                )
            }
        }
        // Head.
        drawCircle(skin, headR, headC)
        // Blonde fringe + side locks.
        val fringe = Path().apply {
            moveTo(headC.x - headR, headC.y - headR * 0.10f)
            quadraticTo(
                headC.x - headR * 0.95f, headC.y - headR * 1.10f,
                headC.x, headC.y - headR * 1.06f,
            )
            quadraticTo(
                headC.x + headR * 0.95f, headC.y - headR * 1.10f,
                headC.x + headR, headC.y - headR * 0.10f,
            )
            quadraticTo(
                headC.x + headR * 0.50f, headC.y - headR * 0.48f,
                headC.x + headR * 0.22f, headC.y - headR * 0.24f,
            )
            quadraticTo(
                headC.x, headC.y - headR * 0.52f,
                headC.x - headR * 0.22f, headC.y - headR * 0.24f,
            )
            quadraticTo(
                headC.x - headR * 0.50f, headC.y - headR * 0.48f,
                headC.x - headR, headC.y - headR * 0.10f,
            )
            close()
        }
        drawPath(fringe, blonde)
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = blondeDark,
                topLeft = Offset(
                    headC.x + side * headR * 0.94f - headR * 0.19f,
                    headC.y - headR * 0.40f,
                ),
                size = Size(headR * 0.38f, headR * 1.20f),
            )
        }
        // Black cat hat: cap band, ears, tiny cat face on the front.
        drawCatEars(headC, headR * 1.02f, black, Color(0xFFFF9EBB))
        drawArc(
            color = black,
            startAngle = 180f, sweepAngle = 180f, useCenter = true,
            topLeft = Offset(headC.x - headR * 0.98f, headC.y - headR * 1.28f),
            size = Size(headR * 1.96f, headR * 1.30f),
        )
        // Tiny cat face on the hat.
        val catC = Offset(headC.x, headC.y - headR * 0.86f)
        drawCircle(Color(0xFFFFE3D0), headR * 0.20f, catC)
        for (side in listOf(-1f, 1f)) {
            val ear = Path().apply {
                moveTo(catC.x + side * headR * 0.16f - headR * 0.07f, catC.y - headR * 0.12f)
                lineTo(catC.x + side * headR * 0.16f, catC.y - headR * 0.30f)
                lineTo(catC.x + side * headR * 0.16f + headR * 0.07f, catC.y - headR * 0.12f)
                close()
            }
            drawPath(ear, Color(0xFFFFE3D0))
            drawCircle(
                ink, headR * 0.028f,
                Offset(catC.x + side * headR * 0.08f, catC.y - headR * 0.02f),
            )
        }
        drawArc(
            color = ink,
            startAngle = 30f, sweepAngle = 120f, useCenter = false,
            topLeft = Offset(catC.x - headR * 0.07f, catC.y),
            size = Size(headR * 0.14f, headR * 0.12f),
            style = Stroke(width = headR * 0.025f, cap = StrokeCap.Round),
        )
        drawBlush(headC, headR, strength = 0.9f)
        // Face: big green eyes, closed happy smile on the cheek pose
        // and while dancing in slices; thinking looks up.
        val eyeY = headC.y + headR * 0.14f
        val closed = cheekPose || (mood == ChibiMood.DANCE && sin(p * 0.5f) < -0.35f)
        for (side in listOf(-1f, 1f)) {
            val ex = headC.x + side * headR * 0.38f
            if (closed) {
                drawArc(
                    color = ink,
                    startAngle = 200f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(ex - headR * 0.17f, eyeY - headR * 0.14f),
                    size = Size(headR * 0.34f, headR * 0.28f),
                    style = Stroke(width = headR * 0.07f, cap = StrokeCap.Round),
                )
            } else {
                val lookUp = if (mood == ChibiMood.THINKING) -headR * 0.05f else 0f
                val lookSide = if (mood == ChibiMood.SEARCHING) {
                    sin(p * 0.5f) * headR * 0.05f
                } else {
                    0f
                }
                drawOval(
                    Color(0xFF2E9E5B),
                    topLeft = Offset(
                        ex - headR * 0.13f + lookSide,
                        eyeY - headR * 0.20f + lookUp,
                    ),
                    size = Size(headR * 0.26f, headR * 0.40f),
                )
                drawOval(
                    ink,
                    topLeft = Offset(
                        ex - headR * 0.055f + lookSide,
                        eyeY - headR * 0.13f + lookUp,
                    ),
                    size = Size(headR * 0.11f, headR * 0.26f),
                )
                drawCircle(
                    Color.White, headR * 0.05f,
                    Offset(ex - headR * 0.04f + lookSide, eyeY - headR * 0.10f + lookUp),
                )
            }
        }
        val mouthC = Offset(headC.x, headC.y + headR * 0.50f)
        if (mood == ChibiMood.SPEAKING) {
            val open = 0.4f + 0.6f * abs(sin(p * 1.5f))
            drawOval(
                Color(0xFF8A3B4D),
                topLeft = Offset(
                    mouthC.x - headR * 0.12f, mouthC.y - headR * 0.14f * open,
                ),
                size = Size(headR * 0.24f, headR * 0.28f * open),
            )
        } else {
            // Small cat-like ω mouth.
            for (side in listOf(-1f, 1f)) {
                drawArc(
                    color = ink,
                    startAngle = 20f, sweepAngle = 140f, useCenter = false,
                    topLeft = Offset(
                        mouthC.x + side * headR * 0.09f - headR * 0.09f,
                        mouthC.y - headR * 0.10f,
                    ),
                    size = Size(headR * 0.18f, headR * 0.16f),
                    style = Stroke(width = headR * 0.05f, cap = StrokeCap.Round),
                )
            }
        }
        // Whisker dots.
        for (side in listOf(-1f, 1f)) {
            for (i in 0..1) {
                drawCircle(
                    ink.copy(alpha = 0.35f), headR * 0.018f,
                    Offset(
                        headC.x + side * headR * (0.62f + i * 0.10f),
                        headC.y + headR * (0.42f + i * 0.06f),
                    ),
                )
            }
        }
    }
}

/**
 * Love/happy reaction (v27): an original close-up face inside the Orb
 * — silver-white hair, big pink-violet eyes with a heart sparkle,
 * deep blush, a tiny red heart mark under one eye, face bobbing
 * toward and away from the viewer while her mouth opens and closes
 * like she is singing, on a dreamy pink ground with floating hearts.
 * Inspired by a reference the user shared; no copied artwork.
 */
fun DrawScope.drawLoveFace(
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 0.8f else phase
    // Dreamy pink ground.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFE3F1), Color(0xFFFFB3D9), Color(0xFFE8B4F0)),
            center = Offset(center.x, center.y - radius * 0.3f),
            radius = radius * 1.35f,
        ),
        radius = radius, center = center,
    )
    // Floating hearts behind her.
    for (i in 0 until 8) {
        val lane = (i * 0.618f) % 1f
        val rise = ((p * 0.22f) + i * 0.37f) % 1f
        val hx = center.x + (lane - 0.5f) * radius * 1.7f +
            sin(p + i * 1.9f) * radius * 0.04f
        val hy = center.y + radius * 0.85f - rise * radius * 1.8f
        val hs = radius * (0.05f + (i % 3) * 0.02f)
        val alpha = sin(rise * PI.toFloat()).coerceIn(0f, 1f) * 0.8f
        withTransform({
            translate(hx, hy)
            scale(hs, hs, Offset.Zero)
        }) {
            val heart = Path().apply {
                moveTo(0f, 0.38f)
                cubicTo(-0.55f, 0.02f, -0.42f, -0.42f, -0.2f, -0.42f)
                cubicTo(-0.07f, -0.42f, 0f, -0.32f, 0f, -0.24f)
                cubicTo(0f, -0.32f, 0.07f, -0.42f, 0.2f, -0.42f)
                cubicTo(0.42f, -0.42f, 0.55f, 0.02f, 0f, 0.38f)
                close()
            }
            drawPath(heart, Color(0xFFFF5CA8), alpha = alpha)
        }
    }
    // Face bobbing toward/away: scale + slight tilt, singing mouth.
    val zoom = 1f + sin(p * 1.4f) * 0.055f
    val tilt = sin(p * 0.9f) * 3.5f
    val faceR = radius * 0.74f * zoom
    val faceC = Offset(
        center.x + sin(p * 0.7f) * radius * 0.03f,
        center.y + radius * 0.10f + sin(p * 1.4f) * radius * 0.03f,
    )
    val silver = Color(0xFFF2F0FA)
    val silverShade = Color(0xFFD9D2EE)
    val skin = Color(0xFFFFE7DA)
    val ink = Color(0xFF3A2438)
    withTransform({
        rotate(tilt, faceC)
    }) {
        // Silver hair mass framing the close-up.
        drawOval(
            color = silver,
            topLeft = Offset(faceC.x - faceR * 1.22f, faceC.y - faceR * 1.28f),
            size = Size(faceR * 2.44f, faceR * 2.85f),
        )
        drawOval(
            color = silverShade,
            topLeft = Offset(faceC.x - faceR * 1.22f, faceC.y + faceR * 0.55f),
            size = Size(faceR * 2.44f, faceR * 1.05f),
        )
        // Face.
        drawOval(
            color = skin,
            topLeft = Offset(faceC.x - faceR * 0.86f, faceC.y - faceR * 0.98f),
            size = Size(faceR * 1.72f, faceR * 2.02f),
        )
        // Silver fringe with a centre parting.
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.92f, faceC.y - faceR * 0.30f)
            quadraticTo(
                faceC.x - faceR * 0.90f, faceC.y - faceR * 1.22f,
                faceC.x, faceC.y - faceR * 1.16f,
            )
            quadraticTo(
                faceC.x + faceR * 0.90f, faceC.y - faceR * 1.22f,
                faceC.x + faceR * 0.92f, faceC.y - faceR * 0.30f,
            )
            quadraticTo(
                faceC.x + faceR * 0.52f, faceC.y - faceR * 0.72f,
                faceC.x + faceR * 0.20f, faceC.y - faceR * 0.46f,
            )
            quadraticTo(
                faceC.x + faceR * 0.06f, faceC.y - faceR * 0.78f,
                faceC.x, faceC.y - faceR * 0.62f,
            )
            quadraticTo(
                faceC.x - faceR * 0.06f, faceC.y - faceR * 0.78f,
                faceC.x - faceR * 0.20f, faceC.y - faceR * 0.46f,
            )
            quadraticTo(
                faceC.x - faceR * 0.52f, faceC.y - faceR * 0.72f,
                faceC.x - faceR * 0.92f, faceC.y - faceR * 0.30f,
            )
            close()
        }
        drawPath(fringe, silver)
        // Side locks.
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = silver,
                topLeft = Offset(
                    faceC.x + side * faceR * 0.88f - faceR * 0.17f,
                    faceC.y - faceR * 0.55f,
                ),
                size = Size(faceR * 0.34f, faceR * 1.55f),
            )
        }
        drawBlush(faceC, faceR * 0.92f, strength = 1f)
        // Big pink-violet eyes with a heart sparkle.
        val eyeY = faceC.y - faceR * 0.02f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.40f
            // Lash wing.
            drawArc(
                color = ink,
                startAngle = 190f, sweepAngle = 160f, useCenter = false,
                topLeft = Offset(ex - faceR * 0.21f, eyeY - faceR * 0.30f),
                size = Size(faceR * 0.42f, faceR * 0.52f),
                style = Stroke(width = faceR * 0.045f, cap = StrokeCap.Round),
            )
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFF7AC3), Color(0xFF9A5CFF)),
                    startY = eyeY - faceR * 0.26f,
                    endY = eyeY + faceR * 0.26f,
                ),
                topLeft = Offset(ex - faceR * 0.17f, eyeY - faceR * 0.26f),
                size = Size(faceR * 0.34f, faceR * 0.52f),
            )
            drawOval(
                color = ink,
                topLeft = Offset(ex - faceR * 0.07f, eyeY - faceR * 0.16f),
                size = Size(faceR * 0.14f, faceR * 0.32f),
            )
            // Heart sparkle in the eye.
            val hs = faceR * 0.11f
            withTransform({
                translate(ex - faceR * 0.05f, eyeY - faceR * 0.10f)
                scale(hs, hs, Offset.Zero)
            }) {
                val heart = Path().apply {
                    moveTo(0f, 0.38f)
                    cubicTo(-0.55f, 0.02f, -0.42f, -0.42f, -0.2f, -0.42f)
                    cubicTo(-0.07f, -0.42f, 0f, -0.32f, 0f, -0.24f)
                    cubicTo(0f, -0.32f, 0.07f, -0.42f, 0.2f, -0.42f)
                    cubicTo(0.42f, -0.42f, 0.55f, 0.02f, 0f, 0.38f)
                    close()
                }
                drawPath(heart, Color.White.copy(alpha = 0.95f))
            }
            drawCircle(
                Color.White.copy(alpha = 0.85f), faceR * 0.035f,
                Offset(ex + faceR * 0.07f, eyeY + faceR * 0.12f),
            )
        }
        // Tiny red heart mark under her left eye (viewer's right).
        val markC = Offset(faceC.x + faceR * 0.52f, faceC.y + faceR * 0.34f)
        val ms = faceR * 0.13f
        withTransform({
            translate(markC.x, markC.y)
            scale(ms, ms, Offset.Zero)
        }) {
            val heart = Path().apply {
                moveTo(0f, 0.38f)
                cubicTo(-0.55f, 0.02f, -0.42f, -0.42f, -0.2f, -0.42f)
                cubicTo(-0.07f, -0.42f, 0f, -0.32f, 0f, -0.24f)
                cubicTo(0f, -0.32f, 0.07f, -0.42f, 0.2f, -0.42f)
                cubicTo(0.42f, -0.42f, 0.55f, 0.02f, 0f, 0.38f)
                close()
            }
            drawPath(heart, Color(0xFFE83A4D))
        }
        // Singing mouth opening and closing.
        val mouthC = Offset(faceC.x, faceC.y + faceR * 0.52f)
        val open = 0.30f + 0.70f * abs(sin(p * 1.8f))
        drawOval(
            color = Color(0xFF8A3B4D),
            topLeft = Offset(
                mouthC.x - faceR * 0.13f, mouthC.y - faceR * 0.15f * open,
            ),
            size = Size(faceR * 0.26f, faceR * 0.30f * open),
        )
        drawOval(
            color = Color(0xFFFF8FA8),
            topLeft = Offset(
                mouthC.x - faceR * 0.085f,
                mouthC.y + faceR * 0.15f * open - faceR * 0.09f,
            ),
            size = Size(faceR * 0.17f, faceR * 0.09f),
        )
        // Small pink bow in the silver hair.
        drawBow(
            Offset(faceC.x - faceR * 0.72f, faceC.y - faceR * 0.92f),
            faceR * 0.20f, Color(0xFFFF5CA8), glow = true,
        )
    }
}

/**
 * Cool reaction (v27): an original deadpan close-up in the Orb —
 * black hair, red eyes, big glasses sliding down her nose with a
 * white shine sweeping one lens, chin resting near her fist, then
 * half-closed eyes and a calm confident smile. Inspired by a
 * reference the user shared; no copied artwork.
 */
fun DrawScope.drawCoolFace(
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 1.2f else phase
    // Cool slate ground.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF2A3248), Color(0xFF141A2A), Color(0xFF0B0F1C)),
            center = Offset(center.x, center.y - radius * 0.3f),
            radius = radius * 1.35f,
        ),
        radius = radius, center = center,
    )
    val faceR = radius * 0.72f
    val faceC = Offset(center.x, center.y + radius * 0.08f)
    val hair = Color(0xFF17141F)
    val hairShade = Color(0xFF262033)
    val skin = Color(0xFFFFE3D0)
    val ink = Color(0xFF241A26)
    val red = Color(0xFFE83A4D)
    // Expression cycle: deadpan -> slight smile -> confident calm.
    val cycle = sin(p * 0.45f)
    val halfClosed = cycle > 0.25f
    val smileAmt = ((cycle + 1f) / 2f).coerceIn(0f, 1f)
    // Glasses slide down the nose, then get pushed back up.
    val slide = (0.5f + 0.5f * sin(p * 0.9f)) * faceR * 0.16f
    val tilt = sin(p * 0.6f) * 2.5f
    withTransform({
        rotate(tilt, faceC)
    }) {
        // Black hair mass.
        drawOval(
            color = hair,
            topLeft = Offset(faceC.x - faceR * 1.20f, faceC.y - faceR * 1.26f),
            size = Size(faceR * 2.40f, faceR * 2.80f),
        )
        drawOval(
            color = hairShade,
            topLeft = Offset(faceC.x - faceR * 1.20f, faceC.y + faceR * 0.60f),
            size = Size(faceR * 2.40f, faceR * 0.95f),
        )
        // Face.
        drawOval(
            color = skin,
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.96f),
            size = Size(faceR * 1.68f, faceR * 1.98f),
        )
        // Straight black fringe.
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.90f, faceC.y - faceR * 0.34f)
            quadraticTo(
                faceC.x - faceR * 0.88f, faceC.y - faceR * 1.20f,
                faceC.x, faceC.y - faceR * 1.14f,
            )
            quadraticTo(
                faceC.x + faceR * 0.88f, faceC.y - faceR * 1.20f,
                faceC.x + faceR * 0.90f, faceC.y - faceR * 0.34f,
            )
            quadraticTo(
                faceC.x + faceR * 0.45f, faceC.y - faceR * 0.58f,
                faceC.x, faceC.y - faceR * 0.50f,
            )
            quadraticTo(
                faceC.x - faceR * 0.45f, faceC.y - faceR * 0.58f,
                faceC.x - faceR * 0.90f, faceC.y - faceR * 0.34f,
            )
            close()
        }
        drawPath(fringe, hair)
        // Side locks.
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = hair,
                topLeft = Offset(
                    faceC.x + side * faceR * 0.86f - faceR * 0.16f,
                    faceC.y - faceR * 0.52f,
                ),
                size = Size(faceR * 0.32f, faceR * 1.50f),
            )
        }
        drawBlush(faceC, faceR * 0.90f, strength = 0.45f)
        // Red eyes, half-closed in the confident phase.
        val eyeY = faceC.y - faceR * 0.02f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.38f
            val openAmt = if (halfClosed) 0.45f else 1f
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFFF6B7A), red),
                    startY = eyeY - faceR * 0.22f,
                    endY = eyeY + faceR * 0.22f,
                ),
                topLeft = Offset(
                    ex - faceR * 0.15f,
                    eyeY - faceR * 0.22f * openAmt,
                ),
                size = Size(faceR * 0.30f, faceR * 0.44f * openAmt),
            )
            drawOval(
                color = ink,
                topLeft = Offset(
                    ex - faceR * 0.06f,
                    eyeY - faceR * 0.13f * openAmt,
                ),
                size = Size(faceR * 0.12f, faceR * 0.26f * openAmt),
            )
            drawCircle(
                Color.White.copy(alpha = 0.9f), faceR * 0.04f,
                Offset(ex - faceR * 0.04f, eyeY - faceR * 0.09f),
            )
            // Cool flat brow.
            drawLine(
                ink,
                Offset(ex - faceR * 0.20f, eyeY - faceR * 0.34f),
                Offset(ex + faceR * 0.20f, eyeY - faceR * 0.30f),
                strokeWidth = faceR * 0.045f, cap = StrokeCap.Round,
            )
        }
        // Big glasses sliding down the nose.
        val glassY = eyeY + slide
        val lensW = faceR * 0.62f
        val lensH = faceR * 0.52f
        for (side in listOf(-1f, 1f)) {
            val lx = faceC.x + side * faceR * 0.40f
            // Temple arm to the ear.
            drawLine(
                ink,
                Offset(lx + side * lensW / 2f, glassY - lensH * 0.28f),
                Offset(faceC.x + side * faceR * 0.92f, glassY - lensH * 0.42f),
                strokeWidth = faceR * 0.05f, cap = StrokeCap.Round,
            )
            drawRoundRect(
                color = Color.White.copy(alpha = 0.10f),
                topLeft = Offset(lx - lensW / 2f, glassY - lensH / 2f),
                size = Size(lensW, lensH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                    faceR * 0.14f, faceR * 0.14f,
                ),
            )
            drawRoundRect(
                color = ink,
                topLeft = Offset(lx - lensW / 2f, glassY - lensH / 2f),
                size = Size(lensW, lensH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                    faceR * 0.14f, faceR * 0.14f,
                ),
                style = Stroke(width = faceR * 0.055f),
            )
        }
        // Bridge.
        drawLine(
            ink,
            Offset(faceC.x - faceR * 0.10f, glassY - lensH * 0.30f),
            Offset(faceC.x + faceR * 0.10f, glassY - lensH * 0.30f),
            strokeWidth = faceR * 0.05f, cap = StrokeCap.Round,
        )
        // White shine sweeping the right lens (viewer's right).
        val shineX = faceC.x + faceR * 0.40f +
            sin(p * 1.3f) * lensW * 0.22f
        drawLine(
            Color.White.copy(alpha = 0.85f),
            Offset(shineX - lensW * 0.16f, glassY + lensH * 0.34f),
            Offset(shineX + lensW * 0.10f, glassY - lensH * 0.36f),
            strokeWidth = faceR * 0.07f, cap = StrokeCap.Round,
        )
        drawLine(
            Color.White.copy(alpha = 0.45f),
            Offset(shineX + lensW * 0.08f, glassY + lensH * 0.34f),
            Offset(shineX + lensW * 0.28f, glassY - lensH * 0.30f),
            strokeWidth = faceR * 0.035f, cap = StrokeCap.Round,
        )
        // Mouth: deadpan line easing into a slight confident smile.
        val mouthC = Offset(faceC.x, faceC.y + faceR * 0.52f)
        if (smileAmt < 0.35f) {
            drawLine(
                ink,
                Offset(mouthC.x - faceR * 0.13f, mouthC.y),
                Offset(mouthC.x + faceR * 0.13f, mouthC.y),
                strokeWidth = faceR * 0.045f, cap = StrokeCap.Round,
            )
        } else {
            drawArc(
                color = ink,
                startAngle = 25f, sweepAngle = 130f, useCenter = false,
                topLeft = Offset(
                    mouthC.x - faceR * 0.17f,
                    mouthC.y - faceR * 0.17f * smileAmt,
                ),
                size = Size(faceR * 0.34f, faceR * 0.30f * smileAmt),
                style = Stroke(width = faceR * 0.045f, cap = StrokeCap.Round),
            )
        }
        // Fist under the chin / hand on cheek in the confident phase.
        val fistC = if (halfClosed) {
            Offset(faceC.x + faceR * 0.72f, faceC.y + faceR * 0.52f)
        } else {
            Offset(faceC.x + faceR * 0.30f, faceC.y + faceR * 0.96f)
        }
        drawCircle(skin, faceR * 0.24f, fistC)
        for (i in -1..1) {
            drawArc(
                color = ink.copy(alpha = 0.35f),
                startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(
                    fistC.x + i * faceR * 0.13f - faceR * 0.07f,
                    fistC.y - faceR * 0.16f,
                ),
                size = Size(faceR * 0.14f, faceR * 0.14f),
                style = Stroke(width = faceR * 0.025f, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * Shock reaction (v27): an original startled close-up in the Orb —
 * big blank white round eyes with no pupils, raised brows, wavy
 * panicked open mouth, leaning back with arms spread, hair flying,
 * sweat drops and burst lines, like she just said "eh?!". Inspired
 * by a reference the user shared; no copied artwork.
 */
fun DrawScope.drawShockFace(
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 0.9f else phase
    // Pale burst ground with radiating shock lines.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFFFF3D6), Color(0xFFFFE3EC)),
            center = center,
            radius = radius * 1.3f,
        ),
        radius = radius, center = center,
    )
    val jitter = sin(p * 9f) * radius * 0.012f
    for (i in 0 until 12) {
        val a = i * (2f * PI.toFloat() / 12f) + sin(p * 2f) * 0.05f
        val r1 = radius * 0.80f
        val r2 = radius * (0.94f + 0.04f * sin(p * 6f + i))
        drawLine(
            Color(0xFFFFB84D).copy(alpha = 0.75f),
            Offset(center.x + cos(a) * r1, center.y + sin(a) * r1),
            Offset(center.x + cos(a) * r2, center.y + sin(a) * r2),
            strokeWidth = radius * 0.03f, cap = StrokeCap.Round,
        )
    }
    val faceR = radius * 0.66f
    val faceC = Offset(
        center.x + jitter,
        center.y + radius * 0.06f + sin(p * 7f) * radius * 0.015f,
    )
    val hair = Color(0xFF3A2A4A)
    val skin = Color(0xFFFFE9DC)
    val ink = Color(0xFF2B1E33)
    withTransform({
        // Leaning back from the shock.
        rotate(-6f + sin(p * 5f) * 2f, Offset(faceC.x, faceC.y + faceR))
    }) {
        // Arms spread wide in panic, behind the hair.
        for (side in listOf(-1f, 1f)) {
            val shoulder = Offset(
                faceC.x + side * faceR * 0.55f, faceC.y + faceR * 0.95f,
            )
            val hand = Offset(
                faceC.x + side * faceR * 1.35f,
                faceC.y + faceR * (0.35f + 0.10f * sin(p * 8f + side)),
            )
            drawLine(skin, shoulder, hand, strokeWidth = faceR * 0.20f, cap = StrokeCap.Round)
            drawCircle(skin, faceR * 0.17f, hand)
            // Spread fingers.
            for (f in -1..1) {
                drawLine(
                    skin, hand,
                    Offset(
                        hand.x + side * faceR * 0.16f,
                        hand.y + f * faceR * 0.14f - faceR * 0.08f,
                    ),
                    strokeWidth = faceR * 0.07f, cap = StrokeCap.Round,
                )
            }
        }
        // Hair flying up and out.
        drawOval(
            color = hair,
            topLeft = Offset(faceC.x - faceR * 1.18f, faceC.y - faceR * 1.34f),
            size = Size(faceR * 2.36f, faceR * 2.70f),
        )
        for (i in -2..2) {
            val sx = faceC.x + i * faceR * 0.34f
            val strand = Path().apply {
                moveTo(sx, faceC.y - faceR * 1.05f)
                quadraticTo(
                    sx + i * faceR * 0.16f + sin(p * 8f + i) * faceR * 0.05f,
                    faceC.y - faceR * 1.55f,
                    sx + i * faceR * 0.30f,
                    faceC.y - faceR * 1.78f,
                )
            }
            drawPath(
                strand, hair,
                style = Stroke(width = faceR * 0.09f, cap = StrokeCap.Round),
            )
        }
        // Face, a little pale.
        drawOval(
            color = skin,
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.96f),
            size = Size(faceR * 1.68f, faceR * 1.98f),
        )
        // Jagged fringe standing on end.
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.90f, faceC.y - faceR * 0.42f)
            quadraticTo(
                faceC.x - faceR * 0.88f, faceC.y - faceR * 1.22f,
                faceC.x, faceC.y - faceR * 1.16f,
            )
            quadraticTo(
                faceC.x + faceR * 0.88f, faceC.y - faceR * 1.22f,
                faceC.x + faceR * 0.90f, faceC.y - faceR * 0.42f,
            )
            lineTo(faceC.x + faceR * 0.55f, faceC.y - faceR * 0.72f)
            lineTo(faceC.x + faceR * 0.30f, faceC.y - faceR * 0.48f)
            lineTo(faceC.x, faceC.y - faceR * 0.74f)
            lineTo(faceC.x - faceR * 0.30f, faceC.y - faceR * 0.48f)
            lineTo(faceC.x - faceR * 0.55f, faceC.y - faceR * 0.72f)
            close()
        }
        drawPath(fringe, hair)
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = hair,
                topLeft = Offset(
                    faceC.x + side * faceR * 0.88f - faceR * 0.16f,
                    faceC.y - faceR * 0.55f,
                ),
                size = Size(faceR * 0.32f, faceR * 1.45f),
            )
        }
        drawBlush(faceC, faceR * 0.90f, strength = 0.35f)
        // Raised brows high on the forehead.
        val eyeY = faceC.y - faceR * 0.02f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.38f
            drawArc(
                color = ink,
                startAngle = 195f, sweepAngle = 150f, useCenter = false,
                topLeft = Offset(ex - faceR * 0.24f, eyeY - faceR * 0.62f),
                size = Size(faceR * 0.48f, faceR * 0.34f),
                style = Stroke(width = faceR * 0.055f, cap = StrokeCap.Round),
            )
            // Big blank white round eye, pupils gone.
            drawCircle(Color.White, faceR * 0.27f, Offset(ex, eyeY))
            drawCircle(
                ink, faceR * 0.27f, Offset(ex, eyeY),
                style = Stroke(width = faceR * 0.04f),
            )
            // Tiny trembling dot where the pupil fled.
            drawCircle(
                ink.copy(alpha = 0.55f), faceR * 0.035f,
                Offset(
                    ex + sin(p * 11f + side * 2f) * faceR * 0.05f,
                    eyeY - faceR * 0.10f,
                ),
            )
        }
        // Wavy panicked open mouth.
        val mouthC = Offset(faceC.x, faceC.y + faceR * 0.54f)
        val mouth = Path().apply {
            val w = faceR * 0.34f
            val h = faceR * (0.30f + 0.06f * sin(p * 9f))
            moveTo(mouthC.x - w, mouthC.y)
            quadraticTo(mouthC.x - w * 0.5f, mouthC.y - h, mouthC.x, mouthC.y - h * 0.55f)
            quadraticTo(mouthC.x + w * 0.5f, mouthC.y - h, mouthC.x + w, mouthC.y)
            quadraticTo(mouthC.x + w * 0.5f, mouthC.y + h, mouthC.x, mouthC.y + h * 0.75f)
            quadraticTo(mouthC.x - w * 0.5f, mouthC.y + h, mouthC.x - w, mouthC.y)
            close()
        }
        drawPath(mouth, Color(0xFF8A3B4D))
        drawOval(
            color = Color(0xFFFF8FA8),
            topLeft = Offset(mouthC.x - faceR * 0.16f, mouthC.y + faceR * 0.10f),
            size = Size(faceR * 0.32f, faceR * 0.16f),
        )
        // Sweat drops flying off.
        for (i in 0 until 4) {
            val side = if (i % 2 == 0) -1f else 1f
            val dropPhase = ((p * 0.9f) + i * 0.27f) % 1f
            val dx = faceC.x + side * faceR * (0.95f + dropPhase * 0.45f)
            val dy = faceC.y - faceR * (0.55f - dropPhase * 0.35f) +
                dropPhase * dropPhase * faceR * 0.5f
            val dr = faceR * 0.09f * (1f - dropPhase * 0.4f)
            val drop = Path().apply {
                moveTo(dx, dy - dr * 1.7f)
                quadraticTo(dx + dr, dy, dx, dy + dr)
                quadraticTo(dx - dr, dy, dx, dy - dr * 1.7f)
                close()
            }
            drawPath(drop, Color(0xFF57C7E8).copy(alpha = 1f - dropPhase * 0.6f))
        }
        // Exclamation marks popping beside her head.
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 1.12f
            val ey = faceC.y - faceR * 0.95f + sin(p * 6f + side) * faceR * 0.05f
            drawLine(
                Color(0xFFE83A4D),
                Offset(ex, ey), Offset(ex, ey + faceR * 0.34f),
                strokeWidth = faceR * 0.09f, cap = StrokeCap.Round,
            )
            drawCircle(Color(0xFFE83A4D), faceR * 0.055f,
                Offset(ex, ey + faceR * 0.50f))
        }
    }
}

/**
 * Angry reaction (v27): an original annoyed chibi in the Orb — pink
 * hair, half-closed angry eyes under slanted brows, puffed pout,
 * arms crossed with one palm raised in a firm "stop", anger vein
 * pulsing on her head and little steam puffs. No obscene gesture,
 * ever. Inspired by a reference the user shared; no copied artwork.
 */
fun DrawScope.drawAngryFace(
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 1.0f else phase
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFE8EC), Color(0xFFFFC9D4), Color(0xFFF0A8BC)),
            center = Offset(center.x, center.y - radius * 0.3f),
            radius = radius * 1.3f,
        ),
        radius = radius, center = center,
    )
    val faceR = radius * 0.64f
    val faceC = Offset(
        center.x + sin(p * 6f) * radius * 0.008f,
        center.y - radius * 0.10f,
    )
    val hair = Color(0xFFFF8FC7)
    val hairShade = Color(0xFFF06BA8)
    val skin = Color(0xFFFFE3D0)
    val ink = Color(0xFF33202B)
    val red = Color(0xFFE83A4D)
    withTransform({
        rotate(sin(p * 3f) * 2f, faceC)
    }) {
        // Pink hair mass + twin puffs.
        drawOval(
            color = hair,
            topLeft = Offset(faceC.x - faceR * 1.18f, faceC.y - faceR * 1.24f),
            size = Size(faceR * 2.36f, faceR * 2.65f),
        )
        for (side in listOf(-1f, 1f)) {
            drawCircle(
                hairShade, faceR * 0.34f,
                Offset(faceC.x + side * faceR * 0.92f, faceC.y - faceR * 0.92f),
            )
        }
        // Face.
        drawOval(
            color = skin,
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.94f),
            size = Size(faceR * 1.68f, faceR * 1.94f),
        )
        // Fringe.
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f)
            quadraticTo(
                faceC.x - faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x, faceC.y - faceR * 1.12f,
            )
            quadraticTo(
                faceC.x + faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x + faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            quadraticTo(
                faceC.x + faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x, faceC.y - faceR * 0.54f,
            )
            quadraticTo(
                faceC.x - faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            close()
        }
        drawPath(fringe, hair)
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = hair,
                topLeft = Offset(
                    faceC.x + side * faceR * 0.88f - faceR * 0.16f,
                    faceC.y - faceR * 0.52f,
                ),
                size = Size(faceR * 0.32f, faceR * 1.40f),
            )
        }
        drawBlush(faceC, faceR * 0.90f, strength = 0.7f)
        // Slanted angry brows + half-closed eyes looking sideways.
        val eyeY = faceC.y - faceR * 0.02f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.38f
            drawLine(
                ink,
                Offset(ex - side * faceR * 0.24f, eyeY - faceR * 0.42f),
                Offset(ex + side * faceR * 0.22f, eyeY - faceR * 0.26f),
                strokeWidth = faceR * 0.07f, cap = StrokeCap.Round,
            )
            // Half-closed eye: flat lid over a sliver of iris.
            drawOval(
                color = Color(0xFF7A3B5C),
                topLeft = Offset(ex - faceR * 0.16f, eyeY - faceR * 0.10f),
                size = Size(faceR * 0.32f, faceR * 0.20f),
            )
            drawLine(
                ink,
                Offset(ex - faceR * 0.20f, eyeY - faceR * 0.10f),
                Offset(ex + faceR * 0.20f, eyeY - faceR * 0.10f),
                strokeWidth = faceR * 0.06f, cap = StrokeCap.Round,
            )
            drawCircle(
                ink, faceR * 0.055f,
                Offset(ex + faceR * 0.08f, eyeY + faceR * 0.01f),
            )
        }
        // Puffed angry pout, cheeks blown.
        for (side in listOf(-1f, 1f)) {
            drawCircle(
                skin, faceR * 0.30f,
                Offset(faceC.x + side * faceR * 0.52f, faceC.y + faceR * 0.46f),
            )
        }
        val mouthC = Offset(faceC.x, faceC.y + faceR * 0.50f)
        drawArc(
            color = ink,
            startAngle = 205f, sweepAngle = 130f, useCenter = false,
            topLeft = Offset(mouthC.x - faceR * 0.16f, mouthC.y - faceR * 0.05f),
            size = Size(faceR * 0.32f, faceR * 0.26f),
            style = Stroke(width = faceR * 0.055f, cap = StrokeCap.Round),
        )
        // Anger vein pulsing on her forehead side.
        val veinC = Offset(faceC.x + faceR * 0.66f, faceC.y - faceR * 0.78f)
        val veinR = faceR * (0.16f + 0.03f * sin(p * 7f))
        for (i in 0 until 4) {
            val a = i * (PI.toFloat() / 2f) + 0.4f
            drawArc(
                color = red,
                startAngle = (a * 57.3f), sweepAngle = 110f, useCenter = false,
                topLeft = Offset(
                    veinC.x + cos(a) * veinR * 0.55f - veinR * 0.45f,
                    veinC.y + sin(a) * veinR * 0.55f - veinR * 0.45f,
                ),
                size = Size(veinR * 0.9f, veinR * 0.9f),
                style = Stroke(width = faceR * 0.05f, cap = StrokeCap.Round),
            )
        }
        // Steam puffs from her head.
        for (i in 0 until 3) {
            val side = if (i % 2 == 0) -1f else 1f
            val rise = ((p * 0.55f) + i * 0.33f) % 1f
            val sx = faceC.x + side * faceR * (0.75f + rise * 0.25f)
            val sy = faceC.y - faceR * (1.05f + rise * 0.45f)
            drawCircle(
                Color.White.copy(alpha = 0.75f * (1f - rise)),
                faceR * (0.10f + rise * 0.10f),
                Offset(sx, sy),
            )
        }
        // Crossed arms below the chin + one palm raised: "ruko".
        val armY = faceC.y + faceR * 1.18f
        drawLine(
            skin,
            Offset(faceC.x - faceR * 0.72f, armY - faceR * 0.18f),
            Offset(faceC.x + faceR * 0.55f, armY + faceR * 0.22f),
            strokeWidth = faceR * 0.24f, cap = StrokeCap.Round,
        )
        drawLine(
            skin,
            Offset(faceC.x + faceR * 0.72f, armY - faceR * 0.18f),
            Offset(faceC.x - faceR * 0.55f, armY + faceR * 0.22f),
            strokeWidth = faceR * 0.24f, cap = StrokeCap.Round,
        )
        // Raised stop palm at her side.
        val palmC = Offset(
            faceC.x - faceR * 1.08f,
            faceC.y + faceR * 0.55f + sin(p * 4f) * faceR * 0.03f,
        )
        drawLine(
            skin,
            Offset(faceC.x - faceR * 0.62f, armY - faceR * 0.10f),
            palmC,
            strokeWidth = faceR * 0.20f, cap = StrokeCap.Round,
        )
        drawCircle(skin, faceR * 0.26f, palmC)
        for (f in -1..1) {
            drawLine(
                skin,
                Offset(palmC.x + f * faceR * 0.13f, palmC.y - faceR * 0.18f),
                Offset(palmC.x + f * faceR * 0.15f, palmC.y - faceR * 0.42f),
                strokeWidth = faceR * 0.09f, cap = StrokeCap.Round,
            )
        }
        drawCircle(
            red.copy(alpha = 0.85f), faceR * 0.07f,
            Offset(palmC.x, palmC.y + faceR * 0.02f),
        )
    }
}

/**
 * Rose reaction (v27): an original lavender-haired cat-ear chibi
 * holding a red rose out toward the viewer, deep blush, small shy
 * smile, pink hearts floating around her. Fires on "I love you".
 * Inspired by a reference the user shared; no copied artwork.
 */
fun DrawScope.drawRoseChibi(
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 0.8f else phase
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFF0F7), Color(0xFFFFD3E8), Color(0xFFE8D7FF)),
            center = Offset(center.x, center.y - radius * 0.3f),
            radius = radius * 1.3f,
        ),
        radius = radius, center = center,
    )
    // Floating hearts.
    for (i in 0 until 9) {
        val lane = (i * 0.618f) % 1f
        val rise = ((p * 0.20f) + i * 0.37f) % 1f
        val hx = center.x + (lane - 0.5f) * radius * 1.75f +
            sin(p + i * 1.9f) * radius * 0.04f
        val hy = center.y + radius * 0.85f - rise * radius * 1.8f
        val hs = radius * (0.055f + (i % 3) * 0.022f)
        val alpha = sin(rise * PI.toFloat()).coerceIn(0f, 1f) * 0.85f
        withTransform({
            translate(hx, hy)
            scale(hs, hs, Offset.Zero)
        }) {
            val heart = Path().apply {
                moveTo(0f, 0.38f)
                cubicTo(-0.55f, 0.02f, -0.42f, -0.42f, -0.2f, -0.42f)
                cubicTo(-0.07f, -0.42f, 0f, -0.32f, 0f, -0.24f)
                cubicTo(0f, -0.32f, 0.07f, -0.42f, 0.2f, -0.42f)
                cubicTo(0.42f, -0.42f, 0.55f, 0.02f, 0f, 0.38f)
                close()
            }
            drawPath(heart, Color(0xFFFF5CA8), alpha = alpha)
        }
    }
    val bob = sin(p * 1.6f) * radius * 0.025f
    val faceR = radius * 0.58f
    val faceC = Offset(center.x, center.y - radius * 0.22f + bob)
    val hair = Color(0xFFC9A8F0)
    val hairShade = Color(0xFFAC82E0)
    val skin = Color(0xFFFFE3D0)
    val ink = Color(0xFF33202B)
    withTransform({
        rotate(sin(p * 1.1f) * 3f, faceC)
    }) {
        // Lavender hair + cat ears.
        drawOval(
            color = hair,
            topLeft = Offset(faceC.x - faceR * 1.20f, faceC.y - faceR * 1.22f),
            size = Size(faceR * 2.40f, faceR * 2.75f),
        )
        drawCatEars(faceC, faceR, hairShade, Color(0xFFFFB3D9))
        // Face.
        drawOval(
            color = skin,
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.94f),
            size = Size(faceR * 1.68f, faceR * 1.94f),
        )
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f)
            quadraticTo(
                faceC.x - faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x, faceC.y - faceR * 1.12f,
            )
            quadraticTo(
                faceC.x + faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x + faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            quadraticTo(
                faceC.x + faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x, faceC.y - faceR * 0.54f,
            )
            quadraticTo(
                faceC.x - faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            close()
        }
        drawPath(fringe, hair)
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = hair,
                topLeft = Offset(
                    faceC.x + side * faceR * 0.88f - faceR * 0.16f,
                    faceC.y - faceR * 0.52f,
                ),
                size = Size(faceR * 0.32f, faceR * 1.45f),
            )
        }
        drawBlush(faceC, faceR * 0.95f, strength = 1f)
        // Happy closed eyes + small smile.
        val eyeY = faceC.y - faceR * 0.02f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.38f
            drawArc(
                color = ink,
                startAngle = 200f, sweepAngle = 140f, useCenter = false,
                topLeft = Offset(ex - faceR * 0.18f, eyeY - faceR * 0.15f),
                size = Size(faceR * 0.36f, faceR * 0.30f),
                style = Stroke(width = faceR * 0.065f, cap = StrokeCap.Round),
            )
        }
        drawArc(
            color = ink,
            startAngle = 30f, sweepAngle = 120f, useCenter = false,
            topLeft = Offset(faceC.x - faceR * 0.15f, faceC.y + faceR * 0.34f),
            size = Size(faceR * 0.30f, faceR * 0.26f),
            style = Stroke(width = faceR * 0.055f, cap = StrokeCap.Round),
        )
        // Arms reaching forward holding the rose.
        val roseC = Offset(
            center.x + sin(p * 1.6f) * radius * 0.02f,
            center.y + radius * 0.48f + bob,
        )
        for (side in listOf(-1f, 1f)) {
            drawLine(
                skin,
                Offset(faceC.x + side * faceR * 0.62f, faceC.y + faceR * 1.05f),
                Offset(roseC.x + side * radius * 0.10f, roseC.y + radius * 0.22f),
                strokeWidth = faceR * 0.22f, cap = StrokeCap.Round,
            )
        }
        // Stem + leaves.
        drawLine(
            Color(0xFF2E9E5B),
            Offset(roseC.x, roseC.y + radius * 0.10f),
            Offset(roseC.x, roseC.y + radius * 0.42f),
            strokeWidth = radius * 0.045f, cap = StrokeCap.Round,
        )
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = Color(0xFF3FBF72),
                topLeft = Offset(
                    roseC.x + side * radius * 0.14f - radius * 0.11f,
                    roseC.y + radius * 0.24f,
                ),
                size = Size(radius * 0.22f, radius * 0.11f),
            )
        }
        // The rose itself, big in the foreground, petals layered.
        val rr = radius * (0.30f + 0.015f * sin(p * 2.2f))
        for (i in 0 until 6) {
            val a = i * (2f * PI.toFloat() / 6f) + p * 0.15f
            drawCircle(
                Color(0xFFD92B45),
                rr * 0.52f,
                Offset(roseC.x + cos(a) * rr * 0.48f, roseC.y + sin(a) * rr * 0.48f),
            )
        }
        drawCircle(Color(0xFFE83A4D), rr * 0.72f, roseC)
        drawArc(
            color = Color(0xFFB81F36),
            startAngle = 20f, sweepAngle = 300f, useCenter = false,
            topLeft = Offset(roseC.x - rr * 0.42f, roseC.y - rr * 0.42f),
            size = Size(rr * 0.84f, rr * 0.84f),
            style = Stroke(width = rr * 0.14f, cap = StrokeCap.Round),
        )
        drawArc(
            color = Color(0xFFFF8FA8),
            startAngle = 140f, sweepAngle = 220f, useCenter = false,
            topLeft = Offset(roseC.x - rr * 0.24f, roseC.y - rr * 0.24f),
            size = Size(rr * 0.48f, rr * 0.48f),
            style = Stroke(width = rr * 0.12f, cap = StrokeCap.Round),
        )
        drawCircle(Color(0xFFFFB3C2), rr * 0.13f, roseC)
        // Hands cupping the stem.
        for (side in listOf(-1f, 1f)) {
            drawCircle(
                skin, radius * 0.085f,
                Offset(roseC.x + side * radius * 0.10f, roseC.y + radius * 0.24f),
            )
        }
    }
}

/**
 * Shy reaction (v27): an original purple-haired chibi blushing over
 * her whole face, both hands on her cheeks, small wavy mouth, little
 * steam clouds of embarrassment above her head. Fires on compliments.
 * Inspired by a reference the user shared; no copied artwork.
 */
fun DrawScope.drawShyFace(
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 0.8f else phase
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFFFF0F7), Color(0xFFFFD9EC), Color(0xFFE8D7FF)),
            center = Offset(center.x, center.y - radius * 0.3f),
            radius = radius * 1.3f,
        ),
        radius = radius, center = center,
    )
    val sway = sin(p * 1.8f) * radius * 0.03f
    val faceR = radius * 0.64f
    val faceC = Offset(center.x + sway, center.y + radius * 0.10f)
    val hair = Color(0xFF9A6BFF)
    val hairShade = Color(0xFF7C4DE0)
    val skin = Color(0xFFFFE3D0)
    val ink = Color(0xFF33202B)
    withTransform({
        rotate(sin(p * 1.8f) * 4f, faceC)
    }) {
        // Purple hair mass + side puffs.
        drawOval(
            color = hair,
            topLeft = Offset(faceC.x - faceR * 1.20f, faceC.y - faceR * 1.24f),
            size = Size(faceR * 2.40f, faceR * 2.75f),
        )
        for (side in listOf(-1f, 1f)) {
            drawCircle(
                hairShade, faceR * 0.32f,
                Offset(faceC.x + side * faceR * 0.94f, faceC.y - faceR * 0.88f),
            )
        }
        // Face, then a whole-face blush wash.
        drawOval(
            color = skin,
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.94f),
            size = Size(faceR * 1.68f, faceR * 1.94f),
        )
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFF6FA5).copy(alpha = 0.55f),
                    Color(0xFFFF6FA5).copy(alpha = 0.12f),
                ),
                center = Offset(faceC.x, faceC.y + faceR * 0.25f),
                radius = faceR * 0.95f,
            ),
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.94f),
            size = Size(faceR * 1.68f, faceR * 1.94f),
        )
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f)
            quadraticTo(
                faceC.x - faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x, faceC.y - faceR * 1.12f,
            )
            quadraticTo(
                faceC.x + faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x + faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            quadraticTo(
                faceC.x + faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x, faceC.y - faceR * 0.54f,
            )
            quadraticTo(
                faceC.x - faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            close()
        }
        drawPath(fringe, hair)
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = hair,
                topLeft = Offset(
                    faceC.x + side * faceR * 0.88f - faceR * 0.16f,
                    faceC.y - faceR * 0.52f,
                ),
                size = Size(faceR * 0.32f, faceR * 1.45f),
            )
        }
        drawBlush(faceC, faceR * 0.98f, strength = 1f)
        // Eyes glancing down-side, shy.
        val eyeY = faceC.y - faceR * 0.02f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.38f
            drawOval(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFB79CFF), Color(0xFF7C4DE0)),
                    startY = eyeY - faceR * 0.20f,
                    endY = eyeY + faceR * 0.20f,
                ),
                topLeft = Offset(ex - faceR * 0.14f, eyeY - faceR * 0.20f),
                size = Size(faceR * 0.28f, faceR * 0.40f),
            )
            drawOval(
                color = ink,
                topLeft = Offset(
                    ex - faceR * 0.06f + faceR * 0.04f,
                    eyeY - faceR * 0.02f,
                ),
                size = Size(faceR * 0.12f, faceR * 0.22f),
            )
            drawCircle(
                Color.White.copy(alpha = 0.9f), faceR * 0.04f,
                Offset(ex - faceR * 0.03f, eyeY - faceR * 0.08f),
            )
            // Worried-shy brow slanting up at the inner side.
            drawLine(
                ink,
                Offset(ex - side * faceR * 0.20f, eyeY - faceR * 0.38f),
                Offset(ex + side * faceR * 0.20f, eyeY - faceR * 0.28f),
                strokeWidth = faceR * 0.045f, cap = StrokeCap.Round,
            )
        }
        // Small wavy mouth.
        val mouthC = Offset(faceC.x, faceC.y + faceR * 0.52f)
        val wave = Path().apply {
            moveTo(mouthC.x - faceR * 0.18f, mouthC.y)
            quadraticTo(
                mouthC.x - faceR * 0.09f, mouthC.y - faceR * 0.09f,
                mouthC.x, mouthC.y,
            )
            quadraticTo(
                mouthC.x + faceR * 0.09f, mouthC.y + faceR * 0.09f,
                mouthC.x + faceR * 0.18f, mouthC.y,
            )
        }
        drawPath(
            wave, ink,
            style = Stroke(width = faceR * 0.05f, cap = StrokeCap.Round),
        )
        // Both hands pressed to her cheeks.
        for (side in listOf(-1f, 1f)) {
            val handC = Offset(
                faceC.x + side * faceR * 0.78f,
                faceC.y + faceR * 0.42f + sin(p * 3f + side) * faceR * 0.02f,
            )
            drawCircle(skin, faceR * 0.27f, handC)
            for (f in -1..1) {
                drawLine(
                    skin,
                    Offset(handC.x + f * faceR * 0.12f, handC.y - faceR * 0.16f),
                    Offset(
                        handC.x + f * faceR * 0.14f - side * faceR * 0.04f,
                        handC.y - faceR * 0.40f,
                    ),
                    strokeWidth = faceR * 0.09f, cap = StrokeCap.Round,
                )
            }
        }
        // Steam clouds of embarrassment above her head.
        for (i in 0 until 4) {
            val rise = ((p * 0.45f) + i * 0.27f) % 1f
            val sx = faceC.x + (i - 1.5f) * faceR * 0.42f +
                sin(p * 2f + i * 1.7f) * faceR * 0.06f
            val sy = faceC.y - faceR * (1.18f + rise * 0.42f)
            val sr = faceR * (0.13f + rise * 0.12f)
            drawCircle(
                Color.White.copy(alpha = 0.85f * (1f - rise)),
                sr, Offset(sx, sy),
            )
            drawCircle(
                Color.White.copy(alpha = 0.7f * (1f - rise)),
                sr * 0.7f, Offset(sx + sr * 0.8f, sy + sr * 0.3f),
            )
        }
    }
}

/**
 * Cry reaction (v27): an original purple-haired chibi bawling in the
 * Orb — eyes squeezed shut, mouth wide open, twin tear streams down
 * her cheeks, tear drops flying, manga speed lines behind her.
 * Fires on sad/crying chat. Inspired by a reference the user
 * shared; no copied artwork.
 */
fun DrawScope.drawCryFace(
    center: Offset,
    radius: Float,
    phase: Float,
    reducedMotion: Boolean = false,
) {
    val p = if (reducedMotion) 0.9f else phase
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFFF3EFFF), Color(0xFFDCD2FF), Color(0xFFB9C8F5)),
            center = Offset(center.x, center.y - radius * 0.3f),
            radius = radius * 1.3f,
        ),
        radius = radius, center = center,
    )
    // Manga speed lines radiating behind her.
    for (i in 0 until 16) {
        val a = i * (2f * PI.toFloat() / 16f)
        val r1 = radius * 0.78f
        val r2 = radius * (0.92f + 0.05f * sin(p * 5f + i * 1.3f))
        drawLine(
            Color(0xFF8FA8E8).copy(alpha = 0.65f),
            Offset(center.x + cos(a) * r1, center.y + sin(a) * r1),
            Offset(center.x + cos(a) * r2, center.y + sin(a) * r2),
            strokeWidth = radius * 0.022f, cap = StrokeCap.Round,
        )
    }
    val shake = sin(p * 10f) * radius * 0.012f
    val faceR = radius * 0.64f
    val faceC = Offset(
        center.x + shake,
        center.y + radius * 0.08f + sin(p * 6f) * radius * 0.015f,
    )
    val hair = Color(0xFF9A6BFF)
    val hairShade = Color(0xFF7C4DE0)
    val skin = Color(0xFFFFE3D0)
    val ink = Color(0xFF33202B)
    val tear = Color(0xFF57C7E8)
    withTransform({
        rotate(sin(p * 4f) * 3f, faceC)
    }) {
        // Purple hair mass + puffs.
        drawOval(
            color = hair,
            topLeft = Offset(faceC.x - faceR * 1.20f, faceC.y - faceR * 1.24f),
            size = Size(faceR * 2.40f, faceR * 2.75f),
        )
        for (side in listOf(-1f, 1f)) {
            drawCircle(
                hairShade, faceR * 0.32f,
                Offset(faceC.x + side * faceR * 0.94f, faceC.y - faceR * 0.88f),
            )
        }
        // Face.
        drawOval(
            color = skin,
            topLeft = Offset(faceC.x - faceR * 0.84f, faceC.y - faceR * 0.94f),
            size = Size(faceR * 1.68f, faceR * 1.94f),
        )
        val fringe = Path().apply {
            moveTo(faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f)
            quadraticTo(
                faceC.x - faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x, faceC.y - faceR * 1.12f,
            )
            quadraticTo(
                faceC.x + faceR * 0.88f, faceC.y - faceR * 1.18f,
                faceC.x + faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            quadraticTo(
                faceC.x + faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x, faceC.y - faceR * 0.54f,
            )
            quadraticTo(
                faceC.x - faceR * 0.45f, faceC.y - faceR * 0.64f,
                faceC.x - faceR * 0.90f, faceC.y - faceR * 0.36f,
            )
            close()
        }
        drawPath(fringe, hair)
        for (side in listOf(-1f, 1f)) {
            drawOval(
                color = hair,
                topLeft = Offset(
                    faceC.x + side * faceR * 0.88f - faceR * 0.16f,
                    faceC.y - faceR * 0.52f,
                ),
                size = Size(faceR * 0.32f, faceR * 1.45f),
            )
        }
        drawBlush(faceC, faceR * 0.92f, strength = 0.55f)
        // Brows slanted up in sorrow + eyes squeezed shut (> <).
        val eyeY = faceC.y - faceR * 0.04f
        for (side in listOf(-1f, 1f)) {
            val ex = faceC.x + side * faceR * 0.38f
            drawLine(
                ink,
                Offset(ex - side * faceR * 0.22f, eyeY - faceR * 0.30f),
                Offset(ex + side * faceR * 0.22f, eyeY - faceR * 0.44f),
                strokeWidth = faceR * 0.05f, cap = StrokeCap.Round,
            )
            // Squeezed-shut eye: tight downward arc with lash ticks.
            drawArc(
                color = ink,
                startAngle = 15f, sweepAngle = 150f, useCenter = false,
                topLeft = Offset(ex - faceR * 0.22f, eyeY - faceR * 0.16f),
                size = Size(faceR * 0.44f, faceR * 0.34f),
                style = Stroke(width = faceR * 0.07f, cap = StrokeCap.Round),
            )
            for (lash in -1..1) {
                drawLine(
                    ink,
                    Offset(ex + lash * faceR * 0.14f, eyeY + faceR * 0.14f),
                    Offset(
                        ex + lash * faceR * 0.17f,
                        eyeY + faceR * 0.24f,
                    ),
                    strokeWidth = faceR * 0.04f, cap = StrokeCap.Round,
                )
            }
            // Twin tear stream down the cheek, wobbling.
            val streamX = ex + sin(p * 7f + side) * faceR * 0.02f
            drawLine(
                tear.copy(alpha = 0.85f),
                Offset(streamX, eyeY + faceR * 0.10f),
                Offset(streamX + side * faceR * 0.06f, faceC.y + faceR * 0.95f),
                strokeWidth = faceR * 0.17f, cap = StrokeCap.Round,
            )
            drawLine(
                Color.White.copy(alpha = 0.65f),
                Offset(streamX - faceR * 0.04f, eyeY + faceR * 0.16f),
                Offset(
                    streamX + side * faceR * 0.06f - faceR * 0.04f,
                    faceC.y + faceR * 0.88f,
                ),
                strokeWidth = faceR * 0.05f, cap = StrokeCap.Round,
            )
        }
        // Mouth wide open bawling, tongue visible.
        val mouthC = Offset(faceC.x, faceC.y + faceR * 0.58f)
        val open = 0.85f + 0.15f * sin(p * 6f)
        drawOval(
            color = Color(0xFF8A3B4D),
            topLeft = Offset(
                mouthC.x - faceR * 0.24f, mouthC.y - faceR * 0.26f * open,
            ),
            size = Size(faceR * 0.48f, faceR * 0.52f * open),
        )
        drawOval(
            color = Color(0xFFFF8FA8),
            topLeft = Offset(
                mouthC.x - faceR * 0.16f,
                mouthC.y + faceR * 0.26f * open - faceR * 0.16f,
            ),
            size = Size(faceR * 0.32f, faceR * 0.16f),
        )
        // Tear drops flying off both sides.
        for (i in 0 until 8) {
            val side = if (i % 2 == 0) -1f else 1f
            val fly = ((p * 0.8f) + i * 0.23f) % 1f
            val dx = faceC.x + side * faceR * (0.85f + fly * 0.65f)
            val dy = eyeY + faceR * (0.05f + fly * fly * 0.85f) -
                fly * faceR * 0.35f
            val dr = faceR * 0.085f * (1f - fly * 0.35f)
            val drop = Path().apply {
                moveTo(dx, dy - dr * 1.7f)
                quadraticTo(dx + dr, dy, dx, dy + dr)
                quadraticTo(dx - dr, dy, dx, dy - dr * 1.7f)
                close()
            }
            drawPath(drop, tear.copy(alpha = 1f - fly * 0.55f))
        }
        // Little fists rubbing near her cheeks.
        for (side in listOf(-1f, 1f)) {
            val fistC = Offset(
                faceC.x + side * faceR * 0.92f,
                faceC.y + faceR * 0.62f + sin(p * 8f + side * 2f) * faceR * 0.05f,
            )
            drawCircle(skin, faceR * 0.22f, fistC)
        }
    }
}
