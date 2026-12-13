package com.aura.aura_ui.personal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoConfirmDialog
import com.aura.aura_ui.ecosystem.EcoDeleteIcon
import com.aura.aura_ui.ecosystem.EcoEmptyState
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoSectionLabel
import com.aura.aura_ui.ecosystem.EcoStatusPill
import com.aura.aura_ui.ecosystem.EcoTextField
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.intelligence.RoutineRunner
import com.aura.aura_ui.intelligence.RoutineScheduler
import com.aura.aura_ui.intelligence.SmartRoutine
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

// ============================================================================
// ROUTINES & TOOLS (v18) — one screen for one-line macros and tool
// proposals. Macros are SmartRoutines in IntelligenceStore (the existing
// store/engine); proposals are drafts that become routines only through
// MacroCommands.approve — the same approval gate voice uses. Professional
// English UI, frosted liquid glass, nothing oversized.
// ============================================================================

@Composable
fun RoutinesToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            IntelligenceStore.hydrate(context)
            MacroStore.hydrate(context)
        }
    }
    val routines by IntelligenceStore.routines.collectAsStateWithLifecycle()
    val proposals by MacroStore.proposals.collectAsStateWithLifecycle()
    val pending = proposals.filter { it.proposalStatus == ProposalStatus.PENDING }
    val decided = proposals.filter { it.proposalStatus != ProposalStatus.PENDING }

    var status by remember { mutableStateOf<String?>(null) }
    var macroInput by remember { mutableStateOf("") }
    var toolInput by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<SmartRoutine?>(null) }
    var runningId by remember { mutableStateOf<String?>(null) }

    AuraScreenScaffold(
        title = "Routines & Tools",
        subtitle = "Many jobs under one name. Say it, and it runs in order.",
        onBack = onBack,
    ) {
        status?.let { line ->
            EcoCard { EcoBody(line) }
            Spacer(Modifier.height(4.dp))
        }

        // ── Create a macro in one line ────────────────────────────────
        EcoSectionLabel("New routine")
        EcoCard {
            Column {
                EcoBody(
                    "Describe it in one line, for example: \"Subah wala routine " +
                        "banao: khabar sunao, WhatsApp kholo, volume badhao\". " +
                        "Add a time (\"subah 7 baje\") and it also runs daily.",
                    dim = true,
                )
                Spacer(Modifier.height(10.dp))
                EcoTextField(
                    value = macroInput,
                    onValueChange = { macroInput = it },
                    placeholder = "Subah wala routine banao: …",
                    singleLine = false,
                    minLines = 2,
                )
                Spacer(Modifier.height(10.dp))
                EcoPrimaryButton(
                    text = "Create routine",
                    enabled = macroInput.isNotBlank(),
                ) {
                    scope.launch {
                        try {
                            status = MacroCommands.tryHandle(context, macroInput)
                                ?: "That could not be understood as a routine. " +
                                    "Try: \"Subah wala routine banao: khabar sunao, volume badhao\"."
                            macroInput = ""
                        } catch (t: Throwable) {
                            if (t is kotlinx.coroutines.CancellationException) throw t
                            status = "Could not create that routine: " +
                                (t.message ?: "unknown error")
                        }
                    }
                }
            }
        }

        // ── Your routines ─────────────────────────────────────────────
        EcoSectionLabel("Your routines")
        if (routines.isEmpty()) {
            EcoEmptyState(
                icon = Icons.Outlined.Repeat,
                title = "No routines yet",
                message = "Create one above, or just say it: \"Subah wala " +
                    "routine banao: khabar sunao, WhatsApp kholo\".",
            )
        } else {
            routines.forEach { routine ->
                EcoCard {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                EcoTitle(routine.name)
                                EcoBody(
                                    routineScheduleLabel(routine) +
                                        " · ${routine.steps.size} steps",
                                    dim = true,
                                )
                            }
                            AuraSwitch(
                                checked = routine.enabled,
                                onCheckedChange = { enabled ->
                                    val updated = routine.copy(enabled = enabled)
                                    IntelligenceStore.saveRoutine(context, updated)
                                    RoutineScheduler.schedule(context, updated)
                                },
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        routine.steps.forEachIndexed { index, step ->
                            EcoBody(
                                "${index + 1}. ${step.text}" +
                                    if (step.consequential) {
                                        "  (asks you before sending)"
                                    } else {
                                        ""
                                    },
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EcoButton(
                                text = if (runningId == routine.id) {
                                    "Running…"
                                } else {
                                    "Run now"
                                },
                                enabled = routine.enabled && runningId == null,
                            ) {
                                runningId = routine.id
                                scope.launch {
                                    try {
                                        status = RoutineRunner.runNow(
                                            context, routine, stopOnFailure = true,
                                        )
                                    } catch (t: Throwable) {
                                        if (t is kotlinx.coroutines.CancellationException) throw t
                                        status = "Routine failed: ${t.message ?: "unknown error"}"
                                    } finally {
                                        runningId = null
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            EcoDeleteIcon { deleteTarget = routine }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        // ── Draft a tool (proposal) ───────────────────────────────────
        EcoSectionLabel("New tool proposal")
        EcoCard {
            Column {
                EcoBody(
                    "Ask for a job Iris has no ready command for. Iris drafts " +
                        "a small plan from its existing safe actions — no new " +
                        "code is written or run. Nothing happens until you " +
                        "review and approve the proposal below.",
                    dim = true,
                )
                Spacer(Modifier.height(10.dp))
                EcoTextField(
                    value = toolInput,
                    onValueChange = { toolInput = it },
                    placeholder = "Tool banao jo subah weather aur khabar sunaye",
                    singleLine = false,
                    minLines = 2,
                )
                Spacer(Modifier.height(10.dp))
                EcoPrimaryButton(
                    text = "Draft proposal",
                    enabled = toolInput.isNotBlank(),
                ) {
                    val goal = toolInput.removePrefix("Tool banao jo ")
                        .removePrefix("tool banao jo ")
                    val proposal = ToolProposalComposer.compose(
                        goal = goal,
                        id = UUID.randomUUID().toString(),
                        nowEpochMs = System.currentTimeMillis(),
                    )
                    status = if (proposal == null) {
                        "That job could not be turned into safe steps, so no " +
                            "proposal was drafted. Break it into small steps, " +
                            "for example: \"weather batao aur khabar sunao\"."
                    } else {
                        MacroStore.save(context, proposal)
                        "Proposal drafted below. Review it, then approve or reject — " +
                            "nothing has run yet."
                    }
                    toolInput = ""
                }
            }
        }

        // ── Pending proposals: the review screen ──────────────────────
        if (pending.isNotEmpty()) {
            EcoSectionLabel("Waiting for your approval")
            pending.forEach { proposal ->
                ProposalCard(
                    proposal = proposal,
                    onApprove = { status = MacroCommands.approve(context, proposal) },
                    onReject = { status = MacroCommands.reject(context, proposal) },
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        if (decided.isNotEmpty()) {
            EcoSectionLabel("Past proposals")
            decided.takeLast(5).reversed().forEach { proposal ->
                EcoCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(proposal.title)
                            EcoBody(proposal.goal, dim = true)
                        }
                        EcoStatusPill(
                            label = proposal.proposalStatus.name,
                            ready = proposal.proposalStatus == ProposalStatus.APPROVED,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    deleteTarget?.let { routine ->
        EcoConfirmDialog(
            title = "Delete \"${routine.name}\"?",
            message = "The routine and its schedule will be removed. " +
                "This cannot be undone.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                IntelligenceStore.deleteRoutine(context, routine.id)
                RoutineScheduler.cancel(context, routine.id)
                status = "\"${routine.name}\" deleted."
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }
}

/** The proposal review card: what, permissions, risk — then the decision. */
@Composable
private fun ProposalCard(
    proposal: ToolProposal,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    EcoCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    EcoTitle(proposal.title)
                    EcoBody("You asked: \"${proposal.goal}\"", dim = true)
                }
                EcoStatusPill(label = "PENDING", ready = false)
            }
            Spacer(Modifier.height(10.dp))
            ProposalHeading("What it will do")
            proposal.steps.forEachIndexed { index, step ->
                EcoBody(
                    "${index + 1}. ${step.text}" +
                        if (step.consequential) "  (asks you before sending)" else "",
                )
            }
            if (proposal.scheduled) {
                EcoBody(
                    "Runs daily at ${routineTimeLabel(proposal.hour, proposal.minute)} " +
                        "once approved.",
                    dim = true,
                )
            }
            if (proposal.unmapped.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                ProposalHeading("Not included")
                proposal.unmapped.forEach { EcoBody("• $it", dim = true) }
            }
            Spacer(Modifier.height(8.dp))
            ProposalHeading("Permissions it needs")
            proposal.permissions.forEach { EcoBody("• $it") }
            Spacer(Modifier.height(8.dp))
            ProposalHeading("Risk & limits")
            proposal.risks.forEach { EcoBody("• $it", dim = true) }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EcoPrimaryButton(text = "Approve", onClick = onApprove)
                EcoButton(text = "Reject", onClick = onReject)
            }
            Spacer(Modifier.height(6.dp))
            EcoBody(
                "Approving creates a routine with exactly these steps. " +
                    "Rejecting creates nothing.",
                dim = true,
            )
        }
    }
}

@Composable
private fun ProposalHeading(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.4.sp,
        ),
        color = LiquidGlass.InkFaint,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

internal fun routineScheduleLabel(routine: SmartRoutine): String =
    if (routine.scheduled) {
        "Daily at ${routineTimeLabel(routine.hour, routine.minute)}"
    } else {
        "Runs when you say its name"
    }

internal fun routineTimeLabel(hour: Int, minute: Int): String {
    val h12 = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    val suffix = if (hour < 12) "AM" else "PM"
    return "%d:%02d %s".format(h12, minute, suffix)
}

