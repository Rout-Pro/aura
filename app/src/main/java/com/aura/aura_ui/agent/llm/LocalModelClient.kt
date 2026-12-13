package com.aura.aura_ui.agent.llm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Real network leg for the local brain (v19, Team J). Every call here actually
 * dials the user's PC — there is no cached "connected" state and no fake success:
 * [testConnection] succeeds only when the server answered with a model list.
 *
 * Safety shape:
 *  - the config is re-validated as LAN-local before every request
 *    ([LocalAddressValidator.isStillLocal]), so a tampered stored address is
 *    never dialled;
 *  - redirects are NOT followed — a LAN box answering `302 → http://public…`
 *    must not be able to bounce prompts (or anything else) off the network;
 *  - no Authorization header is ever sent: there is no key, and inventing one
 *    would only teach a rogue LAN device to expect credentials.
 */
class LocalModelClient(
    private val http: OkHttpClient = defaultHttp(),
) {

    /** What a successful probe learned — shown verbatim in settings. */
    data class Probe(
        val config: LocalModelConfig,
        val models: List<ModelInfo>,
        val latencyMs: Long,
    ) {
        val summary: String
            get() = "Connected to ${config.baseUrl} in ${latencyMs} ms — " +
                "${models.size} model(s) found. No API key needed."
    }

    /**
     * Typed, user-readable failures. [fallbackSuggestion] is the honest next step
     * when the PC cannot serve — never a silent switch to another provider.
     */
    sealed class LocalModelError(
        val userMessage: String,
        val fallbackSuggestion: String,
    ) : Exception(userMessage) {

        class Unreachable(config: LocalModelConfig) : LocalModelError(
            "Could not reach ${config.baseUrl}. The PC may be off/asleep, " +
                "${config.kind.displayName.substringBefore(" (")} may not be running, " +
                "or the phone and PC may be on different Wi-Fi networks.",
            "Turn the PC on, start the local server, keep both on the same Wi-Fi — " +
                "or switch back to your cloud provider in Settings → Brain.",
        )

        class TimedOut(config: LocalModelConfig) : LocalModelError(
            "${config.baseUrl} did not answer in time. The PC is reachable but the " +
                "server is busy or still starting.",
            "Wait a few seconds and test again, or switch back to your cloud provider " +
                "in Settings → Brain.",
        )

        class NameNotFound(config: LocalModelConfig) : LocalModelError(
            "Could not find \"${config.host}\" on your network. The PC name may be " +
                "wrong, or the router does not resolve it.",
            "Use the PC's IP address instead (like 192.168.1.5:${config.port}) — " +
                "your router's device list shows it.",
        )

        class WrongService(config: LocalModelConfig, code: Int) : LocalModelError(
            "Something answered at ${config.baseUrl} (HTTP $code) but it does not look " +
                "like ${config.kind.displayName.substringBefore(" (")}. Check the port — " +
                "Ollama uses 11434, LM Studio uses 1234.",
            "Fix the address/port and test again, or switch back to your cloud " +
                "provider in Settings → Brain.",
        )

        class AuthRequired(config: LocalModelConfig) : LocalModelError(
            "The server at ${config.baseUrl} is asking for a key (HTTP 401/403). " +
                "Iris sends no key to a local server by design.",
            "Turn off authentication in the local server's settings (it is on your " +
                "own Wi-Fi), then test again.",
        )

        class NoModels(config: LocalModelConfig) : LocalModelError(
            "Connected to ${config.baseUrl}, but no model is available yet.",
            when (config.kind) {
                LocalModelKind.OLLAMA ->
                    "On the PC run:  ollama pull llama3.1:8b   (or any model), then test again."
                LocalModelKind.LM_STUDIO ->
                    "In LM Studio on the PC, download a model and load it in the Local Server tab, then test again."
                LocalModelKind.OPENAI_COMPAT_LOCAL ->
                    "Load a model in your local server, then test again."
            },
        )

        class NotLocal(config: LocalModelConfig) : LocalModelError(
            "\"${config.host}\" is not a home-network address, so Iris will not " +
                "send chats to it without encryption.",
            "Enter the PC's Wi-Fi address (like 192.168.1.5:${config.port}), or use " +
                "a cloud provider in Settings → Brain.",
        )

        class BadReply(config: LocalModelConfig) : LocalModelError(
            "The server at ${config.baseUrl} answered, but not in a shape Iris " +
                "understands. It may not be an OpenAI-compatible local server.",
            "Check that Ollama / LM Studio is the thing running on that port.",
        )
    }

    /**
     * Real connection test: fetch the model list from the PC. Success means the
     * server answered AND at least one model exists ([LocalModelError.NoModels]
     * otherwise — "connected but useless" must not read as ready).
     */
    suspend fun testConnection(config: LocalModelConfig): Result<Probe> {
        val started = System.currentTimeMillis()
        // mapCatching, not map: Result.map rethrows transform exceptions, and
        // NoModels must arrive as a failure the UI can render, not a crash.
        return fetchModels(config).mapCatching { models ->
            if (models.isEmpty()) throw LocalModelError.NoModels(config)
            Probe(config, models, System.currentTimeMillis() - started)
        }
    }

    /** The PC's real model list, vision models first. */
    suspend fun fetchModels(config: LocalModelConfig): Result<List<ModelInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!LocalAddressValidator.isStillLocal(config)) {
                    throw LocalModelError.NotLocal(config)
                }
                when (config.kind) {
                    LocalModelKind.OLLAMA -> fetchOllamaModels(config)
                    LocalModelKind.LM_STUDIO, LocalModelKind.OPENAI_COMPAT_LOCAL ->
                        fetchOpenAiModels(config)
                }
            }.recoverCatching { t ->
                if (t is CancellationException) throw t
                throw mapError(config, t)
            }
        }

    /**
     * One real chat turn against [modelId] — proves the model itself answers,
     * not just that the server lists it. Local first-token can be slow while the
     * model loads into PC memory, hence the generous read timeout on this leg.
     * Returns the assistant text; throws [LocalModelError] on failure.
     */
    suspend fun verifyChat(config: LocalModelConfig, modelId: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!LocalAddressValidator.isStillLocal(config)) {
                    throw LocalModelError.NotLocal(config)
                }
                val body = JSONObject().apply {
                    put("model", modelId)
                    put(
                        "messages",
                        JSONArray().put(
                            JSONObject().put("role", "user")
                                .put("content", "Reply with exactly: OK"),
                        ),
                    )
                    put("max_tokens", 16)
                    put("stream", false)
                }.toString()
                val request = Request.Builder()
                    .url("${config.baseUrl}/v1/chat/completions")
                    .post(body.toRequestBody(JSON_MEDIA))
                    .build()
                chatHttp.newCall(request).execute().use { resp ->
                    when {
                        resp.code == 401 || resp.code == 403 ->
                            throw LocalModelError.AuthRequired(config)
                        !resp.isSuccessful ->
                            throw LocalModelError.WrongService(config, resp.code)
                    }
                    val text = JSONObject(resp.body?.string().orEmpty())
                        .optJSONArray("choices")?.optJSONObject(0)
                        ?.optJSONObject("message")?.optString("content")
                        ?.takeIf { it.isNotBlank() }
                        ?: throw LocalModelError.BadReply(config)
                    text.trim()
                }
            }.recoverCatching { t ->
                if (t is CancellationException) throw t
                throw mapError(config, t)
            }
        }

    // ── wire legs ────────────────────────────────────────────────────────────

    private fun fetchOllamaModels(config: LocalModelConfig): List<ModelInfo> {
        // Native /api/tags first (proves it is Ollama, lists unloaded models);
        // an older/proxied Ollama that 404s there still gets its /v1 chance.
        val tags = get(config, "${config.baseUrl}/api/tags", allow404 = true)
        if (tags != null) {
            return runCatching { parseOllamaTags(tags) }
                .getOrElse { throw LocalModelError.BadReply(config) }
        }
        return fetchOpenAiModels(config)
    }

    private fun fetchOpenAiModels(config: LocalModelConfig): List<ModelInfo> {
        val body = get(config, "${config.baseUrl}/v1/models", allow404 = false)
            ?: throw LocalModelError.BadReply(config)
        val parsed = runCatching { ModelCatalog.parseOpenAiShape(config.endpoint(), body) }
            .getOrElse { throw LocalModelError.BadReply(config) }
        return relabelLocalModels(parsed)
    }

    /** GET [url]; null only for an allowed 404. No auth header — ever. */
    private fun get(config: LocalModelConfig, url: String, allow404: Boolean): String? {
        val request = Request.Builder().url(url).get().build()
        http.newCall(request).execute().use { resp ->
            when {
                resp.isSuccessful -> return resp.body?.string().orEmpty()
                resp.code == 404 && allow404 -> return null
                resp.code == 401 || resp.code == 403 ->
                    throw LocalModelError.AuthRequired(config)
                else -> throw LocalModelError.WrongService(config, resp.code)
            }
        }
    }

    private fun mapError(config: LocalModelConfig, t: Throwable): Throwable = when (t) {
        is LocalModelError -> t
        is UnknownHostException -> LocalModelError.NameNotFound(config)
        is SocketTimeoutException -> LocalModelError.TimedOut(config)
        is ConnectException -> LocalModelError.Unreachable(config)
        // Any other IO failure on a LAN dial (reset, no route to host, …) reads
        // the same to the user: the PC is not answering.
        is IOException -> LocalModelError.Unreachable(config)
        else -> t
    }

    private val chatHttp: OkHttpClient by lazy {
        http.newBuilder()
            .readTimeout(120, TimeUnit.SECONDS)
            .callTimeout(150, TimeUnit.SECONDS)
            .build()
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun defaultHttp(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            // A redirect off the LAN must never be followed with user data.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }
}
