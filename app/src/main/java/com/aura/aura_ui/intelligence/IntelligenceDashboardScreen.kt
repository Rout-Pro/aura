package com.aura.aura_ui.intelligence

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.agent.memory.MemoryType
import com.aura.aura_ui.agent.memory.memoryService
import com.aura.aura_ui.presentation.components.AuraLazyScreenScaffold
import androidx.compose.foundation.lazy.items
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.MonoSegmented
import com.aura.aura_ui.presentation.components.MonoSwitch
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.ui.theme.MonoScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Intelligence Dashboard (AURA 3.0): overview, predictive suggestions with
 * explanations, Daily Intelligence, smart routines, project context,
 * memory overview, insights, automation activity, proactive settings and
 * adaptive-learning / privacy controls. Liquid glass, compact, English.
 *
 * Suggestions come only from AURA's own reminders, tasks, history and
 * routines. Nothing here reads other apps' notifications.
 */
@Composable
fun IntelligenceDashboardScreen(
    onNavigateBack: () -> Unit,
    onStartChat: (seedCommand: String?) -> Unit,
    onOpenMemory: () -> Unit,
    // v18 presence entries; optional so existing call sites stay valid.
    onOpenMemoryGraph: () -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scheme = rememberMonoScheme()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { IntelligenceStore.hydrate(context) }
    }
    val settings by IntelligenceStore.settings.collectAsStateWithLifecycle()
    val routines by IntelligenceStore.routines.collectAsStateWithLifecycle()
    val runs by IntelligenceStore.runs.collectAsStateWithLifecycle()
    val projects by IntelligenceStore.projects.collectAsStateWithLifecycle()
    val outcomes by IntelligenceStore.outcomes.collectAsStateWithLifecycle()
    val feedback by IntelligenceStore.feedback.collectAsStateWithLifecycle()

    var refreshTick by remember { mutableIntStateOf(0) }
    var statusLine by remember { mutableStateOf<String?>(null) }

    // Snapshot reads (memory store, files) stay off the composition thread.
    var suggestions by remember { mutableStateOf<List<PredictiveSuggestion>>(emptyList()) }
    var daily by remember { mutableStateOf<IntelligenceCoordinator.DailyIntelligence?>(null) }
    var memoryCounts by remember { mutableStateOf<Map<MemoryType, Int>>(emptyMap()) }
    var pendingReminders by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(refreshTick, settings, routines, projects, feedback) {
        val loaded = withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val memory = if (settings.memoryPermission) memoryService(context) else null
            Triple(
                IntelligenceCoordinator.suggestions(context, now),
                IntelligenceCoordinator.dailyIntelligence(context, now),
                memory,
            )
        }
        suggestions = loaded.first
        daily = loaded.second
        val memory = loaded.third
        if (memory != null) {
            val counts = withContext(Dispatchers.IO) {
                memory.allEntries().groupingBy { it.type }.eachCount() to
                    memory.pendingCommitments()
                        .sortedBy { it.dueAtEpochMs }
                        .take(5)
                        .map { "${it.text} · ${timeLabel(it.dueAtEpochMs)}" }
            }
            memoryCounts = counts.first
            pendingReminders = counts.second
        } else {
            memoryCounts = emptyMap()
            pendingReminders = emptyList()
        }
    }

    fun updateSettings(transform: (ProactiveSettings) -> ProactiveSettings) {
        IntelligenceStore.updateSettings(context, transform)
        IntelligenceCoordinator.invalidateCache()
        IntelligenceWorker.sync(context)
        refreshTick++
    }

    val insights = remember(feedback, runs, outcomes) {
        IntelligenceCoordinator.insights(context)
    }

    // Lazy body: each section composes only when scrolled near instead of
    // the whole dashboard (suggestions, routines, projects, history) on the
    // first frame. Section order and spacing are unchanged.
    AuraLazyScreenScaffold(
        title = "Intelligence",
        subtitle = "Suggestions, routines and proactive controls.",
        onBack = onNavigateBack,
        modifier = modifier,
    ) {
      item {
        Column {
        // ── Overview ──────────────────────────────────────────────────────
        MonoSectionLabel("Overview", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = if (settings.masterEnabled) "Proactive suggestions on" else "Proactive suggestions off",
                subtitle = if (settings.masterEnabled) {
                    "At most ${settings.frequency.maxPerDay} notification(s) a day, outside quiet hours."
                } else {
                    "Iris will not notify you proactively. Suggestions below are pull-only."
                },
                trailing = {
                    MonoSwitch(
                        checked = settings.masterEnabled,
                        onCheckedChange = { on -> updateSettings { it.copy(masterEnabled = on) } },
                        scheme = scheme,
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Insights,
                title = "${suggestions.size} suggestion(s) ready",
                subtitle = "${routines.count { it.enabled }} active routine(s) · " +
                    "${pendingReminders.size} pending reminder(s) shown",
            )
        }
        }
      }
      statusLine?.let { line ->
        item {
            Column {
                Spacer(Modifier.height(10.dp))
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = LiquidGlass.InkDim,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
      }
      item { MonoSectionLabel("Suggestions", scheme) }
      if (suggestions.isEmpty()) {
        item {
            EmptyCard(
                scheme,
                "No suggestions right now. Iris only suggests from your own " +
                    "reminders, unfinished tasks, routines and projects — " +
                    "when there is nothing real to base one on, this stays empty.",
            )
        }
      } else {
        items(suggestions, key = { it.id }) { suggestion ->
            Column {
                SuggestionCard(
                    scheme = scheme,
                    suggestion = suggestion,
                    onAccept = {
                        scope.launch {
                            try {
                                var seedToRun: String? = null
                                statusLine = withContext(Dispatchers.IO) {
                                    IntelligenceCoordinator.accept(context, suggestion) { seed ->
                                        seedToRun = seed
                                    }
                                }
                                // Chat launch belongs on the main thread.
                                seedToRun?.let { onStartChat(it) }
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                statusLine = "Could not run that suggestion: " +
                                    (t.message ?: "unknown error")
                            } finally {
                                refreshTick++
                            }
                        }
                    },
                    onFeedback = { kind ->
                        IntelligenceCoordinator.applyFeedback(context, suggestion, kind)
                        statusLine = when (kind) {
                            FeedbackKind.DISMISSED -> "Dismissed. Similar suggestions will show less."
                            FeedbackKind.REMIND_LATER -> "Snoozed for 3 hours."
                            FeedbackKind.NEVER -> "Got it — this will not be suggested again."
                            FeedbackKind.ACCEPTED -> null
                        }
                        refreshTick++
                    },
                )
                Spacer(Modifier.height(10.dp))
            }
        }
      }
      item {
        Column {
        // ── Daily Intelligence (dashboard-only, never a Home card) ───────
        MonoSectionLabel("Daily Intelligence", scheme)
        val dailyState = daily
        if (dailyState == null || dailyState.isEmpty) {
            EmptyCard(
                scheme,
                "Nothing for today yet. Reminders, projects and unfinished " +
                    "tasks will appear here once they exist.",
            )
        } else {
            MonoCardGroup(scheme) {
                var first = true
                fun divider() {
                    if (!first) {
                        // Divider is a ColumnScopeMarker extension; handled below.
                    }
                    first = false
                }
                dailyState.reminders.forEach { reminder ->
                    if (!first) MonoDivider()
                    divider()
                    MonoRow(
                        icon = Icons.Outlined.Event,
                        title = reminder,
                        subtitle = "Reminder",
                    )
                }
                dailyState.projects.forEach { project ->
                    if (!first) MonoDivider()
                    divider()
                    MonoRow(
                        icon = Icons.Outlined.FolderOpen,
                        title = project,
                        subtitle = "Project context",
                    )
                }
                dailyState.incompleteTasks.forEach { task ->
                    if (!first) MonoDivider()
                    divider()
                    MonoRow(
                        icon = Icons.Outlined.History,
                        title = task,
                        subtitle = "Unfinished task",
                    )
                }
                dailyState.suggestedActions.forEach { action ->
                    if (!first) MonoDivider()
                    divider()
                    MonoRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = action.title,
                        subtitle = action.why,
                    )
                }
            }
        }
        }
      }
      item {
        ToggleRow(
            scheme, "Show reminders", settings.dailyShowReminders,
        ) { on -> updateSettings { it.copy(dailyShowReminders = on) } }
      }
      item {
        ToggleRow(
            scheme, "Show projects", settings.dailyShowProjects,
        ) { on -> updateSettings { it.copy(dailyShowProjects = on) } }
      }
      item {
        ToggleRow(
            scheme, "Show unfinished tasks", settings.dailyShowIncomplete,
        ) { on -> updateSettings { it.copy(dailyShowIncomplete = on) } }
      }
      item {
        ToggleRow(
            scheme, "Show suggested actions", settings.dailyShowSuggested,
        ) { on -> updateSettings { it.copy(dailyShowSuggested = on) } }
      }
      item {
        Column {

        // ── Events & reminders ────────────────────────────────────────────
        MonoSectionLabel("Reminders", scheme)
        if (pendingReminders.isEmpty()) {
            EmptyCard(
                scheme,
                if (settings.memoryPermission) {
                    "No pending reminders."
                } else {
                    "Memory permission is off, so reminders are not read here."
                },
            )
        } else {
            MonoCardGroup(scheme) {
                pendingReminders.forEachIndexed { index, reminder ->
                    if (index > 0) MonoDivider()
                    MonoRow(icon = Icons.Outlined.Event, title = reminder)
                }
            }
        }

        }
      }
      item {
        Column {
        RoutinesSection(
            scheme = scheme,
            routines = routines,
            onStatus = { statusLine = it },
            onChanged = { refreshTick++ },
        )
        }
      }
      item {
        Column {
        ProjectsSection(
            scheme = scheme,
            projects = projects,
            onStatus = { statusLine = it },
            onChanged = { refreshTick++ },
            onContinue = { project ->
                IntelligenceStore.touchProject(context, project.id, System.currentTimeMillis())
                onStartChat("Mera project \"${project.name}\" continue karo. Context: ${project.summary}")
            },
        )
        }
      }
      item {
        Column {
        // ── Memory overview ───────────────────────────────────────────────
        MonoSectionLabel("Memory", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Memory,
                title = "Memory overview",
                subtitle = if (settings.memoryPermission) {
                    val total = memoryCounts.values.sum()
                    "$total entr${if (total == 1) "y" else "ies"} · " +
                        MemoryType.entries
                            .filter { (memoryCounts[it] ?: 0) > 0 }
                            .joinToString(", ") { "${it.name.lowercase()} ${memoryCounts[it]}" }
                            .ifBlank { "nothing stored yet" }
                } else {
                    "Memory permission is off for Intelligence."
                },
                onClick = onOpenMemory,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.History,
                title = "Memory Graph",
                subtitle = "Memories, reminders and documents as a network",
                onClick = onOpenMemoryGraph,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Character & Wallpaper",
                subtitle = "Animated companion + Iris live wallpaper",
                onClick = onOpenCharacter,
            )
        }
        Text(
            "Project memory and task outcomes above are inspectable and deletable. " +
                "Sensitive content is never stored silently; edit or delete memories " +
                "any time in Agent → Memory.",
            style = MaterialTheme.typography.bodySmall,
            color = LiquidGlass.InkFaint,
            modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        )
        }
      }
      item {
        Column {
        // ── Insights ──────────────────────────────────────────────────────
        MonoSectionLabel("Insights", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.CheckCircle,
                title = "Suggestion feedback",
                subtitle = "${insights.accepted} accepted · ${insights.dismissed} dismissed · " +
                    "${insights.neverSuggested} never again",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Schedule,
                title = "Routines run",
                subtitle = if (insights.routinesRun == 0) {
                    "No routine has run yet."
                } else {
                    "${insights.routinesRun} run(s)" +
                        (insights.routineSuccessRate?.let {
                            " · ${(it * 100).toInt()}% completed fully"
                        } ?: "")
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.History,
                title = "Task outcomes recorded",
                subtitle = "${insights.outcomesRecorded} outcome(s) from accepted suggestions",
            )
        }
        }
      }
      item {
        Column {
        // ── Automation activity ───────────────────────────────────────────
        MonoSectionLabel("Automation activity", scheme)
        if (runs.isEmpty() && outcomes.isEmpty()) {
            EmptyCard(scheme, "No routine runs or accepted suggestions yet.")
        } else {
            MonoCardGroup(scheme) {
                var first = true
                runs.take(5).forEach { run ->
                    if (!first) MonoDivider()
                    first = false
                    MonoRow(
                        icon = Icons.Outlined.PlayArrow,
                        title = "${run.routineName} — ${run.outcome}",
                        subtitle = "${timeLabel(run.startedAtEpochMs)} · ${run.detail}",
                    )
                }
                outcomes.take(5).forEach { outcome ->
                    if (!first) MonoDivider()
                    first = false
                    MonoRow(
                        icon = Icons.Outlined.AutoAwesome,
                        title = outcome.task,
                        subtitle = "${timeLabel(outcome.atEpochMs)} · ${outcome.outcome}",
                    )
                }
            }
        }

        }
      }
      item {
        Column {
        ProactiveSettingsSection(
            scheme = scheme,
            settings = settings,
            onUpdate = ::updateSettings,
        )
        }
      }
      item {
        Column {
        PrivacySection(
            scheme = scheme,
            feedbackCount = feedback.size,
            onStatus = { statusLine = it },
            onChanged = { refreshTick++ },
        )
        }
      }
      item { Spacer(Modifier.height(28.dp)) }
    }
}

