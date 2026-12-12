package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Simulation + Digital Twin, unified model.
 *
 * One model for "what is true now" (digital twin snapshot) vs "what if we
 * change it" (simulation scenario): resources, dependencies, risks,
 * alternatives, historical comparison.
 *
 * Honesty rule: every projected number is an ESTIMATE and must carry its
 * assumptions + uncertainty. Nothing here is a guarantee, and a simulated
 * outcome is never reported as a real result.
 */

/** A labelled estimate. [assumptions] must not be empty. */
data class Estimate(
    val label: String,
    val value: Double,
    val unit: String = "",
    val assumptions: List<String>,
    /** 0..1 — how uncertain this estimate is. */
    val uncertainty: Double = 0.5,
) {
    init {
        require(assumptions.isNotEmpty()) {
            "estimate '$label' must state its assumptions"
        }
        require(uncertainty in 0.0..1.0) { "uncertainty must be 0..1" }
    }

    fun render(): String =
        "ESTIMATE $label: $value$unit (±${(uncertainty * 100).toInt()}% uncertain; " +
            "assumes: ${assumptions.joinToString("; ")})"
}

enum class ResourceKind { TIME, MONEY, BATTERY, STORAGE, COMPUTE, PEOPLE, OTHER }

data class ResourceNeed(
    val kind: ResourceKind,
    val label: String,
    val estimate: Estimate,
    /** What is actually available now, if known (same unit as estimate). */
    val availableNow: Double? = null,
) {
    /** True when known availability covers the estimate. Null = unknown. */
    val covered: Boolean?
        get() = availableNow?.let { it >= estimate.value }
}

data class TwinDependency(
    val label: String,
    /** Id of the thing depended on (project/task/device/person). */
    val dependsOnId: String,
    val satisfiedNow: Boolean,
    val note: String = "",
)

enum class RiskLevel { LOW, MEDIUM, HIGH }

data class TwinRisk(
    val label: String,
    val level: RiskLevel,
    /** 0..1 estimated likelihood — an estimate, labelled as such. */
    val likelihoodEstimate: Double,
    val mitigation: String = "",
) {
    init { require(likelihoodEstimate in 0.0..1.0) { "likelihood must be 0..1" } }
}

/** Snapshot of how things actually are right now (the digital twin). */
data class TwinSnapshot(
    val id: String,
    val subjectLabel: String,
    val facts: List<String> = emptyList(),
    val resources: List<ResourceNeed> = emptyList(),
    val dependencies: List<TwinDependency> = emptyList(),
    val takenAtEpochMs: Long = 0L,
) {
    val unsatisfiedDependencies: List<TwinDependency>
        get() = dependencies.filter { !it.satisfiedNow }

    val uncoveredResources: List<ResourceNeed>
        get() = resources.filter { it.covered == false }
}

/** One "what if" alternative inside a simulation. */
data class SimulationAlternative(
    val id: String,
    val label: String,
    val changes: List<String>,
    val projectedOutcomes: List<Estimate> = emptyList(),
    val resources: List<ResourceNeed> = emptyList(),
    val risks: List<TwinRisk> = emptyList(),
) {
    val highRisks: List<TwinRisk> get() = risks.filter { it.level == RiskLevel.HIGH }
    val uncoveredResources: List<ResourceNeed>
        get() = resources.filter { it.covered == false }
}

/**
 * A simulation: current snapshot vs planned alternatives, with optional
 * historical snapshots for comparison. Pure model — running a real
 * physics/business simulation engine is NOT CONFIGURED on the phone;
 * projections come from the caller/AI and stay labelled estimates.
 */
data class Simulation(
    val id: String,
    val question: String,
    val current: TwinSnapshot,
    val alternatives: List<SimulationAlternative> = emptyList(),
    val history: List<TwinSnapshot> = emptyList(),
    val createdAtEpochMs: Long = 0L,
) {
    /**
     * Rank alternatives by a transparent, deterministic score: fewer
     * high risks and uncovered resources is better. This is a sorting
     * aid, not a decision — the user decides.
     */
    fun rankedAlternatives(): List<SimulationAlternative> =
        alternatives.sortedWith(
            compareBy<SimulationAlternative> { it.highRisks.size }
                .thenBy { it.uncoveredResources.size }
                .thenBy { it.risks.sumOf { r -> r.likelihoodEstimate } }
                .thenBy { it.id }
        )

    /** Fact-level diff between the oldest history snapshot and current. */
    fun historicalComparison(): HistoricalComparison {
        val oldest = history.minByOrNull { it.takenAtEpochMs }
            ?: return HistoricalComparison(emptyList(), emptyList(), emptyList())
        val then = oldest.facts.toSet()
        val now = current.facts.toSet()
        return HistoricalComparison(
            addedFacts = (now - then).sorted(),
            removedFacts = (then - now).sorted(),
            unchangedFacts = (now intersect then).sorted(),
        )
    }

    /** Honest report: current facts vs labelled-estimate projections. */
    fun report(): String = buildString {
        appendLine("Simulation: $question")
        appendLine("Current (${current.subjectLabel}):")
        current.facts.forEach { appendLine("- $it") }
        if (current.unsatisfiedDependencies.isNotEmpty()) {
            appendLine("Blocked by: " +
                current.unsatisfiedDependencies.joinToString { it.label })
        }
        rankedAlternatives().forEach { alt ->
            appendLine("Alternative: ${alt.label}")
            alt.changes.forEach { appendLine("  change: $it") }
            alt.projectedOutcomes.forEach { appendLine("  " + it.render()) }
            alt.highRisks.forEach {
                appendLine("  HIGH RISK: ${it.label}" +
                    if (it.mitigation.isNotBlank()) " — mitigation: ${it.mitigation}" else "")
            }
        }
        appendLine("Note: projections are estimates with stated assumptions, not guarantees.")
    }.trimEnd()
}

data class HistoricalComparison(
    val addedFacts: List<String>,
    val removedFacts: List<String>,
    val unchangedFacts: List<String>,
)
