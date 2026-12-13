package com.aura.aura_ui.personal

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.serializer
import java.util.UUID

/**
 * Persistence for tool proposals, following the IntelligenceStore pattern:
 * process-global [StateFlow] hydrated once, encrypted JSON store
 * (fail-closed) for the user-derived list. Routines themselves are NOT
 * stored here — an approved proposal becomes a SmartRoutine in
 * IntelligenceStore, the one routine store. Nothing leaves the phone.
 */
object MacroStore {
    private const val DATA_STORE = "aura_personal_data"
    private const val KEY_PROPOSALS = "tool_proposals"
    private const val MAX_PROPOSALS = 50

    private val _proposals = MutableStateFlow<List<ToolProposal>>(emptyList())
    val proposals: StateFlow<List<ToolProposal>> = _proposals.asStateFlow()

    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        _proposals.value = dataStore(context)
            .read(KEY_PROPOSALS, serializer<ToolProposal>())
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(context.applicationContext, DATA_STORE, failClosedWhenUnencrypted = true)

    /** Newest pending proposal, for "prastaav approve karo" by voice. */
    fun latestPending(context: Context): ToolProposal? {
        hydrate(context)
        return _proposals.value
            .filter { it.proposalStatus == ProposalStatus.PENDING }
            .maxByOrNull { it.createdAtEpochMs }
    }

    @Synchronized
    fun save(context: Context, proposal: ToolProposal): ToolProposal {
        hydrate(context)
        val saved = if (proposal.id.isBlank()) {
            proposal.copy(id = UUID.randomUUID().toString())
        } else {
            proposal
        }
        val updated = if (_proposals.value.any { it.id == saved.id }) {
            _proposals.value.map { if (it.id == saved.id) saved else it }
        } else {
            (_proposals.value + saved).takeLast(MAX_PROPOSALS)
        }
        _proposals.value = updated
        dataStore(context).write(KEY_PROPOSALS, updated, serializer<ToolProposal>())
        return saved
    }

    @Synchronized
    fun delete(context: Context, proposalId: String) {
        hydrate(context)
        val updated = _proposals.value.filterNot { it.id == proposalId }
        _proposals.value = updated
        dataStore(context).write(KEY_PROPOSALS, updated, serializer<ToolProposal>())
    }

    @Synchronized
    fun clearAll(context: Context) {
        hydrate(context)
        _proposals.value = emptyList()
        dataStore(context).clearAll()
    }
}
