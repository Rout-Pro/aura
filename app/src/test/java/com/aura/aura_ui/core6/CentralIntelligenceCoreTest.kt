package com.aura.aura_ui.core6

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CentralIntelligenceCoreTest {

    private val providers = ProviderAvailability(
        configured = setOf(
            ModelRequirement.AiText,
            ModelRequirement.WebSearch,
            ModelRequirement.ImageGeneration,
            ModelRequirement.OnDevice,
        ),
        labels = mapOf(ModelRequirement.AiText to "Gemini · test"),
    )

    private fun core(
        runner: StepRunner,
        approve: Boolean = true,
    ): CentralIntelligenceCore {
        val engine = TaskExecutionEngine(
            store = InMemoryTaskRecordStore(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            sleeper = { },
        )
        return CentralIntelligenceCore(
            engine = engine,
            runner = runner,
            approvalGate = ApprovalGate { _, _ -> approve },
            sleeper = { },
        )
    }

    private fun okRunner(calls: MutableList<SpecialistId> = mutableListOf()) =
        StepRunner { request ->
            calls += request.step.specialist
            StepRunResult.Ok(
                StepOutput(
                    stepId = request.step.id,
                    specialist = request.step.specialist,
                    text = "Done: ${request.step.instruction}",
                    sources = if (request.step.specialist == SpecialistId.Research) {
                        listOf("Example — https://example.com")
                    } else {
                        emptyList()
                    },
                    providerLabel = "test",
                    producedAtEpochMs = 1L,
                ),
            )
        }

    @Test
    fun `happy path completes only after QA verification`() = runBlocking {
        val calls = mutableListOf<SpecialistId>()
        val core = core(okRunner(calls))
        val plan = PlanBuilder.build(
            "Research karo latest phones phir caption likho",
            nowEpochMs = 0L,
            providers = providers,
        )
        val report = core.execute(plan)
        assertEquals(PlanState.Completed, report.state)
        assertTrue(report.fullyCompleted)
        assertEquals(1.0, report.confidence, 0.001)
        assertEquals(3, report.completed.size) // research + caption + QA
        assertTrue(report.needsAttention.isEmpty())
        // QA is verified by the engine, not delegated to the runner.
        assertEquals(
            listOf(SpecialistId.Research, SpecialistId.Creative),
            calls,
        )
        assertEquals(PlanState.Completed, core.currentPlan.value?.state)
        assertEquals(1.0f, core.currentPlan.value?.progressFraction)
    }

    @Test
    fun `denied permission skips consequential step and its dependents`() = runBlocking {
        val calls = mutableListOf<SpecialistId>()
        val core = core(okRunner(calls), approve = false)
        val plan = PlanBuilder.build(
            "Caption likho phir WhatsApp par bhej do phir torch on karo",
            nowEpochMs = 0L,
            providers = providers,
        )
        val report = core.execute(plan)
        assertEquals(PlanState.Failed, report.state)
        assertFalse(report.fullyCompleted)
        // Caption ran; send was never delegated; torch depended on send.
        assertEquals(listOf(SpecialistId.Creative), calls)
        assertTrue(
            report.needsAttention.any { "did not approve" in it.detail },
        )
        assertTrue(report.confidence < 1.0)
        assertEquals(1, report.completed.size)
    }

    @Test
    fun `blank runner output fails verification and plan is not Completed`() = runBlocking {
        val core = core(
            StepRunner { request ->
                StepRunResult.Ok(
                    StepOutput(
                        stepId = request.step.id,
                        specialist = request.step.specialist,
                        text = "   ",
                    ),
                )
            },
        )
        val plan = PlanBuilder.build("Caption likho", 0L, providers)
        val report = core.execute(plan)
        assertEquals(PlanState.Failed, report.state)
        assertTrue(report.completed.isEmpty())
        assertTrue(report.needsAttention.isNotEmpty())
    }

    @Test
    fun `retryable step failure retries then succeeds`() = runBlocking {
        var attempts = 0
        val core = core(
            StepRunner { request ->
                attempts += 1
                if (attempts == 1) {
                    StepRunResult.Failed("provider busy", retryable = true)
                } else {
                    StepRunResult.Ok(
                        StepOutput(
                            stepId = request.step.id,
                            specialist = request.step.specialist,
                            text = "caption ready",
                        ),
                    )
                }
            },
        )
        val plan = PlanBuilder.build("Caption likho", 0L, providers)
        val report = core.execute(plan)
        assertEquals(PlanState.Completed, report.state)
        assertEquals(2, attempts)
        assertEquals(2, core.currentPlan.value!!.steps[0].attempts)
    }

    @Test
    fun `independent steps still run when a sibling fails`() = runBlocking {
        // Parallel image step does not depend on the caption step.
        val core = core(
            StepRunner { request ->
                if (request.step.specialist == SpecialistId.Creative &&
                    request.step.modelRequirement == ModelRequirement.AiText
                ) {
                    StepRunResult.Failed("AI down", retryable = false)
                } else {
                    StepRunResult.Ok(
                        StepOutput(
                            stepId = request.step.id,
                            specialist = request.step.specialist,
                            text = "done",
                            sources = listOf("Example — https://example.com"),
                            // Image step claims a file that does not exist.
                            filePath = if (
                                request.step.modelRequirement ==
                                ModelRequirement.ImageGeneration
                            ) {
                                "/tmp/does-not-exist-core6.jpg"
                            } else {
                                ""
                            },
                        ),
                    )
                }
            },
        )
        val plan = PlanBuilder.build(
            "Research karo phones phir caption likho phir saath mein image banao",
            nowEpochMs = 0L,
            providers = providers,
        )
        val report = core.execute(plan)
        // Research verified; caption failed; image ran but file missing so
        // unverified. Partial work is reported as such.
        assertEquals(PlanState.Failed, report.state)
        assertEquals(1, report.completed.size)
        assertTrue(report.needsAttention.size >= 2)
    }

    @Test
    fun `blocked NOT CONFIGURED step is skipped with reason not faked`() = runBlocking {
        val calls = mutableListOf<SpecialistId>()
        val core = core(okRunner(calls))
        val plan = PlanBuilder.build(
            "Research karo latest phones",
            nowEpochMs = 0L,
            providers = ProviderAvailability(), // no Tavily key
        )
        val report = core.execute(plan)
        assertEquals(PlanState.Failed, report.state)
        assertTrue(calls.isEmpty()) // runner never invoked for blocked step
        assertTrue(
            report.needsAttention.any { "NOT CONFIGURED" in it.detail },
        )
        assertFalse(report.needsAttention.first().retryable)
    }

    @Test
    fun `same request twice is duplicate-prevented`() = runBlocking {
        val core = core(okRunner())
        val first = PlanBuilder.build("Caption likho", 0L, providers)
        assertEquals(PlanState.Completed, core.execute(first).state)

        val second = PlanBuilder.build("Caption likho", 0L, providers)
        val report = core.execute(second)
        assertTrue(
            report.needsAttention.any { "not run twice" in it.detail },
        )
        assertFalse(report.fullyCompleted)
    }

    @Test
    fun `retry resumes without re-running completed steps`() = runBlocking {
        val calls = mutableListOf<SpecialistId>()
        var captionFails = true
        val core = core(
            StepRunner { request ->
                calls += request.step.specialist
                if (request.step.specialist == SpecialistId.Creative && captionFails) {
                    StepRunResult.Failed("AI down", retryable = false)
                } else {
                    StepRunResult.Ok(
                        StepOutput(
                            stepId = request.step.id,
                            specialist = request.step.specialist,
                            text = "done ${request.step.specialist}",
                            sources = listOf("Example — https://example.com"),
                        ),
                    )
                }
            },
        )
        val plan = PlanBuilder.build(
            "Research karo phones phir caption likho",
            nowEpochMs = 0L,
            providers = providers,
        )
        val firstReport = core.execute(plan)
        assertEquals(PlanState.Failed, firstReport.state)
        val failedPlan = core.currentPlan.value!!
        val outputs = mapOf(
            failedPlan.steps[0].id to StepOutput(
                stepId = failedPlan.steps[0].id,
                specialist = SpecialistId.Research,
                text = "done Research",
                sources = listOf("Example — https://example.com"),
            ),
        )

        captionFails = false
        calls.clear()
        val retryReport = core.retryFailed(failedPlan, outputs)
        assertEquals(PlanState.Completed, retryReport.state)
        // Research was NOT re-run; only the caption step ran again.
        assertEquals(listOf(SpecialistId.Creative), calls)
    }

    @Test
    fun `invalid plan is not run`() = runBlocking {
        val calls = mutableListOf<SpecialistId>()
        val core = core(okRunner(calls))
        val plan = PlanBuilder.build("   ", 0L, providers)
        val report = core.execute(plan)
        assertEquals(PlanState.Failed, report.state)
        assertTrue(calls.isEmpty())
        assertTrue(report.needsAttention.isNotEmpty())
    }
}

class CommandCenterBuilderTest {

    @Test
    fun `snapshot derives from real inputs only`() {
        val now = 10_000L
        val history = listOf(
            TaskRecord(
                "t2", "k2", "Running thing", TaskState.Running,
                createdAtEpochMs = 9_000L,
            ),
            TaskRecord(
                "t1", "k1", "Failed thing", TaskState.Failed,
                failureMessage = "boom",
                createdAtEpochMs = 8_000L,
                finishedAtEpochMs = 8_500L,
            ),
        )
        val state = CommandCenterBuilder.build(
            CommandCenterInputs(
                workingSpecialists = setOf(SpecialistId.Research),
                configuredRequirements = setOf(ModelRequirement.WebSearch),
                taskHistory = history,
                pendingApprovals = listOf("Approve send?"),
                projectProgress = listOf(
                    ProjectProgress("p1", "Channel", totalTasks = 4, completedTasks = 1),
                    ProjectProgress("p2", "Empty", totalTasks = 0, completedTasks = 0),
                ),
                generatedAtEpochMs = now,
            ),
        )
        assertEquals(12, state.agents.size)
        assertEquals(
            listOf(SpecialistId.Research),
            state.activeAgents.map { it.specialist },
        )
        assertEquals(
            SpecialistStatus.NotConfigured,
            state.agents.first { it.specialist == SpecialistId.Coding }.status,
        )
        assertEquals(listOf("t2"), state.runningTasks.map { it.id })
        assertEquals(listOf("t1"), state.failedOps.map { it.id })
        assertEquals(listOf("Approve send?"), state.pendingApprovals)
        assertEquals(0.25f, state.projectProgress[0].fraction)
        // No tasks → no fake percentage.
        assertEquals(null, state.projectProgress[1].fraction)
        assertEquals(now, state.generatedAtEpochMs)
    }
}
