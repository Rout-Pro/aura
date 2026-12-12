package com.aura.aura_ui.presentation.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer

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
 * Entry animation REMOVED (2026-12-12 ghosting fix): this used to fade+rise
 * list groups in over 240ms, but LazyColumn disposes off-screen items, so
 * scrolling back re-entered composition and replayed the fade — rows
 * ghosted/flickered mid-scroll in Settings/Agent. Content now appears
 * instantly at full alpha; press-scale and the dock spring carry the motion.
 * Kept as a no-op so call sites stay unchanged.
 */
@Composable
fun Modifier.auraEnter(delayMillis: Int = 0): Modifier = this
