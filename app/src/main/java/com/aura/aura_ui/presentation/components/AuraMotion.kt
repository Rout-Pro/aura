package com.aura.aura_ui.presentation.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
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
// ============================================================================

/**
 * Spring press-scale for tappable surfaces: shrinks to [pressedScale] (0.97 by
 * default, the app-wide button feel) while [interaction] is pressed and springs
 * back on release. Pair with a ripple indication on the clickable itself for
 * the tap pulse.
 */
@Composable
fun Modifier.auraPressScale(
    interaction: MutableInteractionSource,
    pressedScale: Float = 0.97f,
): Modifier {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 550f),
        label = "auraPress",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * One-shot entry: fade + gentle rise (~10dp) over 240ms when the element first
 * enters composition. [delayMillis] staggers siblings. Runs once per
 * composition lifetime — scrolling a settled list never replays it.
 */
@Composable
fun Modifier.auraEnter(delayMillis: Int = 0): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (delayMillis > 0) delay(delayMillis.toLong())
        progress.animateTo(1f, tween(durationMillis = 240, easing = FastOutSlowInEasing))
    }
    return this.graphicsLayer {
        val p = progress.value
        alpha = 0.35f + 0.65f * p
        translationY = (1f - p) * 28f
    }
}
