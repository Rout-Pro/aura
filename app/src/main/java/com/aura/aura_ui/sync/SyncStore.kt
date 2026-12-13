package com.aura.aura_ui.sync

import android.content.Context
import android.os.Build
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import java.util.UUID

/**
 * Persistence + export/import orchestration for the cross-device layer.
 *
 * Own encrypted store ("aura_sync_data", fail-closed like the memory store:
 * sync data is user PII, so a broken keystore must refuse plaintext writes
 * rather than fall back silently). Existing memory/notes/tasks data is
 * never read or written here — features hand records in via [upsertRecord]
 * / [upsertTask] when the coordinator wires them.
 *
 * No network, no account, no live pairing: [PairedDevice] entries are a
 * local address book the user maintains, and the only transfer is the
 * encrypted export file from [createExport] / [importExport]. The export
 * passphrase exists only as the caller's CharArray and is wiped by
 * [SyncCrypto]; it is never persisted.
 */
object SyncStore {
    private const val STORE_NAME = "aura_sync_data"

    private const val KEY_THIS_DEVICE = "this_device"
    private const val KEY_PAIRED = "paired_devices"
    private const val KEY_TASKS = "tasks"
    private const val KEY_RECORDS = "records"
    private const val KEY_LEDGER = "executed_actions"
    private const val KEY_ACCESS_LOG = "access_log"

    const val MAX_PAIRED_DEVICES = 20
    const val MAX_TASKS = 500
    const val MAX_RECORDS = 2_000
    const val MAX_LEDGER = 2_000
    const val MAX_ACCESS_LOG = 300

    private val _thisDevice = MutableStateFlow<ThisDevice?>(null)
    val thisDevice: StateFlow<ThisDevice?> = _thisDevice.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<PairedDevice>>(emptyList())
    val pairedDevices: StateFlow<List<PairedDevice>> = _pairedDevices.asStateFlow()

    private val _tasks = MutableStateFlow<List<SyncTask>>(emptyList())
    val tasks: StateFlow<List<SyncTask>> = _tasks.asStateFlow()

    private val _records = MutableStateFlow<List<SyncRecord>>(emptyList())
    val records: StateFlow<List<SyncRecord>> = _records.asStateFlow()

    private val _ledger = MutableStateFlow<List<ExecutedAction>>(emptyList())
    val ledger: StateFlow<List<ExecutedAction>> = _ledger.asStateFlow()

    private val _accessLog = MutableStateFlow<List<SyncAccessEntry>>(emptyList())
    val accessLog: StateFlow<List<SyncAccessEntry>> = _accessLog.asStateFlow()

