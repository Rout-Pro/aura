package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Adaptive helpers.
 *
 * Improvement proposals that are measurable, reviewable and reversible,
 * behind a hard approval gate:
 *  - A proposal NEVER changes code, settings or permissions by itself.
 *    There is no "apply silently" path in this API at all.
 *  - Applying requires explicit user approval first; the applied change
 *    records how to roll it back, and rollback restores the prior state.
 *  - Every proposal states how success will be measured, so "improvement"
 *    is checkable instead of vibes.
 */

enum class ProposalKind {
    WORKFLOW_CHANGE, SETTING_CHANGE, PROMPT_CHANGE,
    CODE_PATCH_TEXT, PERMISSION_CHANGE, MODEL_SELECTION,
}

enum class UniversalProposalStatus {
    PENDING_APPROVAL, APPROVED, REJECTED, APPLIED, ROLLED_BACK,
}

/**
 * One improvement proposal. [changeDescription] describes what WOULD
 * change (for code: patch TEXT only — the app never rewrites its own
 * production source silently). [rollbackDescription] is mandatory so
 * every applied change is reversible.
 */
data class UniversalImprovementProposal(
    val id: String,
    val title: String,
    val kind: ProposalKind,
    val rationale: String,
    val changeDescription: String,
    /** How we will know it helped, e.g. "task success rate over 20 runs". */
    val measurementPlan: String,
    val rollbackDescription: String,
    val evidence: List<String> = emptyList(),
    val status: UniversalProposalStatus = UniversalProposalStatus.PENDING_APPROVAL,
    val createdAtEpochMs: Long = 0L,
    val decidedAtEpochMs: Long = 0L,
) {
    init {
        require(measurementPlan.isNotBlank()) {
            "proposal '$id' must state how improvement will be measured"
        }
        require(rollbackDescription.isNotBlank()) {
            "proposal '$id' must state how to roll it back"
        }
    }

    val isReviewable: Boolean
        get() = rationale.isNotBlank() && changeDescription.isNotBlank()

    /** Only the user approves. There is deliberately no auto-approve. */
    fun approveByUser(atEpochMs: Long = 0L): UniversalImprovementProposal? =
        if (status == UniversalProposalStatus.PENDING_APPROVAL) {
            copy(status = UniversalProposalStatus.APPROVED, decidedAtEpochMs = atEpochMs)
        } else null

    fun rejectByUser(atEpochMs: Long = 0L): UniversalImprovementProposal? =
        if (status == UniversalProposalStatus.PENDING_APPROVAL) {
            copy(status = UniversalProposalStatus.REJECTED, decidedAtEpochMs = atEpochMs)
        } else null

    /**
     * Mark applied. Returns null unless the user approved first — this is
     * the approval gate. The caller performs the actual change and must
     * keep [rollbackDescription] executable.
     */
    fun markApplied(): UniversalImprovementProposal? =
        if (status == UniversalProposalStatus.APPROVED) {
            copy(status = UniversalProposalStatus.APPLIED)
        } else null

    fun markRolledBack(): UniversalImprovementProposal? =
        if (status == UniversalProposalStatus.APPLIED) {
            copy(status = UniversalProposalStatus.ROLLED_BACK)
        } else null
}

/** Measured before/after for an applied proposal. */
data class ImprovementMeasurement(
    val proposalId: String,
    val metricLabel: String,
    val beforeValue: Double,
    val afterValue: Double,
    val sampleSize: Int,
    val higherIsBetter: Boolean = true,
) {
    /** Null when the sample is too small to claim anything honestly. */
    val improved: Boolean?
        get() = when {
            sampleSize < MIN_SAMPLE -> null
            higherIsBetter -> afterValue > beforeValue
            else -> afterValue < beforeValue
        }

    fun render(): String = when (improved) {
        null -> "$metricLabel: not enough data yet ($sampleSize samples, need $MIN_SAMPLE)"
        true -> "$metricLabel: improved $beforeValue -> $afterValue ($sampleSize samples)"
        false -> "$metricLabel: did NOT improve $beforeValue -> $afterValue ($sampleSize samples)"
    }

    companion object { const val MIN_SAMPLE: Int = 5 }
}

/**
 * Proposal book: pending queue, decisions, applied/rolled-back history.
 * Nothing in here executes a change; it only guards the gate + record.
 */
class ImprovementProposalBook {
    private val proposals = LinkedHashMap<String, UniversalImprovementProposal>()
    private val measurements = mutableListOf<ImprovementMeasurement>()

    fun submit(proposal: UniversalImprovementProposal): Boolean {
        if (proposals.containsKey(proposal.id)) return false
        // Proposals always enter as PENDING, whatever the caller set.
        proposals[proposal.id] =
            proposal.copy(status = UniversalProposalStatus.PENDING_APPROVAL)
        return true
    }

    fun proposal(id: String): UniversalImprovementProposal? = proposals[id]
    fun pending(): List<UniversalImprovementProposal> =
        proposals.values.filter { it.status == UniversalProposalStatus.PENDING_APPROVAL }
    fun all(): List<UniversalImprovementProposal> = proposals.values.toList()

    fun approve(id: String, atEpochMs: Long = 0L): Boolean {
        val updated = proposals[id]?.approveByUser(atEpochMs) ?: return false
        proposals[id] = updated
        return true
    }

    fun reject(id: String, atEpochMs: Long = 0L): Boolean {
        val updated = proposals[id]?.rejectByUser(atEpochMs) ?: return false
        proposals[id] = updated
        return true
    }

    /** False unless approved — the gate. Caller then performs the change. */
    fun markApplied(id: String): Boolean {
        val updated = proposals[id]?.markApplied() ?: return false
        proposals[id] = updated
        return true
    }

    fun markRolledBack(id: String): Boolean {
        val updated = proposals[id]?.markRolledBack() ?: return false
        proposals[id] = updated
        return true
    }

    fun recordMeasurement(measurement: ImprovementMeasurement) {
        measurements += measurement
    }

    fun measurementsFor(proposalId: String): List<ImprovementMeasurement> =
        measurements.filter { it.proposalId == proposalId }
}
