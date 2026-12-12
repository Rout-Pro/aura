package com.aura.aura_ui.intelligence

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * Battery-conscious proactive check: a few times a day WorkManager wakes
 * this, the policy gates decide, and at most one suggestion notification
 * goes out. Scheduled only while the master switch is ON; turning it off
 * cancels the work entirely. No continuous model, no polling loop.
 */
class IntelligenceWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        runCatching {
            val context = applicationContext
            IntelligenceStore.hydrate(context)
            val settings = IntelligenceStore.settings.value
            // Low-risk auto-run: only when the user explicitly opted in
            // (master + low-risk toggle). Everything else waits for a tap.
            val inQuiet = ProactivePolicy.inQuietHours(
                ProactivePolicy.minuteOfDay(System.currentTimeMillis()),
                settings.quietStartMinute,
                settings.quietEndMinute,
            )
            val auto = if (settings.masterEnabled && settings.lowRiskAutoEnabled && !inQuiet) {
                IntelligenceCoordinator.suggestions(context)
                    .firstOrNull { PredictiveWorkflow.planFor(it, settings).autoAllowed }
            } else {
                null
            }
            if (auto != null) {
                IntelligenceCoordinator.accept(context, auto) { /* no chat seed for auto */ }
            } else {
                IntelligenceCoordinator.maybeNotifyProactive(context)
            }
        }
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "aura_intelligence_proactive"

        /** Keep the periodic check in sync with the master switch. */
        fun sync(context: Context) {
            IntelligenceStore.hydrate(context)
            val workManager = WorkManager.getInstance(context.applicationContext)
            if (IntelligenceStore.settings.value.masterEnabled) {
                val request = PeriodicWorkRequestBuilder<IntelligenceWorker>(
                    repeatInterval = 4,
                    repeatIntervalTimeUnit = TimeUnit.HOURS,
                ).build()
                workManager.enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            } else {
                workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            }
        }
    }
}
