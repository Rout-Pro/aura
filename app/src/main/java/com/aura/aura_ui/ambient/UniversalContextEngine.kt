package com.aura.aura_ui.ambient

import com.aura.aura_ui.intelligence.PersonalContextEngine
import kotlin.math.exp

/**
 * Ambient / Universal Context Engine: relevance-scored retrieval across
 * conversation, tasks, projects, preferences, reminders, routines,
 * documents, notes, research and memory — gathered from the existing
 * stores by [AmbientContextSources], scored here.
 *
 * Pure and deterministic, like the v8 engines it builds on: tokenisation is
 * reused from [PersonalContextEngine.tokens] (one tokenizer, no drift), and
 * the scoring keeps v8's shape (title overlap counts double, ~14-day
 * recency decay, per-item weight) with two ambient additions:
 *  - the [EvidenceClass] rank factor, so verified records outrank inferred
 *    ones and predictions at equal relevance;
 *  - project isolation: when the query names one project, items belonging
 *    to OTHER projects are excluded outright. Unscoped items (memory,
 *    preferences) may still appear; unrelated projects never mix.
 *
 * An item with no overlap is never returned, and an empty result renders as
 * an honest "nothing relevant saved" — context is never invented.
 */
object UniversalContextEngine {

    data class ScoredItem(val item: AmbientContextItem, val score: Double)

    /**
     * "Continue the same project" resolution:
     *  - exactly one match -> [Single];
     *  - several matches (or a generic request with several live projects)
     *    -> [Clarify] with the choices, never a guess;
     *  - no match -> [None]. A request naming a project that does not exist
     *    is [None] even when other projects do — offering an unrelated
     *    project as "the same project" would be a lie.
     */
    sealed interface ProjectResolution {
        data class Single(val project: AmbientProjectRef) : ProjectResolution
        data class Clarify(val options: List<AmbientProjectRef>) : ProjectResolution
        data object None : ProjectResolution
    }

    private const val DAY_MS = 86_400_000.0
    private const val MAX_CLARIFY_OPTIONS = 4

    /**
     * Continue-request words v8's tokenizer does not already drop. They say
     * "resume something", never WHICH project, so they must not turn a
     * generic request into a named one that resolves to [ProjectResolution.None].
     */
    private val CONTINUE_WORDS = setOf(
        "chalu", "shuru", "aage", "badhao", "wapas", "dobara", "same",
        "wahi", "usi", "usko", "start", "open", "kholo", "chalao", "last",
        "previous", "purana", "purani",
    )

    /**
     * Rank [items] against [query]. [focusProjectId], when set, restricts
     * the result to that project plus unscoped items. Only positive scores
     * come back, best first.
     */
    fun retrieve(
        query: String,
        items: List<AmbientContextItem>,
        nowEpochMs: Long,
        limit: Int = 6,
        focusProjectId: String? = null,
    ): List<ScoredItem> {
        val queryTokens = PersonalContextEngine.tokens(query)
        if (queryTokens.isEmpty() || items.isEmpty()) return emptyList()

        val namedProjectId = focusProjectId ?: namedProjectId(query, items)
        val scoped = if (namedProjectId == null) {
            items
        } else {
            items.filter { it.projectId.isBlank() || it.projectId == namedProjectId }
        }

        return scoped
            .map { item ->
                val titleTokens = PersonalContextEngine.tokens(item.title)
                val textTokens = PersonalContextEngine.tokens(item.text)
                val overlap = queryTokens.count { it in titleTokens } * 2.0 +
                    queryTokens.count { it in textTokens }
                if (overlap == 0.0) return@map ScoredItem(item, 0.0)
                val ageDays = (nowEpochMs - item.atEpochMs).coerceAtLeast(0L) / DAY_MS
                val recency = exp(-ageDays / 14.0)
                val score = overlap * item.weight * item.evidence.rankFactor *
                    (0.4 + 0.6 * recency)
                ScoredItem(item, score)
            }
            .filter { it.score > 0.0 }
            .sortedByDescending { it.score }
            .take(limit.coerceAtLeast(0))
    }

    /**
     * The one project the query names, if exactly one project among [items]
     * is named. Naming two projects (or none) means no automatic scoping —
     * the caller resolves ambiguity instead of the engine guessing.
     */
    fun namedProjectId(query: String, items: List<AmbientContextItem>): String? {
        val queryTokens = PersonalContextEngine.tokens(query)
        val lower = query.lowercase()
        val named = items
            .filter { it.projectId.isNotBlank() && it.projectName.isNotBlank() }
            .distinctBy { it.projectId }
            .filter { item -> nameMatches(item.projectName, queryTokens, lower) }
        return named.singleOrNull()?.projectId
    }

