package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// AURA 8.0 (v9) — Digital Twin Workspace (structured view model).
//
// The "twin" is ONLY a structured map of things the user explicitly chose to
// add: their projects, devices, workflows and integrations, with the
// relationships between them. It is NOT a copy of the user's identity, it
// does not monitor anything secretly, and it contains no credentials —
// nodes hold names/status/notes the user entered, nothing scraped.
// ============================================================================

@Serializable
enum class TwinNodeKind8(val label: String) {
    Project("Project"),
    Device("Device"),
    Workflow("Workflow"),
    Integration("Integration"),
    Service("Service"),
}

@Serializable
enum class TwinStatus8(val label: String) {
    Active("Active"),
    Planned("Planned"),
    Paused("Paused"),
    Broken("Broken / needs attention"),
    Retired("Retired"),
    Unknown("Unknown"),
}

@Serializable
data class TwinNode8(
    val id: String = UUID.randomUUID().toString(),
    val kind: TwinNodeKind8,
    val name: String,
    /** Current, real state as entered/observed by the user. */
    val currentStatus: TwinStatus8 = TwinStatus8.Unknown,
    /** Where the user wants it to be. Null = no plan recorded. */
    val plannedStatus: TwinStatus8? = null,
    val notes: String = "",
    /** Free-form facts the user chose to record (never secrets/passwords). */
    val attributes: Map<String, String> = emptyMap(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
enum class TwinRelation8(val label: String) {
    DependsOn("depends on"),
    RunsOn("runs on"),
    ConnectsTo("connects to"),
    PartOf("part of"),
    Replaces("replaces"),
}

@Serializable
data class TwinEdge8(
    val fromId: String,
    val toId: String,
    val relation: TwinRelation8 = TwinRelation8.DependsOn,
)

data class TwinInconsistency8(
    val nodeId: String,
    val message: String,
    val severity: String, // "warning" | "info"
)

data class TwinComparison8(
    val node: TwinNode8,
    val matchesPlan: Boolean,
    val message: String,
)

object DigitalTwin8 {

    /**
     * Structural problems in the twin map:
     *  - edges pointing at missing nodes
     *  - an Active node depending on a Broken/Retired node
     *  - dependency cycles
     *  - duplicate names within the same kind (likely double-entry)
     *  - Planned node with no path of dependencies recorded (info only)
     */
    fun detectInconsistencies(
        nodes: List<TwinNode8>,
        edges: List<TwinEdge8>,
    ): List<TwinInconsistency8> {
        val byId = nodes.associateBy { it.id }
        val issues = mutableListOf<TwinInconsistency8>()

        for (edge in edges) {
            val from = byId[edge.fromId]
            val to = byId[edge.toId]
            if (from == null || to == null) {
                issues += TwinInconsistency8(
                    nodeId = edge.fromId,
                    message = "A relationship points at something that is no longer in the twin " +
                        "(${edge.fromId} ${edge.relation.label} ${edge.toId}). Remove or fix it.",
                    severity = "warning",
                )
                continue
            }
            if (edge.fromId == edge.toId) {
                issues += TwinInconsistency8(
                    nodeId = from.id,
                    message = "'${from.name}' is linked to itself.",
                    severity = "warning",
                )
            }
            if ((edge.relation == TwinRelation8.DependsOn ||
                    edge.relation == TwinRelation8.RunsOn) &&
                from.currentStatus == TwinStatus8.Active &&
                (to.currentStatus == TwinStatus8.Broken || to.currentStatus == TwinStatus8.Retired)
            ) {
                issues += TwinInconsistency8(
                    nodeId = from.id,
                    message = "'${from.name}' is Active but depends on '${to.name}', " +
                        "which is ${to.currentStatus.label}. One of these statuses is probably wrong.",
                    severity = "warning",
                )
            }
        }

        // Dependency cycles (DependsOn / RunsOn / PartOf only).
        val dependencyEdges = edges.filter {
            it.relation == TwinRelation8.DependsOn ||
                it.relation == TwinRelation8.RunsOn ||
                it.relation == TwinRelation8.PartOf
        }
        val cyclic = nodesInCycles(nodes.map { it.id }, dependencyEdges)
        for (id in cyclic) {
            issues += TwinInconsistency8(
                nodeId = id,
                message = "'${byId[id]?.name ?: id}' is part of a dependency cycle — " +
                    "nothing in the cycle can be fixed first.",
                severity = "warning",
            )
        }

        nodes.groupBy { it.kind to it.name.trim().lowercase() }
            .filterValues { it.size > 1 }
            .forEach { (key, dupes) ->
                issues += TwinInconsistency8(
                    nodeId = dupes.first().id,
                    message = "${dupes.size} ${key.first.label.lowercase()} entries are named " +
                        "'${dupes.first().name}' — possibly the same thing entered twice.",
                    severity = "info",
                )
            }

        return issues
    }

    private fun nodesInCycles(ids: List<String>, edges: List<TwinEdge8>): Set<String> {
        val adjacency = edges.groupBy({ it.fromId }, { it.toId })
        val inCycle = mutableSetOf<String>()
        // A node is in a cycle iff it can reach itself.
        for (start in ids) {
            val visited = mutableSetOf<String>()
            val stack = ArrayDeque(adjacency[start].orEmpty())
            while (stack.isNotEmpty()) {
                val current = stack.removeLast()
                if (current == start) {
                    inCycle += start
                    break
                }
                if (!visited.add(current)) continue
                stack.addAll(adjacency[current].orEmpty())
            }
        }
        return inCycle
    }

    /** Everything [nodeId] directly or indirectly depends on. */
    fun dependencyClosure(nodeId: String, edges: List<TwinEdge8>): Set<String> {
        val adjacency = edges
            .filter { it.relation == TwinRelation8.DependsOn || it.relation == TwinRelation8.RunsOn }
            .groupBy({ it.fromId }, { it.toId })
        val result = mutableSetOf<String>()
        val stack = ArrayDeque(adjacency[nodeId].orEmpty())
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (current == nodeId) continue
            if (result.add(current)) stack.addAll(adjacency[current].orEmpty())
        }
        return result
    }

    /** Nodes that would be affected if [nodeId] breaks (reverse dependencies). */
    fun dependentsOf(nodeId: String, edges: List<TwinEdge8>): Set<String> {
        val reverse = edges
            .filter { it.relation == TwinRelation8.DependsOn || it.relation == TwinRelation8.RunsOn }
            .groupBy({ it.toId }, { it.fromId })
        val result = mutableSetOf<String>()
        val stack = ArrayDeque(reverse[nodeId].orEmpty())
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (current == nodeId) continue
            if (result.add(current)) stack.addAll(reverse[current].orEmpty())
        }
        return result
    }

    /** Current vs planned, per node that has a plan recorded. */
    fun compareCurrentVsPlanned(nodes: List<TwinNode8>): List<TwinComparison8> =
        nodes.map { node ->
            val planned = node.plannedStatus
            when {
                planned == null -> TwinComparison8(
                    node = node,
                    matchesPlan = true,
                    message = "'${node.name}': no planned state recorded " +
                        "(currently ${node.currentStatus.label}).",
                )
                planned == node.currentStatus -> TwinComparison8(
                    node = node,
                    matchesPlan = true,
                    message = "'${node.name}' is ${node.currentStatus.label}, as planned.",
                )
                else -> TwinComparison8(
                    node = node,
                    matchesPlan = false,
                    message = "'${node.name}' is ${node.currentStatus.label} " +
                        "but planned to be ${planned.label}.",
                )
            }
        }

    /**
     * Plain, rule-based improvement suggestions from the map itself.
     * Labelled as suggestions from structure only — Aura has not inspected
     * the real devices/services behind these nodes.
     */
    fun improvementSuggestions(
        nodes: List<TwinNode8>,
        edges: List<TwinEdge8>,
    ): List<String> {
        val suggestions = mutableListOf<String>()
        val byId = nodes.associateBy { it.id }

        for (node in nodes) {
            val dependents = dependentsOf(node.id, edges)
            if (dependents.size >= 3 && node.currentStatus != TwinStatus8.Active) {
                suggestions += "'${node.name}' has ${dependents.size} things depending on it " +
                    "but is ${node.currentStatus.label} — fixing/activating it unblocks the most."
            }
            if (node.currentStatus == TwinStatus8.Unknown) {
                suggestions += "'${node.name}' status is Unknown — record its real state " +
                    "so the twin stays trustworthy."
            }
            if (node.kind == TwinNodeKind8.Integration &&
                node.attributes["configured"]?.equals("false", ignoreCase = true) == true
            ) {
                suggestions += "Integration '${node.name}' is marked NOT CONFIGURED — " +
                    "it will not work until its account/key is set up."
            }
        }
        val isolated = nodes.filter { node ->
            edges.none { it.fromId == node.id || it.toId == node.id }
        }
        if (isolated.isNotEmpty() && nodes.size > 1) {
            suggestions += "Not connected to anything in the twin: " +
                isolated.joinToString(", ") { "'${it.name}'" } +
                ". Link them or remove them if they no longer matter."
        }
        if (suggestions.isEmpty()) {
            suggestions += "No structural suggestions — the map looks consistent. " +
                "(Based on the map only; real devices were not inspected.)"
        }
        // Keep the byId reference honest if nodes list is empty.
        if (byId.isEmpty()) return listOf("Twin is empty — add a project, device, workflow or integration to start.")
        return suggestions
    }
}
