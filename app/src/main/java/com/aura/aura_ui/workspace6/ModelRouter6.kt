package com.aura.aura_ui.workspace6

import com.aura.aura_ui.ecosystem.EcosystemAi
import com.aura.aura_ui.ecosystem.EcosystemLogic

/**
 * Model Router upgrade: capability detection, health, fallback chain,
 * per-task selection rules and local usage counters.
 *
 * Built on the existing provider layer — [EcosystemAi.providerStatuses]
 * reports who is configured (keys stay in the existing ProviderKeyStore;
 * this layer never reads, stores or logs a key) and
 * [EcosystemLogic.routingOrder] decides selected-first ordering.
 * A provider that is not configured is never routed to, and a capability
 * nobody offers (e.g. text-to-video today) returns NOT CONFIGURED instead
 * of a pretend route. Streaming is UNKNOWN unless verified — the existing
 * BrainChat path is non-streaming, so nothing here claims otherwise.
 */
object ModelRouter6 {

    data class ProviderCapabilityInfo(
        val id: String,
        val displayName: String,
        val capabilities: Set<ProviderCapability>,
        val configured: Boolean,
        val isSelected: Boolean = false,
        val streaming: StreamingSupport = StreamingSupport.UNKNOWN,
        val detail: String = "",
    ) {
        fun statusLabel(): String =
            if (configured) detail.ifBlank { "Configured" }
            else detail.ifBlank { "NOT CONFIGURED" }
    }

    /**
     * Detect capabilities from an existing provider status. Conservative:
     * text endpoints claim TEXT only (vision/reasoning are per-model facts
     * this layer has not verified, so they are not claimed), and the known
     * non-text providers map by their stable ids from EcosystemAi.
     */
    fun fromProviderStatus(status: EcosystemAi.ProviderStatus): ProviderCapabilityInfo {
        val capabilities = when (status.id) {
            "pollinations-image" -> setOf(ProviderCapability.IMAGE_GEN)
            "video-generation" -> setOf(ProviderCapability.VIDEO_GEN)
            "elevenlabs", "piper" -> setOf(ProviderCapability.TTS)
            "tavily" -> setOf(ProviderCapability.WEB_SEARCH)
            else -> setOf(ProviderCapability.TEXT)
        }
        return ProviderCapabilityInfo(
            id = status.id,
            displayName = status.displayName,
            capabilities = capabilities,
            configured = status.configured,
            isSelected = status.isSelected,
            streaming = StreamingSupport.UNKNOWN,
            detail = status.detail,
        )
    }

    fun fromProviderStatuses(
        statuses: List<EcosystemAi.ProviderStatus>,
    ): List<ProviderCapabilityInfo> = statuses.map { fromProviderStatus(it) }

    // ── Per-task selection rules ────────────────────────────────────────────

    /** Capability a task actually needs. Reasoning/coding ride on TEXT models. */
    fun requiredCapability(task: RouterTask): ProviderCapability = when (task) {
        RouterTask.CHAT, RouterTask.REASONING, RouterTask.CODING -> ProviderCapability.TEXT
        RouterTask.VISION -> ProviderCapability.VISION
        RouterTask.IMAGE -> ProviderCapability.IMAGE_GEN
        RouterTask.VIDEO -> ProviderCapability.VIDEO_GEN
        RouterTask.VOICE -> ProviderCapability.TTS
        RouterTask.WEB_SEARCH -> ProviderCapability.WEB_SEARCH
    }

    fun ruleFor(task: RouterTask): String = when (task) {
        RouterTask.CHAT ->
            "Selected text provider first, then other configured text providers; unhealthy ones last."
        RouterTask.REASONING ->
            "Text providers only; selected first. Reasoning quality is per-model and not claimed here."
        RouterTask.CODING ->
            "Text providers only; selected first. Coding quality is per-model and not claimed here."
        RouterTask.VISION ->
            "Only providers with verified vision capability. None is claimed until verified per model."
        RouterTask.IMAGE ->
            "Image providers only (Pollinations when reachable). Text providers are never substituted."
        RouterTask.VIDEO ->
            "Video providers only. With none configured this is NOT CONFIGURED — a script/plan is text, not video."
        RouterTask.VOICE ->
            "TTS providers only (ElevenLabs if keyed, else on-device Piper if downloaded)."
        RouterTask.WEB_SEARCH ->
            "Search providers only (Tavily if keyed). No key means no sourced web results."
    }

