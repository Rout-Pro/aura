package com.aura.aura_ui.agent.llm

import org.json.JSONObject
import java.net.URI

/**
 * Local / offline brain (v19, Team J): the user's own PC on the same Wi-Fi running
 * Ollama or LM Studio. No internet, no API key — the phone talks straight to the
 * PC over the LAN, so this file is mostly a **gate**: cleartext http is allowed
 * ONLY to an address that is provably on the local network (private / loopback /
 * link-local IP, mDNS `.local`, or a single-label LAN hostname). A public host
 * over http is refused outright, so neither a key (there is none) nor the user's
 * prompts can ever be sent in the clear to the internet through this path.
 *
 * Why this exists alongside the custom-endpoint screen: that screen validates
 * through `McpUrlValidator`, which is https-only with a localhost carve-out — a
 * real LAN address (`http://192.168.1.5:11434`) is rejected there. This is the
 * LAN-shaped validator that flow was missing; the endpoint it produces is a
 * normal [LlmEndpoint] (`requiresKey = false`), so `AuraAgent.savedCredentials`
 * and `BrainChat.resolve` pick it up with no further plumbing once it is saved
 * through [LocalModelActivator].
 */
enum class LocalModelKind(val displayName: String, val defaultPort: Int, val endpointId: String) {
    OLLAMA("Ollama (home PC)", 11434, "custom:local-ollama"),
    LM_STUDIO("LM Studio (home PC)", 1234, "custom:local-lm-studio"),

    /** Any other OpenAI-compatible server on the LAN (llama.cpp, Jan, text-gen-webui…). */
    OPENAI_COMPAT_LOCAL("Local server (OpenAI-compatible)", 8080, "custom:local-openai"),
}

/** A validated local-server address. Construct only via [LocalAddressValidator]. */
data class LocalModelConfig(
    val kind: LocalModelKind,
    /** Lowercase host as entered (IP literal, `*.local`, or single-label LAN name). */
    val host: String,
    val port: Int,
    /** https to a LAN address is allowed (user's own reverse proxy); http is the norm. */
    val useHttps: Boolean = false,
) {
    val scheme: String get() = if (useHttps) "https" else "http"

    /** Host-only base, the shape [OpenAiCompatProvider] requires (Koog replaces the path). */
    val baseUrl: String
        get() = if (host.contains(':')) "$scheme://[$host]:$port" else "$scheme://$host:$port"

    /** Human line for settings: where Iris will talk, and that no key is involved. */
    fun describe(): String = "$baseUrl — no API key needed, stays on your Wi-Fi."

    /**
     * The [LlmEndpoint] the rest of the app consumes. Both Ollama and LM Studio
     * serve the OpenAI wire at `/v1`, so chat + model list share one shape.
     * [selectedModel] becomes [LlmEndpoint.defaultModelId] so a fresh activation
     * never falls back to some other provider's model id.
     */
    fun endpoint(selectedModel: String = ""): LlmEndpoint = LlmEndpoint(
        id = kind.endpointId,
        displayName = kind.displayName,
        baseUrl = baseUrl,
        chatCompletionsPath = "/v1/chat/completions",
        modelsUrl = "$baseUrl/v1/models",
        authScheme = AuthScheme.NONE,
        modelListStyle = ModelListStyle.OPENAI_DATA,
        visionInference = VisionInference.GENERIC,
        reasoningInference = ReasoningInference.NONE,
        // Plain wire, and do NOT splice `parallel_tool_calls` — strict local
        // servers (some llama.cpp builds) 400 on fields they do not know.
        profile = ProviderProfile(acceptsParallelToolCallsField = false),
        isBuiltIn = false,
        keyHint = "",
        keyUrl = "",
        requiresKey = false,
        defaultModelId = selectedModel.trim(),
    )

    companion object {
        /** Shown wherever the address is entered — the no-key fact, said plainly. */
        const val NO_KEY_NOTE =
            "No API key needed. Iris talks directly to your PC on the same Wi-Fi; " +
                "nothing goes to the internet. The PC must stay on with Ollama / LM Studio running."
    }
}

