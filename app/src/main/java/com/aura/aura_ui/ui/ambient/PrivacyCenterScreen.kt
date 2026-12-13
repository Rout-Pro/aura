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
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.agent.hitl.AskUserBroker
import com.aura.aura_ui.agent.ledger.ActiveRunRegistry
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import com.aura.aura_ui.agent.memory.EncryptedMemoryService
import com.aura.aura_ui.agent.memory.MemoryPrefs
import com.aura.aura_ui.agent.memory.memoryStore
import com.aura.aura_ui.ambient.AmbientStore
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.intelligence.RoutineScheduler
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import com.aura.aura_ui.overlay.AuraOverlayService
import com.aura.aura_ui.presentation.permissions.PermissionGrantState
import com.aura.aura_ui.presentation.permissions.PermissionKind
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.openAppPermissionSettings
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.AutomationPillRegistry
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.sms.SmsConfig
import com.aura.aura_ui.sync.SyncStore
import com.aura.aura_ui.voice.ElevenLabsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
        subtitle = "What Iris can reach, and how to take it back.",
        onBack = onBack,
        modifier = modifier,
    ) {
        // Result of the last action, so a confirmed tap never looks dead.
        state.actionNotice?.let { notice ->
            AmbientSection("Done") { AmbientBody(notice) }
        }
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
                                    label = when {
                                        permission.granted -> "GRANTED"
                                        permission.partial -> "PARTIALLY ALLOWED"
                                        else -> "NOT GRANTED"
                                    },
                                    tone = if (permission.granted) {
                                        AmbientTone.POSITIVE
                                    } else {
                                        AmbientTone.WARNING
                                    },
                                )
                            }
                            Spacer(Modifier.size(10.dp))
                            if (permission.granted || permission.partial) {
                                GlassActionButton(
                                    text = "Manage",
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
                        message = "Context Iris may use — location, activity, " +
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
                        message = "Sync, export, import and pairing events are " +
                            "recorded here. Nothing has happened yet.",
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
                    "Deleting removes stored memories, learnings, intelligence " +
                        "records and routines, ambient presence/scenes and the " +
                        "access log from this phone. Keys, settings and notes " +
                        "stay. It cannot be undone.",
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
                "Iris will stop sharing context with this device. " +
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
                "Iris will lose access to this service until you connect it again.",
            )
        }
        is PendingPrivacyAction.RevokePermission -> GlassDialog(
            title = "Manage ${action.permission.name}?",
            confirmText = "Open Android settings",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onRevokePermission(action.permission.id)
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "Android only lets you revoke a permission on its system " +
                    "settings page, so that page will open. Features that need " +
                    "this permission stop working once you turn it off there.",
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
            title = "Delete all Iris data?",
            confirmText = "Delete everything",
            confirmDanger = true,
            onConfirm = {
                pending = null
                onDeleteData()
            },
            onDismiss = { pending = null },
        ) {
            AmbientBody(
                "Stored memories, learnings, intelligence records and " +
                    "routines, ambient presence/scenes and the access log on " +
                    "this phone will be permanently deleted. Keys, settings " +
                    "and notes stay. This cannot be undone.",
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
                "Every task Iris is currently running will be cancelled. " +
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
                "Iris will stop suggesting, reminding and briefing on its own. " +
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


// ============================================================================
// WIRED ROUTE — real state and real actions. Every list above is filled
// from its actual store on IO and re-read on ON_RESUME (returning from a
// system settings page must show the fresh verdict), and every control
// performs the action it names or says plainly that it could not.
// ============================================================================

@Composable
fun PrivacyCenterRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(PrivacyCenterState()) }
    var notice by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refresh) {
        val loaded = withContext(Dispatchers.IO) { loadPrivacyState(context) }
        state = loaded.copy(actionNotice = notice)
    }

    fun act(message: String, block: (Context) -> Unit) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { block(context.applicationContext) }.isSuccess
            }
            notice = if (ok) message else "That could not be done — nothing was changed."
            refresh++
        }
    }

    fun openPermission(id: String) {
        val permission = PermissionRegistry.byId(id) ?: return
        val opened = if (permission.kind == PermissionKind.RUNTIME) {
            openAppPermissionSettings(context)
        } else {
            openPermissionSystemPage(context, permission, onScreenCapture = {})
        }
        notice = if (opened) {
            "Android settings opened for ${permission.title} — change it there, " +
                "then come back and this page will show the real status."
        } else {
            "Android settings could not be opened for ${permission.title} on this phone."
        }
        refresh++
    }

    PrivacyCenterScreen(
        state = state.copy(actionNotice = notice),
        onBack = onBack,
        onDisconnectDevice = { id ->
            act("Device removed from the paired list.") { SyncStore.removePairedDevice(it, id) }
        },
        onDisconnectService = { id ->
            act("Disconnected. Its saved key/token was removed from this phone.") { ctx ->
                when (id) {
                    "telegram" -> {
                        SmsConfig.init(ctx)
                        SmsConfig.telegramCommandsEnabled = false
                        SmsConfig.telegramBotToken = ""
                        SmsConfig.telegramChatId = ""
                        com.aura.aura_ui.sms.TelegramCommandService.syncState(ctx)
                    }
                    "tavily" -> TavilyKeyStore(ctx).clear()
                    "elevenlabs" -> {
                        ElevenLabsSettings.clearKey(ctx)
                        ElevenLabsSettings.setEnabled(ctx, false)
                    }
                }
            }
        },
        onRevokePermission = { openPermission(it) },
        onOpenPermissionSettings = { openPermission(it) },
        // Memory sync has no backend: the section stays NOT CONFIGURED and
        // these callbacks are never offered by the UI.
        onMemorySyncToggle = {},
        onPauseSync = {},
        onContextSharingToggle = { id, enabled ->
            act("Context sharing updated.") { ctx ->
                when (id) {
                    "memory" -> MemoryPrefs(ctx).memoryEnabled = enabled
                    "learnings" -> MemoryPrefs(ctx).learningsEnabled = enabled
                    "memory_permission" -> IntelligenceStore.updateSettings(ctx) {
                        it.copy(memoryPermission = enabled)
                    }
                    "project_awareness" -> IntelligenceStore.updateSettings(ctx) {
                        it.copy(projectAwareness = enabled)
                    }
                    "routine_awareness" -> IntelligenceStore.updateSettings(ctx) {
                        it.copy(routineAwareness = enabled)
                    }
                }
            }
        },
        onAutomationToggle = { id, enabled ->
            act(if (enabled) "Routine enabled and scheduled." else "Routine disabled.") { ctx ->
                IntelligenceStore.hydrate(ctx)
                val routine = IntelligenceStore.routines.value
                    .firstOrNull { it.id == id } ?: return@act
                val updated = routine.copy(enabled = enabled)
                IntelligenceStore.saveRoutine(ctx, updated)
                if (enabled) {
                    RoutineScheduler.schedule(ctx, updated)
                } else {
                    RoutineScheduler.cancel(ctx, id)
                }
            }
        },
        onDeleteData = {
            act(
                "Deleted: memories, learnings, intelligence records and " +
                    "routines, ambient presence/scenes and the access log. " +
                    "Keys, settings and notes were kept.",
            ) { ctx ->
                IntelligenceStore.hydrate(ctx)
                IntelligenceStore.routines.value.forEach {
                    RoutineScheduler.cancel(ctx, it.id)
                }
                EncryptedMemoryService(memoryStore(ctx)).clear()
                EncryptedJsonStore(ctx, "aura_learnings", failClosedWhenUnencrypted = true)
                    .clearAll()
                IntelligenceStore.clearAll(ctx)
                AmbientStore.clearAll(ctx)
                SyncStore.clearAccessLog(ctx)
            }
        },
        onStopAllTasks = {
            val running = ActiveRunRegistry.shared.isRunning ||
                AutomationPillRegistry.active.value ||
                VoiceStatusRegistry.status.value != AuraStatus.Idle
            val service = AuraOverlayService.getInstance()
            if (running && service != null) {
                val sent = runCatching {
                    context.startService(
                        Intent(context, AuraOverlayService::class.java)
                            .setAction(AuraOverlayService.ACTION_CANCEL_TASK),
                    )
                }.isSuccess
                AskUserBroker.shared.cancelAll()
                notice = if (sent) {
                    "Stop sent — the running task is being cancelled."
                } else {
                    "Stop could not be sent to the running task."
                }
            } else {
                notice = "Nothing is running right now, so there was nothing to stop."
            }
            refresh++
        },
        onProactiveToggle = { enabled ->
            act(
                if (enabled) {
                    "Proactive help enabled (quiet hours still apply)."
                } else {
                    "Proactive help disabled. Iris still answers when you ask."
                },
            ) { ctx ->
                IntelligenceStore.updateSettings(ctx) { it.copy(masterEnabled = enabled) }
            }
        },
        onClearAccessLogs = {
            act("Access log cleared.") { SyncStore.clearAccessLog(it) }
        },
    )
}

