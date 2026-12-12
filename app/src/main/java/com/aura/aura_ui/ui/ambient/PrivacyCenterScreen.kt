package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.presentation.components.GlassIconWell

// ============================================================================
// PRIVACY CENTER (v9) — one honest place for devices, services, permissions,
// sharing, automations, background activity and access logs.
//
// Every consequential control (Disconnect, Revoke, Pause Sync, Delete Data,
// Stop All Tasks, Disable Proactive) asks for confirmation first, in the
// glass dialog language. State in via parameters, actions out via callbacks;
// default state is empty / NOT CONFIGURED, never invented.
// ============================================================================

/** A consequential action waiting for the user's confirmation. */
private sealed interface PendingPrivacyAction {
    data class DisconnectDevice(val device: AmbientDevice) : PendingPrivacyAction
    data class DisconnectService(val service: ConnectedService) : PendingPrivacyAction
    data class RevokePermission(val permission: PermissionStatusItem) : PendingPrivacyAction
    data object PauseSync : PendingPrivacyAction
    data object DeleteData : PendingPrivacyAction
    data object StopAllTasks : PendingPrivacyAction
    data object DisableProactive : PendingPrivacyAction
    data object ClearAccessLogs : PendingPrivacyAction
}

private fun permissionIcon(id: String): ImageVector = when {
    "mic" in id || "microphone" in id || "audio" in id -> Icons.Outlined.Mic
    "screen" in id || "capture" in id || "overlay" in id -> Icons.Outlined.Visibility
    "notification" in id -> Icons.Outlined.Notifications
    "accessibility" in id -> Icons.Outlined.AccessibilityNew
    "location" in id -> Icons.Outlined.LocationOn
    else -> Icons.Outlined.Shield
}

