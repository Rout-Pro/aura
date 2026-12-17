package com.aura.aura_ui.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset as GeoOffset
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

// ============================================================================
// LIQUID GLASS — frosted-glass primitives matching the approved preview
// (aura-liquid-glass-preview.html): translucent white fills (7–12%), 1px
// hairline borders (white ~14%), a specular highlight along the top edge,
// large soft corners (26–36dp), and faint ambient colour glows behind the
// glass so the translucency actually reads as frosted.
//
// True backdrop blur is not available in Compose without a heavy dependency
// (RenderEffect / Modifier.blur blur a layer's OWN content, never what sits
// behind it; a capture-and-blur backdrop would re-rasterise the screen every
// scroll frame and worsen the lag this app already fights). So there are two
// materials here:
//  - [liquidGlass] for cards sitting ON the ambient backdrop: light
//    translucency is fine, nothing readable scrolls behind a card.
//  - [frostedGlass] for chrome that floats OVER scrolling content (the dock,
//    the Home header): a near-opaque frosted base (88–92% dark) under the
//    same sheen/border, so content behind it survives only as a faint colour
//    hint — text behind the dock must never be readable (v15 video: the dock
//    was 38% opaque and the screen text read straight through it).
// Everything here is static drawing — no per-frame work — so scrolling and
// tab switches stay at 60fps.
// ============================================================================

object LiquidGlass {
    /** Deep navy-black canvas. Kept in sync with Capsule.canvas, Mono.Canvas
     *  and Theme.background — change all four together or screens drift apart. */
    val Bg = Color(0xFF000000)
    val Ink = Color(0xFFF4F4F6)
    val InkDim = Color(0x9EF4F4F6) // ink at 62%
    val InkFaint = Color(0x61F4F4F6) // ink at 38%
    val Fill = Color(0x12FFFFFF) // white 7%
    val FillStrong = Color(0x1FFFFFFF) // white 12%
    val Stroke = Color(0x24FFFFFF) // white 14% hairline
    val StrokeSoft = Color(0x14FFFFFF) // white 8% hairline
    val AccentGreen = Color(0xFF2EE66B)
    /** Semantic red (Mono.Blood): destructive / error only, never decorative. */
    val Danger = Color(0xFFFF453A)
    val DangerSoft = Color(0x1FFF453A) // red 12% field behind danger actions
    val DangerStroke = Color(0x40FF453A) // red 25% hairline
    /** Row divider inside a glass card: quieter than the card's own hairline. */
    val Divider = Color(0x0FFFFFFF) // white 6%
    /**
     * Near-opaque sheet base for dialogs / bottom sheets (preview `.sheet`:
     * rgba(52,52,62,.82) over black). Glass fills alone are 7–13% white with
     * no backdrop blur behind them, so a dialog painted only with [cardBrush]
     * lets the busy screen show straight through its text; sheets sit on this
     * first, then the glass wash + hairline on top.
     */
    val Sheet = Color(0xF21B1B21)
    val ShapeCard = RoundedCornerShape(30.dp)
    val ShapeCardSmall = RoundedCornerShape(26.dp)
    val ShapeHero = RoundedCornerShape(36.dp)
    val ShapePill = RoundedCornerShape(percent = 50)
    /** Inset well for code blocks / copyable values sitting on glass. */
    val ShapeWell = RoundedCornerShape(16.dp)
    /** Small rounded square behind a row icon (matches Mono.ShapeChip). */
    val ShapeIconWell = RoundedCornerShape(13.dp)

    /** Card fill: light falls from the top-left, like the preview's 160deg wash. */
    val cardBrush: Brush = Brush.linearGradient(
        colors = listOf(
            Color(0x1CFFFFFF), // white 11%
            Color(0x0BFFFFFF), // white ~4.5%
            // Slightly darker than the old 6.5%: folds in the bottom shade
            // the glass modifier used to paint as a third full-card rect.
            Color(0x0DFFFFFF), // white ~5%
        ),
    )

    /** Stronger fill for chips / buttons sitting on glass. */
    val strongBrush: Brush = Brush.linearGradient(
        colors = listOf(
            Color(0x21FFFFFF), // white 13%
            Color(0x0DFFFFFF), // white 5%
        ),
    )

