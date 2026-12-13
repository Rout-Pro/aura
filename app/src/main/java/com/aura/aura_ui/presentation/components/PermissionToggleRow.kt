package com.aura.aura_ui.presentation.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.compat.OemCompat
import com.aura.aura_ui.compat.OemFixStep
import com.aura.aura_ui.compat.OemStepAction
import com.aura.aura_ui.presentation.permissions.AuraPermission
import com.aura.aura_ui.presentation.permissions.PermissionStatus
import com.aura.aura_ui.presentation.permissions.ToggleAction
import com.aura.aura_ui.presentation.permissions.permissionStatus
import com.aura.aura_ui.presentation.permissions.permissionStatusLine
import com.aura.aura_ui.presentation.permissions.toggleAction
import com.aura.aura_ui.presentation.permissions.toggleUiState

// ============================================================================
// PERMISSION TOGGLE ROW — the uniform "switch on every permission" row.
//
// Runtime perms flip the OS grant; special-access perms route to the right
// system page (with an "Opens Android settings" caption). Logic lives in
// PermissionToggleModel; this file is presentation only.
// ============================================================================

@Composable
fun PermissionToggleRow(
    permission: AuraPermission,
    granted: Boolean,
    icon: ImageVector,
    onRequestRuntime: (List<String>) -> Unit,
    onOpenSystem: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Runtime permission Android will no longer show a dialog for. The row
     * says so honestly and the caller's [onRequestRuntime] routes the tap to
     * App Info instead of a dialog that never appears.
     */
    permanentlyDenied: Boolean = false,
    /** Some of a runtime group granted: switch stays OFF, caption says Partially allowed. */
    partiallyGranted: Boolean = false,
    /**
     * Render the OEM extra steps collapsed behind a tappable
     * "Your phone needs N extra steps" header, each step opening its real
     * vendor settings screen where one exists. Settings opts in; Check
     * Permissions keeps the plain always-open note (default).
     */
    expandableOemNote: Boolean = false,
) {
    val scheme = rememberMonoScheme()
    val ui = toggleUiState(permission, granted)
    val status = permissionStatus(permission, granted, permanentlyDenied, partiallyGranted)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(scheme.chip)
                .border(
                    1.dp,
                    LiquidGlass.StrokeSoft,
                    RoundedCornerShape(13.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = scheme.chipContent, modifier = Modifier.size(com.aura.aura_ui.ui.theme.Mono.IconRow))
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    permission.title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    color = scheme.textPrimary,
                )
                if (!granted) BloodDot(size = 6.dp)
            }
            Spacer(Modifier.height(2.dp))
            Text(permission.why, style = MaterialTheme.typography.bodySmall, color = scheme.textSecondary)
            // Honest status under the reason whenever it is not allowed:
            // "Not allowed yet…", "Blocked in Android settings…", or the
            // special-access "Opens Android settings" routing caption. A
            // granted row needs no line — the switch already reads ON.
            val statusCaption = when {
                granted -> null
                status == PermissionStatus.OPENS_SETTINGS -> ui.caption
                else -> permissionStatusLine(status)
            }
            if (statusCaption != null) {
                Spacer(Modifier.height(2.dp))
                Text(statusCaption, style = MaterialTheme.typography.labelSmall, color = scheme.textSecondary)
            }
            // Device-specific extra steps. Shown even when `granted` is true,
            // because on MIUI/ColorOS/Funtouch/EMUI the Android toggle reading
            // "on" is not proof the permission actually works — a second vendor
            // switch can still be suppressing the overlay, and that hidden
            // gate cannot be read through any Android API.
            val context = LocalContext.current
            val oemSteps = remember(permission.id) { permission.oemSteps?.invoke(context) }
            if (!oemSteps.isNullOrEmpty()) {
                Spacer(Modifier.height(6.dp))
                if (expandableOemNote) {
                    ExpandableOemSteps(permissionId = permission.id, steps = oemSteps)
                } else {
                    // Plain always-open note, verbatim as before (Check
                    // Permissions): same header line, same numbered steps.
                    Text(
                        "Your phone needs one extra step:\n" +
                            oemSteps.mapIndexed { i, step -> "${i + 1}. ${step.text}" }
                                .joinToString("\n"),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.textSecondary,
                    )
                }
            }
        }
        AuraSwitch(
            showStateLabel = true,
            checked = ui.checked,
            onCheckedChange = { desired ->
                when (toggleAction(permission, granted, desired)) {
                    ToggleAction.REQUEST_RUNTIME -> onRequestRuntime(permission.runtimePermissions)
                    ToggleAction.OPEN_SYSTEM -> onOpenSystem()
                    ToggleAction.NONE -> Unit
                }
            },
        )
    }
}

/**
 * Collapsed OEM extra steps for Settings: a "Your phone needs N extra
 * steps" header with a chevron, expanding in place. One row on one screen,
 * at most five short steps — the default AnimatedVisibility is all the
 * motion this needs. Expansion state is saveable and keyed by permission
 * id, so it survives rotation/process death and never leaks across rows.
 *
 * A step is tappable only when [OemFixStep.action] names a settings screen
 * that really exists for it (overlay / autostart); the rest — vivo's
 * battery step included — stay plain text, never a fake tap.
 */
@Composable
private fun ExpandableOemSteps(permissionId: String, steps: List<OemFixStep>) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    var expanded by rememberSaveable(permissionId) { mutableStateOf(false) }
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Your phone needs ${steps.size} extra step${if (steps.size == 1) "" else "s"}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.textSecondary,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = if (expanded) "Hide extra steps" else "Show extra steps",
                tint = scheme.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                steps.forEachIndexed { index, step ->
                    val action = step.action
                    if (action == null) {
                        Text(
                            "${index + 1}. ${step.text}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.textSecondary,
                            modifier = Modifier.padding(vertical = 3.dp),
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    when (action) {
                                        OemStepAction.OVERLAY_SETTINGS ->
                                            OemCompat.openOverlaySettings(context)
                                        OemStepAction.AUTOSTART_SETTINGS ->
                                            OemCompat.openAutoStartSettings(context)
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                "${index + 1}. ${step.text}",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.textPrimary,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                contentDescription = "Open settings for this step",
                                tint = scheme.textSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
