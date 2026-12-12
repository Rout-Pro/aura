package com.aura.aura_ui.intelligence

import kotlinx.serialization.Serializable

/**
 * AURA 3.0 — Predictive & Proactive AI Intelligence: the shared vocabulary.
 *
 * Everything in this package is LOCAL and DETERMINISTIC. Suggestions are
 * derived only from AURA's own data (reminders, task history, recent
 * commands, routines, project memory the user can inspect). Nothing here
 * reads other apps' notifications, and no external content (screen text,
 * web pages, messages) can ever authorize an action — execution always
 * needs the user's own approval, except low-risk actions the user has
 * explicitly opted into auto-running in [ProactiveSettings].
 *
 * Internal roles (multi-agent coordination, kept as plain structure — no
 * extra model calls for deterministic work):
 *  - Orchestrator: [IntelligenceCoordinator] — gathers a snapshot, routes.
 *  - Predictive: [SuggestionEngine] — ranks what might help next.
 *  - Context: [PersonalContextEngine] — relevance-scored retrieval.
 *  - Memory: existing `agent/memory` store + [AdaptiveMemory] metadata.
 *  - Research: existing agent/research lane (not duplicated here).
 *  - Automation: existing `agent/commands` executor + automation registry.
 *  - Routine: [RoutineParser] + [RoutineScheduler]/[RoutineRunner].
 *  - Verification: [PredictiveWorkflow] verify stage + executor's own
 *    screen verification. No role may bypass confirmation or security.
 *  - Recommendation: the dashboard surface that explains each suggestion.
 */

enum class SuggestionCategory { REMINDER, ROUTINE, TASK, PROJECT, AUTOMATION, DAILY }

enum class SuggestionRisk { LOW, NEEDS_CONFIRMATION }

/** What accepting a suggestion actually does. */
enum class SuggestionAction {
    /** Run [PredictiveSuggestion.command] through the existing command/agent lane. */
    RUN_COMMAND,

    /** Create a reminder from [PredictiveSuggestion.command] at [PredictiveSuggestion.dueAtEpochMs]. */
    CREATE_REMINDER,

    /** Run the routine named by [PredictiveSuggestion.sourceRef] now. */
    RUN_ROUTINE,

    /** Continue the project named by [PredictiveSuggestion.sourceRef]. */
    CONTINUE_PROJECT,

    /** Nothing to execute; accepting just acknowledges it. */
    ACKNOWLEDGE,
}

/**
 * One predictive suggestion. [id] is deterministic (category + source), so
 * feedback survives regeneration and the same suggestion is never re-shown
 * as if it were new. [why] is mandatory: a suggestion AURA cannot explain
 * from real local data is never created.
 */
data class PredictiveSuggestion(
    val id: String,
    val category: SuggestionCategory,
    val title: String,
    val why: String,
    val action: SuggestionAction,
    val actionLabel: String,
    val command: String? = null,
    val sourceRef: String = "",
    val dueAtEpochMs: Long = 0L,
    val risk: SuggestionRisk = SuggestionRisk.LOW,
    val score: Double = 0.0,
    /** When several projects match, the choices to clarify between. */
    val options: List<String> = emptyList(),
)

enum class FeedbackKind { ACCEPTED, DISMISSED, REMIND_LATER, NEVER }

/** Persisted user feedback on a suggestion; drives adaptive ranking. */
@Serializable
data class SuggestionFeedback(
    val suggestionId: String,
    val category: String,
    val kind: String,
    val atEpochMs: Long,
    val snoozeUntilEpochMs: Long = 0L,
)

enum class ProactiveFrequency(val maxPerDay: Int, val minGapMs: Long) {
    LOW(maxPerDay = 1, minGapMs = 12L * 60 * 60 * 1000),
    NORMAL(maxPerDay = 3, minGapMs = 4L * 60 * 60 * 1000),
}

/**
 * Proactive behaviour controls. Conservative by default: the master switch
 * is OFF, so AURA never pushes a proactive notification until the user
 * turns it on. The dashboard (pull) still works with the master off —
 * opening it is the user's own choice.
 */
