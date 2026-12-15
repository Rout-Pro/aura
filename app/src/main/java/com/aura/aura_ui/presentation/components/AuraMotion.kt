package com.aura.aura_ui.presentation.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// ============================================================================
// AURA MOTION — the shared micro-animation language (2026-12-12 lag/polish pass).
//
// Two rules keep these at 60fps:
//  1. Animated values are read inside the graphicsLayer lambda (layer phase),
//     never in composition — an animation frame invalidates only the layer,
//     it does not recompose the subtree it decorates.
//  2. Content is visible on the first frame (entry starts at 35% alpha, not
//     0) — motion settles over already-readable content instead of gating it.
//
// Reduced motion: the app has no separate in-app toggle, so the system
// "Remove animations" setting (animator duration scale == 0) is the switch
// every animation here honours — press-scale, the Home entrance, the orb's
// ambient motion, the marquee's auto-advance and the dock pill all check
// [rememberReducedMotion] and settle instantly instead of moving.
// ============================================================================

/**
 * True when the user turned animations off system-wide (Settings →
 * Accessibility → Remove animations, which zeroes the animator duration
 * scale). Read once per composition tree; the value only changes when the
 * user leaves for system Settings, which recreates the activity anyway.
 */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Spring press-scale for tappable surfaces: shrinks to [pressedScale] (0.97 by
 * default, the app-wide button feel) while [interaction] is pressed and springs
 * back on release. Pair with a ripple indication on the clickable itself for
 * the tap pulse. No scale at all under reduced motion.
 *
 * The graphicsLayer exists ONLY while the scale is off 1 (v22 ghosting
 * fix): every row and card used to carry a permanent layer even at rest,
 * so a scrolling list composited dozens of identity layers and stale
 * layer content smeared over neighbouring cards. At rest there is no
 * layer at all; the brief press animation recomposes this node only.
 */
@Composable
fun Modifier.auraPressScale(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.965f,
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) pressedScale else 1f,
        // v31 token: tactile press, cubic-bezier(0.34,1.56,0.64,1) snap back.
        animationSpec = androidx.compose.animation.core.tween(
            280, easing = IrisMotion.SpringBounce,
        ),
        label = "auraPress",
    )
    return if (scale == 1f) {
        this
    } else {
        this.graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
    }
}

/**
 * Entry animation REMOVED (2026-12-12 ghosting fix): this used to fade+rise
 * list groups in over 240ms, but LazyColumn disposes off-screen items, so
 * scrolling back re-entered composition and replayed the fade — rows
 * ghosted/flickered mid-scroll in Settings/Agent. Content now appears
 * instantly at full alpha; press-scale and the dock spring carry the motion.
 * Kept as a no-op so call sites stay unchanged.
 */
@Composable
fun Modifier.auraEnter(delayMillis: Int = 0): Modifier = this

/**
 * Process-wide latch: the Home entrance plays once per cold start, never on
 * a tab return. NavHost disposes Home's composition when another tab is
 * selected, so without this every return to Home replayed the stagger from
 * 35% alpha — the screen visibly dimmed and re-rose on each switch, which
 * read as the tab-switch dim flash/jank in the v15 video.
 */
private var homeEntrancePlayed = false

/**
 * One-shot staggered entrance for the Home screen's fixed groups (preview
 * `.rise`): a short spring rise + fade, [index] × 55ms apart. Unlike the old
 * list entry animation this is only for content that never recycles, so it
 * cannot replay mid-scroll. Starts at 35% alpha (readable on frame one),
 * reads its value in the layer phase only, and is a no-op under reduced
 * motion and on every Home visit after the first (see [homeEntrancePlayed]).
 */
@Composable
fun Modifier.auraHomeEnter(index: Int): Modifier {
    val reducedMotion = rememberReducedMotion()
    val alreadyPlayed = remember { homeEntrancePlayed }
    val progress = remember {
        Animatable(if (reducedMotion || alreadyPlayed) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        if (reducedMotion || alreadyPlayed) return@LaunchedEffect
        homeEntrancePlayed = true
        delay(index * 55L)
        progress.animateTo(
            targetValue = 1f,
            // Gentle overshoot settle (iOS/One UI-inspired, original tuning).
            animationSpec = spring(dampingRatio = 0.78f, stiffness = 340f),
        )
    }
    val risePx = with(LocalDensity.current) { 14.dp.toPx() }
    return this.graphicsLayer {
        val p = progress.value
        alpha = 0.35f + 0.65f * p
        translationY = (1f - p) * risePx
        val scale = 0.985f + 0.015f * p
        scaleX = scale
        scaleY = scale
    }
}

// ============================================================================
// IRIS ULTRA MOTION (v31) — Gyan's exact motion tokens translated to
// Compose/Canvas equivalents (layout lock: motion/material only).
// CSS cubic-bezier → CubicBezierEasing; backdrop blur/saturate → frosted
// material + specular highlight (real backdrop blur only on the Chat Hub
// stage behind the lifted pod, never full-screen scrolling content —
// the v25 ghosting lesson); conic-gradient rim → rotating sweepGradient
// stroke; prism sheen → diagonal gradient band sweep; materialize →
// opacity/translate/scale (blur only where a layer already exists).
// Zero particles anywhere: silky liquid glow only. All animated values
// are read in draw/layer phase, quantized, no per-frame allocations
// beyond small gradient objects, paused when not composed.
// ============================================================================

/** Exact token easings. */
object IrisMotion {
    val SpringLift = androidx.compose.animation.core.CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val SpringBounce = androidx.compose.animation.core.CubicBezierEasing(0.34f, 1.56f, 0.64f, 1f)
    val SmoothOut = androidx.compose.animation.core.CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** Glass tokens: bg #000, glass rgba(18,20,26,0.68), border white .11. */
    val Glass = androidx.compose.ui.graphics.Color(0xAD12141A)
    val GlassBorder = androidx.compose.ui.graphics.Color(0x1CFFFFFF)
    val Specular = androidx.compose.ui.graphics.Color(0x2EFFFFFF)
    val Ink = androidx.compose.ui.graphics.Color(0xFFF5F7FF)
    val Muted = androidx.compose.ui.graphics.Color(0xFF94A3B8)
}

/**
 * Materialize entrance (480ms spring-lift): opacity 0, translateY 10,
 * scale 0.975 → crisp. One-shot per composition; use only on fixed
 * surfaces (deck, pod, sheets, menus) — never recycling list items.
 */
@Composable
fun Modifier.irisMaterialize(): Modifier {
    val reducedMotion = rememberReducedMotion()
    val progress = remember {
        Animatable(if (reducedMotion) 1f else 0f)
    }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            progress.animateTo(
                1f,
                androidx.compose.animation.core.tween(480, easing = IrisMotion.SpringLift),
            )
        }
    }
    val risePx = with(LocalDensity.current) { 10.dp.toPx() }
    return this.graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * risePx
        val s = 0.975f + 0.025f * p
        scaleX = s
        scaleY = s
    }
}