@Composable
fun PrivacyCenterScreen(
    state: PrivacyCenterState = PrivacyCenterState(),
    onBack: () -> Unit = {},
    onDisconnectDevice: (String) -> Unit = {},
    onDisconnectService: (String) -> Unit = {},
    onRevokePermission: (String) -> Unit = {},
    onOpenPermissionSettings: (String) -> Unit = {},
    onMemorySyncToggle: (Boolean) -> Unit = {},
    onPauseSync: () -> Unit = {},
    onContextSharingToggle: (String, Boolean) -> Unit = { _, _ -> },
    onAutomationToggle: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteData: () -> Unit = {},
    onStopAllTasks: () -> Unit = {},
    onProactiveToggle: (Boolean) -> Unit = {},
    onClearAccessLogs: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var pending by remember { mutableStateOf<PendingPrivacyAction?>(null) }

    AuraScreenScaffold(
        title = "Privacy Center",
        subtitle = "What AURA can reach, and how to take it back.",
        onBack = onBack,
        modifier = modifier,
    ) {
        // ── Connected devices ───────────────────────────────────────────
        AmbientSection("Connected Devices") {
            Column {
                if (state.devices.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.DevicesOther,
                        title = "No connected devices",
                        message = "Only this phone is connected. Paired devices " +
                            "will appear here and can be disconnected any time.",
                    )
                } else {
                    state.devices.forEachIndexed { index, device ->
                        if (index > 0) AmbientRowDivider()
                        AmbientDeviceRow(device) {
                            if (!device.isThisDevice) {
                                GlassActionButton(
                                    text = "Disconnect",
                                    onClick = {
                                        pending = PendingPrivacyAction.DisconnectDevice(device)
                                    },
                                    danger = true,
                                )
                            } else {
                                AmbientStatusPill("THIS DEVICE", AmbientTone.NEUTRAL)
                            }
                        }
                    }
                }
            }
        }

        // ── Connected services ──────────────────────────────────────────
        AmbientSection("Connected Services") {
            Column {
                if (state.services.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Extension,
                        title = "No services connected",
                        message = "Mail, calendar or other accounts you connect " +
                            "will be listed here with a disconnect option.",
                    )
                } else {
                    state.services.forEachIndexed { index, service ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(icon = Icons.Outlined.Extension)
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(service.name)
                                AmbientBody(service.detail, dim = true)
                            }
                            Spacer(Modifier.size(10.dp))
                            if (service.connected) {
                                GlassActionButton(
                                    text = "Disconnect",
                                    onClick = {
                                        pending =
                                            PendingPrivacyAction.DisconnectService(service)
                                    },
                                    danger = true,
                                )
                            } else {
                                AmbientStatusPill("NOT CONNECTED", AmbientTone.NEUTRAL)
                            }
                        }
                    }
                }
            }
        }

        // ── Permissions ─────────────────────────────────────────────────
        AmbientSection("Permissions") {
            Column {
                if (state.permissions.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Shield,
                        title = "No permission status yet",
                        message = "Microphone, screen and notification access " +
                            "will show their real status here.",
                    )
                } else {
                    state.permissions.forEachIndexed { index, permission ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(icon = permissionIcon(permission.id))
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(permission.name)
                                AmbientBody(permission.detail, dim = true)
                                Spacer(Modifier.height(4.dp))
                                AmbientStatusPill(
                                    label = if (permission.granted) "GRANTED" else "NOT GRANTED",
                                    tone = if (permission.granted) {
                                        AmbientTone.POSITIVE
                                    } else {
                                        AmbientTone.WARNING
                                    },
                                )
                            }
                            Spacer(Modifier.size(10.dp))
                            if (permission.granted) {
                                GlassActionButton(
                                    text = "Revoke",
                                    onClick = {
                                        pending =
                                            PendingPrivacyAction.RevokePermission(permission)
                                    },
                                    danger = true,
                                )
                            } else {
                                GlassActionButton(
                                    text = "Open settings",
                                    onClick = { onOpenPermissionSettings(permission.id) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Memory sync ─────────────────────────────────────────────────
        AmbientSection("Memory Sync") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(
                        icon = if (state.memorySyncConfigured) {
                            Icons.Outlined.Sync
                        } else {
                            Icons.Outlined.CloudOff
                        },
                    )
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AmbientTitle("Sync memory across devices")
                        AmbientBody(
                            state.memorySyncDetail ?: if (state.memorySyncConfigured) {
                                "Memories stay in sync on your connected devices."
                            } else {
                                "No sync account is set up. Memories stay on this phone only."
                            },
                            dim = true,
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    if (state.memorySyncConfigured) {
                        AuraSwitch(
                            checked = state.memorySyncEnabled,
                            onCheckedChange = onMemorySyncToggle,
                            showStateLabel = true,
                        )
                    } else {
                        NotConfiguredPill()
                    }
                }
                if (state.memorySyncConfigured && state.memorySyncEnabled) {
                    Spacer(Modifier.height(12.dp))
                    GlassActionButton(
                        text = "Pause sync",
                        icon = Icons.Outlined.PauseCircle,
                        onClick = { pending = PendingPrivacyAction.PauseSync },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // ── Context sharing ─────────────────────────────────────────────
        AmbientSection("Context Sharing") {
            Column {
                if (state.contextSharing.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Visibility,
                        title = "Nothing is being shared",
                        message = "Context AURA may use — location, activity, " +
                            "calendar — will each get their own switch here.",
                    )
                } else {
                    state.contextSharing.forEachIndexed { index, toggle ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(toggle.label)
                                AmbientBody(toggle.detail, dim = true)
                            }
                            Spacer(Modifier.size(10.dp))
                            AuraSwitch(
                                checked = toggle.enabled,
                                onCheckedChange = { onContextSharingToggle(toggle.id, it) },
                                showStateLabel = true,
                            )
                        }
                    }
                }
            }
        }

        // ── Active automations ──────────────────────────────────────────
        AmbientSection("Active Automations") {
            Column {
                if (state.automations.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Repeat,
                        title = "No automations running",
                        message = "Anything allowed to run on its own will be " +
                            "listed here so you can switch it off.",
                    )
                } else {
                    state.automations.forEachIndexed { index, automation ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(icon = Icons.Outlined.Bolt)
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(automation.name)
                                AmbientBody(automation.detail, dim = true)
                            }
                            Spacer(Modifier.size(10.dp))
                            AuraSwitch(
                                checked = automation.enabled,
                                onCheckedChange = { onAutomationToggle(automation.id, it) },
                                showStateLabel = true,
                            )
                        }
                    }
                }
            }
        }

        // ── Background activity ─────────────────────────────────────────
        AmbientSection("Background Activity") {
            AmbientBody(
                state.backgroundActivityLabel
                    ?: "Nothing is running in the background right now.",
            )
        }

        // ── Access logs ─────────────────────────────────────────────────
        AmbientSection("Access Logs") {
            Column {
                if (state.accessLogs.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.History,
                        title = "No access recorded",
                        message = "When a device, service or automation touches " +
                            "your data, it will be recorded here.",
                    )
                } else {
                    state.accessLogs.forEachIndexed { index, entry ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(entry.title)
                                entry.detail?.let { AmbientBody(it, dim = true) }
                            }
                            Spacer(Modifier.size(10.dp))
                            AmbientBody(entry.timeLabel, dim = true)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    GlassActionButton(
                        text = "Clear access logs",
                        icon = Icons.Outlined.DeleteOutline,
                        onClick = { pending = PendingPrivacyAction.ClearAccessLogs },
                        danger = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // ── Controls ────────────────────────────────────────────────────
        AmbientSection("Controls") {
            Column {
                GlassActionButton(
                    text = "Stop all tasks",
                    icon = Icons.Outlined.StopCircle,
                    onClick = { pending = PendingPrivacyAction.StopAllTasks },
                    danger = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                if (state.proactiveEnabled) {
                    GlassActionButton(
                        text = "Disable proactive help",
                        icon = Icons.Outlined.NotificationsOff,
                        onClick = { pending = PendingPrivacyAction.DisableProactive },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    GlassActionButton(
                        text = "Enable proactive help",
                        icon = Icons.Outlined.Notifications,
                        onClick = { onProactiveToggle(true) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(10.dp))
                GlassActionButton(
                    text = "Delete my data",
                    icon = Icons.Outlined.DeleteOutline,
                    onClick = { pending = PendingPrivacyAction.DeleteData },
                    danger = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                AmbientBody(
                    "Deleting removes AURA's stored memories, context and " +
                        "activity from this phone. It cannot be undone.",
                    dim = true,
                )
            }
        }

        Spacer(Modifier.height(28.dp))
    }

    // ── Confirmation for every consequential control ────────────────────
    when (val action = pending) {
        null -> Unit
        is PendingPrivacyAction.DisconnectDevice -> GlassDialog(
            title = "Disconnect ${action.device.name}?",
            confirmText = "Disconnect",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onDisconnectDevice(action.device.id)
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "AURA will stop sharing context with this device. " +
                    "You can pair it again later.",
            )
        }
        is PendingPrivacyAction.DisconnectService -> GlassDialog(
            title = "Disconnect ${action.service.name}?",
            confirmText = "Disconnect",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onDisconnectService(action.service.id)
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "AURA will lose access to this service until you connect it again.",
            )
        }
        is PendingPrivacyAction.RevokePermission -> GlassDialog(
            title = "Revoke ${action.permission.name}?",
            confirmText = "Revoke",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onRevokePermission(action.permission.id)
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "Features that need this permission will stop working " +
                    "until you grant it again in system settings.",
            )
        }
        PendingPrivacyAction.PauseSync -> GlassDialog(
            title = "Pause memory sync?",
            confirmText = "Pause sync",
            onConfirm = {
                pending = null
                onPauseSync()
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "Memories stop syncing until you resume. Nothing is deleted.",
            )
        }
        PendingPrivacyAction.DeleteData -> GlassDialog(
            title = "Delete all AURA data?",
            confirmText = "Delete everything",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onDeleteData()
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "Stored memories, context and activity on this phone will be " +
                    "permanently deleted. This cannot be undone.",
            )
        }
        PendingPrivacyAction.StopAllTasks -> GlassDialog(
            title = "Stop all running tasks?",
            confirmText = "Stop all",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onStopAllTasks()
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "Every task AURA is currently running will be cancelled. " +
                    "Work already finished is kept.",
            )
        }
        PendingPrivacyAction.DisableProactive -> GlassDialog(
            title = "Disable proactive help?",
            confirmText = "Disable",
            onConfirm = {
                pending = null
                onProactiveToggle(false)
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "AURA will stop suggesting, reminding and briefing on its own. " +
                    "It will still answer whenever you ask.",
            )
        }
        PendingPrivacyAction.ClearAccessLogs -> GlassDialog(
            title = "Clear access logs?",
            confirmText = "Clear logs",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onClearAccessLogs()
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody("The recorded access history on this phone will be removed.")
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun PrivacyCenterPreview() {
    PrivacyCenterScreen()
}
