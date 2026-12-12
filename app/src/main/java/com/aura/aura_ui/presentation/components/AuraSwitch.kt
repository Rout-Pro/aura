package com.aura.aura_ui.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.ui.theme.Mono

// ============================================================================
// AURA SWITCH — the ONE toggle used everywhere (settings, permissions, prefs).
//
// Preview toggle: ON = green track + white knob, OFF = opaque dark-grey
// track (#33333a) + white knob, both with a visible hairline border. The
// old OFF track was translucent white with a white thumb and no border, so
// it disappeared on light strips (onboarding Accessibility row) and washed
// out on glass. Disabled colours mirror enabled ones so a locked/read-only
// switch still reads clearly. [showStateLabel] adds the preview's ON/OFF
// pill beside the switch.
// ============================================================================

@Composable
fun AuraSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    showStateLabel: Boolean = false,
) {
    val switch: @Composable () -> Unit = {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Mono.ToggleGreen,
                checkedBorderColor = Color(0x8C78FFA0),
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Mono.ToggleTrackOffDark,
                uncheckedBorderColor = Color(0x38FFFFFF),
                disabledCheckedThumbColor = Color.White,
                disabledCheckedTrackColor = Mono.ToggleGreen.copy(alpha = 0.9f),
                disabledCheckedBorderColor = Color(0x8C78FFA0),
                disabledUncheckedThumbColor = Color.White,
                disabledUncheckedTrackColor = Mono.ToggleTrackOffDark,
                disabledUncheckedBorderColor = Color(0x38FFFFFF),
            ),
        )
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