// ── Shared small pieces ───────────────────────────────────────────────────

@Composable
private fun EmptyCard(scheme: MonoScheme, text: String) {
    MonoCardGroup(scheme) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = LiquidGlass.InkDim,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

@Composable
private fun ToggleRow(
    scheme: MonoScheme,
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    MonoCardGroup(scheme, modifier = Modifier.padding(top = 8.dp)) {
        MonoRow(
            icon = Icons.Outlined.Notifications,
            title = title,
            subtitle = subtitle,
            trailing = {
                MonoSwitch(checked = checked, onCheckedChange = onCheckedChange, scheme = scheme)
            },
        )
    }
}

@Composable
private fun SuggestionCard(
    scheme: MonoScheme,
    suggestion: PredictiveSuggestion,
    onAccept: () -> Unit,
    onFeedback: (FeedbackKind) -> Unit,
) {
    MonoCardGroup(scheme) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                suggestion.category.name.lowercase().replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                ),
                color = LiquidGlass.InkFaint,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                suggestion.title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = scheme.textPrimary,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                suggestion.why,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = scheme.textSecondary,
            )
            if (suggestion.options.size > 1) {
                Spacer(Modifier.height(3.dp))
                Text(
                    "Also waiting: " + suggestion.options.drop(1).joinToString(", "),
                    style = MaterialTheme.typography.bodySmall,
                    color = LiquidGlass.InkFaint,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlassActionButton(
                    text = suggestion.actionLabel,
                    onClick = onAccept,
                    primary = true,
                    icon = Icons.Outlined.CheckCircle,
                )
                GlassActionButton(
                    text = "Dismiss",
                    onClick = { onFeedback(FeedbackKind.DISMISSED) },
                )
                GlassActionButton(
                    text = "Later",
                    onClick = { onFeedback(FeedbackKind.REMIND_LATER) },
                    icon = Icons.Outlined.Snooze,
                )
                GlassActionButton(
                    text = "Never",
                    onClick = { onFeedback(FeedbackKind.NEVER) },
                    icon = Icons.Outlined.Block,
                )
            }
        }
    }
}

