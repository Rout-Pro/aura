package com.aura.aura_ui.backgroundjobs

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// Background Jobs screen (Iris v19, Team K). The user creates jobs here —
// nothing runs in the background until they do. Every card shows the real
// checkpoint status plus WorkManager's own state, the battery conditions in
// plain words, the last report, and an easy pause/delete. No fake status.
// ============================================================================

@Composable
fun BackgroundJobsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { BackgroundJobStore.hydrate(context) }
    val jobs by BackgroundJobStore.jobs.collectAsState()

    var showForm by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<BackgroundJob?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Background Jobs",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Research Iris does on a schedule you set — for example " +
                            "every morning. Nothing runs until you create a job, " +
                            "and you can pause or delete it any time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onBack != null) TextButton(onClick = onBack) { Text("Back") }
            }
        }

        if (jobs.isEmpty() && !showForm) {
            item {
                JobSectionBox {
                    Text(
                        "No background jobs yet. Iris is not doing any scheduled " +
                            "work in the background.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        items(jobs, key = { it.id }) { job ->
            JobCard(
                job = job,
                onToggleEnabled = { enabled ->
                    val updated = job.copy(enabled = enabled)
                    BackgroundJobStore.update(context, updated)
                    BackgroundJobScheduler.syncJob(context, updated)
                },
                onRunNow = { BackgroundJobScheduler.runNow(context, job) },
                onDelete = { deleteTarget = job },
            )
        }

        item {
            if (showForm) {
                CreateJobForm(
                    onCancel = { showForm = false },
                    onCreate = { title, query, schedule, constraints ->
                        val job = BackgroundJobStore.create(
                            context, title, query, schedule, constraints,
                        )
                        BackgroundJobScheduler.syncJob(context, job)
                        showForm = false
                    },
                )
            } else {
                Button(
                    onClick = { showForm = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("New background job") }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    deleteTarget?.let { job ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete \"${job.title}\"?") },
            text = {
                Text(
                    "The schedule stops immediately and its saved report is " +
                        "removed. This cannot be undone.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    BackgroundJobScheduler.cancelJob(context, job.id)
                    BackgroundJobStore.remove(context, job.id)
                    deleteTarget = null
                }) { Text("Delete job") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun JobCard(
    job: BackgroundJob,
    onToggleEnabled: (Boolean) -> Unit,
    onRunNow: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    // WorkManager's own view of this job — shown alongside the checkpoint so
    // the status is Android's truth, not just ours.
    val workInfos by remember(job.id) {
        WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(BackgroundJobLogic.uniqueWorkName(job.id))
    }.collectAsState(initial = emptyList())
    val workState = workInfos.firstOrNull()?.state
    var reportOpen by remember(job.id) { mutableStateOf(false) }

    JobSectionBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    job.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    job.query,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = job.enabled, onCheckedChange = onToggleEnabled)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "${job.schedule.summary()} · ${job.constraints.summary()}",
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            BackgroundJobLogic.statusLine(job, now) +
                workStateLabel(workState)?.let { " · Android: $it" }.orEmpty(),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (job.lastFinishedAtMillis > 0) {
            Text(
                "Last finished ${formatWhen(job.lastFinishedAtMillis)} · " +
                    "${job.runCount} run(s) so far",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BackgroundJobLogic.estimatedNextRunMillis(job, now)?.let { next ->
            Text(
                "Next run around ${formatWhen(next)} " +
                    "(Android may shift it for battery and your conditions)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onRunNow, modifier = Modifier.weight(1f)) {
                Text("Run now")
            }
            if (job.lastReport != null) {
                OutlinedButton(
                    onClick = { reportOpen = !reportOpen },
                    modifier = Modifier.weight(1f),
                ) { Text(if (reportOpen) "Hide report" else "Read report") }
            }
            OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                Text("Delete")
            }
        }
        if (reportOpen && job.lastReport != null) {
            Spacer(Modifier.height(8.dp))
            Text(job.lastReport, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun workStateLabel(state: WorkInfo.State?): String? = when (state) {
    null -> null
    WorkInfo.State.ENQUEUED -> "scheduled"
    WorkInfo.State.RUNNING -> "running"
    WorkInfo.State.BLOCKED -> "waiting on conditions"
    WorkInfo.State.SUCCEEDED -> "last run succeeded"
    WorkInfo.State.FAILED -> "last run failed"
    WorkInfo.State.CANCELLED -> "cancelled"
}

@Composable
private fun CreateJobForm(
    onCancel: () -> Unit,
    onCreate: (String, String, JobSchedule, JobConstraintsSpec) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var daily by remember { mutableStateOf(true) }
    var hour by remember { mutableStateOf("7") }
    var minute by remember { mutableStateOf("0") }
    var intervalHours by remember { mutableStateOf("6") }
    var chargingOnly by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }

    JobSectionBox {
        Text(
            "New background job",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title (e.g. Morning tech news)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("What should Iris research each time?") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (daily) {
                Button(onClick = {}, modifier = Modifier.weight(1f)) { Text("Every day") }
                OutlinedButton(
                    onClick = { daily = false },
                    modifier = Modifier.weight(1f),
                ) { Text("Every few hours") }
            } else {
                OutlinedButton(
                    onClick = { daily = true },
                    modifier = Modifier.weight(1f),
                ) { Text("Every day") }
                Button(onClick = {}, modifier = Modifier.weight(1f)) {
                    Text("Every few hours")
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (daily) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = hour,
                    onValueChange = { hour = it.filter(Char::isDigit).take(2) },
                    label = { Text("Hour (0–23)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = minute,
                    onValueChange = { minute = it.filter(Char::isDigit).take(2) },
                    label = { Text("Minute") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                "Android may run it a little after this time to save battery.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            OutlinedTextField(
                value = intervalHours,
                onValueChange = { intervalHours = it.filter(Char::isDigit).take(3) },
                label = { Text("Every how many hours? (1–168)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(12.dp))
        ToggleRow(
            label = "Only while charging",
            checked = chargingOnly,
            onCheckedChange = { chargingOnly = it },
        )
        ToggleRow(
            label = "Wi-Fi only (no mobile data)",
            checked = wifiOnly,
            onCheckedChange = { wifiOnly = it },
        )
        Text(
            "Battery: a run is a few minutes of research, then it stops. It " +
                "always pauses on low battery, and you get a notification with " +
                "the report when it finishes.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        error?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCancel, modifier = Modifier.weight(1f)) {
                Text("Cancel")
            }
            Button(
                onClick = {
                    val schedule = if (daily) {
                        JobSchedule(
                            kind = JobScheduleKind.DAILY,
                            hour = hour.toIntOrNull() ?: -1,
                            minute = minute.toIntOrNull() ?: -1,
                        )
                    } else {
                        JobSchedule(
                            kind = JobScheduleKind.INTERVAL,
                            intervalHours = intervalHours.toIntOrNull() ?: -1,
                        )
                    }
                    val problem = BackgroundJobLogic.validationError(title, query, schedule)
                    if (problem != null) {
                        error = problem
                    } else {
                        onCreate(
                            title,
                            query,
                            schedule,
                            JobConstraintsSpec(
                                requiresCharging = chargingOnly,
                                requiresUnmeteredNetwork = wifiOnly,
                                batteryNotLow = true,
                            ),
                        )
                    }
                },
                modifier = Modifier.weight(1f),
            ) { Text("Create job") }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun JobSectionBox(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) { content() }
}

private fun formatWhen(millis: Long): String =
    SimpleDateFormat("EEE d MMM, h:mm a", Locale.getDefault()).format(Date(millis))
