package com.aura.aura_ui.adaptive

/**
 * AURA 9.0 — Adaptive Intelligence: shared vocabulary.
 *
 * Hard rules for this whole package:
 *  - Pipeline: Execution -> Verification -> Feedback -> Pattern ->
 *    Improvement Proposal -> User Approval -> Updated Config.
 *    A proposal NEVER changes configuration without explicit user approval.
 *  - The app NEVER silently rewrites its own production source code.
 *    Code changes exist only as reviewable proposal / patch TEXT.
 *  - Verified facts, user preferences, assumptions and AI conclusions are
 *    always labelled separately ([ClaimLabel]); they are never merged.
 *  - Unverified work is never reported as complete.
 *  - Credentials / secrets are never stored here and never exposed.
 *  - Estimates always carry assumptions + uncertainty; never a guarantee.
 *  - An agent can never grant itself permission ([AgentScope] checks).
 *
 * Everything is pure, local and deterministic so it is unit-testable and
 * does not depend on any parallel feature package.
 */

/** How a statement is known. Kept distinct everywhere it is shown. */
enum class ClaimLabel { VERIFIED_FACT, USER_PREFERENCE, ASSUMPTION, AI_CONCLUSION }

data class LabelledClaim(
    val text: String,
    val label: ClaimLabel,
    val source: String = "",
    val confidence: Double = 0.0, // 0..1, meaningful mainly for AI_CONCLUSION
) {
    init { require(confidence in 0.0..1.0) { "confidence must be 0..1" } }
    fun render(): String = "[${label.name}] $text" +
        if (source.isNotBlank()) " (source: $source)" else ""
}

enum class OutcomeStatus { SUCCEEDED, FAILED, PARTIAL, CANCELLED, UNVERIFIED }

/** One executed task's verified (or explicitly unverified) outcome. */
data class TaskOutcome(
    val id: String,
    val taskKind: String,
    val toolOrAgent: String,
    val status: OutcomeStatus,
    val verified: Boolean,
    val durationMs: Long = 0L,
    val errorSignature: String = "",
    val userFeedback: Int = 0, // -1 negative, 0 none, +1 positive
    val stepsTaken: Int = 0,
    val atEpochMs: Long = 0L,
) {
    init { require(userFeedback in -1..1) { "userFeedback must be -1, 0 or 1" } }
    /** A task only counts as done when it succeeded AND was verified. */
    val countsAsComplete: Boolean get() = status == OutcomeStatus.SUCCEEDED && verified
}

enum class PatternKind {
    REPEATED_ERROR, SUCCESSFUL_WORKFLOW, INEFFICIENT_PATTERN,
    BETTER_TOOL_SELECTION, NEGATIVE_FEEDBACK_CLUSTER,
}

data class DetectedPattern(
    val id: String,
    val kind: PatternKind,
    val summary: String,
    val evidenceOutcomeIds: List<String>,
    val occurrences: Int,
    val claim: LabelledClaim,
)

enum class ProposalStatus { PENDING_APPROVAL, APPROVED, REJECTED, APPLIED, ROLLED_BACK }

/**
 * An improvement proposal. [configChanges] is only a description of what
 * WOULD change; applying requires [ProposalStatus.APPROVED] first, and the
 * gate is enforced in [AdaptiveEngine.applyProposal].
 */
data class ImprovementProposal(
    val id: String,
    val title: String,
    val rationale: String,
    val basedOnPatternIds: List<String>,
    val configChanges: Map<String, String>,
    val expectedBenefit: String,
    val risk: String,
    val status: ProposalStatus = ProposalStatus.PENDING_APPROVAL,
    val createdAtEpochMs: Long = 0L,
    val decidedAtEpochMs: Long = 0L,
)

/** Versioned adaptive configuration; every version is kept for rollback. */
data class AdaptiveConfigVersion(
    val version: Int,
    val values: Map<String, String>,
    val appliedFromProposalId: String = "",
    val atEpochMs: Long = 0L,
    val note: String = "",
)

enum class PipelineStage {
    EXECUTION, VERIFICATION, FEEDBACK, PATTERN,
    IMPROVEMENT_PROPOSAL, USER_APPROVAL, UPDATED_CONFIG,
}

/** Ordered pipeline definition; a stage may not be skipped. */
object AdaptivePipeline {
    val stages: List<PipelineStage> = PipelineStage.entries.toList()
    fun canAdvance(from: PipelineStage, to: PipelineStage): Boolean =
        stages.indexOf(to) == stages.indexOf(from) + 1
    fun describe(): String = stages.joinToString(" -> ") { it.name }
}
