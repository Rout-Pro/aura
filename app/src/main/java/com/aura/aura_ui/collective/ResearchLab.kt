package com.aura.aura_ui.collective

/**
 * AURA 11.0 — AI Research Lab (pure logic).
 *
 * Workflow state machine:
 * QUESTION -> PLAN -> SOURCES -> EVIDENCE -> FINDINGS -> VERIFICATION -> REPORT
 *
 * Hard rules:
 * - Citations are produced ONLY for real, retrieved sources (URL + retrieval
 *   time present). A fabricated citation is never generated.
 * - Every claim carries an honest label: verified / unverified / hypothesis /
 *   AI suggestion / missing evidence.
 */

enum class ResearchStage { QUESTION, PLAN, SOURCES, EVIDENCE, FINDINGS, VERIFICATION, REPORT, DONE }

enum class ClaimLabel { VERIFIED, UNVERIFIED, HYPOTHESIS, AI_SUGGESTION, MISSING_EVIDENCE }

enum class SourceKind { PRIMARY, PEER_REVIEWED, OFFICIAL_DOCS, NEWS, BLOG, FORUM, UNKNOWN }

data class ResearchSource(
    val id: String,
    val title: String,
    val url: String?,
    val kind: SourceKind,
    val publishedAtMs: Long? = null,
    val hasAuthor: Boolean = false,
    /** Set only when the source was actually fetched/read. */
    val retrievedAtMs: Long? = null
)

data class ResearchEvidence(
    val id: String,
    val sourceId: String,
    val excerptSummary: String,
    val supportsClaimIds: Set<String> = emptySet()
)

data class ResearchClaim(
    val id: String,
    val text: String,
    var label: ClaimLabel = ClaimLabel.UNVERIFIED,
    val evidenceIds: Set<String> = emptySet()
)

data class Hypothesis(
    val id: String,
    val statement: String,
    var label: ClaimLabel = ClaimLabel.HYPOTHESIS
)

data class ResearchProject(
    val id: String,
    val question: String,
    var stage: ResearchStage = ResearchStage.QUESTION,
    var planSummary: String? = null,
    val sources: MutableList<ResearchSource> = mutableListOf(),
    val evidence: MutableList<ResearchEvidence> = mutableListOf(),
    val claims: MutableList<ResearchClaim> = mutableListOf(),
    val hypotheses: MutableList<Hypothesis> = mutableListOf(),
    var reportGenerated: Boolean = false
)

data class StageResult(val advanced: Boolean, val reason: String, val stage: ResearchStage)

data class EvidenceComparison(
    val claimId: String,
    val supportingEvidenceCount: Int,
    val distinctSourceCount: Int,
    val averageCredibility: Double?,
    val suggestedLabel: ClaimLabel,
    val note: String
)

object CredibilityScorer {

    private fun baseScore(kind: SourceKind): Double = when (kind) {
        SourceKind.PEER_REVIEWED -> 0.90
        SourceKind.PRIMARY -> 0.85
        SourceKind.OFFICIAL_DOCS -> 0.80
        SourceKind.NEWS -> 0.60
        SourceKind.BLOG -> 0.40
        SourceKind.FORUM -> 0.25
        SourceKind.UNKNOWN -> 0.20
    }

    /**
     * 0..1 credibility. Signals: source kind, named author, a real URL,
     * actual retrieval, and recency. Unknown publication date earns no
     * recency credit (never guessed).
     */
    fun score(source: ResearchSource, nowMs: Long): Double {
        var score = baseScore(source.kind)
        if (source.hasAuthor) score += 0.05
        if (!source.url.isNullOrBlank()) score += 0.03
        if (source.retrievedAtMs != null) score += 0.02
        val published = source.publishedAtMs
        if (published != null) {
            val ageDays = (nowMs - published).coerceAtLeast(0L) / 86_400_000L
            score += when {
                ageDays <= 365 -> 0.03
                ageDays <= 1825 -> 0.0
                else -> -0.05
            }
        }
        return score.coerceIn(0.0, 1.0)
    }

    fun band(score: Double): String = when {
        score >= 0.75 -> "HIGH"
        score >= 0.45 -> "MEDIUM"
        else -> "LOW"
    }
}

object ResearchLabEngine {

