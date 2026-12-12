package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HealthAndSafety
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PendingActions
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.runtime.Composable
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
// COMMAND CENTER 6.0 (v9) — live operations view, as an embeddable section.
//
// [CommandCenterSixSection] drops into the existing Command Center screen
// (Agent section) as-is; [CommandCenterSixScreen] wraps it for a direct
// route if the coordinator prefers. Every list is real state passed in —
// empty means the honest "No running tasks" style empty state, never
// sample rows. Approving a pending action asks for confirmation first.
// ============================================================================

@Composable
fun CommandCenterSixSection(
    state: CommandCenterSixState = CommandCenterSixState(),
    onStopTask: (String) -> Unit = {},
    onApprove: (String) -> Unit = {},
    onReject: (String) -> Unit = {},
    onOpenProject: (String) -> Unit = {},
    onOpenProvider: (String) -> Unit = {},
    onRetryFailed: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var approvalToConfirm by remember { mutableStateOf<PendingApprovalItem?>(null) }

    Column(modifier = modifier) {
        // ── Active agents ───────────────────────────────────────────────
        AmbientSection("Active Agents") {
            Column {
                if (state.agents.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.SmartToy,
                        title = "No agents active",
                        message = "Agents working for you will appear here " +
                            "with their current state.",
                    )
                } else {
                    state.agents.forEachIndexed { index, agent ->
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

        // ── Running tasks ───────────────────────────────────────────────
        AmbientSection("Running Tasks") {
            Column {
                if (state.runningTasks.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.TaskAlt,
                        title = "No running tasks",
                        message = "When AURA starts a task, it will show here " +
                            "with real progress and a stop option.",
                    )
                } else {
                    state.runningTasks.forEachIndexed { index, task ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(task.title)
                                    val meta = listOfNotNull(task.agentLabel, task.detail)
                                        .joinToString(" · ")
                                    if (meta.isNotEmpty()) AmbientBody(meta, dim = true)
                                }
                                Spacer(Modifier.size(10.dp))
                                GlassActionButton(
                                    text = "Stop",
                                    icon = Icons.Outlined.StopCircle,
                                    onClick = { onStopTask(task.id) },
                                    danger = true,
                                )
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

        // ── Pending approvals ───────────────────────────────────────────
        AmbientSection("Pending Approvals") {
            Column {
                if (state.pendingApprovals.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.PendingActions,
                        title = "Nothing waiting for approval",
                        message = "Actions that need your permission will wait " +
                            "here. Nothing consequential runs without you.",
                    )
                } else {
                    state.pendingApprovals.forEachIndexed { index, approval ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AmbientTitle(approval.title, modifier = Modifier.weight(1f))
                                approval.requestedLabel?.let {
                                    Spacer(Modifier.size(10.dp))
                                    AmbientBody(it, dim = true)
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            AmbientBody(approval.detail)
                            Spacer(Modifier.height(12.dp))
                            Row(
                                horizontalArrangement =
                                    androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                            ) {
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

        // ── Project progress ────────────────────────────────────────────
        AmbientSection("Project Progress") {
            Column {
                if (state.projects.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Folder,
                        title = "No projects yet",
                        message = "Projects you start with AURA will show their " +
                            "real progress here.",
                    )
                } else {
                    state.projects.forEachIndexed { index, project ->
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

        // ── Recent executions ───────────────────────────────────────────
        AmbientSection("Recent Executions") {
            Column {
                if (state.recentExecutions.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.History,
                        title = "No executions yet",
                        message = "Finished work will be listed here with its " +
                            "actual result.",
                    )
                } else {
                    state.recentExecutions.forEachIndexed { index, execution ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(
                                icon = when (execution.succeeded) {
                                    true -> Icons.Outlined.CheckCircle
                                    false -> Icons.Outlined.ErrorOutline
                                    null -> Icons.Outlined.HourglassEmpty
                                },
                                danger = execution.succeeded == false,
                            )
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(execution.title)
                                AmbientBody(execution.resultLabel, dim = true)
                            }
                            Spacer(Modifier.size(10.dp))
                            AmbientBody(execution.timeLabel, dim = true)
                        }
                    }
                }
            }
        }

        // ── Model / provider status ─────────────────────────────────────
        AmbientSection("Models & Providers") {
            Column {
                if (state.providers.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Dns,
                        title = "No provider status yet",
                        message = "Configured models and providers will show " +
                            "their real connection status here.",
                    )
                } else {
                    state.providers.forEachIndexed { index, provider ->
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

        // ── System health ───────────────────────────────────────────────
        AmbientSection("System Health") {
            Column {
                if (state.systemHealth.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.HealthAndSafety,
                        title = "No health data yet",
                        message = "Battery, storage and service health will " +
                            "appear here once measured.",
                    )
                } else {
                    state.systemHealth.forEachIndexed { index, item ->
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
        }

        // ── Memory activity ─────────────────────────────────────────────
        AmbientSection("Memory Activity") {
            Column {
                if (state.memoryActivity.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Memory,
                        title = "No memory activity",
                        message = "Memories saved, updated or recalled will be " +
                            "recorded here.",
                    )
                } else {
                    state.memoryActivity.forEachIndexed { index, entry ->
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

        // ── Failed operations ───────────────────────────────────────────
        AmbientSection("Failed Operations") {
            Column {
                if (state.failedOperations.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.BugReport,
                        title = "No failures",
                        message = "Anything that fails will be listed here with " +
                            "the real reason — never hidden.",
                    )
                } else {
                    state.failedOperations.forEachIndexed { index, failure ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(icon = Icons.Outlined.ErrorOutline, danger = true)
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(failure.title)
                                    AmbientBody(failure.detail, dim = true)
                                }
                                Spacer(Modifier.size(10.dp))
                                AmbientBody(failure.timeLabel, dim = true)
                            }
                            if (failure.canRetry) {
                                Spacer(Modifier.height(10.dp))
                                GlassActionButton(
                                    text = "Retry",
                                    onClick = { onRetryFailed(failure.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Verification results ────────────────────────────────────────
        AmbientSection("Verification") {
            Column {
                if (state.verifications.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.FactCheck,
                        title = "Nothing verified yet",
                        message = "Checks AURA runs on its own work — before " +
                            "and after acting — will show their results here.",
                    )
                } else {
                    state.verifications.forEachIndexed { index, item ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(
                                icon = when (item.passed) {
                                    true -> Icons.Outlined.CheckCircle
                                    false -> Icons.Outlined.ErrorOutline
                                    null -> Icons.Outlined.HourglassEmpty
                                },
                                danger = item.passed == false,
                            )
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(item.title)
                                item.detail?.let { AmbientBody(it, dim = true) }
                            }
                            Spacer(Modifier.size(10.dp))
                            AmbientStatusPill(
                                label = when (item.passed) {
                                    true -> "PASSED"
                                    false -> "FAILED"
                                    null -> "NOT VERIFIED"
                                },
                                tone = when (item.passed) {
                                    true -> AmbientTone.POSITIVE
                                    false -> AmbientTone.DANGER
                                    null -> AmbientTone.WARNING
                                },
                            )
                        }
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

/** Full-screen wrapper, if the coordinator routes 6.0 as its own page. */
@Composable
fun CommandCenterSixScreen(
    state: CommandCenterSixState = CommandCenterSixState(),
    onBack: () -> Unit = {},
    onStopTask: (String) -> Unit = {},
    onApprove: (String) -> Unit = {},
    onReject: (String) -> Unit = {},
    onOpenProject: (String) -> Unit = {},
    onOpenProvider: (String) -> Unit = {},
    onRetryFailed: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AuraScreenScaffold(
        title = "Command Center 6.0",
        subtitle = "Agents, tasks, approvals and health — live and honest.",
        onBack = onBack,
        modifier = modifier,
    ) {
        CommandCenterSixSection(
            state = state,
            onStopTask = onStopTask,
            onApprove = onApprove,
            onReject = onReject,
            onOpenProject = onOpenProject,
            onOpenProvider = onOpenProvider,
            onRetryFailed = onRetryFailed,
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun CommandCenterSixPreview() {
    CommandCenterSixScreen()
}
