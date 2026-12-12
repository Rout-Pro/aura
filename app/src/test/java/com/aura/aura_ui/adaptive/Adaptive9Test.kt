package com.aura.aura_ui.adaptive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Adaptive9Test {

    private fun outcome(
        id: String, kind: String = "open-app", tool: String = "agent-a",
        status: OutcomeStatus = OutcomeStatus.SUCCEEDED, verified: Boolean = true,
        error: String = "", feedback: Int = 0, steps: Int = 0,
    ) = TaskOutcome(id, kind, tool, status, verified,
        errorSignature = error, userFeedback = feedback, stepsTaken = steps)

    // ── Pattern detection ─────────────────────────────────────────────────
    @Test fun `repeated errors become a verified-fact pattern`() {
        val engine = AdaptiveEngine()
        repeat(3) { i ->
            engine.recordOutcome(outcome("o$i", status = OutcomeStatus.FAILED,
                verified = false, error = "tap-missed"))
        }
        val patterns = engine.detectPatterns()
        val repeated = patterns.first { it.kind == PatternKind.REPEATED_ERROR }
        assertEquals(3, repeated.occurrences)
        assertEquals(ClaimLabel.VERIFIED_FACT, repeated.claim.label)
    }

    @Test fun `unverified success never counts as complete or successful workflow`() {
        val engine = AdaptiveEngine()
        repeat(4) { i -> engine.recordOutcome(outcome("u$i", verified = false)) }
        assertTrue(engine.outcomes().none { it.countsAsComplete })
        assertTrue(engine.detectPatterns().none { it.kind == PatternKind.SUCCESSFUL_WORKFLOW })
    }

    @Test fun `better tool selection detected from verified rates`() {
        val engine = AdaptiveEngine()
        repeat(3) { i -> engine.recordOutcome(outcome("a$i", tool = "good")) }
        repeat(3) { i ->
            engine.recordOutcome(outcome("b$i", tool = "bad",
                status = OutcomeStatus.FAILED, verified = false, error = "x$i"))
        }
        val pattern = engine.detectPatterns()
            .first { it.kind == PatternKind.BETTER_TOOL_SELECTION }
        assertTrue(pattern.summary.contains("good"))
        assertEquals(ClaimLabel.AI_CONCLUSION, pattern.claim.label)
    }

    // ── Proposal approval gate ────────────────────────────────────────────
    @Test fun `config never changes without user approval`() {
        val engine = AdaptiveEngine(mapOf("tool.open-app" to "bad"))
        repeat(3) { i ->
            engine.recordOutcome(outcome("e$i", status = OutcomeStatus.FAILED,
                verified = false, error = "tap-missed"))
        }
        val pattern = engine.detectPatterns().first()
        val proposal = engine.proposeFromPattern(
            pattern, mapOf("tool.open-app" to "good"), "fewer failures", "low")

        // Pending: apply must do nothing.
        assertNull(engine.applyProposal(proposal.id))
        assertEquals("bad", engine.currentConfig.values["tool.open-app"])

        // Rejected: still nothing.
        engine.reject(proposal.id)
        assertNull(engine.applyProposal(proposal.id))
        assertEquals("bad", engine.currentConfig.values["tool.open-app"])
    }

    @Test fun `approved proposal applies and rollback restores`() {
        val engine = AdaptiveEngine(mapOf("k" to "old"))
        repeat(3) { i -> engine.recordOutcome(outcome("s$i")) }
        val pattern = engine.detectPatterns()
            .first { it.kind == PatternKind.SUCCESSFUL_WORKFLOW }
        val proposal = engine.proposeFromPattern(
            pattern, mapOf("k" to "new"), "keep what works", "low")
        engine.approve(proposal.id)
        val applied = engine.applyProposal(proposal.id)
        assertNotNull(applied)
        assertEquals("new", engine.currentConfig.values["k"])

        val rolled = engine.rollbackTo(1)
        assertNotNull(rolled)
        assertEquals("old", engine.currentConfig.values["k"])
        assertTrue(engine.configHistory().size >= 3)
    }

    @Test fun `pipeline stages cannot be skipped`() {
        assertTrue(AdaptivePipeline.canAdvance(
            PipelineStage.PATTERN, PipelineStage.IMPROVEMENT_PROPOSAL))
        assertFalse(AdaptivePipeline.canAdvance(
            PipelineStage.PATTERN, PipelineStage.UPDATED_CONFIG))
        assertFalse(AdaptivePipeline.canAdvance(
            PipelineStage.IMPROVEMENT_PROPOSAL, PipelineStage.UPDATED_CONFIG))
    }

    // ── Operations manager ────────────────────────────────────────────────
    @Test fun `task completes only after verification passes`() {
        val ops = OperationsManager()
        ops.add(OpTask("t1", "Long job"))
        ops.start("t1")
        ops.markAwaitingVerification("t1")
        assertEquals(OpTaskStatus.AWAITING_VERIFICATION, ops.task("t1")!!.status)
        assertFalse(ops.task("t1")!!.verifiedComplete)
        ops.verify("t1", passed = false, detail = "output missing")
        assertEquals(OpTaskStatus.FAILED, ops.task("t1")!!.status)

        ops.retry("t1"); ops.start("t1"); ops.markAwaitingVerification("t1")
        ops.verify("t1", passed = true)
        assertEquals(OpTaskStatus.COMPLETE, ops.task("t1")!!.status)
        assertTrue(ops.task("t1")!!.verifiedComplete)
    }

    @Test fun `dependencies block and restart recovery pauses running tasks`() {
        val ops = OperationsManager()
        ops.add(OpTask("a", "First"))
        ops.add(OpTask("b", "Second", dependsOn = listOf("a")))
        ops.start("b")
        assertEquals(OpTaskStatus.BLOCKED, ops.task("b")!!.status)
        ops.start("a")
        val recovered = ops.recoverAfterRestart()
        assertEquals(1, recovered.size)
        assertEquals(OpTaskStatus.PAUSED, ops.task("a")!!.status)
        assertFalse(ops.task("a")!!.verifiedComplete)
    }

    // ── Memory guard + retrieval ──────────────────────────────────────────
    @Test fun `credentials are refused and duplicates detected`() {
        val memory = MemoryExperienceEngine()
        val refused = memory.store(MemoryCategory.KNOWLEDGE, "login",
            "password= hunter2secret")
        assertTrue(refused is MemoryStoreResult.Refused)

        val stored = memory.store(MemoryCategory.PREFERENCE, "Voice", "Warm female voice")
        assertTrue(stored is MemoryStoreResult.Stored)
        val dup = memory.store(MemoryCategory.PREFERENCE, "voice", "warm female voice")
        assertTrue(dup is MemoryStoreResult.Duplicate)
        assertEquals(1, memory.retrieve("warm voice").size)
    }

    @Test fun `memory correction keeps version history and export round-trips`() {
        val memory = MemoryExperienceEngine()
        val stored = memory.store(MemoryCategory.PROJECT, "Aura", "v8 shipped")
            as MemoryStoreResult.Stored
        memory.correct(stored.entry.id, "v9 in progress")
        assertEquals(2, memory.historyOf(stored.entry.id).size)

        val other = MemoryExperienceEngine()
        val report = other.importText(memory.exportText())
        assertEquals(1, report.stored)
        assertEquals(0, report.refused)
    }

    // ── Multi-agent scope check ───────────────────────────────────────────
    @Test fun `agent cannot act outside user-granted scope`() {
        val agents = MultiAgentRegistry9.defaultAgents(setOf("read", "draft"))
        assertEquals(14, agents.size)
        val refused = MultiAgentRegistry9.evaluateHandoff(
            AgentHandoff(SpecialistRole.ORCHESTRATOR, SpecialistRole.AUTOMATION,
                "send message", emptyList(), requestedAction = "send"), agents)
        assertTrue(refused is HandoffDecision.Refused)

        val accepted = MultiAgentRegistry9.evaluateHandoff(
            AgentHandoff(SpecialistRole.ORCHESTRATOR, SpecialistRole.RESEARCH,
                "look up", emptyList(), requestedAction = "read"), agents)
        assertTrue(accepted is HandoffDecision.Accepted)
    }

    @Test fun `selection routes coding to software development`() {
        val agents = MultiAgentRegistry9.defaultAgents(setOf("read"))
        val selection = MultiAgentRegistry9.select("fix this kotlin code bug", agents)
        assertEquals(SpecialistRole.SOFTWARE_DEVELOPMENT, selection.role)
    }

    // ── Predictive labels ─────────────────────────────────────────────────
    @Test fun `delay estimate carries assumptions uncertainty and no guarantee`() {
        val analysis = PredictiveProjectIntelligence.analyze(listOf(
            ProjectTaskInput("1", "Design", doneVerified = true,
                estimatedHours = 2.0, actualHours = 4.0),
            ProjectTaskInput("2", "Build", doneVerified = false,
                dependsOn = listOf("1"), estimatedHours = 6.0,
                missingInfo = listOf("final copy")),
            ProjectTaskInput("3", "Ship", doneVerified = false,
                dependsOn = listOf("2"), estimatedHours = 2.0),
        ))
        assertEquals(33, analysis.progressPercent)
        assertEquals(ClaimLabel.AI_CONCLUSION, analysis.delayRisk.label)
        assertTrue(analysis.delayRisk.assumptions.isNotEmpty())
        assertTrue(analysis.delayRisk.render().contains("not a guarantee"))
        assertTrue(analysis.missingInfo.isNotEmpty())
        assertTrue(analysis.nextActions.isNotEmpty())
    }

    // ── Quality redaction ─────────────────────────────────────────────────
    @Test fun `diagnostic redaction removes secrets emails and numbers`() {
        val raw = "fail token= abc123secret for user@example.com call +91 98765 43210 " +
            "key sk-1234567890abcdef"
        val redacted = DiagnosticRedactor.redact(raw)
        assertFalse(redacted.contains("abc123secret"))
        assertFalse(redacted.contains("user@example.com"))
        assertFalse(redacted.contains("98765"))
        assertFalse(redacted.contains("sk-1234567890abcdef"))
        assertTrue(redacted.contains("[REDACTED]") || redacted.contains("REDACTED"))
    }

    @Test fun `quality issues carry severity fix and test recommendation`() {
        val quality = QualityIntelligence()
        repeat(3) { quality.record(QualitySignal(QualitySignalKind.CRASH, false, "boom $it")) }
        val issue = quality.detectIssues().first()
        assertEquals(Severity.CRITICAL, issue.severity)
        assertTrue(issue.suggestedFix.isNotBlank())
        assertTrue(issue.testRecommendation.isNotBlank())
    }

    // ── Model intelligence + dev helpers ──────────────────────────────────
    @Test fun `unknown pricing is NOT CONFIGURED never invented`() {
        val profile = ModelProfile("provider", "model", configured = false)
        val estimate = ModelIntelligence.estimateCost(profile, 10_000)
        assertEquals(ModelIntelligence.NOT_CONFIGURED, estimate.label)
        assertNull(estimate.estimatedUsd)
        val routing = ModelIntelligence.route("code", listOf(profile))
        assertNull(routing.profile)
    }

    @Test fun `build diagnosis matches known patterns and admits unknown`() {
        val known = DevIntelligence.diagnoseBuildFailure("e: Unresolved reference: foo")
        assertTrue(known.first().likelyCause.contains("import", ignoreCase = true))
        val unknown = DevIntelligence.diagnoseBuildFailure("something odd happened")
        assertTrue(unknown.first().likelyCause.contains("NOT determined"))
    }

    @Test fun `patch proposal is text only with the no-silent-rewrite limit`() {
        val proposal = DevIntelligence.safePatchProposal(
            "p1", "Fix tap", "Foo.kt", "- old\n+ new", "repeated error")
        val rendered = proposal.renderForReview()
        assertTrue(rendered.contains("not applied"))
        assertTrue(rendered.contains("never silently rewrites"))
        assertEquals(ProposalStatus.PENDING_APPROVAL, proposal.status)
    }

    @Test fun `version comparison orders dotted versions`() {
        assertTrue(DevIntelligence.compareVersions("9.0.0", "8.9.9") > 0)
        assertEquals(0, DevIntelligence.compareVersions("9.0", "9.0.0"))
        assertTrue(DevIntelligence.compareVersions("5.0", "9.0") < 0)
    }
}
