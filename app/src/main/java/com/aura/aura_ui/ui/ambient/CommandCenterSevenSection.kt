package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.presentation.components.GlassIconWell

// ============================================================================
// COMMAND CENTER 7.0 (v9) — wider operations view with search + filtering.
//
// Embeddable section ([CommandCenterSevenSection]) plus full-screen wrapper.
// Search and category filter are local UI state over the real lists passed
// in — filtering never invents rows, and a search with no matches says so.
// Integration health only ever reflects the status the coordinator measured;
// untested integrations are labelled UNTESTED, never "working".
// ============================================================================

private enum class SevenFilter(val label: String) {
    ALL("All"),
    DEVICES("Devices"),
    AGENTS("Agents"),
    WORKFLOWS("Workflows"),
    APPROVALS("Approvals"),
    PROJECTS("Projects"),
    INTEGRATIONS("Integrations"),
    PROVIDERS("Providers"),
    ACTIVITY("Activity"),
    MEMORY("Memory"),
    DIAGNOSTICS("Diagnostics"),
}

private fun integrationTone(status: IntegrationStatus): AmbientTone = when (status) {
    IntegrationStatus.CONNECTED -> AmbientTone.POSITIVE
    IntegrationStatus.ERROR -> AmbientTone.DANGER
    IntegrationStatus.NOT_CONFIGURED, IntegrationStatus.UNTESTED -> AmbientTone.WARNING
    IntegrationStatus.NOT_CONNECTED -> AmbientTone.NEUTRAL
}

private fun integrationLabel(status: IntegrationStatus): String = when (status) {
    IntegrationStatus.CONNECTED -> "CONNECTED"
    IntegrationStatus.NOT_CONNECTED -> "NOT CONNECTED"
    IntegrationStatus.ERROR -> "ERROR"
    IntegrationStatus.NOT_CONFIGURED -> "NOT CONFIGURED"
    IntegrationStatus.UNTESTED -> "UNTESTED"
}