private fun timeLabel(epochMs: Long): String =
    SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH).format(Date(epochMs))

// ── Routines ──────────────────────────────────────────────────────────────

@Composable
private fun RoutinesSection(
    scheme: MonoScheme,
    routines: List<SmartRoutine>,
    onStatus: (String) -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var editingId by remember { mutableStateOf<String?>(null) }

    MonoSectionLabel("Smart routines", scheme)
    MonoCardGroup(scheme) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                "Describe a routine in your own words, for example: " +
                    "\"Subah 7 baje weather batao aur playlist chalao\".",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = scheme.textSecondary,
            )
            Spacer(Modifier.height(10.dp))
            GlassTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = "Routine likho…",
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassActionButton(
                    text = if (editingId != null) "Save changes" else "Create routine",
                    primary = true,
                    enabled = input.isNotBlank(),
                    onClick = {
                        val parsed = RoutineParser.parse(input)
                        if (parsed == null) {
                            onStatus("That routine could not be understood. Try adding a time and steps.")
                        } else {
                            val routine = SmartRoutine(
                                id = editingId ?: "",
                                name = parsed.name,
                                steps = parsed.steps,
                                hour = parsed.hour,
                                minute = parsed.minute,
                                repeatDaily = parsed.repeatDaily,
                                enabled = true,
                                createdAtEpochMs = System.currentTimeMillis(),
                            )
                            val saved = IntelligenceStore.saveRoutine(context, routine)
                            RoutineScheduler.schedule(context, saved)
                            input = ""
                            editingId = null
                            onStatus(
                                "Routine \"${saved.name}\" saved" +
                                    if (saved.scheduled) {
                                        " for ${ProactivePolicy.minuteLabel(saved.hour * 60 + saved.minute)}."
                                    } else {
                                        " (manual only — no time given)."
                                    },
                            )
                            onChanged()
                        }
                    },
                )
                if (editingId != null) {
                    GlassActionButton(
                        text = "Cancel edit",
                        onClick = {
                            editingId = null
                            input = ""
                        },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Templates",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                ),
                color = LiquidGlass.InkFaint,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RoutineParser.templates().forEach { template ->
                    GlassActionButton(
                        text = template.name,
                        onClick = {
                            val saved = IntelligenceStore.saveRoutine(
                                context,
                                template.copy(
                                    id = "",
                                    createdAtEpochMs = System.currentTimeMillis(),
                                ),
                            )
                            RoutineScheduler.schedule(context, saved)
                            onStatus(
                                "Template \"${saved.name}\" added for " +
                                    "${ProactivePolicy.minuteLabel(saved.hour * 60 + saved.minute)}. " +
                                    "Edit or disable it any time.",
                            )
                            onChanged()
                        },
                    )
                }
            }
        }
    }

    if (routines.isEmpty()) {
        Spacer(Modifier.height(10.dp))
        EmptyCard(scheme, "No routines yet. Create one above or start from a template.")
    } else {
        routines.forEach { routine ->
            Spacer(Modifier.height(10.dp))
            MonoCardGroup(scheme) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                routine.name,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = scheme.textPrimary,
                            )
                            Text(
                                if (routine.scheduled) {
                                    "${ProactivePolicy.minuteLabel(routine.hour * 60 + routine.minute)}" +
                                        if (routine.repeatDaily) " · daily" else " · once"
                                } else {
                                    "Manual only"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.textSecondary,
                            )
                        }
                        MonoSwitch(
                            checked = routine.enabled,
                            onCheckedChange = { on ->
                                val updated = routine.copy(enabled = on)
                                IntelligenceStore.saveRoutine(context, updated)
                                if (on) {
                                    RoutineScheduler.schedule(context, updated)
                                } else {
                                    RoutineScheduler.cancel(context, routine.id)
                                }
                                onChanged()
                            },
                            scheme = scheme,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    routine.steps.forEachIndexed { index, step ->
                        Text(
                            "${index + 1}. ${step.text}" +
                                if (step.consequential) " (needs your confirmation)" else "",
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = LiquidGlass.InkDim,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionButton(
                            text = "Run now",
                            icon = Icons.Outlined.PlayArrow,
                            onClick = {
                                scope.launch {
                                    try {
                                        onStatus(
                                            withContext(Dispatchers.IO) {
                                                RoutineRunner.runNow(context, routine)
                                            },
                                        )
                                    } catch (t: Throwable) {
                                        if (t is kotlinx.coroutines.CancellationException) throw t
                                        onStatus(
                                            "Routine failed: ${t.message ?: "unknown error"}",
                                        )
                                    } finally {
                                        onChanged()
                                    }
                                }
                            },
                        )
                        GlassActionButton(
                            text = "Edit",
                            onClick = {
                                editingId = routine.id
                                input = buildString {
                                    if (routine.scheduled) {
                                        append(
                                            "${routine.hour}:${"%02d".format(routine.minute)} baje ",
                                        )
                                    }
                                    append(routine.steps.joinToString(" aur ") { it.text })
                                }
                                onStatus("Editing \"${routine.name}\" — change the text and save.")
                            },
                        )
                        GlassActionButton(
                            text = "Delete",
                            danger = true,
                            icon = Icons.Outlined.DeleteOutline,
                            onClick = {
                                RoutineScheduler.cancel(context, routine.id)
                                IntelligenceStore.deleteRoutine(context, routine.id)
                                onStatus("Routine \"${routine.name}\" deleted.")
                                onChanged()
                            },
                        )
                    }
                }
            }
        }
    }
}

