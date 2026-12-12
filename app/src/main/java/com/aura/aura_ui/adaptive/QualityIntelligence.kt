package com.aura.aura_ui.adaptive

/**
 * Quality Intelligence: build health, local crash reports model, API
 * failures, provider availability, agent failures, workflow completion
 * rates, memory quality, DB errors and permission problems — with issue
 * detection, severity, suggested fixes, test recommendations, resolution
 * history and quality reports.
 *
 * Diagnostic text is ALWAYS passed through [DiagnosticRedactor] so logs
 * never carry private data or credentials.
 */
enum class QualitySignalKind {
    BUILD, CRASH, API_FAILURE, PROVIDER_AVAILABILITY, AGENT_FAILURE,
    WORKFLOW, MEMORY_QUALITY, DATABASE, PERMISSION,
}

enum class Severity { INFO, LOW, MEDIUM, HIGH, CRITICAL }

data class QualitySignal(
    val kind: QualitySignalKind,
    val ok: Boolean,
    val detail: String,
    val atEpochMs: Long = 0L,
)

data class QualityIssue(
    val id: String,
    val kind: QualitySignalKind,
    val severity: Severity,
    val summary: String, // already redacted
    val occurrences: Int,
    val suggestedFix: String,
    val testRecommendation: String,
    val resolved: Boolean = false,
    val resolutionNote: String = "",
)

object DiagnosticRedactor {
    private val patterns: List<Pair<Regex, String>> = listOf(
        // key=value secrets
        Regex("""(?i)\b(password|passwd|pin|otp|api[_-]?key|secret|token|authorization)\b\s*[:=]\s*\S+""") to "$1=[REDACTED]",
        // bearer tokens / known key shapes
        Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-]+""") to "Bearer [REDACTED]",
        Regex("""\b(sk|pk|ghp|gho|xox[baprs])[-_][A-Za-z0-9]{8,}\b""") to "[REDACTED-KEY]",
        // emails and phone-like numbers
        Regex("""\b[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}\b""") to "[REDACTED-EMAIL]",
        Regex("""\+?\d[\d \-]{8,}\d""") to "[REDACTED-NUMBER]",
        // card-like numbers
        Regex("""\b\d{4}[- ]\d{4}[- ]\d{4}[- ]\d{4}\b""") to "[REDACTED-CARD]",
    )

    fun redact(text: String): String =
        patterns.fold(text) { acc, (regex, replacement) -> regex.replace(acc, replacement) }
}

class QualityIntelligence {
    private val signals = mutableListOf<QualitySignal>()
    private val resolutions = mutableListOf<QualityIssue>()

    fun record(signal: QualitySignal) {
        signals += signal.copy(detail = DiagnosticRedactor.redact(signal.detail))
    }

    fun signals(): List<QualitySignal> = signals.toList()
    fun resolutionHistory(): List<QualityIssue> = resolutions.toList()

    private fun severityFor(kind: QualitySignalKind, occurrences: Int): Severity = when {
        kind == QualitySignalKind.CRASH && occurrences >= 3 -> Severity.CRITICAL
        kind == QualitySignalKind.CRASH -> Severity.HIGH
        occurrences >= 5 -> Severity.HIGH
        occurrences >= 3 -> Severity.MEDIUM
        occurrences >= 1 -> Severity.LOW
        else -> Severity.INFO
    }

    private fun fixFor(kind: QualitySignalKind): Pair<String, String> = when (kind) {
        QualitySignalKind.BUILD -> "Fix first compiler error; re-run CI" to "Add a regression unit test"
        QualitySignalKind.CRASH -> "Reproduce locally, read redacted stack, guard the path" to "Add crash-repro test"
        QualitySignalKind.API_FAILURE -> "Check provider status, retry with backoff, show honest error" to "Mock failure responses in tests"
        QualitySignalKind.PROVIDER_AVAILABILITY -> "Fail over to configured fallback or label NOT CONFIGURED" to "Test provider-down path"
        QualitySignalKind.AGENT_FAILURE -> "Review agent scope/inputs; verify before retry" to "Add agent task test cases"
        QualitySignalKind.WORKFLOW -> "Inspect failing step; add checkpoint + verification" to "Workflow end-to-end test"
        QualitySignalKind.MEMORY_QUALITY -> "Dedupe/correct entries; check labels" to "Memory retrieval tests"
        QualitySignalKind.DATABASE -> "Check migration + integrity; never wipe silently" to "Migration test"
        QualitySignalKind.PERMISSION -> "Explain need, re-request gracefully, degrade honestly" to "Permission-denied UI test"
    }

    /** Detect issues: grouped failures per kind, severity by frequency. */
    fun detectIssues(): List<QualityIssue> =
        signals.filter { !it.ok }
            .groupBy { it.kind }
            .map { (kind, hits) ->
                val (fix, test) = fixFor(kind)
                QualityIssue(
                    id = "qi-${kind.name.lowercase()}",
                    kind = kind,
                    severity = severityFor(kind, hits.size),
                    summary = DiagnosticRedactor.redact(
                        "${hits.size} ${kind.name} failure(s); latest: ${hits.last().detail}"),
                    occurrences = hits.size,
                    suggestedFix = fix, testRecommendation = test,
                )
            }
            .sortedByDescending { it.severity.ordinal }

    fun resolve(issue: QualityIssue, note: String): QualityIssue {
        val resolved = issue.copy(resolved = true,
            resolutionNote = DiagnosticRedactor.redact(note))
        resolutions += resolved
        return resolved
    }

    /** Workflow completion rate: verified-complete / total (honest). */
    fun workflowCompletionRate(outcomes: List<TaskOutcome>): Double =
        if (outcomes.isEmpty()) 0.0
        else outcomes.count { it.countsAsComplete }.toDouble() / outcomes.size

    fun qualityReport(outcomes: List<TaskOutcome>): String = buildString {
        appendLine("AURA Quality Report")
        appendLine("Signals: ${signals.size} (${signals.count { it.ok }} ok, ${signals.count { !it.ok }} failed)")
        appendLine("Workflow verified-completion rate: " +
            "${(workflowCompletionRate(outcomes) * 100).toInt()}% of ${outcomes.size} outcomes")
        val issues = detectIssues()
        if (issues.isEmpty()) appendLine("No issues detected from recorded signals.")
        issues.forEach {
            appendLine("- [${it.severity}] ${it.summary}")
            appendLine("  Fix: ${it.suggestedFix} | Test: ${it.testRecommendation}")
        }
        if (resolutions.isNotEmpty()) {
            appendLine("Resolved: ${resolutions.size}")
            resolutions.forEach { appendLine("- ${it.id}: ${it.resolutionNote}") }
        }
        appendLine("Note: diagnostic details are redacted; no private data is included.")
    }
}
