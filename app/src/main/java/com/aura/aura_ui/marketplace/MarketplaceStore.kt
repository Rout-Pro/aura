package com.aura.aura_ui.marketplace

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.serializer
import java.util.UUID

/**
 * Persistence for the AURA 7.0 marketplace layer.
 *
 * A brand-new encrypted store ("aura_marketplace_data") following the
 * existing [EncryptedJsonStore] pattern — existing memory/notes/tasks/
 * ecosystem data is never read or written here, so there is no migration
 * and nothing to destroy. Hydrated lazily the first time a marketplace
 * screen opens; nothing runs at app start. Caps keep the store small.
 *
 * Integration states are passed through [IntegrationHub.sanitise] on load,
 * so a stored/imported state can never claim Working without a recorded
 * successful connection test.
 */
object MarketplaceStore {
    private const val STORE_NAME = "aura_marketplace_data"

    private const val KEY_AGENT_STATES = "agent_states"
    private const val KEY_CUSTOM_AGENTS = "custom_agents"
    private const val KEY_ACTIVITY = "activity"
    private const val KEY_INTEGRATIONS = "integrations"
    private const val KEY_ROUTINES = "routines"
    private const val KEY_TEMPLATES = "templates"

    const val MAX_TEMPLATES = 60

    private val _agentStates = MutableStateFlow<List<AgentUserState>>(emptyList())
    val agentStates: StateFlow<List<AgentUserState>> = _agentStates.asStateFlow()

    private val _customAgents = MutableStateFlow<List<CustomAgentProfile>>(emptyList())
    val customAgents: StateFlow<List<CustomAgentProfile>> = _customAgents.asStateFlow()

    private val _activity = MutableStateFlow<List<AgentActivityEntry>>(emptyList())
    val activity: StateFlow<List<AgentActivityEntry>> = _activity.asStateFlow()

    private val _integrations = MutableStateFlow<List<IntegrationState>>(emptyList())
    val integrations: StateFlow<List<IntegrationState>> = _integrations.asStateFlow()

    private val _routines = MutableStateFlow<List<RoutineState>>(emptyList())
    val routines: StateFlow<List<RoutineState>> = _routines.asStateFlow()

    private val _templates = MutableStateFlow<List<WorkflowTemplate>>(emptyList())
    val templates: StateFlow<List<WorkflowTemplate>> = _templates.asStateFlow()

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
        _agentStates.value = store.read(KEY_AGENT_STATES, serializer<AgentUserState>())
        _customAgents.value = store.read(KEY_CUSTOM_AGENTS, serializer<CustomAgentProfile>())
            .take(AgentCatalog.MAX_CUSTOM_AGENTS)
        _activity.value = store.read(KEY_ACTIVITY, serializer<AgentActivityEntry>())
            .take(AgentCatalog.MAX_ACTIVITY_ENTRIES)
        _integrations.value = store.read(KEY_INTEGRATIONS, serializer<IntegrationState>())
            .map { IntegrationHub.sanitise(it) }
        _routines.value = store.read(KEY_ROUTINES, serializer<RoutineState>())
        _templates.value = store.read(KEY_TEMPLATES, serializer<WorkflowTemplate>())
            .take(MAX_TEMPLATES)
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(context.applicationContext, STORE_NAME)

    fun newId(): String = UUID.randomUUID().toString()

    private fun logActivity(
        context: Context,
        agentId: String,
        agentName: String,
        kind: AgentActivityKind,
        detail: String,
    ) {
        val entry = AgentActivityEntry(
            id = newId(),
            atEpochMs = System.currentTimeMillis(),
            agentId = agentId,
            agentName = agentName,
            kind = kind.name,
            detail = detail,
        )
        _activity.value = AgentCatalog.appendActivity(_activity.value, entry)
        dataStore(context).write(KEY_ACTIVITY, _activity.value, serializer<AgentActivityEntry>())
    }

    // ── Built-in agents ──────────────────────────────────────────────────────

