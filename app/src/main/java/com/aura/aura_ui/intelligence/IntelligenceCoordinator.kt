package com.aura.aura_ui.intelligence

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aura.aura_ui.MainActivity
import com.aura.aura_ui.R
import com.aura.aura_ui.agent.commands.NaturalCommandExecutor
import com.aura.aura_ui.agent.memory.MemoryType
import com.aura.aura_ui.agent.memory.memoryService
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.data.preferences.RecentCommandsStore

/**
 * Orchestrator role: gathers one local snapshot from the existing systems
 * (memory, reminders, recent commands, notes, routines, projects), asks
 * the predictive/context engines, and executes approved suggestions
 * through the existing command/agent lane. Lazy and cached — nothing here
 * runs continuously, and no model is called for deterministic work.
 */
object IntelligenceCoordinator {

    data class DailyIntelligence(
        val reminders: List<String>,
        val projects: List<String>,
        val incompleteTasks: List<String>,
        val suggestedActions: List<PredictiveSuggestion>,
    ) {
        val isEmpty: Boolean
            get() = reminders.isEmpty() && projects.isEmpty() &&
                incompleteTasks.isEmpty() && suggestedActions.isEmpty()
    }

    data class Insights(
        val accepted: Int,
        val dismissed: Int,
        val neverSuggested: Int,
        val routinesRun: Int,
        val routineSuccessRate: Double?,
        val outcomesRecorded: Int,
    )

    // 60s cache: dashboard recompositions and worker checks share one
    // snapshot instead of re-reading every store (battery / 6GB-RAM care).
    private var cachedAtMs: Long = 0L
    private var cachedSuggestions: List<PredictiveSuggestion> = emptyList()

    @Synchronized
    fun invalidateCache() {
        cachedAtMs = 0L
    }

    fun suggestions(context: Context, nowEpochMs: Long = System.currentTimeMillis()): List<PredictiveSuggestion> {
        IntelligenceStore.hydrate(context)
        synchronized(this) {
            if (nowEpochMs - cachedAtMs < 60_000L) return cachedSuggestions
        }
        val settings = IntelligenceStore.settings.value
        val result = SuggestionEngine.generate(
            inputs = snapshot(context, settings),
            settings = settings,
            feedback = IntelligenceStore.feedback.value,
            nowEpochMs = nowEpochMs,
        )
        synchronized(this) {
            cachedAtMs = nowEpochMs
            cachedSuggestions = result
        }
        return result
    }

    /** Build engine inputs from existing systems only. */
    fun snapshot(context: Context, settings: ProactiveSettings): SuggestionEngine.Inputs {
        val app = context.applicationContext
        RecentCommandsStore.hydrate(app)
        val commitments: List<SuggestionEngine.CommitmentInput>
        val incomplete: List<SuggestionEngine.IncompleteInput>
        if (settings.memoryPermission) {
            val memory = memoryService(app)
            commitments = memory.allCommitments().map {
                SuggestionEngine.CommitmentInput(it.id, it.text, it.dueAtEpochMs, it.done, it.repeatDaily)
            }
            incomplete = memory.allEntries()
                .filter { it.type == MemoryType.ACTION_LOG }
                .mapNotNull { entry ->
                    val parts = entry.text.split(" → ", limit = 2)
                    if (parts.size != 2) return@mapNotNull null
                    val outcome = parts[1].trim()
                    val unfinished = listOf("cancelled", "paused", "failed", "stopped")
                        .any { outcome.startsWith(it, ignoreCase = true) }
                    if (!unfinished) return@mapNotNull null
                    SuggestionEngine.IncompleteInput(parts[0].trim(), outcome, entry.freshestAtEpochMs)
                }
        } else {
            commitments = emptyList()
            incomplete = emptyList()
        }
        return SuggestionEngine.Inputs(
            commitments = commitments,
            recentCommands = RecentCommandsStore.commands.value.map {
                SuggestionEngine.CommandInput(it.text, it.atEpochMs)
            },
            incompleteTasks = incomplete,
            routines = if (settings.routineAwareness) IntelligenceStore.routines.value else emptyList(),
            projects = IntelligenceStore.projects.value,
        )
    }

