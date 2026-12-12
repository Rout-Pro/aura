package com.aura.aura_ui.workspace6

import com.aura.aura_ui.ecosystem.EcoItemRef
import com.aura.aura_ui.ecosystem.EcosystemLogic
import com.aura.aura_ui.intelligence.ContextItem
import com.aura.aura_ui.intelligence.PersonalContextEngine
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.util.UUID

/**
 * Secret guard for Memory 6.0. Passwords, keys, OTPs and card numbers are
 * NEVER stored: a recognisable secret format is refused outright, a
 * secret-shaped assignment ("password is …") is refused, and merely
 * mentioning the topic ("change my password tomorrow") only warns so normal
 * reminders still work. The verdict never echoes the secret back.
 */
object SecretGuard {

    enum class Verdict { ALLOW, WARN, REFUSE }

    data class Assessment(val verdict: Verdict, val reason: String = "")

    private val KEY_FORMATS = listOf(
        Regex("""sk-[A-Za-z0-9_\-]{16,}"""),                       // OpenAI-style
        Regex("""sk-ant-[A-Za-z0-9_\-]{16,}"""),                   // Anthropic
        Regex("""AIza[A-Za-z0-9_\-]{20,}"""),                      // Google API key
        Regex("""gh[pousr]_[A-Za-z0-9]{20,}"""),                   // GitHub token
        Regex("""AKIA[A-Z0-9]{16}"""),                             // AWS access key id
        Regex("""xox[baprs]-[A-Za-z0-9\-]{10,}"""),                // Slack token
        Regex("""\d{6,}:[A-Za-z0-9_\-]{30,}"""),                   // Telegram bot token
        Regex("""-----BEGIN [A-Z ]*PRIVATE KEY-----"""),           // PEM private key
        Regex("""eyJ[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]{5,}"""), // JWT
        Regex("""(?i)bearer\s+[A-Za-z0-9._\-]{20,}"""),            // bearer token
    )

    // "password: hunter2", "otp is 482910", "api key = abc…", "pin 1234"
    private val ASSIGNMENT = Regex(
        """(?i)\b(password|passcode|passwd|pwd|otp|one[- ]time (code|password)|pin|cvv|""" +
            """api[- ]?key|secret|access token|auth token|private key)\b\s*(is|:|=|-|–)?\s*\S+""",
    )

    private val CARD_LIKE = Regex("""\b(?:\d[ -]?){13,19}\b""")

    private val TOPIC_WORDS = listOf(
        "password", "passcode", "otp", "api key", "secret key", "private key",
        "cvv", "credit card", "debit card",
    )

    fun assess(text: String): Assessment {
        if (text.isBlank()) return Assessment(Verdict.ALLOW)
        if (KEY_FORMATS.any { it.containsMatchIn(text) }) {
            return Assessment(
                Verdict.REFUSE,
                "This looks like an API key / token. Keys belong in the secure key store, never in memory.",
            )
        }
        CARD_LIKE.findAll(text).forEach { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && luhnValid(digits)) {
                return Assessment(Verdict.REFUSE, "This looks like a card number. Card numbers are never stored in memory.")
            }
        }
        val assignment = ASSIGNMENT.find(text)
        if (assignment != null) {
            // "password is wrong / expired / changed" is talk, not a secret value.
            val tail = text.substring(assignment.range.first).lowercase()
            val innocent = listOf(
                "is wrong", "is expired", "is changed", "is forgotten", "is not",
                "reset", "change", "forgot", "manager",
            ).any { it in tail }
            if (!innocent) {
                return Assessment(
                    Verdict.REFUSE,
                    "This looks like it contains an actual password/OTP/PIN value. " +
                        "Memory never stores secrets — keep it in a password manager.",
                )
            }
        }
        val lower = text.lowercase()
        if (TOPIC_WORDS.any { it in lower }) {
            return Assessment(
                Verdict.WARN,
                "This mentions passwords/keys. It can be saved as a reminder, " +
                    "but never include the actual secret value.",
            )
        }
        return Assessment(Verdict.ALLOW)
    }

    private fun luhnValid(digits: String): Boolean {
        var sum = 0
        var double = false
        for (i in digits.lastIndex downTo 0) {
            var d = digits[i] - '0'
            if (double) {
                d *= 2
                if (d > 9) d -= 9
            }
            sum += d
            double = !double
        }
        return sum % 10 == 0
    }
}

