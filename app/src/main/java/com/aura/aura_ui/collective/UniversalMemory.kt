package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Universal Intelligence Memory helpers (pure logic).
 *
 * Categories, consolidation, relationship mapping, source attribution and
 * version history. Hard rule: credentials are refused — memory is never a
 * place to store passwords, API keys, tokens or card numbers.
 */

enum class MemoryCategory {
    PERSONAL_PREFERENCE, PROJECT, EXPERIENCE, WORKFLOW,
    RESEARCH, KNOWLEDGE, DEVELOPMENT, AGENT_PERFORMANCE
}

data class UniversalMemoryEntry(
    val id: String,
    val category: MemoryCategory,
    val title: String,
    var body: String,
    /** Where this came from, e.g. "user said", "research project r1". */
    val sourceAttribution: String,
    val createdAtMs: Long,
    var updatedAtMs: Long,
    var version: Int = 1,
    val relatedIds: MutableSet<String> = mutableSetOf(),
    val confirmedByUser: Boolean = false
)

data class MemoryVersionRecord(
    val entryId: String,
    val version: Int,
    val body: String,
    val atMs: Long
)

data class MemoryAddResult(val accepted: Boolean, val reason: String)

data class ConsolidationReport(
    val mergedCount: Int,
    val keptEntryIds: List<String>,
    val removedEntryIds: List<String>
)

object CredentialGuard {

    private val patterns: List<Regex> = listOf(
        Regex("""(?i)\b(password|passwd|pwd)\s*[:=]\s*\S+"""),
        Regex("""(?i)\b(api[_-]?key|secret|access[_-]?token|auth[_-]?token|bearer)\s*[:=]\s*\S+"""),
        Regex("""(?i)-----BEGIN (RSA |EC |OPENSSH )?PRIVATE KEY-----"""),
        Regex("""\bsk-[A-Za-z0-9]{16,}\b"""),
        Regex("""\bAIza[0-9A-Za-z_\-]{20,}\b"""),
        Regex("""\b(?:\d[ -]?){13,16}\b""") // card-number-like digit runs
    )

    /** True when the text looks like it carries a credential. */
    fun containsCredential(text: String): Boolean = patterns.any { it.containsMatchIn(text) }

    fun refusalReason(text: String): String? =
        if (containsCredential(text)) {
            "Refused: text looks like a credential. Secrets belong in secure " +
                "storage / app Settings, never in memory."
        } else null
}

class UniversalMemoryStore {

    private val entries = LinkedHashMap<String, UniversalMemoryEntry>()
    private val history = mutableListOf<MemoryVersionRecord>()

    fun all(): List<UniversalMemoryEntry> = entries.values.toList()
    fun get(id: String): UniversalMemoryEntry? = entries[id]
    fun byCategory(category: MemoryCategory): List<UniversalMemoryEntry> =
        entries.values.filter { it.category == category }

    fun add(entry: UniversalMemoryEntry): MemoryAddResult {
        CredentialGuard.refusalReason(entry.title + "\n" + entry.body)?.let {
            return MemoryAddResult(false, it)
        }
        if (entries.containsKey(entry.id)) {
            return MemoryAddResult(false, "Duplicate memory id: ${entry.id}")
        }
        entries[entry.id] = entry
        history.add(MemoryVersionRecord(entry.id, entry.version, entry.body, entry.createdAtMs))
        return MemoryAddResult(true, "Stored with source: ${entry.sourceAttribution}")
    }

    /** Update keeps the old body in version history; credentials refused. */
    fun update(id: String, newBody: String, nowMs: Long): MemoryAddResult {
        val entry = entries[id] ?: return MemoryAddResult(false, "Unknown memory id: $id")
        CredentialGuard.refusalReason(newBody)?.let { return MemoryAddResult(false, it) }
        entry.body = newBody
        entry.updatedAtMs = nowMs
        entry.version++
        history.add(MemoryVersionRecord(id, entry.version, newBody, nowMs))
        return MemoryAddResult(true, "Updated to version ${entry.version}")
    }

    fun versionHistory(id: String): List<MemoryVersionRecord> =
        history.filter { it.entryId == id }.sortedBy { it.version }

    /** Bidirectional relationship mapping between two entries. */
    fun link(firstId: String, secondId: String): MemoryAddResult {
        val first = entries[firstId] ?: return MemoryAddResult(false, "Unknown memory id: $firstId")
        val second = entries[secondId] ?: return MemoryAddResult(false, "Unknown memory id: $secondId")
        first.relatedIds.add(secondId)
        second.relatedIds.add(firstId)
        return MemoryAddResult(true, "Linked $firstId <-> $secondId")
    }

    fun relationships(id: String): List<UniversalMemoryEntry> {
        val entry = entries[id] ?: return emptyList()
        return entry.relatedIds.mapNotNull { entries[it] }
    }

    fun search(keyword: String): List<UniversalMemoryEntry> {
        val needle = keyword.trim().lowercase()
        if (needle.isEmpty()) return emptyList()
        return entries.values.filter {
            it.title.lowercase().contains(needle) || it.body.lowercase().contains(needle)
        }
    }

    /**
     * Consolidation: entries with the same category + normalized title are
     * merged into the most recently updated one; relationships are unioned.
     * Nothing is merged across categories.
     */
    fun consolidate(): ConsolidationReport {
        val groups = entries.values.groupBy { it.category to it.title.trim().lowercase() }
        var merged = 0
        val removed = mutableListOf<String>()
        for ((_, group) in groups) {
            if (group.size < 2) continue
            val keeper = group.maxByOrNull { it.updatedAtMs } ?: continue
            for (other in group) {
                if (other.id == keeper.id) continue
                keeper.relatedIds.addAll(other.relatedIds)
                keeper.relatedIds.remove(keeper.id)
                keeper.relatedIds.remove(other.id)
                entries.remove(other.id)
                removed.add(other.id)
                merged++
            }
        }
        return ConsolidationReport(merged, entries.keys.toList(), removed)
    }
}
