package com.aura.aura_ui.workspace6

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import com.aura.aura_ui.ecosystem.EcosystemAi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.serializer
import java.util.UUID

/**
 * Persistence for the Workspace 6.0 layer.
 *
 * A brand-new encrypted store ("aura_workspace6_data", fail-closed like the
 * other PII stores) following the existing [EncryptedJsonStore] pattern.
 * Existing ecosystem / intelligence / memory data is never read or written
 * here — plans and memories only REFERENCE EcoProject ids — so there is no
 * migration and nothing existing can be destroyed. Hydrated lazily by
 * whoever first opens a Workspace 6.0 surface; nothing runs at app start.
 *
 * Wiring note for the coordinator: call [hydrate] before reading the flows
 * (e.g. when the workspace screen opens). No existing file was modified by
 * this layer; navigation/UI hookup is intentionally left to the coordinator.
 */
object Workspace6Store {
    private const val STORE_NAME = "aura_workspace6_data"

    private const val KEY_PLANS = "project_plans"
    private const val KEY_MEMORIES = "memory6"
    private const val KEY_CREATOR_PROJECTS = "creator_projects"
    private const val KEY_GENERATIONS = "generations"
    private const val KEY_USAGE = "usage_counters"
    private const val KEY_HEALTH = "provider_health"

    const val MAX_PLANS = 100
    const val MAX_MEMORIES = 1000
    const val MAX_CREATOR_PROJECTS = 100
    const val MAX_GENERATIONS = 300

    private val _plans = MutableStateFlow<List<ProjectPlan>>(emptyList())
    val plans: StateFlow<List<ProjectPlan>> = _plans.asStateFlow()

    private val _memories = MutableStateFlow<List<Memory6Entry>>(emptyList())
    val memories: StateFlow<List<Memory6Entry>> = _memories.asStateFlow()

    private val _creatorProjects = MutableStateFlow<List<CreatorProject>>(emptyList())
    val creatorProjects: StateFlow<List<CreatorProject>> = _creatorProjects.asStateFlow()

    private val _generations = MutableStateFlow<List<GenerationRecord>>(emptyList())
    val generations: StateFlow<List<GenerationRecord>> = _generations.asStateFlow()

    private val _usage = MutableStateFlow<List<UsageCounter>>(emptyList())
    val usage: StateFlow<List<UsageCounter>> = _usage.asStateFlow()

    private val _health = MutableStateFlow<List<ProviderHealth>>(emptyList())
    val health: StateFlow<List<ProviderHealth>> = _health.asStateFlow()

    /** False only on a ROM with a broken keystore — the UI should warn. */
    @Volatile
    var isEncrypted: Boolean = true
        private set

    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val store = dataStore(context)
        isEncrypted = store.isEncrypted
        _plans.value = store.read(KEY_PLANS, serializer<ProjectPlan>())
        _memories.value = store.read(KEY_MEMORIES, serializer<Memory6Entry>())
        _creatorProjects.value = store.read(KEY_CREATOR_PROJECTS, serializer<CreatorProject>())
        _generations.value = store.read(KEY_GENERATIONS, serializer<GenerationRecord>())
        _usage.value = store.read(KEY_USAGE, serializer<UsageCounter>())
        _health.value = store.read(KEY_HEALTH, serializer<ProviderHealth>())
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(
            context.applicationContext,
            STORE_NAME,
            failClosedWhenUnencrypted = true,
        )

    fun newId(): String = UUID.randomUUID().toString()

    // ── Project plans ───────────────────────────────────────────────────────

    @Synchronized
    fun savePlan(context: Context, plan: ProjectPlan) {
        hydrate(context)
        val existing = _plans.value
        _plans.value = if (existing.any { it.id == plan.id }) {
            existing.map { if (it.id == plan.id) plan else it }
        } else {
            (existing + plan).takeLast(MAX_PLANS)
        }
        dataStore(context).write(KEY_PLANS, _plans.value, serializer<ProjectPlan>())
    }

    @Synchronized
    fun deletePlan(context: Context, id: String) {
        hydrate(context)
        _plans.value = _plans.value.filterNot { it.id == id }
        dataStore(context).write(KEY_PLANS, _plans.value, serializer<ProjectPlan>())
    }

    fun planForProject(projectId: String): ProjectPlan? =
        _plans.value.firstOrNull { it.projectId == projectId && projectId.isNotEmpty() }

    // ── Memory 6.0 ──────────────────────────────────────────────────────────

    /**
     * Add through the [Memory6.checkAdd] gate: secrets are refused and
     * near-duplicates are reported, never silently stored or merged.
     */
    @Synchronized
    fun addMemory(context: Context, entry: Memory6Entry): Memory6.AddResult {
        hydrate(context)
        val result = Memory6.checkAdd(entry, _memories.value)
        if (result is Memory6.AddResult.Added) {
            _memories.value = (_memories.value + result.entry).takeLast(MAX_MEMORIES)
            persistMemories(context)
        }
        return result
    }

