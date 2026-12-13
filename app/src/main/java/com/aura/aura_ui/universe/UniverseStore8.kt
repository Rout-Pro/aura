package com.aura.aura_ui.universe

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.serializer

// ============================================================================
// AURA 8.0 (v9) — persistence for the universe package.
//
// A brand-new encrypted store ("aura_universe8_data") following the existing
// EncryptedJsonStore pattern used by EcosystemStore. Existing data (memory,
// ecosystem, intelligence) is never read or written here — no migration,
// nothing to destroy. Hydrated lazily by whichever screen/coordinator first
// needs it; nothing runs at app start. Caps keep the store small.
// ============================================================================

object UniverseStore8 {
    private const val STORE_NAME = "aura_universe8_data"

    private const val KEY_SCENARIOS = "scenarios"
    private const val KEY_SIM_HISTORY = "simulation_history"
    private const val KEY_TWIN_NODES = "twin_nodes"
    private const val KEY_TWIN_EDGES = "twin_edges"
    private const val KEY_PROJECT_PLANS = "project_plans"
    private const val KEY_SECURITY_EVENTS = "security_events"
    private const val KEY_SESSIONS = "sessions"
    private const val KEY_CREATION_IDEAS = "creation_ideas"

    const val MAX_SCENARIOS = 100
    const val MAX_SIM_HISTORY = ScenarioRepository8.MAX_HISTORY
    const val MAX_TWIN_NODES = 200
    const val MAX_TWIN_EDGES = 400
    const val MAX_PROJECT_PLANS = 50
    const val MAX_SECURITY_EVENTS = 500
    const val MAX_SESSIONS = 50
    const val MAX_CREATION_IDEAS = 100

    private var hydrated = false

    /** True when at-rest encryption is actually active (UI can warn if not). */
    var isEncrypted: Boolean = true
        private set

    private val _scenarios = MutableStateFlow<List<Scenario8>>(emptyList())
    val scenarios: StateFlow<List<Scenario8>> = _scenarios.asStateFlow()

    private val _simHistory = MutableStateFlow<List<SimulationRun8>>(emptyList())
    val simHistory: StateFlow<List<SimulationRun8>> = _simHistory.asStateFlow()

    private val _twinNodes = MutableStateFlow<List<TwinNode8>>(emptyList())
    val twinNodes: StateFlow<List<TwinNode8>> = _twinNodes.asStateFlow()

    private val _twinEdges = MutableStateFlow<List<TwinEdge8>>(emptyList())
    val twinEdges: StateFlow<List<TwinEdge8>> = _twinEdges.asStateFlow()

    private val _projectPlans = MutableStateFlow<List<ProjectPlan8>>(emptyList())
    val projectPlans: StateFlow<List<ProjectPlan8>> = _projectPlans.asStateFlow()

    private val _securityEvents = MutableStateFlow<List<SecurityEvent8>>(emptyList())
    val securityEvents: StateFlow<List<SecurityEvent8>> = _securityEvents.asStateFlow()

    private val _sessions = MutableStateFlow<List<Session8>>(emptyList())
    val sessions: StateFlow<List<Session8>> = _sessions.asStateFlow()

    private val _creationIdeas = MutableStateFlow<List<CreationIdea8>>(emptyList())
    val creationIdeas: StateFlow<List<CreationIdea8>> = _creationIdeas.asStateFlow()

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val store = dataStore(context)
        isEncrypted = store.isEncrypted
        _scenarios.value = store.read(KEY_SCENARIOS, serializer<Scenario8>())
        _simHistory.value = store.read(KEY_SIM_HISTORY, serializer<SimulationRun8>())
        _twinNodes.value = store.read(KEY_TWIN_NODES, serializer<TwinNode8>())
        _twinEdges.value = store.read(KEY_TWIN_EDGES, serializer<TwinEdge8>())
        _projectPlans.value = store.read(KEY_PROJECT_PLANS, serializer<ProjectPlan8>())
        _securityEvents.value = store.read(KEY_SECURITY_EVENTS, serializer<SecurityEvent8>())
        _sessions.value = store.read(KEY_SESSIONS, serializer<Session8>())
        _creationIdeas.value = store.read(KEY_CREATION_IDEAS, serializer<CreationIdea8>())
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(context.applicationContext, STORE_NAME)

