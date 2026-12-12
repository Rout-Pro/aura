package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Collective Intelligence Network (pure logic, self-contained).
 *
 * A Master Controller coordinates specialist agents. This is a planning /
 * coordination model only: it does not run models by itself and does not
 * claim any agent is "thinking" in the background. Actual model calls go
 * through the app's existing configured providers (see ModelOrchestration11).
 */

enum class AgentRole {
    STRATEGIC_REASONING, PLANNING, RESEARCH, DEVELOPMENT, CREATIVE, DATA,
    KNOWLEDGE, AUTOMATION, SECURITY, QA, VERIFICATION, OPTIMIZATION
}

data class CollectiveAgent(
    val id: String,
    val role: AgentRole,
    val displayName: String,
    val capabilities: Set<String> = emptySet(),
    val maxParallelTasks: Int = 1,
    val enabled: Boolean = true
)

enum class CollectiveTaskStatus { QUEUED, ASSIGNED, RUNNING, DONE, FAILED, BLOCKED, CANCELLED }

data class CollectiveTask(
    val id: String,
    val title: String,
    val requiredRole: AgentRole,
    val dependencies: Set<String> = emptySet(),
    /** Identifies the real-world action; two live tasks must never share it. */
    val actionKey: String,
    val resourceCost: Int = 1,
    var status: CollectiveTaskStatus = CollectiveTaskStatus.QUEUED,
    var assignedAgentId: String? = null,
    var resultSummary: String? = null,
    var confidence: Double? = null,
    var reassignments: Int = 0
)

enum class ExchangeKind { PLAN, FINDING, EVIDENCE, QUESTION, VERDICT, WARNING }

data class ExchangeMessage(
    val id: String,
    val fromAgentId: String,
    val toAgentId: String?,
    val taskId: String,
    val kind: ExchangeKind,
    val payloadSummary: String,
    val timestampMs: Long
)

data class VerificationVerdict(
    val taskId: String,
    val verifierAgentId: String,
    val approved: Boolean,
    val notes: String,
    /** True only when the verifier is not the agent that produced the result. */
    val independent: Boolean
)

data class ConflictReport(val taskIds: List<String>, val actionKey: String, val reason: String)

data class GuardDecision(val allowed: Boolean, val reason: String)

data class CollaborativePlan(
    val objective: String,
    val orderedTaskIds: List<String>,
    /** Groups of task ids that may run in parallel (same dependency level). */
    val parallelGroups: List<List<String>>,
    val hasCycle: Boolean,
    val missingDependencyIds: List<String>
)

data class AgentPerformance(
    val agentId: String,
    val completed: Int,
    val failed: Int,
    val verifiedApprovals: Int,
    val verifiedRejections: Int,
    val averageConfidence: Double?
) {
    /** 0..1 score; agents with no history score a neutral 0.5. */
    fun score(): Double {
        val total = completed + failed
        if (total == 0) return 0.5
        val success = completed.toDouble() / total
        val verdictTotal = verifiedApprovals + verifiedRejections
        val verdictScore = if (verdictTotal == 0) 0.5
            else verifiedApprovals.toDouble() / verdictTotal
        return (success * 0.7 + verdictScore * 0.3).coerceIn(0.0, 1.0)
    }
}

class MasterController(private val agents: List<CollectiveAgent>) {

    private val tasks = LinkedHashMap<String, CollectiveTask>()
    private val messages = mutableListOf<ExchangeMessage>()
    private val verdicts = mutableListOf<VerificationVerdict>()

    fun agent(id: String): CollectiveAgent? = agents.firstOrNull { it.id == id }
    fun task(id: String): CollectiveTask? = tasks[id]
    fun allTasks(): List<CollectiveTask> = tasks.values.toList()
    fun exchangeLog(): List<ExchangeMessage> = messages.toList()
    fun verdicts(): List<VerificationVerdict> = verdicts.toList()

    fun addTask(task: CollectiveTask): GuardDecision {
        if (tasks.containsKey(task.id)) return GuardDecision(false, "Duplicate task id: ${task.id}")
        tasks[task.id] = task
        return GuardDecision(true, "Task added")
    }

