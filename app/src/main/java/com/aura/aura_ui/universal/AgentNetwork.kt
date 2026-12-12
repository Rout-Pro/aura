package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Agent Network: the 18 named agents, as an extensible registry
 * with dynamic selection, structured delegation, conflict detection,
 * performance tracking and hard permission boundaries.
 *
 * Permission boundary rule (non-negotiable): an agent can NEVER grant
 * itself (or another agent) permission. Only the user, through
 * [Governance] confirmation, expands a scope. Delegation can only ever
 * NARROW the delegator's own scope, never widen it.
 */

/** The 18 agents of the network. New agents register via [AgentNetwork]. */
enum class UniversalAgentId(val displayName: String) {
    MASTER_INTELLIGENCE("Master Intelligence"),
    STRATEGIC_PLANNING("Strategic Planning"),
    RESEARCH("Research"),
    AUTOMATION("Automation"),
    SOFTWARE_DEVELOPMENT("Software Development"),
    CODING("Coding"),
    TESTING("Testing"),
    CREATIVE_STUDIO("Creative Studio"),
    DOCUMENT_INTELLIGENCE("Document Intelligence"),
    KNOWLEDGE("Knowledge"),
    PROJECT_MANAGEMENT("Project Management"),
    COMMUNICATION("Communication"),
    DATA_INTELLIGENCE("Data Intelligence"),
    SECURITY("Security"),
    VERIFICATION("Verification"),
    WORKFLOW_OPTIMIZATION("Workflow Optimization"),
    DEVICE_INTELLIGENCE("Device Intelligence"),
    PERFORMANCE("Performance"),
}

/**
 * One agent's declared contract. [permissionScope] is the maximum set of
 * permission ids this agent may ever exercise; the user can narrow it,
 * the agent itself can never widen it.
 */
data class UniversalAgent(
    val id: String,
    val displayName: String,
    val responsibility: String,
    val capabilities: List<String>,
    val permissionScope: Set<String> = emptySet(),
    /** Keyword hints used by dynamic selection (lowercase). */
    val selectionKeywords: List<String> = emptyList(),
    val availability: Availability = Availability.AVAILABLE,
) {
    init {
        require(id.isNotBlank()) { "agent id must not be blank" }
        require(capabilities.isNotEmpty()) { "agent $id must declare capabilities" }
    }

    fun canUse(permissionId: String): Boolean = permissionId in permissionScope
}

/** Structured hand-off from one agent to another. */
data class Delegation(
    val id: String,
    val fromAgentId: String,
    val toAgentId: String,
    val taskSummary: String,
    val capabilityId: String,
    /** Permissions the delegate may use for THIS task (subset rules apply). */
    val grantedPermissions: Set<String> = emptySet(),
    val expectedOutput: String = "",
    val status: Status = Status.PROPOSED,
) {
    enum class Status { PROPOSED, ACCEPTED, REJECTED, RUNNING, DONE, FAILED }
}

/** Two agents (or two delegations) wanting incompatible things. */
data class AgentConflict(
    val kind: Kind,
    val agentIds: List<String>,
    val detail: String,
) {
    enum class Kind {
        /** Same exclusive capability claimed by two running delegations. */
        EXCLUSIVE_CAPABILITY,
        /** Delegation asks for permissions outside a scope. */
        PERMISSION_OVERREACH,
        /** Agent tried to delegate to itself / create a delegation cycle. */
        DELEGATION_CYCLE,
        /** Two agents produced contradictory conclusions for one task. */
        CONTRADICTORY_OUTPUT,
    }
}

/** Running performance record for one agent. Verified outcomes only count. */
data class AgentPerformance(
    val agentId: String,
    val tasksCompletedVerified: Int = 0,
    val tasksFailed: Int = 0,
    val tasksUnverified: Int = 0,
    val totalDurationMs: Long = 0L,
    val userPositiveFeedback: Int = 0,
    val userNegativeFeedback: Int = 0,
) {
    val successRate: Double
        get() {
            val decided = tasksCompletedVerified + tasksFailed
            return if (decided == 0) 0.0 else tasksCompletedVerified.toDouble() / decided
        }

    val averageDurationMs: Long
        get() {
            val n = tasksCompletedVerified + tasksFailed + tasksUnverified
            return if (n == 0) 0L else totalDurationMs / n
        }

    fun record(verifiedSuccess: Boolean, failed: Boolean, durationMs: Long): AgentPerformance =
        copy(
            tasksCompletedVerified = tasksCompletedVerified + if (verifiedSuccess) 1 else 0,
            tasksFailed = tasksFailed + if (failed) 1 else 0,
            tasksUnverified = tasksUnverified + if (!verifiedSuccess && !failed) 1 else 0,
            totalDurationMs = totalDurationMs + durationMs.coerceAtLeast(0L),
        )
}

