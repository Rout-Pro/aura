package com.aura.aura_ui.intelligence

import kotlin.math.exp

/**
 * Personal Context Engine: retrieves only the context relevant to what the
 * user just said, from AURA's own stores (conversation memory, recent
 * tasks, projects, preferences, reminders, routines, outcomes). Relevance
 * is scored, never assumed — an item with no overlap is not returned, and
 * context is never invented to fill a gap.
 */
object PersonalContextEngine {

    data class ScoredItem(val item: ContextItem, val score: Double)

    sealed interface ProjectResolution {
        data class Single(val project: ProjectMemory) : ProjectResolution
        data class Clarify(val options: List<ProjectMemory>) : ProjectResolution
        data object None : ProjectResolution
    }

    private val STOP_WORDS = setOf(
        "the", "a", "an", "my", "me", "i", "to", "of", "and", "or", "is", "it",
        "mera", "meri", "mujhe", "karo", "kar", "do", "hai", "kya", "ye", "wo",
        "continue", "project", "resume", "phir", "se", "wala", "wali",
    )

    fun tokens(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

    /**
     * Rank [items] against [query]: token overlap (title counts double),
     * recency decay (half-life ~14 days), and the item's own weight.
     * Only positive scores come back.
     */
    fun retrieve(
        query: String,
        items: List<ContextItem>,
        nowEpochMs: Long,
        limit: Int = 5,
    ): List<ScoredItem> {
        val queryTokens = tokens(query)
        if (queryTokens.isEmpty()) return emptyList()
        return items
            .map { item ->
                val titleTokens = tokens(item.title)
                val textTokens = tokens(item.text)
                val overlap = queryTokens.count { it in titleTokens } * 2.0 +
                    queryTokens.count { it in textTokens }
                if (overlap == 0.0) return@map ScoredItem(item, 0.0)
                val ageDays = ((nowEpochMs - item.atEpochMs).coerceAtLeast(0L)) / 86_400_000.0
                val recency = exp(-ageDays / 14.0)
                ScoredItem(item, overlap * item.weight * (0.4 + 0.6 * recency))
            }
            .filter { it.score > 0.0 }
            .sortedByDescending { it.score }
            .take(limit)
    }

    /**
     * "Continue my project" resolution. A named project matches by token
     * overlap; a generic request with several live projects asks which one
     * instead of guessing.
     */
    fun resolveProject(query: String, projects: List<ProjectMemory>, nowEpochMs: Long): ProjectResolution {
        val live = projects.filter { it.expiresAtEpochMs == 0L || it.expiresAtEpochMs > nowEpochMs }
        if (live.isEmpty()) return ProjectResolution.None
        val queryTokens = tokens(query)
        val named = live.filter { project ->
            val nameTokens = tokens(project.name)
            nameTokens.isNotEmpty() && nameTokens.any { it in queryTokens }
        }
        return when {
            named.size == 1 -> ProjectResolution.Single(named.first())
            named.size > 1 -> ProjectResolution.Clarify(
                named.sortedByDescending { it.lastTouchedAtEpochMs },
            )
            live.size == 1 -> ProjectResolution.Single(live.first())
            else -> ProjectResolution.Clarify(
                live.sortedByDescending { it.lastTouchedAtEpochMs }.take(4),
            )
        }
    }

    /** True for "continue my project" / "project continue karo" style asks. */
    fun isContinueProjectRequest(utterance: String): Boolean {
        val text = utterance.lowercase()
        val mentionsProject = "project" in text
        val wantsContinue = listOf(
            "continue", "resume", "aage badhao", "wapas", "phir se shuru",
            "continue karo", "chalu karo",
        ).any { it in text }
        return mentionsProject && wantsContinue
    }
}

/**
 * Adaptive Memory metadata over the existing memory store: relevance and
 * expiration for entries/projects, without a second memory engine. The
 * existing store stays the source of truth; this only scores and ages it.
 * Sensitive content is never silently stored here — projects are added by
 * the user (or confirmed by them) and stay editable/deletable in the
 * dashboard and the existing Memory screen.
 */
object AdaptiveMemory {

    /** 0..1 relevance: pinned and well-confirmed memories age slowest. */
    fun relevance(
        createdAtEpochMs: Long,
        lastConfirmedAtEpochMs: Long,
        confirmations: Int,
        pinned: Boolean,
        nowEpochMs: Long,
    ): Double {
        if (pinned) return 1.0
        val freshest = maxOf(createdAtEpochMs, lastConfirmedAtEpochMs)
        val ageDays = ((nowEpochMs - freshest).coerceAtLeast(0L)) / 86_400_000.0
        val halfLifeDays = 30.0 + confirmations.coerceAtMost(10) * 15.0
        return exp(-ageDays * 0.693 / halfLifeDays).coerceIn(0.0, 1.0)
    }

    fun projectRelevance(project: ProjectMemory, nowEpochMs: Long): Double {
        if (project.expiresAtEpochMs in 1..nowEpochMs) return 0.0
        val ageDays = ((nowEpochMs - project.lastTouchedAtEpochMs).coerceAtLeast(0L)) / 86_400_000.0
        return exp(-ageDays / 21.0).coerceIn(0.0, 1.0)
    }

    fun isExpired(expiresAtEpochMs: Long, nowEpochMs: Long): Boolean =
        expiresAtEpochMs in 1..nowEpochMs
}