    /** Context items for [PersonalContextEngine] from the same local stores. */
    fun contextItems(context: Context, settings: ProactiveSettings): List<ContextItem> {
        val app = context.applicationContext
        QuickNotesStore.hydrate(app)
        val items = mutableListOf<ContextItem>()
        IntelligenceStore.projects.value.forEach { project ->
            items += ContextItem(
                id = "project:${project.id}", kind = "project",
                title = project.name, text = project.summary,
                atEpochMs = project.lastTouchedAtEpochMs, weight = 1.4,
            )
        }
        IntelligenceStore.routines.value.forEach { routine ->
            items += ContextItem(
                id = "routine:${routine.id}", kind = "routine",
                title = routine.name,
                text = routine.steps.joinToString(" ") { it.text },
                atEpochMs = routine.createdAtEpochMs, weight = 0.8,
            )
        }
        QuickNotesStore.notes.value.take(20).forEach { note ->
            items += ContextItem(
                id = "note:${note.id}", kind = "note",
                title = note.text.take(40), text = note.text,
                atEpochMs = note.atEpochMs, weight = 0.9,
            )
        }
        if (settings.memoryPermission) {
            val memory = memoryService(app)
            memory.allCommitments().filterNot { it.done }.forEach { c ->
                items += ContextItem(
                    id = "reminder:${c.id}", kind = "reminder",
                    title = c.text, text = c.text,
                    atEpochMs = c.dueAtEpochMs, weight = 1.1,
                )
            }
            memory.allEntries()
                .filterNot { it.sensitive }
                .sortedByDescending { it.freshestAtEpochMs }
                .take(60)
                .forEach { entry ->
                    items += ContextItem(
                        id = "memory:${entry.id}", kind = "memory",
                        title = entry.text.take(40), text = entry.text,
                        atEpochMs = entry.freshestAtEpochMs,
                        weight = if (entry.pinned) 1.3 else 1.0,
                    )
                }
        }
        return items
    }

    /** Daily Intelligence: only real local data, sources chosen by the user. */
    fun dailyIntelligence(
        context: Context,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): DailyIntelligence {
        IntelligenceStore.hydrate(context)
        val settings = IntelligenceStore.settings.value
        val inputs = snapshot(context, settings)
        val dayMs = 24L * 60 * 60 * 1000
        return DailyIntelligence(
            reminders = if (settings.dailyShowReminders) {
                inputs.commitments
                    .filter { !it.done && it.dueAtEpochMs in (nowEpochMs - dayMs)..(nowEpochMs + dayMs) }
                    .sortedBy { it.dueAtEpochMs }
                    .map { it.text }
            } else {
                emptyList()
            },
            projects = if (settings.dailyShowProjects) {
                IntelligenceStore.projects.value
                    .sortedByDescending { it.lastTouchedAtEpochMs }
                    .take(3)
                    .map { it.name }
            } else {
                emptyList()
            },
            incompleteTasks = if (settings.dailyShowIncomplete) {
                inputs.incompleteTasks
                    .filter { nowEpochMs - it.atEpochMs <= 7 * dayMs }
                    .take(3)
                    .map { it.task }
            } else {
                emptyList()
            },
            suggestedActions = if (settings.dailyShowSuggested) {
                suggestions(context, nowEpochMs).take(3)
            } else {
                emptyList()
            },
        )
    }

    fun insights(context: Context): Insights {
        IntelligenceStore.hydrate(context)
        val feedback = IntelligenceStore.feedback.value
        val runs = IntelligenceStore.runs.value
        return Insights(
            accepted = feedback.count { it.kind == FeedbackKind.ACCEPTED.name },
            dismissed = feedback.count { it.kind == FeedbackKind.DISMISSED.name },
            neverSuggested = feedback.count { it.kind == FeedbackKind.NEVER.name },
            routinesRun = runs.size,
            routineSuccessRate = if (runs.isEmpty()) {
                null
            } else {
                runs.count { it.outcome == "completed" }.toDouble() / runs.size
            },
            outcomesRecorded = IntelligenceStore.outcomes.value.size,
        )
    }

    // ── Feedback + approved execution ─────────────────────────────────────

    fun applyFeedback(
        context: Context,
        suggestion: PredictiveSuggestion,
        kind: FeedbackKind,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        IntelligenceStore.recordFeedback(
            context,
            SuggestionFeedback(
                suggestionId = suggestion.id,
                category = suggestion.category.name,
                kind = kind.name,
                atEpochMs = nowEpochMs,
                snoozeUntilEpochMs = if (kind == FeedbackKind.REMIND_LATER) {
                    nowEpochMs + 3L * 60 * 60 * 1000
                } else {
                    0L
                },
            ),
        )
        invalidateCache()
    }

