package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Universal Intelligence Core.
 *
 * One coordination vocabulary for every module in the app:
 *
 *   intent -> capability -> agent/model selection -> execution plan
 *          -> dependencies -> monitoring -> error detection -> verification
 *
 * Hard rules for this whole package:
 *  - Self-contained: no dependency on the 5.0-9.0 feature packages
 *    (ambient, sync, core6, workspace6, marketplace, universe, adaptive).
 *    Those modules can REGISTER here; this package never imports them.
 *  - Honest labels: anything not actually configured/running on the phone
 *    is labelled NOT_CONFIGURED, never presented as working.
 *  - An agent can never grant itself permission (see Governance.kt).
 *  - Consequential actions (send / publish / delete / purchase / account
 *    change) always need explicit user confirmation (see Governance.kt).
 *  - Nothing here silently changes code, settings or permissions.
 *    Improvements are proposals behind an approval gate (see Adaptive10.kt).
 *  - Estimates are labelled estimates with assumptions, never guarantees.
 *  - Notification / WhatsApp background reading is NOT built and must
 *    never be added through this registry.
 *
 * Everything is pure, local and deterministic so it is unit-testable.
 */

/** How a capability is actually available right now. Honest, never faked. */
enum class Availability {
    /** Implemented and usable on this device. */
    AVAILABLE,

    /** Implemented, but needs a user-supplied key/account to work. */
    NEEDS_USER_KEY,

    /** Model/plan only — no real backend behind it yet. */
    NOT_CONFIGURED,

    /** Deliberately not built (policy), e.g. notification reading. */
    REFUSED_BY_POLICY,
}

/** A single thing a module/agent can do, e.g. "research.web", "code.write". */
data class Capability(
    val id: String,
    val description: String,
    val availability: Availability = Availability.AVAILABLE,
    /** Permission ids (Governance.kt) required before this may run. */
    val requiredPermissions: Set<String> = emptySet(),
    /** True when running it is consequential and needs user confirmation. */
    val needsConfirmation: Boolean = false,
) {
    init { require(id.isNotBlank()) { "capability id must not be blank" } }
}

/** What the user (or another workflow) is asking for, before planning. */
data class UniversalIntent(
    val id: String,
    val rawRequest: String,
    /** Capability ids this intent needs, in priority order. */
    val requiredCapabilities: List<String> = emptyList(),
    val constraints: List<String> = emptyList(),
    val createdAtEpochMs: Long = 0L,
) {
    init { require(rawRequest.isNotBlank()) { "intent request must not be blank" } }
}

/**
 * A registrable unit of the system: a feature package, an agent, a model
 * provider or an integration. New modules register one of these instead of
 * the core importing them.
 */
interface UniversalModule {
    val moduleId: String
    val displayName: String
    /** e.g. "5.0", "6.0", "9.0", "10.0" — which AURA layer introduced it. */
    val introducedIn: String
    val capabilities: List<Capability>

    /** Cheap health self-report; must not do heavy work. */
    fun health(): ModuleHealth = ModuleHealth(moduleId, healthy = true)
}

data class ModuleHealth(
    val moduleId: String,
    val healthy: Boolean,
    val detail: String = "",
)

/** Simple data-backed [UniversalModule] for declarative registration. */
data class DeclaredModule(
    override val moduleId: String,
    override val displayName: String,
    override val introducedIn: String,
    override val capabilities: List<Capability>,
    val healthy: Boolean = true,
) : UniversalModule {
    override fun health(): ModuleHealth = ModuleHealth(moduleId, healthy)
}

/**
 * Registry every module plugs into. Registration is explicit; duplicate ids
 * are rejected so two workers can never silently shadow each other.
 */
class ModuleRegistry {
    private val modules = LinkedHashMap<String, UniversalModule>()

    /** Returns false (and keeps the original) if [module] id already exists. */
    fun register(module: UniversalModule): Boolean {
        if (modules.containsKey(module.moduleId)) return false
        modules[module.moduleId] = module
        return true
    }

    fun unregister(moduleId: String): Boolean = modules.remove(moduleId) != null

    fun module(moduleId: String): UniversalModule? = modules[moduleId]

    fun allModules(): List<UniversalModule> = modules.values.toList()