// ── Projects ──────────────────────────────────────────────────────────────

@Composable
private fun ProjectsSection(
    scheme: MonoScheme,
    projects: List<ProjectMemory>,
    onStatus: (String) -> Unit,
    onChanged: () -> Unit,
    onContinue: (ProjectMemory) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }

    MonoSectionLabel("Project context", scheme)
    MonoCardGroup(scheme) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                "Projects you add here power \"continue my project\". " +
                    "Nothing is added silently — you write it, you can delete it.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = scheme.textSecondary,
            )
            Spacer(Modifier.height(10.dp))
            GlassTextField(value = name, onValueChange = { name = it }, placeholder = "Project name")
            Spacer(Modifier.height(8.dp))
            GlassTextField(
                value = summary,
                onValueChange = { summary = it },
                placeholder = "Where did you leave off?",
            )
            Spacer(Modifier.height(10.dp))
            GlassActionButton(
                text = "Add project",
                primary = true,
                enabled = name.isNotBlank(),
                onClick = {
                    val now = System.currentTimeMillis()
                    IntelligenceStore.saveProject(
                        context,
                        ProjectMemory(
                            id = "",
                            name = name.trim(),
                            summary = summary.trim(),
                            lastTouchedAtEpochMs = now,
                            createdAtEpochMs = now,
                        ),
                    )
                    name = ""
                    summary = ""
                    onStatus("Project saved.")
                    onChanged()
                },
            )
        }
    }
    if (projects.isEmpty()) {
        Spacer(Modifier.height(10.dp))
        EmptyCard(scheme, "No projects saved yet.")
    } else {
        projects.sortedByDescending { it.lastTouchedAtEpochMs }.forEach { project ->
            Spacer(Modifier.height(10.dp))
            MonoCardGroup(scheme) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        project.name,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = scheme.textPrimary,
                    )
                    if (project.summary.isNotBlank()) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            project.summary,
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = scheme.textSecondary,
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Last touched ${timeLabel(project.lastTouchedAtEpochMs)} · " +
                            "relevance ${(AdaptiveMemory.projectRelevance(project, System.currentTimeMillis()) * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = LiquidGlass.InkFaint,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassActionButton(
                            text = "Continue",
                            primary = true,
                            onClick = { onContinue(project) },
                        )
                        GlassActionButton(
                            text = "Delete",
                            danger = true,
                            icon = Icons.Outlined.DeleteOutline,
                            onClick = {
                                IntelligenceStore.deleteProject(context, project.id)
                                onStatus("Project \"${project.name}\" deleted.")
                                onChanged()
                            },
                        )
                    }
                }
            }
        }
    }
}

