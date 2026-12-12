package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Universal Workspace index.
 *
 * One unified, keyword-searchable index over everything AURA holds:
 * projects, tasks, agents, workflows, knowledge, documents, research,
 * software, creative work, simulations, devices and activity.
 *
 * Honest label: this is a local KEYWORD index (token overlap scoring),
 * not semantic/vector search and not cloud search. Nothing leaves the
 * phone through this class. Timelines and cross-project references are
 * plain data the UI can render; continuity state lets work resume where
 * it stopped.
 */

enum class WorkspaceItemKind {
    PROJECT, TASK, AGENT, WORKFLOW, KNOWLEDGE, DOCUMENT, RESEARCH,
    SOFTWARE, CREATIVE, SIMULATION, DEVICE, ACTIVITY,
}

data class WorkspaceItem(
    val id: String,
    val kind: WorkspaceItemKind,
    val title: String,
    val body: String = "",
    val tags: List<String> = emptyList(),
    /** Project this item belongs to, if any (cross-project references). */
    val projectId: String = "",
    /** Ids of related items in other projects/kinds. */
    val references: List<String> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
) {
    init {
        require(id.isNotBlank()) { "workspace item id must not be blank" }
        require(title.isNotBlank()) { "workspace item title must not be blank" }
    }
}

data class WorkspaceSearchHit(
    val item: WorkspaceItem,
    val score: Double,
    val matchedTerms: List<String>,
)

/** One entry on a unified timeline. */
data class TimelineEntry(
    val itemId: String,
    val kind: WorkspaceItemKind,
    val title: String,
    val action: String,
    val atEpochMs: Long,
)

/**
 * Where work left off, so a project/task can continue across sessions.
 * Stored by the caller; this is only the model.
 */
data class ContinuityState(
    val projectId: String,
    val lastStageLabel: String = "",
    val nextStep: String = "",
    val openQuestions: List<String> = emptyList(),
    val lastActiveEpochMs: Long = 0L,
    val summary: String = "",
)

/**
 * In-memory keyword index. Callers feed it items from their own stores
 * (projects, memory, documents, ...); it owns no persistence itself.
 */
class UniversalWorkspaceIndex {
    private val items = LinkedHashMap<String, WorkspaceItem>()
    private val timeline = mutableListOf<TimelineEntry>()
    private val continuity = mutableMapOf<String, ContinuityState>()

    /** Insert or replace an item; records a timeline entry. */
    fun upsert(item: WorkspaceItem, action: String = "updated") {
        val isNew = !items.containsKey(item.id)
        items[item.id] = item
        timeline += TimelineEntry(
            itemId = item.id,
            kind = item.kind,
            title = item.title,
            action = if (isNew) "created" else action,
            atEpochMs = maxOf(item.updatedAtEpochMs, item.createdAtEpochMs),
        )
    }

    fun remove(itemId: String): Boolean = items.remove(itemId) != null

    fun item(itemId: String): WorkspaceItem? = items[itemId]

    fun allItems(): List<WorkspaceItem> = items.values.toList()

    fun itemsOfKind(kind: WorkspaceItemKind): List<WorkspaceItem> =
        items.values.filter { it.kind == kind }

    fun itemsInProject(projectId: String): List<WorkspaceItem> =
        items.values.filter { it.projectId == projectId || it.id == projectId }

    /** Items this item references, plus items that reference it. */
    fun crossReferences(itemId: String): List<WorkspaceItem> {
        val self = items[itemId] ?: return emptyList()
        val outgoing = self.references.mapNotNull { items[it] }
        val incoming = items.values.filter { itemId in it.references }
        return (outgoing + incoming).distinctBy { it.id }
    }

    /**
     * Keyword search: title matches weigh most, then tags, then body.
     * Deterministic; ties break by most-recently-updated, then id.
     */
    fun search(
        query: String,
        kinds: Set<WorkspaceItemKind> = emptySet(),
        limit: Int = 20,
    ): List<WorkspaceSearchHit> {
        val terms = tokenize(query)
        if (terms.isEmpty()) return emptyList()
        return items.values
            .filter { kinds.isEmpty() || it.kind in kinds }
            .mapNotNull { item ->
                val titleTokens = tokenize(item.title)
                val tagTokens = item.tags.flatMap { tokenize(it) }
                val bodyTokens = tokenize(item.body)
                var score = 0.0
                val matched = mutableListOf<String>()
                for (term in terms) {
                    var termScore = 0.0
                    if (term in titleTokens) termScore += 3.0
                    if (term in tagTokens) termScore += 2.0
                    if (term in bodyTokens) termScore += 1.0
                    if (termScore > 0.0) {
                        score += termScore
                        matched += term
                    }
                }
                if (score <= 0.0) null
                else WorkspaceSearchHit(item, score, matched)
            }
            .sortedWith(
                compareByDescending<WorkspaceSearchHit> { it.score }
                    .thenByDescending { it.item.updatedAtEpochMs }
                    .thenBy { it.item.id }
            )
            .take(limit.coerceAtLeast(0))
    }

    /** Unified timeline, newest first; optionally one project only. */
    fun timeline(projectId: String = "", limit: Int = 50): List<TimelineEntry> {
        val projectItemIds = if (projectId.isBlank()) null
        else itemsInProject(projectId).map { it.id }.toSet()
        return timeline
            .filter { projectItemIds == null || it.itemId in projectItemIds }
            .sortedByDescending { it.atEpochMs }
            .take(limit.coerceAtLeast(0))
    }

    fun saveContinuity(state: ContinuityState) {
        continuity[state.projectId] = state
    }

    fun continuityFor(projectId: String): ContinuityState? = continuity[projectId]

    /** Projects with saved continuity, most recently active first. */
    fun resumableProjects(): List<ContinuityState> =
        continuity.values.sortedByDescending { it.lastActiveEpochMs }

    /** Counts per kind, for an honest "what is in my workspace" summary. */
    fun summaryCounts(): Map<WorkspaceItemKind, Int> =
        WorkspaceItemKind.entries.associateWith { kind ->
            items.values.count { it.kind == kind }
        }.filterValues { it > 0 }

    companion object {
        /** Lowercase alphanumeric tokens; shared by index + query sides. */
        fun tokenize(text: String): List<String> =
            text.lowercase()
                .split(Regex("[^a-z0-9]+"))
                .filter { it.length >= 2 }
    }
}
