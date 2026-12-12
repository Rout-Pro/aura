package com.aura.aura_ui.workspace6

import com.aura.aura_ui.ecosystem.EcoDocument
import com.aura.aura_ui.ecosystem.EcosystemLogic
import java.net.URI

/**
 * Knowledge / Research upgrade helpers over the existing Knowledge Hub data.
 *
 * Extraction and keyword search stay in the existing layer
 * (KnowledgeImport + [EcosystemLogic.searchDocuments]); this adds the
 * citation discipline on top: every answer claim is labelled SOURCE (with a
 * citation into a real document) or ASSUMPTION (no citation — never dressed
 * up as fact). URL content is untrusted data: it is validated, labelled,
 * and wrapped with the existing injection guard before any model sees it.
 */
object KnowledgeResearch6 {

    // ── Document Q&A citations ──────────────────────────────────────────────

    data class Citation(
        val index: Int,
        val documentId: String,
        val documentName: String,
        val snippet: String,
        val score: Int,
    ) {
        /** "[1] report.pdf — …matching text…" */
        fun format(): String = "[$index] $documentName — $snippet"
    }

    data class CitedAnswer(
        val question: String,
        val citations: List<Citation>,
        /** Instruction block for the answering model / UI. */
        val instruction: String,
    ) {
        val hasSources: Boolean get() = citations.isNotEmpty()

        fun citationBlock(): String =
            if (citations.isEmpty()) {
                "No sources found in your documents for this question."
            } else {
                citations.joinToString("\n") { it.format() }
            }
    }

    /**
     * Build the cited-answer scaffold for [question] from existing documents.
     * No matching document => no citations and an explicit "do not invent"
     * instruction, instead of a confident uncited answer.
     */
    fun citedAnswer(
        question: String,
        documents: List<EcoDocument>,
        limit: Int = 5,
    ): CitedAnswer {
        val hits = EcosystemLogic.searchDocuments(question, documents, limit)
        val citations = hits.mapIndexed { i, hit ->
            Citation(
                index = i + 1,
                documentId = hit.document.id,
                documentName = hit.document.name,
                snippet = hit.snippet,
                score = hit.score,
            )
        }
        val instruction = if (citations.isEmpty()) {
            "No document in the Knowledge Hub matches this question. " +
                "Say so plainly. Do not invent an answer or a citation; " +
                "anything you add from general knowledge must be labelled ASSUMPTION."
        } else {
            "Answer only from the cited sources below. Mark each factual claim " +
                "with its citation like [1]. Anything not supported by a citation " +
                "must be labelled ASSUMPTION, never presented as sourced fact.\n" +
                citations.joinToString("\n") { it.format() }
        }
        return CitedAnswer(question, citations, instruction)
    }

    // ── Source vs assumption labelling ──────────────────────────────────────

    enum class ClaimLabel { SOURCE, ASSUMPTION, UNVERIFIED }

    data class Claim(
        val text: String,
        val label: ClaimLabel,
        val citationIndex: Int? = null,
    ) {
        fun format(): String = when (label) {
            ClaimLabel.SOURCE -> "$text [${citationIndex ?: "?"}]"
            ClaimLabel.ASSUMPTION -> "$text (assumption — not from your documents)"
            ClaimLabel.UNVERIFIED -> "$text (unverified)"
        }
    }

    /**
     * Label one claim. It counts as SOURCE only when [citationIndex] points
     * at a real citation in [citations]; a dangling or missing index is
     * demoted to ASSUMPTION rather than trusted.
     */
    fun labelClaim(text: String, citationIndex: Int?, citations: List<Citation>): Claim {
        val valid = citationIndex != null && citations.any { it.index == citationIndex }
        return if (valid) {
            Claim(text.trim(), ClaimLabel.SOURCE, citationIndex)
        } else {
            Claim(text.trim(), ClaimLabel.ASSUMPTION, null)
        }
    }

    fun formatClaims(claims: List<Claim>): String =
        claims.joinToString("\n") { "- " + it.format() }

    // ── Cross-document comparison ───────────────────────────────────────────

    data class DocComparison(
        val aName: String,
        val bName: String,
        /** Jaccard token similarity 0.0–1.0 (existing EcosystemLogic measure). */
        val similarity: Double,
        val sharedTerms: List<String>,
        val onlyInA: List<String>,
        val onlyInB: List<String>,
        val note: String,
    )