    /** One step forward, only when the current stage's gate is satisfied. */
    fun advance(project: ResearchProject): StageResult {
        val next: ResearchStage = when (project.stage) {
            ResearchStage.QUESTION -> {
                if (project.question.isBlank()) return blocked(project, "Question is empty")
                ResearchStage.PLAN
            }
            ResearchStage.PLAN -> {
                if (project.planSummary.isNullOrBlank()) {
                    return blocked(project, "No research plan written yet")
                }
                ResearchStage.SOURCES
            }
            ResearchStage.SOURCES -> {
                if (project.sources.isEmpty()) return blocked(project, "No sources collected yet")
                ResearchStage.EVIDENCE
            }
            ResearchStage.EVIDENCE -> {
                if (project.evidence.isEmpty()) return blocked(project, "No evidence extracted yet")
                ResearchStage.FINDINGS
            }
            ResearchStage.FINDINGS -> {
                if (project.claims.isEmpty()) return blocked(project, "No findings/claims written yet")
                ResearchStage.VERIFICATION
            }
            ResearchStage.VERIFICATION -> {
                val problems = validateClaims(project)
                if (problems.isNotEmpty()) {
                    return blocked(project, "Verification problems: ${problems.joinToString("; ")}")
                }
                ResearchStage.REPORT
            }
            ResearchStage.REPORT -> {
                if (!project.reportGenerated) return blocked(project, "Report not generated yet")
                ResearchStage.DONE
            }
            ResearchStage.DONE -> return blocked(project, "Research already complete")
        }
        project.stage = next
        return StageResult(true, "Advanced to $next", next)
    }

    private fun blocked(project: ResearchProject, reason: String): StageResult =
        StageResult(false, reason, project.stage)

    /**
     * Claim integrity: a VERIFIED claim must cite real evidence, and every
     * evidence item must point at a source that exists in the project.
     */
    fun validateClaims(project: ResearchProject): List<String> {
        val problems = mutableListOf<String>()
        val evidenceIds = project.evidence.map { it.id }.toSet()
        val sourceIds = project.sources.map { it.id }.toSet()
        for (claim in project.claims) {
            if (claim.label == ClaimLabel.VERIFIED) {
                if (claim.evidenceIds.isEmpty()) {
                    problems.add("Claim ${claim.id} is VERIFIED but has no evidence")
                }
                val dangling = claim.evidenceIds.filter { it !in evidenceIds }
                if (dangling.isNotEmpty()) {
                    problems.add("Claim ${claim.id} references missing evidence $dangling")
                }
            }
        }
        for (ev in project.evidence) {
            if (ev.sourceId !in sourceIds) {
                problems.add("Evidence ${ev.id} references missing source ${ev.sourceId}")
            }
        }
        return problems
    }

    /**
     * Evidence comparison for one claim. Suggests an honest label; it never
     * upgrades a claim to VERIFIED on a single weak source.
     */
    fun compareEvidence(project: ResearchProject, claimId: String, nowMs: Long): EvidenceComparison {
        val claim = project.claims.firstOrNull { it.id == claimId }
        val supporting = project.evidence.filter {
            claimId in it.supportsClaimIds || (claim != null && it.id in claim.evidenceIds)
        }
        if (supporting.isEmpty()) {
            return EvidenceComparison(
                claimId, 0, 0, null, ClaimLabel.MISSING_EVIDENCE,
                "No evidence supports this claim yet"
            )
        }
        val sourceById = project.sources.associateBy { it.id }
        val scores = supporting.mapNotNull { ev ->
            sourceById[ev.sourceId]?.let { CredibilityScorer.score(it, nowMs) }
        }
        val avg = if (scores.isEmpty()) null else scores.average()
        val distinctSources = supporting.map { it.sourceId }.distinct().size
        val label = when {
            avg != null && avg >= 0.70 && distinctSources >= 2 -> ClaimLabel.VERIFIED
            avg != null && avg >= 0.45 -> ClaimLabel.UNVERIFIED
            else -> ClaimLabel.UNVERIFIED
        }
        val note = when (label) {
            ClaimLabel.VERIFIED ->
                "Supported by $distinctSources sources, avg credibility ${"%.2f".format(avg)}"
            else ->
                "Evidence exists but is not strong/independent enough to call verified"
        }
        return EvidenceComparison(claimId, supporting.size, distinctSources, avg, label, note)
    }

    /**
     * Citation text ONLY for a real retrieved source. Returns null otherwise —
     * a citation is never fabricated.
     */
    fun citationFor(source: ResearchSource): String? {
        val url = source.url?.takeIf { it.isNotBlank() } ?: return null
        val retrieved = source.retrievedAtMs ?: return null
        return "${source.title} — $url (retrieved at epoch-ms $retrieved)"
    }

    /** Report lines with honest per-claim labels and real citations only. */
    fun reportLines(project: ResearchProject): List<String> {
        val lines = mutableListOf<String>()
        lines.add("Question: ${project.question}")
        lines.add("Stage: ${project.stage}")
        for (claim in project.claims) {
            lines.add("[${claim.label}] ${claim.text}")
        }
        for (hypothesis in project.hypotheses) {
            lines.add("[${hypothesis.label}] Hypothesis: ${hypothesis.statement}")
        }
        val citations = project.sources.mapNotNull { citationFor(it) }
        if (citations.isEmpty()) {
            lines.add("Citations: none — no retrieved sources (nothing fabricated)")
        } else {
            lines.add("Citations:")
            citations.forEach { lines.add("- $it") }
        }
        return lines
    }
}