    /**
     * Frosted base for chrome floating over scrolling content (dock, Home
     * header). At 92%→88% dark, white text behind it keeps only ~10% of its
     * luminance — a soft colour hint, never readable glyphs — while the
     * gradient + sheen still read as glass rather than a flat black bar.
     * Do not lower these alphas toward the card fills above: that is exactly
     * the see-through dock the v15 video showed.
     */
    // Deep navy, not grey (v18 screenshot verdict: the old 0x1B1B21 base
    // under a 13% white strong-brush + 14% sheen stacked into a pale grey
    // slab). Alpha stays high because there is no backdrop blur: ~12% of
    // what scrolls behind survives as a colour hint, never readable text.
    val FrostedTop: Color = Color(0xFF151B2E).copy(alpha = 0.90f)
    val FrostedBottom: Color = Color(0xFF0A0E1A).copy(alpha = 0.87f)
    val frostedBrush: Brush = Brush.verticalGradient(
        colors = listOf(FrostedTop, FrostedBottom),
    )

    /**
     * Home header variant: a touch denser at the top so the status-bar area
     * and the wordmark row sit on one calm frosted layer, easing off at the
     * bottom edge where it meets the scrolling content.
     */
    // v39 home dock — Look 10 "Clear Ice Rim" (Gyan's pick): ice tint
    // rgba(214,232,238) raised from the preview's .76 to .88/.86 alpha
    // with 38dp backdrop blur, so scrolling text behind stays unreadable
    // (frosted, never transparent — the v37 lesson).
    val HomeDockIceTop: Color = Color(214, 232, 238).copy(alpha = 0.88f)
    val HomeDockIceBottom: Color = Color(196, 222, 232).copy(alpha = 0.86f)
    val HomeDockIcon: Color = Color(0xFF2F454F)
    val HomeDockSelectedBg: Color = Color(0xFF17333F)
    val HomeDockSelectedFg: Color = Color(0xFFEAF6FA)
    val HeaderTop: Color = Color(0xFF141419).copy(alpha = 0.94f)
    val HeaderBottom: Color = Color(0xFF0C0C10).copy(alpha = 0.90f)
    val headerBrush: Brush = Brush.verticalGradient(
        colors = listOf(HeaderTop, HeaderBottom),
    )
}

/**
 * Frosted-glass chrome surface: the near-opaque [LiquidGlass.frostedBrush]
 * base under the usual [liquidGlass] sheen, sweep and hairline. Use this —
 * not plain [liquidGlass] — for anything that floats over scrolling text
 * (the bottom dock). Static drawing only; no blur pass, no per-frame cost.
 */
fun Modifier.frostedGlass(shape: Shape = LiquidGlass.ShapePill): Modifier = this
    .clip(shape)
    .background(LiquidGlass.frostedBrush)
    // Deliberately NOT liquidGlass(strong = true): stacking its 13% white
    // fill + sheen + sweep over the frosted base is what turned the dock
    // pale grey in the v17 screenshot. One quiet sheen + the preview's
    // 17% hairline is enough for the glass to read.
    .drawWithCache {
        val sheenBrush = Brush.verticalGradient(
            colors = listOf(Color(0x2EFFFFFF), Color.Transparent),
            startY = 0f,
            endY = size.height * 0.42f,
        )
        onDrawBehind {
            drawRect(brush = sheenBrush)
            drawLine(
                color = Color(0x66FFFFFF),
                start = Offset(0f, 0.5f),
                end = Offset(size.width, 0.5f),
                strokeWidth = 1f,
            )
        }
    }
    .border(1.dp, Color(0x47FFFFFF), shape)


