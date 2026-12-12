package com.aura.aura_ui.presentation.screens.home

import com.aura.aura_ui.presentation.components.liquidGlass

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.agent.memory.memoryService
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.ui.theme.Capsule
import com.aura.aura_ui.ui.theme.CapsuleScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// ============================================================================
// DAILY BRIEFING — a compact Home card with only data the phone can actually
// report right now: the date and time, the battery level, the next pending
// reminder (from the same encrypted memory the reminder alarms use), today's
// screen time (only with the user's usage-access grant), and the quick-notes
// count. Anything unavailable says so plainly instead of showing a guess.
// ============================================================================

private sealed interface ReminderState {
    data object Loading : ReminderState
    data object None : ReminderState
    data object Unavailable : ReminderState
    data class Next(val text: String, val dueAtEpochMs: Long) : ReminderState
}

private sealed interface ScreenTimeState {
    data object Loading : ScreenTimeState
    data object NoAccess : ScreenTimeState
    data class Ready(val totalMs: Long, val topAppLabel: String?, val topAppMs: Long) : ScreenTimeState
}

@Composable
internal fun DailyBriefingCard(
    cs: CapsuleScheme,
    onOpenNotes: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    // Bumped on every resume so returning from system settings (usage access)
    // or from another screen re-reads reminders and screen time.
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                nowMs = System.currentTimeMillis()
                refresh++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(20_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val battery = remember(nowMs) { readBattery(context) }

    var reminder by remember { mutableStateOf<ReminderState>(ReminderState.Loading) }
    LaunchedEffect(refresh) {
        reminder = withContext(Dispatchers.IO) {
            runCatching {
                val next = memoryService(context).pendingCommitments()
                    .minByOrNull { it.dueAtEpochMs }
                if (next == null) ReminderState.None
                else ReminderState.Next(next.text, next.dueAtEpochMs)
            }.getOrDefault(ReminderState.Unavailable)
        }
    }

    var screenTime by remember { mutableStateOf<ScreenTimeState>(ScreenTimeState.Loading) }
    LaunchedEffect(refresh) {
        screenTime = withContext(Dispatchers.IO) { readScreenTime(context) }
    }

    remember(context) { QuickNotesStore.hydrate(context) }
    val notes by QuickNotesStore.notes.collectAsState()

    Surface(
        shape = Capsule.ShapeCard,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = modifier.fillMaxWidth().liquidGlass(Capsule.ShapeCard),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "DAILY BRIEFING",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = cs.sub,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.BatteryFull,
                        contentDescription = null,
                        tint = cs.sub,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = battery,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                        color = cs.ink,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            BriefingRow(
                cs = cs,
                icon = Icons.Outlined.Schedule,
                text = remember(nowMs) {
                    SimpleDateFormat("EEEE, d MMMM · h:mm a", Locale.ENGLISH).format(nowMs)
                },
            )
            BriefingDivider(cs)
            BriefingRow(
                cs = cs,
                icon = Icons.Outlined.Notifications,
                text = when (val state = reminder) {
                    ReminderState.Loading -> "Checking reminders…"
                    ReminderState.None -> "No upcoming reminders"
                    ReminderState.Unavailable -> "Reminders unavailable right now"
                    is ReminderState.Next ->
                        "${state.text} · ${reminderTimeLabel(state.dueAtEpochMs, nowMs)}"
                },
            )
            BriefingDivider(cs)
            when (val state = screenTime) {
                ScreenTimeState.Loading -> BriefingRow(
                    cs = cs,
                    icon = Icons.Outlined.BarChart,
                    text = "Checking screen time…",
                )
                ScreenTimeState.NoAccess -> BriefingRow(
                    cs = cs,
                    icon = Icons.Outlined.BarChart,
                    text = "Screen time needs usage access — tap to allow",
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    },
                )
                is ScreenTimeState.Ready -> BriefingRow(
                    cs = cs,
                    icon = Icons.Outlined.BarChart,
                    text = buildString {
                        append("Screen time today ${formatDuration(state.totalMs)}")
                        if (state.topAppLabel != null && state.topAppMs > 0L) {
                            append(" · Top: ${state.topAppLabel} ${formatDuration(state.topAppMs)}")
                        }
                    },
                )
            }
            BriefingDivider(cs)
            BriefingRow(
                cs = cs,
                icon = Icons.Outlined.EditNote,
                text = when (notes.size) {
                    0 -> "Quick Notes · Tap to add your first note"
                    1 -> "Quick Notes · 1 saved"
                    else -> "Quick Notes · ${notes.size} saved"
                },
                showChevron = true,
                onClick = onOpenNotes,
            )
        }
    }
}