/**
 * Memory 6.0: categorised, searchable, correctable memory layer.
 *
 * Pure logic over [Memory6Entry] lists — persistence lives in
 * [Workspace6Store]. Relevance retrieval reuses the existing
 * [PersonalContextEngine]; duplicate detection reuses [EcosystemLogic].
 * Temporary entries expire and are excluded from retrieval; long-term
 * entries do not. Nothing is auto-merged or auto-deleted: duplicates and
 * corrections are surfaced for the user.
 */
object Memory6 {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

    sealed interface AddResult {
        data class Added(val entry: Memory6Entry, val warning: String = "") : AddResult
        data class Refused(val reason: String) : AddResult
        data class Duplicate(val existing: Memory6Entry, val score: Double) : AddResult
    }

    fun newEntry(
        category: MemoryCategory,
        title: String,
        body: String = "",
        tags: List<String> = emptyList(),
        projectId: String = "",
        retention: MemoryRetention = MemoryRetention.LONG_TERM,
        temporaryForMs: Long = 0L,
        source: String = "user",
        pinned: Boolean = false,
        nowEpochMs: Long,
    ): Memory6Entry = Memory6Entry(
        id = UUID.randomUUID().toString(),
        category = category.name,
        title = title.trim(),
        body = body.trim(),
        tags = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.distinct(),
        projectId = projectId,
        retention = retention.name,
        expiresAtEpochMs = if (retention == MemoryRetention.TEMPORARY && temporaryForMs > 0) {
            nowEpochMs + temporaryForMs
        } else {
            0L
        },
        source = source,
        pinned = pinned,
        createdAtEpochMs = nowEpochMs,
        updatedAtEpochMs = nowEpochMs,
    )

    /**
     * Gate every new entry: refuse secrets, flag near-duplicates for review
     * (never silently merge), warn on secret-adjacent topics.
     */
    fun checkAdd(entry: Memory6Entry, existing: List<Memory6Entry>): AddResult {
        if (entry.title.isBlank()) return AddResult.Refused("Memory needs a title.")
        val assessment = SecretGuard.assess(entry.title + "\n" + entry.body)
        if (assessment.verdict == SecretGuard.Verdict.REFUSE) {
            return AddResult.Refused(assessment.reason)
        }
        val duplicate = existing
            .filter { it.id != entry.id }
            .map { it to EcosystemLogic.similarity(entry.title + " " + entry.body, it.title + " " + it.body) }
            .filter { it.second >= DUPLICATE_THRESHOLD }
            .maxByOrNull { it.second }
        if (duplicate != null) return AddResult.Duplicate(duplicate.first, duplicate.second)
        val warning = if (assessment.verdict == SecretGuard.Verdict.WARN) assessment.reason else ""
        return AddResult.Added(entry, warning)
    }

    const val DUPLICATE_THRESHOLD = 0.85

    /** Duplicate pairs across the whole store, for a user-review list. */
    fun duplicates(
        entries: List<Memory6Entry>,
        threshold: Double = 0.72,
    ): List<Pair<Memory6Entry, Memory6Entry>> {
        val byId = entries.associateBy { it.id }
        val refs = entries.map {
            EcoItemRef(kind = "memory6", id = it.id, label = it.title, snippet = it.body.take(200))
        }
        return EcosystemLogic.findDuplicates(refs, threshold).mapNotNull { pair ->
            val a = byId[pair.a.id]
            val b = byId[pair.b.id]
            if (a == null || b == null) null else a to b
        }
    }

    // ── Search / relevance retrieval ────────────────────────────────────────

    data class Hit(val entry: Memory6Entry, val score: Double)

