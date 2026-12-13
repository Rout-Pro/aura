package com.aura.aura_ui.backgroundjobs

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

// ============================================================================
// BACKGROUND JOBS (Iris v19, Team K) — "roz subah ye research karke rakho".
// A job exists ONLY because the user created it; nothing runs 24/7 by
// default. Each job is a WorkManager periodic request with honest battery
// conditions (charging / Wi-Fi / battery-not-low), a checkpointed status so
// an interrupted run is shown as interrupted — never as done — and a report
// the user can read. Pure Kotlin here; scheduling lives in the scheduler.
// ============================================================================

enum class JobScheduleKind { DAILY, INTERVAL }

/**
 * When a job runs. DAILY = every day around [hour]:[minute] (Android may
 * shift it a little for battery — the UI says so). INTERVAL = every
 * [intervalHours] hours (minimum 1; WorkManager's own floor is 15 minutes,
 * and hourly-or-slower is the battery-honest offer).
 */
data class JobSchedule(
    val kind: JobScheduleKind,
    val hour: Int = 7,
    val minute: Int = 0,
    val intervalHours: Int = 6,
) {
    fun summary(): String = when (kind) {
        JobScheduleKind.DAILY ->
            "Every day around %02d:%02d".format(hour, minute)
        JobScheduleKind.INTERVAL ->
            if (intervalHours == 1) "Every hour" else "Every $intervalHours hours"
    }
}

/** Battery/network conditions the user chose for a job. */
data class JobConstraintsSpec(
    val requiresCharging: Boolean = false,
    /** Wi-Fi / unmetered only. */
    val requiresUnmeteredNetwork: Boolean = false,
    /** Always on by default: never drain a low battery for background work. */
    val batteryNotLow: Boolean = true,
) {
    fun summary(): String = buildList {
        if (requiresCharging) add("only while charging")
        if (requiresUnmeteredNetwork) add("Wi-Fi only")
        if (batteryNotLow) add("pauses on low battery")
        if (isEmpty()) add("runs when Android allows")
    }.joinToString(" · ")
}

enum class JobRunStage { NEVER_RUN, RUNNING, DONE, FAILED }

data class BackgroundJob(
    val id: String,
    val title: String,
    /** What to research each run, in the user's words. */
    val query: String,
    val schedule: JobSchedule,
    val constraints: JobConstraintsSpec,
    val enabled: Boolean = true,
    val createdAtMillis: Long,
    val lastStartedAtMillis: Long = 0L,
    val lastFinishedAtMillis: Long = 0L,
    val stage: JobRunStage = JobRunStage.NEVER_RUN,
    /** The last finished report (research result), kept for reading later. */
    val lastReport: String? = null,
    val lastError: String? = null,
    val runCount: Int = 0,
)

/** What the UI shows — derived from the checkpoint, never invented. */
enum class JobDisplayStatus {
    DISABLED, WAITING_FIRST_RUN, RUNNING, INTERRUPTED, DONE, FAILED,
}

object BackgroundJobLogic {

    /** A RUNNING checkpoint older than this means the run was cut off. */
    const val INTERRUPTED_AFTER_MILLIS = 45L * 60 * 1000

    fun uniqueWorkName(jobId: String): String = "iris_bg_job_$jobId"
    fun runNowWorkName(jobId: String): String = "iris_bg_job_now_$jobId"

    /** Null when the job is fit to create; otherwise the reason, for the UI. */
    fun validationError(title: String, query: String, schedule: JobSchedule): String? = when {
        title.isBlank() -> "Give the job a short title."
        query.isBlank() -> "Write what Iris should research each time."
        schedule.kind == JobScheduleKind.DAILY &&
            (schedule.hour !in 0..23 || schedule.minute !in 0..59) ->
            "Pick a valid time of day."
        schedule.kind == JobScheduleKind.INTERVAL && schedule.intervalHours !in 1..168 ->
            "Interval must be between 1 hour and 7 days."
        else -> null
    }

