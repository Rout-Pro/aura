package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Controlled Self-Evolution pipeline (pure logic).
 *
 * ANALYSIS -> ISSUE -> PROPOSAL -> REVIEW -> USER_APPROVAL -> TEST ->
 * REGRESSION -> CONTROLLED_RELEASE -> RELEASED
 *
 * Hard rules:
 * - Production code is NEVER rewritten silently. A patch is reviewable text
 *   until a human approves it and tests + regression pass.
 * - The approval gate is absolute: no user approval, no test/release stage.
 * - A proposal that disables a security control is blocked at review.
 * - Version history keeps a rollback target for every release.
 */

enum class EvolutionStage {
    ANALYSIS, ISSUE, PROPOSAL, REVIEW, USER_APPROVAL, TEST, REGRESSION,
    CONTROLLED_RELEASE, RELEASED, REJECTED, ROLLED_BACK
}

enum class AnalysisKind { CODE_QUALITY, REPEATED_FAILURE, DEPENDENCY, WORKFLOW }

data class AnalysisFinding(
    val kind: AnalysisKind,
    val summary: String,
    val severity: Int // 1 (low) .. 5 (critical)
)

data class PatchProposal(
    val id: String,
    val title: String,
    val rationale: String,
    /** Reviewable diff text. Never applied automatically. */
    val diffText: String,
    val filesTouched: List<String>,
    val beforeSummary: String,
    val afterSummary: String,
    val disablesSecurityControl: Boolean = false
)

data class EvolutionItem(
    val id: String,
    val finding: AnalysisFinding,
    var proposal: PatchProposal? = null,
    var stage: EvolutionStage = EvolutionStage.ANALYSIS,
    var userApproved: Boolean = false,
    var testsPassed: Boolean? = null,
    var regressionPassed: Boolean? = null,
    val versionBefore: String,
    var versionAfter: String? = null
)

data class BeforeAfterComparison(
    val beforeSummary: String,
    val afterSummary: String,
    val filesTouched: List<String>,
    val diffLineCount: Int
)

data class VersionRecord(val version: String, val note: String, val atMs: Long)

class VersionHistory {
    private val records = mutableListOf<VersionRecord>()

    fun record(version: String, note: String, atMs: Long) {
        records.add(VersionRecord(version, note, atMs))
    }

    fun all(): List<VersionRecord> = records.toList()

    /** The version to roll back to: the record before [currentVersion]. */
    fun rollbackTarget(currentVersion: String): VersionRecord? {
        val index = records.indexOfLast { it.version == currentVersion }
        return if (index > 0) records[index - 1] else null
    }
}

object SelfEvolutionPipeline {

    /** There is deliberately no code path that auto-applies a patch. */
    const val AUTO_APPLY_ALLOWED: Boolean = false

    fun requestAutoApply(item: EvolutionItem): GuardDecision = GuardDecision(
        false,
        "Auto-apply is disabled by design: patches need review + user approval + tests"
    )

    fun compareBeforeAfter(proposal: PatchProposal): BeforeAfterComparison =
        BeforeAfterComparison(
            beforeSummary = proposal.beforeSummary,
            afterSummary = proposal.afterSummary,
            filesTouched = proposal.filesTouched,
            diffLineCount = proposal.diffText.lines().size
        )

    /** Explicit user approval. Only valid in the USER_APPROVAL stage. */
    fun approveByUser(item: EvolutionItem): GuardDecision {
        if (item.stage != EvolutionStage.USER_APPROVAL) {
            return GuardDecision(false, "Approval only possible at USER_APPROVAL stage (now ${item.stage})")
        }
        item.userApproved = true
        return GuardDecision(true, "User approval recorded")
    }

    fun reject(item: EvolutionItem, reason: String): GuardDecision {
        if (item.stage == EvolutionStage.RELEASED) {
            return GuardDecision(false, "Released item cannot be rejected; roll back instead")
        }
        item.stage = EvolutionStage.REJECTED
        return GuardDecision(true, "Rejected: $reason")
    }

