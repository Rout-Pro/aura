package com.aura.aura_ui.presence.graph

import com.aura.aura_ui.agent.memory.Commitment
import com.aura.aura_ui.agent.memory.MemoryEntry
import com.aura.aura_ui.agent.memory.MemoryType
import com.aura.aura_ui.collective.RelationOrigin
import com.aura.aura_ui.ecosystem.EcoDocument
import com.aura.aura_ui.ecosystem.EcoGraphLink
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Iris v18 — Memory Graph data mapping (pure logic, unit-tested).
 *
 * Every node is a real record from a real store: a saved memory
 * ([MemoryEntry]), an open commitment/reminder ([Commitment]), or an
 * imported Knowledge Hub document ([EcoDocument]). Nothing is invented to
 * make the graph look fuller; an empty store maps to an empty graph and the
 * screen shows an honest empty state.
 *
 * Confirmed vs inferred is never blurred:
 *  - A node is [RelationOrigin.USER_CONFIRMED] only when the user explicitly
 *    kept it: a memory they pinned or added themselves in Settings → Memory
 *    (user-added memories are pinned on save), or a document they imported.
 *    A memory Iris saved from conversation on its own stays AI_INFERRED
 *    until the user pins it.
 *  - An edge is USER_CONFIRMED only for a link the user created themselves
 *    in the Workspace graph ([EcoGraphLink]). Subject links and shared-word
 *    links are derived by Iris and stay AI_INFERRED, labelled as such.
 */

enum class GraphNodeKind(val label: String) {
    FACT("Fact"),
    PREFERENCE("Preference"),
    STYLE("Speaking style"),
    EPISODE("Past conversation"),
    LOG("Task log"),
    REFERENCE("Reference"),
    REMINDER("Reminder"),
    DOCUMENT("Document"),
}

data class MemoryGraphNode(
    val id: String,
    val kind: GraphNodeKind,
    /** Short label drawn under the node. */
    val label: String,
    /** Full text shown in the detail card. */
    val detail: String,
    val origin: RelationOrigin,
    val pinned: Boolean = false,
    val sensitive: Boolean = false,
    val createdAtMs: Long = 0L,
    /** Extra honest facts for the detail card, e.g. "Stated 3 times". */
    val meta: List<String> = emptyList(),
)

data class MemoryGraphEdge(
    val fromId: String,
    val toId: String,
    /** Human label: "Linked by you", "Same subject: diet", "Shared words: …". */
    val label: String,
    val origin: RelationOrigin,
)

data class MemoryGraph(
    val nodes: List<MemoryGraphNode>,
    val edges: List<MemoryGraphEdge>,
) {
    val isEmpty: Boolean get() = nodes.isEmpty()
    fun node(id: String): MemoryGraphNode? = nodes.firstOrNull { it.id == id }
    fun edgesOf(id: String): List<MemoryGraphEdge> =
        edges.filter { it.fromId == id || it.toId == id }
    fun neighborsOf(id: String): List<MemoryGraphNode> =
        edgesOf(id).map { if (it.fromId == id) it.toId else it.fromId }
            .distinct().mapNotNull { node(it) }
}

object MemoryGraphMapper {

    /** Cap so a huge store stays readable and layout stays cheap. */
    const val MAX_NODES = 160
    private const val MAX_EDGES = 400
    private const val LABEL_CHARS = 34

