package com.aura.aura_ui.adaptive

/**
 * Controlled Self-Improvement Workspace.
 *
 * LIMIT (stated in model, docs and UI copy): AURA never silently rewrites
 * its own production source code. Proposed code changes exist only as
 * reviewable proposal / patch TEXT. Nothing is applied without explicit
 * user approval, and even then applying means a human/coordinator builds
 * and ships a new version — this workspace cannot modify the running app.
 */
object SelfImprovementLimits {
    const val NEVER_SILENT_REWRITE =
        "AURA never silently rewrites its own production source code. " +
            "Code changes are proposals/patch text for review only; " +
            "nothing applies without explicit user approval."
    const val APPROVAL_REQUIRED =
        "Every improvement requires user approval before any config change."
}

data class PerformanceAnalysis(
    val totalOutcomes: Int,
    val verifiedSuccessRate: Double, // 0..1, verified successes only
    val failureRate: Double,
    val unverifiedRate: Double,
    val recurringBugs: List<DetectedPattern>,
    val inefficientWorkflows: List<DetectedPattern>,
    val agentPerformance: Map<String, AgentPerf>,
    val claims: List<LabelledClaim>,
)

data class AgentPerf(
    val agent: String, val attempts: Int, val verifiedSuccesses: Int,
    val failures: Int, val avgDurationMs: Long,
) {
    val verifiedSuccessRate: Double
        get() = if (attempts == 0) 0.0 else verifiedSuccesses.toDouble() / attempts
}

/** A proposed code change: TEXT ONLY, never auto-applied. */
data class CodeChangeProposal(
    val id: String,
    val title: String,
    val targetFile: String,
    val patchText: String, // unified-diff-style text for human review
    val rationale: String,
    val risks: String,
    val testPlan: String,
    val status: ProposalStatus = ProposalStatus.PENDING_APPROVAL,
) {
    /** There is deliberately no apply() here. Approval only marks intent. */
    fun renderForReview(): String = buildString {
        appendLine("PROPOSAL (text only, not applied): $title")
        appendLine("File: $targetFile")
        appendLine("Why: $rationale")
        appendLine("Risks: $risks")
        appendLine("Test plan: $testPlan")
        appendLine(SelfImprovementLimits.NEVER_SILENT_REWRITE)
        appendLine("--- patch text ---")
        appendLine(patchText)
    }
}

data class OptimizationPlan(
    val title: String,
    val steps: List<String>,
    val expectedEffect: String,
    val assumptions: List<String>,
    val uncertainty: String,
)

data class BeforeAfterComparison(
    val metric: String,
    val before: String,
    val after: String,
    val verdict: String, // honest: IMPROVED / WORSE / NO_CLEAR_CHANGE / NOT_MEASURED
)

object SelfImprovementWorkspace {

    fun analyze(outcomes: List<TaskOutcome>, patterns: List<DetectedPattern>): PerformanceAnalysis {
        val total = outcomes.size
        fun rate(n: Int) = if (total == 0) 0.0 else n.toDouble() / total
        val agentPerf = outcomes.groupBy { it.toolOrAgent }.mapValues { (agent, hits) ->
            AgentPerf(
                agent = agent, attempts = hits.size,
                verifiedSuccesses = hits.count { it.countsAsComplete },
                failures = hits.count { it.status == OutcomeStatus.FAILED },
                avgDurationMs = if (hits.isEmpty()) 0 else hits.sumOf { it.durationMs } / hits.size,
            )
        }
        return PerformanceAnalysis(
            totalOutcomes = total,
            verifiedSuccessRate = rate(outcomes.count { it.countsAsComplete }),
            failureRate = rate(outcomes.count { it.status == OutcomeStatus.FAILED }),
            unverifiedRate = rate(outcomes.count { !it.verified }),
            recurringBugs = patterns.filter { it.kind == PatternKind.REPEATED_ERROR },
            inefficientWorkflows = patterns.filter { it.kind == PatternKind.INEFFICIENT_PATTERN },
            agentPerformance = agentPerf,
            claims = listOf(
                LabelledClaim(
                    "Based on $total recorded outcomes; unverified results are not counted as success",
                    ClaimLabel.VERIFIED_FACT, source = "task outcomes"),
            ),
        )
    }

    /** Architecture recommendations derived only from observed patterns. */
    fun architectureRecommendations(patterns: List<DetectedPattern>): List<LabelledClaim> =
        patterns.map { p ->
            val text = when (p.kind) {
                PatternKind.REPEATED_ERROR ->
                    "Add a guard/retry or root-cause fix for the repeated error in: ${p.summary}"
                PatternKind.INEFFICIENT_PATTERN ->
                    "Simplify the workflow path for: ${p.summary}"
                PatternKind.BETTER_TOOL_SELECTION ->
                    "Route by default to the more reliable tool: ${p.summary}"
                PatternKind.SUCCESSFUL_WORKFLOW ->
                    "Keep and reuse the proven workflow: ${p.summary}"
                PatternKind.NEGATIVE_FEEDBACK_CLUSTER ->
                    "Ask the user what to change before repeating: ${p.summary}"
            }
            LabelledClaim(text, ClaimLabel.AI_CONCLUSION, source = p.id, confidence = 0.6)
        }

    fun compareBeforeAfter(
        metric: String, beforeValue: Double?, afterValue: Double?,
        higherIsBetter: Boolean = true,
    ): BeforeAfterComparison {
        if (beforeValue == null || afterValue == null) {
            return BeforeAfterComparison(
                metric, beforeValue?.toString() ?: "not measured",
                afterValue?.toString() ?: "not measured", "NOT_MEASURED")
        }
        val delta = afterValue - beforeValue
        val verdict = when {
            kotlin.math.abs(delta) < 1e-9 -> "NO_CLEAR_CHANGE"
            (delta > 0) == higherIsBetter -> "IMPROVED"
            else -> "WORSE"
        }
        return BeforeAfterComparison(metric, beforeValue.toString(), afterValue.toString(), verdict)
    }
}
