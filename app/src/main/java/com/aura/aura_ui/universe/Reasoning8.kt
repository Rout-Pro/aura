package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable

// ============================================================================
// AURA 8.0 (v9) — Advanced Reasoning (universe package, self-contained).
//
// Honesty rules:
//  - Every statement carries a [ClaimKind] label. An assumption or a
//    prediction is NEVER presented as a verified fact.
//  - Decomposition without an AI provider is a plain text heuristic and is
//    labelled as such ([Decomposition.methodLabel]); it does not pretend to
//    "understand" the objective.
//  - Solution ranking is arithmetic over user/AI-supplied scores, shown with
//    the weights used, so the user can disagree with the inputs.
// ============================================================================

/** How much trust a statement deserves. Shown next to the statement in UI. */
@Serializable
enum class ClaimKind(val label: String) {
    VerifiedFact("Verified fact"),
    Assumption("Assumption — not verified"),
    Prediction("Prediction — may not happen"),
    Opinion("Opinion"),
}

@Serializable
data class Claim(
    val text: String,
    val kind: ClaimKind,
    /** Where it came from, e.g. "user", "AI provider", "on-device check". */
    val source: String = "",
) {
    /** True only for facts that were actually checked somewhere. */
    val isVerified: Boolean get() = kind == ClaimKind.VerifiedFact
}

@Serializable
data class ObjectiveComponent(
    val id: String,
    val title: String,
    val detail: String = "",
    /** Ids of components that must finish before this one can start. */
    val dependsOn: List<String> = emptyList(),
    val claims: List<Claim> = emptyList(),
)

@Serializable
data class ObjectiveConstraint(
    val text: String,
    /** Hard constraints block a solution; soft ones only lower its score. */
    val hard: Boolean = true,
)

@Serializable
data class Decomposition(
    val objective: String,
    val components: List<ObjectiveComponent>,
    val constraints: List<ObjectiveConstraint> = emptyList(),
    val claims: List<Claim> = emptyList(),
    /** Honest provenance, e.g. "Heuristic split (no AI provider used)". */
    val methodLabel: String,
)

object Reasoning8 {

    /**
     * Split a complex objective into components.
     *
     * If [partHints] are supplied (typed by the user or returned by an AI
     * provider) they become the components verbatim. Otherwise a simple
     * separator heuristic splits the objective text on ';', ',' and
     * " and "/" aur " — labelled honestly, never dressed up as AI reasoning.
     * Consecutive components depend on the previous one only when
     * [sequential] is true.
     */
    fun decompose(
        objective: String,
        partHints: List<String> = emptyList(),
        constraints: List<ObjectiveConstraint> = emptyList(),
        sequential: Boolean = false,
        fromAiProvider: Boolean = false,
    ): Decomposition {
        val cleanObjective = objective.trim()
        val parts: List<String>
        val method: String
        when {
            partHints.any { it.isNotBlank() } -> {
                parts = partHints.map { it.trim() }.filter { it.isNotEmpty() }
                method = if (fromAiProvider) {
                    "Components suggested by the configured AI provider — review before trusting"
                } else {
                    "Components supplied by the user"
                }
            }
            cleanObjective.isEmpty() -> {
                parts = emptyList()
                method = "Empty objective — nothing to decompose"
            }
            else -> {
                parts = cleanObjective
                    .split(';', '\n')
                    .flatMap { it.split(Regex("(?i)\\s+(?:and|aur|then|phir)\\s+")) }
                    .flatMap { if (it.length > 80) it.split(',') else listOf(it) }
                    .map { it.trim().trim('.', ',') }
                    .filter { it.length >= 3 }
                    .ifEmpty { listOf(cleanObjective) }
                method = "Heuristic text split (no AI provider used) — edit the parts if they look wrong"
            }
        }
        val components = parts.mapIndexed { index, title ->
            ObjectiveComponent(
                id = "c${index + 1}",
                title = title.replaceFirstChar { it.uppercase() },
                dependsOn = if (sequential && index > 0) listOf("c$index") else emptyList(),
                claims = listOf(
                    Claim(
                        text = "This is a real, separable part of the objective",
                        kind = ClaimKind.Assumption,
                        source = method,
                    ),
                ),
            )
        }
        return Decomposition(
            objective = cleanObjective,
            components = components,
            constraints = constraints,
            claims = listOf(
                Claim(
                    text = "The component list covers the whole objective",
                    kind = ClaimKind.Assumption,
                    source = method,
                ),
            ),
            methodLabel = method,
        )
    }

    /** Ids referenced in dependsOn that do not exist, plus dependency cycles. */
    fun dependencyProblems(components: List<ObjectiveComponent>): List<String> {
        val ids = components.map { it.id }.toSet()
        val problems = mutableListOf<String>()
        for (c in components) {
            for (dep in c.dependsOn) {
                if (dep == c.id) problems += "${c.id} depends on itself"
                else if (dep !in ids) problems += "${c.id} depends on missing component $dep"
            }
        }
        if (topologicalOrder(components) == null && components.isNotEmpty()) {
            problems += "Dependency cycle detected — components cannot be ordered"
        }
        return problems
    }