/**
 * Parses what a user actually types — `192.168.1.5`, `192.168.1.5:11434`,
 * `http://192.168.1.5:11434/v1`, `my-pc.local:1234` — into a [LocalModelConfig],
 * or refuses with a reason the settings UI can show verbatim.
 *
 * Refusals that matter:
 *  - public IP / public hostname over http (cleartext to the internet — never);
 *  - userinfo (`http://user:pass@…`), query, fragment (credential smuggling);
 *  - a path other than `` or `/v1` (the `/v1` people paste from docs is stripped);
 *  - 0.0.0.0 / multicast / CGNAT 100.64.0.0/10 (that range is ISP space as often
 *    as it is a tailnet, so it is not provably "my home PC").
 */
object LocalAddressValidator {

    fun parse(rawInput: String, kind: LocalModelKind): Result<LocalModelConfig> {
        val input = rawInput.trim()
        if (input.isEmpty()) return fail("Enter your PC's address, e.g. 192.168.1.5:${kind.defaultPort}")
        if (input.length > 200) return fail("That address is too long to be a PC address.")
        if (input.any { it.isWhitespace() }) return fail("The address has spaces in it — check and try again.")

        val withScheme = if ("://" in input) input else "http://$input"
        val uri = runCatching { URI(withScheme) }.getOrNull()
            ?: return fail("That does not look like an address. Try 192.168.1.5:${kind.defaultPort}")
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") {
            return fail("Only http:// (or https://) addresses work here.")
        }
        if (uri.userInfo != null) return fail("Remove the username/password part — a local server needs no key.")
        if (uri.query != null || uri.fragment != null) return fail("Remove the ?… / #… part of the address.")
        val path = uri.path.orEmpty().trimEnd('/')
        if (path.isNotEmpty() && path != "/v1") {
            return fail("Enter just the PC address (no page path), e.g. 192.168.1.5:${kind.defaultPort}")
        }
        // URI.getHost() returns null for underscores and some odd names; fall back
        // to the authority so the error below can name the real problem.
        val host = (uri.host ?: uri.authority?.substringBefore(':'))
            ?.trim('[', ']')?.lowercase()?.trimEnd('.')
            ?: return fail("That address has no PC name/IP in it.")
        if (host.isEmpty()) return fail("That address has no PC name/IP in it.")
        val port = when {
            uri.port == -1 -> kind.defaultPort
            uri.port in 1..65535 -> uri.port
            else -> return fail("Port ${uri.port} is not valid (1–65535).")
        }
        if (!isLocalHost(host)) {
            return fail(
                "\"$host\" is not on your home network. Iris only talks to a local PC " +
                    "(like 192.168.x.x) over http — a public address would send your " +
                    "chats over the internet without encryption, so it is blocked. " +
                    "Use the PC's Wi-Fi address, or a cloud provider in Settings → Brain.",
            )
        }
        return Result.success(LocalModelConfig(kind, host, port, useHttps = scheme == "https"))
    }

    private fun fail(message: String): Result<LocalModelConfig> =
        Result.failure(IllegalArgumentException(message))

    /**
     * True only for addresses that cannot leave the LAN: loopback, RFC-1918
     * private, link-local, IPv6 loopback/ULA/link-local, `localhost`, mDNS
     * `.local`, reserved-private suffixes (`.lan`, `.home`, `.internal`), and
     * single-label hostnames (router-DNS names like `mypc` — a name with no dot
     * cannot be a public DNS name).
     */
    fun isLocalHost(hostRaw: String): Boolean {
        val host = hostRaw.trim('[', ']').lowercase().trimEnd('.')
        if (host.isEmpty()) return false
        if (host == "localhost") return true
        parseIpv4(host)?.let { return isPrivateIpv4(it) }
        if (host.contains(':')) return isPrivateIpv6(host)
        // Something that looks like a broken IPv4 (digits+dots only) is not a hostname.
        if (host.all { it.isDigit() || it == '.' }) return false
        if (!host.all { it.isLetterOrDigit() || it == '-' || it == '.' }) return false
        if (host.startsWith('-') || host.startsWith('.') || ".." in host) return false
        if ('.' !in host) return true // single-label LAN name, e.g. "mypc"
        return host.endsWith(".local") || host.endsWith(".lan") ||
            host.endsWith(".home") || host.endsWith(".internal")
    }

    /** Strict dotted-quad parse; leading zeros rejected (octal ambiguity in some stacks). */
    internal fun parseIpv4(host: String): IntArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = IntArray(4)
        for ((i, part) in parts.withIndex()) {
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return null
            if (part.length > 1 && part[0] == '0') return null
            val value = part.toInt()
            if (value > 255) return null
            out[i] = value
        }
        return out
    }

    internal fun isPrivateIpv4(o: IntArray): Boolean = when {
        o[0] == 127 -> true                       // loopback
        o[0] == 10 -> true                        // 10.0.0.0/8
        o[0] == 172 && o[1] in 16..31 -> true     // 172.16.0.0/12
        o[0] == 192 && o[1] == 168 -> true        // 192.168.0.0/16
        o[0] == 169 && o[1] == 254 -> true        // link-local
        else -> false                             // incl. 0.0.0.0, multicast, CGNAT, public
    }

    internal fun isPrivateIpv6(host: String): Boolean {
        val h = host.substringBefore('%') // drop zone id
        if (h == "::1") return true
        val first = h.split(':').firstOrNull { it.isNotEmpty() } ?: return false
        val head = first.toIntOrNull(16) ?: return false
        return when {
            head in 0xfc00..0xfdff -> true        // fc00::/7 unique-local
            head in 0xfe80..0xfebf -> true        // fe80::/10 link-local
            else -> false
        }
    }

    /**
     * Runtime re-check for a stored/loaded config: a config that no longer
     * validates (hand-edited prefs, restored backup) must not be dialled.
     */
    fun isStillLocal(config: LocalModelConfig): Boolean = isLocalHost(config.host)
}

