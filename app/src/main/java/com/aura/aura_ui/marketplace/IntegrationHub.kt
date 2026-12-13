package com.aura.aura_ui.marketplace

import kotlinx.serialization.Serializable

// ============================================================================
// Integration Hub model (AURA 7.0).
//
// One honest status per integration. The rule that matters:
//   "Working" can ONLY be reached through a recorded, successful connection
//   test. Saving a key, toggling a switch, or importing state can never
//   produce Working. Any configuration change after a successful test drops
//   the status back to Untested until it is tested again.
//
// Integrations use each provider's official route only (the user's own API
// key / official sign-in). Nothing here bypasses a third-party restriction,
// and keys themselves are never stored in this model — they stay in the
// existing encrypted key stores (ProviderKeyStore / TavilyKeyStore /
// ElevenLabsSettings), referenced by id only.
// ============================================================================

/** Integration status. Names are exact per the AURA 7.0 spec. */
@Serializable
enum class IntegrationStatus(val label: String) {
    NotConfigured("NOT CONFIGURED"),
    Configured("Configured"),
    Untested("Untested"),
    Working("Working"),
    Error("Error"),
    Disconnected("Disconnected"),
}

@Serializable
enum class IntegrationKind { AiProvider, Search, Voice, Messaging, Device, Cloud, Custom }

/**
 * A known integration AURA can connect to. [configRef] names where its
 * credentials/settings already live in the app (documentation for wiring);
 * this package never holds the secret itself.
 */
@Serializable
data class IntegrationDef(
    val id: String,
    val name: String,
    val kind: IntegrationKind,
    val summary: String,
    val capabilities: List<String>,
    /** Permissions this integration needs, in plain words. */
    val permissions: List<String>,
    /** True when the user must supply their own key/account for it to work. */
    val needsUserKey: Boolean,
    val configRef: String,
)

/** One recorded connection test. The only evidence that can justify Working. */
@Serializable
data class ConnectionTestResult(
    val atEpochMs: Long,
    val success: Boolean,
    /** Human-readable outcome, e.g. "Tavily returned 3 sources." Never a key. */
    val detail: String,
)

/**
 * Saved state for one integration. [status] is derived/checked by
 * [IntegrationHub] transitions; [IntegrationHub.sanitise] repairs any state
 * that claims Working without a successful test (e.g. hand-edited import).
 */
@Serializable
data class IntegrationState(
    val integrationId: String,
    val status: IntegrationStatus = IntegrationStatus.NotConfigured,
    /** When credentials/settings were last saved; 0 = never. */
    val configuredAtEpochMs: Long = 0L,
    /** Last successful connection; 0 = never connected successfully. */
    val lastConnectionEpochMs: Long = 0L,
    val lastTest: ConnectionTestResult? = null,
    val lastError: String = "",
    val disconnectedAtEpochMs: Long = 0L,
)

object IntegrationHub {

