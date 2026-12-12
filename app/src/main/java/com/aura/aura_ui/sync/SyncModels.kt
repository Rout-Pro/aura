package com.aura.aura_ui.sync

import kotlinx.serialization.Serializable

// ============================================================================
// AURA v9 — Cross-device continuity: shared vocabulary.
//
// HONEST FOUNDATION. There is NO cloud server and NO account system behind
// this package. Nothing here talks to a network, and nothing pretends to:
//  - Cloud sync is NOT CONFIGURED (see [CloudSyncStatus]) — there is no
//    server to sync with, so no "synced" state is ever claimed for it.
//  - A paired device is only a LOCAL record the user typed in themselves.
//    Its connection status can only ever be NOT_CONNECTED / OFFLINE until a
//    real transport exists; there is deliberately no CONNECTED value to fake.
//  - The one real transfer mechanism is the encrypted export file
//    ([SyncCrypto] + [SyncBundle]): the user carries it to the other phone
//    (share sheet, cable, chat attachment) and imports it there with their
//    own passphrase. The passphrase is never stored anywhere.
// Everything is ADDITIVE: its own encrypted store ("aura_sync_data"), never
// touching existing memory / notes / tasks data.
// ============================================================================

/** Cloud sync truth label. Shown verbatim wherever a UI mentions cloud sync. */
object CloudSyncStatus {
    const val LABEL =
        "NOT CONFIGURED — AURA has no cloud server or account yet. " +
            "Devices exchange data only through an encrypted export file you move yourself."
    const val IS_CONFIGURED = false
}

/**
 * What a device can take part in. Stored as enum-name strings, same pattern
 * as the ecosystem/intelligence packages.
 */
enum class DeviceCapability {
    TASKS,
    MEMORY,
    PREFERENCES,
    CONTEXT,
    EXPORT_IMPORT,
}

/**
 * Connection truth for a paired device. Only unreachable-from-here states
 * exist on purpose: with no transport implemented, claiming CONNECTED would
 * be a lie. Add CONNECTED only together with a real transport.
 */
enum class DeviceConnectionStatus { NOT_CONNECTED, OFFLINE }

/** This phone's own identity, generated once and kept in the sync store. */
@Serializable
data class ThisDevice(
    val id: String,
    /** User-chosen display name (defaults to the phone model). */
    val displayName: String,
    /** e.g. "samsung SM-S911B" — informational only, never an identifier. */
    val modelLabel: String = "",
    val capabilities: List<String> = DeviceCapability.entries.map { it.name },
    val createdAtEpochMs: Long,
)

/**
 * A device the user added by hand (name + capabilities). This is a local
 * address-book entry, NOT a live pairing: [lastSeenAtEpochMs] stays 0 until
 * a real transport observes the device, and [connectionStatus] can never
 * claim a connection that does not exist.
 */
@Serializable
data class PairedDevice(
    val id: String,
    val displayName: String,
    val note: String = "",
    val capabilities: List<String> = listOf(DeviceCapability.EXPORT_IMPORT.name),
    val addedAtEpochMs: Long,
    /** 0 = never actually seen; only a real transport may set this. */
    val lastSeenAtEpochMs: Long = 0L,
    val connectionStatus: String = DeviceConnectionStatus.NOT_CONNECTED.name,
) {
    val isConnected: Boolean get() = false // no transport exists; never fake it
}

/**
 * Export categories. [sensitive] categories and [defaultIncluded] = false
 * categories are opt-in per export — sensitive data is never exported by
 * default. The executed-action ledger rides along whenever TASKS is
 * included, because duplicate-execution prevention needs it on both sides.
 */
enum class ExportCategory(
    val sensitive: Boolean,
    val defaultIncluded: Boolean,
    val label: String,
) {
    TASKS(sensitive = false, defaultIncluded = true, label = "Tasks"),
    PREFERENCES(sensitive = false, defaultIncluded = true, label = "Preferences"),
    CONTEXT(sensitive = true, defaultIncluded = false, label = "Personal context"),
    MEMORY(sensitive = true, defaultIncluded = false, label = "Memory"),
}

/** Selective memory categories for memory sync (subset of [ExportCategory.MEMORY]). */
enum class SyncMemoryCategory(val sensitive: Boolean, val defaultIncluded: Boolean) {
    PROFILE(sensitive = false, defaultIncluded = false),
    PREFERENCES(sensitive = false, defaultIncluded = false),
    FACTS(sensitive = true, defaultIncluded = false),
    GOALS(sensitive = false, defaultIncluded = false),
    ROUTINES(sensitive = false, defaultIncluded = false),
    SENSITIVE(sensitive = true, defaultIncluded = false),
}

/**
 * One versioned, syncable record (a memory item, a preference, a context
 * note…). [payloadJson] is the owning feature's own JSON — the sync layer
 * never interprets it. [version] is the conflict authority (bumped on every
 * local edit); [updatedAtEpochMs] is informational/tiebreak only, because
 * two phones' clocks can disagree. [deleted] is a tombstone so a deletion
 * can win over an older copy instead of resurrecting it. [contentHash] is
 * SHA-256 of [payloadJson] (see [SyncExportLogic.contentHash]).
 */
@Serializable
data class SyncRecord(
    val id: String,
    /** [ExportCategory] name. */
    val category: String,
    /** [SyncMemoryCategory] name when [category] is MEMORY, else "". */
    val memoryCategory: String = "",
    val version: Long = 1L,
    val updatedAtEpochMs: Long,
    val originDeviceId: String,
    val deleted: Boolean = false,
    /** Extra per-record guard: sensitive records need explicit opt-in even inside an opted-in category. */
    val sensitive: Boolean = false,
    val payloadJson: String = "",
    val contentHash: String = "",
)

/**
 * Proof that an action already ran, so an imported task is never executed
 * twice. [actionId] is the task id, or "taskId#stepKey" for a single step.
 */
@Serializable
data class ExecutedAction(
    val actionId: String,
    val taskId: String,
    val executedAtEpochMs: Long,
    val deviceId: String,
    val outcome: String = "completed",
)

enum class SyncAccessKind {
    DEVICE_REGISTERED,
    PAIRING_ADDED,
    PAIRING_REMOVED,
    EXPORT_CREATED,
    IMPORT_APPLIED,
    IMPORT_REJECTED,
    TASK_RECOVERED,
}

/**
 * Privacy/access log entry: every sync, export, import and pairing event is
 * recorded locally so the user can see exactly what left or entered this
 * phone, when, and how much. Never contains payloads or passphrases.
 */
@Serializable
data class SyncAccessEntry(
    val id: String,
    val atEpochMs: Long,
    /** [SyncAccessKind] name. */
    val kind: String,
    val detail: String = "",
    val recordCount: Int = 0,
    val byteCount: Long = 0L,
    /** Other device's display name/id when relevant, else "". */
    val peerLabel: String = "",
)
