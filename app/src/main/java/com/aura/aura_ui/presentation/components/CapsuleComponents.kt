package com.aura.aura_ui.presentation.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.aura.aura_ui.ui.theme.Capsule
import com.aura.aura_ui.ui.theme.CapsuleScheme

// ============================================================================
// CAPSULE COMPONENTS — the dark-card side of the Capsule design language.
// White sheets come from the Mono list kit; these are the charcoal objects
// that sit among them (the "dark + light combined" rule).
// ============================================================================

/**
 * A charcoal gradient card — the Capsule design's dark object. Use ONE per
 * screen region as the focal element (hero, danger zone, commitment), never
 * as the default card.
 */
@Composable
fun CharcoalCard(
    cs: CapsuleScheme,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val body: @Composable () -> Unit = {
        androidx.compose.foundation.layout.Column(content = content)
    }
    // Frosted liquid glass (preview .glass) instead of the old charcoal slab.
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = Capsule.ShapeCard,
            color = Color.Transparent,
            interactionSource = interaction,
            modifier = modifier.fillMaxWidth().auraPressScale(interaction, pressedScale = 0.985f)
                .liquidGlass(Capsule.ShapeCard, strong = true),
        ) { body() }
    } else {
        Surface(
            shape = Capsule.ShapeCard,
            color = Color.Transparent,
            modifier = modifier.fillMaxWidth().liquidGlass(Capsule.ShapeCard, strong = true),
        ) { body() }
    }
}