    /**
     * Next daily occurrence strictly after [nowMillis]. If today's time has
     * passed (or is this very minute), it is tomorrow's — a job created at
     * 07:00 for 07:00 first runs tomorrow, it does not fire instantly.
     */
    fun nextDailyRunMillis(
        hour: Int,
        minute: Int,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        var candidate: ZonedDateTime = now.toLocalDate().atTime(hour, minute).atZone(zone)
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
        return candidate.toInstant().toEpochMilli()
    }

    /**
     * Delay before the first run. DAILY waits until the next chosen time;
     * INTERVAL jobs first run after one interval, so creating a job never
     * surprises the user with immediate background work.
     */
    fun initialDelayMillis(
        schedule: JobSchedule,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long = when (schedule.kind) {
        JobScheduleKind.DAILY ->
            (nextDailyRunMillis(schedule.hour, schedule.minute, nowMillis, zone) - nowMillis)
                .coerceAtLeast(0L)
        JobScheduleKind.INTERVAL -> schedule.intervalHours * 60L * 60L * 1000L
    }

    /** Periodic repeat interval for WorkManager, in millis. */
    fun repeatIntervalMillis(schedule: JobSchedule): Long = when (schedule.kind) {
        JobScheduleKind.DAILY -> 24L * 60 * 60 * 1000
        JobScheduleKind.INTERVAL -> schedule.intervalHours * 60L * 60L * 1000
    }

    /**
     * Honest status from the checkpoint. A job left in RUNNING long past any
     * plausible run (phone restarted, Android killed the process) reads as
     * INTERRUPTED — the checkpoint is what makes that visible instead of a
     * fake "done".
     */
    fun displayStatus(job: BackgroundJob, nowMillis: Long): JobDisplayStatus = when {
        !job.enabled -> JobDisplayStatus.DISABLED
        job.stage == JobRunStage.NEVER_RUN -> JobDisplayStatus.WAITING_FIRST_RUN
        job.stage == JobRunStage.RUNNING &&
            nowMillis - job.lastStartedAtMillis > INTERRUPTED_AFTER_MILLIS ->
            JobDisplayStatus.INTERRUPTED
        job.stage == JobRunStage.RUNNING -> JobDisplayStatus.RUNNING
        job.stage == JobRunStage.DONE -> JobDisplayStatus.DONE
        job.stage == JobRunStage.FAILED -> JobDisplayStatus.FAILED
        else -> JobDisplayStatus.WAITING_FIRST_RUN
    }

    fun statusLine(job: BackgroundJob, nowMillis: Long): String =
        when (displayStatus(job, nowMillis)) {
            JobDisplayStatus.DISABLED -> "Paused — will not run until you resume it"
            JobDisplayStatus.WAITING_FIRST_RUN -> "Waiting for its first run"
            JobDisplayStatus.RUNNING -> "Running now…"
            JobDisplayStatus.INTERRUPTED ->
                "Last run was interrupted (phone restart or Android stopped it). " +
                    "It will try again on schedule."
            JobDisplayStatus.DONE -> "Last run finished — report below"
            JobDisplayStatus.FAILED ->
                "Last run failed" + (job.lastError?.let { ": $it" } ?: "")
        }

    /**
     * Estimated next run for display. DAILY is exact by the clock; INTERVAL
     * is last finish + interval (or creation + interval before the first
     * run). Android may still shift either for battery/conditions.
     */
    fun estimatedNextRunMillis(
        job: BackgroundJob,
        nowMillis: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Long? {
        if (!job.enabled) return null
        return when (job.schedule.kind) {
            JobScheduleKind.DAILY ->
                nextDailyRunMillis(job.schedule.hour, job.schedule.minute, nowMillis, zone)
            JobScheduleKind.INTERVAL -> {
                val anchor = when {
                    job.lastFinishedAtMillis > 0 -> job.lastFinishedAtMillis
                    job.lastStartedAtMillis > 0 -> job.lastStartedAtMillis
                    else -> job.createdAtMillis
                }
                anchor + repeatIntervalMillis(job.schedule)
            }
        }
    }
}
