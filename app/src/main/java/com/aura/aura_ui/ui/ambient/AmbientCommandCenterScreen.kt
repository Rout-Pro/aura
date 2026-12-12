package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.DoNotDisturbOn
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.SignalWifiOff
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassIconWell
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.rememberMonoScheme

// ============================================================================
// AMBIENT COMMAND CENTER (v9) — AURA across devices, honestly.
//
// Opened from the Agent section's Command Center (coordinator wires the
// route; no new bottom tab, Home untouched). State comes in as parameters
// and every action leaves through a callback, so the coordinator can wire
// real data without touching this file. Default state is the truthful
// empty state: no devices, cloud sync NOT CONFIGURED, nothing running.
// ============================================================================

private fun presenceIcon(mode: PresenceMode): ImageVector = when (mode) {
    PresenceMode.AVAILABLE -> Icons.Outlined.CheckCircle
    PresenceMode.BUSY -> Icons.Outlined.Work
    PresenceMode.FOCUS -> Icons.Outlined.CenterFocusStrong
    PresenceMode.DO_NOT_DISTURB -> Icons.Outlined.DoNotDisturbOn
    PresenceMode.AWAY -> Icons.Outlined.DirectionsWalk
    PresenceMode.OFFLINE -> Icons.Outlined.SignalWifiOff
}

