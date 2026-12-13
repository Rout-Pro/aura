package com.aura.aura_ui.intelligence

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.serializer
import java.util.UUID

/**
 * Persistence for the intelligence layer, following the existing store
 * patterns ([com.aura.aura_ui.data.preferences.RecentCommandsStore]):
 * process-global [StateFlow]s hydrated once, plain prefs for settings
 * switches, and the encrypted JSON store (fail-closed, same as memory)
 * for user-derived lists — feedback, routines, runs, projects, outcomes.
 * Nothing here leaves the phone.
 */
object IntelligenceStore {
    private const val PREFS_NAME = "aura_intelligence"
    private const val DATA_STORE = "aura_intelligence_data"

    private const val KEY_FEEDBACK = "feedback"
    private const val KEY_ROUTINES = "routines"
    private const val KEY_RUNS = "routine_runs"
    private const val KEY_PROJECTS = "projects"
    private const val KEY_OUTCOMES = "outcomes"

    private const val MAX_FEEDBACK = 300
    private const val MAX_RUNS = 50
    private const val MAX_OUTCOMES = 100

    private val _settings = MutableStateFlow(ProactiveSettings())
    val settings: StateFlow<ProactiveSettings> = _settings.asStateFlow()

    private val _feedback = MutableStateFlow<List<SuggestionFeedback>>(emptyList())
    val feedback: StateFlow<List<SuggestionFeedback>> = _feedback.asStateFlow()

    private val _routines = MutableStateFlow<List<SmartRoutine>>(emptyList())
    val routines: StateFlow<List<SmartRoutine>> = _routines.asStateFlow()

    private val _runs = MutableStateFlow<List<RoutineRun>>(emptyList())
    val runs: StateFlow<List<RoutineRun>> = _runs.asStateFlow()

    private val _projects = MutableStateFlow<List<ProjectMemory>>(emptyList())
    val projects: StateFlow<List<ProjectMemory>> = _projects.asStateFlow()

    private val _outcomes = MutableStateFlow<List<TaskOutcomeRecord>>(emptyList())
    val outcomes: StateFlow<List<TaskOutcomeRecord>> = _outcomes.asStateFlow()

    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val app = context.applicationContext
        _settings.value = readSettings(app)
        val store = dataStore(app)
        _feedback.value = store.read(KEY_FEEDBACK, serializer<SuggestionFeedback>())
        _routines.value = store.read(KEY_ROUTINES, serializer<SmartRoutine>())
        _runs.value = store.read(KEY_RUNS, serializer<RoutineRun>())
        _projects.value = store.read(KEY_PROJECTS, serializer<ProjectMemory>())
        _outcomes.value = store.read(KEY_OUTCOMES, serializer<TaskOutcomeRecord>())
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(context.applicationContext, DATA_STORE, failClosedWhenUnencrypted = true)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ── Settings ──────────────────────────────────────────────────────────

    private fun readSettings(context: Context): ProactiveSettings {
        val p = prefs(context)
        val defaults = ProactiveSettings()
        return ProactiveSettings(
            masterEnabled = p.getBoolean("master", defaults.masterEnabled),
            quietStartMinute = p.getInt("quiet_start", defaults.quietStartMinute),
            quietEndMinute = p.getInt("quiet_end", defaults.quietEndMinute),
            frequency = runCatching {
                ProactiveFrequency.valueOf(p.getString("frequency", null) ?: defaults.frequency.name)
            }.getOrDefault(defaults.frequency),
            remindersEnabled = p.getBoolean("cat_reminders", defaults.remindersEnabled),
            routinesEnabled = p.getBoolean("cat_routines", defaults.routinesEnabled),
            tasksEnabled = p.getBoolean("cat_tasks", defaults.tasksEnabled),
            projectsEnabled = p.getBoolean("cat_projects", defaults.projectsEnabled),
            automationEnabled = p.getBoolean("cat_automation", defaults.automationEnabled),
            dailyEnabled = p.getBoolean("cat_daily", defaults.dailyEnabled),
            projectAwareness = p.getBoolean("aware_project", defaults.projectAwareness),
            calendarAwareness = p.getBoolean("aware_calendar", defaults.calendarAwareness),
            routineAwareness = p.getBoolean("aware_routine", defaults.routineAwareness),
            memoryPermission = p.getBoolean("memory_permission", defaults.memoryPermission),
            dailyShowReminders = p.getBoolean("daily_reminders", defaults.dailyShowReminders),
            dailyShowProjects = p.getBoolean("daily_projects", defaults.dailyShowProjects),
            dailyShowIncomplete = p.getBoolean("daily_incomplete", defaults.dailyShowIncomplete),
            dailyShowSuggested = p.getBoolean("daily_suggested", defaults.dailyShowSuggested),
            lowRiskAutoEnabled = p.getBoolean("low_risk_auto", defaults.lowRiskAutoEnabled),
            adaptiveLearningEnabled = p.getBoolean("adaptive", defaults.adaptiveLearningEnabled),
        )
    }

