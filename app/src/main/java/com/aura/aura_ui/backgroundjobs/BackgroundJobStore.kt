package com.aura.aura_ui.backgroundjobs

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// ============================================================================
// Background job store: the user's jobs + their checkpoints, persisted as
// JSON in SharedPreferences (no schema migration, survives restarts). The
// checkpoint fields (stage, started/finished, report) are written by the
// worker as it runs, so the list always shows what really happened —
// including a run Android cut off halfway.
// ============================================================================

object BackgroundJobStore {
    private const val PREFS = "aura_background_jobs"
    private const val KEY_JOBS = "jobs_json"

    private val _jobs = MutableStateFlow<List<BackgroundJob>>(emptyList())
    val jobs: StateFlow<List<BackgroundJob>> = _jobs.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val raw = prefs(context).getString(KEY_JOBS, null)
        _jobs.value = raw?.let { decodeJobs(it) } ?: emptyList()
        hydrated = true
    }

    fun all(context: Context): List<BackgroundJob> {
        hydrate(context)
        return _jobs.value
    }

    fun byId(context: Context, id: String): BackgroundJob? =
        all(context).firstOrNull { it.id == id }

    /** Create a job. Only ever called from the user's explicit "Create" tap. */
    @Synchronized
    fun create(
        context: Context,
        title: String,
        query: String,
        schedule: JobSchedule,
        constraints: JobConstraintsSpec,
        nowMillis: Long = System.currentTimeMillis(),
    ): BackgroundJob {
        hydrate(context)
        val job = BackgroundJob(
            id = UUID.randomUUID().toString(),
            title = title.trim(),
            query = query.trim(),
            schedule = schedule,
            constraints = constraints,
            enabled = true,
            createdAtMillis = nowMillis,
        )
        persist(context, _jobs.value + job)
        return job
    }

    @Synchronized
    fun update(context: Context, job: BackgroundJob) {
        hydrate(context)
        persist(context, _jobs.value.map { if (it.id == job.id) job else it })
    }

    @Synchronized
    fun remove(context: Context, id: String) {
        hydrate(context)
        persist(context, _jobs.value.filterNot { it.id == id })
    }

    /**
     * Worker checkpoint: stage transitions are persisted immediately, so a
     * killed run leaves a truthful RUNNING record behind (shown as
     * interrupted), and a finished run keeps its report for later reading.
     */
    @Synchronized
    fun checkpoint(
        context: Context,
        id: String,
        stage: JobRunStage,
        nowMillis: Long = System.currentTimeMillis(),
        report: String? = null,
        error: String? = null,
    ) {
        hydrate(context)
        val current = _jobs.value.firstOrNull { it.id == id } ?: return
        val updated = when (stage) {
            JobRunStage.RUNNING -> current.copy(
                stage = stage,
                lastStartedAtMillis = nowMillis,
                lastError = null,
            )
            JobRunStage.DONE -> current.copy(
                stage = stage,
                lastFinishedAtMillis = nowMillis,
                lastReport = report ?: current.lastReport,
                lastError = null,
                runCount = current.runCount + 1,
            )
            JobRunStage.FAILED -> current.copy(
                stage = stage,
                lastFinishedAtMillis = nowMillis,
                lastError = error,
                runCount = current.runCount + 1,
            )
            JobRunStage.NEVER_RUN -> current
        }
        persist(context, _jobs.value.map { if (it.id == id) updated else it })
    }

    private fun persist(context: Context, jobs: List<BackgroundJob>) {
        _jobs.value = jobs
        prefs(context).edit().putString(KEY_JOBS, encodeJobs(jobs)).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ── JSON (internal so tests can round-trip it) ───────────────────────────

    internal fun encodeJobs(jobs: List<BackgroundJob>): String {
        val array = JSONArray()
        jobs.forEach { job ->
            array.put(
                JSONObject()
                    .put("id", job.id)
                    .put("title", job.title)
                    .put("query", job.query)
                    .put("kind", job.schedule.kind.name)
                    .put("hour", job.schedule.hour)
                    .put("minute", job.schedule.minute)
                    .put("intervalHours", job.schedule.intervalHours)
                    .put("charging", job.constraints.requiresCharging)
                    .put("unmetered", job.constraints.requiresUnmeteredNetwork)
                    .put("batteryNotLow", job.constraints.batteryNotLow)
                    .put("enabled", job.enabled)
                    .put("createdAt", job.createdAtMillis)
                    .put("lastStartedAt", job.lastStartedAtMillis)
                    .put("lastFinishedAt", job.lastFinishedAtMillis)
                    .put("stage", job.stage.name)
                    .put("lastReport", job.lastReport ?: JSONObject.NULL)
                    .put("lastError", job.lastError ?: JSONObject.NULL)
                    .put("runCount", job.runCount),
            )
        }
        return array.toString()
    }

    internal fun decodeJobs(raw: String): List<BackgroundJob> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                add(
                    BackgroundJob(
                        id = o.getString("id"),
                        title = o.getString("title"),
                        query = o.getString("query"),
                        schedule = JobSchedule(
                            kind = runCatching {
                                JobScheduleKind.valueOf(o.optString("kind"))
                            }.getOrDefault(JobScheduleKind.DAILY),
                            hour = o.optInt("hour", 7),
                            minute = o.optInt("minute", 0),
                            intervalHours = o.optInt("intervalHours", 6),
                        ),
                        constraints = JobConstraintsSpec(
                            requiresCharging = o.optBoolean("charging", false),
                            requiresUnmeteredNetwork = o.optBoolean("unmetered", false),
                            batteryNotLow = o.optBoolean("batteryNotLow", true),
                        ),
                        enabled = o.optBoolean("enabled", true),
                        createdAtMillis = o.optLong("createdAt", 0L),
                        lastStartedAtMillis = o.optLong("lastStartedAt", 0L),
                        lastFinishedAtMillis = o.optLong("lastFinishedAt", 0L),
                        stage = runCatching {
                            JobRunStage.valueOf(o.optString("stage"))
                        }.getOrDefault(JobRunStage.NEVER_RUN),
                        lastReport = o.optString("lastReport").takeIf {
                            it.isNotEmpty() && it != "null"
                        },
                        lastError = o.optString("lastError").takeIf {
                            it.isNotEmpty() && it != "null"
                        },
                        runCount = o.optInt("runCount", 0),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())
}
