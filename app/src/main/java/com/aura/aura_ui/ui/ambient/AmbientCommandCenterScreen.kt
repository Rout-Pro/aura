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
import android.content.Context
import android.os.Build
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.agent.ledger.ActiveRunRegistry
import com.aura.aura_ui.ambient.AmbientStore
import com.aura.aura_ui.ambient.PresenceState
import com.aura.aura_ui.ambient.SmartPresence
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.intelligence.FeedbackKind
import com.aura.aura_ui.intelligence.IntelligenceCoordinator
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.intelligence.ProactivePolicy
import com.aura.aura_ui.intelligence.RoutineScheduler
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.sync.SyncStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        state.actionNotice?.let { notice ->
            AmbientSection("Done") { AmbientBody(notice) }
        }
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
                            if (state.quietHours.startLabel.isBlank()) {
                                "No quiet-hours window set yet"
                            } else {
                                "${state.quietHours.startLabel} – ${state.quietHours.endLabel}" +
                                    if (state.quietHours.enabled) {
                                        " · presence stays quiet in this window"
                                    } else {
                                        " · currently off"
                                    }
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


// ============================================================================
// WIRED ROUTE — presence/quiet hours from AmbientStore (the same store the
// proactive policy reads), routines + suggestions from IntelligenceStore /
// IntelligenceCoordinator, devices from SyncStore. Nothing invented: cloud
// sync stays NOT CONFIGURED, paired devices stay NOT CONNECTED.
// ============================================================================

private fun PresenceMode.toPresenceState(): PresenceState = when (this) {
    PresenceMode.AVAILABLE -> PresenceState.AVAILABLE
    PresenceMode.BUSY -> PresenceState.BUSY
    PresenceMode.FOCUS -> PresenceState.FOCUS
    PresenceMode.DO_NOT_DISTURB -> PresenceState.DND
    PresenceMode.AWAY -> PresenceState.AWAY
    PresenceMode.OFFLINE -> PresenceState.OFFLINE
}

private fun PresenceState.toPresenceMode(): PresenceMode = when (this) {
    PresenceState.AVAILABLE -> PresenceMode.AVAILABLE
    PresenceState.BUSY -> PresenceMode.BUSY
    PresenceState.FOCUS -> PresenceMode.FOCUS
    PresenceState.DND -> PresenceMode.DO_NOT_DISTURB
    PresenceState.AWAY -> PresenceMode.AWAY
    PresenceState.OFFLINE -> PresenceMode.OFFLINE
}

@Composable
fun AmbientCommandCenterRoute(
    onBack: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenPrivacyCenter: () -> Unit,
    onStartChat: (String?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(AmbientCommandCenterState()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var editingQuiet by remember { mutableStateOf(false) }
    var quietStartHour by remember { mutableIntStateOf(22) }
    var quietEndHour by remember { mutableIntStateOf(7) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refresh) {
        val loaded = withContext(Dispatchers.IO) { loadAmbientState(context) }
        state = loaded.copy(actionNotice = notice)
        withContext(Dispatchers.IO) {
            AmbientStore.hydrate(context)
            quietStartHour = AmbientStore.presence.value.quietStartMinute / 60
            quietEndHour = AmbientStore.presence.value.quietEndMinute / 60
        }
    }

    fun act(message: String, block: suspend (Context) -> Unit) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { block(context.applicationContext) }.isSuccess
            }
            notice = if (ok) message else "That could not be done — nothing was changed."
            refresh++
        }
    }

    AmbientCommandCenterScreen(
        state = state.copy(actionNotice = notice),
        onBack = onBack,
        onPresenceChange = { mode ->
            act("Presence set to ${mode.label}.") { ctx ->
                AmbientStore.updatePresence(ctx) { it.withManual(mode.toPresenceState()) }
            }
        },
        onQuietHoursToggle = { enabled ->
            act(if (enabled) "Quiet hours on." else "Quiet hours off.") { ctx ->
                AmbientStore.updatePresence(ctx) { it.copy(quietHoursEnabled = enabled) }
            }
        },
        onEditQuietHours = { editingQuiet = true },
        onDeviceClick = { id ->
            notice = if (id == "this-phone" || id == SyncStore.thisDevice.value?.id) {
                "This is the phone AURA runs on."
            } else {
                "Paired list only — there is no live connection to this device yet. " +
                    "Manage it in Privacy Center."
            }
            refresh++
        },
        onRoutineToggle = { id, enabled ->
            act(if (enabled) "Routine enabled and scheduled." else "Routine disabled.") { ctx ->
                IntelligenceStore.hydrate(ctx)
                val routine = IntelligenceStore.routines.value
                    .firstOrNull { it.id == id } ?: return@act
                val updated = routine.copy(enabled = enabled)
                IntelligenceStore.saveRoutine(ctx, updated)
                if (enabled) RoutineScheduler.schedule(ctx, updated)
                else RoutineScheduler.cancel(ctx, id)
            }
        },
        onSuggestionAction = { id, action ->
            scope.launch {
                var seedToRun: String? = null
                val report = withContext(Dispatchers.IO) {
                    runCatching {
                        val suggestion = IntelligenceCoordinator.suggestions(context)
                            .firstOrNull { it.id == id }
                            ?: return@runCatching "That suggestion is no longer available."
                        when (action) {
                            SuggestionAction.ACCEPT -> IntelligenceCoordinator.accept(
                                context, suggestion,
                            ) { seed -> seedToRun = seed }
                            SuggestionAction.DISMISS -> {
                                IntelligenceCoordinator.applyFeedback(
                                    context, suggestion, FeedbackKind.DISMISSED,
                                )
                                "Dismissed."
                            }
                            SuggestionAction.REMIND_LATER -> {
                                IntelligenceCoordinator.applyFeedback(
                                    context, suggestion, FeedbackKind.REMIND_LATER,
                                )
                                "Okay — reminding later."
                            }
                            SuggestionAction.DISABLE_SIMILAR -> {
                                IntelligenceCoordinator.applyFeedback(
                                    context, suggestion, FeedbackKind.NEVER,
                                )
                                "Similar suggestions disabled."
                            }
                        }
                    }.getOrDefault("That could not be done — nothing was changed.")
                }
                notice = report
                // Chat launch belongs on the main thread.
                seedToRun?.let { onStartChat(it) }
                refresh++
            }
        },
        onOpenVoiceSettings = onOpenVoiceSettings,
        onOpenPrivacyCenter = onOpenPrivacyCenter,
    )

    if (editingQuiet) {
        GlassDialog(
            title = "Quiet hours",
            confirmText = "Save",
            onConfirm = {
                editingQuiet = false
                act(
                    "Quiet hours saved: " +
                        "${ProactivePolicy.minuteLabel(quietStartHour * 60)} – " +
                        "${ProactivePolicy.minuteLabel(quietEndHour * 60)}.",
                ) { ctx ->
                    // Both stores carry the window (presence + proactive);
                    // write both so they can never disagree.
                    AmbientStore.updatePresence(ctx) {
                        it.copy(
                            quietStartMinute = quietStartHour * 60,
                            quietEndMinute = quietEndHour * 60,
                        )
                    }
                    IntelligenceStore.updateSettings(ctx) {
                        it.copy(
                            quietStartMinute = quietStartHour * 60,
                            quietEndMinute = quietEndHour * 60,
                        )
                    }
                }
            },
            onDismiss = { editingQuiet = false },
        ) {
            Column {
                AmbientBody(
                    "Start ${ProactivePolicy.minuteLabel(quietStartHour * 60)} · " +
                        "End ${ProactivePolicy.minuteLabel(quietEndHour * 60)}",
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionButton(
                        text = "Start −1h",
                        onClick = { quietStartHour = (quietStartHour + 23) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                    GlassActionButton(
                        text = "Start +1h",
                        onClick = { quietStartHour = (quietStartHour + 1) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassActionButton(
                        text = "End −1h",
                        onClick = { quietEndHour = (quietEndHour + 23) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                    GlassActionButton(
                        text = "End +1h",
                        onClick = { quietEndHour = (quietEndHour + 1) % 24 },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** One full real-state read. Call on IO. */
private fun loadAmbientState(context: Context): AmbientCommandCenterState {
    val app = context.applicationContext
    AmbientStore.hydrate(app)
    IntelligenceStore.hydrate(app)
    SyncStore.hydrate(app)
    val presence = AmbientStore.presence.value
    val resolved = SmartPresence.resolve(presence, System.currentTimeMillis())
    val settings = IntelligenceStore.settings.value

    val devices = buildList {
        val thisDevice = SyncStore.thisDevice.value
        add(
            AmbientDevice(
                id = thisDevice?.id ?: "this-phone",
                name = thisDevice?.displayName
                    ?: listOf(Build.MANUFACTURER, Build.MODEL)
                        .filter { it.isNotBlank() }.joinToString(" ")
                        .ifBlank { "This phone" },
                kind = DeviceKind.PHONE,
                statusLabel = "This phone — AURA runs here",
                connected = true,
                isThisDevice = true,
            ),
        )
        SyncStore.pairedDevices.value.forEach { paired ->
            add(
                AmbientDevice(
                    id = paired.id,
                    name = paired.displayName,
                    kind = DeviceKind.OTHER,
                    statusLabel = "NOT CONNECTED — paired list only, no live link",
                    connected = false,
                ),
            )
        }
    }

    val activeTasks = if (ActiveRunRegistry.shared.isRunning) {
        listOf(
            AmbientTask(
                id = "active-run",
                title = "Task running on this phone",
                detail = "Open chat to see progress or stop it.",
                progress = null,
                deviceLabel = "This phone",
            ),
        )
    } else {
        emptyList()
    }

    val routines = IntelligenceStore.routines.value.map { routine ->
        SmartRoutine(
            id = routine.id,
            name = routine.name,
            triggerLabel = if (routine.scheduled) {
                "Daily at %02d:%02d".format(routine.hour, routine.minute)
            } else {
                "Manual"
            },
            enabled = routine.enabled,
        )
    }

    val suggestions = runCatching {
        IntelligenceCoordinator.suggestions(app).map { suggestion ->
            ContextualSuggestion(
                id = suggestion.id,
                title = suggestion.title,
                body = suggestion.why,
                categoryLabel = suggestion.category.name.lowercase(),
            )
        }
    }.getOrDefault(emptyList())

    return AmbientCommandCenterState(
        devices = devices,
        cloudSyncConfigured = false,
        currentContext = listOf(
            AmbientContextItem(
                id = "presence",
                label = "Presence",
                value = resolved.state.label,
                detail = resolved.detail,
            ),
            AmbientContextItem(
                id = "proactive",
                label = "Proactive help",
                value = if (settings.masterEnabled) "On" else "Off",
                detail = if (settings.masterEnabled) {
                    "Quiet hours ${ProactivePolicy.minuteLabel(settings.quietStartMinute)}–" +
                        ProactivePolicy.minuteLabel(settings.quietEndMinute)
                } else {
                    "Default off — enable it in Privacy Center or Intelligence."
                },
            ),
        ),
        activeTasks = activeTasks,
        crossDeviceActivity = emptyList(),
        routines = routines,
        suggestions = suggestions,
        presence = resolved.state.toPresenceMode(),
        quietHours = QuietHours(
            enabled = presence.quietHoursEnabled,
            startLabel = ProactivePolicy.minuteLabel(presence.quietStartMinute),
            endLabel = ProactivePolicy.minuteLabel(presence.quietEndMinute),
        ),
        voiceSummaryLabel = "${VoicePreferences.profile(app).displayLabel} · " +
            VoicePreferences.language(app).label,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun AmbientCommandCenterPreview() {
    AmbientCommandCenterScreen()
}