    /** All modules offering [capabilityId], in registration order. */
    fun providersOf(capabilityId: String): List<UniversalModule> =
        modules.values.filter { m -> m.capabilities.any { it.id == capabilityId } }

    fun capability(capabilityId: String): Capability? =
        modules.values.firstNotNullOfOrNull { m ->
            m.capabilities.firstOrNull { it.id == capabilityId }
        }

    fun healthReport(): List<ModuleHealth> = modules.values.map { it.health() }

    /**
     * Honest coverage check for an intent: which required capabilities are
     * available, which need a key, and which are NOT_CONFIGURED / refused /
     * missing entirely. The core must surface this, never paper over it.
     */
    fun coverageFor(intent: UniversalIntent): CapabilityCoverage {
        val available = mutableListOf<String>()
        val needsKey = mutableListOf<String>()
        val notConfigured = mutableListOf<String>()
        val refused = mutableListOf<String>()
        val missing = mutableListOf<String>()
        for (capId in intent.requiredCapabilities) {
            val cap = capability(capId)
            when {
                cap == null -> missing += capId
                cap.availability == Availability.AVAILABLE -> available += capId
                cap.availability == Availability.NEEDS_USER_KEY -> needsKey += capId
                cap.availability == Availability.NOT_CONFIGURED -> notConfigured += capId
                cap.availability == Availability.REFUSED_BY_POLICY -> refused += capId
            }
        }
        return CapabilityCoverage(available, needsKey, notConfigured, refused, missing)
    }
}

data class CapabilityCoverage(
    val available: List<String>,
    val needsUserKey: List<String>,
    val notConfigured: List<String>,
    val refusedByPolicy: List<String>,
    val missing: List<String>,
) {
    /** True only when every required capability can really run now. */
    val fullyRunnable: Boolean
        get() = needsUserKey.isEmpty() && notConfigured.isEmpty() &&
            refusedByPolicy.isEmpty() && missing.isEmpty()

    /** Human-honest one-liner for UI / voice. */
    fun summary(): String = buildString {
        append("available=${available.size}")
        if (needsUserKey.isNotEmpty()) append(", needs your key: ${needsUserKey.joinToString()}")
        if (notConfigured.isNotEmpty()) append(", NOT CONFIGURED: ${notConfigured.joinToString()}")
        if (refusedByPolicy.isNotEmpty()) append(", not allowed: ${refusedByPolicy.joinToString()}")
        if (missing.isNotEmpty()) append(", missing: ${missing.joinToString()}")
    }
}

/** Which agent + model a plan step is assigned to, and why. */
data class SelectionDecision(
    val capabilityId: String,
    val agentId: String,
    /** Model/provider label, e.g. "gemini-live", "elevenlabs", "on-device". */
    val modelLabel: String,
    val reason: String,
    val availability: Availability,
)

enum class PlanStepStatus {
    PENDING, READY, RUNNING, WAITING_CONFIRMATION, PAUSED,
    SUCCEEDED, FAILED, SKIPPED, CANCELLED, UNVERIFIED,
}

/** One node of an execution plan, with explicit dependencies. */
data class PlanStep(
    val id: String,
    val title: String,
    val capabilityId: String,
    val selection: SelectionDecision? = null,
    /** Step ids that must SUCCEED before this step may run. */
    val dependsOn: List<String> = emptyList(),
    val status: PlanStepStatus = PlanStepStatus.PENDING,
    val checkpointLabel: String = "",
    val error: String = "",
    val verified: Boolean = false,
) {
    /** A step only counts as done when it succeeded AND was verified. */
    val countsAsComplete: Boolean
        get() = status == PlanStepStatus.SUCCEEDED && verified
}