    /**
     * Collaborative planning: validates dependencies, topologically orders
     * tasks and groups independent tasks for parallel execution.
     */
    fun planCollaboratively(objective: String): CollaborativePlan {
        val missing = tasks.values.flatMap { it.dependencies }
            .filter { !tasks.containsKey(it) }.distinct()
        val levels = LinkedHashMap<String, Int>()
        var changed = true
        var guard = 0
        while (changed && guard <= tasks.size + 1) {
            changed = false
            guard++
            for (t in tasks.values) {
                if (levels.containsKey(t.id)) continue
                val deps = t.dependencies.filter { tasks.containsKey(it) }
                if (deps.all { levels.containsKey(it) }) {
                    levels[t.id] = if (deps.isEmpty()) 0 else deps.maxOf { levels[it]!! } + 1
                    changed = true
                }
            }
        }
        val hasCycle = levels.size < tasks.size
        val ordered = levels.entries.sortedWith(compareBy({ it.value }, { it.key })).map { it.key }
        val groups = levels.entries.groupBy { it.value }
            .toSortedMap().values.map { entries -> entries.map { it.key }.sorted() }
        return CollaborativePlan(objective, ordered, groups, hasCycle, missing)
    }

    /**
     * Duplicate / conflicting action prevention. A second live task with the
     * same actionKey is refused so the same real action never runs twice.
     */
    fun claimAction(taskId: String): GuardDecision {
        val task = tasks[taskId] ?: return GuardDecision(false, "Unknown task: $taskId")
        val clash = tasks.values.firstOrNull {
            it.id != taskId && it.actionKey == task.actionKey &&
                (it.status == CollectiveTaskStatus.ASSIGNED ||
                    it.status == CollectiveTaskStatus.RUNNING)
        }
        if (clash != null) {
            return GuardDecision(
                false,
                "Action '${task.actionKey}' already live on task ${clash.id}; duplicate prevented"
            )
        }
        return GuardDecision(true, "Action claimed")
    }

    private fun liveLoad(agentId: String): Int = tasks.values.count {
        it.assignedAgentId == agentId &&
            (it.status == CollectiveTaskStatus.ASSIGNED || it.status == CollectiveTaskStatus.RUNNING)
    }

    private fun liveResourceCost(): Int = tasks.values
        .filter { it.status == CollectiveTaskStatus.ASSIGNED || it.status == CollectiveTaskStatus.RUNNING }
        .sumOf { it.resourceCost }

    /**
     * Resource-aware assignment: picks the best-performing enabled agent with
     * the required role that still has parallel capacity, respecting the
     * controller's total resource budget and the duplicate-action guard.
     */
    fun assign(taskId: String, resourceBudget: Int = Int.MAX_VALUE): GuardDecision {
        val task = tasks[taskId] ?: return GuardDecision(false, "Unknown task: $taskId")
        if (task.status != CollectiveTaskStatus.QUEUED) {
            return GuardDecision(false, "Task $taskId is ${task.status}, not QUEUED")
        }
        val unmet = task.dependencies.filter { tasks[it]?.status != CollectiveTaskStatus.DONE }
        if (unmet.isNotEmpty()) return GuardDecision(false, "Dependencies not done: $unmet")
        val guard = claimAction(taskId)
        if (!guard.allowed) return guard
        if (liveResourceCost() + task.resourceCost > resourceBudget) {
            return GuardDecision(false, "Resource budget $resourceBudget would be exceeded")
        }
        val performance = evaluatePerformance().associateBy { it.agentId }
        val candidate = agents
            .filter { it.enabled && it.role == task.requiredRole && liveLoad(it.id) < it.maxParallelTasks }
            .maxByOrNull { performance[it.id]?.score() ?: 0.5 }
            ?: return GuardDecision(false, "No available agent for role ${task.requiredRole}")
        task.assignedAgentId = candidate.id
        task.status = CollectiveTaskStatus.ASSIGNED
        return GuardDecision(true, "Assigned to ${candidate.id}")
    }

    /** Assigns every ready queued task that fits in the resource budget. */
    fun schedule(resourceBudget: Int = Int.MAX_VALUE): Map<String, GuardDecision> {
        val plan = planCollaboratively("")
        val result = LinkedHashMap<String, GuardDecision>()
        for (id in plan.orderedTaskIds) {
            val t = tasks[id] ?: continue
            if (t.status == CollectiveTaskStatus.QUEUED) result[id] = assign(id, resourceBudget)
        }
        return result
    }