/** One full real-state read. Call on IO: keystore/encrypted prefs live here. */
private fun loadPrivacyState(context: Context): PrivacyCenterState {
    val app = context.applicationContext
    IntelligenceStore.hydrate(app)
    AmbientStore.hydrate(app)
    SyncStore.hydrate(app)
    runCatching { SmsConfig.init(app) }
    val settings = IntelligenceStore.settings.value
    val memoryPrefs = MemoryPrefs(app)

    val thisDevice = SyncStore.thisDevice.value
    val devices = buildList {
        add(
            AmbientDevice(
                id = thisDevice?.id ?: "this-phone",
                name = thisDevice?.displayName
                    ?: listOf(Build.MANUFACTURER, Build.MODEL)
                        .filter { it.isNotBlank() }.joinToString(" ")
                        .ifBlank { "This phone" },
                kind = DeviceKind.PHONE,
                statusLabel = "This phone — Iris runs here",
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
                    // No live transport exists; never claim connected.
                    statusLabel = "NOT CONNECTED — paired list only, no live link",
                    connected = false,
                ),
            )
        }
    }

    val telegramSaved = runCatching {
        SmsConfig.telegramBotToken.isNotBlank() && SmsConfig.telegramChatId.isNotBlank()
    }.getOrDefault(false)
    val telegramOn = runCatching { SmsConfig.telegramCommandsConfigured() }
        .getOrDefault(false)
    val services = listOf(
        ConnectedService(
            id = "telegram",
            name = "Telegram Remote",
            detail = when {
                telegramOn -> "Bot commands ON"
                telegramSaved -> "Token and chat id saved, commands toggle OFF"
                else -> "NOT CONFIGURED — no bot token/chat id saved"
            },
            connected = telegramSaved,
        ),
        ConnectedService(
            id = "tavily",
            name = "Web Research (Tavily)",
            detail = if (runCatching { TavilyKeyStore(app).isConfigured() }
                    .getOrDefault(false)
            ) {
                "Search key saved"
            } else {
                "NOT CONFIGURED — no Tavily key saved"
            },
            connected = runCatching { TavilyKeyStore(app).isConfigured() }
                .getOrDefault(false),
        ),
        ConnectedService(
            id = "elevenlabs",
            name = "ElevenLabs Voice",
            detail = when {
                ElevenLabsSettings.isActive(app) -> "Key saved, voice ON"
                ElevenLabsSettings.hasKey(app) -> "Key saved, voice toggle OFF"
                else -> "NOT CONFIGURED — no ElevenLabs key saved"
            },
            connected = ElevenLabsSettings.hasKey(app),
        ),
    )

    val permissions = (PermissionRegistry.tier1 + PermissionRegistry.tier2).map { perm ->
        val grant = PermissionRegistry.grantState(perm, app)
        PermissionStatusItem(
            id = perm.id,
            name = perm.title,
            detail = perm.why,
            granted = grant == PermissionGrantState.GRANTED,
            partial = grant == PermissionGrantState.PARTIAL,
        )
    }

    val contextSharing = listOf(
        ContextSharingToggle(
            id = "memory",
            label = "Save conversation memory",
            detail = "Facts, preferences and episode summaries Iris remembers.",
            enabled = memoryPrefs.memoryEnabled,
        ),
        ContextSharingToggle(
            id = "learnings",
            label = "Learned navigation paths",
            detail = "Routes through apps that worked before.",
            enabled = memoryPrefs.learningsEnabled,
        ),
        ContextSharingToggle(
            id = "memory_permission",
            label = "Intelligence may read memory",
            detail = "Lets suggestions use what Iris remembers.",
            enabled = settings.memoryPermission,
        ),
        ContextSharingToggle(
            id = "project_awareness",
            label = "Project awareness",
            detail = "Suggestions may use your workspace projects.",
            enabled = settings.projectAwareness,
        ),
        ContextSharingToggle(
            id = "routine_awareness",
            label = "Routine awareness",
            detail = "Suggestions may use your routines.",
            enabled = settings.routineAwareness,
        ),
    )

    val automations = IntelligenceStore.routines.value.map { routine ->
        ActiveAutomation(
            id = routine.id,
            name = routine.name,
            detail = if (routine.scheduled) {
                "Daily at %02d:%02d".format(routine.hour, routine.minute)
            } else {
                "Manual routine"
            },
            enabled = routine.enabled,
        )
    }

    val background = when {
        ActiveRunRegistry.shared.isRunning -> "A task is running right now."
        AutomationPillRegistry.active.value -> "Automation is active right now."
        VoiceStatusRegistry.status.value != AuraStatus.Idle ->
            "A voice session is active right now."
        else -> null
    }

    val timeFormat = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
    val accessLogs = SyncStore.accessLog.value.map { entry ->
        AccessLogEntry(
            id = entry.id,
            title = entry.detail.ifBlank { entry.kind },
            detail = listOf(entry.peerLabel, entry.kind)
                .filter { it.isNotBlank() }.joinToString(" · ")
                .ifBlank { null },
            timeLabel = timeFormat.format(Date(entry.atEpochMs)),
        )
    }

    return PrivacyCenterState(
        devices = devices,
        services = services,
        permissions = permissions,
        memorySyncConfigured = false,
        memorySyncEnabled = false,
        memorySyncDetail = "NOT CONFIGURED — no sync account exists. " +
            "Memories stay on this phone only.",
        contextSharing = contextSharing,
        automations = automations,
        backgroundActivityLabel = background,
        accessLogs = accessLogs,
        proactiveEnabled = settings.masterEnabled,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun PrivacyCenterPreview() {
    PrivacyCenterScreen()
}