/** intent -> selections -> ordered, dependency-aware steps. */
data class ExecutionPlan(
    val id: String,
    val intent: UniversalIntent,
    val steps: List<PlanStep>,
    val createdAtEpochMs: Long = 0L,
) {
    fun step(stepId: String): PlanStep? = steps.firstOrNull { it.id == stepId }

    /** Steps whose dependencies all count as complete and that have not run. */
    fun readySteps(): List<PlanStep> {
        val done = steps.filter { it.countsAsComplete }.map { it.id }.toSet()
        return steps.filter {
            it.status == PlanStepStatus.PENDING && done.containsAll(it.dependsOn)
        }
    }

    /** Dependency ids that do not exist in this plan (plan authoring error). */
    fun danglingDependencies(): List<String> {
        val ids = steps.map { it.id }.toSet()
        return steps.flatMap { it.dependsOn }.filter { it !in ids }.distinct()
    }

    /** True if the dependency graph contains a cycle. */
    fun hasCycle(): Boolean {
        val byId = steps.associateBy { it.id }
        val visiting = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        fun dfs(id: String): Boolean {
            if (id in visiting) return true
            if (id in visited) return false
            visiting += id
            val cyclic = byId[id]?.dependsOn?.any { it in byId && dfs(it) } == true
            visiting -= id
            visited += id
            return cyclic
        }
        return steps.any { dfs(it.id) }
    }

    val progressFraction: Double
        get() = if (steps.isEmpty()) 0.0
        else steps.count { it.countsAsComplete }.toDouble() / steps.size

    /** Complete only when every non-skipped step succeeded and verified. */
    val isComplete: Boolean
        get() = steps.isNotEmpty() && steps.all {
            it.countsAsComplete || it.status == PlanStepStatus.SKIPPED
        }
}

/** Monitoring event emitted while a plan runs. Append-only history. */
data class MonitoringEvent(
    val planId: String,
    val stepId: String,
    val kind: Kind,
    val detail: String = "",
    val atEpochMs: Long = 0L,
) {
    enum class Kind {
        STARTED, PROGRESS, CHECKPOINT, ERROR_DETECTED,
        RETRY_SCHEDULED, VERIFIED, FAILED, PAUSED, RESUMED, CANCELLED,
    }
}

/** A detected problem plus the honest recovery options. */
data class DetectedError(
    val stepId: String,
    val signature: String,
    val message: String,
    val recoverable: Boolean,
    /** e.g. "retry", "ask user", "needs computer/GitHub build". */
    val suggestedRecovery: String = "",
)

/** Result of verifying one step's output. Unverified != complete. */
data class VerificationResult(
    val stepId: String,
    val verified: Boolean,
    val checksRun: List<String> = emptyList(),
    val failures: List<String> = emptyList(),
) {
    init {
        require(!verified || failures.isEmpty()) {
            "a verified result cannot carry failures"
        }
    }
}

/**
 * Coordination state for several workflows running at once: which plan is
 * active, which are paused, and simple conflict surfacing when two running
 * plans claim the same capability (e.g. both want the microphone).
 */
class WorkflowCoordinator {
    private val plans = LinkedHashMap<String, ExecutionPlan>()
    private val events = mutableListOf<MonitoringEvent>()

    fun submit(plan: ExecutionPlan): Boolean {
        if (plans.containsKey(plan.id)) return false
        require(plan.danglingDependencies().isEmpty()) {
            "plan ${plan.id} has dangling dependencies: ${plan.danglingDependencies()}"
        }
        require(!plan.hasCycle()) { "plan ${plan.id} has a dependency cycle" }
        plans[plan.id] = plan
        return true
    }

    fun plan(planId: String): ExecutionPlan? = plans[planId]
    fun allPlans(): List<ExecutionPlan> = plans.values.toList()

    fun update(plan: ExecutionPlan) {
        if (plans.containsKey(plan.id)) plans[plan.id] = plan
    }

    fun record(event: MonitoringEvent) { events += event }
    fun history(planId: String): List<MonitoringEvent> =
        events.filter { it.planId == planId }

    /**
     * Capability ids claimed by RUNNING steps of more than one plan.
     * The coordinator surfaces these; it never silently pre-empts a plan.
     */
    fun capabilityConflicts(): Map<String, List<String>> {
        val claims = mutableMapOf<String, MutableList<String>>()
        for (plan in plans.values) {
            for (step in plan.steps) {
                if (step.status == PlanStepStatus.RUNNING) {
                    claims.getOrPut(step.capabilityId) { mutableListOf() } += plan.id
                }
            }
        }
        return claims.filterValues { it.distinct().size > 1 }
            .mapValues { it.value.distinct() }
    }

    val activePlanCount: Int
        get() = plans.values.count { p ->
            p.steps.any { it.status == PlanStepStatus.RUNNING }
        }
}
