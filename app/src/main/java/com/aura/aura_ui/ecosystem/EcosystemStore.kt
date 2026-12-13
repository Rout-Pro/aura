package com.aura.aura_ui.ecosystem

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.serializer
import java.io.File
import java.util.UUID

/**
 * Persistence for the AURA 4.0 ecosystem layer.
 *
 * A brand-new encrypted store ("aura_ecosystem_data") following the existing
 * [EncryptedJsonStore] pattern — existing memory/notes/tasks data is never
 * read or written here, so there is no migration and nothing to destroy.
 * Hydrated lazily the first time an ecosystem screen opens; nothing runs at
 * app start. Caps keep the store small on a 6 GB phone.
 */
object EcosystemStore {
    private const val STORE_NAME = "aura_ecosystem_data"

    private const val KEY_PROJECTS = "projects"
    private const val KEY_TASKS = "tasks"
    private const val KEY_NOTES = "notes"
    private const val KEY_RESEARCH = "research"
    private const val KEY_CREATIVE = "creative"
    private const val KEY_DOCUMENTS = "documents"
    private const val KEY_WORKFLOWS = "workflows"
    private const val KEY_RUNS = "workflow_runs"
    private const val KEY_LINKS = "graph_links"
    private const val KEY_AUDIT = "audit"

    const val MAX_PROJECTS = 100
    const val MAX_TASKS = 500
    const val MAX_NOTES = 300
    const val MAX_RESEARCH = 100
    const val MAX_CREATIVE = 200
    const val MAX_DOCUMENTS = 60
    const val MAX_WORKFLOWS = 60
    const val MAX_RUNS = 100
    const val MAX_LINKS = 300
    const val MAX_AUDIT = 200
    const val MAX_DOC_TEXT_CHARS = 120_000

    private val _projects = MutableStateFlow<List<EcoProject>>(emptyList())
    val projects: StateFlow<List<EcoProject>> = _projects.asStateFlow()

    private val _tasks = MutableStateFlow<List<EcoTask>>(emptyList())
    val tasks: StateFlow<List<EcoTask>> = _tasks.asStateFlow()

    private val _notes = MutableStateFlow<List<EcoNote>>(emptyList())
    val notes: StateFlow<List<EcoNote>> = _notes.asStateFlow()

    private val _research = MutableStateFlow<List<EcoResearch>>(emptyList())
    val research: StateFlow<List<EcoResearch>> = _research.asStateFlow()

    private val _creative = MutableStateFlow<List<EcoCreative>>(emptyList())
    val creative: StateFlow<List<EcoCreative>> = _creative.asStateFlow()

    private val _documents = MutableStateFlow<List<EcoDocument>>(emptyList())
    val documents: StateFlow<List<EcoDocument>> = _documents.asStateFlow()

    private val _workflows = MutableStateFlow<List<EcoWorkflow>>(emptyList())
    val workflows: StateFlow<List<EcoWorkflow>> = _workflows.asStateFlow()

    private val _runs = MutableStateFlow<List<WorkflowRun>>(emptyList())
    val runs: StateFlow<List<WorkflowRun>> = _runs.asStateFlow()

    private val _links = MutableStateFlow<List<EcoGraphLink>>(emptyList())
    val links: StateFlow<List<EcoGraphLink>> = _links.asStateFlow()

    private val _audit = MutableStateFlow<List<EcoAuditEntry>>(emptyList())
    val audit: StateFlow<List<EcoAuditEntry>> = _audit.asStateFlow()

    /** False only on a ROM with a broken keystore — the UI warns, like ProviderKeyStore. */
    @Volatile
    var isEncrypted: Boolean = true
        private set

    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val store = dataStore(context)
        isEncrypted = store.isEncrypted
        _projects.value = store.read(KEY_PROJECTS, serializer<EcoProject>())
        _tasks.value = store.read(KEY_TASKS, serializer<EcoTask>())
        _notes.value = store.read(KEY_NOTES, serializer<EcoNote>())
        _research.value = store.read(KEY_RESEARCH, serializer<EcoResearch>())
        _creative.value = store.read(KEY_CREATIVE, serializer<EcoCreative>())
        _documents.value = store.read(KEY_DOCUMENTS, serializer<EcoDocument>())
        _workflows.value = store.read(KEY_WORKFLOWS, serializer<EcoWorkflow>())
        val loadedRuns = store.read(KEY_RUNS, serializer<WorkflowRun>())
        _runs.value = EcosystemLogic.recoverInterruptedRuns(
            loadedRuns, System.currentTimeMillis(),
        )
        if (_runs.value != loadedRuns) {
            persist(context, KEY_RUNS, _runs.value, serializer<WorkflowRun>())
        }
        _links.value = store.read(KEY_LINKS, serializer<EcoGraphLink>())
        _audit.value = store.read(KEY_AUDIT, serializer<EcoAuditEntry>())
        // Set only after every read succeeded: latching the flag first
        // would leave the store permanently empty if a read threw, and
        // the next write would overwrite real data with that emptiness.
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(context.applicationContext, STORE_NAME)