/**
 * Vision guess for local model ids. Local servers publish no modality field, so
 * this is the honest heuristic set for models people actually run at home —
 * wider than [ModelCatalog]'s generic markers (llava/moondream/minicpm-v carry
 * none of those). A wrong *positive* costs one failed image turn; a wrong
 * negative silently blinds screen automation, so the bias is deliberate.
 */
internal fun localModelVision(id: String): Boolean {
    val l = id.lowercase()
    if ("embedding" in l || "embed" in l) return false
    return listOf(
        "vision", "llava", "bakllava", "moondream", "minicpm-v", "minicpmv",
        "-vl", "vl-", "pixtral", "gemma3", "gemma-3", "qwen2.5-vl", "qwen2-vl",
        "llama3.2-vision", "llama-3.2-vision", "internvl", "cogvlm", "mllama",
    ).any { it in l }
}

/**
 * Ollama's native `/api/tags` shape: `{ "models": [ { "name": "llama3.1:8b", … } ] }`.
 * Preferred over `/v1/models` for Ollama because it also proves the server really
 * is Ollama and lists models even before any is loaded into memory.
 */
internal fun parseOllamaTags(body: String): List<ModelInfo> {
    val models = JSONObject(body).optJSONArray("models") ?: return emptyList()
    return (0 until models.length()).mapNotNull { i ->
        val m = models.optJSONObject(i) ?: return@mapNotNull null
        val id = m.optString("name").ifBlank { m.optString("model") }
            .takeIf { it.isNotBlank() } ?: return@mapNotNull null
        ModelInfo(
            id = id,
            visionCapable = localModelVision(id),
            ownedBy = "ollama",
            // Local models are free by construction — the "Free only" filter stays honest.
            isFree = true,
        )
    }.distinctBy { it.id }.sortedWith(compareByDescending<ModelInfo> { it.visionCapable }.thenBy { it.id })
}

/** Re-flag an OpenAI-shape listing with the local vision heuristic + free=true. */
internal fun relabelLocalModels(models: List<ModelInfo>): List<ModelInfo> =
    models.map { it.copy(visionCapable = localModelVision(it.id), isFree = true) }
        .distinctBy { it.id }
        .sortedWith(compareByDescending<ModelInfo> { it.visionCapable }.thenBy { it.id })
