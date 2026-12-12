package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// AURA 8.0 (v9) — Agent Collaboration.
//
// Specialist agents hand work to each other through structured handoffs.
// Hard rules enforced in code, not just in prompts:
//  - An agent can NEVER grant itself (or another agent) more permission.
//    Scope only ever comes from the user / system configuration; any
//    self-grant attempt is detected and rejected ([Collaboration8.checkScope]).
//  - Every handoff is checked against the receiving agent's scope and
//    execution limits before it may run.
//  - Conflicting outputs (two agents deciding the same thing differently)
//    are surfaced, never silently merged.
// ============================================================================

@Serializable
enum class AgentRole8(val label: String) {
    Planning("Planning agent"),
    Reasoning("Reasoning agent"),
    Development("Development agent"),
    Testing("Testing agent"),
}

/** Things an agent might ask to do. Consequential ones need the user. */
@Serializable
enum class AgentCapability8(val label: String, val consequential: Boolean) {
    ReadProject("Read project files/data", consequential = false),
    DraftText("Draft text/code", consequential = false),
    WriteProjectFiles("Write project files", consequential = false),
    RunSimulation("Run simulations", consequential = false),
    SendMessage("Send a message/post", consequential = true),
    DeleteData("Delete data", consequential = true),
    SpendMoney("Spend money / purchase", consequential = true),
    ChangePermissions("Change permissions", consequential = true),
    ControlPhone("Control other apps on the phone", consequential = true),
}

@Serializable
data class AgentProfile8(
    val role: AgentRole8,
    val displayName: String,
    val description: String,
    /** Scope granted by the USER/system. Agents cannot extend this. */
    val grantedCapabilities: Set<AgentCapability8>,
    val maxStepsPerRun: Int = 20,
    val maxHandoffsPerRun: Int = 8,
)

object AgentProfiles8 {
    val planning = AgentProfile8(
        role = AgentRole8.Planning,
        displayName = "Planner",
        description = "Breaks goals into tasks, dependencies and milestones.",
        grantedCapabilities = setOf(
            AgentCapability8.ReadProject,
            AgentCapability8.DraftText,
        ),
    )
    val reasoning = AgentProfile8(
        role = AgentRole8.Reasoning,
        displayName = "Reasoner",
        description = "Compares options, checks assumptions, runs scenarios.",
        grantedCapabilities = setOf(
            AgentCapability8.ReadProject,
            AgentCapability8.DraftText,
            AgentCapability8.RunSimulation,
        ),
    )
    val development = AgentProfile8(
        role = AgentRole8.Development,
        displayName = "Developer",
        description = "Writes prototype files and documentation in the studio.",
        grantedCapabilities = setOf(
            AgentCapability8.ReadProject,
            AgentCapability8.DraftText,
            AgentCapability8.WriteProjectFiles,
        ),
    )
    val testing = AgentProfile8(
        role = AgentRole8.Testing,
        displayName = "Tester",
        description = "Reviews outputs, looks for inconsistencies and risks.",
        grantedCapabilities = setOf(
            AgentCapability8.ReadProject,
            AgentCapability8.DraftText,
            AgentCapability8.RunSimulation,
        ),
    )

    val all: List<AgentProfile8> = listOf(planning, reasoning, development, testing)

    fun byRole(role: AgentRole8): AgentProfile8 = all.first { it.role == role }
}

/** Structured handoff from one agent to another. */
@Serializable
data class AgentHandoff8(
    val id: String = UUID.randomUUID().toString(),
    val fromRole: AgentRole8,
    val toRole: AgentRole8,
    val taskTitle: String,
    val contextSummary: String = "",
    val inputs: List<String> = emptyList(),
    val expectedOutput: String = "",
    /** Capabilities the receiving agent would need for this handoff. */
    val requiredCapabilities: Set<AgentCapability8> = emptySet(),
    val createdAtMillis: Long = System.currentTimeMillis(),
)

/** One agent's decision/output on a shared topic — used for conflict checks. */
@Serializable
data class AgentDecision8(
    val role: AgentRole8,
    val topic: String,
    val decision: String,
    val rationale: String = "",
    val atMillis: Long = System.currentTimeMillis(),
)

data class AgentConflict8(
    val topic: String,
    val decisions: List<AgentDecision8>,
    val message: String,
)

data class ScopeCheck8(
    val allowed: Boolean,
    val violations: List<String>,
)

