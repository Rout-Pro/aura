package com.aura.aura_ui.filetools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// ============================================================================
// File Tools screen (Iris v19, Team K). Works ONLY inside the folder the user
// picks here. Organise shows a suggestion first; duplicates are proven by
// content hash; large files are listed biggest-first. Every move and every
// delete goes through a confirmation dialog that names what will happen, and
// the result is reported file by file. Nothing is ever deleted silently.
// ============================================================================

private enum class FileToolsMode { NONE, ORGANIZE, DUPLICATES, LARGE }

@Composable
fun FileToolsScreen(onBack: (() -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var folder by remember { mutableStateOf<Pair<Uri, String?>?>(null) }
    var entries by remember { mutableStateOf<List<SafFileEntry>>(emptyList()) }
    var truncated by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    var mode by remember { mutableStateOf(FileToolsMode.NONE) }
    var plan by remember { mutableStateOf<OrganizePlan?>(null) }
    var dupGroups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var dupNote by remember { mutableStateOf<String?>(null) }
    var large by remember { mutableStateOf<List<SafFileEntry>>(emptyList()) }
    var deleteSelection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingAction by remember { mutableStateOf<FileAction?>(null) }
    var report by remember { mutableStateOf<FileActionReport?>(null) }
    var reportVerb by remember { mutableStateOf("Moved") }

    suspend fun rescan() {
        val current = folder ?: return
        busy = "Reading folder…"
        val result = SafFolderGateway.scan(context, current.first)
        entries = result.entries
        truncated = result.truncated
        busy = null
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            val name = SafFolderGateway.rememberFolder(context, uri)
            folder = uri to name
            mode = FileToolsMode.NONE
            plan = null
            dupGroups = emptyList()
            large = emptyList()
            report = null
            scope.launch { rescan() }
        }
    }

    LaunchedEffect(Unit) {
        folder = SafFolderGateway.savedFolder(context)
        if (folder != null) rescan()
    }

    fun runConfirmed(action: FileAction) {
        val current = folder ?: return
        pendingAction = null
        reportVerb = if (action is FileAction.Move) "Moved" else "Deleted"
        scope.launch {
            busy = if (action is FileAction.Move) "Moving files…" else "Deleting files…"
            // The dialog the user just confirmed is the only source of `true`.
            report = SafFolderGateway.execute(context, current.first, action, userConfirmed = true)
            deleteSelection = emptySet()
            mode = FileToolsMode.NONE
            plan = null
            dupGroups = emptyList()
            large = emptyList()
            rescan()
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "File Tools",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Organise, find duplicates and spot large files — only inside " +
                            "the folder you choose. Nothing moves or deletes without " +
                            "your confirmation.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onBack != null) TextButton(onClick = onBack) { Text("Back") }
            }
        }

        item {
            SectionBox {
                val current = folder
                if (current == null) {
                    Text(
                        "No folder chosen yet. Pick one — for example Downloads. " +
                            "Iris can only see inside that folder.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = { picker.launch(null) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Choose folder")
                    }
                } else {
                    val (count, bytes) = FileToolsLogic.totals(entries)
                    Text(
                        current.second ?: "Chosen folder",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "$count file(s) · ${formatBytes(bytes)}" +
                            if (truncated) {
                                " · very large folder — showing the first " +
                                    "${SafFolderGateway.MAX_SCAN_ENTRIES} entries"
                            } else {
                                ""
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { picker.launch(null) },
                            modifier = Modifier.weight(1f),
                        ) { Text("Change folder") }
                        OutlinedButton(
                            onClick = {
                                SafFolderGateway.forgetFolder(context)
                                folder = null
                                entries = emptyList()
                                mode = FileToolsMode.NONE
                                report = null
                            },
                            modifier = Modifier.weight(1f),
                        ) { Text("Forget folder") }
                    }
                }
            }
        }

        if (folder != null) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            mode = FileToolsMode.ORGANIZE
                            plan = FileToolsLogic.buildOrganizePlan(entries)
                            report = null
                        },
                        enabled = busy == null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Organise") }
                    Button(
                        onClick = {
                            val current = folder ?: return@Button
                            mode = FileToolsMode.DUPLICATES
                            report = null
                            dupGroups = emptyList()
                            dupNote = null
                            scope.launch {
                                val candidates = FileToolsLogic.duplicateCandidates(entries)
                                    .flatten()
                                if (candidates.isEmpty()) {
                                    dupNote = "No same-size files — no duplicates possible here."
                                    return@launch
                                }
                                busy = "Checking ${candidates.size} same-size file(s) by content…"
                                val hashes = SafFolderGateway.hashFiles(
                                    context, current.first, candidates,
                                ) { done, total ->
                                    busy = "Checking content… $done of $total"
                                }
                                dupGroups = FileToolsLogic.duplicateGroups(entries, hashes)
                                // Default selection: every copy, never the keeper.
                                deleteSelection = dupGroups
                                    .flatMap { it.copies }
                                    .map { it.documentId }
                                    .toSet()
                                dupNote = if (dupGroups.isEmpty()) {
                                    "Same sizes, but contents differ — no true duplicates."
                                } else {
                                    null
                                }
                                busy = null
                            }
                        },
                        enabled = busy == null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Duplicates") }
                    Button(
                        onClick = {
                            mode = FileToolsMode.LARGE
                            large = FileToolsLogic.largeFiles(entries)
                            deleteSelection = emptySet()
                            report = null
                        },
                        enabled = busy == null,
                        modifier = Modifier.weight(1f),
                    ) { Text("Large files") }
                }
            }
        }

        busy?.let { label ->
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                    Spacer(Modifier.size(10.dp))
                    Text(label, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        report?.let { done ->
            item {
                SectionBox {
                    Text(
                        done.summaryLine(reportVerb),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    done.successes.take(20).forEach {
                        Text("✓ $it", style = MaterialTheme.typography.bodySmall)
                    }
                    if (done.successes.size > 20) {
                        Text(
                            "…and ${done.successes.size - 20} more",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    done.failures.forEach {
                        Text(
                            "✗ $it",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        when (mode) {
            FileToolsMode.ORGANIZE -> plan?.let { suggestion ->
                item {
                    SectionBox {
                        if (suggestion.isEmpty) {
                            Text(
                                "Already organised — no loose files to sort.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            Text(
                                "Suggestion: move ${suggestion.moves.size} file(s) " +
                                    "(${formatBytes(suggestion.totalBytes)}) into type folders.",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            suggestion.countByCategory().entries
                                .sortedBy { it.key.label }
                                .forEach { (category, count) ->
                                    Text(
                                        "${category.folderName}/ — $count file(s)",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { pendingAction = FileAction.Move(suggestion) },
                                enabled = busy == null,
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Review and move") }
                        }
                        if (suggestion.skipped.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Left alone (${suggestion.skipped.size}):",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            suggestion.skipped.take(10).forEach {
                                Text(
                                    "${it.entry.name} — ${it.reason}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                items(suggestion.moves, key = { it.entry.documentId }) { move ->
                    Text(
                        "${move.entry.name}  →  ${move.category.folderName}/  ·  " +
                            formatBytes(move.entry.sizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            FileToolsMode.DUPLICATES -> {
                dupNote?.let { note ->
                    item { Text(note, style = MaterialTheme.typography.bodyMedium) }
                }
                if (dupGroups.isNotEmpty()) {
                    item {
                        val reclaim = dupGroups.sumOf { it.reclaimableBytes }
                        SectionBox {
                            Text(
                                "${dupGroups.size} duplicate set(s) proven by content. " +
                                    "Deleting the ticked copies frees ${formatBytes(reclaim)}. " +
                                    "The first file in each set is kept.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    val selected = dupGroups.flatMap { it.files }
                                        .filter { it.documentId in deleteSelection }
                                    pendingAction = FileAction.Delete(selected)
                                },
                                enabled = busy == null && deleteSelection.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Delete ticked copies (${deleteSelection.size})") }
                        }
                    }
                    items(dupGroups, key = { it.hashHex }) { group ->
                        SectionBox {
                            Text(
                                "${group.files.size} identical files · " +
                                    "${formatBytes(group.sizeBytes)} each",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            group.files.forEach { file ->
                                val isKeeper = file.documentId == group.keeper.documentId
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = file.documentId in deleteSelection,
                                        enabled = !isKeeper,
                                        onCheckedChange = { checked ->
                                            deleteSelection = if (checked) {
                                                deleteSelection + file.documentId
                                            } else {
                                                deleteSelection - file.documentId
                                            }
                                        },
                                    )
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            file.displayPath,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        if (isKeeper) {
                                            Text(
                                                "Kept — this copy stays",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            FileToolsMode.LARGE -> {
                item {
                    SectionBox {
                        if (large.isEmpty()) {
                            Text(
                                "No files of 10 MB or more in this folder.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        } else {
                            Text(
                                "Largest files first. Tick any you want gone — deletion " +
                                    "always asks first.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = {
                                    pendingAction = FileAction.Delete(
                                        large.filter { it.documentId in deleteSelection },
                                    )
                                },
                                enabled = busy == null && deleteSelection.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("Delete ticked files (${deleteSelection.size})") }
                        }
                    }
                }
                items(large, key = { it.documentId }) { file ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = file.documentId in deleteSelection,
                            onCheckedChange = { checked ->
                                deleteSelection = if (checked) {
                                    deleteSelection + file.documentId
                                } else {
                                    deleteSelection - file.documentId
                                }
                            },
                        )
                        Column(Modifier.weight(1f)) {
                            Text(file.displayPath, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                formatBytes(file.sizeBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            FileToolsMode.NONE -> Unit
        }

        item { Spacer(Modifier.height(24.dp)) }
    }

    // ── Confirmation: the ONLY gate between a suggestion and a real change ──
    pendingAction?.let { action ->
        val (title, body, confirmLabel) = when (action) {
            is FileAction.Move -> Triple(
                "Move ${action.plan.moves.size} file(s)?",
                action.plan.countByCategory().entries.sortedBy { it.key.label }
                    .joinToString("\n") { "${it.value} → ${it.key.folderName}/" } +
                    "\n\nNothing is overwritten. Files that cannot move will be " +
                    "reported and left where they are.",
                "Move files",
            )
            is FileAction.Delete -> Triple(
                "Delete ${action.files.size} file(s) permanently?",
                action.files.take(12).joinToString("\n") {
                    "${it.displayPath} (${formatBytes(it.sizeBytes)})"
                } + if (action.files.size > 12) {
                    "\n…and ${action.files.size - 12} more"
                } else {
                    ""
                } + "\n\nTotal: ${formatBytes(action.files.sumOf { it.sizeBytes.coerceAtLeast(0L) })}. " +
                    "This cannot be undone.",
                "Delete permanently",
            )
        }
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                Button(onClick = { runConfirmed(action) }) { Text(confirmLabel) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun SectionBox(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) { content() }
}
