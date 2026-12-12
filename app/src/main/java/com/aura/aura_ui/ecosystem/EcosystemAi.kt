package com.aura.aura_ui.ecosystem

import android.content.Context
import com.aura.aura_ui.agent.conversation.Brain
import com.aura.aura_ui.agent.conversation.BrainChat
import com.aura.aura_ui.agent.llm.AuthScheme
import com.aura.aura_ui.agent.llm.LlmEndpointCatalog
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import com.aura.aura_ui.mcp.bridge.AppWebSearchBridge
import com.aura.aura_ui.mcp.bridge.CustomEndpointStore
import com.aura.aura_ui.mcp.bridge.ProviderKeyStore
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import com.aura.aura_ui.voice.ElevenLabsSettings
import com.aura.aura_ui.voice.LocalVoiceModels
import com.aura.aura_ui.voice.LocalVoices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Provider layer for the ecosystem: who can do what, in which fallback order,
 * and the real calls behind Creator Studio / Knowledge Hub / Agent Network.
 *
 * Reuses the existing brain (ProviderKeyStore + LlmEndpointCatalog +
 * BrainChat) — keys stay in the existing encrypted store, are never logged,
 * never put in a prompt, and are only ever sent to their own provider.
 * A provider without a key is NOT CONFIGURED, and says so.
 */
object EcosystemAi {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    data class ProviderStatus(
        val id: String,
        val displayName: String,
        val capability: String,
        val configured: Boolean,
        val detail: String,
        val isSelected: Boolean = false,
    )

    /** Every provider the ecosystem knows about, with honest configured state. */
    fun providerStatuses(context: Context): List<ProviderStatus> {
        val app = context.applicationContext
        val store = ProviderKeyStore(app)
        val selectedId = store.getSelectedEndpointId()
        val out = mutableListOf<ProviderStatus>()

        LlmEndpointCatalog.BUILTINS.forEach { endpoint ->
            val configured = !endpoint.requiresKey || store.isConfigured(endpoint.id)
            val model = store.getSelectedModel(endpoint.id) ?: endpoint.defaultModelId
            out += ProviderStatus(
                id = endpoint.id,
                displayName = endpoint.displayName,
                capability = "AI text · reasoning · coding · captions",
                configured = configured,
                detail = when {
                    !configured -> "NOT CONFIGURED — add your API key in Brain settings"
                    model.isBlank() -> "Key saved · pick a model in Brain settings"
                    else -> "Key saved · model $model"
                },
                isSelected = endpoint.id == selectedId,
            )
        }
        runCatching {
            CustomEndpointStore(EncryptedJsonStore(app, CustomEndpointStore.STORE_NAME))
                .list()
        }.getOrDefault(emptyList()).forEach { endpoint ->
            val configured = !endpoint.requiresKey || store.isConfigured(endpoint.id)
            out += ProviderStatus(
                id = endpoint.id,
                displayName = endpoint.displayName,
                capability = "AI text (custom endpoint)",
                configured = configured,
                detail = if (configured) "Configured" else "NOT CONFIGURED — no key saved",
                isSelected = endpoint.id == selectedId,
            )
        }

        out += ProviderStatus(
            id = "pollinations-image",
            displayName = "Pollinations",
            capability = "Image generation",
            configured = true,
            detail = "Free endpoint · no key needed · availability depends on the service",
        )
        out += ProviderStatus(
            id = "video-generation",
            displayName = "Video generation",
            capability = "Text-to-video",
            configured = false,
            detail = "NOT CONFIGURED — no working free provider. Script & scene planning work as text.",
        )
        val elevenConfigured = ElevenLabsSettings.hasKey(app)
        out += ProviderStatus(
            id = "elevenlabs",
            displayName = "ElevenLabs",
            capability = "Premium voice (text-to-speech)",
            configured = elevenConfigured,
            detail = when {
                !elevenConfigured -> "NOT CONFIGURED — add your key in Voice settings"
                ElevenLabsSettings.enabled(app) -> "Key saved · switched on"
                else -> "Key saved · switched off in Voice settings"
            },
        )
        val piperReady = LocalVoices.all.any { LocalVoiceModels.isReady(app, it.model) }
        out += ProviderStatus(
            id = "piper",
            displayName = "Piper (on-device)",
            capability = "Offline voice",
            configured = piperReady,
            detail = if (piperReady) {
                "Voice model downloaded · works offline"
            } else {
                "NOT CONFIGURED — download a voice in Voice settings"
            },
        )
        val tavily = TavilyKeyStore(app).isConfigured()
        out += ProviderStatus(
            id = "tavily",
            displayName = "Tavily",
            capability = "Web search with sources",
            configured = tavily,
            detail = if (tavily) {
                "Key saved · web research ready"
            } else {
                "NOT CONFIGURED — add your key in Settings → Search key"
            },
        )
        return out
    }

