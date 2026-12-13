package com.aura.aura_ui.presentation.screens

import com.aura.aura_ui.presentation.components.liquidGlass

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import com.aura.aura_ui.presentation.components.AuraLazyScreenScaffold
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.aura.aura_ui.presentation.components.AuraSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.agent.memory.Commitment
import com.aura.aura_ui.agent.memory.MemoryEntry
import com.aura.aura_ui.agent.memory.UserProfile
import java.text.DateFormat
import java.util.Date

/**
 * Settings → Memory. Inspector and control surface over the agent's encrypted, on-device
 * memory: search, add a user-approved memory, edit, pin, mark sensitive, delete, pause saving,
 * and clear everything. Past conversations and task logs remain system-written records.
 * All in-app text is professional English.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoryScreen(
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val vm = remember { MemoryViewModel(context) }
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    // Lazy body: sections below the fold (and each learned-app card) compose
    // only when scrolled near, instead of the whole memory store up front.
    // Same 16dp rhythm and 4dp top inset as the old scrolling Column.
    AuraLazyScreenScaffold(
        title = "Memory",
        subtitle = "Memories, commitments & learnings",
        onBack = onNavigateBack,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        contentTopPadding = 4.dp,
    ) {
        item {
            Text(
                "Everything on this screen is stored encrypted on this device. You can search, " +
                    "edit, pin, mark sensitive or delete any memory, and pause saving at any time.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item {
            Text(
                "${state.totalMemories} memories · ${state.commitments.count { !it.done }} pending reminders",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (!state.memoryEncrypted) {
            item {
                // The fail-closed store is silently dropping writes on this device. Without this
                // line the only symptom the user ever sees is AURA forgetting everything.
                Text(
                    "This device's secure keystore is unavailable, so nothing new can be saved to " +
                        "memory. Existing entries still show.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item {
            // Label + card pairs keep their old 16dp internal gap.
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ProfileCard(profile = state.profile, vm = vm)
            }
        }
        item {
          Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("PRIVACY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            Surface(shape = RoundedCornerShape(26.dp), color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp))) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Save conversation memory", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (state.memoryEnabled) {
                                    "Iris may remember facts, preferences and conversation summaries."
                                } else {
                                    "Paused. Nothing new is saved; existing memories and reminders still work."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AuraSwitch(checked = state.memoryEnabled, onCheckedChange = { vm.setMemoryEnabled(it) }, showStateLabel = true)
                    }
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Learn from successful tasks", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Record verified navigation paths to speed up future runs. " +
                                    "Paths are hints re-verified against the live screen, never sensitive content.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        AuraSwitch(checked = state.learningsEnabled, onCheckedChange = { vm.setLearningsEnabled(it) }, showStateLabel = true)
                    }
                }
            }
          }
        }
        item {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = { vm.setSearchQuery(it) },
                label = { Text("Search memories") },
                supportingText = { Text("Searches facts, preferences, past conversations and the task log.") },
                singleLine = true,
                trailingIcon = {
                    if (state.searchQuery.isNotEmpty()) {
                        TextButton(onClick = { vm.setSearchQuery("") }) { Text("Clear") }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AddMemoryCard(vm = vm)
            }
        }

            // M3/M13 — commitments used to be invisible here: the user couldn't see why
            // the companion kept reminding, nor stop it. Pending ones get a Done control.
        if (state.commitments.isNotEmpty()) {
            item {
              Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("REMINDERS", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
                Surface(shape = RoundedCornerShape(26.dp), color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp))) {
                    Column {
                        state.commitments.forEachIndexed { index, c ->
                            CommitmentRowItem(c, onDone = { vm.dismissCommitment(c.id) })
                            if (index < state.commitments.lastIndex) {
                                HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                            }
                        }
                    }
                }
              }
            }
        }
        if (state.appLessons.isNotEmpty()) {
            item {
                Text("LEARNED · BY APP", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
            }
            items(state.appLessons, key = { it.appPackage }) { app ->
                AppLessonsCard(app, vm)
            }
        }

            // Assistant memory, grouped exactly as the model receives it. The old single
            // "REMEMBERED" list showed facts, past-chat summaries and task outcomes as one
            // undifferentiated pile — which is also how the model used to be handed them.
        // Guarded items: an empty section must not leave a phantom gap.
        if (state.assistant.facts.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                MemorySection("ABOUT YOU", state.assistant.facts, vm)
            }
        }
        if (state.assistant.preferences.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                MemorySection("HOW YOU WANT Iris TO BEHAVE", state.assistant.preferences, vm)
            }
        }
        if (state.assistant.style.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                MemorySection("HOW YOU SPEAK", state.assistant.style, vm)
            }
        }
        if (state.assistant.episodes.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                MemorySection("PAST CONVERSATIONS", state.assistant.episodes, vm)
            }
        }
        if (state.assistant.other.isNotEmpty()) item {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                MemorySection("TASK LOG · ONLY WHEN ASKED", state.assistant.other, vm)
            }
        }

        if (state.searchQuery.isNotBlank() && state.assistant.isEmpty) {
            item {
                Text(
                    "No memories match \"${state.searchQuery}\".",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (state.appLessons.isEmpty() && state.assistant.isEmpty) {
            item {
                Text(
                    "Nothing learned yet. Talk to Iris or run a task to completion, and what it " +
                        "remembers will appear here. You can also add a memory yourself above.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item {
            Button(
                onClick = { confirmClear = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Clear all memory") }
            if (confirmClear) {
                AlertDialog(
                    onDismissRequest = { confirmClear = false },
                    title = { Text("Clear all memory?") },
                    text = {
                        Text(
                            "This permanently deletes every memory, reminder and learned path " +
                                "on this device. Your name and language settings are kept. " +
                                "This cannot be undone.",
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            confirmClear = false
                            vm.clearAll()
                        }) { Text("Clear all") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
                    },
                )
            }
        }
        // 8dp end spacer + the old Column's 4dp bottom inset.
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/**
 * A long-term memory the user writes and approves themselves. Saved pinned, so it is kept
 * ahead of anything AURA inferred and is never evicted. Works even while saving is paused,
 * because adding it is an explicit action.
 */
