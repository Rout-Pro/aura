package com.aura.aura_ui.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================================
// LIQUID GLASS — frosted-glass primitives matching the approved preview
// (aura-liquid-glass-preview.html): translucent white fills (7–12%), 1px
// hairline borders (white ~14%), a specular highlight along the top edge,
// large soft corners (26–36dp), and faint ambient colour glows behind the
// glass so the translucency actually reads as frosted.
//
// True backdrop blur is not available in Compose without a heavy dependency
// (RenderEffect blurs a layer's own content, not what sits behind it), so
// the frosted look is built from layered translucency over the soft ambient
// glows in [AuraAmbientBackground]. Everything here is static drawing —
// no per-frame work — so scrolling and tab switches stay at 60fps.
// ============================================================================

object LiquidGlass {
    val Bg = Color(0xFF050507)
    val Ink = Color(0xFFF4F4F6)
    val InkDim = Color(0x9EF4F4F6) // ink at 62%
    val InkFaint = Color(0x61F4F4F6) // ink at 38%
    val Fill = Color(0x12FFFFFF) // white 7%
    val FillStrong = Color(0x1FFFFFFF) // white 12%
    val Stroke = Color(0x24FFFFFF) // white 14% hairline
    val StrokeSoft = Color(0x14FFFFFF) // white 8% hairline
    val AccentGreen = Color(0xFF2EE66B)
    val ShapeCard = RoundedCornerShape(30.dp)
    val ShapeCardSmall = RoundedCornerShape(26.dp)
    val ShapeHero = RoundedCornerShape(36.dp)
    val ShapePill = RoundedCornerShape(percent = 50)

    /** Card fill: light falls from the top-left, like the preview's 160deg wash. */
    val cardBrush: Brush = Brush.linearGradient(
        colors = listOf(
            Color(0x1CFFFFFF), // white 11%
            Color(0x0BFFFFFF), // white ~4.5%
            Color(0x11FFFFFF), // white ~6.5%
        ),
    )

    /** Stronger fill for chips / buttons sitting on glass. */
    val strongBrush: Brush = Brush.linearGradient(
        colors = listOf(
            Color(0x21FFFFFF), // white 13%
            Color(0x0DFFFFFF), // white 5%
        ),
    )
}

/**
 * Frosted-glass surface: translucent gradient fill, 1px hairline border and
 * a specular top highlight (brightest at the top edge, fading by ~26% of
 * the height), clipped to [shape].
 */
fun Modifier.liquidGlass(
    shape: Shape = LiquidGlass.ShapeCard,
    strong: Boolean = false,
): Modifier = this
    .clip(shape)
    .background(if (strong) LiquidGlass.strongBrush else LiquidGlass.cardBrush)
    .drawBehind {
        // Specular sheen under the content, over the fill.
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(Color(0x24FFFFFF), Color.Transparent),
                startY = 0f,
                endY = size.height * 0.26f,
            ),
        )
        // Crisp 1px light line right on the top edge.
        drawLine(
            color = Color(0x33FFFFFF),
            start = Offset(0f, 0.5f),
            end = Offset(size.width, 0.5f),
            strokeWidth = 1f,
        )
    }
    .border(1.dp, if (strong) LiquidGlass.Stroke else LiquidGlass.StrokeSoft, shape)

/**
 * The ambient backdrop every glass screen sits on: near-black canvas with
 * very faint purple / teal / orange / pink glows (preview blobs b1–b4).
 * Static radial gradients — drawn once, never animated — so the glass
 * above it looks frosted without any blur pass or frame cost.
 */
@Composable
fun AuraAmbientBackground(modifier: Modifier = Modifier) {
    Box(modifier = modifier.ambientGlow())
}

/** Ambient backdrop as a modifier, for screens that paint their own canvas. */
fun Modifier.ambientGlow(): Modifier = this
    .background(LiquidGlass.Bg)
    .drawBehind {
        fun glow(center: Offset, radius: Float, color: Color) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color, Color.Transparent),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
        // Purple, top-left (preview b1, violet at ~16%).
        glow(
            center = Offset(size.width * 0.16f, -size.height * 0.04f),
            radius = size.width * 0.72f,
            color = Color(0x297A6CFF),
        )
        // Teal, right edge (preview b2, ~10%).
        glow(
            center = Offset(size.width * 1.04f, size.height * 0.32f),
            radius = size.width * 0.58f,
            color = Color(0x1A37E0C8),
        )
        // Orange, bottom (preview b3, ~8%).
        glow(
            center = Offset(size.width * 0.44f, size.height * 1.08f),
            radius = size.width * 0.78f,
            color = Color(0x14FF8C3C),
        )
        // Pink, left edge (preview b4, ~7%).
        glow(
            center = Offset(-size.width * 0.10f, size.height * 0.58f),
            radius = size.width * 0.46f,
            color = Color(0x12FF6BC0),
        )
    }

/**
 * Small ON/OFF state pill shown beside toggles (preview `.state-pill`):
 * green-tinted when on, quiet glass when off. Makes switch state readable
 * at a glance even before the thumb position registers.
 */
@Composable
fun GlassStatePill(checked: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(LiquidGlass.ShapePill)
            .background(if (checked) Color(0x292EE66B) else Color(0x12FFFFFF))
            .border(
                1.dp,
                if (checked) Color(0x662EE66B) else Color(0x1AFFFFFF),
                LiquidGlass.ShapePill,
            )
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = if (checked) "ON" else "OFF",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.8.sp,
            ),
            color = if (checked) Color(0xFF5DF08C) else LiquidGlass.InkFaint,
            maxLines = 1,
        )
    }
}
