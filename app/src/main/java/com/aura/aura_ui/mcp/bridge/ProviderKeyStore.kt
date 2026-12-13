package com.aura.aura_ui.mcp.bridge

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aura.aura_ui.agent.llm.GenerationConfig
import com.aura.aura_ui.agent.llm.LlmEndpointCatalog
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Encrypted on-device store for the on-device agent's **LLM endpoint** secrets and
 * selection: one API key per endpoint id, plus the currently selected endpoint and
 * its model id (D2).
 *
 * Keyed by endpoint **id string** — any id in [LlmEndpointCatalog.BUILTINS], or `"custom:<slug>"`.
 * The five original built-in ids (`groq`, `openrouter`, `gemini`, `openai`, `anthropic`) equal the
 * pre-D2 lowercased enum names, so `keyNameFor` reproduces the old pref names
 * (`provider_key_groq`, …) exactly — a user upgrading keeps every saved key with zero migration.
 * Presets added later carry no such constraint; they simply must never collide with those five.
 *
 * Mirrors [TavilyKeyStore] exactly (AES-256 GCM via an Android-Keystore [MasterKey],
 * with a graceful plain-prefs fallback on ROMs with broken keystores) and shares
 * the same `aura_secure_keys` prefs file — only the key names differ, so provider
 * keys live alongside the Tavily/Exa keys without a second encrypted store.
 */
class ProviderKeyStore(context: Context) {

    /**
     * B2 — whether the API keys are actually at-rest encrypted. False means the Keystore was broken
     * and we fell back to plaintext prefs; the Settings UI should warn the user (their provider keys
     * are stored in the clear) rather than reporting silent success. Failing closed is wrong here —
     * it would make the app unusable on a broken ROM — so keys are still stored, but not silently.
     */
    val isEncrypted: Boolean

    private val prefs: SharedPreferences

    init {
        // Process-wide singleton (see sharedPrefs): ProviderKeyStore is
        // constructed all over the app — per agent run, per chat, per
        // settings visit — and building a MasterKey + EncryptedSharedPreferences
        // each time pays Keystore + crypto setup on the caller's thread for
        // an identical handle onto the same file.
        val shared = sharedPrefs(context)
        prefs = shared.prefs
        isEncrypted = shared.encrypted
    }

    /** Per-endpoint API key. Returns null when the user has not configured one. */
    fun getKey(endpointId: String): String? =
        prefs.getString(keyNameFor(endpointId), null)?.takeIf { it.isNotBlank() }

    /**
     * Save [value] for [endpointId] synchronously (commit, not apply): the
     * user typed this key once and must never be asked for it again just
     * because the process died before an async apply() reached disk.
     * Returns false only if the disk write itself failed. Never logs the key.
     */
    fun setKey(endpointId: String, value: String): Boolean =
        prefs.edit().putString(keyNameFor(endpointId), value.trim()).commit()

    fun clearKey(endpointId: String): Boolean =
        prefs.edit().remove(keyNameFor(endpointId)).commit()

    /**
     * Every configured endpoint id → API key, for the encrypted settings
     * backup (Settings → Backup & Restore). Reads through the same encrypted
     * prefs handle, so values are decrypted in memory only and must go
     * straight into the passphrase-encrypted export — never to a log or a
     * plaintext file. Includes custom endpoints (their ids are not known to
     * the built-in catalog, so enumerating the store is the only complete way).
     */
    fun snapshotKeys(): Map<String, String> =
        prefs.all.entries.mapNotNull { (name, value) ->
            val id = name.removePrefix(KEY_PREFIX).takeIf { name.startsWith(KEY_PREFIX) }
            val key = (value as? String)?.takeIf { it.isNotBlank() }
            if (id != null && key != null && isValidEndpointIdForRestore(id)) id to key else null
        }.toMap()

    /** Every endpoint id → selected model id, for the encrypted settings backup. */
    fun snapshotModels(): Map<String, String> =
        prefs.all.entries.mapNotNull { (name, value) ->
            val id = name.removePrefix(MODEL_PREFIX).takeIf { name.startsWith(MODEL_PREFIX) }
            val model = (value as? String)?.takeIf { it.isNotBlank() }
            if (id != null && model != null && isValidEndpointIdForRestore(id)) id to model else null
        }.toMap()

    /**
     * Restore keys/models/selection from a decrypted settings backup in one
     * synchronous commit, so a fresh install has every key after a single
     * import. Entries with implausible endpoint ids are skipped (a crafted
     * backup must not write arbitrary pref names). Existing keys for
     * endpoints absent from the backup are left untouched.
     */
    fun restoreSnapshot(
        keys: Map<String, String>,
        selectedEndpointId: String?,
        models: Map<String, String>,
    ): Boolean {
        val editor = prefs.edit()
        keys.forEach { (id, key) ->
            if (isValidEndpointIdForRestore(id) && key.isNotBlank()) {
                editor.putString(keyNameFor(id), key.trim())
            }
        }
        models.forEach { (id, model) ->
            if (isValidEndpointIdForRestore(id) && model.isNotBlank()) {
                editor.putString(keyModelFor(id), model.trim())
            }
        }
        if (!selectedEndpointId.isNullOrBlank() &&
            isValidEndpointIdForRestore(selectedEndpointId)
        ) {
            editor.putString(KEY_SELECTED_PROVIDER, selectedEndpointId)
        }
        return editor.commit()
    }