@Composable
fun CommandCenterSevenSection(
    state: CommandCenterSevenState = CommandCenterSevenState(),
    onApprove: (String) -> Unit = {},
    onReject: (String) -> Unit = {},
    onOpenProject: (String) -> Unit = {},
    onOpenIntegration: (String) -> Unit = {},
    onOpenProvider: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by remember { mutableStateOf(SevenFilter.ALL) }
    var approvalToConfirm by remember { mutableStateOf<PendingApprovalItem?>(null) }

    fun matches(text: String): Boolean =
        query.isBlank() || text.contains(query.trim(), ignoreCase = true)

    fun show(section: SevenFilter): Boolean =
        filter == SevenFilter.ALL || filter == section

    val devices = state.devices.filter { matches(it.name) }
    val agents = state.agents.filter { matches(it.name) || matches(it.roleLabel) }
    val workflows = state.workflows.filter { matches(it.name) }
    val approvals = state.pendingApprovals.filter { matches(it.title) }
    val projects = state.projects.filter { matches(it.name) }
    val integrations = state.integrationHealth.filter { matches(it.name) }
    val providers = state.providers.filter { matches(it.name) }
    val activity = state.recentActivity.filter { matches(it.title) }
    val memory = state.memoryStatus.filter { matches(it.label) }
    val diagnostics = state.diagnostics.filter { matches(it.label) }

    val anyVisible = (show(SevenFilter.DEVICES) && devices.isNotEmpty()) ||
        (show(SevenFilter.AGENTS) && agents.isNotEmpty()) ||
        (show(SevenFilter.WORKFLOWS) && workflows.isNotEmpty()) ||
        (show(SevenFilter.APPROVALS) && approvals.isNotEmpty()) ||
        (show(SevenFilter.PROJECTS) && projects.isNotEmpty()) ||
        (show(SevenFilter.INTEGRATIONS) && integrations.isNotEmpty()) ||
        (show(SevenFilter.PROVIDERS) && providers.isNotEmpty()) ||
        (show(SevenFilter.ACTIVITY) && activity.isNotEmpty()) ||
        (show(SevenFilter.MEMORY) && memory.isNotEmpty()) ||
        (show(SevenFilter.DIAGNOSTICS) && diagnostics.isNotEmpty())

    Column(modifier = modifier) {
        Spacer(Modifier.height(6.dp))
        AmbientSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search devices, agents, workflows…",
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SevenFilter.entries.forEach { option ->
                AmbientChip(
                    label = option.label,
                    selected = option == filter,
                    onClick = { filter = option },
                )
            }
        }

        if (query.isNotBlank() && !anyVisible) {
            AmbientSection("Search") {
                AmbientEmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = "No matches for \"$query\"",
                    message = "Nothing in Command Center matches that search. " +
                        "Try a shorter word or clear the filter.",
                )
            }
        }

        // ── Connected devices ───────────────────────────────────────────
        if (show(SevenFilter.DEVICES) && (query.isBlank() || devices.isNotEmpty())) {
            AmbientSection("Connected Devices") {
                Column {
                    if (devices.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.DevicesOther,
                            title = "No connected devices",
                            message = "Only this phone is connected right now.",
                        )
                    } else {
                        devices.forEachIndexed { index, device ->
                            if (index > 0) AmbientRowDivider()
                            AmbientDeviceRow(device)
                        }
                    }
                }
            }
        }

        // ── Active agents ───────────────────────────────────────────────
        if (show(SevenFilter.AGENTS) && (query.isBlank() || agents.isNotEmpty())) {
            AmbientSection("Active Agents") {
                Column {
                    if (agents.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.SmartToy,
                            title = "No agents active",
                            message = "Agents working for you will appear here.",
                        )
                    } else {
                        agents.forEachIndexed { index, agent ->
                            if (index > 0) AmbientRowDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(icon = Icons.Outlined.SmartToy)
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(agent.name)
                                    AmbientBody(agent.roleLabel, dim = true)
                                }
                                Spacer(Modifier.size(10.dp))
                                AmbientStatusPill(
                                    label = agent.stateLabel.uppercase(),
                                    tone = if (agent.active) {
                                        AmbientTone.POSITIVE
                                    } else {
                                        AmbientTone.NEUTRAL
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Running workflows ───────────────────────────────────────────
        if (show(SevenFilter.WORKFLOWS) && (query.isBlank() || workflows.isNotEmpty())) {
            AmbientSection("Running Workflows") {
                Column {
                    if (workflows.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.AccountTree,
                            title = "No workflows running",
                            message = "Workflows in progress will show here with " +
                                "their real state.",
                        )
                    } else {
                        workflows.forEachIndexed { index, workflow ->
                            if (index > 0) AmbientRowDivider()
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlassIconWell(icon = Icons.Outlined.AccountTree)
                                    Spacer(Modifier.size(13.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        AmbientTitle(workflow.name)
                                        workflow.detail?.let { AmbientBody(it, dim = true) }
                                    }
                                    Spacer(Modifier.size(10.dp))
                                    AmbientStatusPill(
                                        label = workflow.stateLabel.uppercase(),
                                        tone = if (workflow.running) {
                                            AmbientTone.POSITIVE
                                        } else {
                                            AmbientTone.NEUTRAL
                                        },
                                    )
                                }
                                workflow.progress?.let { progress ->
                                    Spacer(Modifier.height(8.dp))
                                    AmbientProgressBar(progress)
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── Pending approvals ───────────────────────────────────────────
        if (show(SevenFilter.APPROVALS) && (query.isBlank() || approvals.isNotEmpty())) {
            AmbientSection("Pending Approvals") {
                Column {
                    if (approvals.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.PendingActions,
                            title = "Nothing waiting for approval",
                            message = "Actions that need your permission wait here.",
                        )
                    } else {
                        approvals.forEachIndexed { index, approval ->
                            if (index > 0) AmbientRowDivider()
                            Column {
                                AmbientTitle(approval.title)
                                Spacer(Modifier.height(3.dp))
                                AmbientBody(approval.detail)
                                Spacer(Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    GlassActionButton(
                                        text = "Approve",
                                        onClick = { approvalToConfirm = approval },
                                        primary = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    GlassActionButton(
                                        text = "Reject",
                                        onClick = { onReject(approval.id) },
                                        danger = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── Project progress ────────────────────────────────────────────
        if (show(SevenFilter.PROJECTS) && (query.isBlank() || projects.isNotEmpty())) {
            AmbientSection("Project Progress") {
                Column {
                    if (projects.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Folder,
                            title = "No projects yet",
                            message = "Projects will show their real progress here.",
                        )
                    } else {
                        projects.forEachIndexed { index, project ->
                            if (index > 0) AmbientRowDivider()
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        AmbientTitle(project.name)
                                        project.detail?.let { AmbientBody(it, dim = true) }
                                    }
                                    Spacer(Modifier.size(10.dp))
                                    AmbientBody(
                                        "${(project.progress.coerceIn(0f, 1f) * 100).toInt()}%",
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                AmbientProgressBar(project.progress)
                                Spacer(Modifier.height(10.dp))
                                GlassActionButton(
                                    text = "Open project",
                                    onClick = { onOpenProject(project.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Integration health ──────────────────────────────────────────
        if (show(SevenFilter.INTEGRATIONS) && (query.isBlank() || integrations.isNotEmpty())) {
            AmbientSection("Integration Health") {
                Column {
                    if (integrations.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Extension,
                            title = "No integrations yet",
                            message = "Connected services will show their tested " +
                                "health here — never assumed working.",
                        )
                    } else {
                        integrations.forEachIndexed { index, integration ->
                            if (index > 0) AmbientRowDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(icon = Icons.Outlined.Extension)
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(integration.name)
                                    integration.detail?.let { AmbientBody(it, dim = true) }
                                }
                                Spacer(Modifier.size(10.dp))
                                AmbientStatusPill(
                                    label = integrationLabel(integration.status),
                                    tone = integrationTone(integration.status),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            GlassActionButton(
                                text = "Open in Integration Hub",
                                onClick = { onOpenIntegration(integration.id) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // ── Provider status ─────────────────────────────────────────────
        if (show(SevenFilter.PROVIDERS) && (query.isBlank() || providers.isNotEmpty())) {
            AmbientSection("Provider Status") {
                Column {
                    if (providers.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Dns,
                            title = "No provider status yet",
                            message = "Model providers will show their real " +
                                "connection status here.",
                        )
                    } else {
                        providers.forEachIndexed { index, provider ->
                            if (index > 0) AmbientRowDivider()
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(icon = Icons.Outlined.Dns)
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(provider.name)
                                    AmbientBody(provider.detail, dim = true)
                                }
                                Spacer(Modifier.size(10.dp))
                                if (provider.configured) {
                                    AmbientStatusPill("CONFIGURED", AmbientTone.POSITIVE)
                                } else {
                                    NotConfiguredPill()
                                }
                            }
                            if (!provider.configured) {
                                Spacer(Modifier.height(10.dp))
                                GlassActionButton(
                                    text = "Set up",
                                    onClick = { onOpenProvider(provider.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Recent activity ─────────────────────────────────────────────
        if (show(SevenFilter.ACTIVITY) && (query.isBlank() || activity.isNotEmpty())) {
            AmbientSection("Recent Activity") {
                Column {
                    if (activity.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.History,
                            title = "No recent activity",
                            message = "What Iris does will be recorded here.",
                        )
                    } else {
                        activity.forEachIndexed { index, entry ->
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
        }

        // ── Memory status ───────────────────────────────────────────────
        if (show(SevenFilter.MEMORY) && (query.isBlank() || memory.isNotEmpty())) {
            AmbientSection("Memory Status") {
                Column {
                    if (memory.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Memory,
                            title = "No memory status yet",
                            message = "Memory count, last write and sync state " +
                                "will appear here once measured.",
                        )
                    } else {
                        HealthRows(memory)
                    }
                }
            }
        }

        // ── Diagnostics ─────────────────────────────────────────────────
        if (show(SevenFilter.DIAGNOSTICS) && (query.isBlank() || diagnostics.isNotEmpty())) {
            AmbientSection("Diagnostics") {
                Column {
                    if (diagnostics.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.HealthAndSafety,
                            title = "No diagnostics yet",
                            message = "Storage, battery and service checks will " +
                                "appear here once run.",
                        )
                    } else {
                        HealthRows(diagnostics)
                    }
                }
            }
        }
    }

    approvalToConfirm?.let { approval ->
        GlassDialog(
            title = "Approve this action?",
            confirmText = "Approve",
            onConfirm = {
                approvalToConfirm = null
                onApprove(approval.id)
            },
            onDismiss = { approvalToConfirm = null },
        ) {
            AmbientBody("${approval.title}\n\n${approval.detail}")
        }
    }
}

/** Shared label/value health rows (memory status, diagnostics). */
@Composable
private fun HealthRows(items: List<SystemHealthItem>) {
    Column {
        items.forEachIndexed { index, item ->
            if (index > 0) AmbientRowDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                AmbientTitle(item.label, modifier = Modifier.weight(1f))
                Spacer(Modifier.size(10.dp))
                AmbientStatusPill(
                    label = item.valueLabel.uppercase(),
                    tone = when (item.healthy) {
                        true -> AmbientTone.POSITIVE
                        false -> AmbientTone.DANGER
                        null -> AmbientTone.NEUTRAL
                    },
                )
            }
        }
    }
}

/** Full-screen wrapper, if the coordinator routes 7.0 as its own page. */
@Composable
fun CommandCenterSevenScreen(
    state: CommandCenterSevenState = CommandCenterSevenState(),
    onBack: () -> Unit = {},
    onApprove: (String) -> Unit = {},
    onReject: (String) -> Unit = {},
    onOpenProject: (String) -> Unit = {},
    onOpenIntegration: (String) -> Unit = {},
    onOpenProvider: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AuraScreenScaffold(
        title = "Command Center 7.0",
        subtitle = "Everything Iris runs, searchable in one place.",
        onBack = onBack,
        modifier = modifier,
    ) {
        CommandCenterSevenSection(
            state = state,
            onApprove = onApprove,
            onReject = onReject,
            onOpenProject = onOpenProject,
            onOpenIntegration = onOpenIntegration,
            onOpenProvider = onOpenProvider,
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun CommandCenterSevenPreview() {
    CommandCenterSevenScreen()
}
