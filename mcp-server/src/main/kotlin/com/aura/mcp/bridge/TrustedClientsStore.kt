package com.aura.mcp.bridge

import com.aura.mcp.server.Toolset
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * One computer the user has approved on the device.
 *
 * Doctrine (TODO.md, settled 2026-07-14): [label]/[host]/[platform] are
 * SELF-DECLARED display data from the bridge's init packet — they are shown
 * to the user but every trust decision keys off [token] alone.
 */
@Serializable
data class TrustedClient(
    val token: String,
    val label: String = "Unknown client",
    val host: String? = null,
    val platform: String? = null,
    /** 0 = approved before metadata existed (migrated legacy token). */
    val firstApprovedAt: Long = 0L,
    val lastConnectedAt: Long = 0L,
    /**
     * [Toolset] names this computer is given; null = [Toolset.DEFAULT_REMOTE]. Names, not the
     * enum, so a stored group this build doesn't know is skipped instead of failing the decode
     * of the whole ledger (which would un-trust every computer).
     */
    val toolsets: List<String>? = null,
) {
    /** The groups to register for this computer's next session. */
    val enabledToolsets: Set<Toolset> get() = Toolset.parse(toolsets)

    /**
     * Short display id — matches the audit log's tokenId. Derived from the token's hash,
     * never the token itself (v19: this used to be `token.take(8)`, i.e. the first 8
     * characters of the bearer secret printed in the UI and written to audit/session logs;
     * with a short client token that is a large fraction of the secret).
     */
    val tokenId: String get() = PairingCrypto.tokenHash(token).take(8)
}

/**
 * The trust ledger behind WebRTC auto-approve and the Trusted Devices screen:
 * token → metadata, persisted as one JSON blob. Persistence is injected
 * (load/save lambdas) so the store is JVM-testable; on device it's backed by
 * the same SharedPreferences the legacy bare-token StringSet lived in, and
 * that legacy set is migrated on first read (metadata unknown, epoch 0).
 *
 * Exposes a [StateFlow] snapshot for the Compose screen. All mutations are
 * synchronized — callers are the DataChannel callback thread and the UI.
 */
class TrustedClientsStore(
    private val load: () -> String?,
    private val save: (String) -> Unit,
    private val loadLegacyTokens: () -> Set<String> = { emptySet() },
    /**
     * Called when persisting fails or the stored ledger cannot be decoded (v19). The store
     * itself stays usable either way, but silently swallowing these meant a pairing that
     * looked saved was gone after restart, or a corrupt blob un-trusted every computer with
     * no trace. The host logs it; the raw corrupt blob is handed over once so it can be
     * preserved for recovery instead of being overwritten by the next mutation.
     */
    private val onStoreError: (String, Throwable?) -> Unit = { _, _ -> },
    private val saveCorruptBackup: (String) -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private val _clients = MutableStateFlow(readInitial())
    val clients: StateFlow<List<TrustedClient>> = _clients.asStateFlow()

    fun isTrusted(token: String): Boolean =
        token.isNotEmpty() && _clients.value.any { it.token == token }

    /** First-time approval from the on-device dialog. */
    fun approve(token: String, label: String?, host: String?, platform: String?, nowMillis: Long) {
        if (token.isEmpty()) return
        synchronized(lock) {
            // Re-pairing a known token (e.g. after a revoke-and-reapprove cycle on the PC)
            // must keep the tool groups the user chose for it: rebuilding the entry from
            // scratch reset toolsets to null = DEFAULT_REMOTE, silently widening a
            // CORE-only computer back to CORE+ASSISTANT. firstApprovedAt is history, keep it.
            val existing = _clients.value.firstOrNull { it.token == token }
            val others = _clients.value.filterNot { it.token == token }
            persist(
                others + TrustedClient(
                    token = token,
                    label = label?.takeIf { it.isNotBlank() } ?: existing?.label ?: "Unknown client",
                    host = host ?: existing?.host,
                    platform = platform ?: existing?.platform,
                    firstApprovedAt = existing?.firstApprovedAt?.takeIf { it != 0L } ?: nowMillis,
                    lastConnectedAt = nowMillis,
                    toolsets = existing?.toolsets,
                ),
            )
        }
    }

    /**
     * Silent reconnect of an already-trusted token: bump last-connected and
     * refresh the self-declared display fields (hostname/OS can change).
     */
    fun touch(token: String, label: String?, host: String?, platform: String?, nowMillis: Long) {
        synchronized(lock) {
            val existing = _clients.value.firstOrNull { it.token == token } ?: return
            persist(
                _clients.value.map { client ->
                    if (client.token != token) client
                    else client.copy(
                        label = label?.takeIf { it.isNotBlank() } ?: client.label,
                        host = host ?: client.host,
                        platform = platform ?: client.platform,
                        lastConnectedAt = nowMillis,
                    )
                },
            )
        }
    }

    /** Which tool groups this computer gets. Applies from its next connect. */
    fun setToolsets(token: String, toolsets: Set<Toolset>) {
        synchronized(lock) {
            persist(
                _clients.value.map { client ->
                    if (client.token != token) client
                    else client.copy(toolsets = (toolsets + Toolset.CORE).map { it.name }.sorted())
                },
            )
        }
    }

    /** Un-trust one computer — its next connect shows the approval dialog again. */
    fun revoke(token: String) {
        synchronized(lock) {
            persist(_clients.value.filterNot { it.token == token })
        }
    }

    /** Un-trust every computer. */
    fun revokeAll() {
        synchronized(lock) { persist(emptyList()) }
    }

    private fun persist(clients: List<TrustedClient>) {
        _clients.value = clients
        runCatching { save(json.encodeToString(clients)) }
            .onFailure { onStoreError("trusted-clients persist failed; pairing may not survive restart", it) }
    }

    private fun readInitial(): List<TrustedClient> {
        val raw = load()
        if (raw != null) {
            return runCatching { json.decodeFromString<List<TrustedClient>>(raw) }
                .getOrElse { e ->
                    // Corrupt ledger: start empty rather than crash, but preserve the raw
                    // blob and say so — the next mutation would otherwise overwrite the
                    // only copy of every pairing token with no trace of why they vanished.
                    runCatching { saveCorruptBackup(raw) }
                    onStoreError("trusted-clients ledger unreadable; starting empty, raw copy preserved", e)
                    emptyList()
                }
        }
        // First run on the new format: import legacy bare tokens (trusted
        // before metadata existed), and persist so migration happens once.
        val legacy = runCatching { loadLegacyTokens() }.getOrElse { emptySet() }
        if (legacy.isEmpty()) return emptyList()
        val migrated = legacy.map { TrustedClient(token = it) }
        runCatching { save(json.encodeToString(migrated)) }
                .onFailure { onStoreError("trusted-clients legacy migration persist failed", it) }
        return migrated
    }
}