    /** True when at least one AI-text provider can actually be called. */
    fun hasTextProvider(context: Context): Boolean = textBrains(context).isNotEmpty()

    /**
     * Callable brains in fallback order: selected provider first, then other
     * configured providers. A provider counts only with a key (or keyless
     * local endpoint) AND a model id — otherwise it cannot honestly be called.
     */
    fun textBrains(context: Context): List<Brain> {
        val app = context.applicationContext
        val store = ProviderKeyStore(app)
        val selectedId = store.getSelectedEndpointId()
        val endpoints = LlmEndpointCatalog.BUILTINS + runCatching {
            CustomEndpointStore(EncryptedJsonStore(app, CustomEndpointStore.STORE_NAME)).list()
        }.getOrDefault(emptyList())
        val options = endpoints.map { endpoint ->
            EcosystemLogic.ProviderOption(
                id = endpoint.id,
                displayName = endpoint.displayName,
                configured = (!endpoint.requiresKey || store.isConfigured(endpoint.id)) &&
                    (store.getSelectedModel(endpoint.id) ?: endpoint.defaultModelId).isNotBlank(),
                capability = "text",
            )
        }
        val orderedIds = EcosystemLogic.routingOrder(options, selectedId).map { it.id }
        return orderedIds.mapNotNull { id ->
            val endpoint = endpoints.firstOrNull { it.id == id } ?: return@mapNotNull null
            val model = store.getSelectedModel(id) ?: endpoint.defaultModelId
            val key = if (endpoint.requiresKey) store.getKey(id) ?: return@mapNotNull null else ""
            Brain(endpoint, key, model)
        }
    }

    sealed interface TextResult {
        data class Ok(val text: String, val providerLabel: String) : TextResult
        data class NotConfigured(val message: String) : TextResult
        data class Failed(val message: String) : TextResult
    }

    /**
     * One AI text call with provider fallback. Each configured provider is
     * tried at most once — no duplicate expensive calls. The prompt must
     * never contain a key; untrusted content goes through
     * [EcosystemLogic.untrustedBlock] at the call site.
     */
    suspend fun completeText(context: Context, prompt: String, temperature: Double = 0.4): TextResult {
        val brains = textBrains(context)
        if (brains.isEmpty()) {
            return TextResult.NotConfigured(
                "NOT CONFIGURED — no AI provider key is saved yet. Add a free Gemini key " +
                    "in Agent → Brain, then try again.",
            )
        }
        var lastProvider = ""
        for (brain in brains) {
            lastProvider = brain.endpoint.displayName
            val text = BrainChat.complete(brain, prompt, temperature, http)
            if (!text.isNullOrBlank()) {
                return TextResult.Ok(text.trim(), "${brain.endpoint.displayName} · ${brain.modelId}")
            }
        }
        return TextResult.Failed(
            "The AI provider did not answer (last tried: $lastProvider). " +
                "Check your connection and key, then retry.",
        )
    }

    // ── Connection tests: one light, real call per provider ────────────────