data class ProactiveSettings(
    val masterEnabled: Boolean = false,
    /** Minutes from midnight, local time. Quiet window may wrap midnight. */
    val quietStartMinute: Int = 22 * 60,
    val quietEndMinute: Int = 7 * 60,
    val frequency: ProactiveFrequency = ProactiveFrequency.LOW,
    // Category toggles.
    val remindersEnabled: Boolean = true,
    val routinesEnabled: Boolean = true,
    val tasksEnabled: Boolean = true,
    val projectsEnabled: Boolean = true,
    val automationEnabled: Boolean = true,
    val dailyEnabled: Boolean = true,
    // Awareness toggles.
    val projectAwareness: Boolean = true,
    /** No calendar provider is connected yet; kept honest in the UI. */
    val calendarAwareness: Boolean = false,
    val routineAwareness: Boolean = true,
    /** May the intelligence layer read AURA's own memory store at all? */
    val memoryPermission: Boolean = true,
    // Daily Intelligence sources (user-chosen).
    val dailyShowReminders: Boolean = true,
    val dailyShowProjects: Boolean = true,
    val dailyShowIncomplete: Boolean = true,
    val dailyShowSuggested: Boolean = true,
    /** Low-risk suggestions may run without a tap. Default: approval. */
    val lowRiskAutoEnabled: Boolean = false,
    /** Learn from Accept/Dismiss feedback. Off = ranking ignores feedback. */
    val adaptiveLearningEnabled: Boolean = true,
) {
    fun categoryEnabled(category: SuggestionCategory): Boolean = when (category) {
        SuggestionCategory.REMINDER -> remindersEnabled
        SuggestionCategory.ROUTINE -> routinesEnabled
        SuggestionCategory.TASK -> tasksEnabled
        SuggestionCategory.PROJECT -> projectsEnabled && projectAwareness
        SuggestionCategory.AUTOMATION -> automationEnabled
        SuggestionCategory.DAILY -> dailyEnabled
    }
}

enum class RoutineStepKind { WEATHER, MUSIC, OPEN_APP, SEARCH, BRIEFING, REMINDER, MESSAGE, COMMAND }

@Serializable
data class RoutineStep(
    val text: String,
    val kind: String = RoutineStepKind.COMMAND.name,
    /** Send/post/delete/pay: never auto-executed, always needs the user. */
    val consequential: Boolean = false,
) {
    val stepKind: RoutineStepKind
        get() = runCatching { RoutineStepKind.valueOf(kind) }.getOrDefault(RoutineStepKind.COMMAND)
}

@Serializable
data class SmartRoutine(
    val id: String,
    val name: String,
    val steps: List<RoutineStep>,
    /** -1 = manual only (no schedule). */
    val hour: Int = -1,
    val minute: Int = 0,
    val repeatDaily: Boolean = true,
    val enabled: Boolean = true,
    val createdAtEpochMs: Long = 0L,
    val template: String = "",
) {
    val scheduled: Boolean get() = hour in 0..23
}

@Serializable
data class RoutineRun(
    val id: String,
    val routineId: String,
    val routineName: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long,
    /** completed / partial / skipped / failed — the honest outcome. */
    val outcome: String,
    val detail: String,
)

/**
 * Project memory on top of the existing memory store: user-visible,
 * user-editable, never silently filled with sensitive content. Relevance
 * decays with age; [expiresAtEpochMs] 0 means no expiry.
 */
@Serializable
data class ProjectMemory(
    val id: String,
    val name: String,
    val summary: String,
    val lastTouchedAtEpochMs: Long,
    val createdAtEpochMs: Long = 0L,
    val expiresAtEpochMs: Long = 0L,
    val source: String = "user",
)

/** Outcome of an intelligence-executed action (suggestion / routine step). */
@Serializable
data class TaskOutcomeRecord(
    val id: String,
    val task: String,
    val outcome: String,
    val success: Boolean,
    val atEpochMs: Long,
    val projectName: String = "",
)

/** One retrievable piece of personal context for [PersonalContextEngine]. */
data class ContextItem(
    val id: String,
    val kind: String, // project / task / reminder / memory / note / routine
    val title: String,
    val text: String,
    val atEpochMs: Long,
    val weight: Double = 1.0,
)