    /**
     * Integrations that exist in AURA today. Anything not in this list is
     * not claimed. Providers mirror LlmEndpointCatalog / EcosystemAi;
     * status starts NotConfigured until the user configures and tests.
     */
    val catalog: List<IntegrationDef> = listOf(
        IntegrationDef(
            id = "gemini", name = "Gemini", kind = IntegrationKind.AiProvider,
            summary = "Google Gemini models for chat, reasoning and vision.",
            capabilities = listOf("Text", "Vision", "Live voice (where enabled)"),
            permissions = listOf("Internet", "Your Gemini API key"),
            needsUserKey = true, configRef = "ProviderKeyStore endpoint 'gemini'",
        ),
        IntegrationDef(
            id = "groq", name = "Groq", kind = IntegrationKind.AiProvider,
            summary = "Fast open-model inference through your Groq key.",
            capabilities = listOf("Text"),
            permissions = listOf("Internet", "Your Groq API key"),
            needsUserKey = true, configRef = "ProviderKeyStore endpoint 'groq'",
        ),
        IntegrationDef(
            id = "openrouter", name = "OpenRouter", kind = IntegrationKind.AiProvider,
            summary = "Many models behind one OpenRouter key.",
            capabilities = listOf("Text", "Vision (model dependent)"),
            permissions = listOf("Internet", "Your OpenRouter API key"),
            needsUserKey = true, configRef = "ProviderKeyStore endpoint 'openrouter'",
        ),
        IntegrationDef(
            id = "openai", name = "OpenAI", kind = IntegrationKind.AiProvider,
            summary = "OpenAI models through your own key.",
            capabilities = listOf("Text", "Vision"),
            permissions = listOf("Internet", "Your OpenAI API key"),
            needsUserKey = true, configRef = "ProviderKeyStore endpoint 'openai'",
        ),
        IntegrationDef(
            id = "anthropic", name = "Anthropic (Claude)", kind = IntegrationKind.AiProvider,
            summary = "Claude models through your own key.",
            capabilities = listOf("Text", "Vision"),
            permissions = listOf("Internet", "Your Anthropic API key"),
            needsUserKey = true, configRef = "ProviderKeyStore endpoint 'anthropic'",
        ),
        IntegrationDef(
            id = "custom-endpoint", name = "Custom AI endpoint", kind = IntegrationKind.Custom,
            summary = "An OpenAI-compatible endpoint you configure yourself.",
            capabilities = listOf("Text"),
            permissions = listOf("Internet", "Endpoint URL and key you supply"),
            needsUserKey = true, configRef = "CustomEndpointStore",
        ),
        IntegrationDef(
            id = "tavily", name = "Tavily Search", kind = IntegrationKind.Search,
            summary = "Web search with sources for research answers.",
            capabilities = listOf("Web search"),
            permissions = listOf("Internet", "Your Tavily API key"),
            needsUserKey = true, configRef = "TavilyKeyStore",
        ),
        IntegrationDef(
            id = "elevenlabs", name = "ElevenLabs Voice", kind = IntegrationKind.Voice,
            summary = "Natural text-to-speech voices through your ElevenLabs key.",
            capabilities = listOf("Text to speech"),
            permissions = listOf("Internet", "Your ElevenLabs API key"),
            needsUserKey = true, configRef = "ElevenLabsSettings",
        ),
        IntegrationDef(
            id = "piper", name = "Piper (on-device)", kind = IntegrationKind.Voice,
            summary = "Offline voices that run on this phone. No key, no cloud.",
            capabilities = listOf("Offline text to speech"),
            permissions = listOf("Storage for downloaded voice models"),
            needsUserKey = false, configRef = "LocalVoiceModels / LocalVoices",
        ),
        IntegrationDef(
            id = "telegram-bot", name = "Telegram Bot", kind = IntegrationKind.Messaging,
            summary = "Remote commands through a Telegram bot you created yourself.",
            capabilities = listOf("Remote commands from your own chat"),
            permissions = listOf("Internet", "Bot token you created in BotFather"),
            needsUserKey = true, configRef = "sms TelegramCommandService settings",
        ),
        IntegrationDef(
            id = "remote-sms", name = "Remote SMS", kind = IntegrationKind.Messaging,
            summary = "Owner-number-only SMS commands to this phone.",
            capabilities = listOf("Remote commands from your own number"),
            permissions = listOf("SMS receive", "Your owner number"),
            needsUserKey = false, configRef = "sms RemoteSmsManager settings",
        ),
        IntegrationDef(
            id = "mcp-servers", name = "MCP Servers", kind = IntegrationKind.Device,
            summary = "Model Context Protocol servers you add and approve.",
            capabilities = listOf("Tools from servers you configured"),
            permissions = listOf("Per-server approval", "Secrets in encrypted store"),
            needsUserKey = false, configRef = "McpServerStore / McpSecretStore",
        ),
        IntegrationDef(
            id = "firebase", name = "Firebase", kind = IntegrationKind.Cloud,
            summary = "Optional cloud services. Needs a real Firebase project config.",
            capabilities = listOf("Sign-in (when configured)", "Crash reporting (when configured)"),
            permissions = listOf("Internet", "A real google-services.json"),
            needsUserKey = true, configRef = "google-services.json (placeholder = NOT CONFIGURED)",
        ),
    )

    fun defById(id: String): IntegrationDef? = catalog.firstOrNull { it.id == id }

    fun initialState(integrationId: String): IntegrationState =
        IntegrationState(integrationId = integrationId)

    // ── State transitions (pure) ─────────────────────────────────────────────
    //
    // NotConfigured ──save──▶ Configured ──awaiting test──▶ Untested
    // Untested/Configured ──test pass──▶ Working
    // Untested/Configured/Working ──test fail──▶ Error
    // Working/Error ──config change──▶ Untested   (must re-test)
    // any ──disconnect──▶ Disconnected ──save again──▶ Configured
    // Disconnected/Configured ──remove config──▶ NotConfigured