    @Synchronized
    fun saveMemory(context: Context, entry: Memory6Entry): Memory6.CorrectResult {
        hydrate(context)
        // Re-run the secret gate on every save, corrections included.
        val assessment = SecretGuard.assess(entry.title + "\n" + entry.body)
        if (assessment.verdict == SecretGuard.Verdict.REFUSE) {
            return Memory6.CorrectResult.Refused(assessment.reason)
        }
        _memories.value = if (_memories.value.any { it.id == entry.id }) {
            _memories.value.map { if (it.id == entry.id) entry else it }
        } else {
            (_memories.value + entry).takeLast(MAX_MEMORIES)
        }
        persistMemories(context)
        val warning = if (assessment.verdict == SecretGuard.Verdict.WARN) assessment.reason else ""
        return Memory6.CorrectResult.Corrected(entry, warning)
    }

    @Synchronized
    fun deleteMemory(context: Context, id: String) {
        hydrate(context)
        _memories.value = _memories.value.filterNot { it.id == id }
        persistMemories(context)
    }

    /** Purge expired temporary entries; returns how many were removed. */
    @Synchronized
    fun purgeExpiredMemories(context: Context, nowEpochMs: Long): Int {
        hydrate(context)
        val (kept, expired) = Memory6.purgeExpired(_memories.value, nowEpochMs)
        if (expired.isNotEmpty()) {
            _memories.value = kept
            persistMemories(context)
        }
        return expired.size
    }

    fun exportMemoriesJson(): Memory6.ExportResult = Memory6.exportJson(_memories.value)

    @Synchronized
    fun importMemoriesJson(
        context: Context,
        raw: String,
        nowEpochMs: Long,
    ): Memory6.ImportResult {
        hydrate(context)
        val result = Memory6.importJson(raw, _memories.value, nowEpochMs)
        if (result.imported.isNotEmpty()) {
            _memories.value = (_memories.value + result.imported).takeLast(MAX_MEMORIES)
            persistMemories(context)
        }
        return result
    }

    private fun persistMemories(context: Context) {
        dataStore(context).write(KEY_MEMORIES, _memories.value, serializer<Memory6Entry>())
    }

    // ── Creator projects / generations ──────────────────────────────────────

    @Synchronized
    fun saveCreatorProject(context: Context, project: CreatorProject) {
        hydrate(context)
        _creatorProjects.value = if (_creatorProjects.value.any { it.id == project.id }) {
            _creatorProjects.value.map { if (it.id == project.id) project else it }
        } else {
            (_creatorProjects.value + project).takeLast(MAX_CREATOR_PROJECTS)
        }
        dataStore(context).write(
            KEY_CREATOR_PROJECTS, _creatorProjects.value, serializer<CreatorProject>(),
        )
    }

    @Synchronized
    fun deleteCreatorProject(context: Context, id: String) {
        hydrate(context)
        _creatorProjects.value = _creatorProjects.value.filterNot { it.id == id }
        dataStore(context).write(
            KEY_CREATOR_PROJECTS, _creatorProjects.value, serializer<CreatorProject>(),
        )
    }

    @Synchronized
    fun saveGeneration(context: Context, record: GenerationRecord) {
        hydrate(context)
        _generations.value = if (_generations.value.any { it.id == record.id }) {
            _generations.value.map { if (it.id == record.id) record else it }
        } else {
            (_generations.value + record).takeLast(MAX_GENERATIONS)
        }
        dataStore(context).write(KEY_GENERATIONS, _generations.value, serializer<GenerationRecord>())
    }

    // ── Model router: usage + health ────────────────────────────────────────

    @Synchronized
    fun recordUsage(
        context: Context,
        providerId: String,
        task: RouterTask,
        success: Boolean,
        latencyMs: Long,
        nowEpochMs: Long,
    ) {
        hydrate(context)
        _usage.value = ModelRouter6.recordUsage(
            _usage.value, providerId, task, success, latencyMs, nowEpochMs,
        )
        dataStore(context).write(KEY_USAGE, _usage.value, serializer<UsageCounter>())
    }

    @Synchronized
    fun recordHealth(context: Context, health: ProviderHealth) {
        hydrate(context)
        _health.value = _health.value.filterNot { it.providerId == health.providerId } + health
        dataStore(context).write(KEY_HEALTH, _health.value, serializer<ProviderHealth>())
    }

    /**
     * Route using live provider configuration from the existing layer.
     * Keys are never touched here — only configured/not-configured status.
     */
    fun routeFor(
        context: Context,
        request: ModelRouter6.RouteRequest,
        nowEpochMs: Long,
    ): ModelRouter6.RouteDecision {
        hydrate(context)
        val providers = ModelRouter6.fromProviderStatuses(EcosystemAi.providerStatuses(context))
        return ModelRouter6.route(
            providers = providers,
            health = _health.value.associateBy { it.providerId },
            request = request,
            nowEpochMs = nowEpochMs,
        )
    }
}