    /**
     * Deterministic term-level comparison of two imported documents.
     * Reports what the texts actually share/differ on — it does not claim
     * semantic agreement or contradiction, which needs a model + citations.
     */
    fun compareDocuments(a: EcoDocument, b: EcoDocument, topTerms: Int = 12): DocComparison {
        val tokensA = EcosystemLogic.tokens(a.text)
        val tokensB = EcosystemLogic.tokens(b.text)
        fun ranked(terms: Set<String>, text: String): List<String> {
            val lower = text.lowercase()
            return terms.sortedByDescending { term ->
                var count = 0
                var i = lower.indexOf(term)
                while (i >= 0 && count < 100) {
                    count++
                    i = lower.indexOf(term, i + term.length)
                }
                count
            }.take(topTerms)
        }
        val shared = tokensA intersect tokensB
        val similarity = EcosystemLogic.similarity(a.text, b.text)
        val note = when {
            a.text.isBlank() || b.text.isBlank() ->
                "One of these documents has no extracted text, so only names/metadata can be compared."
            similarity >= 0.6 -> "Very similar vocabulary — likely the same topic or versions of one document."
            similarity >= 0.25 -> "Overlapping vocabulary — related topics with distinct content."
            else -> "Little vocabulary overlap — probably different topics."
        }
        return DocComparison(
            aName = a.name,
            bName = b.name,
            similarity = similarity,
            sharedTerms = ranked(shared, a.text + " " + b.text),
            onlyInA = ranked(tokensA - tokensB, a.text),
            onlyInB = ranked(tokensB - tokensA, b.text),
            note = note,
        )
    }

    /** Scaffold for a model-written comparison, grounded in both documents. */
    fun comparisonPrompt(a: EcoDocument, b: EcoDocument, question: String = ""): String {
        val comparison = compareDocuments(a, b)
        return buildString {
            appendLine("Compare these two documents from the user's Knowledge Hub.")
            if (question.isNotBlank()) appendLine("Focus: $question")
            appendLine("Cite claims as [A] for ${a.name} and [B] for ${b.name}.")
            appendLine("Label anything not in either document as ASSUMPTION.")
            appendLine(
                "Local term check: similarity ${"%.2f".format(comparison.similarity)}, " +
                    "shared terms: ${comparison.sharedTerms.joinToString()}.",
            )
            appendLine(EcosystemLogic.untrustedBlock("Document A: ${a.name}", a.text))
            append(EcosystemLogic.untrustedBlock("Document B: ${b.name}", b.text))
        }
    }

    // ── URL content handling ────────────────────────────────────────────────

    sealed interface UrlCheck {
        data class Ok(val normalizedUrl: String, val warnings: List<String>) : UrlCheck
        data class Rejected(val reason: String) : UrlCheck
    }

    /**
     * Validate a user-supplied URL before any fetch: http/https only, no
     * embedded credentials, no localhost / private-IP literals (SSRF guard
     * for the on-device fetcher). Plain http is allowed but warned about.
     */
    fun validateUrl(raw: String): UrlCheck {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return UrlCheck.Rejected("URL is empty.")
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return UrlCheck.Rejected("That does not look like a valid URL.")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return UrlCheck.Rejected("Only http/https URLs can be imported (got: ${scheme ?: "none"}).")
        }
        if (!uri.userInfo.isNullOrEmpty()) {
            return UrlCheck.Rejected("URLs with embedded usernames/passwords are not accepted.")
        }
        val host = uri.host?.lowercase()
            ?: return UrlCheck.Rejected("URL has no host.")
        if (host == "localhost" || host.endsWith(".local") || isPrivateIpLiteral(host)) {
            return UrlCheck.Rejected("Local/private addresses cannot be imported.")
        }
        val warnings = mutableListOf<String>()
        if (scheme == "http") warnings += "Plain http — content is not encrypted in transit."
        return UrlCheck.Ok(trimmed, warnings)
    }

    private fun isPrivateIpLiteral(host: String): Boolean {
        if (host == "::1" || host.startsWith("[::1")) return true
        val parts = host.split('.')
        if (parts.size != 4) return false
        val nums = parts.map { it.toIntOrNull() ?: return false }
        if (nums.any { it !in 0..255 }) return false
        return when {
            nums[0] == 10 -> true
            nums[0] == 127 -> true
            nums[0] == 192 && nums[1] == 168 -> true
            nums[0] == 172 && nums[1] in 16..31 -> true
            nums[0] == 169 && nums[1] == 254 -> true
            nums[0] == 0 -> true
            else -> false
        }
    }

    /** Fetched web content, kept explicitly untrusted with its provenance. */
    data class UrlContent(
        val url: String,
        val title: String = "",
        val text: String = "",
        val fetchedAtEpochMs: Long = 0L,
        /** True when the page text contains instruction-like phrasing. */
        val looksLikeInjection: Boolean = false,
    ) {
        fun sourceLabel(): String =
            "Web page (untrusted): ${title.ifBlank { url }} — $url"

        /** Wrapped for a model prompt with the existing untrusted-content guard. */
        fun toPromptBlock(maxChars: Int = 6_000): String =
            EcosystemLogic.untrustedBlock(sourceLabel(), text, maxChars)
    }

    fun urlContent(
        url: String,
        title: String,
        text: String,
        fetchedAtEpochMs: Long,
    ): UrlContent = UrlContent(
        url = url,
        title = title.trim(),
        text = text,
        fetchedAtEpochMs = fetchedAtEpochMs,
        looksLikeInjection = EcosystemLogic.looksLikeInjection(text),
    )
}