// ── Proactive settings ────────────────────────────────────────────────────

@Composable
private fun ProactiveSettingsSection(
    scheme: MonoScheme,
    settings: ProactiveSettings,
    onUpdate: ((ProactiveSettings) -> ProactiveSettings) -> Unit,
) {
    MonoSectionLabel("Proactive settings", scheme)
    MonoCardGroup(scheme) {
        MonoRow(
            icon = Icons.Outlined.Notifications,
            title = "Master switch",
            subtitle = "Off by default. No proactive notifications while off.",
            trailing = {
                MonoSwitch(
                    checked = settings.masterEnabled,
                    onCheckedChange = { on -> onUpdate { it.copy(masterEnabled = on) } },
                    scheme = scheme,
                )
            },
        )
        MonoDivider()
        QuietHoursRow(
            scheme = scheme,
            title = "Quiet hours start",
            minuteOfDay = settings.quietStartMinute,
            onChange = { minute -> onUpdate { it.copy(quietStartMinute = minute) } },
        )
        MonoDivider()
        QuietHoursRow(
            scheme = scheme,
            title = "Quiet hours end",
            minuteOfDay = settings.quietEndMinute,
            onChange = { minute -> onUpdate { it.copy(quietEndMinute = minute) } },
        )
        MonoDivider()
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                "Frequency",
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = scheme.textPrimary,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Low: at most 1 a day. Normal: at most 3 a day, hours apart.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.textSecondary,
            )
            Spacer(Modifier.height(10.dp))
            MonoSegmented(
                options = listOf("Low", "Normal"),
                selectedIndex = if (settings.frequency == ProactiveFrequency.LOW) 0 else 1,
                onSelect = { index ->
                    onUpdate {
                        it.copy(
                            frequency = if (index == 0) {
                                ProactiveFrequency.LOW
                            } else {
                                ProactiveFrequency.NORMAL
                            },
                        )
                    }
                },
                scheme = scheme,
            )
        }
    }

    MonoSectionLabel("Suggestion categories", scheme)
    MonoCardGroup(scheme) {
        CategoryToggle(scheme, "Reminders", settings.remindersEnabled) { on ->
            onUpdate { it.copy(remindersEnabled = on) }
        }
        MonoDivider()
        CategoryToggle(scheme, "Routines", settings.routinesEnabled) { on ->
            onUpdate { it.copy(routinesEnabled = on) }
        }
        MonoDivider()
        CategoryToggle(scheme, "Unfinished tasks", settings.tasksEnabled) { on ->
            onUpdate { it.copy(tasksEnabled = on) }
        }
        MonoDivider()
        CategoryToggle(scheme, "Projects", settings.projectsEnabled) { on ->
            onUpdate { it.copy(projectsEnabled = on) }
        }
        MonoDivider()
        CategoryToggle(scheme, "Automation", settings.automationEnabled) { on ->
            onUpdate { it.copy(automationEnabled = on) }
        }
        MonoDivider()
        CategoryToggle(scheme, "Daily briefing", settings.dailyEnabled) { on ->
            onUpdate { it.copy(dailyEnabled = on) }
        }
    }

    MonoSectionLabel("Awareness & permissions", scheme)
    MonoCardGroup(scheme) {
        CategoryToggle(
            scheme, "Project awareness", settings.projectAwareness,
            "Use saved projects for suggestions and continuation.",
        ) { on -> onUpdate { it.copy(projectAwareness = on) } }
        MonoDivider()
        CategoryToggle(
            scheme, "Routine awareness", settings.routineAwareness,
            "Use your routines when ranking suggestions.",
        ) { on -> onUpdate { it.copy(routineAwareness = on) } }
        MonoDivider()
        CategoryToggle(
            scheme, "Calendar awareness", settings.calendarAwareness,
            "No calendar is connected yet, so this currently adds no data.",
        ) { on -> onUpdate { it.copy(calendarAwareness = on) } }
        MonoDivider()
        CategoryToggle(
            scheme, "Memory permission", settings.memoryPermission,
            "Let Intelligence read Iris's own memory and reminders.",
        ) { on -> onUpdate { it.copy(memoryPermission = on) } }
        MonoDivider()
        CategoryToggle(
            scheme, "Low-risk auto-run", settings.lowRiskAutoEnabled,
            "Only with the master switch on. Anything consequential still asks first.",
        ) { on -> onUpdate { it.copy(lowRiskAutoEnabled = on) } }
    }
}

