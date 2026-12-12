package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.HourglassEmpty
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassIconWell

// ============================================================================
// COMMAND CENTER 8.0 (v9) — intelligence, simulations, builds, workflow
// activity, security events and verification reports.
//
// Embeddable section plus full-screen wrapper. Build status is literal: a
// prototype that cannot compile on this phone is labelled "Prototype —
// build needs a computer/GitHub" and never shown as built or installable.
// ============================================================================

private fun buildLabel(state: BuildState): String = when (state) {
    BuildState.NOT_STARTED -> "NOT STARTED"
    BuildState.QUEUED -> "QUEUED"
    BuildState.BUILDING -> "BUILDING"
    BuildState.SUCCEEDED -> "BUILT"
    BuildState.FAILED -> "BUILD FAILED"
    BuildState.NEEDS_COMPUTER -> "PROTOTYPE"
}

private fun buildTone(state: BuildState): AmbientTone = when (state) {
    BuildState.SUCCEEDED -> AmbientTone.POSITIVE
    BuildState.FAILED -> AmbientTone.DANGER
    BuildState.NEEDS_COMPUTER, BuildState.QUEUED -> AmbientTone.WARNING
    BuildState.BUILDING -> AmbientTone.POSITIVE
    BuildState.NOT_STARTED -> AmbientTone.NEUTRAL
}

