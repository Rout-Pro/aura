package com.aura.aura_ui.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.security.MessageDigest

// ============================================================================
// Export bundle + conflict detection + merge planning. Pure logic.
//
// Flow: SyncStore collects local records/tasks/ledger →
// [SyncExportLogic.buildBundle] applies the user's category opt-ins →
// bundle JSON is encrypted by [SyncCrypto] into the export file. On the
// other phone: decrypt → [SyncExportLogic.planMerge] classifies every
// incoming record (new / identical / newer / older / conflict) → the store
// applies the safe ones and surfaces conflicts to the user. Nothing is
// applied silently when both sides changed the same record.
// ============================================================================

@Serializable
data class SyncBundle(
    val bundleVersion: Int = BUNDLE_VERSION,
    val bundleId: String,
    val exportedAtEpochMs: Long,
    val sourceDeviceId: String,
    /** [ExportCategory] names the user opted into for this export. */
    val categories: List<String>,
    val records: List<SyncRecord> = emptyList(),
    val tasks: List<SyncTask> = emptyList(),
    /** Rides along with TASKS so finished work is never re-executed. */
    val executedActions: List<ExecutedAction> = emptyList(),
) {
    companion object {
        const val BUNDLE_VERSION = 1
    }
}

enum class RecordVerdict {
    /** No local copy — safe to add. */
    NEW,

    /** Same content — nothing to do. */
    IDENTICAL,

    /** Incoming version is higher — safe to replace local. */
    INCOMING_NEWER,

    /** Local version is higher — keep local, ignore incoming. */
    LOCAL_NEWER,

    /** Same version, different content — both sides edited. User decides. */
    CONFLICT,
}

data class RecordDecision(
    val incoming: SyncRecord,
    val local: SyncRecord?,
    val verdict: RecordVerdict,
)

/** How a same-version/different-content memory conflict is resolved. */
enum class MemoryConflictPolicy {
    /** Default: surface to the user, apply nothing for that record. */
    ASK_USER,

    /** Later updatedAt wins (clock skew can mislead — hence not default). */
    LAST_WRITER_WINS,

    KEEP_LOCAL,
    KEEP_INCOMING,

    /** Keep both: incoming is stored under a derived id, flagged in its payload note. */
    KEEP_BOTH,
}

data class MergePlan(
    /** Records safe to write as-is (NEW + INCOMING_NEWER + policy-resolved). */
    val toApply: List<SyncRecord>,
    /** Unresolved conflicts for the user to decide (ASK_USER policy). */
    val conflicts: List<RecordDecision>,
    val identicalCount: Int,
    val localNewerCount: Int,
    /** Merged task list (local + incoming merged per [TaskContinuity.mergeTask]). */
    val mergedTasks: List<SyncTask>,
    /** Incoming non-terminal tasks whose action already ran here — must not execute. */
    val duplicateTaskIds: List<String>,
    val mergedLedger: List<ExecutedAction>,
)