    /**
     * Resolve "continue my project" / "R2 Pro wala project continue karo".
     * Distinctive tokens are what remains after v8's stop-word removal
     * ("continue", "project", "mera", "karo" …), so a generic request has
     * none and a named request carries the project's name tokens.
     */
    fun resolveContinueProject(
        query: String,
        projects: List<AmbientProjectRef>,
        nowEpochMs: Long,
    ): ProjectResolution {
        val live = projects.filter { it.isLive(nowEpochMs) }
        if (live.isEmpty()) return ProjectResolution.None
        val queryTokens = PersonalContextEngine.tokens(query)
        val lower = query.lowercase()
        val named = live.filter { nameMatches(it.name, queryTokens, lower) }
        return when {
            named.size == 1 -> ProjectResolution.Single(named.first())
            named.size > 1 -> ProjectResolution.Clarify(
                named.sortedByDescending { it.lastTouchedAtEpochMs }
                    .take(MAX_CLARIFY_OPTIONS),
            )
            // The user named something, but no live project matches it.
            // Honest none — never substitute an unrelated project.
            (queryTokens - CONTINUE_WORDS).isNotEmpty() -> ProjectResolution.None
            live.size == 1 -> ProjectResolution.Single(live.first())
            else -> ProjectResolution.Clarify(
                live.sortedByDescending { it.lastTouchedAtEpochMs }
                    .take(MAX_CLARIFY_OPTIONS),
            )
        }
    }

    /**
     * Merge the same project appearing in both the workspace and project
     * memory (matched by normalised name). The merged ref keeps the
     * workspace id (tasks/documents hang off it), the freshest activity
     * time, and the longer summary.
     */
    fun mergeProjects(projects: List<AmbientProjectRef>): List<AmbientProjectRef> {
        val byName = LinkedHashMap<String, AmbientProjectRef>()
        for (project in projects) {
            val key = normalizeName(project.name)
            if (key.isBlank()) continue
            val existing = byName[key]
            byName[key] = if (existing == null) {
                project
            } else {
                val keepId = when {
                    existing.id.startsWith("eco:") -> existing
                    project.id.startsWith("eco:") -> project
                    else -> existing
                }
                keepId.copy(
                    summary = listOf(existing.summary, project.summary)
                        .maxByOrNull { it.length } ?: "",
                    lastTouchedAtEpochMs = maxOf(
                        existing.lastTouchedAtEpochMs,
                        project.lastTouchedAtEpochMs,
                    ),
                    archived = existing.archived && project.archived,
                    expiresAtEpochMs = when {
                        existing.expiresAtEpochMs == 0L || project.expiresAtEpochMs == 0L -> 0L
                        else -> maxOf(existing.expiresAtEpochMs, project.expiresAtEpochMs)
                    },
                    source = if (existing.source == project.source) {
                        existing.source
                    } else {
                        "workspace+memory"
                    },
                )
            }
        }
        return byName.values.toList()
    }

    /**
     * Render scored items as a labelled context block for a prompt or UI.
     * Every line carries its evidence label and provenance; predictions are
     * explicitly marked as not-yet-true. Empty input renders the honest
     * no-context line instead of filler.
     */
    fun renderContextBlock(scored: List<ScoredItem>): String {
        if (scored.isEmpty()) {
            return "No relevant saved context found. Do not invent any."
        }
        return buildString {
            appendLine("Saved context (labelled by how much it may be trusted):")
            scored.forEach { (item, _) ->
                append("- [").append(item.evidence.label)
                append(" · ").append(item.sourceLabel)
                if (item.projectName.isNotBlank()) {
                    append(" · project \"").append(item.projectName).append('"')
                }
                append("] ").append(item.title)
                val body = item.text.trim()
                if (body.isNotBlank() && body != item.title.trim()) {
                    append(": ").append(body.take(280))
                }
                if (item.evidence == EvidenceClass.PREDICTION) {
                    append(" (a prediction, not a fact)")
                }
                appendLine()
            }
        }.trimEnd()
    }

    /**
     * Name match by token overlap, or by the whole normalised name appearing
     * in the query — the substring path is what lets short names the
     * tokenizer drops ("R2", "AI") still match exactly.
     */
    private fun nameMatches(
        name: String,
        queryTokens: Set<String>,
        queryLowercase: String,
    ): Boolean {
        val nameTokens = PersonalContextEngine.tokens(name)
        if (nameTokens.isNotEmpty() && nameTokens.any { it in queryTokens }) return true
        val normalized = normalizeName(name)
        return normalized.length >= 2 && normalized in normalizeName(queryLowercase)
    }

    private fun normalizeName(text: String): String =
        text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
}