    /** False only on a ROM with a broken keystore — the UI must warn (writes refuse). */
    @Volatile
    var isEncrypted: Boolean = true
        private set

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        // Mark hydrated only AFTER a successful read: marking it first meant
        // one transient keystore failure left the store "empty" for the
        // process, and the next write overwrote the real data with that
        // empty state.
        runCatching {
            val store = dataStore(context)
            isEncrypted = store.isEncrypted
            _thisDevice.value = store.read(KEY_THIS_DEVICE, serializer<ThisDevice>()).firstOrNull()
            _pairedDevices.value = store.read(KEY_PAIRED, serializer<PairedDevice>())
                .take(MAX_PAIRED_DEVICES)
            _tasks.value = store.read(KEY_TASKS, serializer<SyncTask>()).take(MAX_TASKS)
            _records.value = store.read(KEY_RECORDS, serializer<SyncRecord>()).take(MAX_RECORDS)
            _ledger.value = store.read(KEY_LEDGER, serializer<ExecutedAction>()).takeLast(MAX_LEDGER)
            _accessLog.value = store.read(KEY_ACCESS_LOG, serializer<SyncAccessEntry>())
                .take(MAX_ACCESS_LOG)
            hydrated = true
        }
    }

    // One EncryptedJsonStore per process: constructing it builds a Keystore
    // MasterKey, and persist() used to pay that on every single write.
    @Volatile
    private var cachedStore: EncryptedJsonStore? = null

    private fun dataStore(context: Context): EncryptedJsonStore =
        cachedStore ?: synchronized(this) {
            cachedStore ?: EncryptedJsonStore(
                context.applicationContext, STORE_NAME, failClosedWhenUnencrypted = true,
            ).also { cachedStore = it }
        }

    fun newId(): String = UUID.randomUUID().toString()

    // ── This device ────────────────────────────────────────────────────────

    /**
     * Register this phone's identity once (id is stable for the life of the
     * install). [displayName] defaults to the phone model; user can rename.
     */
    @Synchronized
    fun ensureThisDevice(context: Context, displayName: String = ""): ThisDevice {
        hydrate(context)
        _thisDevice.value?.let { existing ->
            if (displayName.isBlank() || displayName == existing.displayName) return existing
            val renamed = existing.copy(displayName = displayName.trim().take(80))
            _thisDevice.value = renamed
            persist(context, KEY_THIS_DEVICE, listOf(renamed), serializer<ThisDevice>())
            return renamed
        }
        val model = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }.joinToString(" ")
        val device = ThisDevice(
            id = newId(),
            displayName = displayName.trim().take(80).ifBlank { model.ifBlank { "This phone" } },
            modelLabel = model,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        _thisDevice.value = device
        persist(context, KEY_THIS_DEVICE, listOf(device), serializer<ThisDevice>())
        log(context, SyncAccessKind.DEVICE_REGISTERED, "This device registered", peer = device.displayName)
        return device
    }

    // ── Paired devices (local address book only — no live connection) ─────

    @Synchronized
    fun addPairedDevice(
        context: Context,
        displayName: String,
        note: String = "",
        capabilities: List<String> = listOf(DeviceCapability.EXPORT_IMPORT.name),
    ): PairedDevice? {
        val clean = displayName.trim().take(80)
        if (clean.isBlank()) return null
        hydrate(context)
        val device = PairedDevice(
            id = newId(),
            displayName = clean,
            note = note.trim().take(200),
            capabilities = capabilities
                .filter { name -> DeviceCapability.entries.any { it.name == name } }
                .distinct(),
            addedAtEpochMs = System.currentTimeMillis(),
            // Honest: never seen, not connected. Only a real transport
            // (none exists yet) may ever change these.
            lastSeenAtEpochMs = 0L,
            connectionStatus = DeviceConnectionStatus.NOT_CONNECTED.name,
        )
        _pairedDevices.value = (listOf(device) + _pairedDevices.value).take(MAX_PAIRED_DEVICES)
        persist(context, KEY_PAIRED, _pairedDevices.value, serializer<PairedDevice>())
        log(context, SyncAccessKind.PAIRING_ADDED, "Device added by you", peer = clean)
        return device
    }

    @Synchronized
    fun removePairedDevice(context: Context, id: String) {
        hydrate(context)
        val name = _pairedDevices.value.firstOrNull { it.id == id }?.displayName ?: return
        _pairedDevices.value = _pairedDevices.value.filterNot { it.id == id }
        persist(context, KEY_PAIRED, _pairedDevices.value, serializer<PairedDevice>())
        log(context, SyncAccessKind.PAIRING_REMOVED, "Device removed", peer = name)
    }

    // ── Tasks / records / ledger ───────────────────────────────────────────

    @Synchronized
    fun upsertTask(context: Context, task: SyncTask) {
        hydrate(context)
        val existing = _tasks.value.firstOrNull { it.id == task.id }
        _tasks.value = if (existing == null) {
            (listOf(task) + _tasks.value).take(MAX_TASKS)
        } else {
            _tasks.value.map { if (it.id == task.id) task else it }
        }
        persist(context, KEY_TASKS, _tasks.value, serializer<SyncTask>())
    }

    /** Insert/replace a record, stamping its content hash. Caller bumps version on edit. */
    @Synchronized
    fun upsertRecord(context: Context, record: SyncRecord) {
        hydrate(context)
        val stamped = SyncExportLogic.stamped(record)
        val existing = _records.value.firstOrNull { it.id == stamped.id }
        _records.value = if (existing == null) {
            (listOf(stamped) + _records.value).take(MAX_RECORDS)
        } else {
            _records.value.map { if (it.id == stamped.id) stamped else it }
        }
        persist(context, KEY_RECORDS, _records.value, serializer<SyncRecord>())
    }

    /** Record that an action ran here, so it can never run again anywhere. */
    @Synchronized
    fun recordExecuted(
        context: Context,
        task: SyncTask,
        stepKey: String = "",
        outcome: String = "completed",
    ) {
        hydrate(context)
        val device = ensureThisDevice(context)
        _ledger.value = ExecutionGuard.record(
            _ledger.value, task, device.id, System.currentTimeMillis(), stepKey, outcome,
        ).takeLast(MAX_LEDGER)
        persist(context, KEY_LEDGER, _ledger.value, serializer<ExecutedAction>())
    }

    /**
     * Startup/import recovery: interrupted RUNNING tasks become PAUSED,
     * pending cancellations apply. Returns how many tasks changed.
     */
    @Synchronized
    fun recoverTasks(context: Context): Int {
        hydrate(context)
        val now = System.currentTimeMillis()
        val recovered = TaskContinuity.recoverAll(_tasks.value, now)
        val changed = recovered.count { r ->
            _tasks.value.firstOrNull { it.id == r.id }?.let { it != r } == true
        }
        if (changed > 0) {
            _tasks.value = recovered
            persist(context, KEY_TASKS, _tasks.value, serializer<SyncTask>())
            log(context, SyncAccessKind.TASK_RECOVERED, "$changed task(s) recovered after disconnect")
        }
        return changed
    }

    // ── Encrypted export / import ──────────────────────────────────────────

    /**
     * Build an encrypted export file's text. The caller writes/shares it
     * (share sheet, SAF) — this layer never sends anything anywhere.
     * [passphrase] is wiped by [SyncCrypto]. Null = passphrase too short.
     * Sensitive categories/records are included only when opted in.
     */
    @Synchronized
    fun createExport(
        context: Context,
        passphrase: CharArray,
        optedIn: Set<ExportCategory>,
        memoryCategories: Set<SyncMemoryCategory> = emptySet(),
        includeSensitive: Boolean = false,
    ): String? {
        hydrate(context)
        val device = ensureThisDevice(context)
        val now = System.currentTimeMillis()
        val bundle = SyncExportLogic.buildBundle(
            bundleId = newId(),
            sourceDeviceId = device.id,
            nowEpochMs = now,
            optedIn = optedIn,
            memoryCategories = memoryCategories,
            includeSensitive = includeSensitive,
            records = _records.value,
            tasks = _tasks.value,
            ledger = _ledger.value,
        )
        val envelope = SyncCrypto.encrypt(
            plaintext = SyncExportLogic.encodeBundle(bundle),
            passphrase = passphrase,
            sourceDeviceId = device.id,
            sourceDeviceName = device.displayName,
            categories = bundle.categories,
            nowEpochMs = now,
        ) ?: return null
        log(
            context, SyncAccessKind.EXPORT_CREATED,
            "Export created (${bundle.categories.joinToString()})",
            recordCount = bundle.records.size + bundle.tasks.size,
            byteCount = envelope.toByteArray(Charsets.UTF_8).size.toLong(),
        )
        return envelope
    }

    /** Header preview for the import screen, before asking for the passphrase. */
    fun peekExport(envelopeJson: String): SyncExportEnvelope? =
        SyncCrypto.peekHeader(envelopeJson)

    /**
     * Import an export file's text. Safe records/tasks/ledger are applied;
     * conflicts under [MemoryConflictPolicy.ASK_USER] are returned in the
     * report, NOT applied. [passphrase] is wiped by [SyncCrypto].
     */
    @Synchronized
    fun importExport(
        context: Context,
        envelopeJson: String,
        passphrase: CharArray,
        policy: MemoryConflictPolicy = MemoryConflictPolicy.ASK_USER,
    ): SyncImportReport {
        hydrate(context)
        ensureThisDevice(context)
        return when (val result = SyncCrypto.decrypt(envelopeJson, passphrase)) {
            is SyncDecryptResult.UnsupportedFormat -> {
                log(context, SyncAccessKind.IMPORT_REJECTED, result.reason)
                SyncImportReport.Rejected(result.reason)
            }
            SyncDecryptResult.WrongPassphraseOrCorrupt -> {
                log(context, SyncAccessKind.IMPORT_REJECTED, "Wrong passphrase or corrupt file")
                SyncImportReport.Rejected("Wrong passphrase, or the file is damaged.")
            }
            is SyncDecryptResult.Success -> {
                val bundle = SyncExportLogic.decodeBundle(result.plaintext)
                if (bundle == null) {
                    log(context, SyncAccessKind.IMPORT_REJECTED, "Unreadable bundle contents")
                    return SyncImportReport.Rejected("The export file's contents could not be read.")
                }
                // Header and bundle must agree on categories: the preview
                // the user approved is the header, so a bundle smuggling
                // extra categories past it is rejected outright.
                if (!bundle.categories.all { it in result.envelope.categories }) {
                    log(context, SyncAccessKind.IMPORT_REJECTED, "Category mismatch")
                    return SyncImportReport.Rejected("The export file's contents do not match its header.")
                }
                val plan = SyncExportLogic.planMerge(
                    localRecords = _records.value,
                    localTasks = _tasks.value,
                    localLedger = _ledger.value,
                    bundle = bundle,
                    policy = policy,
                    nowEpochMs = System.currentTimeMillis(),
                )
                val appliedById = plan.toApply.associateBy { it.id }
                // Newly applied records first, so truncation at the cap
                // drops the oldest local rows instead of the import the
                // report just claimed was applied.
                _records.value = (
                    plan.toApply +
                        _records.value.filter { it.id !in appliedById }
                    ).take(MAX_RECORDS)
                _tasks.value = plan.mergedTasks.take(MAX_TASKS)
                _ledger.value = plan.mergedLedger.takeLast(MAX_LEDGER)
                persist(context, KEY_RECORDS, _records.value, serializer<SyncRecord>())
                persist(context, KEY_TASKS, _tasks.value, serializer<SyncTask>())
                persist(context, KEY_LEDGER, _ledger.value, serializer<ExecutedAction>())
                log(
                    context, SyncAccessKind.IMPORT_APPLIED,
                    "Import from ${result.envelope.sourceDeviceName.ifBlank { "another device" }}: " +
                        "${plan.toApply.size} applied, ${plan.conflicts.size} conflict(s), " +
                        "${plan.duplicateTaskIds.size} duplicate task(s) blocked",
                    recordCount = plan.toApply.size,
                    byteCount = envelopeJson.toByteArray(Charsets.UTF_8).size.toLong(),
                    peer = result.envelope.sourceDeviceName,
                )
                SyncImportReport.Applied(
                    appliedCount = plan.toApply.size,
                    identicalCount = plan.identicalCount,
                    localNewerCount = plan.localNewerCount,
                    conflicts = plan.conflicts,
                    duplicateTaskIds = plan.duplicateTaskIds,
                    sourceDeviceName = result.envelope.sourceDeviceName,
                )
            }
        }
    }

    /**
     * Apply the user's choice for one conflict from an import report.
     * [keepIncoming] = true stores the incoming copy (version bumped past
     * local so it wins future merges); false keeps local untouched.
     */
    @Synchronized
    fun resolveConflict(context: Context, decision: RecordDecision, keepIncoming: Boolean) {
        hydrate(context)
        if (!keepIncoming) return
        val local = decision.local
        // The decision may be stale: if the local record changed since the
        // import report was produced, applying the old incoming copy would
        // silently overwrite newer local work.
        val current = _records.value.firstOrNull { it.id == decision.incoming.id }
        if (current != local) return
        val chosen = decision.incoming.copy(
            version = TaskContinuity.nextVersion(
                maxOf(decision.incoming.version, local?.version ?: 0L),
            ),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        upsertRecord(context, chosen)
    }

    // ── Access log ─────────────────────────────────────────────────────────

    @Synchronized
    fun log(
        context: Context,
        kind: SyncAccessKind,
        detail: String,
        recordCount: Int = 0,
        byteCount: Long = 0L,
        peer: String = "",
    ) {
        hydrate(context)
        val entry = SyncAccessEntry(
            id = newId(),
            atEpochMs = System.currentTimeMillis(),
            kind = kind.name,
            detail = detail.take(200),
            recordCount = recordCount,
            byteCount = byteCount,
            peerLabel = peer.take(80),
        )
        _accessLog.value = (listOf(entry) + _accessLog.value).take(MAX_ACCESS_LOG)
        persist(context, KEY_ACCESS_LOG, _accessLog.value, serializer<SyncAccessEntry>())
    }

    /** Clear the access log (Privacy Center). Records themselves are untouched. */
    @Synchronized
    fun clearAccessLog(context: Context) {
        hydrate(context)
        _accessLog.value = emptyList()
        persist(context, KEY_ACCESS_LOG, emptyList(), serializer<SyncAccessEntry>())
    }

    private fun <T> persist(
        context: Context,
        key: String,
        list: List<T>,
        serializer: KSerializer<T>,
    ) {
        dataStore(context).write(key, list, serializer)
    }
}

sealed interface SyncImportReport {
    data class Applied(
        val appliedCount: Int,
        val identicalCount: Int,
        val localNewerCount: Int,
        /** Same-version/different-content records awaiting the user's choice. */
        val conflicts: List<RecordDecision>,
        /** Imported tasks already executed — blocked from running again. */
        val duplicateTaskIds: List<String>,
        val sourceDeviceName: String,
    ) : SyncImportReport

    data class Rejected(val reason: String) : SyncImportReport
}