@Composable
private fun BriefingRow(
    cs: CapsuleScheme,
    icon: ImageVector,
    text: String,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val haptic = rememberHapticFeedback()
    val content: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = cs.sub,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = cs.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (showChevron) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = cs.sub,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = {
                haptic(AuraHapticType.LIGHT)
                onClick()
            },
            color = androidx.compose.ui.graphics.Color.Transparent,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().auraPressScale(interaction, pressedScale = 0.99f),
        ) {
            content()
        }
    } else {
        content()
    }
}

@Composable
private fun BriefingDivider(cs: CapsuleScheme) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 26.dp)
            .height(1.dp)
            .background(cs.line),
    )
}

/** Battery level from the sticky battery intent — no permission needed. */
private fun readBattery(context: Context): String {
    val intent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull() ?: return "Battery unavailable"
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return "Battery unavailable"
    val percent = (level * 100 / scale).coerceIn(0, 100)
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
    val suffix = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> " · Charging"
        BatteryManager.BATTERY_STATUS_FULL -> " · Full"
        else -> ""
    }
    return "$percent%$suffix"
}

/**
 * Today's foreground time per app. Requires the usage-access grant
 * (PACKAGE_USAGE_STATS + the system toggle); without it Android returns an
 * empty list, so the grant is checked first and reported honestly.
 */
private fun readScreenTime(context: Context): ScreenTimeState {
    if (!hasUsageAccess(context)) return ScreenTimeState.NoAccess
    return runCatching {
        val manager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return ScreenTimeState.NoAccess
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val stats = manager.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            startOfDay,
            System.currentTimeMillis(),
        ).orEmpty()
        // The daily bucket can carry several entries per package; sum them.
        val byPackage = stats
            .filter { it.totalTimeInForeground > 0L && it.packageName != context.packageName }
            .groupBy { it.packageName }
            .mapValues { (_, entries) -> entries.sumOf { it.totalTimeInForeground } }
        val top = byPackage.maxByOrNull { it.value }
        ScreenTimeState.Ready(
            totalMs = byPackage.values.sum(),
            topAppLabel = top?.let { appLabel(context, it.key) },
            topAppMs = top?.value ?: 0L,
        )
    }.getOrDefault(ScreenTimeState.NoAccess)
}

private fun hasUsageAccess(context: Context): Boolean = runCatching {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        ?: return false
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
    }
    mode == AppOpsManager.MODE_ALLOWED
}.getOrDefault(false)

private fun appLabel(context: Context, packageName: String): String? = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
}.getOrNull()

internal fun formatDuration(ms: Long): String {
    val totalMinutes = (ms / 60_000L).coerceAtLeast(0L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L && minutes > 0L -> "${hours}h ${minutes}m"
        hours > 0L -> "${hours}h"
        else -> "${minutes}m"
    }
}

internal fun reminderTimeLabel(dueAtEpochMs: Long, nowEpochMs: Long): String {
    val clock = SimpleDateFormat("h:mm a", Locale.ENGLISH).format(dueAtEpochMs)
    return when {
        dueAtEpochMs <= nowEpochMs -> "overdue, was due $clock"
        sameDay(dueAtEpochMs, nowEpochMs) -> "today $clock"
        sameDay(dueAtEpochMs, nowEpochMs + DAY_MS) -> "tomorrow $clock"
        else -> SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(dueAtEpochMs)
    }
}

private const val DAY_MS = 24 * 60 * 60_000L

private fun sameDay(a: Long, b: Long): Boolean {
    val ca = Calendar.getInstance().apply { timeInMillis = a }
    val cb = Calendar.getInstance().apply { timeInMillis = b }
    return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
        ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
}
