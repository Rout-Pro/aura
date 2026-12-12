package com.aura.aura_ui.core6

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// Central Intelligence Core — runs a structured plan end to end.
//
//   request → PlanBuilder → ExecutionPlan
//           → TaskExecutionEngine (queue / dedupe / cancel / checkpoint)
//           → per step: permission gate → DelegationPolicy check →
//             StepRunner (Android: AgentNetwork specialists) →
//             retry with backoff on retryable failure
//           → QA step: VerificationEngine over all outputs
//           → FinalReport (completed vs needs-attention, honest confidence)
//
// Safe recovery: a failed step skips only its dependents; independent steps
// still run. The plan is Completed ONLY when verification passes for every
// step — partial work ends Failed with a report saying exactly what is done
// and what needs attention. Progress is real finished-step counts.
// ============================================================================

/** Result of running one delegated step (specialist → orchestrator). */
sealed interface StepRunResult {
    data class Ok(val output: StepOutput) : StepRunResult
    data class NotConfigured(val message: String) : StepRunResult
    data class Failed(val message: String, val retryable: Boolean = true) : StepRunResult
}

/**
 * Executes one delegated step. The Android implementation (Core6Android)
 * delegates to the existing AgentNetwork specialists; tests use fakes.
 * Implementations must never fabricate output: failure is a result too.
 */
fun interface StepRunner {
    suspend fun run(request: DelegationRequest): StepRunResult
}

/**
 * Asks the user before a consequential step. Returns true only on an
 * explicit yes; no answer / dismissal must return false.
 */
fun interface ApprovalGate {
    suspend fun approve(plan: ExecutionPlan, step: PlanStep): Boolean
}

