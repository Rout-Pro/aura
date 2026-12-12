package com.aura.aura_ui.adaptive

/**
 * Memory & Experience Engine helpers: categorised memory with relevance
 * retrieval, summaries, duplicate detection, correction, deletion,
 * import/export and version history.
 *
 * Guard: credentials and sensitive secrets are REFUSED — this store never
 * holds passwords, PINs, API keys, tokens or OTPs.
 */
enum class MemoryCategory { EXPERIENCE, PROJECT, WORKFLOW, PREFERENCE, KNOWLEDGE }

data class MemoryEntry(
    val id: String,
    val category: MemoryCategory,
    val title: String,
    val body: String,
    val label: ClaimLabel = ClaimLabel.VERIFIED_FACT,
    val tags: List<String> = emptyList(),
    val version: Int = 1,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

data class MemoryVersionSnapshot(
    val entryId: String, val version: Int, val title: String,
    val body: String, val atEpochMs: Long, val reason: String,
)

sealed interface MemoryStoreResult {
    data class Stored(val entry: MemoryEntry) : MemoryStoreResult
    data class Refused(val reason: String) : MemoryStoreResult
    data class Duplicate(val existingId: String) : MemoryStoreResult
}

object SensitiveDataGuard {
    private val secretPatterns = listOf(
        Regex("""(?i)\b(password|passwd|pin|otp|api[_-]?key|secret|token|private[_-]?key)\b\s*[:=]\s*\S+"""),
        Regex("""\b(sk|pk|ghp|gho|xox[baprs])[-_][A-Za-z0-9]{8,}\b"""),
        Regex("""\b\d{4}[- ]\d{4}[- ]\d{4}[- ]\d{4}\b"""), // card-like
    )

    /** True when text looks like it carries a credential/secret value. */
    fun looksSensitive(text: String): Boolean = secretPatterns.any { it.containsMatchIn(text) }

    const val REFUSAL =
        "Refused: credentials/secrets are never stored in memory. " +
            "Keep them in the app's secure settings only."
}

class MemoryExperienceEngine {
    private val entries = linkedMapOf<String, MemoryEntry>()
    private val history = mutableListOf<MemoryVersionSnapshot>()
    private var seq = 0

    fun entries(): List<MemoryEntry> = entries.values.toList()
    fun historyOf(entryId: String): List<MemoryVersionSnapshot> =
        history.filter { it.entryId == entryId }

    private fun normalized(s: String): String =
        s.lowercase().replace(Regex("""[^a-z0-9 ]"""), " ").replace(Regex("""\s+"""), " ").trim()

    /** Duplicate = same category and (same normalized title or body). */
    fun findDuplicate(category: MemoryCategory, title: String, body: String): MemoryEntry? =
        entries.values.firstOrNull {
            it.category == category &&
                (normalized(it.title) == normalized(title) || normalized(it.body) == normalized(body))
        }

    fun store(
        category: MemoryCategory, title: String, body: String,
        label: ClaimLabel = ClaimLabel.VERIFIED_FACT,
        tags: List<String> = emptyList(), nowEpochMs: Long = 0L,
    ): MemoryStoreResult {
        if (SensitiveDataGuard.looksSensitive("$title $body")) {
            return MemoryStoreResult.Refused(SensitiveDataGuard.REFUSAL)
        }
        findDuplicate(category, title, body)?.let { return MemoryStoreResult.Duplicate(it.id) }
        val entry = MemoryEntry(
            id = "mem-${++seq}", category = category, title = title, body = body,
            label = label, tags = tags,
            createdAtEpochMs = nowEpochMs, updatedAtEpochMs = nowEpochMs,
        )
        entries[entry.id] = entry
        history += MemoryVersionSnapshot(entry.id, 1, title, body, nowEpochMs, "created")
        return MemoryStoreResult.Stored(entry)
    }

    /** Correction keeps the old version in history; never silent overwrite. */
    fun correct(id: String, newBody: String, nowEpochMs: Long = 0L): MemoryStoreResult {
        val current = entries[id] ?: return MemoryStoreResult.Refused("unknown memory id $id")
        if (SensitiveDataGuard.looksSensitive(newBody)) {
            return MemoryStoreResult.Refused(SensitiveDataGuard.REFUSAL)
        }
        val updated = current.copy(
            body = newBody, version = current.version + 1, updatedAtEpochMs = nowEpochMs)
        entries[id] = updated
        history += MemoryVersionSnapshot(id, updated.version, updated.title, newBody, nowEpochMs, "corrected")
        return MemoryStoreResult.Stored(updated)
    }

    fun delete(id: String): Boolean = entries.remove(id) != null

    /** Relevance retrieval: token overlap over title/body/tags, newest tiebreak. */
    fun retrieve(query: String, category: MemoryCategory? = null, limit: Int = 5): List<MemoryEntry> {
        val terms = normalized(query).split(" ").filter { it.length > 2 }.toSet()
        if (terms.isEmpty()) return emptyList()
        return entries.values
            .filter { category == null || it.category == category }
            .map { e ->
                val hay = normalized("${e.title} ${e.body} ${e.tags.joinToString(" ")}")
                e to terms.count { hay.contains(it) }
            }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<MemoryEntry, Int>> { it.second }
                .thenByDescending { it.first.updatedAtEpochMs })
            .take(limit)
            .map { it.first }
    }

    fun summarize(category: MemoryCategory? = null): String {
        val pool = entries.values.filter { category == null || it.category == category }
        if (pool.isEmpty()) return "No memories stored${category?.let { " in $it" } ?: ""}."
        val byLabel = pool.groupingBy { it.label }.eachCount()
        return buildString {
            append("${pool.size} memories")
            category?.let { append(" in $it") }
            append(" (")
            append(byLabel.entries.joinToString(", ") { "${it.key}=${it.value}" })
            append("). Latest: ")
            append(pool.maxByOrNull { it.updatedAtEpochMs }?.title ?: "-")
            append(".")
        }
    }

    // ── Import / export (plain, inspectable text format) ──────────────────
    fun exportText(): String = entries.values.joinToString("\n") { e ->
        listOf(e.category.name, e.label.name, e.title.replace("\n", " "),
            e.body.replace("\n", " "), e.tags.joinToString(","))
            .joinToString("\t")
    }

    /** Imports lines from [exportText]; sensitive lines are refused, counted. */
    fun importText(text: String, nowEpochMs: Long = 0L): ImportReport {
        var stored = 0; var refused = 0; var duplicates = 0
        text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val parts = line.split("\t")
            if (parts.size < 4) { refused++; return@forEach }
            val category = runCatching { MemoryCategory.valueOf(parts[0]) }.getOrNull()
            val label = runCatching { ClaimLabel.valueOf(parts[1]) }.getOrNull()
                ?: ClaimLabel.ASSUMPTION
            if (category == null) { refused++; return@forEach }
            when (store(category, parts[2], parts[3], label,
                parts.getOrNull(4)?.split(",")?.filter { it.isNotBlank() } ?: emptyList(),
                nowEpochMs)) {
                is MemoryStoreResult.Stored -> stored++
                is MemoryStoreResult.Refused -> refused++
                is MemoryStoreResult.Duplicate -> duplicates++
            }
        }
        return ImportReport(stored, refused, duplicates)
    }

    data class ImportReport(val stored: Int, val refused: Int, val duplicates: Int)
}