    @Synchronized
    fun updateSettings(context: Context, transform: (ProactiveSettings) -> ProactiveSettings) {
        hydrate(context)
        val updated = transform(_settings.value)
        _settings.value = updated
        prefs(context).edit()
            .putBoolean("master", updated.masterEnabled)
            .putInt("quiet_start", updated.quietStartMinute)
            .putInt("quiet_end", updated.quietEndMinute)
            .putString("frequency", updated.frequency.name)
            .putBoolean("cat_reminders", updated.remindersEnabled)
            .putBoolean("cat_routines", updated.routinesEnabled)
            .putBoolean("cat_tasks", updated.tasksEnabled)
            .putBoolean("cat_projects", updated.projectsEnabled)
            .putBoolean("cat_automation", updated.automationEnabled)
            .putBoolean("cat_daily", updated.dailyEnabled)
            .putBoolean("aware_project", updated.projectAwareness)
            .putBoolean("aware_calendar", updated.calendarAwareness)
            .putBoolean("aware_routine", updated.routineAwareness)
            .putBoolean("memory_permission", updated.memoryPermission)
            .putBoolean("daily_reminders", updated.dailyShowReminders)
            .putBoolean("daily_projects", updated.dailyShowProjects)
            .putBoolean("daily_incomplete", updated.dailyShowIncomplete)
            .putBoolean("daily_suggested", updated.dailyShowSuggested)
            .putBoolean("low_risk_auto", updated.lowRiskAutoEnabled)
            .putBoolean("adaptive", updated.adaptiveLearningEnabled)
            .apply()
    }

    // ── Feedback ──────────────────────────────────────────────────────────

    @Synchronized
    fun recordFeedback(context: Context, feedback: SuggestionFeedback) {
        hydrate(context)
        val updated = (_feedback.value + feedback).takeLast(MAX_FEEDBACK)
        _feedback.value = updated
        dataStore(context).write(KEY_FEEDBACK, updated, serializer<SuggestionFeedback>())
    }

    @Synchronized
    fun clearFeedback(context: Context) {
        hydrate(context)
        _feedback.value = emptyList()
        dataStore(context).write(KEY_FEEDBACK, emptyList(), serializer<SuggestionFeedback>())
    }

    // ── Routines ──────────────────────────────────────────────────────────

    @Synchronized
    fun saveRoutine(context: Context, routine: SmartRoutine): SmartRoutine {
        hydrate(context)
        val existing = _routines.value.firstOrNull { it.id == routine.id }
        val saved = if (existing == null && routine.id.isBlank()) {
            routine.copy(id = UUID.randomUUID().toString())
        } else {
            routine
        }
        val updated = if (existing != null) {
            _routines.value.map { if (it.id == saved.id) saved else it }
        } else {
            _routines.value + saved
        }
        _routines.value = updated
        dataStore(context).write(KEY_ROUTINES, updated, serializer<SmartRoutine>())
        return saved
    }

    @Synchronized
    fun deleteRoutine(context: Context, routineId: String) {
        hydrate(context)
        val updated = _routines.value.filterNot { it.id == routineId }
        _routines.value = updated
        dataStore(context).write(KEY_ROUTINES, updated, serializer<SmartRoutine>())
    }

    @Synchronized
    fun recordRun(context: Context, run: RoutineRun) {
        hydrate(context)
        val updated = (listOf(run) + _runs.value).take(MAX_RUNS)
        _runs.value = updated
        dataStore(context).write(KEY_RUNS, updated, serializer<RoutineRun>())
    }