class CentralIntelligenceCore(
    private val engine: TaskExecutionEngine,
    private val runner: StepRunner,
    private val approvalGate: ApprovalGate,
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    private val stepRetryPolicy: RetryPolicy =
        RetryPolicy(maxAttempts = 2, baseDelayMs = 1_500L, maxDelayMs = 10_000L),
    /** Called on every plan change (persistence + audit in Core6Android). */
    private val onPlanChanged: (ExecutionPlan, Map<String, StepOutput>) -> Unit =
        { _, _ -> },
) {
    private val _currentPlan = MutableStateFlow<ExecutionPlan?>(null)

    /** Live plan with real per-step states — the progress UI source. */
    val currentPlan: StateFlow<ExecutionPlan?> = _currentPlan.asStateFlow()

    private val _lastReport = MutableStateFlow<FinalReport?>(null)
    val lastReport: StateFlow<FinalReport?> = _lastReport.asStateFlow()

    private val _pendingApproval = MutableStateFlow<PlanStep?>(null)

    /** Step currently waiting for the user's permission, if any. */
    val pendingApproval: StateFlow<PlanStep?> = _pendingApproval.asStateFlow()

    /**
     * Execute [plan] (queueing behind any running task). [previousOutputs]
     * carries outputs of already-completed steps when resuming after an
     * interruption or retrying failed steps — completed steps are not
     * re-run (duplicate-action prevention at step level).
     */
    suspend fun execute(
        plan: ExecutionPlan,
        previousOutputs: Map<String, StepOutput> = emptyMap(),
        force: Boolean = false,
    ): FinalReport {
        val validation = PlanBuilder.validate(plan)
        if (!validation.isRunnable) {
            val report = FinalReport(
                planId = plan.id,
                request = plan.request,
                state = PlanState.Failed,
                needsAttention = validation.problems.map {
                    AttentionItem(title = "Plan problem", detail = it)
                },
                confidence = 0.0,
                limitations = listOf("The plan was not run because it is invalid."),
                finishedAtEpochMs = clock(),
            )
            _lastReport.value = report
            return report
        }

        var report: FinalReport? = null
        val submitted = engine.submit(
            id = plan.id,
            dedupeKey = plan.dedupeKey.ifBlank { PlanBuilder.dedupeKey(plan.request) },
            title = plan.request.take(80),
            // The core retries individual steps itself; the engine must not
            // re-run the whole plan behind its back.
            retryPolicy = RetryPolicy(maxAttempts = 1),
            force = force,
            resumeCheckpoint = plan.steps
                .filter { it.state == StepState.Completed }
                .joinToString(",") { it.id },
        ) { _, _, reportCheckpoint ->
            report = runPlan(plan, previousOutputs, reportCheckpoint)
            // Engine summary: honest one-liner from the real report.
            val r = report!!
            "${r.state.name}: ${r.completed.size} step(s) verified, " +
                "${r.needsAttention.size} need attention."
        }

        return when (submitted) {
            is SubmitResult.Accepted -> {
                engine.await(plan.id)
                report ?: FinalReport(
                    planId = plan.id,
                    request = plan.request,
                    state = PlanState.Cancelled,
                    needsAttention = listOf(
                        AttentionItem(
                            title = "Cancelled",
                            detail = "The plan was cancelled before it finished. " +
                                "Completed steps (if any) are in the plan history.",
                            retryable = true,
                        ),
                    ),
                    finishedAtEpochMs = clock(),
                ).also { _lastReport.value = it }
            }
            is SubmitResult.Duplicate -> FinalReport(
                planId = plan.id,
                request = plan.request,
                state = plan.state,
                needsAttention = listOf(
                    AttentionItem(
                        title = "Already ${submitted.existing.state.name.lowercase()}",
                        detail = "The same request is already " +
                            "${submitted.existing.state.name.lowercase()} " +
                            "(task ${submitted.existing.id}); it was not run twice. " +
                            "Wait for it, or retry explicitly to force a re-run.",
                        retryable = false,
                    ),
                ),
                limitations = listOf("Duplicate request prevented — nothing ran."),
                finishedAtEpochMs = clock(),
            ).also { _lastReport.value = it }
            is SubmitResult.Rejected -> FinalReport(
                planId = plan.id,
                request = plan.request,
                state = PlanState.Failed,
                needsAttention = listOf(
                    AttentionItem(title = "Not queued", detail = submitted.reason),
                ),
                finishedAtEpochMs = clock(),
            ).also { _lastReport.value = it }
        }
    }

    /** Cancel the running/queued plan. Completed steps stay completed. */
    suspend fun cancel(planId: String): Boolean = engine.cancel(planId)

    /**
     * Explicit retry after failure/interruption: failed and skipped steps
     * go back to Planned (legal transition), completed steps and their
     * outputs are kept, so nothing consequential runs twice.
     */
    suspend fun retryFailed(
        plan: ExecutionPlan,
        previousOutputs: Map<String, StepOutput>,
    ): FinalReport {
        val reset = plan.copy(
            state = PlanState.Planned,
            finishedAtEpochMs = 0L,
            interruptedNote = "",
            steps = plan.steps.map { step ->
                when (step.state) {
                    StepState.Failed, StepState.Skipped, StepState.Cancelled ->
                        step.copy(
                            state = StepState.Planned,
                            failureMessage = "",
                            outcomeSummary = "",
                        )
                    // A step left Running by a dead process never finished.
                    StepState.Running, StepState.WaitingPermission ->
                        step.copy(state = StepState.Planned, failureMessage = "")
                    else -> step
                }
            },
        )
        return execute(reset, previousOutputs, force = true)
    }

    // ── Plan execution ────────────────────────────────────────────────────

    private suspend fun runPlan(
        initial: ExecutionPlan,
        previousOutputs: Map<String, StepOutput>,
        reportCheckpoint: (String) -> Unit,
    ): FinalReport {
        var plan = initial.copy(
            state = PlanState.Running,
            startedAtEpochMs = if (initial.startedAtEpochMs > 0) {
                initial.startedAtEpochMs
            } else {
                clock()
            },
        )
        val outputs = previousOutputs.toMutableMap()

        fun publish() {
            _currentPlan.value = plan
            onPlanChanged(plan, outputs.toMap())
            reportCheckpoint(
                plan.steps.filter { it.state == StepState.Completed }
                    .joinToString(",") { it.id },
            )
        }

        fun updateStep(step: PlanStep) {
            plan = plan.withStep(step)
            publish()
        }

        publish()
        try {
            val order = PlanBuilder.topologicalOrder(plan).orEmpty()
            for (ordered in order) {
                val step = plan.step(ordered.id) ?: continue
                if (step.state == StepState.Completed) continue // resume: done

                // Dependency gate: a step whose dependency did not complete
                // is skipped, never run on missing inputs.
                val unmet = step.dependsOn.filter { depId ->
                    plan.step(depId)?.state != StepState.Completed
                }
                if (unmet.isNotEmpty() && step.specialist != SpecialistId.QA) {
                    updateStep(
                        step.copy(
                            state = StepState.Skipped,
                            failureMessage = "Skipped because a step it depends on " +
                                "did not complete: " +
                                unmet.joinToString { plan.step(it)?.title ?: it },
                            finishedAtEpochMs = clock(),
                        ),
                    )
                    continue
                }

                if (step.isBlocked) {
                    updateStep(
                        step.copy(
                            state = StepState.Skipped,
                            failureMessage = step.blockedReason,
                            finishedAtEpochMs = clock(),
                        ),
                    )
                    continue
                }

                // Permission gate for consequential steps.
                if (step.permissionNeed == PermissionNeed.UserConfirmation) {
                    plan = plan.copy(state = PlanState.WaitingPermission)
                    updateStep(step.copy(state = StepState.WaitingPermission))
                    _pendingApproval.value = step
                    val approved = try {
                        approvalGate.approve(plan, step)
                    } finally {
                        _pendingApproval.value = null
                    }
                    plan = plan.copy(state = PlanState.Running)
                    if (!approved) {
                        updateStep(
                            step.copy(
                                state = StepState.Skipped,
                                failureMessage = "You did not approve this step. " +
                                    "Nothing was sent/posted/deleted.",
                                finishedAtEpochMs = clock(),
                            ),
                        )
                        continue
                    }
                }

                if (step.specialist == SpecialistId.QA) {
                    updateStep(
                        step.copy(
                            state = StepState.Running,
                            startedAtEpochMs = clock(),
                            attempts = step.attempts + 1,
                        ),
                    )
                    val verification = VerificationEngine.verifyPlan(
                        plan = plan,
                        outputs = outputs,
                        nowEpochMs = clock(),
                    )
                    val workPassed = verification.steps
                        .filter { it.stepId != step.id }
                        .all { it.passed }
                    val qaStep = plan.step(step.id) ?: step
                    if (workPassed) {
                        outputs[step.id] = StepOutput(
                            stepId = step.id,
                            specialist = SpecialistId.QA,
                            text = "All steps verified. Confidence " +
                                "${(verification.confidence * 100).toInt()}%.",
                            providerLabel = "VerificationEngine (on-device)",
                            producedAtEpochMs = clock(),
                        )
                        updateStep(
                            qaStep.copy(
                                state = StepState.Completed,
                                outcomeSummary = "Verification passed for every step.",
                                finishedAtEpochMs = clock(),
                            ),
                        )
                    } else {
                        val problems = verification.steps
                            .filter { !it.passed && it.stepId != step.id }
                            .flatMap { it.problems }
                        updateStep(
                            qaStep.copy(
                                state = StepState.Failed,
                                failureMessage = "Verification did not pass: " +
                                    problems.joinToString(" "),
                                finishedAtEpochMs = clock(),
                            ),
                        )
                    }
                    continue
                }

                // Delegation scope/safety check before any specialist runs.
                val context = step.dependsOn.mapNotNull { outputs[it] }
                val request = DelegationRequest(plan.id, step, context)
                when (val check = DelegationPolicy.check(request)) {
                    is DelegationCheck.Refused -> {
                        updateStep(
                            step.copy(
                                state = StepState.Skipped,
                                failureMessage = check.reason,
                                finishedAtEpochMs = clock(),
                            ),
                        )
                        continue
                    }
                    DelegationCheck.Allowed -> Unit
                }

                runStepWithRetry(step, request) { updated -> updateStep(updated) }
                    ?.let { output -> outputs[step.id] = output }
                publish()
            }
        } catch (cancelled: CancellationException) {
            plan = plan.copy(
                state = PlanState.Cancelled,
                finishedAtEpochMs = clock(),
                steps = plan.steps.map { step ->
                    if (step.state == StepState.Running ||
                        step.state == StepState.WaitingPermission
                    ) {
                        step.copy(
                            state = StepState.Cancelled,
                            failureMessage = "Cancelled while running.",
                            finishedAtEpochMs = clock(),
                        )
                    } else {
                        step
                    }
                },
            )
            _pendingApproval.value = null
            publish()
            val report = buildReport(plan, outputs)
            _lastReport.value = report
            throw cancelled
        }

        val verification = VerificationEngine.verifyPlan(
            plan = plan,
            outputs = outputs,
            nowEpochMs = clock(),
        )
        val finalState = if (verification.verdict == VerificationVerdict.Verified) {
            PlanState.Completed
        } else {
            PlanState.Failed
        }
        plan = plan.copy(state = finalState, finishedAtEpochMs = clock())
        publish()
        val report = buildReport(plan, outputs, verification)
        _lastReport.value = report
        return report
    }

    /** Run one step, retrying retryable failures with backoff. */
    private suspend fun runStepWithRetry(
        step: PlanStep,
        request: DelegationRequest,
        update: (PlanStep) -> Unit,
    ): StepOutput? {
        var current = step
        var attempt = 0
        while (true) {
            attempt += 1
            current = current.copy(
                state = StepState.Running,
                attempts = current.attempts + 1,
                startedAtEpochMs = clock(),
                failureMessage = "",
            )
            update(current)
            when (val result = runner.run(request.copy(step = current))) {
                is StepRunResult.Ok -> {
                    update(
                        current.copy(
                            state = StepState.Completed,
                            outcomeSummary = result.output.text
                                .lineSequence().firstOrNull().orEmpty().take(200),
                            finishedAtEpochMs = clock(),
                        ),
                    )
                    return result.output
                }
                is StepRunResult.NotConfigured -> {
                    update(
                        current.copy(
                            state = StepState.Skipped,
                            failureMessage = result.message,
                            finishedAtEpochMs = clock(),
                        ),
                    )
                    return null
                }
                is StepRunResult.Failed -> {
                    if (result.retryable && stepRetryPolicy.shouldRetry(attempt)) {
                        sleeper(stepRetryPolicy.delayForRetry(attempt))
                        continue
                    }
                    update(
                        current.copy(
                            state = StepState.Failed,
                            failureMessage = result.message +
                                if (attempt > 1) " (after $attempt attempts)" else "",
                            finishedAtEpochMs = clock(),
                        ),
                    )
                    return null
                }
            }
        }
    }

    private fun buildReport(
        plan: ExecutionPlan,
        outputs: Map<String, StepOutput>,
        verification: VerificationReport = VerificationEngine.verifyPlan(
            plan, outputs, clock(),
        ),
    ): FinalReport {
        val verifiedIds = verification.verifiedStepIds
        val completed = plan.steps
            .filter { it.id in verifiedIds }
            .map { step ->
                val summary = step.outcomeSummary.ifBlank {
                    outputs[step.id]?.text?.lineSequence()?.firstOrNull().orEmpty()
                }
                if (summary.isBlank()) step.title else "${step.title} — $summary"
            }
        val attention = plan.steps
            .filter { it.id !in verifiedIds }
            .map { step ->
                val problems = verification.steps
                    .firstOrNull { it.stepId == step.id }?.problems.orEmpty()
                AttentionItem(
                    stepId = step.id,
                    title = step.title,
                    detail = step.failureMessage.ifBlank {
                        problems.joinToString(" ")
                            .ifBlank { "Did not complete (state: ${step.state})." }
                    },
                    retryable = !step.isBlocked &&
                        step.state != StepState.Completed,
                )
            }
        return FinalReport(
            planId = plan.id,
            request = plan.request,
            state = plan.state,
            completed = completed,
            needsAttention = attention,
            confidence = verification.confidence,
            limitations = verification.limitations,
            finishedAtEpochMs = plan.finishedAtEpochMs.ifZero { clock() },
        )
    }

    private fun Long.ifZero(fallback: () -> Long): Long =
        if (this == 0L) fallback() else this
}
