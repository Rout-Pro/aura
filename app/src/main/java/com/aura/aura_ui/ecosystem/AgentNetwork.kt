package com.aura.aura_ui.ecosystem

import android.content.Context
import com.aura.aura_ui.agent.commands.NaturalCommandExecutor
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.data.preferences.RecentCommandsStore
import com.aura.aura_ui.mcp.McpHealthRegistry
import com.aura.aura_ui.mcp.bridge.AppWebSearchBridge
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import com.aura.mcp.McpServerHealth
import com.aura.mcp.bridge.WebSearchResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Multi-Agent Network: one orchestrator, specialised roles, inside the
 * existing architecture. Roles are a registry + pipeline, not separate model
 * processes — deterministic work is done in code, AI work goes through the
 * single existing brain path ([EcosystemAi]) so expensive calls are never
 * duplicated, and NO role can bypass confirmation or security: consequential
 * phone actions still go through [NaturalCommandExecutor] and its own
 * confirmation rules.
 *
 * Status is real: "working" only while that role is actually running,
 * "last result" from the audit log / stores.
 */
object AgentNetwork {

    enum class RoleId {
        ORCHESTRATOR, RESEARCH, AUTOMATION, CREATIVE, CODING,
        MEMORY, KNOWLEDGE, WORKFLOW, VERIFICATION, MODEL_ROUTING,
    }

    data class Role(
        val id: RoleId,
        val title: String,
        val capability: String,
        val needsProvider: String,
    )

    val roles: List<Role> = listOf(
        Role(RoleId.ORCHESTRATOR, "Orchestrator", "Routes your request to the right specialist", "On-device"),
        Role(RoleId.RESEARCH, "Research", "Web research with sources and citations", "Tavily key"),
        Role(RoleId.AUTOMATION, "Automation", "Deterministic phone actions, verified", "On-device"),
        Role(RoleId.CREATIVE, "Creative", "Images, captions, scripts, titles, hashtags", "Pollinations / AI key"),
        Role(RoleId.CODING, "Coding", "Code help and explanations", "AI key"),
        Role(RoleId.MEMORY, "Memory", "Workspace notes, quick notes, recent commands", "On-device"),
        Role(RoleId.KNOWLEDGE, "Knowledge", "Search and answer from your documents", "On-device + AI key"),
        Role(RoleId.WORKFLOW, "Workflow", "Runs your saved workflows step by step", "On-device"),
        Role(RoleId.VERIFICATION, "Verification", "Checks results, duplicates and safety labels", "On-device"),
        Role(RoleId.MODEL_ROUTING, "Model Routing", "Picks provider + fallback order per task", "On-device"),
    )

    private val _working = MutableStateFlow<Set<RoleId>>(emptySet())
    val working: StateFlow<Set<RoleId>> = _working.asStateFlow()

    private val _lastResult = MutableStateFlow<Map<RoleId, String>>(emptyMap())
    val lastResult: StateFlow<Map<RoleId, String>> = _lastResult.asStateFlow()

    @Synchronized
    private fun setWorking(role: RoleId, active: Boolean) {
        _working.value = if (active) _working.value + role else _working.value - role
    }

    @Synchronized
    private fun recordResult(role: RoleId, summary: String) {
        _lastResult.value = _lastResult.value + (role to summary.take(160))
    }

    /** Real availability per role, from actual configuration. */
    fun availability(context: Context): Map<RoleId, String> {
        val app = context.applicationContext
        val hasText = EcosystemAi.hasTextProvider(app)
        val hasSearch = TavilyKeyStore(app).isConfigured()
        return mapOf(
            RoleId.ORCHESTRATOR to "Ready",
            RoleId.RESEARCH to if (hasSearch) "Ready" else "NOT CONFIGURED — Tavily key needed",
            RoleId.AUTOMATION to "Ready",
            RoleId.CREATIVE to if (hasText) "Ready" else "Images ready · text NOT CONFIGURED",
            RoleId.CODING to if (hasText) "Ready" else "NOT CONFIGURED — AI key needed",
            RoleId.MEMORY to "Ready",
            RoleId.KNOWLEDGE to "Ready",
            RoleId.WORKFLOW to "Ready",
            RoleId.VERIFICATION to "Ready",
            RoleId.MODEL_ROUTING to "Ready",
        )
    }