    /** App-private folder for generated images / imported image copies. */
    fun filesDir(context: Context): File =
        File(context.applicationContext.filesDir, "ecosystem").apply { mkdirs() }

    fun newId(): String = UUID.randomUUID().toString()

    // ── Projects ───────────────────────────────────────────────────────────

    @Synchronized
    fun addProject(context: Context, name: String, description: String): EcoProject? {
        val clean = name.trim()
        if (clean.isBlank()) return null
        hydrate(context)
        val now = System.currentTimeMillis()
        val project = EcoProject(newId(), clean, description.trim(), now, now)
        _projects.value = (listOf(project) + _projects.value).take(MAX_PROJECTS)
        persist(context, KEY_PROJECTS, _projects.value, serializer<EcoProject>())
        audit(context, "Workspace", "Project created", clean)
        return project
    }

    @Synchronized
    fun updateProject(context: Context, project: EcoProject) {
        hydrate(context)
        _projects.value = _projects.value.map {
            if (it.id == project.id) project.copy(lastActivityEpochMs = System.currentTimeMillis()) else it
        }
        persist(context, KEY_PROJECTS, _projects.value, serializer<EcoProject>())
    }

    /** Deletes the project only; its tasks/notes keep existing, unassigned. */
    @Synchronized
    fun deleteProject(context: Context, id: String) {
        hydrate(context)
        val name = _projects.value.firstOrNull { it.id == id }?.name ?: return
        _projects.value = _projects.value.filterNot { it.id == id }
        _tasks.value = _tasks.value.map { if (it.projectId == id) it.copy(projectId = "") else it }
        _notes.value = _notes.value.map { if (it.projectId == id) it.copy(projectId = "") else it }
        persist(context, KEY_PROJECTS, _projects.value, serializer<EcoProject>())
        persist(context, KEY_TASKS, _tasks.value, serializer<EcoTask>())
        persist(context, KEY_NOTES, _notes.value, serializer<EcoNote>())
        audit(context, "Workspace", "Project deleted", name)
    }

    private fun touchProject(context: Context, projectId: String) {
        if (projectId.isBlank()) return
        _projects.value = _projects.value.map {
            if (it.id == projectId) it.copy(lastActivityEpochMs = System.currentTimeMillis()) else it
        }
        persist(context, KEY_PROJECTS, _projects.value, serializer<EcoProject>())
    }

    // ── Tasks ──────────────────────────────────────────────────────────────

    @Synchronized
    fun addTask(context: Context, projectId: String, title: String): EcoTask? {
        val clean = title.trim()
        if (clean.isBlank()) return null
        hydrate(context)
        val task = EcoTask(newId(), projectId, clean, EcoTaskStatus.ACTIVE.name, System.currentTimeMillis())
        _tasks.value = (listOf(task) + _tasks.value).take(MAX_TASKS)
        persist(context, KEY_TASKS, _tasks.value, serializer<EcoTask>())
        touchProject(context, projectId)
        return task
    }

    @Synchronized
    fun setTaskCompleted(context: Context, id: String, completed: Boolean) {
        hydrate(context)
        _tasks.value = _tasks.value.map {
            if (it.id == id) {
                it.copy(
                    status = if (completed) EcoTaskStatus.COMPLETED.name else EcoTaskStatus.ACTIVE.name,
                    completedAtEpochMs = if (completed) System.currentTimeMillis() else 0L,
                )
            } else {
                it
            }
        }
        persist(context, KEY_TASKS, _tasks.value, serializer<EcoTask>())
    }

