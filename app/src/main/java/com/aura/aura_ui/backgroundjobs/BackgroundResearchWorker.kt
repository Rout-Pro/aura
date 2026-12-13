package com.aura.aura_ui.backgroundjobs

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.aura.aura_ui.MainActivity
import com.aura.aura_ui.agent.research.WebResearch
import com.aura.aura_ui.mcp.bridge.AppBrowserBridge
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// The background research run. Woken by WorkManager only when the user's
// conditions hold (charging / Wi-Fi / battery), it checkpoints RUNNING,
// researches the job's question with the same hidden-browser research the
// agent uses, saves the report, and notifies. If Android kills it halfway,
// the RUNNING checkpoint remains and the job list honestly shows
// "interrupted". No job, no run: a deleted or paused job is a no-op here.
// ============================================================================

class BackgroundResearchWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val jobId = inputData.getString(BackgroundJobScheduler.KEY_JOB_ID)
            ?: return Result.failure()
        BackgroundJobStore.hydrate(context)
        val job = BackgroundJobStore.byId(context, jobId) ?: return Result.success()
        if (!job.enabled) return Result.success()

        BackgroundJobStore.checkpoint(context, jobId, JobRunStage.RUNNING)

        val result = runCatching {
            withTimeoutOrNull(RESEARCH_TIMEOUT_MILLIS) {
                WebResearch(AppBrowserBridge.research(context))
                    .search(job.query, emptyList())
            }
        }.getOrNull()

        val sources = result?.sources.orEmpty()
        if (sources.isEmpty()) {
            val reason = when {
                result == null -> "research timed out or could not start"
                result.blocked -> "the search page was blocked"
                else -> "no readable sources found"
            }
            // A couple of spaced retries (backoff is set by the scheduler);
            // after that, fail honestly and tell the user.
            if (runAttemptCount < MAX_RETRIES) return Result.retry()
            BackgroundJobStore.checkpoint(
                context, jobId, JobRunStage.FAILED, error = reason,
            )
            notify(
                context,
                job,
                title = "Iris job could not finish: ${job.title}",
                body = "Reason: $reason. It will try again on its next schedule.",
            )
            return Result.failure()
        }

        val report = buildReport(job, sources)
        BackgroundJobStore.checkpoint(
            context, jobId, JobRunStage.DONE, report = report,
        )
        notify(
            context,
            job,
            title = "Iris job done: ${job.title}",
            body = sources.first().text.replace(Regex("\\s+"), " ").take(160),
        )
        return Result.success()
    }

    private fun buildReport(
        job: BackgroundJob,
        sources: List<WebResearch.Source>,
    ): String {
        val stamp = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
            .format(Date())
        return buildString {
            append(job.title).append(" — ").append(stamp).append('\n')
            append("Question: ").append(job.query).append("\n\n")
            sources.take(3).forEach { source ->
                append("From ").append(source.where).append(":\n")
                append(source.text.trim().take(MAX_SOURCE_CHARS)).append("\n\n")
            }
            append("Collected in the background by your scheduled job. ")
            append("Sources are quoted as read — ask Iris to dig deeper any time.")
        }
    }

    private fun notify(context: Context, job: BackgroundJob, title: String, body: String) {
        // Respect both the system toggle and the runtime permission; the
        // report is saved either way, so a muted phone loses nothing.
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Iris background jobs",
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "Reports from background jobs you scheduled"
                },
            )
        }
        val open = PendingIntent.getActivity(
            context,
            job.id.hashCode(),
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_BASE_ID + (job.id.hashCode() and 0x3FF), notification)
        }
    }

    companion object {
        private const val CHANNEL_ID = "iris_background_jobs"
        private const val NOTIFICATION_BASE_ID = 9100
        private const val MAX_RETRIES = 2
        private const val RESEARCH_TIMEOUT_MILLIS = 4L * 60 * 1000
        private const val MAX_SOURCE_CHARS = 1500
    }
}