/**
 * v39 dock material — Look 10 "Clear Ice Rim" (Gyan's pick from the
 * 10-look preview, 2026-12-16): ice tint rgba(214,232,238) at .88/.86
 * alpha (preview .76 raised so behind-text stays unreadable), 1px
 * border rgba(255,255,255,.9), chamakti specular rim (1.5px white),
 * ice glow rgba(150,210,230,.28) + outer ring rgba(190,228,240,.18).
 * Split Liquid Island shape and Settings circle share this material.
 *
 * Real backdrop blur, bounded to the dock island only: the shell records
 * the NavHost content into [backdrop] (display list; the content itself
 * still draws directly and opaquely — no translucent full-screen layer,
 * which is what ghosted in v24) and each island draws that layer back
 * clipped to its pill, offset to its own position, with a 38dp blur +
 * 165% saturation RenderEffect (preview values). Only the pill-sized
 * clip is composited, so scrolling stays lag/ghosting-free. Android
 * < 12 has no RenderEffect: there the ice tint deepens to .95 alpha
 * instead of sharp see-through text.
 */
@Composable
fun Modifier.dockTintedGlass(
    shape: Shape,
    backdrop: GraphicsLayer?,
    backdropOrigin: () -> GeoOffset,
): Modifier {
    var islandPos by remember { mutableStateOf(GeoOffset.Zero) }
    var lastBlurRadius by remember { mutableStateOf(-1f) }
    val canBlur = android.os.Build.VERSION.SDK_INT >= 31 && backdrop != null
    // v40 Glass Studio: user-tuned blur/rim/glow/opacity, clamped inside
    // frosted limits by GlassStudioSettings (opacity floor 0.80 — the dock
    // can never go transparent, behind-text stays unreadable).
    val glassContext = androidx.compose.ui.platform.LocalContext.current
    remember(glassContext) { com.aura.aura_ui.irisos.GlassStudioPrefs.hydrate(glassContext) }
    val glass by com.aura.aura_ui.irisos.GlassStudioPrefs.settings
        .collectAsStateWithLifecycle()
    return this
        .onGloballyPositioned { islandPos = it.positionInRoot() }
        .shadow(
            elevation = 18.dp,
            shape = shape,
            clip = false,
            ambientColor = Color(150, 210, 230).copy(alpha = 0.28f * glass.glow),
            spotColor = Color(150, 210, 230).copy(alpha = 0.28f * glass.glow),
        )
        .clip(shape)
        .drawWithCache {
            val tintBrush = Brush.linearGradient(
                colors = if (canBlur) {
                    // Clear Ice: light ice glass over the dark app —
                    // alpha high enough that blurred text behind is a
                    // soft hint only, never readable glyphs.
                    listOf(
                        Color(214, 232, 238).copy(alpha = glass.opacity),
                        Color(196, 222, 232).copy(
                            alpha = (glass.opacity - 0.02f).coerceAtLeast(0.78f),
                        ),
                    )
                } else {
                    // Pre-Android-12 fallback: same ice, deeper alpha
                    // so content behind never reads as sharp text.
                    listOf(
                        Color(214, 232, 238).copy(alpha = 0.95f),
                        Color(196, 222, 232).copy(alpha = 0.94f),
                    )
                },
                start = GeoOffset(0f, 0f),
                end = GeoOffset(size.width, size.height),
            )
            val bottomSheen = Brush.verticalGradient(
                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.10f)),
                startY = size.height * 0.55f,
                endY = size.height,
            )
            val topSheen = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.20f),
                    Color.White.copy(alpha = 0.04f),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = size.height * 0.65f,
            )
            val pillPath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 0f, top = 0f,
                        right = size.width, bottom = size.height,
                        cornerRadius = CornerRadius(size.height / 2f),
                    ),
                )
            }
            onDrawBehind {
                if (canBlur && backdrop != null) {
                    val radius = glass.blurDp.dp.toPx()
                    if (backdrop.renderEffect == null ||
                        lastBlurRadius != radius
                    ) {
                        lastBlurRadius = radius
                        backdrop.renderEffect =
                            BlurEffect(radius, radius, TileMode.Clamp)
                        backdrop.colorFilter = ColorFilter.colorMatrix(
                            ColorMatrix().apply { setToSaturation(1.65f) },
                        )
                    }
                    val origin = backdropOrigin()
                    clipPath(pillPath) {
                        translate(
                            left = origin.x - islandPos.x,
                            top = origin.y - islandPos.y,
                        ) {
                            drawLayer(backdrop)
                        }
                    }
                }
                drawRect(brush = tintBrush)
                drawRect(brush = topSheen)
                drawRect(brush = bottomSheen)
                // Chamakti rim: bright specular top edge, white .95.
                drawLine(
                    color = Color.White.copy(alpha = 0.35f + glass.rim * 0.60f),
                    start = GeoOffset(size.height / 2f, 0.75.dp.toPx()),
                    end = GeoOffset(size.width - size.height / 2f, 0.75.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
        .border(1.dp, Color.White.copy(alpha = 0.35f + glass.rim * 0.55f), shape)
}

/**
 * v41 dock-matching ice glass for floating chrome that sits INSIDE the
 * recorded NavHost content (the Settings search bar/chips/results), where
 * re-drawing the dock backdrop layer would feed back into itself. Same
 * Look 10 Clear Ice Rim identity as [dockTintedGlass] — ice tint, white
 * rim, ice glow, Glass Studio rim/glow — but with no backdrop blur, so
 * the tint alpha is clamped to 0.92+ : content scrolling behind stays a
 * soft colour hint, its text never readable (v41 screenshot: the old
 * dark search pill let "Terms of Service" read through the chips).
 * Pair with dark ink ([LiquidGlass.HomeDockSelectedBg] /
 * [LiquidGlass.HomeDockIcon]), exactly like the dock's own labels.
 */
@Composable
fun Modifier.dockIceGlass(shape: Shape): Modifier {
    val glassContext = androidx.compose.ui.platform.LocalContext.current
    remember(glassContext) { com.aura.aura_ui.irisos.GlassStudioPrefs.hydrate(glassContext) }
    val glass by com.aura.aura_ui.irisos.GlassStudioPrefs.settings
        .collectAsStateWithLifecycle()
    val topAlpha = glass.opacity.coerceIn(0.92f, 0.97f)
    return this
        .shadow(
            elevation = 16.dp,
            shape = shape,
            clip = false,
            ambientColor = Color(150, 210, 230).copy(alpha = 0.26f * glass.glow),
            spotColor = Color(150, 210, 230).copy(alpha = 0.26f * glass.glow),
        )
        .clip(shape)
        .drawWithCache {
            val tintBrush = Brush.linearGradient(
                colors = listOf(
                    Color(214, 232, 238).copy(alpha = topAlpha),
                    Color(196, 222, 232).copy(alpha = (topAlpha - 0.02f).coerceAtLeast(0.90f)),
                ),
                start = GeoOffset(0f, 0f),
                end = GeoOffset(size.width, size.height),
            )
            val topSheen = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.22f),
                    Color.White.copy(alpha = 0.04f),
                    Color.Transparent,
                ),
                startY = 0f,
                endY = size.height * 0.65f,
            )
            onDrawBehind {
                drawRect(brush = tintBrush)
                drawRect(brush = topSheen)
                drawLine(
                    color = Color.White.copy(alpha = 0.35f + glass.rim * 0.60f),
                    start = GeoOffset(size.height / 2f, 0.75.dp.toPx()),
                    end = GeoOffset(size.width - size.height / 2f, 0.75.dp.toPx()),
                    strokeWidth = 1.5.dp.toPx(),
                )
            }
        }
        .border(1.dp, Color.White.copy(alpha = 0.35f + glass.rim * 0.55f), shape)
}