    /**
     * Build the graph from the real stores. [memories] is
     * EncryptedMemoryService.allEntries(), [commitments] its open reminders,
     * [documents]/[links] the EcosystemStore Knowledge Hub + Workspace links.
     */
    fun build(
        memories: List<MemoryEntry>,
        commitments: List<Commitment> = emptyList(),
        documents: List<EcoDocument> = emptyList(),
        links: List<EcoGraphLink> = emptyList(),
    ): MemoryGraph {
        // Pinned first, then most-confirmed, then freshest — the same ranking
        // the prompt and Settings → Memory use, so the cap drops the tail.
        val rankedMemories = memories.sortedWith(
            compareByDescending<MemoryEntry> { it.pinned }
                .thenByDescending { it.confirmations }
                .thenByDescending { it.freshestAtEpochMs },
        )
        val nodes = mutableListOf<MemoryGraphNode>()
        rankedMemories.forEach { entry -> nodes += entry.toNode() }
        commitments.filter { !it.done }.forEach { nodes += it.toNode() }
        documents.forEach { nodes += it.toNode() }
        val kept = nodes.take(MAX_NODES)
        val keptIds = kept.map { it.id }.toSet()

        val edges = mutableListOf<MemoryGraphEdge>()
        val seenPairs = mutableSetOf<Set<String>>()
        fun addEdge(edge: MemoryGraphEdge) {
            if (edge.fromId == edge.toId) return
            if (edge.fromId !in keptIds || edge.toId !in keptIds) return
            if (!seenPairs.add(setOf(edge.fromId, edge.toId))) return
            if (edges.size < MAX_EDGES) edges += edge
        }

        // 1) Links the user created themselves — the only confirmed edges.
        //    Workspace links reference ecosystem ids; a link whose endpoints
        //    are not in this graph is dropped, never faked into a node.
        links.forEach { link ->
            addEdge(
                MemoryGraphEdge(
                    fromId = ecoNodeId(link.fromKind, link.fromId),
                    toId = ecoNodeId(link.toKind, link.toId),
                    label = "Linked by you: ${link.relation}",
                    origin = RelationOrigin.USER_CONFIRMED,
                ),
            )
        }

        // 2) Same subject slot ("diet", "home city") — a real stored field,
        //    but the relationship itself is derived, so it stays inferred.
        rankedMemories.filter { it.subject.isNotBlank() }
            .groupBy { it.subject.trim().lowercase() }
            .values.forEach { group ->
                for (i in group.indices) for (j in i + 1 until group.size) {
                    addEdge(
                        MemoryGraphEdge(
                            fromId = memoryNodeId(group[i].id),
                            toId = memoryNodeId(group[j].id),
                            label = "Same subject: ${group[i].subject.trim()}",
                            origin = RelationOrigin.AI_INFERRED,
                        ),
                    )
                }
            }

        // 3) Shared significant words between memories/documents. Keyword
        //    overlap only — labelled as such, never semantic AI.
        val keywordSets = kept.associate { it.id to keywordsOf(it.detail) }
        val ids = kept.map { it.id }
        for (i in ids.indices) {
            for (j in i + 1 until ids.size) {
                val shared = keywordSets.getValue(ids[i]) intersect keywordSets.getValue(ids[j])
                if (shared.size >= 2) {
                    addEdge(
                        MemoryGraphEdge(
                            fromId = ids[i],
                            toId = ids[j],
                            label = "Shared words: ${shared.sorted().take(3).joinToString(", ")}",
                            origin = RelationOrigin.AI_INFERRED,
                        ),
                    )
                }
            }
        }

        return MemoryGraph(kept, edges)
    }

    fun memoryNodeId(entryId: String): String = "memory:$entryId"
    fun reminderNodeId(commitmentId: String): String = "reminder:$commitmentId"
    fun documentNodeId(documentId: String): String = "document:$documentId"

    /** Workspace link endpoint → graph node id, when the kind is one we show. */
    fun ecoNodeId(kind: String, id: String): String = when (kind.lowercase()) {
        "document", "documents" -> documentNodeId(id)
        "memory", "memories" -> memoryNodeId(id)
        "reminder", "commitment" -> reminderNodeId(id)
        else -> "eco:$kind:$id"
    }

    private fun MemoryEntry.toNode(): MemoryGraphNode = MemoryGraphNode(
        id = memoryNodeId(id),
        kind = when (type) {
            MemoryType.USER, MemoryType.PROJECT -> GraphNodeKind.FACT
            MemoryType.FEEDBACK -> GraphNodeKind.PREFERENCE
            MemoryType.STYLE -> GraphNodeKind.STYLE
            MemoryType.EPISODE -> GraphNodeKind.EPISODE
            MemoryType.ACTION_LOG -> GraphNodeKind.LOG
            MemoryType.REFERENCE -> GraphNodeKind.REFERENCE
        },
        label = shortLabel(text),
        detail = text,
        // Pinned = the user explicitly kept it (or added it themselves,
        // which pins on save). Unpinned conversation memories are Iris's
        // own saving, not user-confirmed.
        origin = if (pinned) RelationOrigin.USER_CONFIRMED else RelationOrigin.AI_INFERRED,
        pinned = pinned,
        sensitive = sensitive,
        createdAtMs = createdAtEpochMs,
        meta = buildList {
            if (pinned) add("Pinned by you")
            if (confirmations > 1) add("Stated $confirmations times")
            if (subject.isNotBlank()) add("Subject: ${subject.trim()}")
            if (sensitive) add("Marked sensitive — never surfaced unprompted")
        },
    )

