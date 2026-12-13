package com.aura.aura_ui.sync

import android.content.Context
import android.os.Build
import com.aura.aura_ui.mcp.bridge.ProviderKeyStore
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import com.aura.aura_ui.voice.ElevenLabsSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer

// ============================================================================
// Settings backup — passphrase-encrypted export/import of API keys + the
// settings that go with them, for surviving an uninstall/reinstall.
//
// Why this exists: keys live in EncryptedSharedPreferences keyed by an
// Android-Keystore master key. That is exactly right on one install (enter
// once, never asked again), but uninstalling deletes both the ciphertext
// and the master key, so every fresh install used to mean re-typing every
// key. This backup is the bridge: export once to a file, import once on
// the new install, done.
//
// Security contract:
//  - The file is the existing [SyncCrypto] envelope: AES-256-GCM, key from
//    the user's own passphrase via PBKDF2-HMAC-SHA256 (210k iterations,
//    random salt + IV per file). The passphrase is never stored or logged.
//  - Plaintext keys exist only in memory between collect → encrypt and
//    decrypt → restore. They are never written to a file or a log in the
//    clear; [SettingsBackupPayload.toString] is redacted so an accidental
//    log of the payload cannot leak them either.
//  - Import only writes entries that are present in the backup; existing
//    keys for endpoints the backup does not mention are left untouched.
// ============================================================================

/** What one settings backup carries. Serialized, then encrypted — never stored plain. */
@Serializable
data class SettingsBackupPayload(
    val payloadVersion: Int = PAYLOAD_VERSION,
    val exportedAtEpochMs: Long = 0L,
    /** Endpoint id (e.g. "gemini", "custom:mine") → API key. */
    val providerKeys: Map<String, String> = emptyMap(),
    /** The endpoint the agent should use, if one was selected. */
    val selectedEndpointId: String? = null,
    /** Endpoint id → selected model id. */
    val selectedModels: Map<String, String> = emptyMap(),
    val tavilyKey: String? = null,
    val elevenLabsKey: String? = null,
    val elevenLabsEnabled: Boolean = false,
    val elevenLabsPresetId: String? = null,
    val elevenLabsCustomVoiceId: String? = null,
) {
    /** How many API keys this backup restores (for honest UI copy; no values). */
    val keyCount: Int
        get() = providerKeys.size +
            (if (tavilyKey.isNullOrBlank()) 0 else 1) +
            (if (elevenLabsKey.isNullOrBlank()) 0 else 1)

    // Redacted on purpose: the generated toString would print every key.
    override fun toString(): String =
        "SettingsBackupPayload(v$payloadVersion, keys=$keyCount, " +
            "selected=$selectedEndpointId, models=${selectedModels.size})"

    companion object {
        const val PAYLOAD_VERSION = 1
    }
}

sealed interface SettingsBackupImportResult {
    data class Success(val payload: SettingsBackupPayload) : SettingsBackupImportResult

    /** Wrong passphrase, or the file was tampered with / is corrupt. */
    data object WrongPassphrase : SettingsBackupImportResult

    data class Unsupported(val reason: String) : SettingsBackupImportResult
}

/**
 * Pure codec: payload ⇄ passphrase-encrypted envelope text. No Android
 * types, so round-trip and wrong-passphrase behaviour are unit-tested.
 * The passphrase CharArray is wiped by [SyncCrypto] before returning.
 */
object SettingsBackupCodec {

    /** Envelope category marker — also AAD-bound, so it cannot be forged. */
    const val CATEGORY = "SETTINGS_BACKUP"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodePayload(payload: SettingsBackupPayload): ByteArray =
        json.encodeToString(serializer<SettingsBackupPayload>(), payload)
            .toByteArray(Charsets.UTF_8)

    /** Null on corrupt/foreign/newer plaintext — caller applies nothing. */
    fun decodePayload(plaintext: ByteArray): SettingsBackupPayload? =
        runCatching {
            json.decodeFromString(
                serializer<SettingsBackupPayload>(), plaintext.toString(Charsets.UTF_8),
            )
        }.getOrNull()?.takeIf {
            it.payloadVersion in 1..SettingsBackupPayload.PAYLOAD_VERSION &&
                isSane(it)
        }

    /**
     * Poisoned-backup bounds, checked before anything is written: a crafted
     * file must not stuff megabytes of "keys" or thousands of endpoints into
     * the encrypted store. Real backups hold a handful of short keys.
     */
    internal fun isSane(payload: SettingsBackupPayload): Boolean {
        if (payload.providerKeys.size > MAX_PROVIDER_KEYS) return false
        if (payload.selectedModels.size > MAX_PROVIDER_KEYS) return false
        fun keyOk(v: String?) = v == null || (v.isNotBlank() && v.length <= MAX_KEY_CHARS &&
            v.none { it.isWhitespace() })
        if (!payload.providerKeys.values.all { keyOk(it) }) return false
        if (!keyOk(payload.tavilyKey) || !keyOk(payload.elevenLabsKey)) return false
        if (!payload.selectedModels.values.all { it.isNotBlank() && it.length <= MAX_ID_CHARS }) {
            return false
        }
        val ids = payload.providerKeys.keys + payload.selectedModels.keys +
            listOfNotNull(payload.selectedEndpointId)
        if (!ids.all { it.isNotBlank() && it.length <= MAX_ID_CHARS }) return false
        if ((payload.elevenLabsPresetId?.length ?: 0) > MAX_ID_CHARS) return false
        if ((payload.elevenLabsCustomVoiceId?.length ?: 0) > MAX_ID_CHARS) return false
        return true
    }

    private const val MAX_PROVIDER_KEYS = 64
    private const val MAX_KEY_CHARS = 512
    private const val MAX_ID_CHARS = 128