    fun isConfigured(endpointId: String): Boolean = !getKey(endpointId).isNullOrBlank()

    /** The endpoint the agent should use. Defaults to Groq; legacy uppercase values are normalized. */
    fun getSelectedEndpointId(): String =
        prefs.getString(KEY_SELECTED_PROVIDER, null)?.let { normalizeSelectedId(it) }
            ?: LlmEndpointCatalog.GROQ_ID

    fun setSelectedEndpointId(endpointId: String) {
        prefs.edit().putString(KEY_SELECTED_PROVIDER, endpointId).apply()
    }

    /** The model id selected for [endpointId], or null if none chosen yet. */
    fun getSelectedModel(endpointId: String): String? =
        prefs.getString(keyModelFor(endpointId), null)?.takeIf { it.isNotBlank() }

    fun setSelectedModel(endpointId: String, modelId: String) {
        prefs.edit().putString(keyModelFor(endpointId), modelId.trim()).apply()
    }

    /**
     * The selected model's context window in tokens, or null when the provider never told us.
     *
     * Stored at model-selection time because that is the only moment the number is in hand:
     * `ModelCatalog.fetch` reads it from the provider's own `/models` listing (`context_window` on
     * the OpenAI shape, `inputTokenLimit` on Gemini's), and a run cannot afford a network call to
     * re-learn it. Providers that publish no limit — and every custom endpoint — simply leave this
     * unset, which callers must treat as "unknown" rather than "zero".
     */
    fun getSelectedModelContextWindow(endpointId: String): Int? =
        prefs.getInt(keyCtxFor(endpointId), 0).takeIf { it > 0 }

    /**
     * Whether the selected model can accept image parts — **tri-state on purpose**.
     *
     * `true` / `false` when the provider's `/models` listing told us; `null` when it did not, which
     * includes every custom endpoint. Callers must treat null as "declare vision anyway": a false
     * negative silently disables screen automation, which is a worse failure than one honest 400.
     *
     * Stored at model-selection time for the same reason as the context window — that is the only
     * moment the fact is in hand, and a run cannot afford a network call to re-learn it.
     */
    fun getSelectedModelVisionCapable(endpointId: String): Boolean? =
        if (prefs.contains(keyVisionFor(endpointId))) prefs.getBoolean(keyVisionFor(endpointId), true) else null

    fun setSelectedModelVisionCapable(endpointId: String, visionCapable: Boolean?) {
        prefs.edit().apply {
            if (visionCapable != null) putBoolean(keyVisionFor(endpointId), visionCapable)
            else remove(keyVisionFor(endpointId))
        }.apply()
    }

    fun setSelectedModelContextWindow(endpointId: String, contextWindow: Int?) {
        prefs.edit().apply {
            if (contextWindow != null && contextWindow > 0) putInt(keyCtxFor(endpointId), contextWindow)
            else remove(keyCtxFor(endpointId))
        }.apply()
    }

    /**
     * The per-endpoint generation controls (thinking level + temperature, D2 piece 2). Absent or
     * corrupt storage decodes to [GenerationConfig] defaults — so an upgrading user, or one who
     * never opened the controls, drives the agent with a byte-identical request to before.
     */
    fun getGeneration(endpointId: String): GenerationConfig =
        decodeGeneration(prefs.getString(keyGenFor(endpointId), null))

    fun setGeneration(endpointId: String, config: GenerationConfig) {
        prefs.edit().putString(keyGenFor(endpointId), JSON.encodeToString(config)).apply()
    }

    /**
     * The user's opt-in per-run request cap for this endpoint, or null for "no cap" (the default).
     *
     * Per-endpoint rather than global because the thing it protects is per-key: a free tier with a
     * daily request allowance wants a cap so one runaway run cannot spend the day, and a paid key
     * wants nothing of the sort. The app cannot tell which a given key is, so it asks.
     *
     * Stored as 0-means-unset rather than a nullable, matching [getSelectedModelContextWindow] —
     * a cap of zero would mean a run that cannot make its first call, so the value is not lost.
     */
    fun getRunMaxRequests(endpointId: String): Int? =
        prefs.getInt(keyRunCapFor(endpointId), 0).takeIf { it > 0 }

    fun setRunMaxRequests(endpointId: String, maxRequests: Int?) {
        prefs.edit().apply {
            if (maxRequests != null && maxRequests > 0) putInt(keyRunCapFor(endpointId), maxRequests)
            else remove(keyRunCapFor(endpointId))
        }.apply()
    }