    fun stateFor(agent: BuiltInAgent): AgentUserState =
        AgentCatalog.effectiveState(
            agent,
            _agentStates.value.firstOrNull { it.agentId == agent.id },
        )

    @Synchronized
    fun setAgentEnabled(context: Context, agent: BuiltInAgent, enabled: Boolean) {
        hydrate(context)
        val now = System.currentTimeMillis()
        val updated = AgentCatalog.setEnabled(agent, stateFor(agent), enabled, now)
        saveAgentState(context, updated)
        logActivity(
            context, agent.id, agent.name,
            if (enabled) AgentActivityKind.Enabled else AgentActivityKind.Disabled,
            if (enabled) "Agent enabled." else "Agent disabled. Its scopes are inactive.",
        )
    }

    /** Returns false (and changes nothing) when the grant is not legal. */
    @Synchronized
    fun setAgentScopes(
        context: Context,
        agent: BuiltInAgent,
        scopes: List<PermissionScope>,
    ): Boolean {
        hydrate(context)
        val now = System.currentTimeMillis()
        val updated = AgentCatalog.setScopes(agent, stateFor(agent), scopes, now) ?: return false
        saveAgentState(context, updated)
        logActivity(
            context, agent.id, agent.name, AgentActivityKind.ScopesChanged,
            "Scopes now: " + scopes.joinToString(", ") { it.label }.ifBlank { "none" } + ".",
        )
        return true
    }

    private fun saveAgentState(context: Context, state: AgentUserState) {
        _agentStates.value =
            listOf(state) + _agentStates.value.filter { it.agentId != state.agentId }
        dataStore(context).write(KEY_AGENT_STATES, _agentStates.value, serializer<AgentUserState>())
    }

    // ── Custom agents (profile only) ─────────────────────────────────────────

    /**
     * Create or update a custom profile. Returns validation errors; an
     * empty list means it was saved. There is no code to save — by design.
     */
    @Synchronized
    fun saveCustomAgent(
        context: Context,
        existingId: String?,
        name: String,
        role: String,
        prompt: String,
        category: AgentCategory,
        scopes: List<PermissionScope>,
    ): ValidationResult {
        hydrate(context)
        val existing = existingId?.let { id -> _customAgents.value.firstOrNull { it.id == id } }
        val validation = AgentCatalog.validateCustomAgent(
            name = name, role = role, prompt = prompt, scopes = scopes,
            existingCount = _customAgents.value.size,
            isNew = existing == null,
        )
        if (!validation.isValid) return validation
        val now = System.currentTimeMillis()
        val profile = CustomAgentProfile(
            id = existing?.id ?: newId(),
            name = name.trim(),
            role = role.trim(),
            prompt = prompt.trim(),
            category = category,
            grantedScopes = scopes,
            enabled = existing?.enabled ?: true,
            createdAtEpochMs = existing?.createdAtEpochMs ?: now,
            updatedAtEpochMs = now,
        )
        _customAgents.value =
            (listOf(profile) + _customAgents.value.filter { it.id != profile.id })
                .take(AgentCatalog.MAX_CUSTOM_AGENTS)
        dataStore(context).write(
            KEY_CUSTOM_AGENTS, _customAgents.value, serializer<CustomAgentProfile>(),
        )
        logActivity(
            context, profile.id, profile.name,
            if (existing == null) AgentActivityKind.CustomCreated
            else AgentActivityKind.CustomUpdated,
            "Profile-only agent saved (${category.label}). No code is stored or run.",
        )
        return ValidationResult.Ok
    }

    @Synchronized
    fun setCustomAgentEnabled(context: Context, id: String, enabled: Boolean) {
        hydrate(context)
        val profile = _customAgents.value.firstOrNull { it.id == id } ?: return
        val now = System.currentTimeMillis()
        _customAgents.value = _customAgents.value.map {
            if (it.id == id) it.copy(enabled = enabled, updatedAtEpochMs = now) else it
        }
        dataStore(context).write(
            KEY_CUSTOM_AGENTS, _customAgents.value, serializer<CustomAgentProfile>(),
        )
        logActivity(
            context, id, profile.name,
            if (enabled) AgentActivityKind.Enabled else AgentActivityKind.Disabled,
            if (enabled) "Custom agent enabled." else "Custom agent disabled.",
        )
    }