    // ── Health ──────────────────────────────────────────────────────────────

    const val DOWN_AFTER_FAILURES = 3
    const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

    fun healthState(health: ProviderHealth?, nowEpochMs: Long): HealthState {
        if (health == null || health.lastCheckedAtEpochMs == 0L) return HealthState.UNKNOWN
        if (health.consecutiveFailures >= DOWN_AFTER_FAILURES) return HealthState.DOWN
        if (nowEpochMs - health.lastCheckedAtEpochMs > STALE_AFTER_MS) return HealthState.STALE
        if (health.consecutiveFailures > 0) return HealthState.DEGRADED
        return HealthState.HEALTHY
    }

    fun recordSuccess(
        health: ProviderHealth?,
        providerId: String,
        latencyMs: Long,
        nowEpochMs: Long,
    ): ProviderHealth = (health ?: ProviderHealth(providerId)).copy(
        providerId = providerId,
        lastCheckedAtEpochMs = nowEpochMs,
        lastOkAtEpochMs = nowEpochMs,
        consecutiveFailures = 0,
        lastLatencyMs = latencyMs.coerceAtLeast(0),
        lastErrorLabel = "",
    )

    /** [errorLabel] must be a short key-free label ("timeout", "HTTP 401"). */
    fun recordFailure(
        health: ProviderHealth?,
        providerId: String,
        errorLabel: String,
        nowEpochMs: Long,
    ): ProviderHealth {
        val base = health ?: ProviderHealth(providerId)
        return base.copy(
            providerId = providerId,
            lastCheckedAtEpochMs = nowEpochMs,
            lastErrorAtEpochMs = nowEpochMs,
            consecutiveFailures = base.consecutiveFailures + 1,
            lastErrorLabel = errorLabel.take(80),
        )
    }

    // ── Routing ─────────────────────────────────────────────────────────────

    data class RouteRequest(
        val task: RouterTask,
        val requireStreaming: Boolean = false,
        val excludeIds: Set<String> = emptySet(),
    )

    sealed interface RouteDecision {
        /** Ordered fallback chain; try in order, each at most once. */
        data class Routed(
            val chain: List<ProviderCapabilityInfo>,
            val reason: String,
        ) : RouteDecision

        data class NotConfigured(val task: RouterTask, val message: String) : RouteDecision
    }

    /**
     * Build the fallback chain for [request]:
     * configured + capable only, DOWN providers excluded, selected provider
     * first (existing routingOrder), then healthier providers before
     * degraded/unknown ones. Empty chain => honest NOT CONFIGURED.
     */
    fun route(
        providers: List<ProviderCapabilityInfo>,
        health: Map<String, ProviderHealth> = emptyMap(),
        request: RouteRequest,
        nowEpochMs: Long,
    ): RouteDecision {
        val needed = requiredCapability(request.task)
        var candidates = providers.filter { provider ->
            provider.configured &&
                needed in provider.capabilities &&
                provider.id !in request.excludeIds &&
                healthState(health[provider.id], nowEpochMs) != HealthState.DOWN
        }
        if (request.requireStreaming) {
            candidates = candidates.filter { it.streaming == StreamingSupport.SUPPORTED }
        }
        if (candidates.isEmpty()) {
            return RouteDecision.NotConfigured(request.task, notConfiguredMessage(request, providers))
        }
        val options = candidates.map { provider ->
            EcosystemLogic.ProviderOption(
                id = provider.id,
                displayName = provider.displayName,
                configured = provider.configured,
                capability = needed.name,
            )
        }
        val selectedId = candidates.firstOrNull { it.isSelected }?.id
        val orderedIds = EcosystemLogic.routingOrder(options, selectedId).map { it.id }
        val byId = candidates.associateBy { it.id }
        val ordered = orderedIds.mapNotNull { byId[it] }
        // Selected stays first; the rest sort healthier-first, stable otherwise.
        val head = ordered.firstOrNull { it.isSelected }
        val tail = ordered.filterNot { it.isSelected }
            .sortedBy { healthRank(healthState(health[it.id], nowEpochMs)) }
        val chain = listOfNotNull(head) + tail
        return RouteDecision.Routed(
            chain = chain,
            reason = "${request.task.name}: ${chain.joinToString(" → ") { it.displayName }}. " +
                ruleFor(request.task),
        )
    }