@Composable
fun CommandCenterEightSection(
    state: CommandCenterEightState = CommandCenterEightState(),
    onOpenSimulation: (String) -> Unit = {},
    onOpenBuild: (String) -> Unit = {},
    onOpenVerificationReport: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // ── Intelligence status ─────────────────────────────────────────
        AmbientSection("Intelligence Status") {
            Column {
                if (state.intelligence.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Psychology,
                        title = "No intelligence status yet",
                        message = "Reasoning, memory and learning status will " +
                            "appear here once measured — never assumed.",
                    )
                } else {
                    state.intelligence.forEachIndexed { index, item ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(icon = Icons.Outlined.Psychology)
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(item.label)
                                item.detail?.let { AmbientBody(it, dim = true) }
                            }
                            Spacer(Modifier.size(10.dp))
                            AmbientStatusPill(
                                label = item.valueLabel.uppercase(),
                                tone = when (item.ready) {
                                    true -> AmbientTone.POSITIVE
                                    false -> AmbientTone.WARNING
                                    null -> AmbientTone.NEUTRAL
                                },
                            )
                        }
                    }
                }
            }
        }

        // ── Running simulations ─────────────────────────────────────────
        AmbientSection("Simulations") {
            Column {
                if (state.simulations.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Science,
                        title = "No simulations running",
                        message = "Scenario simulations will show here with " +
                            "their real state and progress.",
                    )
                } else {
                    state.simulations.forEachIndexed { index, simulation ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(icon = Icons.Outlined.Science)
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(simulation.name)
                                    simulation.detail?.let { AmbientBody(it, dim = true) }
                                }
                                Spacer(Modifier.size(10.dp))
                                AmbientStatusPill(
                                    label = simulation.stateLabel.uppercase(),
                                    tone = if (simulation.running) {
                                        AmbientTone.POSITIVE
                                    } else {
                                        AmbientTone.NEUTRAL
                                    },
                                )
                            }
                            simulation.progress?.let { progress ->
                                Spacer(Modifier.height(8.dp))
                                AmbientProgressBar(progress)
                            }
                            Spacer(Modifier.height(10.dp))
                            GlassActionButton(
                                text = "Open simulation",
                                onClick = { onOpenSimulation(simulation.id) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // ── Software build status ───────────────────────────────────────
        AmbientSection("Software Builds") {
            Column {
                if (state.builds.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Build,
                        title = "No builds yet",
                        message = "Generated projects and their real build " +
                            "status will appear here.",
                    )
                } else {
                    state.builds.forEachIndexed { index, build ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(
                                    icon = Icons.Outlined.Build,
                                    danger = build.state == BuildState.FAILED,
                                )
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(build.name)
                                    val meta = listOfNotNull(build.detail, build.updatedLabel)
                                        .joinToString(" · ")
                                    if (meta.isNotEmpty()) AmbientBody(meta, dim = true)
                                }
                                Spacer(Modifier.size(10.dp))
                                AmbientStatusPill(
                                    label = buildLabel(build.state),
                                    tone = buildTone(build.state),
                                )
                            }
                            if (build.state == BuildState.NEEDS_COMPUTER) {
                                Spacer(Modifier.height(8.dp))
                                AmbientBody(
                                    "Prototype — build needs a computer/GitHub. " +
                                        "This is not a built or installable app yet.",
                                    dim = true,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            GlassActionButton(
                                text = "View project files",
                                onClick = { onOpenBuild(build.id) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // ── Workflow activity ───────────────────────────────────────────
        AmbientSection("Workflow Activity") {
            Column {
                if (state.workflowActivity.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.AccountTree,
                        title = "No workflow activity",
                        message = "Workflow runs and their outcomes will be " +
                            "recorded here.",
                    )
                } else {
                    state.workflowActivity.forEachIndexed { index, entry ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(
                                icon = when (entry.succeeded) {
                                    true -> Icons.Outlined.CheckCircle
                                    false -> Icons.Outlined.ErrorOutline
                                    null -> Icons.Outlined.HourglassEmpty
                                },
                                danger = entry.succeeded == false,
                            )
                            Spacer(Modifier.size(13.dp))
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

        // ── Security events ─────────────────────────────────────────────
        AmbientSection("Security Events") {
            Column {
                if (state.securityEvents.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.Shield,
                        title = "No security events",
                        message = "Blocked actions, permission changes and " +
                            "other security events will be listed here.",
                    )
                } else {
                    state.securityEvents.forEachIndexed { index, event ->
                        if (index > 0) AmbientRowDivider()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GlassIconWell(
                                icon = Icons.Outlined.Shield,
                                danger = event.severity == AmbientTone.DANGER,
                            )
                            Spacer(Modifier.size(13.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                AmbientTitle(event.title)
                                event.detail?.let { AmbientBody(it, dim = true) }
                            }
                            Spacer(Modifier.size(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                AmbientStatusPill(
                                    label = when (event.severity) {
                                        AmbientTone.DANGER -> "ACTION NEEDED"
                                        AmbientTone.WARNING -> "CHECK"
                                        AmbientTone.POSITIVE -> "OK"
                                        AmbientTone.NEUTRAL -> "INFO"
                                    },
                                    tone = event.severity,
                                )
                                Spacer(Modifier.height(4.dp))
                                AmbientBody(event.timeLabel, dim = true)
                            }
                        }
                    }
                }
            }
        }

        // ── Verification reports ────────────────────────────────────────
        AmbientSection("Verification Reports") {
            Column {
                if (state.verificationReports.isEmpty()) {
                    AmbientEmptyState(
                        icon = Icons.Outlined.FactCheck,
                        title = "No verification reports yet",
                        message = "Checks AURA runs on its own work will be " +
                            "reported here with pass/fail results.",
                    )
                } else {
                    state.verificationReports.forEachIndexed { index, report ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(
                                    icon = when (report.passed) {
                                        true -> Icons.Outlined.CheckCircle
                                        false -> Icons.Outlined.ErrorOutline
                                        null -> Icons.Outlined.HourglassEmpty
                                    },
                                    danger = report.passed == false,
                                )
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(report.title)
                                    report.detail?.let { AmbientBody(it, dim = true) }
                                }
                                Spacer(Modifier.size(10.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    AmbientStatusPill(
                                        label = when (report.passed) {
                                            true -> "PASSED"
                                            false -> "FAILED"
                                            null -> "NOT VERIFIED"
                                        },
                                        tone = when (report.passed) {
                                            true -> AmbientTone.POSITIVE
                                            false -> AmbientTone.DANGER
                                            null -> AmbientTone.WARNING
                                        },
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    AmbientBody(report.timeLabel, dim = true)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            GlassActionButton(
                                text = "Open report",
                                onClick = { onOpenVerificationReport(report.id) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Full-screen wrapper, if the coordinator routes 8.0 as its own page. */
@Composable
fun CommandCenterEightScreen(
    state: CommandCenterEightState = CommandCenterEightState(),
    onBack: () -> Unit = {},
    onOpenSimulation: (String) -> Unit = {},
    onOpenBuild: (String) -> Unit = {},
    onOpenVerificationReport: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AuraScreenScaffold(
        title = "Command Center 8.0",
        subtitle = "Intelligence, simulations, builds and security.",
        onBack = onBack,
        modifier = modifier,
    ) {
        CommandCenterEightSection(
            state = state,
            onOpenSimulation = onOpenSimulation,
            onOpenBuild = onOpenBuild,
            onOpenVerificationReport = onOpenVerificationReport,
        )
        Spacer(Modifier.height(28.dp))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun CommandCenterEightPreview() {
    CommandCenterEightScreen()
}
