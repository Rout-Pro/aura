package com.aura.aura_ui.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

// ============================================================================
// Encrypted export envelope: AES-256-GCM, key derived from the user's own
// passphrase with PBKDF2-HMAC-SHA256 (random salt + IV per file).
//
//  - The passphrase is NEVER stored, logged, or written anywhere. Callers
//    pass a CharArray; this object wipes it before returning.
//  - The header is plaintext metadata (format, KDF parameters, source
//    device id/name, category names, timestamp) so the importing phone can
//    show "export from <device>, created <date>, contains Tasks + Memory"
//    before asking for the passphrase. The actual data is only in the
//    ciphertext. Header fields are bound as GCM AAD, so tampering with
//    them fails decryption instead of silently changing meaning.
//  - Pure JVM (javax.crypto + java.util.Base64, both present on API 26+),
//    so round-trip and wrong-passphrase behaviour are unit-tested.
// ============================================================================

@Serializable
data class SyncExportEnvelope(
    val format: String = SyncCrypto.FORMAT,
    val formatVersion: Int = SyncCrypto.FORMAT_VERSION,
    val kdf: String = SyncCrypto.KDF,
    val kdfIterations: Int = SyncCrypto.KDF_ITERATIONS,
    val saltBase64: String,
    val ivBase64: String,
    val createdAtEpochMs: Long,
    val sourceDeviceId: String,
    val sourceDeviceName: String = "",
    /** [ExportCategory] names inside — metadata only, no content. */
    val categories: List<String> = emptyList(),
    val ciphertextBase64: String,
)

sealed interface SyncDecryptResult {
    data class Success(val plaintext: ByteArray, val envelope: SyncExportEnvelope) :
        SyncDecryptResult {
        // ByteArray in a data class: identity equals/hashCode would mislead.
        override fun equals(other: Any?): Boolean =
            other is Success && envelope == other.envelope &&
                plaintext.contentEquals(other.plaintext)

        override fun hashCode(): Int =
            31 * envelope.hashCode() + plaintext.contentHashCode()
    }

    /** Wrong passphrase or tampered/corrupt file — deliberately indistinguishable. */
    data object WrongPassphraseOrCorrupt : SyncDecryptResult

    data class UnsupportedFormat(val reason: String) : SyncDecryptResult
}

object SyncCrypto {
    const val FORMAT = "AURA-SYNC-EXPORT"
    const val FORMAT_VERSION = 2

    /** Oldest envelope this build still decrypts (v1 AAD lacked the device name). */
    const val MIN_FORMAT_VERSION = 1
    const val KDF = "PBKDF2WithHmacSHA256"

    /** Stored in every header, so this can rise later without breaking old files. */
    const val KDF_ITERATIONS = 210_000

    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val random = SecureRandom()

    /** Minimum passphrase length the UI should enforce; checked here too. */
    const val MIN_PASSPHRASE_LENGTH = 8

    // Import-side bounds. The header is attacker-controlled until the GCM
    // tag verifies: an unbounded kdfIterations hangs import for hours, a
    // tiny one is a downgrade, and unbounded base64 fields OOM the process
    // before the passphrase is even checked.
    const val MIN_KDF_ITERATIONS = 100_000
    const val MAX_KDF_ITERATIONS = 2_000_000
    const val MAX_ENVELOPE_CHARS = 24_000_000
    const val MAX_CIPHERTEXT_BYTES = 16_000_000
    private const val MIN_SALT_BYTES = 16
    private const val MAX_SALT_BYTES = 64
    private const val MIN_IV_BYTES = 12
    private const val MAX_IV_BYTES = 16

    /**
     * Encrypt [plaintext] into envelope JSON text (the export file content).
     * Wipes [passphrase] before returning. Returns null for a too-short
     * passphrase instead of producing a weakly protected file.
     */
    fun encrypt(
        plaintext: ByteArray,
        passphrase: CharArray,
        sourceDeviceId: String,
        sourceDeviceName: String,
        categories: List<String>,
        nowEpochMs: Long,
    ): String? {
        try {
            if (passphrase.size < MIN_PASSPHRASE_LENGTH) return null
            if (plaintext.size > MAX_CIPHERTEXT_BYTES) return null
            val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
            val key = deriveKey(passphrase, salt, KDF_ITERATIONS)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(
                aad(FORMAT_VERSION, nowEpochMs, sourceDeviceId, sourceDeviceName, categories),
            )
            val ciphertext = cipher.doFinal(plaintext)
            val envelope = SyncExportEnvelope(
                saltBase64 = Base64.getEncoder().encodeToString(salt),
                ivBase64 = Base64.getEncoder().encodeToString(iv),
                createdAtEpochMs = nowEpochMs,
                sourceDeviceId = sourceDeviceId,
                sourceDeviceName = sourceDeviceName,
                categories = categories,
                ciphertextBase64 = Base64.getEncoder().encodeToString(ciphertext),
            )
            return json.encodeToString(serializer<SyncExportEnvelope>(), envelope)
        } finally {
            passphrase.fill('\u0000')
        }
    }