    @Synchronized
    fun deleteCustomAgent(context: Context, id: String) {
        hydrate(context)
        val profile = _customAgents.value.firstOrNull { it.id == id } ?: return
        _customAgents.value = _customAgents.value.filter { it.id != id }
        dataStore(context).write(
            KEY_CUSTOM_AGENTS, _customAgents.value, serializer<CustomAgentProfile>(),
        )
        logActivity(
            context, id, profile.name, AgentActivityKind.CustomDeleted,
            "Custom agent profile deleted.",
        )
    }

    // ── Integrations ─────────────────────────────────────────────────────────

    fun integrationState(integrationId: String): IntegrationState =
        _integrations.value.firstOrNull { it.integrationId == integrationId }
            ?.let { IntegrationHub.sanitise(it) }
            ?: IntegrationHub.initialState(integrationId)

    @Synchronized
    fun saveIntegrationState(context: Context, state: IntegrationState, logDetail: String) {
        hydrate(context)
        val clean = IntegrationHub.sanitise(state)
        _integrations.value =
            listOf(clean) + _integrations.value.filter { it.integrationId != clean.integrationId }
        dataStore(context).write(
            KEY_INTEGRATIONS, _integrations.value, serializer<IntegrationState>(),
        )
        val name = IntegrationHub.defById(clean.integrationId)?.name ?: clean.integrationId
        logActivity(
            context, clean.integrationId, name,
            AgentActivityKind.IntegrationChanged,
            "$logDetail Status: ${clean.status.label}.",
        )
    }

    // ── Routines ─────────────────────────────────────────────────────────────

    fun routineState(routineId: String): RoutineState =
        _routines.value.firstOrNull { it.routineId == routineId }
            ?: AutomationRoutines.initialState(routineId)

    @Synchronized
    fun saveRoutineState(context: Context, state: RoutineState, logDetail: String) {
        hydrate(context)
        _routines.value =
            listOf(state) + _routines.value.filter { it.routineId != state.routineId }
        dataStore(context).write(KEY_ROUTINES, _routines.value, serializer<RoutineState>())
        val name = AutomationRoutines.defById(state.routineId)?.name ?: state.routineId
        logActivity(
            context, state.routineId, name,
            AgentActivityKind.RoutineChanged, logDetail,
        )
    }

    // ── Workflow templates ───────────────────────────────────────────────────

    /** Save an imported/user template after validation. Errors = not saved. */
    @Synchronized
    fun saveTemplate(context: Context, template: WorkflowTemplate): ValidationResult {
        hydrate(context)
        val validation = WorkflowTemplates.validate(template)
        if (!validation.isValid) return validation
        val now = System.currentTimeMillis()
        val toSave = template.copy(
            builtIn = false,
            createdAtEpochMs = if (template.createdAtEpochMs == 0L) now
            else template.createdAtEpochMs,
            updatedAtEpochMs = now,
        )
        _templates.value =
            (listOf(toSave) + _templates.value.filter { it.id != toSave.id }).take(MAX_TEMPLATES)
        dataStore(context).write(KEY_TEMPLATES, _templates.value, serializer<WorkflowTemplate>())
        logActivity(
            context, toSave.id, toSave.name,
            AgentActivityKind.TemplateImported, "Workflow template saved.",
        )
        return ValidationResult.Ok
    }

    @Synchronized
    fun deleteTemplate(context: Context, id: String) {
        hydrate(context)
        _templates.value = _templates.value.filter { it.id != id }
        dataStore(context).write(KEY_TEMPLATES, _templates.value, serializer<WorkflowTemplate>())
    }
}