    private fun healthRank(state: HealthState): Int = when (state) {
        HealthState.HEALTHY -> 0
        HealthState.STALE -> 1
        HealthState.UNKNOWN -> 2
        HealthState.DEGRADED -> 3
        HealthState.DOWN -> 4
    }

    private fun notConfiguredMessage(
        request: RouteRequest,
        providers: List<ProviderCapabilityInfo>,
    ): String {
        if (request.requireStreaming) {
            return "NOT CONFIGURED — no configured provider has verified streaming support " +
                "for ${request.task.name.lowercase()} yet."
        }
        return when (request.task) {
            RouterTask.VIDEO ->
                "NOT CONFIGURED — no video generation provider is configured. " +
                    "Script & scene planning work as text; no video will be faked."
            RouterTask.VISION ->
                "NOT CONFIGURED — no provider with verified vision capability is available."
            RouterTask.WEB_SEARCH ->
                "NOT CONFIGURED — add a Tavily key in Settings → Search key for sourced web results."
            RouterTask.VOICE ->
                "NOT CONFIGURED — add an ElevenLabs key or download an on-device Piper voice."
            RouterTask.IMAGE ->
                "NOT CONFIGURED — no image provider is available right now."
            else -> {
                val anyText = providers.any {
                    ProviderCapability.TEXT in it.capabilities
                }
                if (anyText) {
                    "NOT CONFIGURED — no AI text provider key is saved yet. " +
                        "Add a free Gemini key in Agent → Brain, then try again."
                } else {
                    "NOT CONFIGURED — no provider is available for ${request.task.name.lowercase()}."
                }
            }
        }
    }

    // ── Usage tracking (local counters only) ────────────────────────────────

    fun recordUsage(
        counters: List<UsageCounter>,
        providerId: String,
        task: RouterTask,
        success: Boolean,
        latencyMs: Long,
        nowEpochMs: Long,
    ): List<UsageCounter> {
        val existing = counters.firstOrNull { it.providerId == providerId && it.task == task.name }
        val updated = (existing ?: UsageCounter(providerId, task.name)).copy(
            calls = (existing?.calls ?: 0) + 1,
            successes = (existing?.successes ?: 0) + if (success) 1 else 0,
            failures = (existing?.failures ?: 0) + if (success) 0 else 1,
            totalLatencyMs = (existing?.totalLatencyMs ?: 0L) + latencyMs.coerceAtLeast(0),
            lastUsedAtEpochMs = nowEpochMs,
        )
        return counters.filterNot { it.providerId == providerId && it.task == task.name } + updated
    }

    data class UsageSummary(
        val providerId: String,
        val calls: Int,
        val successRate: Float?,
        val averageLatencyMs: Long?,
        val lastUsedAtEpochMs: Long,
    )

    fun usageSummaries(counters: List<UsageCounter>): List<UsageSummary> =
        counters.groupBy { it.providerId }.map { (providerId, rows) ->
            val calls = rows.sumOf { it.calls }
            val successes = rows.sumOf { it.successes }
            UsageSummary(
                providerId = providerId,
                calls = calls,
                successRate = if (calls == 0) null else successes.toFloat() / calls,
                averageLatencyMs = if (calls == 0) {
                    null
                } else {
                    rows.sumOf { it.totalLatencyMs } / calls
                },
                lastUsedAtEpochMs = rows.maxOfOrNull { it.lastUsedAtEpochMs } ?: 0L,
            )
        }.sortedByDescending { it.calls }
}
