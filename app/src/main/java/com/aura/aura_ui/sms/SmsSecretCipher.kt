package com.aura.aura_ui.sms

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * At-rest encryption for the two Remote SMS secrets (Telegram bot token,
 * webhook URL — which often embeds its own token) inside the existing
 * `remote_sms_config` prefs file. AES-256-GCM with an Android-Keystore key;
 * values are stored as `enc:v1:<iv>:<ciphertext>` (base64). The prefs file
 * is already excluded from backup; this additionally keeps the secrets out
 * of a plain prefs dump.
 *
 * Failure policy: if the Keystore is unavailable (broken ROM), [encrypt]
 * returns null and the caller stores plaintext rather than breaking the
 * feature — the same degrade-don't-die stance as the provider key store.
 * A value that claims to be encrypted but does not decrypt yields "" from
 * [decryptOrEmpty], never the ciphertext (which would be sent to Telegram
 * as a "token").
 */
internal object SmsSecretCipher {

    private const val TAG = "SmsSecretCipher"
    private const val PREFIX = "enc:v1:"
    private const val KEY_ALIAS = "aura_remote_sms_secrets"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    /** Encrypted form, or null when the Keystore cannot be used right now. */
    fun encrypt(plaintext: String): String? {
        if (plaintext.isEmpty()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            PREFIX +
                Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
                Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        }.onFailure {
            Log.w(TAG, "secret encryption unavailable: ${it.javaClass.simpleName}")
        }.getOrNull()
    }

    /** Plaintext for a stored value; legacy plaintext passes through. */
    fun decryptOrEmpty(stored: String): String {
        if (!isEncrypted(stored)) return stored
        return runCatching {
            val parts = stored.removePrefix(PREFIX).split(":", limit = 2)
            require(parts.size == 2)
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.onFailure {
            Log.w(TAG, "stored secret did not decrypt: ${it.javaClass.simpleName}")
        }.getOrDefault("")
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let {
            return it.secretKey
        }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }
}
