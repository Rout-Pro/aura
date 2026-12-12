package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// AURA 8.0 (v9) — Simulation / Scenario Engine.
//
// A simulation here is transparent arithmetic over variables the user (or an
// AI provider) supplied: outcome = Σ value × weight. It is an ESTIMATE for
// comparing options, never a guarantee and never a real-world forecast.
// Every result carries [Simulation8.ESTIMATE_LABEL] so the UI cannot show a
// bare number that looks like a promise.
// ============================================================================

@Serializable
data class SimVariable(
    val name: String,
    /** Current value in whatever unit the user chose (₹, hours, %, …). */
    val value: Double,
    /** How strongly this variable moves the outcome; may be negative. */
    val weight: Double = 1.0,
    val unit: String = "",
    /** Plausible low/high for sensitivity + risk analysis; optional. */
    val lowValue: Double? = null,
    val highValue: Double? = null,
)

@Serializable
data class Scenario8(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val variables: List<SimVariable> = emptyList(),
    val assumptions: List<String> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
data class SimulationRun8(
    val id: String = UUID.randomUUID().toString(),
    val scenarioId: String,
    val scenarioName: String,
    val outcome: Double,
    val outcomeLow: Double,
    val outcomeHigh: Double,
    val riskLevel: String,
    val risks: List<String>,
    val label: String = Simulation8.ESTIMATE_LABEL,
    val ranAtMillis: Long = System.currentTimeMillis(),
)

data class ScenarioComparison8(
    val ranked: List<SimulationRun8>,
    val bestScenarioId: String?,
    val summary: String,
    val label: String = Simulation8.ESTIMATE_LABEL,
)

object Simulation8 {

    /** Shown on every simulation surface. Do not remove or soften. */
    const val ESTIMATE_LABEL: String =
        "Estimate only — based on the variables and assumptions entered. " +
            "This is not a guarantee of what will actually happen."

    /** outcome = Σ value × weight. Plain, inspectable arithmetic. */
    fun outcome(variables: List<SimVariable>): Double =
        variables.sumOf { it.value * it.weight }

    /**
     * Plausible range from each variable's low/high (falling back to ±20% of
     * the value when no range was entered). The ±20% default is itself an
     * assumption and is reported in [riskAnalysis].
     */
    fun outcomeRange(variables: List<SimVariable>): Pair<Double, Double> {
        var low = 0.0
        var high = 0.0
        for (v in variables) {
            val lo = v.lowValue ?: (v.value - kotlin.math.abs(v.value) * 0.2)
            val hi = v.highValue ?: (v.value + kotlin.math.abs(v.value) * 0.2)
            val contributions = listOf(lo * v.weight, hi * v.weight)
            low += contributions.min()
            high += contributions.max()
        }
        return low to high
    }

    fun riskAnalysis(scenario: Scenario8): List<String> {
        val risks = mutableListOf<String>()
        if (scenario.variables.isEmpty()) {
            risks += "No variables entered — the outcome is meaningless until variables are added."
            return risks
        }
        val totalAbsWeight = scenario.variables.sumOf { kotlin.math.abs(it.weight) }
        for (v in scenario.variables) {
            if (totalAbsWeight > 0 && kotlin.math.abs(v.weight) / totalAbsWeight > 0.6) {
                risks += "Outcome depends mostly on '${v.name}' " +
                    "(${((kotlin.math.abs(v.weight) / totalAbsWeight) * 100).toInt()}% of total weight) — " +
                    "if that one input is wrong, the whole estimate is wrong."
            }
            if (v.lowValue == null || v.highValue == null) {
                risks += "'${v.name}' has no low/high range; ±20% was assumed for the range."
            }
            if (v.value * v.weight < 0) {
                risks += "'${v.name}' pulls the outcome down by " +
                    "${"%.2f".format(kotlin.math.abs(v.value * v.weight))}."
            }
        }
        if (scenario.assumptions.isEmpty()) {
            risks += "No assumptions recorded — write down what must stay true for this estimate to hold."
        }
        return risks
    }

    /** Low / Medium / High from range width relative to the outcome size. */
    fun riskLevel(scenario: Scenario8): String {
        if (scenario.variables.isEmpty()) return "Unknown"
        val (low, high) = outcomeRange(scenario.variables)
        val mid = outcome(scenario.variables)
        val spread = high - low
        val scale = maxOf(kotlin.math.abs(mid), 1.0)
        return when {
            spread / scale <= 0.25 -> "Low"
            spread / scale <= 0.75 -> "Medium"
            else -> "High"
        }
    }

    fun run(scenario: Scenario8, nowMillis: Long = System.currentTimeMillis()): SimulationRun8 {
        val (low, high) = outcomeRange(scenario.variables)
        return SimulationRun8(
            scenarioId = scenario.id,
            scenarioName = scenario.name,
            outcome = outcome(scenario.variables),
            outcomeLow = low,
            outcomeHigh = high,
            riskLevel = riskLevel(scenario),
            risks = riskAnalysis(scenario),
            ranAtMillis = nowMillis,
        )
    }

    /**
     * Compare scenarios by estimated outcome. [higherIsBetter] flips the
     * ranking for cost-style simulations. Overlapping ranges are called out:
     * when ranges overlap, the "winner" is not clearly better.
     */
    fun compare(
        scenarios: List<Scenario8>,
        higherIsBetter: Boolean = true,
        nowMillis: Long = System.currentTimeMillis(),
    ): ScenarioComparison8 {
        val runs = scenarios.map { run(it, nowMillis) }
        val ranked = if (higherIsBetter) {
            runs.sortedByDescending { it.outcome }
        } else {
            runs.sortedBy { it.outcome }
        }
        val best = ranked.firstOrNull()
        val second = ranked.getOrNull(1)
        val summary = when {
            best == null -> "No scenarios to compare yet."
            second == null ->
                "'${best.scenarioName}' estimated outcome ${"%.2f".format(best.outcome)} " +
                    "(range ${"%.2f".format(best.outcomeLow)} … ${"%.2f".format(best.outcomeHigh)})."
            else -> {
                val overlap = best.outcomeLow <= second.outcomeHigh &&
                    second.outcomeLow <= best.outcomeHigh
                buildString {
                    append("'${best.scenarioName}' ranks first on estimated outcome ")
                    append("(${"%.2f".format(best.outcome)} vs ${"%.2f".format(second.outcome)}). ")
                    if (overlap) {
                        append("But their plausible ranges overlap, so it is NOT clearly better — ")
                        append("the ranking could flip if inputs move.")
                    } else {
                        append("Its plausible range does not overlap the runner-up, ")
                        append("so the lead is more robust — still an estimate, not a guarantee.")
                    }
                }
            }
        }
        return ScenarioComparison8(
            ranked = ranked,
            bestScenarioId = best?.scenarioId,
            summary = summary,
        )
    }
}

/**
 * In-memory scenario CRUD + run history. Persistence is layered on top by
 * [UniverseStore8]; this class stays pure so it is unit-testable.
 */
class ScenarioRepository8(
    initialScenarios: List<Scenario8> = emptyList(),
    initialHistory: List<SimulationRun8> = emptyList(),
) {
    private val scenarios = LinkedHashMap<String, Scenario8>()
    private val history = mutableListOf<SimulationRun8>()

    init {
        initialScenarios.forEach { scenarios[it.id] = it }
        history += initialHistory
    }

    fun all(): List<Scenario8> = scenarios.values.sortedByDescending { it.updatedAtMillis }
    fun get(id: String): Scenario8? = scenarios[id]
    fun history(): List<SimulationRun8> = history.sortedByDescending { it.ranAtMillis }
    fun historyFor(scenarioId: String): List<SimulationRun8> =
        history.filter { it.scenarioId == scenarioId }.sortedByDescending { it.ranAtMillis }

    /** Create or update. Returns the stored scenario (name trimmed). */
    fun upsert(scenario: Scenario8, nowMillis: Long = System.currentTimeMillis()): Scenario8 {
        val stored = scenario.copy(
            name = scenario.name.trim().ifEmpty { "Untitled scenario" },
            updatedAtMillis = nowMillis,
        )
        scenarios[stored.id] = stored
        return stored
    }

    /** Deep-enough copy with a fresh id, for "what if I change one thing". */
    fun duplicate(id: String, nowMillis: Long = System.currentTimeMillis()): Scenario8? {
        val original = scenarios[id] ?: return null
        val copy = original.copy(
            id = UUID.randomUUID().toString(),
            name = original.name + " (copy)",
            createdAtMillis = nowMillis,
            updatedAtMillis = nowMillis,
        )
        scenarios[copy.id] = copy
        return copy
    }

    fun delete(id: String): Boolean = scenarios.remove(id) != null

    /** Run one scenario and record it in history. Null if id is unknown. */
    fun runAndRecord(id: String, nowMillis: Long = System.currentTimeMillis()): SimulationRun8? {
        val scenario = scenarios[id] ?: return null
        val run = Simulation8.run(scenario, nowMillis)
        history += run
        if (history.size > MAX_HISTORY) {
            history.subList(0, history.size - MAX_HISTORY).clear()
        }
        return run
    }

    companion object {
        const val MAX_HISTORY = 200
    }
}