    /**
     * Encrypt [payload] into export-file text. Null when the passphrase is
     * shorter than [SyncCrypto.MIN_PASSPHRASE_LENGTH].
     */
    fun export(
        payload: SettingsBackupPayload,
        passphrase: CharArray,
        sourceDeviceLabel: String,
        nowEpochMs: Long,
    ): String? = SyncCrypto.encrypt(
        plaintext = encodePayload(payload),
        passphrase = passphrase,
        sourceDeviceId = "settings-backup",
        sourceDeviceName = sourceDeviceLabel,
        categories = listOf(CATEGORY),
        nowEpochMs = nowEpochMs,
    )

    /** Decrypt export-file text. Never throws for bad input. */
    fun import(envelopeJson: String, passphrase: CharArray): SettingsBackupImportResult {
        return when (val result = SyncCrypto.decrypt(envelopeJson, passphrase)) {
            is SyncDecryptResult.Success -> {
                // A sync export (tasks/memory) must never be applied as a
                // settings backup, even with the right passphrase.
                if (CATEGORY !in result.envelope.categories) {
                    result.plaintext.fill(0)
                    return SettingsBackupImportResult.Unsupported(
                        "This file is not a settings backup.",
                    )
                }
                val payload = decodePayload(result.plaintext)
                result.plaintext.fill(0)
                if (payload == null) {
                    SettingsBackupImportResult.Unsupported(
                        "This file decrypted but is not a settings backup this " +
                            "version of Iris understands. Update Iris and try again.",
                    )
                } else {
                    SettingsBackupImportResult.Success(payload)
                }
            }
            SyncDecryptResult.WrongPassphraseOrCorrupt ->
                SettingsBackupImportResult.WrongPassphrase
            is SyncDecryptResult.UnsupportedFormat ->
                SettingsBackupImportResult.Unsupported(result.reason)
        }
    }
}

/**
 * Android side: collect the live keys/settings into a payload, and apply a
 * decrypted payload back into the encrypted stores. Call off the main
 * thread (PBKDF2 + Keystore work); the UI layer does that.
 */
object SettingsBackupManager {

    fun collect(context: Context, nowEpochMs: Long): SettingsBackupPayload {
        val app = context.applicationContext
        val providerStore = ProviderKeyStore(app)
        return SettingsBackupPayload(
            exportedAtEpochMs = nowEpochMs,
            // runCatching: enumerating an encrypted store with one corrupt
            // entry must not take the whole backup down with it.
            providerKeys = runCatching { providerStore.snapshotKeys() }.getOrDefault(emptyMap()),
            selectedEndpointId = providerStore.getSelectedEndpointId(),
            selectedModels = runCatching { providerStore.snapshotModels() }.getOrDefault(emptyMap()),
            tavilyKey = TavilyKeyStore(app).getApiKey(),
            elevenLabsKey = ElevenLabsSettings.apiKey(app),
            elevenLabsEnabled = ElevenLabsSettings.enabled(app),
            elevenLabsPresetId = ElevenLabsSettings.presetId(app),
            elevenLabsCustomVoiceId = ElevenLabsSettings.customVoiceId(app)
                .takeIf { it.isNotBlank() },
        )
    }

    /**
     * Apply a decrypted [payload]. Returns how many API keys were restored.
     * Only entries present in the backup are written; nothing is cleared.
     */
    fun apply(context: Context, payload: SettingsBackupPayload): Int {
        require(SettingsBackupCodec.isSane(payload)) { "backup payload failed sanity checks" }
        val app = context.applicationContext
        ProviderKeyStore(app).restoreSnapshot(
            keys = payload.providerKeys,
            selectedEndpointId = payload.selectedEndpointId,
            models = payload.selectedModels,
        )
        payload.tavilyKey?.takeIf { it.isNotBlank() }?.let { TavilyKeyStore(app).setApiKey(it) }
        payload.elevenLabsKey?.takeIf { it.isNotBlank() }?.let {
            ElevenLabsSettings.saveKey(app, it)
        }
        payload.elevenLabsPresetId?.let { ElevenLabsSettings.setPresetId(app, it) }
        payload.elevenLabsCustomVoiceId?.let { ElevenLabsSettings.setCustomVoiceId(app, it) }
        if (payload.elevenLabsEnabled) ElevenLabsSettings.setEnabled(app, true)
        return payload.keyCount
    }

    /** Export-file text for the current install, or null for a short passphrase. */
    fun exportToString(context: Context, passphrase: CharArray): String? {
        val now = System.currentTimeMillis()
        return SettingsBackupCodec.export(
            payload = collect(context, now),
            passphrase = passphrase,
            sourceDeviceLabel = Build.MODEL ?: "Android phone",
            nowEpochMs = now,
        )
    }

    sealed interface ImportOutcome {
        data class Restored(val keyCount: Int) : ImportOutcome
        data object WrongPassphrase : ImportOutcome
        data class Unsupported(val reason: String) : ImportOutcome
    }

    /**
     * Decrypt + apply in one step. Validation happens before any write; a
     * store failure mid-apply is reported, never thrown into the UI.
     */
    fun importFromString(
        context: Context,
        envelopeJson: String,
        passphrase: CharArray,
    ): ImportOutcome =
        when (val result = SettingsBackupCodec.import(envelopeJson, passphrase)) {
            is SettingsBackupImportResult.Success ->
                runCatching { ImportOutcome.Restored(apply(context, result.payload)) }
                    .getOrElse {
                        ImportOutcome.Unsupported(
                            "The backup could not be written to this phone's key store.",
                        )
                    }
            SettingsBackupImportResult.WrongPassphrase -> ImportOutcome.WrongPassphrase
            is SettingsBackupImportResult.Unsupported ->
                ImportOutcome.Unsupported(result.reason)
        }
}