/**
 * Floating dock geometry — one place only. v23 final design (user's
 * "Ruby App Fixed Dock #06: Split Liquid Island (Zero-Clip)"): two
 * frosted liquid-glass islands — a wide left pill (Home/Agent/MCP) and
 * a separate round right pill (Settings alone) — 10dp apart, 60dp
 * tall, 48dp tabs inside, fully round (999 radius). The selected tab
 * expands to flex [SelectedFlex] and shows its label beside the icon;
 * the rest are icon-only. Settings selected expands the right island
 * the same way while the left pill shrinks.
 *
 * Material honesty: the design asks for backdrop blur 28 + saturation.
 * Compose has no backdrop blur; a capture-and-blur backdrop would
 * re-rasterise scrolling content every frame and bring back the scroll
 * lag/ghosting fixed in v22. So the islands use the frosted material
 * above (near-opaque base + sheen/inset highlight + hairline border +
 * drop shadow) tuned to read as the same glass, static drawing only.
 * AuraAppShell lays the dock out with these; AuraScreenScaffold derives
 * scroll clearance from them, so the last card never hides behind it.
 */
object DockGeometry {
    /** Gap from each screen edge. */
    val SideMargin: Dp = 16.dp
    /** Gap above the system navigation-bar inset. */
    val BottomMargin: Dp = 10.dp
    val Height: Dp = 60.dp
    /** Inner padding around the tab row inside each island. */
    val InnerPadding: Dp = 6.dp
    /** Tab height inside an island: 60 - 6 - 6 = 48dp. */
    val PillHeight: Dp = Height - InnerPadding * 2
    /** Gap between the left island and the Settings island. */
    val IslandGap: Dp = 10.dp
    /** Selected tab flex; unselected tabs are flex 1. */
    const val SelectedFlex: Float = 2.35f
    const val UnselectedFlex: Float = 1f
    /** Unselected tab width; the selected tab is this × [SelectedFlex]. */
    val TabUnit: Dp = 48.dp

