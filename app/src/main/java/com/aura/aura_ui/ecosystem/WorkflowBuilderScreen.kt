package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraSwitch

/**
 * Workflow Builder: visual step list (Trigger / Condition / Action / AI /
 * Approval / Result), add / remove / reorder, save / duplicate / enable /
 * disable, run with cancel, execution history, honest failure + retry.
 * Natural language proposes a workflow; it is saved only after your approval.
 * Scheduled triggers are NOT CONFIGURED here — Intelligence routines own
 * scheduling; workflows start manually.
 */
@Composable
fun WorkflowBuilderScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val workflows by EcosystemStore.workflows.collectAsStateWithLifecycle()
    val runs by EcosystemStore.runs.collectAsStateWithLifecycle()

    var editing by remember { mutableStateOf<EcoWorkflow?>(null) }
    var proposal by remember { mutableStateOf<EcoWorkflow?>(null) }
    var nlRequest by remember { mutableStateOf("") }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var approvalRequest by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    val now = System.currentTimeMillis()

    // Leaving and re-entering this screen must not strand a run that is
    // waiting for approval: re-show its dialog from the real run record.
    LaunchedEffect(runs) {
        if (approvalRequest == null) {
            val waiting = runs.firstOrNull {
                it.status == WorkflowRunStatus.AWAITING_APPROVAL.name &&
                    WorkflowEngine.isAwaitingApproval(it.id)
            }
            if (waiting != null) {
                val title = waiting.log.lastOrNull {
                    it.startsWith("Waiting for your approval:")
                }?.removePrefix("Waiting for your approval:")?.trim()
                    ?: waiting.workflowName
                approvalRequest = Triple(
                    waiting.id,
                    title,
                    "This run is paused at an approval step.",
                )
            }
        }
    }

    fun startRun(workflow: EcoWorkflow) {
        WorkflowEngine.start(context, workflow) { runId, title, detail ->
            approvalRequest = Triple(runId, title, detail)
        }
    }

    EcoScreen(
        title = "Workflow Builder",
        subtitle = "Steps Iris runs in order — approvals where it matters.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    EcoTitle("Describe a workflow")
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "Iris proposes the steps. Nothing is saved or run until you approve.",
                        dim = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    EcoTextField(
                        nlRequest,
                        { nlRequest = it },
                        "e.g. Research phone prices, summarise, save a note",
                        singleLine = false,
                        minLines = 2,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoPrimaryButton("Propose workflow", enabled = nlRequest.isNotBlank()) {
                            proposal = EcosystemLogic.proposeWorkflow(
                                nlRequest.trim(),
                                System.currentTimeMillis(),
                            )
                        }
                        EcoButton("New blank") {
                            val nowMs = System.currentTimeMillis()
                            editing = EcoWorkflow(
                                id = EcosystemStore.newId(),
                                name = "",
                                steps = listOf(
                                    WorkflowStep(
                                        EcosystemStore.newId(),
                                        WorkflowStepKind.TRIGGER.name,
                                        "Run manually",
                                        "Started by you",
                                    ),
                                ),
                                createdAtEpochMs = nowMs,
                                updatedAtEpochMs = nowMs,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        proposal?.let { draft ->
            item { EcoSectionLabel("Proposed workflow — review before saving") }
            item {
                EcoCard {
                    Column {
                        EcoTitle(draft.name)
                        Spacer(Modifier.height(8.dp))
                        draft.steps.forEachIndexed { index, step ->
                            EcoBody("${index + 1}. ${step.kind} — ${step.title}", dim = true)
                            if (step.detail.isNotBlank()) {
                                EcoBody(step.detail, dim = true)
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EcoPrimaryButton("Approve & save") {
                                EcosystemStore.saveWorkflow(context, draft)
                                EcosystemStore.audit(
                                    context, "Workflow", "Workflow saved from proposal", draft.name,
                                )
                                proposal = null
                                nlRequest = ""
                            }
                            EcoButton("Edit first") {
                                editing = draft
                                proposal = null
                            }
                            EcoButton("Discard") { proposal = null }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        editing?.let { draft ->
            item { EcoSectionLabel("Edit workflow") }
            item {
                WorkflowEditor(
                    workflow = draft,
                    onChange = { editing = it },
                    onSave = {
                        EcosystemStore.saveWorkflow(context, draft)
                        editing = null
                    },
                    onCancel = { editing = null },
                )
                Spacer(Modifier.height(14.dp))
            }
        }

        item { EcoSectionLabel("Your workflows (${workflows.size})") }
        if (workflows.isEmpty()) {
            item {
                EcoEmptyState(
                    Icons.Outlined.Timeline,
                    "No workflows yet",
                    "Describe one above, or start blank and add steps.",
                )
            }
        }
        items(workflows, key = { it.id }) { workflow ->
            val problems = EcosystemLogic.validateWorkflow(workflow)
            val activeRun = runs.firstOrNull {
                it.workflowId == workflow.id &&
                    (it.status == WorkflowRunStatus.RUNNING.name ||
                        it.status == WorkflowRunStatus.AWAITING_APPROVAL.name)
            }
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(workflow.name.ifBlank { "Untitled workflow" })
                            EcoBody(
                                "${workflow.steps.size} step(s) · " +
                                    "updated ${EcosystemLogic.relativeTime(workflow.updatedAtEpochMs, now)}",
                                dim = true,
                            )
                        }
                        AuraSwitch(
                            checked = workflow.enabled,
                            onCheckedChange = { enabled ->
                                EcosystemStore.saveWorkflow(
                                    context,
                                    workflow.copy(enabled = enabled),
                                )
                            },
                            showStateLabel = true,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    workflow.steps.forEachIndexed { index, step ->
                        EcoBody("${index + 1}. ${step.kind} — ${step.title}", dim = true)
                    }
                    if (problems.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        problems.forEach { EcoBody("⚠ $it") }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (activeRun != null) {
                            EcoButton("Cancel run") { WorkflowEngine.cancel(activeRun.id) }
                        } else {
                            EcoPrimaryButton(
                                "Run",
                                enabled = workflow.enabled && problems.isEmpty(),
                            ) { startRun(workflow) }
                        }
                        EcoButton("Edit") { editing = workflow }
                        EcoButton("Duplicate") {
                            EcosystemStore.duplicateWorkflow(context, workflow.id)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoButton("Delete") { deleteId = workflow.id }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item { EcoSectionLabel("Execution history (${runs.size})") }
        if (runs.isEmpty()) {
            item {
                EcoCard {
                    EcoBody("No runs yet. Run a workflow and its full log appears here.", dim = true)
                }
            }
        }
        items(runs.take(15), key = { it.id }) { run ->
            val workflow = workflows.firstOrNull { it.id == run.workflowId }
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(run.workflowName)
                            EcoBody(
                                "${run.status.lowercase().replace('_', ' ')} · " +
                                    EcosystemLogic.relativeTime(run.startedAtEpochMs, now),
                                dim = true,
                            )
                        }
                        EcoStatusPill(
                            label = run.status.replace('_', ' '),
                            ready = run.status == WorkflowRunStatus.SUCCEEDED.name,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    run.log.takeLast(8).forEach { line ->
                        EcoBody(line, dim = true)
                        Spacer(Modifier.height(3.dp))
                    }
                    if ((run.status == WorkflowRunStatus.FAILED.name ||
                            run.status == WorkflowRunStatus.CANCELLED.name) &&
                        workflow != null && workflow.enabled
                    ) {
                        Spacer(Modifier.height(8.dp))
                        EcoButton("Retry workflow") { startRun(workflow) }
                    }
                    if (run.status == WorkflowRunStatus.RUNNING.name ||
                        run.status == WorkflowRunStatus.AWAITING_APPROVAL.name
                    ) {
                        Spacer(Modifier.height(8.dp))
                        EcoButton("Cancel") { WorkflowEngine.cancel(run.id) }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item {
            EcoCard {
                EcoBody(
                    "Triggers: manual run is ready. Scheduled/background triggers are " +
                        "NOT CONFIGURED in Workflow Builder — use Intelligence routines " +
                        "for time-based automation.",
                    dim = true,
                )
            }
        }
    }

    approvalRequest?.let { (runId, title, detail) ->
        EcoConfirmDialog(
            title = "Approve this step?",
            message = "$title\n\n$detail\n\nNothing after this step runs unless you approve.",
            confirmText = "Approve",
            onConfirm = {
                WorkflowEngine.resolveApproval(runId, true)
                approvalRequest = null
            },
            onDismiss = {
                WorkflowEngine.resolveApproval(runId, false)
                approvalRequest = null
            },
        )
    }
    deleteId?.let { id ->
        EcoConfirmDialog(
            title = "Delete workflow?",
            message = "The workflow is deleted. Its past run history stays.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                EcosystemStore.deleteWorkflow(context, id)
                deleteId = null
            },
            onDismiss = { deleteId = null },
        )
    }
}

@Composable
private fun WorkflowEditor(
    workflow: EcoWorkflow,
    onChange: (EcoWorkflow) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    val problems = EcosystemLogic.validateWorkflow(workflow)
    EcoCard {
        Column {
            EcoTextField(
                workflow.name,
                { onChange(workflow.copy(name = it)) },
                "Workflow name",
            )
            Spacer(Modifier.height(8.dp))
            EcoTextField(
                workflow.description,
                { onChange(workflow.copy(description = it)) },
                "Description (optional)",
            )
            Spacer(Modifier.height(14.dp))
            EcoTitle("Steps")
            Spacer(Modifier.height(8.dp))
            workflow.steps.forEachIndexed { index, step ->
                EcoBody("${index + 1}. ${step.kind}", dim = true)
                Spacer(Modifier.height(6.dp))
                EcoTextField(
                    step.title,
                    { value ->
                        onChange(
                            workflow.copy(
                                steps = workflow.steps.map {
                                    if (it.id == step.id) it.copy(title = value) else it
                                },
                            ),
                        )
                    },
                    "Step title",
                )
                Spacer(Modifier.height(6.dp))
                EcoTextField(
                    step.detail,
                    { value ->
                        onChange(
                            workflow.copy(
                                steps = workflow.steps.map {
                                    if (it.id == step.id) it.copy(detail = value) else it
                                },
                            ),
                        )
                    },
                    when (step.kind) {
                        WorkflowStepKind.ACTION.name -> "Phone command, e.g. open WhatsApp"
                        WorkflowStepKind.AI.name -> "AI prompt — use {previous} for last AI output"
                        WorkflowStepKind.CONDITION.name -> "battery > 50 · online · after 18"
                        else -> "Detail"
                    },
                    singleLine = false,
                    minLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EcoButton("↑", enabled = index > 0) {
                        onChange(
                            workflow.copy(
                                steps = EcosystemLogic.moveStep(workflow.steps, index, -1),
                            ),
                        )
                    }
                    EcoButton("↓", enabled = index < workflow.steps.lastIndex) {
                        onChange(
                            workflow.copy(
                                steps = EcosystemLogic.moveStep(workflow.steps, index, 1),
                            ),
                        )
                    }
                    EcoButton("Remove") {
                        onChange(
                            workflow.copy(steps = workflow.steps.filterNot { it.id == step.id }),
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            EcoBody("Add step:", dim = true)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    WorkflowStepKind.CONDITION,
                    WorkflowStepKind.ACTION,
                    WorkflowStepKind.AI,
                ).forEach { kind ->
                    EcoChip(kind.name.lowercase().replaceFirstChar { it.uppercase() }, false) {
                        onChange(
                            workflow.copy(
                                steps = workflow.steps + WorkflowStep(
                                    EcosystemStore.newId(),
                                    kind.name,
                                    kind.name.lowercase().replaceFirstChar { it.uppercase() },
                                ),
                            ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    WorkflowStepKind.APPROVAL,
                    WorkflowStepKind.RESULT,
                    WorkflowStepKind.TRIGGER,
                ).forEach { kind ->
                    EcoChip(kind.name.lowercase().replaceFirstChar { it.uppercase() }, false) {
                        onChange(
                            workflow.copy(
                                steps = workflow.steps + WorkflowStep(
                                    EcosystemStore.newId(),
                                    kind.name,
                                    kind.name.lowercase().replaceFirstChar { it.uppercase() },
                                ),
                            ),
                        )
                    }
                }
            }

            if (problems.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                problems.forEach { EcoBody("⚠ $it") }
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EcoPrimaryButton("Save workflow", enabled = problems.isEmpty(), onClick = onSave)
                EcoButton("Cancel", onClick = onCancel)
            }
        }
    }
}
