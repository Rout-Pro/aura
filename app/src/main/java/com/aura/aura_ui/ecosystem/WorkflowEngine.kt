package com.aura.aura_ui.ecosystem

import android.content.Context
import com.aura.aura_ui.agent.commands.NaturalCommandExecutor
import com.aura.aura_ui.intelligence.PredictiveWorkflow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

/**
 * Workflow execution: steps run in order on the existing engines —
 * ACTION through [NaturalCommandExecutor] (its confirmation rules still
 * apply), AI through [EcosystemAi], CONDITION evaluated locally,
 * APPROVAL waits for the user's explicit tap in the UI, RESULT saves/shows.
 *
 * Runs are cancellable, every run is recorded in history, and a failed step
 * stops the run with an honest report (retry re-runs the whole workflow).
 * Scheduled/background triggers are NOT CONFIGURED here — routines in the
 * Intelligence layer own scheduling; workflows start manually.
 */
object WorkflowEngine {

    /** An approval nobody answers must not hang the run forever. */
    const val APPROVAL_TIMEOUT_MS: Long = 10 * 60 * 1_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val jobs = ConcurrentHashMap<String, Job>()

    /** Approval requests waiting for the user: runId → step title. */
    private val approvals = ConcurrentHashMap<String, (Boolean) -> Unit>()

    fun isRunning(runId: String): Boolean = jobs[runId]?.isActive == true

    /** True only while a live run is actually waiting on the user. */
    fun isAwaitingApproval(runId: String): Boolean = approvals.containsKey(runId)

    fun cancel(runId: String) {
        jobs[runId]?.cancel()
        approvals.remove(runId)?.invoke(false)
    }

    /** Called by the UI when the user approves or rejects a waiting step. */
    fun resolveApproval(runId: String, approved: Boolean) {
        approvals.remove(runId)?.invoke(approved)
    }

    /**
     * Start [workflow]. [onApprovalNeeded] is invoked on the main thread
     * context of the caller scope when an APPROVAL step is reached; the UI
     * shows a dialog and calls [resolveApproval].
     */
    fun start(
        context: Context,
        workflow: EcoWorkflow,
        onApprovalNeeded: (runId: String, stepTitle: String, detail: String) -> Unit,
    ): WorkflowRun {
        val app = context.applicationContext
        EcosystemStore.hydrate(app)
        val run = WorkflowRun(
            id = EcosystemStore.newId(),
            workflowId = workflow.id,
            workflowName = workflow.name,
            status = WorkflowRunStatus.RUNNING.name,
            startedAtEpochMs = System.currentTimeMillis(),
            log = listOf("Started \"${workflow.name}\""),
        )
        EcosystemStore.saveRun(app, run)
        EcosystemStore.audit(app, "Workflow", "Run started", workflow.name)

        val job = scope.launch {
            execute(app, workflow, run, onApprovalNeeded)
        }
        jobs[run.id] = job
        job.invokeOnCompletion { jobs.remove(run.id) }
        return run
    }