    // ── Projects & outcomes ───────────────────────────────────────────────

    @Synchronized
    fun saveProject(context: Context, project: ProjectMemory): ProjectMemory {
        hydrate(context)
        val saved = if (project.id.isBlank()) {
            project.copy(id = UUID.randomUUID().toString())
        } else {
            project
        }
        val updated = if (_projects.value.any { it.id == saved.id }) {
            _projects.value.map { if (it.id == saved.id) saved else it }
        } else {
            _projects.value + saved
        }
        _projects.value = updated
        dataStore(context).write(KEY_PROJECTS, updated, serializer<ProjectMemory>())
        return saved
    }

    @Synchronized
    fun deleteProject(context: Context, projectId: String) {
        hydrate(context)
        val updated = _projects.value.filterNot { it.id == projectId }
        _projects.value = updated
        dataStore(context).write(KEY_PROJECTS, updated, serializer<ProjectMemory>())
    }

    @Synchronized
    fun touchProject(context: Context, projectId: String, nowEpochMs: Long) {
        hydrate(context)
        val project = _projects.value.firstOrNull { it.id == projectId } ?: return
        saveProject(context, project.copy(lastTouchedAtEpochMs = nowEpochMs))
    }

    @Synchronized
    fun recordOutcome(context: Context, outcome: TaskOutcomeRecord) {
        hydrate(context)
        val saved = if (outcome.id.isBlank()) {
            outcome.copy(id = UUID.randomUUID().toString())
        } else {
            outcome
        }
        val updated = (listOf(saved) + _outcomes.value).take(MAX_OUTCOMES)
        _outcomes.value = updated
        dataStore(context).write(KEY_OUTCOMES, updated, serializer<TaskOutcomeRecord>())
    }

    // ── Proactive notification budget ─────────────────────────────────────

    /** (notifiedToday, lastNotifiedAt) for [ProactivePolicy.canNotify]. */
    fun notificationBudget(context: Context, nowEpochMs: Long): Pair<Int, Long> {
        val p = prefs(context)
        val dayKey = nowEpochMs / 86_400_000L
        val storedDay = p.getLong("notify_day", -1L)
        val count = if (storedDay == dayKey) p.getInt("notify_count", 0) else 0
        return count to p.getLong("notify_last_at", 0L)
    }

    fun noteNotified(context: Context, suggestionId: String, nowEpochMs: Long) {
        val (count, _) = notificationBudget(context, nowEpochMs)
        prefs(context).edit()
            .putLong("notify_day", nowEpochMs / 86_400_000L)
            .putInt("notify_count", count + 1)
            .putLong("notify_last_at", nowEpochMs)
            .putString("notify_last_id", suggestionId)
            .apply()
    }

    fun lastNotifiedSuggestionId(context: Context): String? =
        prefs(context).getString("notify_last_id", null)

    // ── Privacy: deletion ─────────────────────────────────────────────────

    /** Clear suggestions feedback + outcomes (adaptive learning data). */
    @Synchronized
    fun clearLearningData(context: Context) {
        hydrate(context)
        _feedback.value = emptyList()
        _outcomes.value = emptyList()
        val store = dataStore(context)
        store.write(KEY_FEEDBACK, emptyList(), serializer<SuggestionFeedback>())
        store.write(KEY_OUTCOMES, emptyList(), serializer<TaskOutcomeRecord>())
    }

    @Synchronized
    fun clearRoutines(context: Context) {
        hydrate(context)
        _routines.value = emptyList()
        _runs.value = emptyList()
        val store = dataStore(context)
        store.write(KEY_ROUTINES, emptyList(), serializer<SmartRoutine>())
        store.write(KEY_RUNS, emptyList(), serializer<RoutineRun>())
    }

    /** Wipe every intelligence record and reset settings to conservative defaults. */
    @Synchronized
    fun clearAll(context: Context) {
        hydrate(context)
        _feedback.value = emptyList()
        _routines.value = emptyList()
        _runs.value = emptyList()
        _projects.value = emptyList()
        _outcomes.value = emptyList()
        _settings.value = ProactiveSettings()
        dataStore(context).clearAll()
        prefs(context).edit().clear().apply()
    }
}
