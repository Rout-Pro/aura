package com.aura.aura_ui.intelligence

import java.time.Instant
import java.time.ZoneId
import kotlin.math.pow

/**
 * Predictive suggestions from AURA's own local data only — reminders, task
 * history, recent commands, routines, project memory. Deterministic: the
 * same inputs always rank the same way, and with no data there are simply
 * no suggestions. Nothing is invented to fill the list.
 *
 * Feedback learning (when enabled): NEVER hides that suggestion for good,
 * DISMISSED hides it for a week and cools its whole category down,
 * REMIND_LATER snoozes it, ACCEPTED warms the category slightly. A
 * dismissed type therefore shows up less, exactly as asked.
 */
object SuggestionEngine {

    data class CommitmentInput(
        val id: String,
        val text: String,
        val dueAtEpochMs: Long,
        val done: Boolean,
        val repeatDaily: Boolean,
    )

    data class CommandInput(val text: String, val atEpochMs: Long)

    /** A past task that did not finish (paused / cancelled / failed). */
    data class IncompleteInput(val task: String, val outcome: String, val atEpochMs: Long)

    data class Inputs(
        val commitments: List<CommitmentInput> = emptyList(),
        val recentCommands: List<CommandInput> = emptyList(),
        val incompleteTasks: List<IncompleteInput> = emptyList(),
        val routines: List<SmartRoutine> = emptyList(),
        val projects: List<ProjectMemory> = emptyList(),
    )

    private const val HOUR_MS = 60L * 60 * 1000
    private const val DAY_MS = 24 * HOUR_MS
    private const val MAX_SUGGESTIONS = 5

