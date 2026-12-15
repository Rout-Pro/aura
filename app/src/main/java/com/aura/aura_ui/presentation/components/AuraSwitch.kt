package com.aura.aura_ui.presentation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp

// ============================================================================
// AURA SWITCH — the ONE toggle used everywhere (settings, permissions, prefs).
//
// v31 Iris Ultra Motion token toggle (layout lock: same footprint family):
// 50x28 track, white .14 bg / .16 border when off; ON = 135° emerald
// gradient (#10B981 → #34D399) with emerald glow; 22dp thumb that
// rubber-band stretches while pressed (27dp wide, 360ms spring-bounce
// cubic-bezier(0.34,1.56,0.64,1)). [showStateLabel] adds the ON/OFF pill.
// ============================================================================

@Composable
fun AuraSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showStateLabel: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reducedMotion = rememberReducedMotion()
    val spec = if (reducedMotion) {
        tween<androidx.compose.ui.unit.Dp>(0)
    } else {
        tween(360, easing = IrisMotion.SpringBounce)
    }
    val thumbX by animateDpAsState(
        targetValue = when {
            checked && pressed -> 17.dp
            checked -> 22.dp
            else -> 2.dp
        },
        animationSpec = spec,
        label = "switchThumbX",
    )
    val thumbW by animateDpAsState(
        targetValue = if (pressed && enabled) 27.dp else 22.dp,
        animationSpec = spec,
        label = "switchThumbW",
    )
    val trackGlow by animateColorAsState(
        targetValue = if (checked) Color(0x7310B981) else Color.Transparent,
        animationSpec = tween(300),
        label = "switchGlow",
    )
    val switch: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .width(50.dp)
                .height(28.dp)
                .shadow(
                    if (checked) 10.dp else 0.dp,
                    RoundedCornerShape(999.dp),
                    ambientColor = trackGlow,
                    spotColor = trackGlow,
                )
                .clip(RoundedCornerShape(999.dp))
                .background(
                    if (checked) {
                        Brush.linearGradient(
                            listOf(Color(0xFF10B981), Color(0xFF34D399)),
                        )
                    } else {
                        Brush.linearGradient(
                            listOf(Color(0x24FFFFFF), Color(0x24FFFFFF)),
                        )
                    },
                )
                .border(
                    1.dp,
                    if (checked) Color(0x6610B981) else Color(0x29FFFFFF),
                    RoundedCornerShape(999.dp),
                )
                .semantics {
                    role = Role.Switch
                    toggleableState =
                        if (checked) ToggleableState.On else ToggleableState.Off
                }
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    enabled = enabled && onCheckedChange != null,
                ) { onCheckedChange?.invoke(!checked) },
        ) {
            Box(
                modifier = Modifier
                    .offset(x = thumbX, y = 2.dp)
                    .width(thumbW)
                    .height(22.dp)
                    .shadow(3.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White),
            )
        }
    }
    if (showStateLabel) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            GlassStatePill(checked = checked)
            switch()
        }
    } else {
        Row(modifier = modifier) { switch() }
    }
}
