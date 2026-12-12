package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Reasoning & Decision Support (pure logic).
 *
 * A decision record keeps the proposed decision next to its evidence,
 * assumptions, risks, alternatives and confidence, so a prediction is never
 * presented as a fact. Outcome verification closes the loop afterwards.
 */

const val PREDICTION_NOT_FACT_LABEL: String =
    "Prediction / estimate — not a fact. Confidence and assumptions are shown; " +
        "the real outcome must be verified afterwards."

data class DecisionRecord(
    val id: String,
    val proposedDecision: String,
    val evidence: List<String> = emptyList(),
    val assumptions: List<String> = emptyList(),
    val risks: List<String> = emptyList(),
    val alternatives: List<String> = emptyList(),
    /** 0..1. Low confidence must be shown, not hidden. */
    val confidence: Double,
    var approvedByUser: Boolean? = null,
    val createdAtMs: Long = 0L,
    var outcomeNote: String? = null,
    var outcomeVerified: Boolean = false,
    var predictionMatched: Boolean? = null
) {
    val uncertainty: Double get() = (1.0 - confidence.coerceIn(0.0, 1.0))

    fun uncertaintyLabel(): String = when {
        confidence >= 0.85 -> "Low uncertainty (still a prediction, not a fact)"
        confidence >= 0.60 -> "Moderate uncertainty — prediction, not fact"
        else -> "HIGH UNCERTAINTY — prediction, not fact; verify before acting"
    }
}

data class Scenario(
    val id: String,
    val name: String,
    val assumptions: List<String> = emptyList(),
    val expectedOutcome: String,
    val upside: Int, // 1..5
    val riskLevel: Int, // 1..5
    /** Honest default: unknown costs are NOT CONFIGURED, never invented. */
    val costEstimate: String = "NOT CONFIGURED"
)

data class ScenarioRanking(
    val rankedScenarioIds: List<String>,
    val scores: Map<String, Int>,
    val label: String = PREDICTION_NOT_FACT_LABEL
)

object DecisionEngine {

    /**
     * Acting gate: a decision with stated risks needs explicit user approval.
     * A decision with no evidence at all is never auto-actionable.
     */
    fun canAct(record: DecisionRecord): GuardDecision {
        if (record.evidence.isEmpty()) {
            return GuardDecision(false, "No evidence recorded — gather evidence first")
        }
        if (record.risks.isNotEmpty() && record.approvedByUser != true) {
            return GuardDecision(false, "Risks present and user has not approved")
        }
        if (record.approvedByUser == false) {
            return GuardDecision(false, "User rejected this decision")
        }
        return GuardDecision(true, "Decision may proceed (${record.uncertaintyLabel()})")
    }

    /** Scenario comparison: score = upside - risk. A ranking, not a prophecy. */
    fun compareScenarios(scenarios: List<Scenario>): ScenarioRanking {
        val scores = scenarios.associate {
            it.id to (it.upside.coerceIn(1, 5) - it.riskLevel.coerceIn(1, 5))
        }
        val ranked = scenarios.sortedWith(
            compareByDescending<Scenario> { scores[it.id] ?: 0 }
                .thenBy { it.riskLevel }
                .thenBy { it.name }
        ).map { it.id }
        return ScenarioRanking(ranked, scores)
    }

    /** Outcome verification: records what actually happened vs the prediction. */
    fun verifyOutcome(
        record: DecisionRecord,
        actualOutcome: String,
        predictionMatched: Boolean
    ): GuardDecision {
        if (actualOutcome.isBlank()) {
            return GuardDecision(false, "Actual outcome is empty — nothing to verify against")
        }
        record.outcomeNote = actualOutcome
        record.predictionMatched = predictionMatched
        record.outcomeVerified = true
        return GuardDecision(
            true,
            if (predictionMatched) "Outcome verified: prediction matched"
            else "Outcome verified: prediction did NOT match — recorded honestly"
        )
    }

    fun summaryLines(record: DecisionRecord): List<String> = listOf(
        "Proposed decision: ${record.proposedDecision}",
        "Confidence: ${"%.2f".format(record.confidence.coerceIn(0.0, 1.0))} " +
            "(uncertainty ${"%.2f".format(record.uncertainty)}) — ${record.uncertaintyLabel()}",
        "Evidence: ${if (record.evidence.isEmpty()) "none recorded" else record.evidence.joinToString("; ")}",
        "Assumptions: ${if (record.assumptions.isEmpty()) "none recorded" else record.assumptions.joinToString("; ")}",
        "Risks: ${if (record.risks.isEmpty()) "none recorded" else record.risks.joinToString("; ")}",
        "Alternatives: ${if (record.alternatives.isEmpty()) "none recorded" else record.alternatives.joinToString("; ")}",
        "User approval: ${record.approvedByUser ?: "pending"}",
        "Outcome: ${record.outcomeNote ?: "not verified yet"}"
    )
}