    /** Read only the plaintext header (for the import preview). Null if not an export file. */
    fun peekHeader(envelopeJson: String): SyncExportEnvelope? =
        if (envelopeJson.length > MAX_ENVELOPE_CHARS) {
            null
        } else runCatching {
            json.decodeFromString(serializer<SyncExportEnvelope>(), envelopeJson)
        }.getOrNull()?.takeIf { it.format == FORMAT }

    /**
     * Decrypt envelope JSON with [passphrase] (wiped before returning).
     * Never throws for bad input — every failure is a [SyncDecryptResult].
     */
    fun decrypt(envelopeJson: String, passphrase: CharArray): SyncDecryptResult {
        try {
            val envelope = peekHeader(envelopeJson)
                ?: return SyncDecryptResult.UnsupportedFormat("Not an Iris sync export file.")
            if (envelope.formatVersion > FORMAT_VERSION ||
                envelope.formatVersion < MIN_FORMAT_VERSION
            ) {
                return SyncDecryptResult.UnsupportedFormat(
                    "Export format v${envelope.formatVersion} is newer than this app " +
                        "understands (v$FORMAT_VERSION). Update Iris on this phone.",
                )
            }
            if (envelope.kdf != KDF ||
                envelope.kdfIterations !in MIN_KDF_ITERATIONS..MAX_KDF_ITERATIONS
            ) {
                return SyncDecryptResult.UnsupportedFormat("Unknown key derivation in export file.")
            }
            val salt: ByteArray
            val iv: ByteArray
            val ciphertext: ByteArray
            try {
                salt = Base64.getDecoder().decode(envelope.saltBase64)
                iv = Base64.getDecoder().decode(envelope.ivBase64)
                ciphertext = Base64.getDecoder().decode(envelope.ciphertextBase64)
            } catch (e: IllegalArgumentException) {
                return SyncDecryptResult.WrongPassphraseOrCorrupt
            }
            if (salt.size !in MIN_SALT_BYTES..MAX_SALT_BYTES ||
                iv.size !in MIN_IV_BYTES..MAX_IV_BYTES ||
                ciphertext.size > MAX_CIPHERTEXT_BYTES
            ) {
                return SyncDecryptResult.WrongPassphraseOrCorrupt
            }
            val key = deriveKey(passphrase, salt, envelope.kdfIterations)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(
                aad(
                    envelope.formatVersion, envelope.createdAtEpochMs,
                    envelope.sourceDeviceId, envelope.sourceDeviceName,
                    envelope.categories,
                ),
            )
            val plaintext = try {
                cipher.doFinal(ciphertext)
            } catch (e: AEADBadTagException) {
                return SyncDecryptResult.WrongPassphraseOrCorrupt
            } catch (e: Exception) {
                // Bad IV length / provider quirks: "never throws" is the
                // contract, a corrupt file is WrongPassphraseOrCorrupt.
                return SyncDecryptResult.WrongPassphraseOrCorrupt
            }
            return SyncDecryptResult.Success(plaintext, envelope)
        } finally {
            passphrase.fill('\u0000')
        }
    }

    private fun aad(
        formatVersion: Int,
        createdAtEpochMs: Long,
        sourceDeviceId: String,
        sourceDeviceName: String,
        categories: List<String>,
    ): ByteArray =
        if (formatVersion >= 2) {
            // v2 binds the display name too: the import preview shows it, so
            // it must not be spoofable by editing the plaintext header.
            "$FORMAT|$formatVersion|$createdAtEpochMs|$sourceDeviceId|" +
                "$sourceDeviceName|${categories.joinToString(",")}"
        } else {
            "$FORMAT|$formatVersion|$createdAtEpochMs|$sourceDeviceId|" +
                categories.joinToString(",")
        }.toByteArray(Charsets.UTF_8)

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance(KDF).generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