    @Synchronized
    fun deleteTask(context: Context, id: String) {
        hydrate(context)
        _tasks.value = _tasks.value.filterNot { it.id == id }
        persist(context, KEY_TASKS, _tasks.value, serializer<EcoTask>())
    }

    // ── Notes ──────────────────────────────────────────────────────────────

    @Synchronized
    fun addNote(
        context: Context,
        projectId: String,
        title: String,
        body: String,
        sourceLabel: String = "Written by you",
    ): EcoNote? {
        if (title.isBlank() && body.isBlank()) return null
        hydrate(context)
        val now = System.currentTimeMillis()
        val note = EcoNote(
            newId(), projectId,
            title.trim().ifBlank { body.trim().take(48) },
            body.trim(), sourceLabel, now, now,
        )
        _notes.value = (listOf(note) + _notes.value).take(MAX_NOTES)
        persist(context, KEY_NOTES, _notes.value, serializer<EcoNote>())
        touchProject(context, projectId)
        audit(context, "Workspace", "Note saved", note.title)
        return note
    }

    @Synchronized
    fun deleteNote(context: Context, id: String) {
        hydrate(context)
        _notes.value = _notes.value.filterNot { it.id == id }
        persist(context, KEY_NOTES, _notes.value, serializer<EcoNote>())
    }

    // ── Research / Creative ────────────────────────────────────────────────

    @Synchronized
    fun addResearch(context: Context, item: EcoResearch) {
        hydrate(context)
        _research.value = (listOf(item) + _research.value).take(MAX_RESEARCH)
        persist(context, KEY_RESEARCH, _research.value, serializer<EcoResearch>())
        touchProject(context, item.projectId)
    }

    @Synchronized
    fun deleteResearch(context: Context, id: String) {
        hydrate(context)
        _research.value = _research.value.filterNot { it.id == id }
        persist(context, KEY_RESEARCH, _research.value, serializer<EcoResearch>())
    }

    @Synchronized
    fun addCreative(context: Context, item: EcoCreative) {
        hydrate(context)
        _creative.value = (listOf(item) + _creative.value).take(MAX_CREATIVE)
        persist(context, KEY_CREATIVE, _creative.value, serializer<EcoCreative>())
        touchProject(context, item.projectId)
    }