    /** One gated step forward. Every gate fails closed. */
    fun advance(item: EvolutionItem): GuardDecision {
        val next: EvolutionStage = when (item.stage) {
            EvolutionStage.ANALYSIS -> EvolutionStage.ISSUE
            EvolutionStage.ISSUE -> {
                if (item.proposal == null) {
                    return GuardDecision(false, "No patch proposal written yet")
                }
                EvolutionStage.PROPOSAL
            }
            EvolutionStage.PROPOSAL -> EvolutionStage.REVIEW
            EvolutionStage.REVIEW -> {
                val proposal = item.proposal
                    ?: return GuardDecision(false, "Proposal missing at review")
                if (proposal.disablesSecurityControl) {
                    return GuardDecision(
                        false,
                        "Blocked: proposal disables a security control — never allowed"
                    )
                }
                if (proposal.diffText.isBlank()) {
                    return GuardDecision(false, "Blocked: proposal has no reviewable diff")
                }
                EvolutionStage.USER_APPROVAL
            }
            EvolutionStage.USER_APPROVAL -> {
                if (!item.userApproved) {
                    return GuardDecision(false, "Approval gate: user has not approved this change")
                }
                EvolutionStage.TEST
            }
            EvolutionStage.TEST -> {
                if (item.testsPassed != true) {
                    return GuardDecision(false, "Tests have not passed (result: ${item.testsPassed})")
                }
                EvolutionStage.REGRESSION
            }
            EvolutionStage.REGRESSION -> {
                if (item.regressionPassed != true) {
                    return GuardDecision(
                        false,
                        "Regression checks have not passed (result: ${item.regressionPassed})"
                    )
                }
                EvolutionStage.CONTROLLED_RELEASE
            }
            EvolutionStage.CONTROLLED_RELEASE -> {
                if (!item.userApproved || item.testsPassed != true || item.regressionPassed != true) {
                    return GuardDecision(false, "Release gate: approval/tests/regression incomplete")
                }
                EvolutionStage.RELEASED
            }
            EvolutionStage.RELEASED ->
                return GuardDecision(false, "Already released; use rollback if needed")
            EvolutionStage.REJECTED ->
                return GuardDecision(false, "Rejected items do not advance")
            EvolutionStage.ROLLED_BACK ->
                return GuardDecision(false, "Rolled-back items do not advance")
        }
        item.stage = next
        return GuardDecision(true, "Advanced to $next")
    }

    fun rollback(item: EvolutionItem, history: VersionHistory): GuardDecision {
        if (item.stage != EvolutionStage.RELEASED) {
            return GuardDecision(false, "Only a released change can be rolled back (now ${item.stage})")
        }
        val current = item.versionAfter ?: item.versionBefore
        val target = history.rollbackTarget(current)
            ?: return GuardDecision(false, "No earlier version in history to roll back to")
        item.stage = EvolutionStage.ROLLED_BACK
        return GuardDecision(true, "Rollback target: ${target.version} (${target.note})")
    }

    // ---- Analysis models (inputs are caller-supplied facts, not guesses) ----

    /** Repeated-failure analysis over real failure counts per component. */
    fun repeatedFailureFindings(failuresByComponent: Map<String, Int>, threshold: Int = 3): List<AnalysisFinding> =
        failuresByComponent.filter { it.value >= threshold }
            .map { (component, count) ->
                AnalysisFinding(
                    kind = AnalysisKind.REPEATED_FAILURE,
                    summary = "$component failed $count times (threshold $threshold)",
                    severity = if (count >= threshold * 3) 4 else 3
                )
            }

    /** Dependency analysis: flags dependencies the caller marks outdated. */
    fun dependencyFindings(outdatedDependencies: List<String>): List<AnalysisFinding> =
        outdatedDependencies.map { dep ->
            AnalysisFinding(
                kind = AnalysisKind.DEPENDENCY,
                summary = "Outdated dependency: $dep",
                severity = 2
            )
        }

    /** Code-quality / workflow findings pass through with clamped severity. */
    fun qualityFinding(kind: AnalysisKind, summary: String, severity: Int): AnalysisFinding =
        AnalysisFinding(kind, summary, severity.coerceIn(1, 5))
}