    private suspend fun execute(
        context: Context,
        workflow: EcoWorkflow,
        initialRun: WorkflowRun,
        onApprovalNeeded: (String, String, String) -> Unit,
    ) {
        var run = initialRun
        var finished = false
        fun log(line: String) {
            run = run.copy(log = run.log + line)
            EcosystemStore.saveRun(context, run)
        }
        fun finish(status: WorkflowRunStatus, line: String) {
            // Cancel can race the approval resume; the first finish wins so
            // a cancelled run is never overwritten by a second verdict.
            if (finished) return
            finished = true
            approvals.remove(run.id)
            run = run.copy(
                status = status.name,
                finishedAtEpochMs = System.currentTimeMillis(),
                log = run.log + line,
            )
            EcosystemStore.saveRun(context, run)
            EcosystemStore.audit(
                context, "Workflow", "Run ${status.name.lowercase()}",
                workflow.name,
                outcome = if (status == WorkflowRunStatus.SUCCEEDED) "ok" else "not completed",
            )
        }

        var lastAiOutput = ""
        try {
            // An empty workflow "succeeding" would be a fake success; the
            // builder validates too, but the engine never trusts callers.
            val problems = EcosystemLogic.validateWorkflow(workflow)
            if (problems.isNotEmpty()) {
                finish(
                    WorkflowRunStatus.FAILED,
                    "Not run: " + problems.joinToString(" "),
                )
                return
            }
            for ((index, step) in workflow.steps.withIndex()) {
                currentCoroutineContext().ensureActive()
                val kind = runCatching { WorkflowStepKind.valueOf(step.kind) }
                    .getOrNull()
                if (kind == null) {
                    // Unknown kinds fail loudly; silently treating them as
                    // RESULT would report a step done that never ran.
                    finish(
                        WorkflowRunStatus.FAILED,
                        "Step ${index + 1} has an unknown kind \"${step.kind}\" — edit the workflow and retry.",
                    )
                    return
                }
                when (kind) {
                    WorkflowStepKind.TRIGGER -> log("Trigger: ${step.title} — ${step.detail}")
                    WorkflowStepKind.CONDITION -> {
                        val device = DeviceIntelligence.snapshot(context)
                        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                        val (ok, why) = EcosystemLogic.evaluateCondition(
                            step.detail, device.batteryPercent, hour, device.isOnline,
                        )
                        log("Condition \"${step.title}\": $why")
                        if (!ok) {
                            finish(WorkflowRunStatus.FAILED, "Stopped at step ${index + 1}: condition not met.")
                            return
                        }
                    }
                    WorkflowStepKind.APPROVAL -> {
                        run = run.copy(status = WorkflowRunStatus.AWAITING_APPROVAL.name)
                        EcosystemStore.saveRun(context, run)
                        log("Waiting for your approval: ${step.title}")
                        val approved = withTimeoutOrNull(APPROVAL_TIMEOUT_MS) {
                            kotlinx.coroutines.suspendCancellableCoroutine<Boolean> { cont ->
                                approvals[run.id] = { decision ->
                                    if (cont.isActive) {
                                        cont.resumeWith(Result.success(decision))
                                    }
                                }
                                cont.invokeOnCancellation { approvals.remove(run.id) }
                                onApprovalNeeded(run.id, step.title, step.detail)
                            }
                        }
                        if (approved == null) {
                            finish(
                                WorkflowRunStatus.CANCELLED,
                                "No approval within ${APPROVAL_TIMEOUT_MS / 60_000} minutes for step ${index + 1}, so the run stopped. Nothing after it ran.",
                            )
                            return
                        }
                        if (!approved) {
                            finish(WorkflowRunStatus.CANCELLED, "You did not approve step ${index + 1}. Nothing after it ran.")
                            return
                        }
                        run = run.copy(status = WorkflowRunStatus.RUNNING.name)
                        EcosystemStore.saveRun(context, run)
                        log("Approved: ${step.title}")
                    }
                    WorkflowStepKind.AI -> {
                        log("AI step: ${step.title}…")
                        val prompt = if (lastAiOutput.isNotBlank() && "{previous}" in step.detail) {
                            step.detail.replace("{previous}", lastAiOutput.take(3_000))
                        } else {
                            step.detail
                        }
                        when (val result = EcosystemAi.completeText(context, prompt)) {
                            is EcosystemAi.TextResult.Ok -> {
                                lastAiOutput = result.text
                                log("AI (${result.providerLabel}): ${result.text.take(400)}")
                            }
                            is EcosystemAi.TextResult.NotConfigured -> {
                                finish(WorkflowRunStatus.FAILED, "Step ${index + 1} failed: ${result.message}")
                                return
                            }
                            is EcosystemAi.TextResult.Failed -> {
                                finish(WorkflowRunStatus.FAILED, "Step ${index + 1} failed: ${result.message}")
                                return
                            }
                        }
                    }
                    WorkflowStepKind.ACTION -> {
                        log("Action step: ${step.title} — \"${step.detail}\"")
                        val reply = NaturalCommandExecutor.tryHandle(context, step.detail)
                        if (reply == null) {
                            finish(
                                WorkflowRunStatus.FAILED,
                                "Step ${index + 1} failed: \"${step.detail}\" is not a deterministic " +
                                    "phone command Iris can run safely. Edit the step and retry.",
                            )
                            return
                        }
                        // A non-null reply can still be a refusal, a missing
                        // permission or "confirm karo" — none of those is a
                        // completed step, so the run must not claim success.
                        if (!PredictiveWorkflow.verified(reply)) {
                            finish(
                                WorkflowRunStatus.FAILED,
                                "Step ${index + 1} did not complete: $reply",
                            )
                            return
                        }
                        log("Action result: $reply")
                    }
                    WorkflowStepKind.RESULT -> {
                        if (step.detail.contains("note", ignoreCase = true) && lastAiOutput.isNotBlank()) {
                            EcosystemStore.addNote(
                                context,
                                projectId = "",
                                title = workflow.name,
                                body = lastAiOutput,
                                sourceLabel = "Saved by workflow \"${workflow.name}\"",
                            )
                            log("Result saved as a workspace note.")
                        } else {
                            log("Result: ${step.detail.ifBlank { step.title }}")
                            if (lastAiOutput.isNotBlank()) log(lastAiOutput.take(600))
                        }
                    }
                }
            }
            finish(WorkflowRunStatus.SUCCEEDED, "Workflow finished successfully.")
        } catch (cancelled: CancellationException) {
            finish(WorkflowRunStatus.CANCELLED, "Run cancelled. Steps after this point did not run.")
        } catch (t: Throwable) {
            finish(
                WorkflowRunStatus.FAILED,
                "Run failed honestly: ${t.message ?: "unknown error"}. You can retry the workflow.",
            )
        }
    }
}