@Composable
fun AmbientCommandCenterScreen(
    state: AmbientCommandCenterState = AmbientCommandCenterState(),
    onBack: () -> Unit = {},
    onPresenceChange: (PresenceMode) -> Unit = {},
    onQuietHoursToggle: (Boolean) -> Unit = {},
    onEditQuietHours: () -> Unit = {},
    onDeviceClick: (String) -> Unit = {},
    onRoutineToggle: (String, Boolean) -> Unit = { _, _ -> },
    onSuggestionAction: (String, SuggestionAction) -> Unit = { _, _ -> },
    onOpenVoiceSettings: () -> Unit = {},
    onOpenPrivacyCenter: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()

    AuraScreenScaffold(
        title = "Ambient",
        subtitle = "AURA across your devices, in context.",
        onBack = onBack,
        modifier = modifier,
    ) {
        // ── Presence ────────────────────────────────────────────────────
        AmbientSection("Presence") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = presenceIcon(state.presence))
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AmbientTitle(state.presence.label)
                        AmbientBody(state.presence.detail, dim = true)
                    }
                }
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PresenceMode.entries.forEach { mode ->
                        AmbientChip(
                            label = mode.label,
                            selected = mode == state.presence,
                            onClick = { onPresenceChange(mode) },
                        )
                    }
                }
                AmbientRowDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.Bedtime)
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AmbientTitle("Quiet hours")
                        AmbientBody(
                            "${state.quietHours.startLabel} – ${state.quietHours.endLabel}" +
                                if (state.quietHours.enabled) {
                                    " · proactive help stays silent"
                                } else {
                                    " · currently off"
                                },
                            dim = true,
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    AuraSwitch(
                        checked = state.quietHours.enabled,
                        onCheckedChange = onQuietHoursToggle,
                        showStateLabel = true,
                    )
                }
                Spacer(Modifier.height(12.dp))
                GlassActionButton(
                    text = "Edit quiet hours",
                    onClick = onEditQuietHours,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // ── Connected devices ───────────────────────────────────────────
        AmbientSection("Connected Devices") {
            Column {
                if (state.devices.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.DevicesOther,
                        title = "No other devices yet",
                        message = "This phone is the only device AURA knows. " +
                            "Paired devices will appear here with their real status.",
                    )
                } else {
                    state.devices.forEachIndexed { index, device ->
                        if (index > 0) AmbientRowDivider()
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onDeviceClick(device.id) },
                        ) {
                            AmbientDeviceRow(device)
                        }
                    }
                }
                AmbientRowDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.CloudOff)
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AmbientTitle("Cloud sync")
                        AmbientBody(
                            if (state.cloudSyncConfigured) {
                                "Context syncs across your connected devices."
                            } else {
                                "No sync account is set up, so nothing leaves this phone."
                            },
                            dim = true,
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    if (state.cloudSyncConfigured) {
                        AmbientStatusPill("ON", AmbientTone.POSITIVE)
                    } else {
                        NotConfiguredPill()
                    }
                }
            }
        }

        // ── Current context ─────────────────────────────────────────────
        AmbientSection("Current Context") {
            Column {
                if (state.currentContext.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Visibility,
                        title = "No context yet",
                        message = "When context sharing is on, AURA shows what it " +
                            "currently understands here — nothing is guessed.",
                    )
                } else {
                    state.currentContext.forEachIndexed { index, item ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(item.label)
                                item.detail?.let { AmbientBody(it, dim = true) }
                            }
                            Spacer(Modifier.size(10.dp))
                            AmbientBody(item.value)
                        }
                    }
                }
            }
        }

        // ── Active tasks ────────────────────────────────────────────────
        AmbientSection("Active Tasks") {
            Column {
                if (state.activeTasks.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.TaskAlt,
                        title = "No active tasks",
                        message = "Tasks AURA is running for you will show here " +
                            "with their real progress.",
                    )
                } else {
                    state.activeTasks.forEachIndexed { index, task ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AmbientTitle(task.title, modifier = Modifier.weight(1f))
                                task.deviceLabel?.let {
                                    Spacer(Modifier.size(10.dp))
                                    AmbientStatusPill(it.uppercase(), AmbientTone.NEUTRAL)
                                }
                            }
                            task.detail?.let {
                                Spacer(Modifier.height(2.dp))
                                AmbientBody(it, dim = true)
                            }
                            task.progress?.let { progress ->
                                Spacer(Modifier.height(8.dp))
                                AmbientProgressBar(progress)
                            }
                        }
                    }
                }
            }
        }

        // ── Cross-device activity ───────────────────────────────────────
        AmbientSection("Cross-Device Activity") {
            Column {
                if (state.crossDeviceActivity.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.History,
                        title = "No cross-device activity",
                        message = "Hand-offs and actions on other devices will " +
                            "be listed here once devices are connected.",
                    )
                } else {
                    state.crossDeviceActivity.forEachIndexed { index, entry ->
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
                }
            }
        }

        // ── Smart routines ──────────────────────────────────────────────
        AmbientSection("Smart Routines") {
            Column {
                if (state.routines.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Repeat,
                        title = "No routines yet",
                        message = "Routines you create or approve will appear " +
                            "here, each with its own on/off switch.",
                    )
                } else {
                    state.routines.forEachIndexed { index, routine ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(icon = Icons.Outlined.Repeat)
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(routine.name)
                                AmbientBody(
                                    routine.triggerLabel +
                                        (routine.lastRunLabel?.let { " · Last run $it" } ?: ""),
                                    dim = true,
                                )
                            }
                            Spacer(Modifier.size(10.dp))
                            AuraSwitch(
                                checked = routine.enabled,
                                onCheckedChange = { onRoutineToggle(routine.id, it) },
                                showStateLabel = true,
                            )
                        }
                    }
                }
            }
        }

        // ── Contextual suggestions ──────────────────────────────────────
        AmbientSection("Suggestions") {
            Column {
                if (state.suggestions.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Lightbulb,
                        title = "No suggestions right now",
                        message = "When AURA notices something useful, it will " +
                            "ask here first. Nothing runs without your say-so.",
                    )
                } else {
                    state.suggestions.forEachIndexed { index, suggestion ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AmbientTitle(suggestion.title, modifier = Modifier.weight(1f))
                                suggestion.categoryLabel?.let {
                                    Spacer(Modifier.size(10.dp))
                                    AmbientStatusPill(it.uppercase(), AmbientTone.NEUTRAL)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            AmbientBody(suggestion.body)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                GlassActionButton(
                                    text = "Accept",
                                    onClick = {
                                        onSuggestionAction(suggestion.id, SuggestionAction.ACCEPT)
                                    },
                                    primary = true,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassActionButton(
                                    text = "Dismiss",
                                    onClick = {
                                        onSuggestionAction(suggestion.id, SuggestionAction.DISMISS)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                AmbientChip(
                                    label = "Remind me later",
                                    selected = false,
                                    onClick = {
                                        onSuggestionAction(
                                            suggestion.id,
                                            SuggestionAction.REMIND_LATER,
                                        )
                                    },
                                )
                                AmbientChip(
                                    label = "Disable similar",
                                    selected = false,
                                    onClick = {
                                        onSuggestionAction(
                                            suggestion.id,
                                            SuggestionAction.DISABLE_SIMILAR,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Entries: voice + privacy ────────────────────────────────────
        MonoSectionLabel("Controls", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Voice Settings",
                subtitle = state.voiceSummaryLabel
                    ?: "Voice is not set up yet — choose a voice and language",
                onClick = onOpenVoiceSettings,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.PrivacyTip,
                title = "Privacy Center",
                subtitle = "Devices, permissions, sharing and access logs",
                onClick = onOpenPrivacyCenter,
            )
        }

        Spacer(Modifier.height(28.dp))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun AmbientCommandCenterPreview() {
    AmbientCommandCenterScreen()
}
