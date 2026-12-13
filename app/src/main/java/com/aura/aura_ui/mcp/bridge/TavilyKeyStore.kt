package com.aura.aura_ui.mcp.bridge

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Encrypted on-device store for the Tavily API key used by the [AppWebSearchBridge].
 *
 * Backed by [EncryptedSharedPreferences] (AES-256 GCM) keyed by an Android-Keystore-
 * backed [MasterKey], so the key never appears in plaintext on disk. Shares the
 * `aura_secure_keys` file with [ProviderKeyStore] under a distinct key name.
 *
 * Failure handling mirrors [ProviderKeyStore] (v19): if the encrypted store cannot
 * open — the usual cause is restored ciphertext whose Keystore master key never
 * existed on this install — the file is deleted and encrypted creation retried
 * once. The old code fell back to PLAIN prefs over the same file, which read
 * ciphertext as garbage and then mixed a plaintext key into the encrypted file.
 * Plain fallback now happens only after the reset+retry also fails, on a fresh
 * file, so the user can still configure a key on a broken-keystore ROM.
 */
class TavilyKeyStore(context: Context) {

    private val prefs: SharedPreferences = open(context.applicationContext)

    private fun open(appContext: Context): SharedPreferences {
        fun encrypted(): SharedPreferences {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
        runCatching { encrypted() }.onSuccess { return it }
            .onFailure { Log.w(TAG, "EncryptedSharedPreferences unavailable; resetting key store file and retrying", it) }
        // Delete ONLY this file (never the master key — other stores share it).
        // Note: this also drops provider keys in the same file, exactly as
        // ProviderKeyStore's identical self-heal does; they were undecryptable.
        appContext.deleteSharedPreferences(PREFS_NAME)
        return runCatching { encrypted() }.getOrElse { t ->
            Log.w(TAG, "EncryptedSharedPreferences still unavailable, falling back to plain prefs", t)
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    /** Returns the stored key, or null if the user has not configured one. */
    fun getApiKey(): String? = prefs.getString(KEY_TAVILY, null)?.takeIf { it.isNotBlank() }

    /** Synchronous commit: a saved key must survive an immediate process kill. */
    fun setApiKey(value: String): Boolean =
        prefs.edit().putString(KEY_TAVILY, value.trim()).commit()

    fun clear(): Boolean = prefs.edit().remove(KEY_TAVILY).commit()

    fun isConfigured(): Boolean = !getApiKey().isNullOrBlank()

    companion object {
        private const val TAG = "TavilyKeyStore"
        private const val PREFS_NAME = "aura_secure_keys"
        private const val KEY_TAVILY = "tavily_api_key"
    }
}