@Composable
private fun AddMemoryCard(vm: MemoryViewModel) {
    var text by rememberSaveable { mutableStateOf("") }
    var preference by rememberSaveable { mutableStateOf(false) }

    Text("ADD A MEMORY", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    Surface(shape = RoundedCornerShape(26.dp), color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp))) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("What should Iris remember?") },
                supportingText = {
                    Text("One short sentence, in your own words. It is pinned so Iris keeps it.")
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { preference = false }) {
                    Text(
                        "About you",
                        fontWeight = if (!preference) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (!preference) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                TextButton(onClick = { preference = true }) {
                    Text(
                        "Preference",
                        fontWeight = if (preference) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (preference) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        vm.addMemory(text, preference)
                        text = ""
                    },
                    enabled = text.isNotBlank(),
                ) { Text("Add memory") }
            }
            Text(
                if (preference) {
                    "Preferences guide how Iris behaves, for example \"keep replies short\"."
                } else {
                    "Facts about you, for example \"my sister lives in Pune\"."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * One app's collapsed lessons card (spec 2026-07-17): app name + counts, expanding
 * to Paths / Recoveries / Quirks / Dead-ends with per-entry delete + Forget-app.
 */
@Composable
private fun AppLessonsCard(app: AppLessonsUi, vm: MemoryViewModel) {
    var expanded by rememberSaveable(app.appPackage) { mutableStateOf(false) }
    Surface(shape = RoundedCornerShape(26.dp), color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp))) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(app.appLabel, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "${app.paths.size} paths · ${app.recoveries.size} recoveries · ${app.quirks.size} quirks · ${app.antiPatterns.size} dead ends",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    if (expanded) "▾" else "▸",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                app.paths.forEach { entry ->
                    LessonRow(
                        title = entry.steps.joinToString(" → "),
                        subtitle = "${entry.goalType} · succeeded ${entry.successCount} times · ${entry.source}",
                        onDelete = { vm.deletePath(entry.appPackage, entry.goalType, entry.steps) },
                    )
                }
                app.recoveries.forEach { f ->
                    LessonRow(
                        title = f.text,
                        subtitle = "Recovery · seen ${f.count} times · ${f.source}",
                        onDelete = { vm.deleteFact(f.appPackage, f.kind, f.text) },
                    )
                }
                app.quirks.forEach { f ->
                    LessonRow(
                        title = f.text,
                        subtitle = "Quirk · confirmed ${f.count} times · ${f.source}",
                        onDelete = { vm.deleteFact(f.appPackage, f.kind, f.text) },
                    )
                }
                app.antiPatterns.forEach { f ->
                    LessonRow(
                        title = f.text,
                        subtitle = "Dead end · ${f.count} strikes · ${f.source}",
                        onDelete = { vm.deleteFact(f.appPackage, f.kind, f.text) },
                    )
                }
                TextButton(
                    onClick = { vm.forgetApp(app.appPackage) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) { Text("Forget this app") }
            }
        }
    }
}

@Composable
private fun LessonRow(title: String, subtitle: String, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = onDelete) { Text("Delete") }
    }
}