    /**
     * Design dock width (dp): both islands' padding + gap + all four
     * tab flexes at [TabUnit] = 24 + 10 + 5.35×48 = 290.8dp. At this
     * width the unselected Settings island is exactly 60×60 round.
     * Narrower screens scale the unit down (see islandWidths), wider
     * screens centre the dock at design width instead of stretching.
     */
    val DesignWidth: Float =
        InnerPadding.value * 4 + IslandGap.value +
            TabUnit.value * (SelectedFlex + UnselectedFlex * 3)
    /**
     * Breathing room between the dock's top edge and scrolled content.
     * 24dp since v22: at 18 the Home disclaimer still read as tucked
     * behind the dock on tall-nav phones.
     */
    val ClearanceGap: Dp = 24.dp

    /** Total bottom space screens reserve: inset + margin + dock + gap. */
    fun clearanceFor(navBarBottom: Dp): Dp =
        navBarBottom + BottomMargin + Height + ClearanceGap

    fun flexFor(selected: Boolean): Float =
        if (selected) SelectedFlex else UnselectedFlex

    /**
     * Zero-clip island widths for a dock of [totalWidth] (dp values as
     * floats): the two islands plus [IslandGap] always sum exactly to
     * [totalWidth], whatever the animated flexes are mid-spring, because
     * the tab unit is normalised by the flex sum. [flexes] are the four
     * tab flexes in order Home, Agent, MCP, Settings.
     *
     * @return left island width to right island width, in dp.
     */
    fun islandWidths(totalWidth: Float, flexes: List<Float>): Pair<Float, Float> {
        val gap = IslandGap.value
        val padding = InnerPadding.value * 2
        val sum = flexes.sum().coerceAtLeast(0.01f)
        val unit = (totalWidth - gap - padding * 2).coerceAtLeast(0f) / sum
        val left = padding + unit * flexes.take(3).sum()
        val right = padding + unit * (flexes.getOrNull(3) ?: UnselectedFlex)
        return left to right
    }