    @Synchronized
    fun deleteCreative(context: Context, id: String) {
        hydrate(context)
        _creative.value.firstOrNull { it.id == id }?.filePath
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { File(it).delete() } }
        _creative.value = _creative.value.filterNot { it.id == id }
        persist(context, KEY_CREATIVE, _creative.value, serializer<EcoCreative>())
    }

    // ── Documents ──────────────────────────────────────────────────────────

    @Synchronized
    fun addDocument(context: Context, document: EcoDocument) {
        hydrate(context)
        _documents.value = (listOf(document) + _documents.value).take(MAX_DOCUMENTS)
        persist(context, KEY_DOCUMENTS, _documents.value, serializer<EcoDocument>())
        touchProject(context, document.projectId)
        audit(context, "Knowledge Hub", "Document imported", document.name)
    }

    @Synchronized
    fun deleteDocument(context: Context, id: String) {
        hydrate(context)
        val doc = _documents.value.firstOrNull { it.id == id } ?: return
        doc.filePath.takeIf { it.isNotBlank() }?.let { runCatching { File(it).delete() } }
        _documents.value = _documents.value.filterNot { it.id == id }
        persist(context, KEY_DOCUMENTS, _documents.value, serializer<EcoDocument>())
        audit(context, "Knowledge Hub", "Document deleted", doc.name)
    }

    // ── Workflows / runs ───────────────────────────────────────────────────

    @Synchronized
    fun saveWorkflow(context: Context, workflow: EcoWorkflow) {
        hydrate(context)
        val updated = workflow.copy(updatedAtEpochMs = System.currentTimeMillis())
        _workflows.value = if (_workflows.value.any { it.id == workflow.id }) {
            _workflows.value.map { if (it.id == workflow.id) updated else it }
        } else {
            (listOf(updated) + _workflows.value).take(MAX_WORKFLOWS)
        }
        persist(context, KEY_WORKFLOWS, _workflows.value, serializer<EcoWorkflow>())
    }

    @Synchronized
    fun duplicateWorkflow(context: Context, id: String): EcoWorkflow? {
        hydrate(context)
        val source = _workflows.value.firstOrNull { it.id == id } ?: return null
        val now = System.currentTimeMillis()
        val copy = source.copy(
            id = newId(),
            name = source.name + " (copy)",
            steps = source.steps.map { it.copy(id = newId()) },
            createdAtEpochMs = now,
            updatedAtEpochMs = now,
        )
        _workflows.value = (listOf(copy) + _workflows.value).take(MAX_WORKFLOWS)
        persist(context, KEY_WORKFLOWS, _workflows.value, serializer<EcoWorkflow>())
        return copy
    }

    @Synchronized
    fun deleteWorkflow(context: Context, id: String) {
        hydrate(context)
        _workflows.value = _workflows.value.filterNot { it.id == id }
        persist(context, KEY_WORKFLOWS, _workflows.value, serializer<EcoWorkflow>())
    }

    @Synchronized
    fun saveRun(context: Context, run: WorkflowRun) {
        hydrate(context)
        _runs.value = if (_runs.value.any { it.id == run.id }) {
            _runs.value.map { if (it.id == run.id) run else it }
        } else {
            (listOf(run) + _runs.value).take(MAX_RUNS)
        }
        persist(context, KEY_RUNS, _runs.value, serializer<WorkflowRun>())
    }

    // ── Knowledge graph links ──────────────────────────────────────────────

    @Synchronized
    fun addLink(context: Context, from: EcoItemRef, to: EcoItemRef, relation: String = "related"): Boolean {
        hydrate(context)
        val exists = _links.value.any {
            (it.fromKind == from.kind && it.fromId == from.id && it.toKind == to.kind && it.toId == to.id) ||
                (it.fromKind == to.kind && it.fromId == to.id && it.toKind == from.kind && it.toId == from.id)
        }
        if (exists) return false
        val link = EcoGraphLink(
            newId(), from.kind, from.id, from.label,
            to.kind, to.id, to.label, relation, System.currentTimeMillis(),
        )
        _links.value = (listOf(link) + _links.value).take(MAX_LINKS)
        persist(context, KEY_LINKS, _links.value, serializer<EcoGraphLink>())
        return true
    }

    @Synchronized
    fun deleteLink(context: Context, id: String) {
        hydrate(context)
        _links.value = _links.value.filterNot { it.id == id }
        persist(context, KEY_LINKS, _links.value, serializer<EcoGraphLink>())
    }

    // ── Audit ──────────────────────────────────────────────────────────────

    @Synchronized
    fun audit(context: Context, actor: String, action: String, detail: String = "", outcome: String = "ok") {
        hydrate(context)
        val entry = EcoAuditEntry(newId(), System.currentTimeMillis(), actor, action, detail.take(160), outcome)
        _audit.value = (listOf(entry) + _audit.value).take(MAX_AUDIT)
        persist(context, KEY_AUDIT, _audit.value, serializer<EcoAuditEntry>())
    }

    // ── Cross-item views ───────────────────────────────────────────────────

    /** Every workspace item as a graph/search reference. */
    fun allItemRefs(): List<EcoItemRef> = buildList {
        _projects.value.forEach { add(EcoItemRef(EcoItemKind.PROJECT, it.id, it.name, it.description)) }
        _tasks.value.forEach { add(EcoItemRef(EcoItemKind.TASK, it.id, it.title)) }
        _notes.value.forEach { add(EcoItemRef(EcoItemKind.NOTE, it.id, it.title, it.body.take(200))) }
        _research.value.forEach { add(EcoItemRef(EcoItemKind.RESEARCH, it.id, it.query, it.answer.take(200))) }
        _documents.value.forEach { add(EcoItemRef(EcoItemKind.DOCUMENT, it.id, it.name, it.text.take(200))) }
        _creative.value.forEach {
            add(EcoItemRef(EcoItemKind.CREATIVE, it.id, it.prompt.take(60), it.output.take(200)))
        }
        _workflows.value.forEach { add(EcoItemRef(EcoItemKind.WORKFLOW, it.id, it.name, it.description)) }
    }

    private fun <T> persist(
        context: Context,
        key: String,
        list: List<T>,
        serializer: kotlinx.serialization.KSerializer<T>,
    ) {
        dataStore(context).write(key, list, serializer)
    }
}
