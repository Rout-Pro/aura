package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Knowledge Graph helpers (pure logic).
 *
 * User-confirmed relationships are kept strictly separate from AI-inferred
 * ones, and topic clustering is keyword-based — labelled as such, never
 * dressed up as semantic AI clustering.
 */

enum class RelationType {
    RELATED_TO, PART_OF, DEPENDS_ON, CAUSED_BY,
    MENTIONED_WITH, SAME_PROJECT, CONTRADICTS, SUPPORTS
}

enum class RelationOrigin { USER_CONFIRMED, AI_INFERRED }

const val KEYWORD_CLUSTER_LABEL: String =
    "Keyword-based grouping (shared words only) — not semantic AI clustering"

data class GraphNode11(
    val id: String,
    val label: String,
    val kind: String,
    val createdAtMs: Long = 0L,
    val keywords: Set<String> = emptySet()
)

data class GraphEdge11(
    val fromId: String,
    val toId: String,
    val type: RelationType,
    var origin: RelationOrigin,
    var confidence: Double
)

data class TimelineBucket(val dayIndex: Long, val nodeIds: List<String>)

class KnowledgeGraph11Store {

    private val nodes = LinkedHashMap<String, GraphNode11>()
    private val edges = mutableListOf<GraphEdge11>()

    fun allNodes(): List<GraphNode11> = nodes.values.toList()
    fun allEdges(): List<GraphEdge11> = edges.toList()

    fun addNode(node: GraphNode11): GuardDecision {
        if (nodes.containsKey(node.id)) return GuardDecision(false, "Duplicate node id: ${node.id}")
        nodes[node.id] = node
        return GuardDecision(true, "Node added")
    }

    /**
     * AI-inferred edges can never claim full confidence; user-confirmed edges
     * are stored at confidence 1.0. The two origins are never merged.
     */
    fun addEdge(edge: GraphEdge11): GuardDecision {
        if (!nodes.containsKey(edge.fromId) || !nodes.containsKey(edge.toId)) {
            return GuardDecision(false, "Edge endpoint missing: ${edge.fromId} -> ${edge.toId}")
        }
        edge.confidence = when (edge.origin) {
            RelationOrigin.USER_CONFIRMED -> 1.0
            RelationOrigin.AI_INFERRED -> edge.confidence.coerceIn(0.0, 0.99)
        }
        edges.add(edge)
        return GuardDecision(true, "Edge added (${edge.origin})")
    }

    /** Promote an inferred edge to user-confirmed (explicit user action). */
    fun confirmEdge(fromId: String, toId: String, type: RelationType): GuardDecision {
        val edge = edges.firstOrNull { it.fromId == fromId && it.toId == toId && it.type == type }
            ?: return GuardDecision(false, "No such edge to confirm")
        edge.origin = RelationOrigin.USER_CONFIRMED
        edge.confidence = 1.0
        return GuardDecision(true, "Edge confirmed by user")
    }

    fun neighbors(nodeId: String, onlyConfirmed: Boolean = false): List<GraphNode11> {
        val ids = edges
            .filter { it.fromId == nodeId || it.toId == nodeId }
            .filter { !onlyConfirmed || it.origin == RelationOrigin.USER_CONFIRMED }
            .map { if (it.fromId == nodeId) it.toId else it.fromId }
            .distinct()
        return ids.mapNotNull { nodes[it] }
    }

    fun originCounts(): Map<RelationOrigin, Int> =
        edges.groupingBy { it.origin }.eachCount()

    /**
     * Topic clustering by shared keywords. Honest label attached to every
     * result via [KEYWORD_CLUSTER_LABEL].
     */
    fun clusterByKeyword(): Map<String, List<String>> {
        val clusters = LinkedHashMap<String, MutableList<String>>()
        for (node in nodes.values) {
            for (keyword in node.keywords) {
                clusters.getOrPut(keyword.trim().lowercase()) { mutableListOf() }.add(node.id)
            }
        }
        return clusters.filterValues { it.size >= 2 }
            .mapValues { it.value.distinct().sorted() }
    }

    /** Timeline analysis: nodes bucketed by UTC day, oldest first. */
    fun timeline(): List<TimelineBucket> {
        return nodes.values
            .groupBy { it.createdAtMs / 86_400_000L }
            .toSortedMap()
            .map { (day, dayNodes) ->
                TimelineBucket(day, dayNodes.sortedBy { it.createdAtMs }.map { it.id })
            }
    }

    /** Nodes that appeared in a time window (inclusive), oldest first. */
    fun nodesBetween(fromMs: Long, toMs: Long): List<GraphNode11> =
        nodes.values.filter { it.createdAtMs in fromMs..toMs }.sortedBy { it.createdAtMs }
}
