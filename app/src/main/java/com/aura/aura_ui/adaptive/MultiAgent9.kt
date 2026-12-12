package com.aura.aura_ui.adaptive

/**
 * Multi-Agent 9.0 registry: 14 specialists with dynamic selection,
 * structured handoffs, conflict resolution, performance analysis and
 * workload limits.
 *
 * Permission rule: an agent can NEVER grant itself (or another agent)
 * permission. [AgentScope] is checked against what the USER granted;
 * anything outside scope is refused, not escalated silently.
 */
enum class SpecialistRole(val displayName: String, val keywords: List<String>) {
    ORCHESTRATOR("Orchestrator", listOf("coordinate", "plan tasks", "delegate", "overall")),
    STRATEGIC_PLANNING("Strategic Planning", listOf("strategy", "roadmap", "long term", "goal")),
    ADAPTIVE_REASONING("Adaptive Reasoning", listOf("reason", "decide", "tradeoff", "uncertain")),
    RESEARCH("Research", listOf("research", "find", "compare", "sources", "investigate")),
    SOFTWARE_DEVELOPMENT("Software Development", listOf("code", "build", "bug", "app", "feature", "kotlin")),
    QA("QA", listOf("test", "qa", "verify quality", "regression")),
    AUTOMATION("Automation", listOf("automate", "schedule", "routine", "workflow run")),
    CREATIVE("Creative", listOf("design", "write", "story", "image", "video", "creative")),
    PROJECT_MANAGEMENT("Project Management", listOf("project", "deadline", "milestone", "track")),
    KNOWLEDGE("Knowledge", listOf("remember", "memory", "notes", "knowledge", "recall")),
    SECURITY_PRIVACY("Security/Privacy", listOf("security", "privacy", "permission", "password", "safe")),
    PERFORMANCE("Performance", listOf("slow", "performance", "lag", "optimize", "battery")),
    VERIFICATION("Verification", listOf("verify", "check", "confirm", "proof")),
    WORKFLOW_OPTIMIZATION("Workflow Optimization", listOf("workflow", "efficient", "steps", "improve process")),
}

/** What the user granted. Agents only ever check; they never extend it. */
data class AgentScope(
    val allowedActions: Set<String>,
    val maxConcurrentTasks: Int = 3,
) {
    fun permits(action: String): Boolean = action in allowedActions
}

data class SpecialistAgent(
    val role: SpecialistRole,
    val scope: AgentScope,
    val activeTasks: Int = 0,
) {
    val hasCapacity: Boolean get() = activeTasks < scope.maxConcurrentTasks
}

/** Structured handoff between specialists — no free-form authority passing. */
data class AgentHandoff(
    val from: SpecialistRole,
    val to: SpecialistRole,
    val taskSummary: String,
    val context: List<LabelledClaim>,
    val requestedAction: String,
    val constraints: List<String> = emptyList(),
)

sealed interface HandoffDecision {
    data class Accepted(val handoff: AgentHandoff) : HandoffDecision
    data class Refused(val reason: String) : HandoffDecision
}

data class AgentConflict(
    val topic: String,
    val positions: Map<SpecialistRole, String>,
)

object MultiAgentRegistry9 {

    /** The 14 specialists with a conservative default scope. */
    fun defaultAgents(userGrantedActions: Set<String>): List<SpecialistAgent> =
        SpecialistRole.entries.map { role ->
            SpecialistAgent(role, AgentScope(userGrantedActions))
        }

    /**
     * Dynamic selection: keyword match on the request, capacity-aware.
     * Falls back to Orchestrator when nothing matches — never guesses a
     * specialist silently; the reason is returned with the choice.
     */
    fun select(request: String, agents: List<SpecialistAgent>): Selection {
        val text = request.lowercase()
        val scored = agents
            .filter { it.hasCapacity }
            .map { agent ->
                agent to agent.role.keywords.count { text.contains(it) }
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
        val best = scored.firstOrNull()
        return if (best != null) {
            Selection(best.first.role, "matched ${best.second} keyword(s) for ${best.first.role.displayName}")
        } else {
            val orchestrator = agents.firstOrNull { it.role == SpecialistRole.ORCHESTRATOR }
            Selection(
                orchestrator?.role ?: SpecialistRole.ORCHESTRATOR,
                "no specialist matched; routed to Orchestrator for triage")
        }
    }

    data class Selection(val role: SpecialistRole, val reason: String)

    /**
     * Scope check — THE permission gate. A handoff whose requested action
     * is outside the receiving agent's user-granted scope is refused.
     * The sending agent's say-so grants nothing.
     */
    fun evaluateHandoff(handoff: AgentHandoff, agents: List<SpecialistAgent>): HandoffDecision {
        val receiver = agents.firstOrNull { it.role == handoff.to }
            ?: return HandoffDecision.Refused("unknown agent ${handoff.to}")
        if (!receiver.hasCapacity) {
            return HandoffDecision.Refused(
                "${receiver.role.displayName} is at its workload limit " +
                    "(${receiver.scope.maxConcurrentTasks} concurrent tasks)")
        }
        if (!receiver.scope.permits(handoff.requestedAction)) {
            return HandoffDecision.Refused(
                "action '${handoff.requestedAction}' is outside the user-granted scope of " +
                    "${receiver.role.displayName}; agents cannot grant themselves permission")
        }
        return HandoffDecision.Accepted(handoff)
    }

    /**
     * Conflict resolution: Security/Privacy vetoes win on safety topics;
     * Verification wins on factual disputes; otherwise the Orchestrator
     * decides and the disagreement is recorded, not hidden.
     */
    fun resolveConflict(conflict: AgentConflict): ConflictResolution {
        val topic = conflict.topic.lowercase()
        val safetyWords = listOf("security", "privacy", "permission", "password", "delete", "send", "pay")
        return when {
            safetyWords.any { topic.contains(it) } &&
                SpecialistRole.SECURITY_PRIVACY in conflict.positions ->
                ConflictResolution(SpecialistRole.SECURITY_PRIVACY,
                    "safety topic: Security/Privacy position wins")
            SpecialistRole.VERIFICATION in conflict.positions ->
                ConflictResolution(SpecialistRole.VERIFICATION,
                    "factual dispute: Verification position wins pending evidence")
            else -> ConflictResolution(SpecialistRole.ORCHESTRATOR,
                "Orchestrator decides; disagreement recorded for the user")
        }
    }

    data class ConflictResolution(val winner: SpecialistRole, val reason: String)

    /** Per-agent performance from recorded outcomes (verified only). */
    fun performanceAnalysis(outcomes: List<TaskOutcome>): Map<String, AgentPerf> =
        SelfImprovementWorkspace.analyze(outcomes, emptyList()).agentPerformance
}
