package com.aura.aura_ui.presentation.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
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
    pressedScale: Float = 0.97f,
): Modifier {
    val reducedMotion = rememberReducedMotion()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !reducedMotion) pressedScale else 1f,
        // Slight under-damping: shrink on press, soft overshoot settle on release.
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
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