/**
 * Conic neon rim: 1.5dp rotating sweep border
 * (#00F0FF → #3B82F6 → #A855F7 → #EC4899 → #00F0FF, 4.2s linear),
 * drawn in the draw phase only. [cornerDp] matches the surface radius.
 */
@Composable
fun Modifier.neonRim(cornerDp: Float, alpha: Float = 0.85f): Modifier {
    val reducedMotion = rememberReducedMotion()
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(
        label = "neonRim",
    )
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                durationMillis = 4200,
                easing = androidx.compose.animation.core.LinearEasing,
            ),
        ),
        label = "neonRimAngle",
    )
    return this.drawBehind {
        if (size.width <= 0f || size.height <= 0f) return@drawBehind
        val stroke = 1.5.dp.toPx()
        val inset = stroke / 2f + 0.75.dp.toPx()
        val colors = listOf(
            androidx.compose.ui.graphics.Color(0xFF00F0FF),
            androidx.compose.ui.graphics.Color(0xFF3B82F6),
            androidx.compose.ui.graphics.Color(0xFFA855F7),
            androidx.compose.ui.graphics.Color(0xFFEC4899),
            androidx.compose.ui.graphics.Color(0xFF00F0FF),
        ).map { it.copy(alpha = alpha) }
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        withTransform({
            if (!reducedMotion) rotate(angle, center)
        }) {
            drawRoundRect(
                brush = androidx.compose.ui.graphics.Brush.sweepGradient(colors, center),
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(
                    size.width - inset * 2, size.height - inset * 2,
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                    cornerDp.dp.toPx(), cornerDp.dp.toPx(),
                ),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
            )
        }
    }
}

/**
 * Prism sheen: diagonal holographic band (cyan .14 / white .22 /
 * violet .16) sweeping across on [trigger] change, 1.15s smooth-out.
 * Draw-phase only; clipped by the caller's clip.
 */
@Composable
fun Modifier.prismSheen(trigger: Any?): Modifier {
    val reducedMotion = rememberReducedMotion()
    val progress = remember { Animatable(1f) }
    var first by remember { androidx.compose.runtime.mutableStateOf(true) }
    LaunchedEffect(trigger) {
        if (first) {
            first = false
            return@LaunchedEffect
        }
        if (reducedMotion) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(
            1f,
            androidx.compose.animation.core.tween(1150, easing = IrisMotion.SmoothOut),
        )
    }
    return this.drawBehind {
        val p = progress.value
        if (p >= 1f || size.width <= 0f) return@drawBehind
        // Band centre travels -110% → +120% of width, slight 8° tilt via
        // offsetting the gradient endpoints vertically.
        val cx = size.width * (-1.1f + 2.3f * p)
        val band = size.width * 0.55f
        val tilt = size.height * 0.14f
        drawRect(
            brush = androidx.compose.ui.graphics.Brush.linearGradient(
                colors = listOf(
                    androidx.compose.ui.graphics.Color.Transparent,
                    androidx.compose.ui.graphics.Color(0x2424C1E0),
                    androidx.compose.ui.graphics.Color(0x38FFFFFF),
                    androidx.compose.ui.graphics.Color(0x29A855F7),
                    androidx.compose.ui.graphics.Color.Transparent,
                ),
                start = androidx.compose.ui.geometry.Offset(cx - band, -tilt),
                end = androidx.compose.ui.geometry.Offset(cx + band, size.height + tilt),
            ),
            size = size,
        )
    }
}

/** Specular top highlight: 1px inner line, white .18 fading at edges. */
fun Modifier.specularTop(): Modifier = this.drawBehind {
    if (size.width <= 0f) return@drawBehind
    drawLine(
        brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
            listOf(
                androidx.compose.ui.graphics.Color.Transparent,
                IrisMotion.Specular,
                androidx.compose.ui.graphics.Color.Transparent,
            ),
        ),
        start = androidx.compose.ui.geometry.Offset(size.width * 0.06f, 1f),
        end = androidx.compose.ui.geometry.Offset(size.width * 0.94f, 1f),
        strokeWidth = 1.4f,
    )
}
