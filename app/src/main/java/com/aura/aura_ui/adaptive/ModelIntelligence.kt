package com.aura.aura_ui.adaptive

/**
 * Model Intelligence helpers: cost estimates where pricing is known
 * (unknown = NOT CONFIGURED label, never invented), latency tracking and
 * task-specific routing rules.
 *
 * Keys are never stored or exposed here — only provider/model names and
 * whether the user has configured them.
 */
data class ModelProfile(
    val provider: String,
    val model: String,
    val configured: Boolean,
    /** Cost per 1K tokens in USD, null when unknown/unconfigured. */
    val costPer1kTokensUsd: Double? = null,
    val strengths: List<String> = emptyList(), // task kinds
)

data class CostEstimate(
    val label: String, // e.g. "$0.012" or "NOT CONFIGURED"
    val estimatedUsd: Double?,
    val assumptions: List<String>,
)

data class LatencySample(val model: String, val latencyMs: Long, val atEpochMs: Long = 0L)

object ModelIntelligence {

    const val NOT_CONFIGURED = "NOT CONFIGURED"

    fun estimateCost(profile: ModelProfile, estimatedTokens: Int): CostEstimate {
        if (!profile.configured || profile.costPer1kTokensUsd == null) {
            return CostEstimate(
                label = NOT_CONFIGURED, estimatedUsd = null,
                assumptions = listOf(
                    "pricing for ${profile.provider}/${profile.model} is not configured; " +
                        "no cost is invented"))
        }
        val usd = estimatedTokens / 1000.0 * profile.costPer1kTokensUsd
        return CostEstimate(
            label = "$" + "%.4f".format(usd), estimatedUsd = usd,
            assumptions = listOf(
                "$estimatedTokens tokens at $${profile.costPer1kTokensUsd}/1K tokens",
                "actual billing depends on the provider; this is an estimate"))
    }

    fun averageLatencyMs(samples: List<LatencySample>, model: String): Long? {
        val hits = samples.filter { it.model == model }
        return if (hits.isEmpty()) null else hits.sumOf { it.latencyMs } / hits.size
    }

    fun p95LatencyMs(samples: List<LatencySample>, model: String): Long? {
        val hits = samples.filter { it.model == model }.map { it.latencyMs }.sorted()
        if (hits.isEmpty()) return null
        val index = ((hits.size - 1) * 0.95).toInt()
        return hits[index]
    }

    /**
     * Task-specific routing: prefer a configured model listing the task
     * kind as a strength; then cheapest configured; never route to an
     * unconfigured model silently — return null with the reason.
     */
    fun route(taskKind: String, profiles: List<ModelProfile>): RoutingDecision {
        val configured = profiles.filter { it.configured }
        if (configured.isEmpty()) {
            return RoutingDecision(null,
                "No model is configured ($NOT_CONFIGURED); user must add a provider/key in Settings")
        }
        val strong = configured.filter { taskKind in it.strengths }
        val pool = strong.ifEmpty { configured }
        val chosen = pool.minByOrNull { it.costPer1kTokensUsd ?: Double.MAX_VALUE } ?: pool.first()
        val reason = if (strong.isNotEmpty())
            "${chosen.provider}/${chosen.model} lists '$taskKind' as a strength"
        else "${chosen.provider}/${chosen.model} is the cheapest configured option; " +
            "no model lists '$taskKind' as a strength"
        return RoutingDecision(chosen, reason)
    }

    data class RoutingDecision(val profile: ModelProfile?, val reason: String)
}