    sealed interface RoleResult {
        data class Ok(val text: String, val sources: List<String> = emptyList()) : RoleResult
        data class NotConfigured(val message: String) : RoleResult
        data class Failed(val message: String) : RoleResult
    }

    // Research cache: the same question inside 10 minutes reuses the result
    // instead of paying for a second search.
    private data class CachedResearch(val atEpochMs: Long, val result: RoleResult.Ok)
    private val researchCache = mutableMapOf<String, CachedResearch>()

    /**
     * Run one role on one request. The orchestrator picks the role when
     * [role] is ORCHESTRATOR, using deterministic keyword routing.
     */
    suspend fun run(context: Context, role: RoleId, request: String): RoleResult {
        val app = context.applicationContext
        val clean = request.trim()
        if (clean.isBlank()) return RoleResult.Failed("Write what you want this agent to do.")
        val effective = if (role == RoleId.ORCHESTRATOR) route(clean) else role
        setWorking(RoleId.ORCHESTRATOR, true)
        setWorking(effective, true)
        return try {
            val result = when (effective) {
                RoleId.ORCHESTRATOR -> RoleResult.Failed("Could not route that request.")
                RoleId.RESEARCH -> research(app, clean)
                RoleId.AUTOMATION -> automation(app, clean)
                RoleId.CREATIVE -> creative(app, clean)
                RoleId.CODING -> aiText(
                    app,
                    "You are a careful coding assistant. Answer with working code and a short " +
                        "explanation. If something is uncertain, say so.\n\nRequest: $clean",
                )
                RoleId.MEMORY -> memory(app, clean)
                RoleId.KNOWLEDGE -> knowledge(app, clean)
                RoleId.WORKFLOW -> RoleResult.Ok(
                    "Workflows run from Workflow Builder so you can see and approve each step. " +
                        "You have ${EcosystemStore.workflows.value.size} saved workflow(s).",
                )
                RoleId.VERIFICATION -> verification(app)
                RoleId.MODEL_ROUTING -> modelRouting(app)
            }
            val summary = when (result) {
                is RoleResult.Ok -> result.text.lineSequence().firstOrNull().orEmpty()
                is RoleResult.NotConfigured -> result.message
                is RoleResult.Failed -> result.message
            }
            recordResult(effective, summary)
            EcosystemStore.audit(
                app,
                roles.first { it.id == effective }.title + " agent",
                "Ran request",
                clean.take(80),
                outcome = if (result is RoleResult.Ok) "ok" else "not completed",
            )
            result
        } finally {
            setWorking(effective, false)
            setWorking(RoleId.ORCHESTRATOR, false)
        }
    }

    /** Deterministic routing — no model call spent on choosing a specialist. */
    fun route(request: String): RoleId {
        val lower = request.lowercase()
        return when {
            listOf("caption", "hashtag", "script", "image", "photo", "poster", "title likho")
                .any { it in lower } -> RoleId.CREATIVE
            listOf("code", "bug", "function", "kotlin", "python", "error fix")
                .any { it in lower } -> RoleId.CODING
            listOf("document", "pdf", "file mein", "notes mein kya", "mere documents")
                .any { it in lower } -> RoleId.KNOWLEDGE
            listOf("yaad", "remember", "memory", "maine kya kaha")
                .any { it in lower } -> RoleId.MEMORY
            listOf("open ", "kholo", "chalao", "play ", "lock", "torch", "flashlight")
                .any { it in lower } -> RoleId.AUTOMATION
            listOf("workflow", "routine chalao").any { it in lower } -> RoleId.WORKFLOW
            else -> RoleId.RESEARCH
        }
    }

