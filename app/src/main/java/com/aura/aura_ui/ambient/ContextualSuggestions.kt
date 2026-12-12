package com.aura.aura_ui.ambient

import kotlinx.serialization.Serializable

/**
 * Contextual assistance suggestions: the ambient layer's own suggestion
 * kinds, covering what v8's [com.aura.aura_ui.intelligence.SuggestionEngine]
 * does not see — ecosystem workspace tasks, failed ecosystem workflows and
 * interrupted research — plus upcoming reminders in the same explained
 * format. Ids are prefixed "ambient:" so they can never collide with v8
 * suggestion ids, and a coordinator showing both lists should de-duplicate
 * reminders by [AmbientSuggestion.sourceRef].
 *
 * Every suggestion carries its reason ([AmbientSuggestion.why]) from real
 * local data and is labelled [EvidenceClass.INFERRED]: AURA inferred it
 * might help; it is never presented as a fact about the user. Feedback is
 * persisted by [AmbientStore]: Accept, Dismiss, Remind Later and
 * Disable Similar (which silences the whole kind until re-enabled).
 */
enum class AmbientSuggestionKind(val label: String) {
    UNFINISHED_TASK("Unfinished task"),
    UPCOMING_REMINDER("Upcoming reminder"),
    FAILED_WORKFLOW("Failed workflow"),
    INTERRUPTED_RESEARCH("Interrupted research"),
}

enum class AmbientFeedbackAction { ACCEPTED, DISMISSED, REMIND_LATER, DISABLE_SIMILAR }

data class AmbientSuggestion(
    val id: String,
    val kind: AmbientSuggestionKind,
    val title: String,
    /** Mandatory: the real local evidence behind this suggestion. */
    val why: String,
    val actionLabel: String,
    /** Command/goal to run on Accept; null = accepting just acknowledges. */
    val command: String? = null,
    val sourceRef: String = "",
    val score: Double = 0.0,
    /** Re-running something that failed always asks first. */
    val needsConfirmation: Boolean = false,
    val evidence: EvidenceClass = EvidenceClass.INFERRED,
)

/** Persisted feedback; [kind] + [action] names so old rows survive enum edits. */
@Serializable
data class AmbientSuggestionFeedback(
    val suggestionId: String,
    val kind: String,
    val action: String,
    val atEpochMs: Long,
    val snoozeUntilEpochMs: Long = 0L,
)

object ContextualSuggestions {

    data class TaskInput(
        val id: String,
        val title: String,
        val projectName: String,
        val createdAtEpochMs: Long,
        val completed: Boolean,
    )

    data class ReminderInput(
        val id: String,
        val text: String,
        val dueAtEpochMs: Long,
        val done: Boolean,
    )

    data class WorkflowInput(
        val runId: String,
        val workflowId: String,
        val workflowName: String,
        /** WorkflowRunStatus name: FAILED / CANCELLED / AWAITING_APPROVAL / … */
        val status: String,
        val finishedAtEpochMs: Long,
        val lastLogLine: String = "",
    )

    data class ResearchInput(
        val id: String,
        val query: String,
        val hasAnswer: Boolean,
        val createdAtEpochMs: Long,
    )

    data class Inputs(
        val tasks: List<TaskInput> = emptyList(),
        val reminders: List<ReminderInput> = emptyList(),
        val workflows: List<WorkflowInput> = emptyList(),
        val research: List<ResearchInput> = emptyList(),
    )

    private const val HOUR_MS = 60L * 60 * 1000
    private const val DAY_MS = 24 * HOUR_MS
    private const val MAX_SUGGESTIONS = 5
    const val REMIND_LATER_SNOOZE_MS = 3L * HOUR_MS

    /**
     * Generate ranked suggestions. When [proactiveOnly] is true (a push /
     * notification surface), [presence] gates everything: Focus/DND/Offline
     * mean silence. A pull surface (the user opened AURA) passes
     * proactiveOnly = false and still sees the list.
     */
    fun generate(
        inputs: Inputs,
        feedback: List<AmbientSuggestionFeedback>,
        nowEpochMs: Long,
        presence: PresenceState = PresenceState.AVAILABLE,
        proactiveOnly: Boolean = false,
    ): List<AmbientSuggestion> {
        if (proactiveOnly && !SmartPresence.canInterrupt(presence, urgent = false)) {
            // Urgent reminders may still pass in Busy/Away.
            if (!SmartPresence.canInterrupt(presence, urgent = true)) return emptyList()
            return generate(inputs, feedback, nowEpochMs)
                .filter { it.kind == AmbientSuggestionKind.UPCOMING_REMINDER }
        }
        val raw = buildList {
            addAll(reminderSuggestions(inputs, nowEpochMs))
            addAll(taskSuggestions(inputs, nowEpochMs))
            addAll(workflowSuggestions(inputs, nowEpochMs))
            addAll(researchSuggestions(inputs, nowEpochMs))
        }
        val disabledKinds = feedback
            .filter { it.action == AmbientFeedbackAction.DISABLE_SIMILAR.name }
            .map { it.kind }
            .toSet()
        val byId = feedback.groupBy { it.suggestionId }
        return raw
            .filterNot { it.kind.name in disabledKinds }
            .filterNot { isSuppressed(byId[it.id].orEmpty(), nowEpochMs) }
            .distinctBy { it.id }
            .sortedByDescending { it.score }
            .take(MAX_SUGGESTIONS)
    }

    /** Build the feedback row to persist for one user action. */
    fun feedbackFor(
        suggestion: AmbientSuggestion,
        action: AmbientFeedbackAction,
        nowEpochMs: Long,
    ): AmbientSuggestionFeedback = AmbientSuggestionFeedback(
        suggestionId = suggestion.id,
        kind = suggestion.kind.name,
        action = action.name,
        atEpochMs = nowEpochMs,
        snoozeUntilEpochMs = if (action == AmbientFeedbackAction.REMIND_LATER) {
            nowEpochMs + REMIND_LATER_SNOOZE_MS
        } else {
            0L
        },
    )