    /**
     * Relevance retrieval via the existing Personal Context Engine (token
     * overlap + recency decay). Expired temporary entries never surface.
     * Pinned entries get a weight boost; category/project filters are exact.
     */
    fun search(
        query: String,
        entries: List<Memory6Entry>,
        nowEpochMs: Long,
        category: MemoryCategory? = null,
        projectId: String? = null,
        limit: Int = 8,
    ): List<Hit> {
        val live = entries.filter { entry ->
            !entry.isExpired(nowEpochMs) &&
                (category == null || entry.category == category.name) &&
                (projectId == null || entry.projectId == projectId)
        }
        if (query.isBlank()) {
            return live.sortedWith(
                compareByDescending<Memory6Entry> { it.pinned }
                    .thenByDescending { it.updatedAtEpochMs },
            ).take(limit).map { Hit(it, 0.0) }
        }
        val byId = live.associateBy { it.id }
        val items = live.map { entry ->
            ContextItem(
                id = entry.id,
                kind = "memory6:${entry.category.lowercase()}",
                title = entry.title,
                text = entry.body + " " + entry.tags.joinToString(" "),
                atEpochMs = entry.updatedAtEpochMs,
                weight = if (entry.pinned) 1.6 else 1.0,
            )
        }
        return PersonalContextEngine.retrieve(query, items, nowEpochMs, limit)
            .mapNotNull { scored -> byId[scored.item.id]?.let { Hit(it, scored.score) } }
    }

    // ── Correction / retention ──────────────────────────────────────────────

    sealed interface CorrectResult {
        data class Corrected(val entry: Memory6Entry, val warning: String = "") : CorrectResult
        data class Refused(val reason: String) : CorrectResult
    }

    /** User correction: replaces the body, counts the correction, re-checks secrets. */
    fun correct(
        entry: Memory6Entry,
        newTitle: String = entry.title,
        newBody: String,
        nowEpochMs: Long,
    ): CorrectResult {
        if (newTitle.isBlank()) return CorrectResult.Refused("Memory needs a title.")
        val assessment = SecretGuard.assess(newTitle + "\n" + newBody)
        if (assessment.verdict == SecretGuard.Verdict.REFUSE) {
            return CorrectResult.Refused(assessment.reason)
        }
        val warning = if (assessment.verdict == SecretGuard.Verdict.WARN) assessment.reason else ""
        return CorrectResult.Corrected(
            entry.copy(
                title = newTitle.trim(),
                body = newBody.trim(),
                corrections = entry.corrections + 1,
                updatedAtEpochMs = nowEpochMs,
            ),
            warning,
        )
    }

    fun confirm(entry: Memory6Entry, nowEpochMs: Long): Memory6Entry =
        entry.copy(confirmations = entry.confirmations + 1, updatedAtEpochMs = nowEpochMs)

    /** Temporary → long-term (expiry cleared) or long-term → temporary (expiry set). */
    fun setRetention(
        entry: Memory6Entry,
        retention: MemoryRetention,
        temporaryForMs: Long = 0L,
        nowEpochMs: Long,
    ): Memory6Entry = entry.copy(
        retention = retention.name,
        expiresAtEpochMs = if (retention == MemoryRetention.TEMPORARY && temporaryForMs > 0) {
            nowEpochMs + temporaryForMs
        } else {
            0L
        },
        updatedAtEpochMs = nowEpochMs,
    )

    /** Split into (kept, expired) so the caller can report what was purged. */
    fun purgeExpired(
        entries: List<Memory6Entry>,
        nowEpochMs: Long,
    ): Pair<List<Memory6Entry>, List<Memory6Entry>> =
        entries.partition { !it.isExpired(nowEpochMs) }

    // ── Summaries ───────────────────────────────────────────────────────────

    data class MemorySummary(
        val total: Int,
        val byCategory: Map<String, Int>,
        val temporary: Int,
        val longTerm: Int,
        val pinned: Int,
        val expiringSoon: Int,
        val text: String,
    )

