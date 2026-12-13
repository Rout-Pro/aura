package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.data.preferences.RecentCommandsStore
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.LiquidGlass

private enum class WorkspaceTab { PROJECTS, TASKS, NOTES, LIBRARY }

/**
 * Personal AI Workspace: projects with tasks/notes/progress, all tasks,
 * notes, and a library of research/documents/creations/workflows.
 * Everything is local (encrypted ecosystem store) with real CRUD.
 * Related items and knowledge-graph links live on each project.
 */
@Composable
fun WorkspaceScreen(
    onBack: () -> Unit,
    onOpenKnowledgeHub: () -> Unit,
    onOpenCreatorStudio: () -> Unit,
    onOpenWorkflowBuilder: () -> Unit,
) {
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            RecentCommandsStore.hydrate(context)
        }
    }
    val projects by EcosystemStore.projects.collectAsStateWithLifecycle()
    val tasks by EcosystemStore.tasks.collectAsStateWithLifecycle()
    val notes by EcosystemStore.notes.collectAsStateWithLifecycle()
    val research by EcosystemStore.research.collectAsStateWithLifecycle()
    val documents by EcosystemStore.documents.collectAsStateWithLifecycle()
    val creative by EcosystemStore.creative.collectAsStateWithLifecycle()
    val workflows by EcosystemStore.workflows.collectAsStateWithLifecycle()
    val links by EcosystemStore.links.collectAsStateWithLifecycle()
    val recentCommands by RecentCommandsStore.commands.collectAsStateWithLifecycle()

    var tab by remember { mutableStateOf(WorkspaceTab.PROJECTS) }
    var newProjectName by remember { mutableStateOf("") }
    var newProjectDesc by remember { mutableStateOf("") }
    var expandedProjectId by remember { mutableStateOf<String?>(null) }
    var deleteProjectId by remember { mutableStateOf<String?>(null) }
    var newTaskTitle by remember { mutableStateOf("") }
    var newNoteTitle by remember { mutableStateOf("") }
    var newNoteBody by remember { mutableStateOf("") }
    var deleteNoteId by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()

    EcoScreen(
        title = "Workspace",
        subtitle = "Projects, tasks, notes and everything AURA made with you.",
        onBack = onBack,
    ) {
        item {
            Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                EcoChip("Projects", tab == WorkspaceTab.PROJECTS) { tab = WorkspaceTab.PROJECTS }
                EcoChip("Tasks", tab == WorkspaceTab.TASKS) { tab = WorkspaceTab.TASKS }
                EcoChip("Notes", tab == WorkspaceTab.NOTES) { tab = WorkspaceTab.NOTES }
                EcoChip("Library", tab == WorkspaceTab.LIBRARY) { tab = WorkspaceTab.LIBRARY }
            }
            Spacer(Modifier.height(14.dp))
        }

        when (tab) {
            WorkspaceTab.PROJECTS -> {
                item {
                    EcoCard {
                        Column {
                            EcoTitle("New project")
                            Spacer(Modifier.height(10.dp))
                            EcoTextField(newProjectName, { newProjectName = it }, "Project name")
                            Spacer(Modifier.height(8.dp))
                            EcoTextField(
                                newProjectDesc,
                                { newProjectDesc = it },
                                "Short description (optional)",
                            )
                            Spacer(Modifier.height(12.dp))
                            EcoPrimaryButton("Create project", enabled = newProjectName.isNotBlank()) {
                                EcosystemStore.addProject(context, newProjectName, newProjectDesc)
                                newProjectName = ""
                                newProjectDesc = ""
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
                if (projects.isEmpty()) {
                    item {
                        EcoEmptyState(
                            Icons.Outlined.Folder,
                            "No projects yet",
                            "Create one above — tasks, notes, research and creations can live inside it.",
                        )
                    }
                }
                items(projects, key = { it.id }) { project ->
                    val projectTasks = tasks.filter { it.projectId == project.id }
                    val projectNotes = notes.filter { it.projectId == project.id }
                    val progress = EcosystemLogic.projectProgress(projectTasks)
                    val expanded = expandedProjectId == project.id
                    EcoCard {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    EcoTitle(project.name)
                                    if (project.description.isNotBlank()) {
                                        EcoBody(project.description, dim = true)
                                    }
                                    EcoBody(
                                        "${projectTasks.count { !it.isCompleted }} active task(s) · " +
                                            "${projectNotes.size} note(s) · " +
                                            "last activity ${EcosystemLogic.relativeTime(project.lastActivityEpochMs, now)}",
                                        dim = true,
                                    )
                                }
                                EcoDeleteIcon { deleteProjectId = project.id }
                            }
                            if (progress != null) {
                                Spacer(Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(LiquidGlass.Fill),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(LiquidGlass.AccentGreen),
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                EcoBody(
                                    "${(progress * 100).toInt()}% complete " +
                                        "(${projectTasks.count { it.isCompleted }}/${projectTasks.size} tasks)",
                                    dim = true,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            EcoButton(if (expanded) "Close" else "Open project") {
                                expandedProjectId = if (expanded) null else project.id
                            }
                            if (expanded) {
                                ProjectDetail(
                                    project = project,
                                    projectTasks = projectTasks,
                                    projectNotes = projectNotes,
                                    links = links,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            WorkspaceTab.TASKS -> {
                item {
                    EcoCard {
                        Column {
                            EcoTitle("Add a task")
                            Spacer(Modifier.height(10.dp))
                            EcoTextField(newTaskTitle, { newTaskTitle = it }, "What needs doing?")
                            Spacer(Modifier.height(12.dp))
                            EcoPrimaryButton("Add task", enabled = newTaskTitle.isNotBlank()) {
                                EcosystemStore.addTask(context, "", newTaskTitle)
                                newTaskTitle = ""
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
                val active = tasks.filter { !it.isCompleted }
                val completed = tasks.filter { it.isCompleted }
                item { EcoSectionLabel("Active (${active.size})") }
                if (active.isEmpty()) {
                    item { EcoCard { EcoBody("No active tasks. Add one above or inside a project.", dim = true) } }
                }
                items(active, key = { it.id }) { task ->
                    TaskRow(task, projects.firstOrNull { it.id == task.projectId }?.name)
                    Spacer(Modifier.height(8.dp))
                }
                item { EcoSectionLabel("Completed (${completed.size})") }
                items(completed, key = { it.id }) { task ->
                    TaskRow(task, projects.firstOrNull { it.id == task.projectId }?.name)
                    Spacer(Modifier.height(8.dp))
                }
            }

            WorkspaceTab.NOTES -> {
                item {
                    EcoCard {
                        Column {
                            EcoTitle("New note")
                            Spacer(Modifier.height(10.dp))
                            EcoTextField(newNoteTitle, { newNoteTitle = it }, "Title")
                            Spacer(Modifier.height(8.dp))
                            EcoTextField(
                                newNoteBody,
                                { newNoteBody = it },
                                "Write your note…",
                                singleLine = false,
                                minLines = 3,
                            )
                            Spacer(Modifier.height(12.dp))
                            EcoPrimaryButton(
                                "Save note",
                                enabled = newNoteTitle.isNotBlank() || newNoteBody.isNotBlank(),
                            ) {
                                EcosystemStore.addNote(context, "", newNoteTitle, newNoteBody)
                                newNoteTitle = ""
                                newNoteBody = ""
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
                if (notes.isEmpty()) {
                    item {
                        EcoCard {
                            EcoBody(
                                "No workspace notes yet. Research and agent results can be saved here.",
                                dim = true,
                            )
                        }
                    }
                }
                items(notes, key = { it.id }) { note ->
                    EcoCard {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    EcoTitle(note.title)
                                    EcoBody(
                                        "${note.sourceLabel} · ${EcosystemLogic.relativeTime(note.updatedAtEpochMs, now)}",
                                        dim = true,
                                    )
                                }
                                EcoDeleteIcon { deleteNoteId = note.id }
                            }
                            if (note.body.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                EcoBody(note.body.take(600))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            WorkspaceTab.LIBRARY -> {
                item { EcoSectionLabel("Conversations") }
                item {
                    EcoCard {
                        Column {
                            if (recentCommands.isEmpty()) {
                                EcoBody("No recent commands yet — talk to AURA from Home.", dim = true)
                            } else {
                                recentCommands.take(6).forEach { command ->
                                    EcoBody(
                                        "• ${command.text} " +
                                            "(${EcosystemLogic.relativeTime(command.atEpochMs, now)})",
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                }
                item { EcoSectionLabel("Saved research (${research.size})") }
                items(research.take(10), key = { it.id }) { item ->
                    EcoCard {
                        Column {
                            EcoTitle(item.query)
                            EcoBody(
                                "${item.providerLabel} · ${EcosystemLogic.relativeTime(item.createdAtEpochMs, now)}",
                                dim = true,
                            )
                            Spacer(Modifier.height(6.dp))
                            EcoBody(item.answer.take(400))
                            if (item.sources.isNotEmpty()) {
                                Spacer(Modifier.height(6.dp))
                                item.sources.take(4).forEach { EcoBody("• $it", dim = true) }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                item { EcoSectionLabel("Documents (${documents.size})") }
                item {
                    EcoCard {
                        Column {
                            if (documents.isEmpty()) {
                                EcoBody("No documents imported yet.", dim = true)
                            } else {
                                documents.take(6).forEach { doc ->
                                    EcoBody("• ${doc.name} — ${doc.extractNote}", dim = true)
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            EcoButton("Open Knowledge Hub", onClick = onOpenKnowledgeHub)
                        }
                    }
                }
                item { EcoSectionLabel("Creative outputs (${creative.size})") }
                item {
                    EcoCard {
                        Column {
                            if (creative.isEmpty()) {
                                EcoBody("Nothing created yet.", dim = true)
                            } else {
                                creative.take(6).forEach { item ->
                                    EcoBody(
                                        "• ${item.kind.lowercase()} — ${item.prompt.take(70)}",
                                        dim = true,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            EcoButton("Open Creator Studio", onClick = onOpenCreatorStudio)
                        }
                    }
                }
                item { EcoSectionLabel("Workflows (${workflows.size})") }
                item {
                    EcoCard {
                        Column {
                            if (workflows.isEmpty()) {
                                EcoBody("No workflows yet.", dim = true)
                            } else {
                                workflows.take(6).forEach { workflow ->
                                    EcoBody(
                                        "• ${workflow.name} — ${workflow.steps.size} step(s), " +
                                            if (workflow.enabled) "enabled" else "disabled",
                                        dim = true,
                                    )
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            EcoButton("Open Workflow Builder", onClick = onOpenWorkflowBuilder)
                        }
                    }
                }
            }
        }
    }

    deleteProjectId?.let { id ->
        EcoConfirmDialog(
            title = "Delete project?",
            message = "The project is deleted. Its tasks and notes stay in your workspace, unassigned.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                EcosystemStore.deleteProject(context, id)
                deleteProjectId = null
            },
            onDismiss = { deleteProjectId = null },
        )
    }
    deleteNoteId?.let { id ->
        EcoConfirmDialog(
            title = "Delete note?",
            message = "This workspace note will be permanently deleted.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                EcosystemStore.deleteNote(context, id)
                deleteNoteId = null
            },
            onDismiss = { deleteNoteId = null },
        )
    }
}

@Composable
private fun TaskRow(task: EcoTask, projectName: String?) {
    val context = LocalContext.current
    EcoCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (task.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (task.isCompleted) LiquidGlass.AccentGreen else LiquidGlass.InkDim,
                modifier = Modifier
                    .size(22.dp)
                    .clickable {
                        EcosystemStore.setTaskCompleted(context, task.id, !task.isCompleted)
                    },
            )
            Spacer(Modifier.size(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                EcoTitle(task.title)
                if (!projectName.isNullOrBlank()) {
                    EcoBody("Project: $projectName", dim = true)
                }
            }
            EcoDeleteIcon { EcosystemStore.deleteTask(context, task.id) }
        }
    }
}

@Composable
private fun ProjectDetail(
    project: EcoProject,
    projectTasks: List<EcoTask>,
    projectNotes: List<EcoNote>,
    links: List<EcoGraphLink>,
) {
    val context = LocalContext.current
    var taskTitle by remember(project.id) { mutableStateOf("") }
    var noteTitle by remember(project.id) { mutableStateOf("") }
    var noteBody by remember(project.id) { mutableStateOf("") }
    var archived by remember(project.id) { mutableStateOf(project.archived) }

    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            EcoTitle("Archived")
            EcoBody("Hide this project from active work", dim = true)
        }
        AuraSwitch(
            checked = archived,
            onCheckedChange = { value ->
                archived = value
                EcosystemStore.updateProject(context, project.copy(archived = value))
            },
        )
    }

    Spacer(Modifier.height(14.dp))
    EcoTitle("Project tasks")
    Spacer(Modifier.height(8.dp))
    projectTasks.forEach { task ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (task.isCompleted) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (task.isCompleted) LiquidGlass.AccentGreen else LiquidGlass.InkDim,
                modifier = Modifier
                    .size(20.dp)
                    .clickable {
                        EcosystemStore.setTaskCompleted(context, task.id, !task.isCompleted)
                    },
            )
            Spacer(Modifier.size(9.dp))
            EcoBody(task.title, modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
    }
    EcoTextField(taskTitle, { taskTitle = it }, "Add a task to this project")
    Spacer(Modifier.height(8.dp))
    EcoButton("Add task", enabled = taskTitle.isNotBlank()) {
        EcosystemStore.addTask(context, project.id, taskTitle)
        taskTitle = ""
    }

    Spacer(Modifier.height(14.dp))
    EcoTitle("Project notes")
    Spacer(Modifier.height(8.dp))
    projectNotes.forEach { note ->
        EcoBody("• ${note.title}", dim = true)
        Spacer(Modifier.height(4.dp))
    }
    EcoTextField(noteTitle, { noteTitle = it }, "Note title")
    Spacer(Modifier.height(8.dp))
    EcoTextField(noteBody, { noteBody = it }, "Note text", singleLine = false, minLines = 2)
    Spacer(Modifier.height(8.dp))
    EcoButton("Save note", enabled = noteTitle.isNotBlank() || noteBody.isNotBlank()) {
        EcosystemStore.addNote(context, project.id, noteTitle, noteBody)
        noteTitle = ""
        noteBody = ""
    }

    // Knowledge graph: confirmed links + related suggestions (never auto-merged).
    val projectRef = EcoItemRef(EcoItemKind.PROJECT, project.id, project.name, project.description)
    val confirmed = links.filter {
        (it.fromKind == EcoItemKind.PROJECT && it.fromId == project.id) ||
            (it.toKind == EcoItemKind.PROJECT && it.toId == project.id)
    }
    Spacer(Modifier.height(14.dp))
    EcoTitle("Knowledge graph")
    Spacer(Modifier.height(6.dp))
    if (confirmed.isEmpty()) {
        EcoBody("No confirmed links yet.", dim = true)
    } else {
        confirmed.forEach { link ->
            val other = if (link.fromId == project.id) link.toLabel else link.fromLabel
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Link,
                    contentDescription = null,
                    tint = LiquidGlass.InkDim,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.size(8.dp))
                EcoBody("$other (${link.relation})", modifier = Modifier.weight(1f))
                EcoDeleteIcon { EcosystemStore.deleteLink(context, link.id) }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
    val related = remember(project.id, links.size) {
        EcosystemLogic.relatedTo(projectRef, EcosystemStore.allItemRefs())
    }
    if (related.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        EcoBody("Related suggestions — tap Link only if it is really related:", dim = true)
        Spacer(Modifier.height(6.dp))
        related.forEach { (item, score) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    EcoBody(item.label)
                    EcoBody("${item.kind} · ${(score * 100).toInt()}% similar", dim = true)
                }
                EcoButton("Link") {
                    EcosystemStore.addLink(context, projectRef, item)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