    /**
     * Credentials/settings were saved. From NotConfigured/Disconnected this
     * lands on Configured; if it was Working/Error, the change invalidates
     * the old test, so it lands on Untested. Never lands on Working.
     */
    fun markConfigured(state: IntegrationState, nowEpochMs: Long): IntegrationState =
        state.copy(
            status = when (state.status) {
                IntegrationStatus.Working, IntegrationStatus.Error,
                IntegrationStatus.Untested,
                -> IntegrationStatus.Untested
                else -> IntegrationStatus.Configured
            },
            configuredAtEpochMs = nowEpochMs,
            disconnectedAtEpochMs = 0L,
        )

    /** Configured but not yet tested in its current form. */
    fun markUntested(state: IntegrationState): IntegrationState =
        if (state.status == IntegrationStatus.Configured) {
            state.copy(status = IntegrationStatus.Untested)
        } else {
            state
        }

    /**
     * Record a real connection test. This is the ONLY transition that can
     * produce Working, and only on success. A test cannot be recorded for
     * an integration with nothing configured or while disconnected.
     * Returns null when the transition is illegal.
     */
    fun recordTest(state: IntegrationState, result: ConnectionTestResult): IntegrationState? {
        if (state.status == IntegrationStatus.NotConfigured ||
            state.status == IntegrationStatus.Disconnected
        ) {
            return null
        }
        return if (result.success) {
            state.copy(
                status = IntegrationStatus.Working,
                lastTest = result,
                lastConnectionEpochMs = result.atEpochMs,
                lastError = "",
            )
        } else {
            state.copy(
                status = IntegrationStatus.Error,
                lastTest = result,
                lastError = result.detail,
            )
        }
    }

    /** Disconnect: stops use, keeps history, forgets nothing silently. */
    fun disconnect(state: IntegrationState, nowEpochMs: Long): IntegrationState =
        state.copy(
            status = IntegrationStatus.Disconnected,
            disconnectedAtEpochMs = nowEpochMs,
        )

    /** Configuration removed entirely: back to NotConfigured, history kept. */
    fun clearConfiguration(state: IntegrationState): IntegrationState =
        state.copy(
            status = IntegrationStatus.NotConfigured,
            configuredAtEpochMs = 0L,
            disconnectedAtEpochMs = 0L,
            lastError = "",
        )

    /**
     * Repair a state that claims more than its evidence allows. Working
     * without a successful recorded test becomes Untested; Error without a
     * failed test or error text becomes Untested. Applied on load/import so
     * a hand-edited file can never fabricate a Working integration.
     */
    fun sanitise(state: IntegrationState): IntegrationState = when {
        state.status == IntegrationStatus.Working && state.lastTest?.success != true ->
            state.copy(status = IntegrationStatus.Untested)
        state.status == IntegrationStatus.Error &&
            state.lastTest?.success != false && state.lastError.isBlank() ->
            state.copy(status = IntegrationStatus.Untested)
        else -> state
    }

    /** True only when Working is backed by a successful recorded test. */
    fun isHonestlyWorking(state: IntegrationState): Boolean =
        state.status == IntegrationStatus.Working && state.lastTest?.success == true

    /**
     * Status after checking the real credential store. [storeConfigured] is
     * that live check (null = no store to check, trust the saved state):
     *  - store empty → NOT CONFIGURED, whatever was saved before (key removed);
     *  - store has a key but saved state says NotConfigured → Untested
     *    (configured in its own settings screen, never tested here);
     *  - Disconnected stays Disconnected until the user reconnects.
     */
    fun effectiveStatus(
        state: IntegrationState,
        storeConfigured: Boolean?,
    ): IntegrationStatus {
        val saved = sanitise(state).status
        if (storeConfigured == null) return saved
        if (!storeConfigured) return IntegrationStatus.NotConfigured
        return when (saved) {
            IntegrationStatus.NotConfigured -> IntegrationStatus.Untested
            else -> saved
        }
    }

    /** One-line honest status for UI lists. */
    fun statusLine(state: IntegrationState): String = when (sanitise(state).status) {
        IntegrationStatus.NotConfigured -> "NOT CONFIGURED — add your key/account to use this."
        IntegrationStatus.Configured -> "Configured — run a connection test to verify."
        IntegrationStatus.Untested -> "Untested — not verified yet. Run a connection test."
        IntegrationStatus.Working -> "Working — last test passed."
        IntegrationStatus.Error ->
            "Error — ${state.lastError.ifBlank { "last connection test failed." }}"
        IntegrationStatus.Disconnected -> "Disconnected — reconnect and test to use again."
    }
}
