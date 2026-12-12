package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Model Orchestration helpers (pure logic).
 *
 * Quality-aware routing over models the user has actually configured, with
 * spending limits and honest estimates: unknown latency/cost is reported as
 * NOT CONFIGURED, never invented. By design there is no API-key field here —
 * keys stay in secure storage / Settings and are never exposed by routing.
 */

enum class ModelTaskKind { CHAT, CODE, RESEARCH, CREATIVE, DATA, SECURITY_REVIEW, QUICK }

data class ModelOption(
    val id: String,
    val displayName: String,
    val provider: String,
    /** Null = unknown quality; labelled NOT CONFIGURED, never guessed. */
    val qualityScore: Double? = null,
    val latencyMsEstimate: Long? = null,
    val costPer1kTokens: Double? = null,
    /** True only when the user has configured this model (key entered etc.). */
    val configured: Boolean = false,
    val suitableFor: Set<ModelTaskKind> = emptySet()
)

data class SpendingLimits(
    val dailyLimit: Double? = null,
    val monthlyLimit: Double? = null,
    val spentToday: Double = 0.0,
    val spentThisMonth: Double = 0.0
) {
    fun limitReached(): String? = when {
        dailyLimit != null && spentToday >= dailyLimit ->
            "Daily spending limit reached ($spentToday / $dailyLimit)"
        monthlyLimit != null && spentThisMonth >= monthlyLimit ->
            "Monthly spending limit reached ($spentThisMonth / $monthlyLimit)"
        else -> null
    }
}

data class RoutingPreferences(
    val preferQuality: Boolean = true,
    val preferLowLatency: Boolean = false,
    val maxLatencyMs: Long? = null,
    val allowedProviders: Set<String> = emptySet()
)

data class RoutingDecision(
    val chosenModelId: String?,
    val reason: String,
    val estimateLabel: String
)

object ModelRouter11 {

    const val NOT_CONFIGURED: String = "NOT CONFIGURED"

    fun estimateLabel(option: ModelOption): String {
        val latency = option.latencyMsEstimate?.let { "~${it}ms" } ?: NOT_CONFIGURED
        val cost = option.costPer1kTokens?.let { "$it / 1k tokens" } ?: NOT_CONFIGURED
        val quality = option.qualityScore?.let { "%.2f".format(it) } ?: NOT_CONFIGURED
        return "quality: $quality, latency: $latency, cost: $cost"
    }

    /**
     * Quality-aware routing. Only configured models are eligible; spending
     * limits fail closed; unknown values sort last instead of being faked.
     */
    fun route(
        kind: ModelTaskKind,
        options: List<ModelOption>,
        preferences: RoutingPreferences = RoutingPreferences(),
        limits: SpendingLimits = SpendingLimits()
    ): RoutingDecision {
        limits.limitReached()?.let {
            return RoutingDecision(null, it, "No model routed — spending limit")
        }
        var eligible = options.filter { it.configured }
        if (eligible.isEmpty()) {
            return RoutingDecision(
                null,
                "No model is configured. Add a provider key in Settings first.",
                "estimates: $NOT_CONFIGURED"
            )
        }
        if (preferences.allowedProviders.isNotEmpty()) {
            eligible = eligible.filter { it.provider in preferences.allowedProviders }
        }
        val suitable = eligible.filter { it.suitableFor.isEmpty() || kind in it.suitableFor }
        if (suitable.isNotEmpty()) eligible = suitable
        preferences.maxLatencyMs?.let { max ->
            val within = eligible.filter { (it.latencyMsEstimate ?: Long.MAX_VALUE) <= max }
            if (within.isNotEmpty()) eligible = within
        }
        if (eligible.isEmpty()) {
            return RoutingDecision(null, "No configured model matches preferences", NOT_CONFIGURED)
        }
        val chosen = when {
            preferences.preferLowLatency ->
                eligible.minByOrNull { it.latencyMsEstimate ?: Long.MAX_VALUE }!!
            preferences.preferQuality ->
                eligible.maxByOrNull { it.qualityScore ?: -1.0 }!!
            else -> eligible.first()
        }
        val reason = when {
            preferences.preferLowLatency -> "Lowest known latency for $kind"
            preferences.preferQuality -> "Highest known quality for $kind"
            else -> "First configured model for $kind"
        }
        return RoutingDecision(chosen.id, reason, estimateLabel(chosen))
    }
}
