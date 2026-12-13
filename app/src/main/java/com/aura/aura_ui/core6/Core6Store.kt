package com.aura.aura_ui.core6

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer

// ============================================================================
// Persistence for core6: plans, step outputs, verification reports and the
// task-engine history, in its own encrypted store ("aura_core6_data") via
// the existing EncryptedJsonStore pattern. Existing ecosystem / memory /
// intelligence data is never read or written here — no migration, nothing
// to destroy. Hydrated lazily; nothing runs at app start until the
// coordinator calls hydrate().
// ============================================================================

/** Step outputs belonging to one plan (for verification + resume). */
@Serializable
data class PlanOutputs(
    val planId: String,
    val outputs: List<StepOutput> = emptyList(),
)

object Core6Store {
    private const val STORE_NAME = "aura_core6_data"

    private const val KEY_PLANS = "plans"
    private const val KEY_OUTPUTS = "plan_outputs"
    private const val KEY_VERIFICATIONS = "verifications"
    private const val KEY_TASKS = "task_history"

    const val MAX_PLANS = 50
    const val MAX_VERIFICATIONS = 50
    const val MAX_TASKS = 100

    private val _plans = MutableStateFlow<List<ExecutionPlan>>(emptyList())
    val plans: StateFlow<List<ExecutionPlan>> = _plans.asStateFlow()

    private val _verifications = MutableStateFlow<List<VerificationReport>>(emptyList())
    val verifications: StateFlow<List<VerificationReport>> =
        _verifications.asStateFlow()

    /** False only on a ROM with a broken keystore — the UI should warn. */
    @Volatile
    var isEncrypted: Boolean = true
        private set

    private var hydrated = false
    private var outputsByPlan: Map<String, List<StepOutput>> = emptyMap()

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val store = dataStore(context)
        isEncrypted = store.isEncrypted
        val loadedPlans = store.read(KEY_PLANS, serializer<ExecutionPlan>())
        // A plan left Running/WaitingPermission belonged to a dead process.
        val recovered = PlanRecovery.recoverInterrupted(
            loadedPlans,
            System.currentTimeMillis(),
        )
        _plans.value = recovered
            .sortedByDescending { it.createdAtEpochMs }
            .take(MAX_PLANS)
        if (recovered != loadedPlans) {
            store.write(KEY_PLANS, _plans.value, serializer<ExecutionPlan>())
        }
        outputsByPlan = store.read(KEY_OUTPUTS, serializer<PlanOutputs>())
            .associate { it.planId to it.outputs }
        _verifications.value = store
            .read(KEY_VERIFICATIONS, serializer<VerificationReport>())
            .sortedByDescending { it.checkedAtEpochMs }
            .take(MAX_VERIFICATIONS)
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(context.applicationContext, STORE_NAME)

    @Synchronized
    fun savePlan(context: Context, plan: ExecutionPlan, outputs: Map<String, StepOutput>) {
        hydrate(context)
        _plans.value = if (_plans.value.any { it.id == plan.id }) {
            _plans.value.map { if (it.id == plan.id) plan else it }
        } else {
            (listOf(plan) + _plans.value).take(MAX_PLANS)
        }
        outputsByPlan = outputsByPlan + (plan.id to outputs.values.toList())
        // Keep outputs only for plans still in history.
        val keptIds = _plans.value.map { it.id }.toSet()
        outputsByPlan = outputsByPlan.filterKeys { it in keptIds }
        val store = dataStore(context)
        store.write(KEY_PLANS, _plans.value, serializer<ExecutionPlan>())
        store.write(
            KEY_OUTPUTS,
            outputsByPlan.map { (planId, outs) -> PlanOutputs(planId, outs) },
            serializer<PlanOutputs>(),
        )
    }

    @Synchronized
    fun outputsFor(context: Context, planId: String): Map<String, StepOutput> {
        hydrate(context)
        return outputsByPlan[planId].orEmpty().associateBy { it.stepId }
    }

    @Synchronized
    fun saveVerification(context: Context, report: VerificationReport) {
        hydrate(context)
        _verifications.value = (
            listOf(report) +
                _verifications.value.filterNot { it.planId == report.planId }
            ).take(MAX_VERIFICATIONS)
        dataStore(context).write(
            KEY_VERIFICATIONS,
            _verifications.value,
            serializer<VerificationReport>(),
        )
    }

    /**
     * TaskRecordStore backed by the same encrypted store, so the engine's
     * queue history + checkpoints survive process death (interrupted
     * recovery reads them back on next start).
     */
    fun taskRecordStore(context: Context): TaskRecordStore {
        val app = context.applicationContext
        return object : TaskRecordStore {
            override fun loadAll(): List<TaskRecord> =
                dataStore(app).read(KEY_TASKS, serializer<TaskRecord>())

            override fun saveAll(records: List<TaskRecord>) {
                dataStore(app).write(
                    KEY_TASKS,
                    records.take(MAX_TASKS),
                    serializer<TaskRecord>(),
                )
            }
        }
    }
}