    fun summarise(entries: List<Memory6Entry>, nowEpochMs: Long): MemorySummary {
        val live = entries.filterNot { it.isExpired(nowEpochMs) }
        val byCategory = live.groupingBy { it.category }.eachCount()
        val soon = live.count {
            it.isTemporary && it.expiresAtEpochMs in (nowEpochMs + 1)..(nowEpochMs + 86_400_000L)
        }
        val text = buildString {
            append("${live.size} memories")
            if (byCategory.isNotEmpty()) {
                append(" (")
                append(
                    byCategory.entries.sortedByDescending { it.value }
                        .joinToString(", ") { "${it.key.lowercase().replace('_', ' ')}: ${it.value}" },
                )
                append(")")
            }
            append(". ${live.count { it.isTemporary }} temporary, ")
            append("${live.count { !it.isTemporary }} long-term, ")
            append("${live.count { it.pinned }} pinned")
            if (soon > 0) append(", $soon expiring within a day")
            append(".")
        }
        return MemorySummary(
            total = live.size,
            byCategory = byCategory,
            temporary = live.count { it.isTemporary },
            longTerm = live.count { !it.isTemporary },
            pinned = live.count { it.pinned },
            expiringSoon = soon,
            text = text,
        )
    }

    /** Extractive (real-text) summary of one category — labelled, never invented. */
    fun categorySummary(entries: List<Memory6Entry>, category: MemoryCategory): String {
        val bodies = entries.filter { it.category == category.name }
            .joinToString("\n") { "${it.title}. ${it.body}" }
        if (bodies.isBlank()) return "No ${category.name.lowercase()} memories yet."
        return EcosystemLogic.extractiveSummary(bodies, maxSentences = 4)
    }

    // ── Import / export (JSON) ──────────────────────────────────────────────

    data class ExportResult(val json: String, val exported: Int, val withheldSecrets: Int)

    /**
     * Export as JSON. Any entry that somehow contains a secret (e.g. written
     * before the guard existed) is withheld and counted, never exported.
     */
    fun exportJson(entries: List<Memory6Entry>): ExportResult {
        val safe = entries.filter {
            SecretGuard.assess(it.title + "\n" + it.body).verdict != SecretGuard.Verdict.REFUSE
        }
        return ExportResult(
            json = json.encodeToString(ListSerializer(serializer<Memory6Entry>()), safe),
            exported = safe.size,
            withheldSecrets = entries.size - safe.size,
        )
    }

    data class ImportResult(
        val imported: List<Memory6Entry>,
        val skippedDuplicates: Int,
        val refusedSecrets: Int,
        val error: String = "",
    )

    /**
     * Import a previously exported JSON list. Secrets are refused, exact-id
     * and near-duplicate entries are skipped (existing data wins), malformed
     * JSON imports nothing and says so.
     */
    fun importJson(
        raw: String,
        existing: List<Memory6Entry>,
        nowEpochMs: Long,
    ): ImportResult {
        val parsed = runCatching {
            json.decodeFromString(ListSerializer(serializer<Memory6Entry>()), raw)
        }.getOrNull() ?: return ImportResult(
            emptyList(), 0, 0,
            "Import failed: that is not a valid Memory 6.0 JSON export. Nothing was imported.",
        )
        val accepted = mutableListOf<Memory6Entry>()
        var duplicates = 0
        var refused = 0
        val pool = existing.toMutableList()
        for (candidate in parsed) {
            if (candidate.title.isBlank()) continue
            if (SecretGuard.assess(candidate.title + "\n" + candidate.body).verdict ==
                SecretGuard.Verdict.REFUSE
            ) {
                refused++
                continue
            }
            val isDuplicate = pool.any { it.id == candidate.id } || pool.any {
                EcosystemLogic.similarity(
                    candidate.title + " " + candidate.body,
                    it.title + " " + it.body,
                ) >= DUPLICATE_THRESHOLD
            }
            if (isDuplicate) {
                duplicates++
                continue
            }
            val entry = candidate.copy(
                id = candidate.id.ifBlank { UUID.randomUUID().toString() },
                source = "import",
                updatedAtEpochMs = if (candidate.updatedAtEpochMs == 0L) {
                    nowEpochMs
                } else {
                    candidate.updatedAtEpochMs
                },
            )
            accepted += entry
            pool += entry
        }
        return ImportResult(accepted, duplicates, refused)
    }
}
