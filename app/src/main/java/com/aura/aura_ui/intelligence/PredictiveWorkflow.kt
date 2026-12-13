package com.aura.aura_ui.intelligence

/**
 * Predictive automation workflow:
 * suggest → explain → approval → plan → execute → verify → report.
 *
 * Approval is the default for everything. The single exception is a
 * low-risk suggestion when the user has explicitly enabled low-risk auto
 * AND the proactive master switch is on — a policy the user configured,
 * never a default AURA chose for them. Consequential work
 * ([SuggestionRisk.NEEDS_CONFIRMATION]) always waits for the user.
 */
object PredictiveWorkflow {

    enum class Stage { SUGGEST, EXPLAIN, APPROVAL, PLAN, EXECUTE, VERIFY, REPORT }

    data class Plan(
        val suggestion: PredictiveSuggestion,
        val steps: List<String>,
        val requiresApproval: Boolean,
        val autoAllowed: Boolean,
    )

    fun planFor(suggestion: PredictiveSuggestion, settings: ProactiveSettings): Plan {
        val autoAllowed = settings.masterEnabled &&
            settings.lowRiskAutoEnabled &&
            suggestion.risk == SuggestionRisk.LOW &&
            suggestion.action in setOf(
                SuggestionAction.ACKNOWLEDGE,
                SuggestionAction.CREATE_REMINDER,
                SuggestionAction.RUN_ROUTINE,
            )
        val steps = buildList {
            add("Explain: ${suggestion.why}")
            add(
                when (suggestion.action) {
                    SuggestionAction.RUN_COMMAND ->
                        "Run command: ${suggestion.command ?: suggestion.title}"
                    SuggestionAction.CREATE_REMINDER ->
                        "Create reminder: ${suggestion.command ?: suggestion.title}"
                    SuggestionAction.RUN_ROUTINE -> "Run routine: ${suggestion.title}"
                    SuggestionAction.CONTINUE_PROJECT ->
                        "Continue project: ${suggestion.title}"
                    SuggestionAction.ACKNOWLEDGE -> "Acknowledge and clear the suggestion"
                },
            )
            add("Verify the result on screen / in Iris's own records")
            add("Report what actually happened")
        }
        return Plan(
            suggestion = suggestion,
            steps = steps,
            requiresApproval = !autoAllowed,
            autoAllowed = autoAllowed,
        )
    }

    /**
     * Honest verification of an execution reply: the existing command
     * executor already verifies on screen and says so when it cannot, so
     * a reply that admits failure is a failed verification — never
     * upgraded to success here.
     */
    fun verified(reply: String?): Boolean {
        if (reply.isNullOrBlank()) return false
        val lower = reply.lowercase()
        // Refusals, admitted failures, missing setup and "waiting on your
        // tap/confirmation" replies are NOT verified success. Hints are
        // phrases the real executor actually returns (checked against
        // NaturalCommandParser/Executor, MacroCommands, FeatureCommands);
        // a bare "nahi" is deliberately not a hint — honest success lines
        // can contain it ("bina tumhare dabaye kuch nahi jayega" style
        // warnings ride along with a completed open).
        val failureHints = listOf(
            "nahi kar payi", "nahi kar sakti", "nahi ho paya", "nahi hua",
            "nahi mila", "nahi mili", "khol nahi payi", "khul nahi paya",
            "installed nahi", "not configured", "permission chahiye",
            "permission required", "confirm karo", "confirm karna hoga",
            "confirm nahi hui", "confirm nahi ho paya", "verify nahi ho paya",
            "dabana hoga", "bheja nahi", "type nahi ho paya", "type nahi kiya",
            "tap nahi laga", "kaam nahi kiya", "nahi laga", "nahi chala",
            "nahi chale", "key nahi lagi", "saved nahi hai", "ruk gayi",
            "could not", "failed", "unavailable",
        )
        return failureHints.none { it in lower }
    }
}