    /** One tab's width (dp) inside its island for the given flexes. */
    fun tabWidth(totalWidth: Float, flexes: List<Float>, index: Int): Float {
        val gap = IslandGap.value
        val padding = InnerPadding.value * 2
        val sum = flexes.sum().coerceAtLeast(0.01f)
        val unit = (totalWidth - gap - padding * 2).coerceAtLeast(0f) / sum
        return unit * (flexes.getOrNull(index) ?: UnselectedFlex)
    }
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
    // drawWithCache: the two brushes depend only on size, so they are
    // built once per size instead of on every draw (scrolling glass cards
    // redraw constantly; brush/shader allocation there is pure waste).
    .drawWithCache {
        // Specular sheen under the content, over the fill.
        val sheenBrush = Brush.verticalGradient(
            colors = listOf(Color(0x24FFFFFF), Color.Transparent),
            startY = 0f,
            endY = size.height * 0.26f,
        )
        // Diagonal light sweep: glass catching light from the top-left,
        // fading across the surface (layered transparency, no blur pass).
        val sweepBrush = Brush.linearGradient(
            colors = listOf(
                Color(0x14FFFFFF),
                Color.Transparent,
                Color(0x08FFFFFF),
            ),
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
        )
        onDrawBehind {
            // Two full-card rects (sheen + sweep). The old third rect — a
            // soft black shade pooling at the bottom edge — is folded into
            // cardBrush's darker final stop, so the depth reads the same
            // with one less full-card gradient pass per card per frame.
            drawRect(brush = sheenBrush)
            drawRect(brush = sweepBrush)
            // Crisp 1px light line right on the top edge.
            drawLine(
                color = Color(0x33FFFFFF),
                start = Offset(0f, 0.5f),
                end = Offset(size.width, 0.5f),
                strokeWidth = 1f,
            )
        }
    }
    .border(1.dp, if (strong) LiquidGlass.Stroke else LiquidGlass.StrokeSoft, shape)

/**
 * The ambient backdrop every glass screen sits on (v39 professional
 * finish): a calm charcoal gradient with one faint ice glow top-right
 * and one faint emerald glow bottom-left — no rainbow blobs, nothing
 * competing with the content. Static cached gradients, drawn once,
 * never animated, so there is no blur pass or per-frame cost.
 */
@Composable
fun AuraAmbientBackground(modifier: Modifier = Modifier) {
    Box(modifier = modifier.ambientGlow())
}

/** Ambient backdrop as a modifier, for screens that paint their own canvas. */
fun Modifier.ambientGlow(): Modifier = this
    .background(LiquidGlass.Bg)
    // drawWithCache: full-screen radial brushes depend only on size —
    // build once per size, reuse on every redraw.
    .drawWithCache {
        fun glowBrush(center: Offset, radius: Float, color: Color): Brush =
            Brush.radialGradient(
                colors = listOf(color, Color.Transparent),
                center = center,
                radius = radius,
            )
        // Clean vertical depth: charcoal top easing to near-black.
        val baseBrush = Brush.verticalGradient(
            colors = listOf(Color(0xFF0C1216), Color(0xFF070A0C), Color(0xFF050708)),
        )
        // Faint ice glow, top-right (matches the Clear Ice dock).
        val iceCenter = Offset(size.width * 0.92f, -size.height * 0.06f)
        val iceRadius = size.width * 0.78f
        val iceBrush = glowBrush(
            iceCenter, iceRadius, Color(150, 210, 230).copy(alpha = 0.10f),
        )
        // v41 aurora lobes (from Gyan's Iris OS HTML, original static
        // version): faint cobalt top-left + violet mid-right drifting
        // colour behind the glass. Static cached gradients — the HTML's
        // animated drift would repaint the full screen every frame and
        // fight scrolling, so the lobes are placed, not animated.
        val cobaltCenter = Offset(size.width * 0.08f, size.height * 0.18f)
        val cobaltRadius = size.width * 0.66f
        val cobaltBrush = glowBrush(
            cobaltCenter, cobaltRadius, Color(59, 130, 246).copy(alpha = 0.055f),
        )
        val violetCenter = Offset(size.width * 1.02f, size.height * 0.52f)
        val violetRadius = size.width * 0.58f
        val violetBrush = glowBrush(
            violetCenter, violetRadius, Color(139, 92, 246).copy(alpha = 0.045f),
        )
        // Faint emerald glow, bottom-left (matches Plasma Core).
        val emeraldCenter = Offset(-size.width * 0.08f, size.height * 1.04f)
        val emeraldRadius = size.width * 0.72f
        val emeraldBrush = glowBrush(
            emeraldCenter, emeraldRadius, Color(16, 185, 129).copy(alpha = 0.07f),
        )
        onDrawBehind {
            drawRect(brush = baseBrush)
            drawCircle(brush = cobaltBrush, radius = cobaltRadius, center = cobaltCenter)
            drawCircle(brush = violetBrush, radius = violetRadius, center = violetCenter)
            drawCircle(brush = iceBrush, radius = iceRadius, center = iceCenter)
            drawCircle(
                brush = emeraldBrush, radius = emeraldRadius, center = emeraldCenter,
            )
        }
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

// ============================================================================
// GLASS CONTROLS (v6 polish, additive) — the button / dialog / row pieces
// screens were still borrowing from stock Material 3 defaults. Same frosted
// language as the cards: pill actions, hairlines, specular top edge, press
// scale. Static drawing only; nothing here animates per frame at rest.
// ============================================================================

/**
 * Pill action button in the glass language.
 *  - [primary]: solid ink-white pill, black label (the one loud action).
 *  - default: strong glass pill with hairline border.
 *  - [danger]: red-tinted glass for destructive actions (stop/disconnect).
 * Height is a compact 48dp — never oversized — and the label never wraps.
 */
@Composable
fun GlassActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    danger: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val contentColor = when {
        !enabled -> LiquidGlass.InkFaint
        primary -> Color.Black
        danger -> LiquidGlass.Danger
        else -> LiquidGlass.Ink
    }
    val surfaceModifier = when {
        primary -> modifier
            .clip(LiquidGlass.ShapePill)
            .background(if (enabled) LiquidGlass.Ink else Color(0x40FFFFFF))
        danger -> modifier
            .clip(LiquidGlass.ShapePill)
            .background(LiquidGlass.DangerSoft)
            .border(1.dp, LiquidGlass.DangerStroke, LiquidGlass.ShapePill)
        else -> modifier.liquidGlass(LiquidGlass.ShapePill, strong = true)
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = LiquidGlass.ShapePill,
        color = Color.Transparent,
        interactionSource = interaction,
        modifier = surfaceModifier.auraPressScale(interaction, pressedScale = 0.97f),
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(com.aura.aura_ui.ui.theme.Mono.IconRow))
                Spacer(Modifier.size(7.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Frosted-glass confirmation dialog replacing the stock Material alert:
 * strong glass card (30dp corners, hairline, specular edge) over the dimmed
 * screen, compact title, scrollable body for long copy, and a Cancel /
 * confirm pill pair. [confirmDanger] tints the confirm pill red.
 */
@Composable
fun GlassDialog(
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String = "Cancel",
    confirmDanger: Boolean = false,
    content: @Composable () -> Unit,
) {
    // One decision per dialog: a double-tap on Confirm used to fire the
    // action twice before the dialog window finished dismissing, and a
    // Confirm+Cancel race could fire both. First tap wins.
    val decisionGuard = rememberTapGuard()
    Dialog(onDismissRequest = { if (decisionGuard.tryAcquire()) onDismiss() }) {
        Surface(
            shape = LiquidGlass.ShapeCard,
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .clip(LiquidGlass.ShapeCard)
                .background(LiquidGlass.Sheet)
                .liquidGlass(LiquidGlass.ShapeCard, strong = true),
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = LiquidGlass.Ink,
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    content()
                }
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassActionButton(
                        text = dismissText,
                        onClick = { if (decisionGuard.tryAcquire()) onDismiss() },
                        modifier = Modifier.weight(1f),
                    )
                    GlassActionButton(
                        text = confirmText,
                        onClick = { if (decisionGuard.tryAcquire()) onConfirm() },
                        primary = !confirmDanger,
                        danger = confirmDanger,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Hairline divider inside a glass card, inset past the row icon well. */
@Composable
fun GlassDivider(modifier: Modifier = Modifier, startInset: androidx.compose.ui.unit.Dp = 69.dp) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = startInset)
            .height(1.dp)
            .background(LiquidGlass.Divider),
    )
}

/**
 * The 40dp glass icon well every list row uses (same size/radius as the
 * Mono row chip), so hand-built rows match MonoRow exactly.
 */
@Composable
fun GlassIconWell(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = LiquidGlass.Ink,
    danger: Boolean = false,
) {
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(LiquidGlass.ShapeIconWell)
            .background(if (danger) LiquidGlass.DangerSoft else Color(0x17FFFFFF))
            .border(
                1.dp,
                if (danger) LiquidGlass.DangerStroke else LiquidGlass.StrokeSoft,
                LiquidGlass.ShapeIconWell,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (danger) LiquidGlass.Danger else tint,
            modifier = Modifier.size(com.aura.aura_ui.ui.theme.Mono.IconRow),
        )
    }
}