    companion object {
        private const val TAG = "ProviderKeyStore"

        /** The one encrypted (or fallback plain) prefs handle for the process. */
        private class SharedPrefs(val prefs: SharedPreferences, val encrypted: Boolean)

        @Volatile
        private var shared: SharedPrefs? = null

        /**
         * Double-checked locking: the fast path is a volatile read, and the
         * expensive MasterKey/EncryptedSharedPreferences construction happens
         * exactly once per process, on whichever thread gets here first.
         * Built from the application context so the static handle never pins
         * an Activity. Caching the plain-prefs fallback too is deliberate:
         * encrypted and plain handles onto the same file must never coexist
         * (each would read the other's values as garbage), so the first
         * verdict — encrypted or fallback — stands for the process, exactly
         * as the B2 warning in the Settings UI reports it.
         */
        private fun sharedPrefs(context: Context): SharedPrefs {
            shared?.let { return it }
            return synchronized(this) {
                shared?.let { return@synchronized it }
                val appContext = context.applicationContext
                val encrypted = runCatching {
                    val masterKey = MasterKey.Builder(appContext)
                        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                        .build()
                    EncryptedSharedPreferences.create(
                        appContext,
                        PREFS_NAME,
                        masterKey,
                        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                    )
                }
                val created = if (encrypted.isSuccess) {
                    SharedPrefs(encrypted.getOrThrow(), encrypted = true)
                } else {
                    // Self-heal: the usual cause is Android Auto Backup /
                    // device transfer restoring this file's ciphertext onto
                    // an install whose Keystore master key never existed
                    // there (backup rules now exclude the file, but installs
                    // already poisoned stay poisoned). Those entries are
                    // undecryptable forever; falling back to plain prefs on
                    // top of them reads garbage and mixes plaintext into the
                    // ciphertext file. Delete ONLY this file (never the
                    // master key — other encrypted stores share it) and
                    // retry encrypted once; the user re-enters keys once
                    // (or imports a settings backup) and they persist.
                    Log.w(
                        TAG,
                        "EncryptedSharedPreferences unavailable; resetting key store file and retrying",
                        encrypted.exceptionOrNull(),
                    )
                    appContext.deleteSharedPreferences(PREFS_NAME)
                    val retried = runCatching {
                        val masterKey = MasterKey.Builder(appContext)
                            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                            .build()
                        EncryptedSharedPreferences.create(
                            appContext,
                            PREFS_NAME,
                            masterKey,
                            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                        )
                    }
                    if (retried.isSuccess) {
                        SharedPrefs(retried.getOrThrow(), encrypted = true)
                    } else {
                        Log.w(
                            TAG,
                            "EncryptedSharedPreferences still unavailable, falling back to plain prefs",
                            retried.exceptionOrNull(),
                        )
                        SharedPrefs(
                            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
                            encrypted = false,
                        )
                    }
                }
                shared = created
                created
            }
        }
        // Shared with TavilyKeyStore — same encrypted file, distinct key names.
        private const val PREFS_NAME = "aura_secure_keys"
        private const val KEY_SELECTED_PROVIDER = "provider_selected"
        private const val KEY_PREFIX = "provider_key_"
        private const val MODEL_PREFIX = "provider_model_"

        /**
         * Endpoint ids that may be written back from a settings backup:
         * built-ins ("gemini") and custom ids ("custom:<slug>") only.
         * Anything else (path separators, whitespace, absurd length) is
         * rejected so a crafted backup cannot plant arbitrary pref names.
         * Pure + public so the contract is unit-tested without Android.
         */
        fun isValidEndpointIdForRestore(endpointId: String): Boolean =
            endpointId.length in 1..64 &&
                endpointId.all { it.isLetterOrDigit() || it == ':' || it == '-' || it == '_' }

        private val JSON = Json { ignoreUnknownKeys = true }

        // Pref-name derivation kept in the companion + PUBLIC so the migration contract is
        // unit-tested without an Android runtime. Built-in endpoint ids are the legacy lowercased
        // enum names, so these reproduce the pre-D2 pref names exactly ("provider_key_groq", …) —
        // a user upgrading keeps their saved key.
        fun keyNameFor(endpointId: String) = "provider_key_$endpointId"
        fun keyModelFor(endpointId: String) = "provider_model_$endpointId"
        fun keyGenFor(endpointId: String) = "provider_gen_$endpointId"
        fun keyCtxFor(endpointId: String) = "provider_ctx_$endpointId"
        fun keyVisionFor(endpointId: String) = "provider_vision_$endpointId"
        fun keyRunCapFor(endpointId: String) = "provider_runcap_$endpointId"

        /**
         * Decode stored generation JSON, failing safe to defaults. PUBLIC + pure so the
         * absent/corrupt → default contract is unit-tested without an Android runtime.
         */
        fun decodeGeneration(raw: String?): GenerationConfig =
            raw?.let { runCatching { JSON.decodeFromString<GenerationConfig>(it) }.getOrNull() }
                ?: GenerationConfig()

        /**
         * The legacy `provider_selected` value was the UPPERCASE enum name ("GROQ"); the new value
         * is the endpoint id ("groq"). A value that matches a legacy built-in name (case-insensitively)
         * maps to that built-in's id; anything else (a real endpoint id incl. "custom:…") passes through.
         */
        fun normalizeSelectedId(stored: String): String =
            LlmEndpointCatalog.builtinById(stored.lowercase())?.id ?: stored
    }
}
