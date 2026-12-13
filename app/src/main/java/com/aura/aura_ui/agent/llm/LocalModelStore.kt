package com.aura.aura_ui.agent.llm

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import com.aura.aura_ui.mcp.bridge.CustomEndpointStore
import com.aura.aura_ui.mcp.bridge.ProviderKeyStore

/**
 * Persistence + activation for the local brain (v19, Team J).
 *
 * The address/model themselves hold no secret (there is no key), so they live in
 * plain private prefs. Activation goes through the EXISTING stores —
 * [CustomEndpointStore] for the endpoint, [ProviderKeyStore] for the selection —
 * which is what makes the local PC the real brain: `AuraAgent.savedCredentials`
 * and `BrainChat.resolve` already resolve `custom:…` endpoints with
 * `requiresKey = false` and an empty key, on the same Wi-Fi, with no internet.
 *
 * Fallback is explicit, never silent: [activate] remembers which provider was
 * selected before, and [restorePrevious] puts it back when the user asks (PC
 * off, leaving home…). Nothing here auto-switches providers on a failure — the
 * error surfaces with the suggestion, the user decides.
 */
class LocalModelStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Saved address + chosen model, or null when never configured / no longer valid. */
    fun load(): SavedLocalModel? {
        val kindName = prefs.getString(KEY_KIND, null) ?: return null
        val kind = runCatching { LocalModelKind.valueOf(kindName) }.getOrNull() ?: return null
        val host = prefs.getString(KEY_HOST, null)?.takeIf { it.isNotBlank() } ?: return null
        val port = prefs.getInt(KEY_PORT, kind.defaultPort)
        val config = LocalModelConfig(
            kind = kind,
            host = host,
            port = port,
            useHttps = prefs.getBoolean(KEY_HTTPS, false),
        )
        // A stored address that is not provably LAN-local is treated as absent:
        // it could only have got there by tampering or a crafted restore.
        if (!LocalAddressValidator.isStillLocal(config)) return null
        return SavedLocalModel(config, prefs.getString(KEY_MODEL, null)?.takeIf { it.isNotBlank() })
    }

    fun save(config: LocalModelConfig, modelId: String?) {
        prefs.edit()
            .putString(KEY_KIND, config.kind.name)
            .putString(KEY_HOST, config.host)
            .putInt(KEY_PORT, config.port)
            .putBoolean(KEY_HTTPS, config.useHttps)
            .putString(KEY_MODEL, modelId?.trim()?.takeIf { it.isNotBlank() })
            .apply()
    }

    fun clear() {
        prefs.edit()
            .remove(KEY_KIND).remove(KEY_HOST).remove(KEY_PORT)
            .remove(KEY_HTTPS).remove(KEY_MODEL)
            .apply()
    }

    /** Provider selected before the local brain took over (for one-tap fallback). */
    var previousEndpointId: String?
        get() = prefs.getString(KEY_PREVIOUS_ENDPOINT, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_PREVIOUS_ENDPOINT, value).apply()
        }

    data class SavedLocalModel(val config: LocalModelConfig, val modelId: String?)

    companion object {
        private const val PREFS = "iris_local_model"
        private const val KEY_KIND = "kind"
        private const val KEY_HOST = "host"
        private const val KEY_PORT = "port"
        private const val KEY_HTTPS = "https"
        private const val KEY_MODEL = "model"
        private const val KEY_PREVIOUS_ENDPOINT = "previous_endpoint"
    }
}

object LocalModelActivator {

    /**
     * Make [config] + [modelId] the active brain. Call only after a successful
     * [LocalModelClient.testConnection] — activating an unproven address would
     * leave the user with a dead brain and no explanation.
     *
     * @return the endpoint id now selected.
     */
    fun activate(context: Context, config: LocalModelConfig, modelId: String): String {
        require(LocalAddressValidator.isStillLocal(config)) { "Not a local-network address" }
        require(modelId.isNotBlank()) { "Pick a model first" }
        val app = context.applicationContext
        val store = LocalModelStore(app)
        val keys = ProviderKeyStore(app)
        val current = keys.getSelectedEndpointId()
        if (current != config.kind.endpointId) store.previousEndpointId = current

        CustomEndpointStore(EncryptedJsonStore(app, CustomEndpointStore.STORE_NAME))
            .upsert(config.endpoint(modelId))
        keys.setSelectedModel(config.kind.endpointId, modelId)
        keys.setSelectedEndpointId(config.kind.endpointId)
        store.save(config, modelId)
        return config.kind.endpointId
    }

    /** True when the local PC is the currently selected brain. */
    fun isActive(context: Context): Boolean {
        val saved = LocalModelStore(context).load() ?: return false
        return ProviderKeyStore(context).getSelectedEndpointId() == saved.config.kind.endpointId
    }

    /**
     * One-tap fallback to whatever provider was selected before the local brain
     * (the "PC band hai" path). Returns the restored endpoint id, or null when
     * there is nothing sensible to restore — the caller then sends the user to
     * Settings → Brain instead of guessing.
     */
    fun restorePrevious(context: Context): String? {
        val app = context.applicationContext
        val previous = LocalModelStore(app).previousEndpointId ?: return null
        val known = LlmEndpointCatalog.builtinById(previous) != null ||
            CustomEndpointStore(EncryptedJsonStore(app, CustomEndpointStore.STORE_NAME))
                .list().any { it.id == previous }
        if (!known) return null
        ProviderKeyStore(app).setSelectedEndpointId(previous)
        return previous
    }

    /**
     * Forget the local server entirely: selection falls back first (never leave
     * the brain pointing at a deleted endpoint), then the stored endpoint and
     * address are removed.
     */
    fun forget(context: Context) {
        val app = context.applicationContext
        val saved = LocalModelStore(app).load()
        if (isActive(app) && restorePrevious(app) == null) {
            // Never leave the brain pointing at an endpoint being deleted.
            ProviderKeyStore(app).setSelectedEndpointId(LlmEndpointCatalog.GROQ_ID)
        }
        if (saved != null) {
            CustomEndpointStore(EncryptedJsonStore(app, CustomEndpointStore.STORE_NAME))
                .remove(saved.config.kind.endpointId)
        }
        LocalModelStore(app).clear()
    }
}