    suspend fun testProvider(context: Context, providerId: String): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        when (providerId) {
            "pollinations-image" -> {
                val file = File(EcosystemStore.filesDir(app), "provider-test.jpg")
                val result = fetchPollinationsImage("a small green circle on white", 64, 64, file)
                file.delete()
                result.fold(
                    onSuccess = { "Connected — Pollinations returned a real test image." },
                    onFailure = { "Not reachable: ${it.message}" },
                )
            }
            "elevenlabs" -> {
                val key = ElevenLabsSettings.apiKey(app)
                    ?: return@withContext "NOT CONFIGURED — no ElevenLabs key saved."
                runCatching {
                    val request = Request.Builder()
                        .url("https://api.elevenlabs.io/v1/user")
                        .header("xi-api-key", key)
                        .build()
                    http.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            "Connected — ElevenLabs accepted your key."
                        } else {
                            "ElevenLabs answered HTTP ${response.code} — key may be wrong or out of quota."
                        }
                    }
                }.getOrElse { "Not reachable: ${it.message ?: "network error"}" }
            }
            "piper" -> {
                val ready = LocalVoices.all.count { LocalVoiceModels.isReady(app, it.model) }
                if (ready > 0) {
                    "Ready — $ready Piper voice model(s) downloaded, works offline."
                } else {
                    "NOT CONFIGURED — no Piper voice downloaded yet."
                }
            }
            "tavily" -> {
                val bridge = AppWebSearchBridge(TavilyKeyStore(app))
                if (!bridge.isConfigured()) {
                    "NOT CONFIGURED — no Tavily key saved."
                } else {
                    when (val result = bridge.search("AURA connection test", maxResults = 1)) {
                        is com.aura.mcp.bridge.WebSearchResult.Success ->
                            "Connected — Tavily returned ${result.results.size} source(s). (This test used one search.)"
                        is com.aura.mcp.bridge.WebSearchResult.MissingApiKey ->
                            "NOT CONFIGURED — no Tavily key saved."
                        is com.aura.mcp.bridge.WebSearchResult.Error ->
                            "Tavily error: ${result.message}"
                    }
                }
            }
            "video-generation" ->
                "NOT CONFIGURED — no working free video provider. Nothing to test."
            else -> testLlmEndpoint(app, providerId)
        }
    }

    private fun testLlmEndpoint(context: Context, endpointId: String): String {
        val store = ProviderKeyStore(context)
        val endpoint = LlmEndpointCatalog.builtinById(endpointId)
            ?: runCatching {
                CustomEndpointStore(EncryptedJsonStore(context, CustomEndpointStore.STORE_NAME))
                    .list().firstOrNull { it.id == endpointId }
            }.getOrNull()
            ?: return "Unknown provider."
        val key = if (endpoint.requiresKey) {
            store.getKey(endpointId) ?: return "NOT CONFIGURED — no key saved for ${endpoint.displayName}."
        } else {
            ""
        }
        return runCatching {
            val builder = Request.Builder().url(endpoint.modelsUrl)
            when (endpoint.authScheme) {
                AuthScheme.BEARER -> if (key.isNotBlank()) builder.header("Authorization", "Bearer $key")
                AuthScheme.X_GOOG_API_KEY -> builder.header("x-goog-api-key", key)
                AuthScheme.ANTHROPIC_X_API_KEY -> {
                    builder.header("x-api-key", key)
                    builder.header("anthropic-version", "2023-06-01")
                }
                AuthScheme.NONE -> Unit
            }
            http.newCall(builder.build()).execute().use { response ->
                if (response.isSuccessful) {
                    "Connected — ${endpoint.displayName} accepted your key."
                } else {
                    "${endpoint.displayName} answered HTTP ${response.code} — key may be wrong or out of quota."
                }
            }
        }.getOrElse { "Not reachable: ${it.message ?: "network error"}" }
    }

    /** Save a key for an LLM endpoint into the existing encrypted store. */
    fun saveLlmKey(context: Context, endpointId: String, key: String) {
        ProviderKeyStore(context.applicationContext).setKey(endpointId, key)
    }

    fun clearLlmKey(context: Context, endpointId: String) {
        ProviderKeyStore(context.applicationContext).clearKey(endpointId)
    }

    fun selectEndpoint(context: Context, endpointId: String) {
        ProviderKeyStore(context.applicationContext).setSelectedEndpointId(endpointId)
    }

    // ── Pollinations image generation (real provider, honest failure) ─────

    /**
     * Fetch a real generated image from Pollinations' free endpoint into
     * [destination]. Any failure — HTTP error, non-image body, timeout — is
     * returned as a failure; a placeholder image is never written.
     */
    suspend fun fetchPollinationsImage(
        prompt: String,
        width: Int,
        height: Int,
        destination: File,
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val encoded = URLEncoder.encode(prompt.trim(), "UTF-8").replace("+", "%20")
            val seed = (System.currentTimeMillis() % 1_000_000).toInt()
            val url = "https://image.pollinations.ai/prompt/$encoded" +
                "?width=$width&height=$height&seed=$seed&nologo=true"
            val request = Request.Builder().url(url).header("Accept", "image/*").build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("Pollinations answered HTTP ${response.code}. Try again in a moment.")
                }
                val bytes = response.body?.bytes() ?: error("Pollinations returned an empty response.")
                if (bytes.size < 1_024 || !looksLikeImage(bytes)) {
                    error("Pollinations did not return a valid image. Nothing was saved.")
                }
                destination.parentFile?.mkdirs()
                destination.writeBytes(bytes)
                destination
            }
        }
    }

    private fun looksLikeImage(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val jpeg = bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val png = bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()
        val webp = bytes[0] == 'R'.code.toByte() && bytes[8] == 'W'.code.toByte()
        return jpeg || png || webp
    }
}