    fun recordExchange(message: ExchangeMessage) {
        messages.add(message)
    }

    fun recordResult(taskId: String, summary: String, confidence: Double?, success: Boolean): GuardDecision {
        val task = tasks[taskId] ?: return GuardDecision(false, "Unknown task: $taskId")
        task.resultSummary = summary
        task.confidence = confidence?.coerceIn(0.0, 1.0)
        task.status = if (success) CollectiveTaskStatus.DONE else CollectiveTaskStatus.FAILED
        return GuardDecision(true, "Result recorded")
    }

    /**
     * Independent verification: the producing agent can never verify its own
     * result. Non-independent verdicts are refused, not silently accepted.
     */
    fun verify(taskId: String, verifierAgentId: String, approved: Boolean, notes: String): GuardDecision {
        val task = tasks[taskId] ?: return GuardDecision(false, "Unknown task: $taskId")
        val independent = verifierAgentId != task.assignedAgentId
        if (!independent) {
            return GuardDecision(false, "Self-verification refused: verifier produced the result")
        }
        verdicts.add(VerificationVerdict(taskId, verifierAgentId, approved, notes, independent = true))
        if (!approved && task.status == CollectiveTaskStatus.DONE) {
            task.status = CollectiveTaskStatus.BLOCKED
        }
        return GuardDecision(true, "Independent verdict recorded")
    }

    /** Conflicting results: same actionKey, different non-empty results. */
    fun detectConflicts(): List<ConflictReport> {
        return tasks.values
            .filter { !it.resultSummary.isNullOrBlank() }
            .groupBy { it.actionKey }
            .filter { (_, group) -> group.map { it.resultSummary!!.trim() }.distinct().size > 1 }
            .map { (key, group) ->
                ConflictReport(
                    taskIds = group.map { it.id },
                    actionKey = key,
                    reason = "Different results reported for the same action '$key'"
                )
            }
    }

    fun evaluatePerformance(): List<AgentPerformance> {
        return agents.map { agent ->
            val mine = tasks.values.filter { it.assignedAgentId == agent.id }
            val myTaskIds = mine.map { it.id }.toSet()
            val myVerdicts = verdicts.filter { it.taskId in myTaskIds }
            val confidences = mine.mapNotNull { it.confidence }
            AgentPerformance(
                agentId = agent.id,
                completed = mine.count { it.status == CollectiveTaskStatus.DONE },
                failed = mine.count { it.status == CollectiveTaskStatus.FAILED },
                verifiedApprovals = myVerdicts.count { it.approved },
                verifiedRejections = myVerdicts.count { !it.approved },
                averageConfidence = if (confidences.isEmpty()) null else confidences.average()
            )
        }
    }

    /** Task reassignment: back to the queue, previous agent released. */
    fun reassign(taskId: String, reason: String): GuardDecision {
        val task = tasks[taskId] ?: return GuardDecision(false, "Unknown task: $taskId")
        if (task.status == CollectiveTaskStatus.DONE) {
            return GuardDecision(false, "Completed task cannot be reassigned")
        }
        task.assignedAgentId = null
        task.status = CollectiveTaskStatus.QUEUED
        task.reassignments++
        messages.add(
            ExchangeMessage(
                id = "reassign-$taskId-${task.reassignments}",
                fromAgentId = "master-controller",
                toAgentId = null,
                taskId = taskId,
                kind = ExchangeKind.WARNING,
                payloadSummary = "Reassigned: $reason",
                timestampMs = System.currentTimeMillis()
            )
        )
        return GuardDecision(true, "Task re-queued for reassignment")
    }

    companion object {
        /** The standard 12-role roster. Agents are roles, not separate models. */
        fun defaultRoster(): List<CollectiveAgent> = AgentRole.values().map { role ->
            CollectiveAgent(
                id = "agent-" + role.name.lowercase().replace('_', '-'),
                role = role,
                displayName = role.name.lowercase().replace('_', ' ')
                    .replaceFirstChar { it.uppercase() } + " Agent"
            )
        }
    }
}