/**
 * The registry. Ships with the 18 built-in agents; [register] adds more
 * (extensible) but can never replace a built-in or widen its scope.
 */
class AgentNetwork private constructor(
    initial: List<UniversalAgent>,
) {
    private val agents = LinkedHashMap<String, UniversalAgent>()
    private val performance = mutableMapOf<String, AgentPerformance>()
    private val delegations = mutableListOf<Delegation>()

    init { initial.forEach { agents[it.id] = it } }

    constructor() : this(builtInAgents())

    /** Adds a NEW agent. Returns false if the id already exists. */
    fun register(agent: UniversalAgent): Boolean {
        if (agents.containsKey(agent.id)) return false
        agents[agent.id] = agent
        return true
    }

    fun agent(agentId: String): UniversalAgent? = agents[agentId]
    fun allAgents(): List<UniversalAgent> = agents.values.toList()
    fun agentsWithCapability(capabilityId: String): List<UniversalAgent> =
        agents.values.filter { capabilityId in it.capabilities }

    /**
     * Dynamic selection: score agents for a request by capability match
     * (strong), keyword match (weak) and verified success rate (tiebreak).
     * NOT_CONFIGURED / refused agents are never selected silently — they
     * are returned separately by [unavailableMatches] so UI can say so.
     */
    fun selectFor(
        capabilityId: String,
        requestText: String = "",
        limit: Int = 3,
    ): List<UniversalAgent> {
        val text = requestText.lowercase()
        return agents.values
            .filter { it.availability == Availability.AVAILABLE ||
                it.availability == Availability.NEEDS_USER_KEY }
            // A named capability must actually be owned: keyword similarity alone
            // must never route e.g. creative.video to an agent that cannot do it.
            .filter { capabilityId.isBlank() || capabilityId in it.capabilities }
            .map { agent -> agent to selectionScore(agent, capabilityId, text) }
            .filter { it.second > 0.0 }
            .sortedWith(
                compareByDescending<Pair<UniversalAgent, Double>> { it.second }
                    .thenBy { it.first.id }
            )
            .take(limit.coerceAtLeast(0))
            .map { it.first }
    }

    private fun selectionScore(
        agent: UniversalAgent,
        capabilityId: String,
        lowercaseRequest: String,
    ): Double {
        var score = 0.0
        if (capabilityId in agent.capabilities) score += 10.0
        score += agent.selectionKeywords.count { it in lowercaseRequest } * 1.0
        val perf = performance[agent.id]
        if (perf != null && perf.tasksCompletedVerified + perf.tasksFailed > 0) {
            score += perf.successRate * 2.0
        }
        if (agent.availability == Availability.NEEDS_USER_KEY) score -= 0.5
        return score
    }

    /** Agents that match but cannot really run — for honest UI labels. */
    fun unavailableMatches(capabilityId: String): List<UniversalAgent> =
        agents.values.filter {
            capabilityId in it.capabilities &&
                (it.availability == Availability.NOT_CONFIGURED ||
                    it.availability == Availability.REFUSED_BY_POLICY)
        }

    /**
     * Validates and records a delegation. Rules:
     *  - both agents must exist, no self-delegation;
     *  - delegate must actually declare the capability;
     *  - granted permissions must be within BOTH the delegator's scope
     *    (you cannot give what you do not have) and the delegate's scope
     *    (delegation never widens anyone's boundary).
     * Returns the conflicts found; empty list means the delegation was
     * accepted and recorded.
     */
    fun delegate(delegation: Delegation): List<AgentConflict> {
        val conflicts = mutableListOf<AgentConflict>()
        val from = agents[delegation.fromAgentId]
        val to = agents[delegation.toAgentId]
        if (from == null || to == null) {
            conflicts += AgentConflict(
                AgentConflict.Kind.PERMISSION_OVERREACH,
                listOf(delegation.fromAgentId, delegation.toAgentId),
                "unknown agent in delegation ${delegation.id}",
            )
            return conflicts
        }
        if (delegation.fromAgentId == delegation.toAgentId) {
            conflicts += AgentConflict(
                AgentConflict.Kind.DELEGATION_CYCLE,
                listOf(delegation.fromAgentId),
                "an agent cannot delegate to itself",
            )
        }
        if (delegation.capabilityId !in to.capabilities) {
            conflicts += AgentConflict(
                AgentConflict.Kind.EXCLUSIVE_CAPABILITY,
                listOf(to.id),
                "${to.displayName} does not declare capability ${delegation.capabilityId}",
            )
        }
        val overreach = delegation.grantedPermissions.filter {
            it !in from.permissionScope || it !in to.permissionScope
        }
        if (overreach.isNotEmpty()) {
            conflicts += AgentConflict(
                AgentConflict.Kind.PERMISSION_OVERREACH,
                listOf(from.id, to.id),
                "permissions outside scope: ${overreach.joinToString()} — " +
                    "only the user can widen a scope, never an agent",
            )
        }
        if (conflicts.isEmpty()) {
            delegations += delegation.copy(status = Delegation.Status.ACCEPTED)
        }
        return conflicts
    }

    fun delegations(): List<Delegation> = delegations.toList()

    /** Exclusive capabilities claimed by 2+ RUNNING delegations. */
    fun activeConflicts(exclusiveCapabilities: Set<String>): List<AgentConflict> =
        delegations
            .filter { it.status == Delegation.Status.RUNNING }
            .groupBy { it.capabilityId }
            .filterKeys { it in exclusiveCapabilities }
            .filterValues { it.size > 1 }
            .map { (cap, ds) ->
                AgentConflict(
                    AgentConflict.Kind.EXCLUSIVE_CAPABILITY,
                    ds.map { it.toAgentId }.distinct(),
                    "capability $cap claimed by ${ds.size} running delegations",
                )
            }

    fun recordOutcome(
        agentId: String,
        verifiedSuccess: Boolean,
        failed: Boolean,
        durationMs: Long = 0L,
    ) {
        val current = performance[agentId] ?: AgentPerformance(agentId)
        performance[agentId] = current.record(verifiedSuccess, failed, durationMs)
    }

    fun performanceOf(agentId: String): AgentPerformance =
        performance[agentId] ?: AgentPerformance(agentId)

    fun performanceReport(): List<AgentPerformance> =
        agents.keys.map { performanceOf(it) }

    companion object {
        /**
         * The 18 built-in agents. Permission scopes are deliberately
         * minimal; consequential permissions (send/publish/delete/
         * purchase/account) appear in NO agent's standing scope — they
         * are granted per-action by user confirmation only.
         */
        fun builtInAgents(): List<UniversalAgent> = listOf(
            agent(UniversalAgentId.MASTER_INTELLIGENCE,
                "Understands the request, picks agents/models, owns the final answer.",
                listOf("intent.understand", "plan.coordinate", "answer.compose"),
                setOf("memory.read", "workspace.read"),
                listOf("help", "do", "make", "banao", "karo")),
            agent(UniversalAgentId.STRATEGIC_PLANNING,
                "Breaks big goals into stages, dependencies, risks and checkpoints.",
                listOf("plan.strategic", "plan.dependencies", "risk.assess"),
                setOf("workspace.read"),
                listOf("plan", "strategy", "roadmap", "steps")),
            agent(UniversalAgentId.RESEARCH,
                "Gathers and compares information, labels sources and uncertainty.",
                listOf("research.web", "research.compare", "research.summarize"),
                setOf("network.read", "workspace.read"),
                listOf("research", "find", "compare", "search", "pata")),
            agent(UniversalAgentId.AUTOMATION,
                "Runs approved multi-step app/device workflows with verification.",
                listOf("automation.run", "automation.schedule", "device.control"),
                setOf("device.control", "workspace.read"),
                listOf("automate", "routine", "schedule", "daily")),
            agent(UniversalAgentId.SOFTWARE_DEVELOPMENT,
                "Owns the software factory pipeline from idea to export.",
                listOf("software.pipeline", "software.architecture", "software.export"),
                setOf("workspace.read", "workspace.write"),
                listOf("app", "website", "software", "build", "project")),
            agent(UniversalAgentId.CODING,
                "Writes and edits source files as reviewable text.",
                listOf("code.write", "code.edit", "code.review"),
                setOf("workspace.read", "workspace.write"),
                listOf("code", "function", "bug", "fix", "kotlin", "html")),
            agent(UniversalAgentId.TESTING,
                "Writes/runs tests where a real runner exists; labels the rest.",
                listOf("test.write", "test.run", "test.report"),
                setOf("workspace.read", "workspace.write"),
                listOf("test", "check", "verify build")),
            agent(UniversalAgentId.CREATIVE_STUDIO,
                "Images, writing, scripts and design concepts.",
                listOf("creative.image", "creative.write", "creative.design"),
                setOf("workspace.read", "workspace.write"),
                listOf("image", "poster", "story", "script", "design", "logo")),
            agent(UniversalAgentId.DOCUMENT_INTELLIGENCE,
                "Reads, summarizes and produces documents.",
                listOf("document.read", "document.summarize", "document.write"),
                setOf("workspace.read", "workspace.write"),
                listOf("document", "pdf", "notes", "summary", "report")),
            agent(UniversalAgentId.KNOWLEDGE,
                "Memory and knowledge base: store, recall, relate, forget on request.",
                listOf("knowledge.store", "knowledge.recall", "knowledge.relate"),
                setOf("memory.read", "memory.write"),
                listOf("remember", "recall", "yaad", "memory")),
            agent(UniversalAgentId.PROJECT_MANAGEMENT,
                "Projects, tasks, deadlines, progress and continuity.",
                listOf("project.track", "task.manage", "project.report"),
                setOf("workspace.read", "workspace.write"),
                listOf("project", "task", "deadline", "progress")),
            agent(UniversalAgentId.COMMUNICATION,
                "Drafts messages/emails; sending always needs user confirmation.",
                listOf("communication.draft", "communication.summarize"),
                setOf("workspace.read"),
                listOf("message", "email", "reply", "draft", "likho")),
            agent(UniversalAgentId.DATA_INTELLIGENCE,
                "Tables, numbers, analysis and charts from user data.",
                listOf("data.analyze", "data.chart", "data.clean"),
                setOf("workspace.read", "workspace.write"),
                listOf("data", "chart", "numbers", "excel", "analysis")),
            agent(UniversalAgentId.SECURITY,
                "Permission scopes, audit, secret hygiene, risk warnings.",
                listOf("security.audit", "security.scope", "security.warn"),
                setOf("workspace.read"),
                listOf("security", "permission", "safe", "privacy")),
            agent(UniversalAgentId.VERIFICATION,
                "Independently checks outputs before anything is called done.",
                listOf("verify.output", "verify.claim", "verify.plan"),
                setOf("workspace.read"),
                listOf("verify", "check", "confirm", "sahi")),
            agent(UniversalAgentId.WORKFLOW_OPTIMIZATION,
                "Finds wasteful steps and proposes measurable improvements.",
                listOf("workflow.analyze", "workflow.propose"),
                setOf("workspace.read"),
                listOf("optimize", "faster", "improve", "slow")),
            agent(UniversalAgentId.DEVICE_INTELLIGENCE,
                "Phone state, battery, storage, app control facts.",
                listOf("device.state", "device.control", "device.diagnose"),
                setOf("device.read", "device.control"),
                listOf("phone", "battery", "storage", "mobile", "device")),
            agent(UniversalAgentId.PERFORMANCE,
                "Speed, lag and resource tracking with honest measurements.",
                listOf("performance.measure", "performance.report"),
                setOf("device.read", "workspace.read"),
                listOf("lag", "performance", "speed", "slow", "hang")),
        )

        private fun agent(
            id: UniversalAgentId,
            responsibility: String,
            capabilities: List<String>,
            scope: Set<String>,
            keywords: List<String>,
        ): UniversalAgent = UniversalAgent(
            id = id.name,
            displayName = id.displayName,
            responsibility = responsibility,
            capabilities = capabilities,
            permissionScope = scope,
            selectionKeywords = keywords,
        )
    }
}