    // ── Rules. Each needs real evidence and states its "why". ─────────────

    private fun reminderSuggestions(inputs: Inputs, now: Long): List<AmbientSuggestion> =
        inputs.reminders
            .filterNot { it.done }
            .filter { it.dueAtEpochMs - now in -DAY_MS..(2 * HOUR_MS) }
            .sortedBy { it.dueAtEpochMs }
            .take(2)
            .map { r ->
                val overdue = r.dueAtEpochMs < now
                AmbientSuggestion(
                    id = "ambient:reminder:${r.id}",
                    kind = AmbientSuggestionKind.UPCOMING_REMINDER,
                    title = if (overdue) "Overdue reminder: ${r.text}" else "Coming up: ${r.text}",
                    why = if (overdue) {
                        "This reminder was due ${agoLabel(now - r.dueAtEpochMs)} and is still pending."
                    } else {
                        "This reminder is due in ${inLabel(r.dueAtEpochMs - now)}."
                    },
                    actionLabel = "Got it",
                    sourceRef = r.id,
                    score = if (overdue) 0.95 else 0.85,
                )
            }

    private fun taskSuggestions(inputs: Inputs, now: Long): List<AmbientSuggestion> =
        inputs.tasks
            .filterNot { it.completed }
            .filter { now - it.createdAtEpochMs in DAY_MS..(30 * DAY_MS) }
            .sortedBy { it.createdAtEpochMs }
            .take(2)
            .map { t ->
                AmbientSuggestion(
                    id = "ambient:task:${t.id}",
                    kind = AmbientSuggestionKind.UNFINISHED_TASK,
                    title = "Unfinished task: ${t.title.take(60)}",
                    why = "You added this task ${agoLabel(now - t.createdAtEpochMs)}" +
                        (if (t.projectName.isNotBlank()) {
                            " in project \"${t.projectName}\""
                        } else {
                            ""
                        }) +
                        " and it is still open.",
                    actionLabel = "Continue task",
                    command = "Mera task \"${t.title}\" continue karne mein madad karo",
                    sourceRef = t.id,
                    score = 0.75,
                )
            }

    private fun workflowSuggestions(inputs: Inputs, now: Long): List<AmbientSuggestion> =
        inputs.workflows
            .filter { it.status in FAILED_STATUSES }
            .filter { now - it.finishedAtEpochMs in 0..(7 * DAY_MS) }
            .sortedByDescending { it.finishedAtEpochMs }
            .take(2)
            .map { w ->
                AmbientSuggestion(
                    id = "ambient:workflow:${w.workflowId}",
                    kind = AmbientSuggestionKind.FAILED_WORKFLOW,
                    title = "Workflow needs attention: ${w.workflowName}",
                    why = "Its last run ended as ${w.status.lowercase().replace('_', ' ')} " +
                        agoLabel(now - w.finishedAtEpochMs) +
                        (if (w.lastLogLine.isNotBlank()) {
                            " — \"${w.lastLogLine.take(90)}\""
                        } else {
                            "."
                        }),
                    actionLabel = "Review workflow",
                    command = "Workflow \"${w.workflowName}\" check karo aur batao kya fail hua",
                    sourceRef = w.workflowId,
                    score = 0.8,
                    needsConfirmation = true,
                )
            }

    private fun researchSuggestions(inputs: Inputs, now: Long): List<AmbientSuggestion> =
        inputs.research
            .filterNot { it.hasAnswer }
            .filter { now - it.createdAtEpochMs in 0..(14 * DAY_MS) }
            .sortedByDescending { it.createdAtEpochMs }
            .take(2)
            .map { r ->
                AmbientSuggestion(
                    id = "ambient:research:${r.id}",
                    kind = AmbientSuggestionKind.INTERRUPTED_RESEARCH,
                    title = "Research left unfinished: ${r.query.take(60)}",
                    why = "You started this research ${agoLabel(now - r.createdAtEpochMs)} " +
                        "and no answer was saved.",
                    actionLabel = "Research again",
                    command = "${r.query} par research karo aur sources ke saath jawab do",
                    sourceRef = r.id,
                    score = 0.7,
                )
            }

    private val FAILED_STATUSES = setOf("FAILED", "CANCELLED", "AWAITING_APPROVAL")

    // ── Feedback suppression ──────────────────────────────────────────────

    private fun isSuppressed(
        own: List<AmbientSuggestionFeedback>,
        now: Long,
    ): Boolean = own.any { f ->
        when (f.action) {
            AmbientFeedbackAction.DISABLE_SIMILAR.name -> true
            AmbientFeedbackAction.REMIND_LATER.name -> f.snoozeUntilEpochMs > now
            AmbientFeedbackAction.DISMISSED.name -> now - f.atEpochMs < 7 * DAY_MS
            AmbientFeedbackAction.ACCEPTED.name -> now - f.atEpochMs < DAY_MS
            else -> false
        }
    }

    fun agoLabel(deltaMs: Long): String = when {
        deltaMs < HOUR_MS -> "${(deltaMs / 60_000).coerceAtLeast(1)} min ago"
        deltaMs < DAY_MS -> "${deltaMs / HOUR_MS} hour(s) ago"
        else -> "${deltaMs / DAY_MS} day(s) ago"
    }

    fun inLabel(deltaMs: Long): String = when {
        deltaMs < HOUR_MS -> "${(deltaMs / 60_000).coerceAtLeast(1)} min"
        else -> "${deltaMs / HOUR_MS} hour(s)"
    }
}