    private suspend fun research(context: Context, query: String): RoleResult {
        val cacheKey = EcosystemLogic.normalize(query)
        val cached = synchronized(researchCache) { researchCache[cacheKey] }
        if (cached != null && System.currentTimeMillis() - cached.atEpochMs < 10 * 60_000L) {
            return cached.result.copy(
                text = cached.result.text + "\n\n(Reused from a search a few minutes ago — no extra search was run.)",
            )
        }
        val bridge = AppWebSearchBridge(TavilyKeyStore(context))
        if (!bridge.isConfigured()) {
            return RoleResult.NotConfigured(
                "NOT CONFIGURED — web research needs your Tavily key (Settings → Search key). " +
                    "Without it AURA will not invent current information.",
            )
        }
        return when (val result = bridge.search(query, maxResults = 5)) {
            is WebSearchResult.Success -> {
                val sources = result.results.map { "${it.title} — ${it.url}" }
                val answer = result.answer.ifBlank {
                    result.results.joinToString("\n\n") { "${it.title}\n${it.content.take(400)}" }
                }
                val ok = RoleResult.Ok(
                    text = answer.ifBlank { "Search returned sources but no summary." } +
                        "\n\nSources are listed below. Treat anything time-sensitive as " +
                        "verified only where a source says it.",
                    sources = sources,
                )
                synchronized(researchCache) {
                    researchCache[cacheKey] = CachedResearch(System.currentTimeMillis(), ok)
                }
                EcosystemStore.addResearch(
                    context,
                    EcoResearch(
                        id = EcosystemStore.newId(),
                        query = query,
                        answer = answer,
                        sources = sources,
                        providerLabel = "Tavily web search",
                        createdAtEpochMs = System.currentTimeMillis(),
                    ),
                )
                ok
            }
            is WebSearchResult.MissingApiKey -> RoleResult.NotConfigured(
                "NOT CONFIGURED — web research needs your Tavily key (Settings → Search key).",
            )
            is WebSearchResult.Error -> RoleResult.Failed("Web research failed: ${result.message}")
        }
    }

    private suspend fun automation(context: Context, request: String): RoleResult {
        // Deterministic executor only. It keeps its own confirmation rules for
        // send/post/delete; a request it does not recognise is reported
        // honestly instead of being improvised.
        val reply = NaturalCommandExecutor.tryHandle(context, request)
            ?: return RoleResult.Failed(
                "That is not a deterministic phone command AURA can run safely from here. " +
                    "Try the voice agent, or phrase it like \"open WhatsApp\" / \"torch on karo\".",
            )
        return RoleResult.Ok(reply)
    }

