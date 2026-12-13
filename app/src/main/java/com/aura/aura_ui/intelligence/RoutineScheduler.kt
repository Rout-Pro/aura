package com.aura.aura_ui.intelligence

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.aura.aura_ui.MainActivity
import com.aura.aura_ui.R
import com.aura.aura_ui.agent.commands.NaturalCommandExecutor
import com.aura.aura_ui.agent.memory.memoryService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * Smart Routines scheduling + execution, mirroring the existing reminder
 * pattern (AlarmManager, exact when permitted, inexact allow-while-idle
 * otherwise, re-armed after boot). Android restrictions are respected:
 * a locked phone cannot be driven, so action steps wait and the user gets
 * one honest notification instead of a fake "done".
 */
object RoutineScheduler {
    private const val TAG = "RoutineScheduler"
    const val EXTRA_ID = "routine_id"

    /** Next epoch ms for [routine]'s wall-clock time strictly after [nowEpochMs]. */
    fun nextTriggerAt(routine: SmartRoutine, nowEpochMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (!routine.scheduled) return null
        val now = Instant.ofEpochMilli(nowEpochMs).atZone(zone)
        var next = now.toLocalDate().atTime(routine.hour, routine.minute).atZone(zone)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return next.toInstant().toEpochMilli()
    }

    fun schedule(context: Context, routine: SmartRoutine) {
        if (!routine.enabled || !routine.scheduled) {
            cancel(context, routine.id)
            return
        }
        val at = nextTriggerAt(routine, System.currentTimeMillis()) ?: return
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = pendingIntent(context, routine.id)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        runCatching {
            if (exact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        }.onFailure { Log.w(TAG, "could not arm routine ${routine.id}: ${it.message}") }
    }

    fun cancel(context: Context, routineId: String) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { am.cancel(pendingIntent(context, routineId)) }
    }

    /** Alarms do not survive a reboot; BootReceiver calls this. */
    fun rescheduleAll(context: Context) {
        runCatching {
            IntelligenceStore.hydrate(context)
            IntelligenceStore.routines.value.forEach { schedule(context, it) }
        }.onFailure { Log.w(TAG, "re-arm after boot failed: ${it.message}") }
    }

    private fun pendingIntent(context: Context, routineId: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            routineId.hashCode(),
            Intent(context, RoutineReceiver::class.java).putExtra(EXTRA_ID, routineId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/** Fires a scheduled routine, records history, re-arms daily routines. */
class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(RoutineScheduler.EXTRA_ID) ?: return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                IntelligenceStore.hydrate(app)
                val routine = IntelligenceStore.routines.value.firstOrNull { it.id == id }
                if (routine != null && routine.enabled) {
                    RoutineRunner.runNow(app, routine)
                    if (routine.repeatDaily) {
                        RoutineScheduler.schedule(app, routine)
                    } else {
                        val done = routine.copy(enabled = false)
                        IntelligenceStore.saveRoutine(app, done)
                        RoutineScheduler.cancel(app, routine.id)
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "routine $id failed: ${t.message}")
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "RoutineReceiver"
    }
}

object RoutineRunner {

    /**
     * Run [routine] now and record the honest outcome. Consequential steps
     * are never fired unattended; briefing steps read AURA's own reminders;
     * other steps go through the existing deterministic command executor,
     * and anything it cannot claim is reported as needing an AURA session
     * rather than silently dropped or faked.
     *
     * @param stopOnFailure interactive (voice/UI macro) runs stop at the
     * first failed step and report exactly where; scheduled unattended
     * runs keep going and report a partial outcome instead.
     * @return a short report line.
     */
    suspend fun runNow(
        context: Context,
        routine: SmartRoutine,
        stopOnFailure: Boolean = false,
    ): String {
        val app = context.applicationContext
        IntelligenceStore.hydrate(app)
        val startedAt = System.currentTimeMillis()
        val keyguard = app.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val locked = keyguard?.isKeyguardLocked == true

        val notes = mutableListOf<String>()
        var completed = 0
        var skipped = 0
        var stoppedAtStep = -1
        for ((index, step) in routine.steps.withIndex()) {
            val skippedBefore = skipped
            when {
                step.consequential -> {
                    skipped++
                    notes += "\"${step.text}\" needs your confirmation — not sent."
                }
                step.stepKind == RoutineStepKind.BRIEFING -> {
                    val pending = runCatching {
                        memoryService(app).pendingCommitments()
                            .sortedBy { it.dueAtEpochMs }
                            .take(3)
                    }.getOrDefault(emptyList())
                    completed++
                    notes += if (pending.isEmpty()) {
                        "No pending reminders."
                    } else {
                        "Reminders: " + pending.joinToString("; ") { it.text }
                    }
                }
                locked -> {
                    skipped++
                    notes += "\"${step.text}\" is waiting — phone is locked."
                }
                else -> {
                    val command = commandFor(step)
                    val reply = runCatching {
                        NaturalCommandExecutor.tryHandle(app, command)
                    }.getOrNull()
                    if (reply != null && PredictiveWorkflow.verified(reply)) {
                        completed++
                        notes += reply
                    } else if (reply != null) {
                        skipped++
                        notes += reply
                    } else {
                        skipped++
                        notes += "\"${step.text}\" needs an Iris session to run."
                    }
                }
            }
            // Interactive macro run: first failure stops the chain, and the
            // report names the step and what did not run after it.
            if (stopOnFailure && skipped > skippedBefore) {
                stoppedAtStep = index
                val remaining = routine.steps.size - index - 1
                if (remaining > 0) {
                    notes += "Ruk gayi step ${index + 1} par — baaki $remaining " +
                        "step nahi chalaye."
                } else {
                    notes += "Aakhri step ${index + 1} par ruk gayi."
                }
                break
            }
        }

        val outcome = when {
            routine.steps.isEmpty() -> "skipped"
            skipped == 0 -> "completed"
            completed == 0 -> "skipped"
            else -> "partial"
        }
        val detail = notes.joinToString(" ")
        IntelligenceStore.recordRun(
            app,
            RoutineRun(
                id = java.util.UUID.randomUUID().toString(),
                routineId = routine.id,
                routineName = routine.name,
                startedAtEpochMs = startedAt,
                finishedAtEpochMs = System.currentTimeMillis(),
                outcome = outcome,
                detail = detail,
            ),
        )
        IntelligenceCoordinator.invalidateCache()
        if (locked || skipped > 0) {
            notifyRoutine(app, routine, detail)
        }
        return "Routine \"${routine.name}\": $outcome. $detail"
    }

    /** Map a step onto a command the existing executor understands. */
    private fun commandFor(step: RoutineStep): String = when (step.stepKind) {
        // No weather provider is connected; an honest web search is the
        // real result, never an invented forecast.
        RoutineStepKind.WEATHER -> "weather search karo"
        RoutineStepKind.MUSIC ->
            if ("spotify" in step.text.lowercase()) "Spotify kholo" else step.text
        else -> step.text
    }

    @SuppressLint("MissingPermission") // checked: areNotificationsEnabled()
    private fun notifyRoutine(context: Context, routine: SmartRoutine, detail: String) {
        if (!com.aura.aura_ui.data.preferences.ThemeManager.notificationsEnabled(context)) return
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                ?.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "Routines", NotificationManager.IMPORTANCE_DEFAULT),
                )
        }
        val open = PendingIntent.getActivity(
            context,
            routine.id.hashCode(),
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Routine: ${routine.name}")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        runCatching { nm.notify(routine.id.hashCode(), notification) }
    }

    private const val CHANNEL_ID = "aura_routines"
}