@Composable
private fun CategoryToggle(
    scheme: MonoScheme,
    title: String,
    checked: Boolean,
    subtitle: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    // Rows inside MonoCardGroup need the marker receiver; this helper is
    // only called from within a group, so delegate through a local scope
    // trick: render with MonoRow via the group's marker is not available
    // here, therefore use a plain row layout in the same visual language.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = scheme.textPrimary,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        MonoSwitch(checked = checked, onCheckedChange = onCheckedChange, scheme = scheme)
    }
}

@Composable
private fun QuietHoursRow(
    scheme: MonoScheme,
    title: String,
    minuteOfDay: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = scheme.textPrimary,
            )
            Text(
                ProactivePolicy.minuteLabel(minuteOfDay),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.textSecondary,
            )
        }
        GlassActionButton(
            text = "−1h",
            onClick = { onChange((minuteOfDay - 60).mod(24 * 60)) },
        )
        Spacer(Modifier.width(8.dp))
        GlassActionButton(
            text = "+1h",
            onClick = { onChange((minuteOfDay + 60).mod(24 * 60)) },
        )
    }
}

// ── Adaptive learning & privacy ───────────────────────────────────────────

@Composable
private fun PrivacySection(
    scheme: MonoScheme,
    feedbackCount: Int,
    onStatus: (String) -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val settings by IntelligenceStore.settings.collectAsStateWithLifecycle()
    var confirmClearAll by remember { mutableStateOf(false) }

    MonoSectionLabel("Adaptive learning & privacy", scheme)
    MonoCardGroup(scheme) {
        CategoryToggle(
            scheme, "Learn from my feedback", settings.adaptiveLearningEnabled,
            "Dismissed suggestion types show up less. $feedbackCount feedback record(s) stored.",
        ) { on ->
            IntelligenceStore.updateSettings(context) { it.copy(adaptiveLearningEnabled = on) }
            IntelligenceCoordinator.invalidateCache()
            onChanged()
        }
    }
    Spacer(Modifier.height(10.dp))
    MonoCardGroup(scheme) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                "Suggestions use only Iris's own reminders, tasks, history and " +
                    "routines. Other apps' notifications are never read. Screen or " +
                    "web content can never authorize an action — execution always " +
                    "needs your approval.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = scheme.textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassActionButton(
                    text = "Reset learning",
                    onClick = {
                        IntelligenceStore.clearLearningData(context)
                        IntelligenceCoordinator.invalidateCache()
                        onStatus("Learning data cleared. Ranking starts fresh.")
                        onChanged()
                    },
                )
                GlassActionButton(
                    text = "Clear routines",
                    onClick = {
                        IntelligenceStore.routines.value.forEach {
                            RoutineScheduler.cancel(context, it.id)
                        }
                        IntelligenceStore.clearRoutines(context)
                        // v18: tool proposals go with the routines they draft.
                        com.aura.aura_ui.personal.MacroStore.clearAll(context)
                        IntelligenceCoordinator.invalidateCache()
                        onStatus("Routines, tool proposals and run history cleared.")
                        onChanged()
                    },
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassActionButton(
                    text = "Forget session context",
                    onClick = {
                        IntelligenceFollowUp.clearSession(context)
                        onStatus("Session context forgotten.")
                    },
                )
                GlassActionButton(
                    text = "Delete all intelligence data",
                    danger = true,
                    icon = Icons.Outlined.DeleteOutline,
                    onClick = { confirmClearAll = true },
                )
            }
        }
    }

    if (confirmClearAll) {
        GlassDialog(
            title = "Delete all intelligence data?",
            confirmText = "Delete",
            confirmDanger = true,
            onConfirm = {
                IntelligenceStore.routines.value.forEach {
                    RoutineScheduler.cancel(context, it.id)
                }
                IntelligenceStore.clearAll(context)
                IntelligenceFollowUp.clearSession(context)
                IntelligenceWorker.sync(context)
                IntelligenceCoordinator.invalidateCache()
                confirmClearAll = false
                onStatus("All intelligence data deleted. Proactive suggestions are off.")
                onChanged()
            },
            onDismiss = { confirmClearAll = false },
        ) {
            Text(
                "Suggestions feedback, routines, projects, outcomes and proactive " +
                    "settings will be removed from this device. Iris's main memory " +
                    "and reminders are not touched.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = LiquidGlass.InkDim,
            )
        }
    }
}

@Composable
private fun GlassTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder, color = LiquidGlass.InkFaint) },
        singleLine = false,
        maxLines = 3,
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = LiquidGlass.Ink),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = LiquidGlass.Stroke,
            unfocusedBorderColor = LiquidGlass.StrokeSoft,
            focusedContainerColor = LiquidGlass.Fill,
            unfocusedContainerColor = LiquidGlass.Fill,
            cursorColor = LiquidGlass.Ink,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

