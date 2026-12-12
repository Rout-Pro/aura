package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable

// ============================================================================
// AURA 8.0 (v9) — Knowledge Intelligence helpers.
//
// Retrieval and clustering here are KEYWORD-based (token overlap), not
// semantic embeddings. Every result is labelled that way so nobody mistakes
// a word match for understanding. Source verification status is recorded,
// never invented: an item is "verified" only when a check actually happened
// and was recorded by the caller.
// ============================================================================

@Serializable
enum class SourceVerification8(val label: String) {
    Verified("Verified source"),
    Unverified("Not verified"),
    Disputed("Disputed / conflicting sources"),
    UserProvided("Provided by the user (not independently checked)"),
}

@Serializable
data class KnowledgeItem8(
    val id: String,
    val title: String,
    val body: String = "",
    /** Which project/workspace this came from — enables cross-project search. */
    val projectId: String = "",
    val projectName: String = "",
    val sourceLabel: String = "",
    val verification: SourceVerification8 = SourceVerification8.Unverified,
    val createdAtMillis: Long = 0L,
    val tags: List<String> = emptyList(),
)

data class KnowledgeHit8(
    val item: KnowledgeItem8,
    /** 0..1 keyword-overlap score. NOT a semantic similarity score. */
    val keywordScore: Double,
    val matchedTerms: List<String>,
    val methodLabel: String = Knowledge8.KEYWORD_LABEL,
)

data class TopicCluster8(
    val topic: String,
    val itemIds: List<String>,
    val methodLabel: String = Knowledge8.KEYWORD_LABEL,
)

data class TimelineBucket8(
    val label: String,
    val items: List<KnowledgeItem8>,
)

object Knowledge8 {

    const val KEYWORD_LABEL: String =
        "Keyword match (word overlap) — not semantic/AI understanding"

    private val stopWords = setOf(
        "the", "a", "an", "and", "or", "of", "to", "in", "on", "for", "is",
        "are", "was", "were", "be", "with", "that", "this", "it", "at", "by",
        "hai", "ka", "ki", "ke", "mein", "aur", "se", "ko", "bhi", "nahi",
    )

    fun tokenize(text: String): List<String> =
        text.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in stopWords }

    /**
     * Cross-project keyword retrieval. Searches title (weighted ×2), tags
     * (×2) and body across ALL supplied items regardless of project, and
     * reports which project each hit came from.
     */
    fun search(
        items: List<KnowledgeItem8>,
        query: String,
        limit: Int = 20,
        onlyVerified: Boolean = false,
    ): List<KnowledgeHit8> {
        val queryTerms = tokenize(query).distinct()
        if (queryTerms.isEmpty()) return emptyList()
        val pool = if (onlyVerified) {
            items.filter { it.verification == SourceVerification8.Verified }
        } else {
            items
        }
        return pool.mapNotNull { item ->
            val titleTerms = tokenize(item.title).toSet()
            val tagTerms = item.tags.flatMap { tokenize(it) }.toSet()
            val bodyTerms = tokenize(item.body).toSet()
            var points = 0.0
            val matched = mutableListOf<String>()
            for (term in queryTerms) {
                var termPoints = 0.0
                if (term in titleTerms) termPoints += 2.0
                if (term in tagTerms) termPoints += 2.0
                if (term in bodyTerms) termPoints += 1.0
                if (termPoints > 0) matched += term
                points += termPoints
            }
            if (matched.isEmpty()) return@mapNotNull null
            val maxPoints = queryTerms.size * 5.0
            KnowledgeHit8(
                item = item,
                keywordScore = (points / maxPoints).coerceIn(0.0, 1.0),
                matchedTerms = matched,
            )
        }.sortedByDescending { it.keywordScore }.take(limit)
    }

    /**
     * Topic clustering by shared frequent keywords: each item joins the
     * cluster of its most frequent significant term that also appears in at
     * least one other item. Items with no shared term land in "Unclustered".
     * Honest label attached — this is word counting, not topic modelling.
     */
    fun clusterByKeyword(items: List<KnowledgeItem8>, maxClusters: Int = 12): List<TopicCluster8> {
        if (items.isEmpty()) return emptyList()
        val itemTerms: Map<String, Set<String>> = items.associate { item ->
            item.id to (tokenize(item.title) + item.tags.flatMap { tokenize(it) }).toSet()
        }
        val documentFrequency = mutableMapOf<String, Int>()
        itemTerms.values.forEach { terms ->
            terms.forEach { term -> documentFrequency[term] = (documentFrequency[term] ?: 0) + 1 }
        }
        val sharedTerms = documentFrequency.filterValues { it >= 2 }.keys

        val clusters = LinkedHashMap<String, MutableList<String>>()
        val unclustered = mutableListOf<String>()
        for (item in items) {
            val candidates = itemTerms[item.id].orEmpty()
                .filter { it in sharedTerms }
                .sortedByDescending { documentFrequency[it] ?: 0 }
            val topic = candidates.firstOrNull()
            if (topic == null) {
                unclustered += item.id
            } else {
                clusters.getOrPut(topic) { mutableListOf() } += item.id
            }
        }
        val result = clusters.entries
            .sortedByDescending { it.value.size }
            .take(maxClusters)
            .map { (topic, ids) -> TopicCluster8(topic = topic, itemIds = ids) }
            .toMutableList()
        if (unclustered.isNotEmpty()) {
            result += TopicCluster8(topic = "Unclustered", itemIds = unclustered)
        }
        return result
    }

    /**
     * Timeline buckets: Today / Yesterday / This week / This month / Older,
     * relative to [nowMillis]. Items without a timestamp go to "No date".
     */
    fun timeline(
        items: List<KnowledgeItem8>,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<TimelineBucket8> {
        val day = 24L * 60 * 60 * 1000
        val buckets = linkedMapOf(
            "Today" to mutableListOf<KnowledgeItem8>(),
            "Yesterday" to mutableListOf(),
            "This week" to mutableListOf(),
            "This month" to mutableListOf(),
            "Older" to mutableListOf(),
            "No date" to mutableListOf(),
        )
        for (item in items.sortedByDescending { it.createdAtMillis }) {
            val age = nowMillis - item.createdAtMillis
            val label = when {
                item.createdAtMillis <= 0L -> "No date"
                age < day -> "Today"
                age < 2 * day -> "Yesterday"
                age < 7 * day -> "This week"
                age < 30 * day -> "This month"
                else -> "Older"
            }
            buckets.getValue(label) += item
        }
        return buckets.entries
            .filter { it.value.isNotEmpty() }
            .map { TimelineBucket8(it.key, it.value) }
    }

    /** Verification summary — counts only, no invented trust score. */
    fun verificationSummary(items: List<KnowledgeItem8>): String {
        if (items.isEmpty()) return "No knowledge items yet."
        val counts = items.groupingBy { it.verification }.eachCount()
        return SourceVerification8.entries
            .mapNotNull { status ->
                counts[status]?.let { "${status.label}: $it" }
            }
            .joinToString(" · ") +
            ". Unverified items should be checked before acting on them."
    }
}