    private suspend fun creative(context: Context, request: String): RoleResult {
        val lower = request.lowercase()
        return if (listOf("image", "photo", "poster", "picture").any { it in lower }) {
            val file = File(
                EcosystemStore.filesDir(context),
                "creative-${System.currentTimeMillis()}.jpg",
            )
            EcosystemAi.fetchPollinationsImage(request, 1_024, 1_024, file).fold(
                onSuccess = {
                    EcosystemStore.addCreative(
                        context,
                        EcoCreative(
                            id = EcosystemStore.newId(),
                            kind = EcoCreativeKind.IMAGE.name,
                            prompt = request,
                            filePath = it.absolutePath,
                            providerLabel = "Pollinations (free)",
                            createdAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                    RoleResult.Ok("Image created and saved in Creator Studio history.")
                },
                onFailure = { RoleResult.Failed("Image generation failed: ${it.message}") },
            )
        } else {
            aiText(
                context,
                "Write creative content for this request. Give a caption, a title and " +
                    "hashtags, clearly separated.\n\nRequest: $request",
            )
        }
    }

    private suspend fun aiText(context: Context, prompt: String): RoleResult =
        when (val result = EcosystemAi.completeText(context, prompt)) {
            is EcosystemAi.TextResult.Ok -> RoleResult.Ok(result.text)
            is EcosystemAi.TextResult.NotConfigured -> RoleResult.NotConfigured(result.message)
            is EcosystemAi.TextResult.Failed -> RoleResult.Failed(result.message)
        }

    private fun memory(context: Context, query: String): RoleResult {
        EcosystemStore.hydrate(context)
        QuickNotesStore.hydrate(context)
        RecentCommandsStore.hydrate(context)
        val terms = EcosystemLogic.tokens(query)
        fun matches(text: String) = terms.isEmpty() || terms.any { it in text.lowercase() }
        val lines = mutableListOf<String>()
        EcosystemStore.notes.value.filter { matches(it.title + " " + it.body) }
            .take(5).forEach { lines += "Workspace note: ${it.title}" }
        QuickNotesStore.notes.value.filter { matches(it.text) }
            .take(5).forEach { lines += "Quick note: ${it.text.take(120)}" }
        EcosystemStore.projects.value.filter { matches(it.name + " " + it.description) }
            .take(5).forEach { lines += "Project: ${it.name}" }
        RecentCommandsStore.commands.value.take(3)
            .forEach { lines += "Recent command: ${it.text}" }
        return RoleResult.Ok(
            if (lines.isEmpty()) {
                "Nothing in your workspace notes, quick notes or projects matches that yet."
            } else {
                lines.joinToString("\n")
            },
        )
    }

    private suspend fun knowledge(context: Context, question: String): RoleResult {
        EcosystemStore.hydrate(context)
        val hits = EcosystemLogic.searchDocuments(question, EcosystemStore.documents.value)
        if (hits.isEmpty()) {
            return RoleResult.Ok(
                "That is not in your documents. Import a file in Knowledge Hub, or ask " +
                    "the Research agent for web information.",
            )
        }
        val sourceLines = hits.map { "From your document: ${it.document.name}" }
        if (!EcosystemAi.hasTextProvider(context)) {
            return RoleResult.Ok(
                "Found in your documents (keyword search — AI answer NOT CONFIGURED without a key):\n\n" +
                    hits.joinToString("\n\n") { "${it.document.name}: ${it.snippet}" },
                sources = sourceLines,
            )
        }
        val contextBlock = hits.joinToString("\n\n") {
            "[${it.document.name}]\n${it.document.text.take(2_500)}"
        }
        val prompt = "Answer the question using ONLY the document excerpts below. " +
            "Name the document for every fact. If the excerpts do not contain the answer, " +
            "say exactly: That is not in your documents.\n\nQuestion: $question\n\n" +
            EcosystemLogic.untrustedBlock("the user's imported documents", contextBlock)
        return when (val result = EcosystemAi.completeText(context, prompt, temperature = 0.2)) {
            is EcosystemAi.TextResult.Ok -> RoleResult.Ok(result.text, sources = sourceLines)
            is EcosystemAi.TextResult.NotConfigured -> RoleResult.NotConfigured(result.message)
            is EcosystemAi.TextResult.Failed -> RoleResult.Failed(result.message)
        }
    }

    private fun verification(context: Context): RoleResult {
        EcosystemStore.hydrate(context)
        val duplicates = EcosystemLogic.findDuplicates(EcosystemStore.allItemRefs())
        val injectionDocs = EcosystemStore.documents.value
            .filter { EcosystemLogic.looksLikeInjection(it.text) }
        val mcp = when (McpHealthRegistry.health.value) {
            is McpServerHealth.Listening -> "MCP server is listening on your local network."
            is McpServerHealth.Starting -> "MCP server is starting."
            is McpServerHealth.Crashed -> "MCP server crashed — see the MCP tab."
            is McpServerHealth.Stopped -> "MCP server is stopped."
        }
        return RoleResult.Ok(
            buildString {
                appendLine("Verification check (on-device, no model call):")
                appendLine("• Possible duplicates needing your review: ${duplicates.size}")
                appendLine(
                    "• Documents containing instruction-like text (treated as data, never obeyed): " +
                        injectionDocs.size,
                )
                appendLine("• $mcp")
                append("• Nothing was auto-merged, auto-posted or auto-deleted.")
            },
        )
    }

    private fun modelRouting(context: Context): RoleResult {
        val statuses = EcosystemAi.providerStatuses(context)
        val brains = EcosystemAi.textBrains(context)
        return RoleResult.Ok(
            buildString {
                appendLine("Capability routing right now:")
                appendLine(
                    "• AI text: " + if (brains.isEmpty()) {
                        "NOT CONFIGURED — no provider key saved"
                    } else {
                        brains.joinToString(" → ") { it.endpoint.displayName } + " (fallback order)"
                    },
                )
                statuses.filter { it.id in setOf("pollinations-image", "elevenlabs", "piper", "tavily", "video-generation") }
                    .forEach {
                        appendLine("• ${it.capability}: ${it.displayName} — ${if (it.configured) "ready" else "NOT CONFIGURED"}")
                    }
                append("Change keys and order in Model Manager.")
            },
        )
    }
}
