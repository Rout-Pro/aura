package com.aura.aura_ui.backgroundjobs

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

// ============================================================================
// WorkManager wiring for background jobs. One unique periodic request per
// job, so pausing/deleting a job really cancels its work and editing it
// updates the same request instead of stacking duplicates. Conditions the
// user picked (charging, Wi-Fi, battery-not-low) become real WorkManager
// constraints — Android, not a polling loop, decides when it is safe to run.
// ============================================================================

object BackgroundJobScheduler {

    const val KEY_JOB_ID = "job_id"

    /** Schedule (or re-schedule) one job; a disabled job is cancelled. */
    fun syncJob(context: Context, job: BackgroundJob) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        val uniqueName = BackgroundJobLogic.uniqueWorkName(job.id)
        if (!job.enabled) {
            workManager.cancelUniqueWork(uniqueName)
            workManager.cancelUniqueWork(BackgroundJobLogic.runNowWorkName(job.id))
            return
        }
        val request = PeriodicWorkRequestBuilder<BackgroundResearchWorker>(
            BackgroundJobLogic.repeatIntervalMillis(job.schedule),
            TimeUnit.MILLISECONDS,
        )
            .setInitialDelay(
                BackgroundJobLogic.initialDelayMillis(
                    job.schedule, System.currentTimeMillis(),
                ),
                TimeUnit.MILLISECONDS,
            )
            .setConstraints(constraintsFor(job.constraints))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(workDataOf(KEY_JOB_ID to job.id))
            .addTag("iris_background_job")
            .build()
        // UPDATE: editing time/conditions replaces the spec of the same
        // unique work instead of leaving the old schedule running beside it.
        workManager.enqueueUniquePeriodicWork(
            uniqueName,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    /** Cancel a job's work completely — the easy, total off-switch. */
    fun cancelJob(context: Context, jobId: String) {
        val workManager = WorkManager.getInstance(context.applicationContext)
        workManager.cancelUniqueWork(BackgroundJobLogic.uniqueWorkName(jobId))
        workManager.cancelUniqueWork(BackgroundJobLogic.runNowWorkName(jobId))
    }

    /**
     * "Run now" — one immediate run at the user's tap. Network is still
     * required (it is research), but charging/Wi-Fi conditions are the
     * schedule's business, not a manual run's.
     */
    fun runNow(context: Context, job: BackgroundJob) {
        val request = OneTimeWorkRequestBuilder<BackgroundResearchWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
            .setInputData(workDataOf(KEY_JOB_ID to job.id))
            .addTag("iris_background_job")
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            BackgroundJobLogic.runNowWorkName(job.id),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    /**
     * Reconcile WorkManager with the store. Safe to call on app start / boot:
     * enabled jobs are (re)scheduled, disabled ones cancelled. Daily jobs
     * keep their clock anchor because the initial delay is recomputed to the
     * same next occurrence.
     */
    fun syncAll(context: Context) {
        BackgroundJobStore.all(context).forEach { syncJob(context, it) }
    }

    internal fun constraintsFor(spec: JobConstraintsSpec): Constraints =
        Constraints.Builder()
            // Research needs the network; Wi-Fi-only is the user's stricter pick.
            .setRequiredNetworkType(
                if (spec.requiresUnmeteredNetwork) {
                    NetworkType.UNMETERED
                } else {
                    NetworkType.CONNECTED
                },
            )
            .setRequiresCharging(spec.requiresCharging)
            .setRequiresBatteryNotLow(spec.batteryNotLow)
            .build()
}