@Serializable
data class CollaborationLogEntry8(
    val atMillis: Long = System.currentTimeMillis(),
    val actor: String,
    val action: String,
    val detail: String = "",
    val outcome: String = "ok",
)

/** Bounded monitoring log for collaboration runs. */
class CollaborationMonitor8(private val maxEntries: Int = 300) {
    private val entries = mutableListOf<CollaborationLogEntry8>()

    fun log(actor: String, action: String, detail: String = "", outcome: String = "ok") {
        entries += CollaborationLogEntry8(
            actor = actor,
            action = action,
            detail = detail,
            outcome = outcome,
        )
        if (entries.size > maxEntries) {
            entries.subList(0, entries.size - maxEntries).clear()
        }
    }

    fun entries(): List<CollaborationLogEntry8> = entries.toList()
    fun failures(): List<CollaborationLogEntry8> = entries.filter { it.outcome != "ok" }
}

object Collaboration8 {

    /**
     * Scope check for a handoff. Fails when:
     *  - the receiver was not granted a required capability, or
     *  - a required capability is consequential (send/delete/spend/
     *    permissions/phone control) — those always need the user directly,
     *    no agent-to-agent handoff can authorise them.
     */
    fun checkHandoffScope(
        handoff: AgentHandoff8,
        receiver: AgentProfile8 = AgentProfiles8.byRole(handoff.toRole),
    ): ScopeCheck8 {
        val violations = mutableListOf<String>()
        for (capability in handoff.requiredCapabilities) {
            if (capability.consequential) {
                violations += "'${capability.label}' is consequential and needs the user's " +
                    "explicit approval — an agent handoff cannot grant it."
            } else if (capability !in receiver.grantedCapabilities) {
                violations += "${receiver.displayName} was not granted '${capability.label}'."
            }
        }
        return ScopeCheck8(allowed = violations.isEmpty(), violations = violations)
    }

    /**
     * An agent asking for more scope. ALWAYS denied here: only the user can
     * widen an agent's scope, in settings. This function exists so every
     * code path that receives such a request has one obvious, tested gate.
     */
    fun checkScopeExpansionRequest(
        requestingRole: AgentRole8,
        requested: Set<AgentCapability8>,
        requestedByUser: Boolean,
    ): ScopeCheck8 {
        if (requestedByUser) return ScopeCheck8(allowed = true, violations = emptyList())
        return ScopeCheck8(
            allowed = false,
            violations = listOf(
                "${AgentProfiles8.byRole(requestingRole).displayName} asked for " +
                    requested.joinToString(", ") { it.label } +
                    ". Agents cannot grant themselves permission — only the user can, in settings.",
            ),
        )
    }

    /** Execution limits for one collaboration run. */
    fun checkExecutionLimits(
        profile: AgentProfile8,
        stepsUsed: Int,
        handoffsUsed: Int,
    ): ScopeCheck8 {
        val violations = mutableListOf<String>()
        if (stepsUsed > profile.maxStepsPerRun) {
            violations += "${profile.displayName} exceeded its step limit " +
                "($stepsUsed > ${profile.maxStepsPerRun}). Run stopped."
        }
        if (handoffsUsed > profile.maxHandoffsPerRun) {
            violations += "${profile.displayName} exceeded its handoff limit " +
                "($handoffsUsed > ${profile.maxHandoffsPerRun}). Run stopped."
        }
        return ScopeCheck8(allowed = violations.isEmpty(), violations = violations)
    }

    /**
     * Conflict detection: same topic (normalised), different decisions from
     * different agents. Conflicts are reported for the user/coordinator to
     * resolve — never auto-merged.
     */
    fun detectConflicts(decisions: List<AgentDecision8>): List<AgentConflict8> {
        return decisions
            .groupBy { it.topic.trim().lowercase() }
            .values
            .mapNotNull { sameTopic ->
                val distinctDecisions = sameTopic
                    .map { it.decision.trim().lowercase() }
                    .distinct()
                val distinctRoles = sameTopic.map { it.role }.distinct()
                if (distinctDecisions.size < 2 || distinctRoles.size < 2) {
                    return@mapNotNull null
                }
                AgentConflict8(
                    topic = sameTopic.first().topic,
                    decisions = sameTopic,
                    message = "Agents disagree on '${sameTopic.first().topic}': " +
                        sameTopic.joinToString("; ") {
                            "${AgentProfiles8.byRole(it.role).displayName} → ${it.decision}"
                        } +
                        ". Needs a decision before work continues on this topic.",
                )
            }
    }
}