    private fun Commitment.toNode(): MemoryGraphNode = MemoryGraphNode(
        id = reminderNodeId(id),
        kind = GraphNodeKind.REMINDER,
        label = shortLabel(text),
        detail = text,
        // A reminder exists because the user asked for it.
        origin = RelationOrigin.USER_CONFIRMED,
        createdAtMs = dueAtEpochMs,
        meta = listOf(if (repeatDaily) "Repeats daily" else "One-time reminder"),
    )

    private fun EcoDocument.toNode(): MemoryGraphNode = MemoryGraphNode(
        id = documentNodeId(id),
        kind = GraphNodeKind.DOCUMENT,
        label = shortLabel(name),
        detail = name,
        // The user imported it into the Knowledge Hub themselves.
        origin = RelationOrigin.USER_CONFIRMED,
        createdAtMs = importedAtEpochMs,
        meta = listOf("Knowledge Hub document", mimeType).filter { it.isNotBlank() },
    )

    fun shortLabel(text: String): String {
        val clean = text.replace(Regex("""\s+"""), " ").trim()
        return if (clean.length <= LABEL_CHARS) clean else clean.take(LABEL_CHARS - 1).trimEnd() + "…"
    }

    private val STOP_WORDS = setOf(
        // English filler
        "the", "and", "for", "with", "that", "this", "from", "have", "has", "had",
        "user", "users", "likes", "like", "wants", "want", "prefers", "prefer",
        "always", "never", "every", "about", "their", "they", "them", "then",
        "than", "when", "what", "which", "will", "would", "should", "into",
        // Roman Hinglish filler
        "hai", "hain", "mera", "meri", "mere", "mujhe", "tumhe", "aapko", "karo",
        "karna", "karta", "karti", "bahut", "zyada", "thoda", "wala", "wali",
        "liye", "bhi", "nahi", "kabhi", "roz", "din", "raat", "subah",
    )

    /** Significant lowercase words (4+ letters, no filler) for keyword links. */
    fun keywordsOf(text: String): Set<String> =
        text.lowercase()
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 4 && it !in STOP_WORDS }
            .toSet()

    /** Search filter: nodes whose label/detail/kind match, plus their edges. */
    fun search(graph: MemoryGraph, query: String): MemoryGraph {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return graph
        val matched = graph.nodes.filter {
            q in it.label.lowercase() || q in it.detail.lowercase() ||
                q in it.kind.label.lowercase()
        }
        val ids = matched.map { it.id }.toSet()
        return MemoryGraph(
            matched,
            graph.edges.filter { it.fromId in ids && it.toId in ids },
        )
    }
}

/** A node placed in normalized 0..1 graph space. */
data class PlacedNode(val node: MemoryGraphNode, val x: Float, val y: Float)

/**
 * Deterministic layout (pure): pinned/confirmed nodes sit near the centre,
 * the rest spiral outward on a golden-angle phyllotaxis, so the same store
 * always draws the same graph and no physics loop burns battery. Positions
 * are normalized; the screen scales them into its canvas and applies the
 * user's pan/zoom on top.
 */
object MemoryGraphLayout {
    private const val GOLDEN_ANGLE = 2.39996322972865332 // radians

    fun place(graph: MemoryGraph): List<PlacedNode> {
        val ordered = graph.nodes.sortedWith(
            compareByDescending<MemoryGraphNode> { it.pinned }
                .thenByDescending { it.origin == RelationOrigin.USER_CONFIRMED }
                .thenByDescending { graph.edgesOf(it.id).size }
                .thenBy { it.id },
        )
        if (ordered.isEmpty()) return emptyList()
        if (ordered.size == 1) return listOf(PlacedNode(ordered[0], 0.5f, 0.5f))
        return ordered.mapIndexed { index, node ->
            if (index == 0) {
                PlacedNode(node, 0.5f, 0.5f)
            } else {
                val t = index.toDouble() / ordered.size
                val radius = 0.46 * sqrt(t)
                val angle = index * GOLDEN_ANGLE
                PlacedNode(
                    node = node,
                    x = (0.5 + radius * cos(angle)).toFloat().coerceIn(0.03f, 0.97f),
                    y = (0.5 + radius * sin(angle) * 0.92).toFloat().coerceIn(0.03f, 0.97f),
                )
            }
        }
    }

    /** Nearest placed node within [maxDistance] (normalized units), or null. */
    fun hitTest(placed: List<PlacedNode>, x: Float, y: Float, maxDistance: Float): PlacedNode? =
        placed.minByOrNull { p ->
            val dx = p.x - x
            val dy = p.y - y
            dx * dx + dy * dy
        }?.takeIf { p ->
            val dx = p.x - x
            val dy = p.y - y
            sqrt((dx * dx + dy * dy).toDouble()) <= maxDistance
        }
}