    // ── Scenarios + simulation history ─────────────────────────────────────

    /** Ready-to-use repository seeded from persisted state. */
    fun scenarioRepository(context: Context): ScenarioRepository8 {
        hydrate(context)
        return ScenarioRepository8(_scenarios.value, _simHistory.value)
    }

    @Synchronized
    fun saveScenarios(context: Context, repository: ScenarioRepository8) {
        hydrate(context)
        _scenarios.value = repository.all().take(MAX_SCENARIOS)
        _simHistory.value = repository.history().take(MAX_SIM_HISTORY)
        persist(context, KEY_SCENARIOS, _scenarios.value, serializer<Scenario8>())
        persist(context, KEY_SIM_HISTORY, _simHistory.value, serializer<SimulationRun8>())
    }

    // ── Digital twin ────────────────────────────────────────────────────────

    @Synchronized
    fun saveTwin(context: Context, nodes: List<TwinNode8>, edges: List<TwinEdge8>) {
        hydrate(context)
        _twinNodes.value = nodes.take(MAX_TWIN_NODES)
        _twinEdges.value = edges.take(MAX_TWIN_EDGES)
        persist(context, KEY_TWIN_NODES, _twinNodes.value, serializer<TwinNode8>())
        persist(context, KEY_TWIN_EDGES, _twinEdges.value, serializer<TwinEdge8>())
    }

    // ── Project plans ───────────────────────────────────────────────────────

    @Synchronized
    fun upsertProjectPlan(context: Context, plan: ProjectPlan8) {
        hydrate(context)
        val existing = _projectPlans.value.filter { it.id != plan.id }
        _projectPlans.value = (listOf(plan) + existing).take(MAX_PROJECT_PLANS)
        persist(context, KEY_PROJECT_PLANS, _projectPlans.value, serializer<ProjectPlan8>())
    }

    @Synchronized
    fun deleteProjectPlan(context: Context, id: String) {
        hydrate(context)
        _projectPlans.value = _projectPlans.value.filter { it.id != id }
        persist(context, KEY_PROJECT_PLANS, _projectPlans.value, serializer<ProjectPlan8>())
    }

    // ── Security events + sessions ──────────────────────────────────────────

    @Synchronized
    fun recordSecurityEvent(context: Context, event: SecurityEvent8) {
        hydrate(context)
        _securityEvents.value = (_securityEvents.value + event).takeLast(MAX_SECURITY_EVENTS)
        persist(context, KEY_SECURITY_EVENTS, _securityEvents.value, serializer<SecurityEvent8>())
    }

    @Synchronized
    fun saveSessions(context: Context, sessions: List<Session8>) {
        hydrate(context)
        _sessions.value = sessions.take(MAX_SESSIONS)
        persist(context, KEY_SESSIONS, _sessions.value, serializer<Session8>())
    }

    // ── Creation ideas (files themselves live in CreationFiles8 folders) ───

    @Synchronized
    fun upsertCreationIdea(context: Context, idea: CreationIdea8) {
        hydrate(context)
        val existing = _creationIdeas.value.filter { it.id != idea.id }
        _creationIdeas.value = (listOf(idea) + existing).take(MAX_CREATION_IDEAS)
        persist(context, KEY_CREATION_IDEAS, _creationIdeas.value, serializer<CreationIdea8>())
    }

    @Synchronized
    fun deleteCreationIdea(context: Context, id: String) {
        hydrate(context)
        _creationIdeas.value = _creationIdeas.value.filter { it.id != id }
        persist(context, KEY_CREATION_IDEAS, _creationIdeas.value, serializer<CreationIdea8>())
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