    /**
     * Components ordered so dependencies come first, or null if there is a
     * cycle. Missing dependency ids are ignored here (reported separately by
     * [dependencyProblems]) so ordering still works for the rest.
     */
    fun topologicalOrder(components: List<ObjectiveComponent>): List<ObjectiveComponent>? {
        val byId = components.associateBy { it.id }
        val done = mutableSetOf<String>()
        val ordered = mutableListOf<ObjectiveComponent>()
        var progressed = true
        while (ordered.size < components.size && progressed) {
            progressed = false
            for (c in components) {
                if (c.id in done) continue
                val ready = c.dependsOn.all { it !in byId || it in done }
                if (ready) {
                    ordered += c
                    done += c.id
                    progressed = true
                }
            }
        }
        return if (ordered.size == components.size) ordered else null
    }

    // ── Multiple solutions, compared openly ────────────────────────────────

    @Serializable
    data class SolutionOption(
        val id: String,
        val title: String,
        val summary: String = "",
        val advantages: List<String> = emptyList(),
        val limitations: List<String> = emptyList(),
        val resourcesNeeded: List<String> = emptyList(),
        val risks: List<String> = emptyList(),
        /** 1 (low) .. 5 (high). Supplied by user/AI; ranking is just maths. */
        val impactScore: Int = 3,
        val effortScore: Int = 3,
        val riskScore: Int = 3,
        /** Hard constraints this option violates (by constraint text). */
        val violatedHardConstraints: List<String> = emptyList(),
        val claims: List<Claim> = emptyList(),
    )

    data class ScoredSolution(
        val option: SolutionOption,
        val score: Double,
        val blocked: Boolean,
        val explanation: String,
    )

    /**
     * Rank options: score = impact*wI − effort*wE − risk*wR.
     * Options violating a hard constraint are marked blocked and sorted last,
     * never silently dropped.
     */
    fun compareSolutions(
        options: List<SolutionOption>,
        impactWeight: Double = 2.0,
        effortWeight: Double = 1.0,
        riskWeight: Double = 1.5,
    ): List<ScoredSolution> {
        val scored = options.map { option ->
            val impact = option.impactScore.coerceIn(1, 5)
            val effort = option.effortScore.coerceIn(1, 5)
            val risk = option.riskScore.coerceIn(1, 5)
            val score = impact * impactWeight - effort * effortWeight - risk * riskWeight
            val blocked = option.violatedHardConstraints.isNotEmpty()
            ScoredSolution(
                option = option,
                score = score,
                blocked = blocked,
                explanation = buildString {
                    append("impact $impact×$impactWeight − effort $effort×$effortWeight")
                    append(" − risk $risk×$riskWeight = ${"%.1f".format(score)}")
                    if (blocked) {
                        append("; BLOCKED by hard constraint(s): ")
                        append(option.violatedHardConstraints.joinToString("; "))
                    }
                    append(". Scores are inputs, not measurements — change them if they feel wrong.")
                },
            )
        }
        return scored.sortedWith(
            compareBy<ScoredSolution> { it.blocked }.thenByDescending { it.score },
        )
    }

    /** Best non-blocked option, or null when every option is blocked/empty. */
    fun selectApproach(options: List<SolutionOption>): ScoredSolution? =
        compareSolutions(options).firstOrNull { !it.blocked }

    // ── Execution plan ──────────────────────────────────────────────────────

    @Serializable
    data class PlanStep8(
        val order: Int,
        val componentId: String,
        val title: String,
        val dependsOn: List<String> = emptyList(),
        val verifyHow: String = "User confirms the result looks right",
    )

    @Serializable
    data class ExecutionPlan8(
        val objective: String,
        val chosenApproachTitle: String,
        val steps: List<PlanStep8>,
        val assumptions: List<Claim>,
        val predictions: List<Claim>,
        val verifiedFacts: List<Claim>,
        /** Non-empty when the plan could not be fully ordered. */
        val warnings: List<String> = emptyList(),
    )

    fun buildExecutionPlan(
        decomposition: Decomposition,
        chosen: SolutionOption?,
    ): ExecutionPlan8 {
        val ordered = topologicalOrder(decomposition.components)
        val warnings = dependencyProblems(decomposition.components).toMutableList()
        val sequence = ordered ?: decomposition.components.also {
            warnings += "Steps shown in original order because dependencies could not be resolved"
        }
        val allClaims = decomposition.claims +
            decomposition.components.flatMap { it.claims } +
            (chosen?.claims ?: emptyList())
        return ExecutionPlan8(
            objective = decomposition.objective,
            chosenApproachTitle = chosen?.title ?: "No approach selected yet",
            steps = sequence.mapIndexed { index, component ->
                PlanStep8(
                    order = index + 1,
                    componentId = component.id,
                    title = component.title,
                    dependsOn = component.dependsOn,
                )
            },
            assumptions = allClaims.filter { it.kind == ClaimKind.Assumption },
            predictions = allClaims.filter { it.kind == ClaimKind.Prediction },
            verifiedFacts = allClaims.filter { it.kind == ClaimKind.VerifiedFact },
            warnings = warnings.distinct(),
        )
    }
}