    /**
     * Execute a suggestion the user accepted (approval stage passed).
     * Deterministic commands go through the existing executor first;
     * anything it cannot claim is handed to [onRunWithAgent] as a chat
     * seed so the model lane handles it with full verification.
     *
     * @return a short honest report line for the UI.
     */
    suspend fun accept(
        context: Context,
        suggestion: PredictiveSuggestion,
        onRunWithAgent: (String) -> Unit,
    ): String {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        applyFeedback(app, suggestion, FeedbackKind.ACCEPTED, now)
        val report = when (suggestion.action) {
            SuggestionAction.ACKNOWLEDGE -> "Done — cleared."
            SuggestionAction.CREATE_REMINDER -> {
                val text = suggestion.command ?: suggestion.title
                val due = if (suggestion.dueAtEpochMs > now) {
                    suggestion.dueAtEpochMs
                } else {
                    now + 60L * 60 * 1000
                }
                memoryService(app).remind(text, due)
                "Reminder set: $text"
            }
            SuggestionAction.RUN_ROUTINE -> {
                val routine = IntelligenceStore.routines.value
                    .firstOrNull { it.id == suggestion.sourceRef }
                if (routine == null) {
                    "That routine no longer exists."
                } else {
                    RoutineRunner.runNow(app, routine)
                }
            }
            SuggestionAction.CONTINUE_PROJECT -> {
                val project = IntelligenceStore.projects.value
                    .firstOrNull { it.id == suggestion.sourceRef }
                if (project == null) {
                    "That project no longer exists."
                } else {
                    IntelligenceStore.touchProject(app, project.id, now)
                    onRunWithAgent(
                        "Mera project \"${project.name}\" continue karo. " +
                            "Context: ${project.summary}",
                    )
                    "Continuing \"${project.name}\" with Iris."
                }
            }
            SuggestionAction.RUN_COMMAND -> {
                val command = suggestion.command ?: suggestion.title
                val reply = NaturalCommandExecutor.tryHandle(app, command)
                if (reply != null) {
                    reply
                } else {
                    onRunWithAgent(command)
                    "Started with Iris: $command"
                }
            }
        }
        IntelligenceStore.recordOutcome(
            app,
            TaskOutcomeRecord(
                id = "",
                task = suggestion.title,
                outcome = report,
                success = PredictiveWorkflow.verified(report),
                atEpochMs = System.currentTimeMillis(),
            ),
        )
        invalidateCache()
        return report
    }

    // ── Proactive notification (own suggestions only, policy-gated) ───────

    /**
     * Post at most one proactive notification, only when every policy gate
     * passes. Returns true when one was posted. Never repeats the same
     * suggestion back-to-back.
     */
    fun maybeNotifyProactive(
        context: Context,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val app = context.applicationContext
        IntelligenceStore.hydrate(app)
        val settings = IntelligenceStore.settings.value
        val (notifiedToday, lastNotifiedAt) = IntelligenceStore.notificationBudget(app, nowEpochMs)
        if (!ProactivePolicy.canNotify(settings, nowEpochMs, notifiedToday, lastNotifiedAt)) {
            return false
        }
        val suggestion = suggestions(app, nowEpochMs)
            .firstOrNull { it.id != IntelligenceStore.lastNotifiedSuggestionId(app) }
            ?: return false
        if (!postNotification(app, suggestion)) return false
        IntelligenceStore.noteNotified(app, suggestion.id, nowEpochMs)
        return true
    }

    private fun postNotification(context: Context, suggestion: PredictiveSuggestion): Boolean {
        // Settings → Notifications OFF means no suggestion alerts.
        if (!com.aura.aura_ui.data.preferences.ThemeManager.notificationsEnabled(context)) return false
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                ?.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Iris suggestions",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = "Occasional suggestions from your own reminders and tasks"
                    },
                )
        }
        val open = PendingIntent.getActivity(
            context,
            suggestion.id.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(suggestion.title)
            .setContentText(suggestion.why)
            .setStyle(NotificationCompat.BigTextStyle().bigText(suggestion.why))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        return runCatching { nm.notify(suggestion.id.hashCode(), notification) }.isSuccess
    }

    private const val CHANNEL_ID = "aura_intelligence"
}