object SyncExportLogic {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun contentHash(payloadJson: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(payloadJson.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** Stamp a record's hash (call on every local create/edit before storing). */
    fun stamped(record: SyncRecord): SyncRecord =
        record.copy(contentHash = contentHash(record.payloadJson))

    /**
     * Selective export filter. A record is exported only if its category
     * was explicitly opted into; sensitive records additionally need
     * [includeSensitive]. Memory records also need their [SyncMemoryCategory]
     * opted into via [memoryCategories] (empty = no memory subcategories).
     * Tombstones pass the same filter so deletions propagate.
     */
    fun selectRecords(
        records: List<SyncRecord>,
        optedIn: Set<ExportCategory>,
        memoryCategories: Set<SyncMemoryCategory> = emptySet(),
        includeSensitive: Boolean = false,
    ): List<SyncRecord> = records.filter { record ->
        val category = ExportCategory.entries.firstOrNull { it.name == record.category }
            ?: return@filter false
        if (category !in optedIn) return@filter false
        // Opting a sensitive category in by name IS the opt-in for that
        // category. Records individually flagged sensitive need the extra
        // explicit switch on top of it.
        if (record.sensitive && !includeSensitive) return@filter false
        if (category == ExportCategory.MEMORY) {
            val sub = SyncMemoryCategory.entries.firstOrNull { it.name == record.memoryCategory }
                ?: return@filter false
            if (sub !in memoryCategories) return@filter false
            if (sub.sensitive && !includeSensitive) return@filter false
        }
        true
    }

    /**
     * Build the bundle for one export. Tasks + ledger are included only
     * when TASKS is opted into. [nowEpochMs] stamps transferred tasks.
     */
    fun buildBundle(
        bundleId: String,
        sourceDeviceId: String,
        nowEpochMs: Long,
        optedIn: Set<ExportCategory>,
        memoryCategories: Set<SyncMemoryCategory> = emptySet(),
        includeSensitive: Boolean = false,
        records: List<SyncRecord>,
        tasks: List<SyncTask>,
        ledger: List<ExecutedAction>,
    ): SyncBundle {
        val includeTasks = ExportCategory.TASKS in optedIn
        return SyncBundle(
            bundleId = bundleId,
            exportedAtEpochMs = nowEpochMs,
            sourceDeviceId = sourceDeviceId,
            categories = optedIn.map { it.name }.sorted(),
            records = selectRecords(records, optedIn, memoryCategories, includeSensitive),
            tasks = if (includeTasks) {
                tasks.map { it.copy(lastTransferredAtEpochMs = nowEpochMs) }
            } else {
                emptyList()
            },
            executedActions = if (includeTasks) ledger else emptyList(),
        )
    }

    fun encodeBundle(bundle: SyncBundle): ByteArray =
        json.encodeToString(serializer<SyncBundle>(), bundle).toByteArray(Charsets.UTF_8)

    /** Null on corrupt/foreign plaintext — caller reports it, applies nothing. */
    fun decodeBundle(plaintext: ByteArray): SyncBundle? =
        runCatching {
            json.decodeFromString(
                serializer<SyncBundle>(), plaintext.toString(Charsets.UTF_8),
            )
        }.getOrNull()?.takeIf { it.bundleVersion <= SyncBundle.BUNDLE_VERSION }

    /**
     * Classify one incoming record against the local copy. Version is the
     * authority; equal version + different hash = both sides edited since
     * the last transfer = CONFLICT (never silently resolved by default).
     */
    fun classify(local: SyncRecord?, incoming: SyncRecord): RecordVerdict = when {
        local == null -> RecordVerdict.NEW
        local.contentHash == incoming.contentHash && local.deleted == incoming.deleted ->
            RecordVerdict.IDENTICAL
        incoming.version > local.version -> RecordVerdict.INCOMING_NEWER
        incoming.version < local.version -> RecordVerdict.LOCAL_NEWER
        else -> RecordVerdict.CONFLICT
    }

    /** Resolve one conflict under [policy]; null = leave for the user (ASK_USER). */
    fun resolveConflict(
        local: SyncRecord,
        incoming: SyncRecord,
        policy: MemoryConflictPolicy,
    ): SyncRecord? = when (policy) {
        MemoryConflictPolicy.ASK_USER -> null
        MemoryConflictPolicy.KEEP_LOCAL -> local
        MemoryConflictPolicy.KEEP_INCOMING -> incoming
        MemoryConflictPolicy.LAST_WRITER_WINS ->
            if (incoming.updatedAtEpochMs > local.updatedAtEpochMs) incoming else local
        MemoryConflictPolicy.KEEP_BOTH -> incoming.copy(
            id = incoming.id + "#conflict-" + incoming.originDeviceId.take(8),
            version = incoming.version + 1,
        )
    }

    /**
     * Plan an import without applying anything. The store applies
     * [MergePlan.toApply] + merged tasks/ledger, and shows
     * [MergePlan.conflicts] to the user. Imported RUNNING tasks are
     * recovered to PAUSED (the other phone may still be mid-action; this
     * phone must not race it), and tasks whose action is already in the
     * merged ledger are reported as duplicates.
     */
    fun planMerge(
        localRecords: List<SyncRecord>,
        localTasks: List<SyncTask>,
        localLedger: List<ExecutedAction>,
        bundle: SyncBundle,
        policy: MemoryConflictPolicy = MemoryConflictPolicy.ASK_USER,
        nowEpochMs: Long,
    ): MergePlan {
        val localById = localRecords.associateBy { it.id }
        val toApply = ArrayList<SyncRecord>()
        val conflicts = ArrayList<RecordDecision>()
        var identical = 0
        var localNewer = 0
        for (incoming in bundle.records) {
            val local = localById[incoming.id]
            when (classify(local, incoming)) {
                RecordVerdict.NEW, RecordVerdict.INCOMING_NEWER -> toApply += incoming
                RecordVerdict.IDENTICAL -> identical++
                RecordVerdict.LOCAL_NEWER -> localNewer++
                RecordVerdict.CONFLICT -> {
                    val resolved = resolveConflict(local!!, incoming, policy)
                    when {
                        resolved == null ->
                            conflicts += RecordDecision(incoming, local, RecordVerdict.CONFLICT)
                        // KEEP_LOCAL / LWW-local: nothing to write.
                        resolved == local -> localNewer++
                        else -> toApply += resolved
                    }
                }
            }
        }

        val mergedLedger = ExecutionGuard.mergeLedgers(localLedger, bundle.executedActions)
        val localTasksById = localTasks.associateBy { it.id }
        val mergedById = LinkedHashMap<String, SyncTask>()
        for (task in localTasks) mergedById[task.id] = task
        for (incoming in bundle.tasks) {
            val local = localTasksById[incoming.id]
            val merged = if (local == null) incoming else TaskContinuity.mergeTask(local, incoming)
            // A task arriving as RUNNING was interrupted by the transfer.
            mergedById[incoming.id] =
                TaskContinuity.recoverAfterDisconnect(merged, nowEpochMs)
        }
        val mergedTasks = mergedById.values.toList()
        val duplicateTaskIds = bundle.tasks
            .filter { incoming ->
                !incoming.taskState.isTerminal &&
                    ExecutionGuard.alreadyExecuted(mergedLedger, ExecutionGuard.actionId(incoming.id))
            }
            .map { it.id }

        return MergePlan(
            toApply = toApply,
            conflicts = conflicts,
            identicalCount = identical,
            localNewerCount = localNewer,
            mergedTasks = mergedTasks,
            duplicateTaskIds = duplicateTaskIds,
            mergedLedger = mergedLedger,
        )
    }
}