@Composable
private fun CommitmentRowItem(c: Commitment, onDone: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(c.text, style = MaterialTheme.typography.bodyMedium)
            Text(
                if (c.done) "Delivered" else "Due ${formatDue(c.dueAtEpochMs)}",
                style = MaterialTheme.typography.labelSmall,
                color = if (c.done) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        }
        if (!c.done) {
            TextButton(onClick = onDone) { Text("Done") }
        }
    }
}

private fun formatDue(epochMs: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(epochMs))

/**
 * The one hand-authored card on this screen. Name and languages are not memories — they are a
 * profile the user owns, so no model can edit or evict them (see `UserProfile`). Both feed the
 * prompt directly: the name is how AURA addresses them, the language list is a hard boundary on
 * what it may speak.
 *
 * Edits commit on Save rather than per keystroke: every commit re-reads the encrypted store to
 * rebuild the screen, and half-typed text is not a language.
 */
@Composable
private fun ProfileCard(profile: UserProfile, vm: MemoryViewModel) {
    // Re-seeded whenever the stored profile changes, so an external edit is not overwritten by
    // stale local text.
    var name by remember(profile) { mutableStateOf(profile.name.orEmpty()) }
    var languages by remember(profile) { mutableStateOf(profile.languages.joinToString(", ")) }
    val dirty = name != profile.name.orEmpty() || languages != profile.languages.joinToString(", ")

    Text("YOU", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    Surface(shape = RoundedCornerShape(26.dp), color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp))) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("What Iris calls you") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = languages,
                onValueChange = { languages = it },
                label = { Text("Languages you know") },
                supportingText = {
                    Text("Comma-separated, best first. Iris speaks only these, and opens in the first one.")
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (dirty) {
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = {
                        name = profile.name.orEmpty()
                        languages = profile.languages.joinToString(", ")
                    }) { Text("Cancel") }
                    TextButton(onClick = {
                        vm.setName(name)
                        vm.setLanguages(languages)
                    }) { Text("Save") }
                }
            }
        }
    }
}

/** One titled group of assistant memories; renders nothing when the group is empty. */
@Composable
private fun MemorySection(title: String, entries: List<MemoryEntry>, vm: MemoryViewModel) {
    if (entries.isEmpty()) return
    Text(title, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
    Surface(shape = RoundedCornerShape(26.dp), color = androidx.compose.ui.graphics.Color.Transparent, modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp))) {
        Column {
            entries.forEachIndexed { index, entry ->
                MemoryRowItem(
                    entry = entry,
                    onTogglePin = { vm.setMemoryPinned(entry.id, !entry.pinned) },
                    onEdit = { vm.editMemory(entry.id, it) },
                    onToggleSensitive = { vm.setMemorySensitive(entry.id, !entry.sensitive) },
                    onDelete = { vm.deleteMemory(entry.id) },
                )
                if (index < entries.lastIndex) {
                    HorizontalDivider(modifier = Modifier.padding(start = 16.dp))
                }
            }
        }
    }
}

@Composable
private fun MemoryRowItem(
    entry: MemoryEntry,
    onTogglePin: () -> Unit,
    onEdit: (String) -> Unit,
    onToggleSensitive: () -> Unit,
    onDelete: () -> Unit,
) {
    var editing by rememberSaveable(entry.id) { mutableStateOf(false) }
    var draft by rememberSaveable(entry.id) { mutableStateOf(entry.text) }
    var confirmDelete by rememberSaveable(entry.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(entry.text, style = MaterialTheme.typography.bodyMedium)
        Row {
            if (entry.confirmations > 1) {
                Text(
                    "Confirmed ${entry.confirmations} times",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
            }
            if (entry.pinned) {
                Text(
                    "Pinned",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(8.dp))
            }
            if (entry.sensitive) {
                Text(
                    "Sensitive · only when you ask",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onTogglePin) { Text(if (entry.pinned) "Unpin" else "Pin") }
            TextButton(onClick = {
                draft = entry.text
                editing = true
            }) { Text("Edit") }
            TextButton(onClick = onToggleSensitive) {
                Text(if (entry.sensitive) "Not sensitive" else "Mark sensitive")
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { confirmDelete = true }) { Text("Delete") }
        }
    }

    if (editing) {
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Edit memory") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text("Memory") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "Iris will use your wording from now on. Pin and sensitivity are kept.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        editing = false
                        onEdit(draft)
                    },
                    enabled = draft.isNotBlank(),
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editing = false }) { Text("Cancel") }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this memory?") },
            text = { Text("\"${entry.text}\" will be permanently removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
        )
    }
}