    fun generate(
        inputs: Inputs,
        settings: ProactiveSettings,
        feedback: List<SuggestionFeedback>,
        nowEpochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<PredictiveSuggestion> {
        val raw = mutableListOf<PredictiveSuggestion>()
        raw += reminderSuggestions(inputs, nowEpochMs)
        raw += taskSuggestions(inputs, nowEpochMs)
        raw += projectSuggestions(inputs, nowEpochMs)
        raw += routineSuggestions(inputs, nowEpochMs, zone)
        raw += automationSuggestions(inputs, nowEpochMs, zone)
        raw += dailySuggestion(inputs, nowEpochMs, zone)

        val byId = feedback.groupBy { it.suggestionId }
        val categoryFactor = if (settings.adaptiveLearningEnabled) {
            categoryFactors(feedback)
        } else {
            emptyMap()
        }

        return raw
            .filter { settings.categoryEnabled(it.category) }
            .filterNot { isSuppressed(it, byId[it.id].orEmpty(), nowEpochMs, settings) }
            .map { it.copy(score = it.score * (categoryFactor[it.category] ?: 1.0)) }
            .distinctBy { it.id }
            .sortedByDescending { it.score }
            .take(MAX_SUGGESTIONS)
    }

    // ── Rules. Each one needs real evidence and states its "why". ─────────

    private fun reminderSuggestions(inputs: Inputs, now: Long): List<PredictiveSuggestion> =
        inputs.commitments
            .filterNot { it.done }
            .filter { it.dueAtEpochMs - now in -DAY_MS..(2 * HOUR_MS) }
            .sortedBy { it.dueAtEpochMs }
            .take(2)
            .map { c ->
                val overdue = c.dueAtEpochMs < now
                PredictiveSuggestion(
                    id = "reminder:${c.id}",
                    category = SuggestionCategory.REMINDER,
                    title = if (overdue) "Overdue reminder: ${c.text}" else "Coming up: ${c.text}",
                    why = if (overdue) {
                        "This reminder was due ${agoLabel(now - c.dueAtEpochMs)} and is still pending."
                    } else {
                        "This reminder is due in ${inLabel(c.dueAtEpochMs - now)}."
                    },
                    action = SuggestionAction.ACKNOWLEDGE,
                    actionLabel = "Got it",
                    sourceRef = c.id,
                    dueAtEpochMs = c.dueAtEpochMs,
                    score = if (overdue) 0.95 else 0.85,
                )
            }

    private fun taskSuggestions(inputs: Inputs, now: Long): List<PredictiveSuggestion> =
        inputs.incompleteTasks
            .filter { now - it.atEpochMs in 0..(7 * DAY_MS) }
            .sortedByDescending { it.atEpochMs }
            .take(2)
            .map { t ->
                PredictiveSuggestion(
                    id = "task:${stableKey(t.task)}",
                    category = SuggestionCategory.TASK,
                    title = "Resume: ${t.task.take(60)}",
                    why = "This task ended as \"${t.outcome}\" ${agoLabel(now - t.atEpochMs)} and was never finished.",
                    action = SuggestionAction.RUN_COMMAND,
                    actionLabel = "Resume task",
                    command = t.task,
                    risk = SuggestionRisk.NEEDS_CONFIRMATION,
                    score = 0.8,
                )
            }

    private fun projectSuggestions(inputs: Inputs, now: Long): List<PredictiveSuggestion> {
        val stale = inputs.projects
            .filter { it.expiresAtEpochMs == 0L || it.expiresAtEpochMs > now }
            .filter { now - it.lastTouchedAtEpochMs in (2 * DAY_MS)..(30 * DAY_MS) }
            .sortedByDescending { it.lastTouchedAtEpochMs }
        if (stale.isEmpty()) return emptyList()
        val top = stale.first()
        return listOf(
            PredictiveSuggestion(
                id = "project:${top.id}",
                category = SuggestionCategory.PROJECT,
                title = "Continue project: ${top.name}",
                why = "You last worked on \"${top.name}\" ${agoLabel(now - top.lastTouchedAtEpochMs)}." +
                    if (stale.size > 1) " ${stale.size - 1} other project(s) are also waiting." else "",
                action = SuggestionAction.CONTINUE_PROJECT,
                actionLabel = "Continue",
                sourceRef = top.id,
                score = 0.7,
                options = stale.map { it.name },
            ),
        )
    }

    private fun routineSuggestions(
        inputs: Inputs,
        now: Long,
        zone: ZoneId,
    ): List<PredictiveSuggestion> {
        val minuteNow = ProactivePolicy.minuteOfDay(now, zone)
        return inputs.routines
            .filter { it.enabled && it.scheduled }
            .mapNotNull { routine ->
                val routineMinute = routine.hour * 60 + routine.minute
                val until = (routineMinute - minuteNow).mod(24 * 60)
                if (until !in 1..60) return@mapNotNull null
                PredictiveSuggestion(
                    id = "routine:${routine.id}",
                    category = SuggestionCategory.ROUTINE,
                    title = "Routine soon: ${routine.name}",
                    why = "\"${routine.name}\" is scheduled at " +
                        "${ProactivePolicy.minuteLabel(routineMinute)} (${routine.steps.size} step(s)).",
                    action = SuggestionAction.RUN_ROUTINE,
                    actionLabel = "Run now",
                    sourceRef = routine.id,
                    score = 0.65,
                )
            }
            .take(1)
    }

    /**
     * A command the user ran around this time on a previous day. Recent
     * commands are de-duplicated by the store, so this is "same time
     * yesterday-ish", never a claimed habit from a single data point.
     */
    private fun automationSuggestions(
        inputs: Inputs,
        now: Long,
        zone: ZoneId,
    ): List<PredictiveSuggestion> {
        val nowTime = Instant.ofEpochMilli(now).atZone(zone)
        return inputs.recentCommands
            .filter { now - it.atEpochMs in (12 * HOUR_MS)..(3 * DAY_MS) }
            .filter { cmd ->
                val then = Instant.ofEpochMilli(cmd.atEpochMs).atZone(zone)
                val diff = kotlin.math.abs(
                    (then.hour * 60 + then.minute) - (nowTime.hour * 60 + nowTime.minute),
                )
                diff <= 60
            }
            .take(1)
            .map { cmd ->
                PredictiveSuggestion(
                    id = "automation:${stableKey(cmd.text)}",
                    category = SuggestionCategory.AUTOMATION,
                    title = "Run again: ${cmd.text.take(60)}",
                    why = "You ran this around this time ${agoLabel(now - cmd.atEpochMs)}.",
                    action = SuggestionAction.RUN_COMMAND,
                    actionLabel = "Run it",
                    command = cmd.text,
                    score = 0.55,
                )
            }
    }

    private fun dailySuggestion(
        inputs: Inputs,
        now: Long,
        zone: ZoneId,
    ): List<PredictiveSuggestion> {
        val hour = Instant.ofEpochMilli(now).atZone(zone).hour
        if (hour !in 6..11) return emptyList()
        val pendingToday = inputs.commitments.count {
            !it.done && it.dueAtEpochMs in now..(now + DAY_MS)
        }
        val incomplete = inputs.incompleteTasks.count { now - it.atEpochMs <= 7 * DAY_MS }
        if (pendingToday == 0 && incomplete == 0) return emptyList()
        return listOf(
            PredictiveSuggestion(
                id = "daily:briefing",
                category = SuggestionCategory.DAILY,
                title = "Your day at a glance",
                why = "You have $pendingToday reminder(s) due in the next day" +
                    if (incomplete > 0) " and $incomplete unfinished task(s)." else ".",
                action = SuggestionAction.ACKNOWLEDGE,
                actionLabel = "View",
                score = 0.6,
            ),
        )
    }

    // ── Feedback learning ─────────────────────────────────────────────────

    private fun isSuppressed(
        suggestion: PredictiveSuggestion,
        own: List<SuggestionFeedback>,
        now: Long,
        settings: ProactiveSettings,
    ): Boolean {
        if (!settings.adaptiveLearningEnabled) {
            // Learning off still honours an explicit "never" / snooze: those
            // are direct instructions, not inferred preferences.
            return own.any {
                it.kind == FeedbackKind.NEVER.name ||
                    (it.kind == FeedbackKind.REMIND_LATER.name && it.snoozeUntilEpochMs > now)
            }
        }
        return own.any { f ->
            when (f.kind) {
                FeedbackKind.NEVER.name -> true
                FeedbackKind.REMIND_LATER.name -> f.snoozeUntilEpochMs > now
                FeedbackKind.DISMISSED.name -> now - f.atEpochMs < 7 * DAY_MS
                FeedbackKind.ACCEPTED.name -> now - f.atEpochMs < DAY_MS
                else -> false
            }
        }
    }

    /** Dismissals cool a category down (×0.7 each, floor 0.2); accepts warm it (×1.1, cap 1.3). */
    fun categoryFactors(feedback: List<SuggestionFeedback>): Map<SuggestionCategory, Double> {
        val result = mutableMapOf<SuggestionCategory, Double>()
        feedback.groupBy { it.category }.forEach { (name, items) ->
            val category = runCatching { SuggestionCategory.valueOf(name) }.getOrNull()
                ?: return@forEach
            val dismissals = items.count {
                it.kind == FeedbackKind.DISMISSED.name || it.kind == FeedbackKind.NEVER.name
            }
            val accepts = items.count { it.kind == FeedbackKind.ACCEPTED.name }
            val factor = (0.7.pow(dismissals) * 1.1.pow(accepts)).coerceIn(0.2, 1.3)
            result[category] = factor
        }
        return result
    }

    /** Stable, content-derived key so feedback matches across regenerations. */
    fun stableKey(text: String): String =
        text.trim().lowercase().hashCode().toUInt().toString(16)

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
