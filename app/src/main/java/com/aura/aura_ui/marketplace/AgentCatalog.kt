package com.aura.aura_ui.marketplace

// ============================================================================
// Built-in agent catalog + pure enable/disable and scope logic.
//
// Every built-in agent maps to an engine that already exists in AURA
// (ecosystem Agent Network roles, Web Research, Creator Studio, Knowledge
// Hub, deterministic phone automation, memory). The marketplace does not
// invent abilities: a capability that needs a provider key says so, and the
// wiring layer must label it NOT CONFIGURED until the user adds that key.
// ============================================================================

object AgentCatalog {

    const val MAX_CUSTOM_AGENTS = 50
    const val MAX_NAME_CHARS = 60
    const val MAX_ROLE_CHARS = 120
    const val MAX_PROMPT_CHARS = 4_000
    const val MAX_ACTIVITY_ENTRIES = 300

    /**
     * Scopes a custom (profile-only) agent may ever hold. Consequential
     * scopes are excluded by design: a user-written prompt profile must not
     * be able to propose sends/deletes/integration changes.
     */
    val customAgentScopeCeiling: Set<PermissionScope> =
        PermissionScope.entries.filter { !it.consequential }.toSet()

    val builtIns: List<BuiltInAgent> = listOf(
        BuiltInAgent(
            id = "researcher",
            name = "Researcher",
            category = AgentCategory.Research,
            summary = "Web research with sources kept attached to every answer.",
            capabilities = listOf(
                AgentCapability("Search and summarise", "Answers with cited sources.", "Tavily key"),
                AgentCapability("Save research", "Stores results in your workspace.", "On-device"),
            ),
            allowedScopes = listOf(
                PermissionScope.WebSearch, PermissionScope.ReadWorkspace,
                PermissionScope.WriteWorkspace,
            ),
            defaultScopes = listOf(PermissionScope.WebSearch, PermissionScope.ReadWorkspace),
            engineRef = "ecosystem WebResearch / AgentNetwork RESEARCH",
        ),
        BuiltInAgent(
            id = "phone-automation",
            name = "Phone Automation",
            category = AgentCategory.Automation,
            summary = "Deterministic on-device phone actions, verified step by step.",
            capabilities = listOf(
                AgentCapability("Open and operate apps", "Taps and types in real apps, with verification.", "On-device"),
                AgentCapability("Routines", "Runs the routines you saved.", "On-device"),
            ),
            allowedScopes = listOf(
                PermissionScope.PhoneActions, PermissionScope.Notifications,
                PermissionScope.ReadWorkspace,
            ),
            defaultScopes = listOf(PermissionScope.PhoneActions),
            engineRef = "agent commands / AgentNetwork AUTOMATION",
        ),
        BuiltInAgent(
            id = "code-helper",
            name = "Code Helper",
            category = AgentCategory.Coding,
            summary = "Explains, writes and reviews code snippets in chat.",
            capabilities = listOf(
                AgentCapability("Write and explain code", "Code answers with explanations.", "AI provider key"),
                AgentCapability("Review a snippet", "Finds bugs in code you paste.", "AI provider key"),
            ),
            allowedScopes = listOf(PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace),
            defaultScopes = listOf(PermissionScope.ReadWorkspace),
            engineRef = "AgentNetwork CODING",
        ),
        BuiltInAgent(
            id = "creator",
            name = "Creator",
            category = AgentCategory.Creative,
            summary = "Captions, scripts, titles, hashtags and image prompts.",
            capabilities = listOf(
                AgentCapability("Write content", "Captions, scripts and titles.", "AI provider key"),
                AgentCapability("Image generation", "Only when an image provider is configured.", "Image provider"),
            ),
            allowedScopes = listOf(PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace),
            defaultScopes = listOf(PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace),
            engineRef = "ecosystem CreatorStudio / AgentNetwork CREATIVE",
        ),
        BuiltInAgent(
            id = "document-analyst",
            name = "Document Analyst",
            category = AgentCategory.Documents,
            summary = "Summarises and answers questions from documents you imported.",
            capabilities = listOf(
                AgentCapability("Summarise documents", "Short, faithful summaries.", "AI provider key"),
                AgentCapability("Answer from documents", "Says so when the answer is not in them.", "AI provider key"),
            ),
            allowedScopes = listOf(
                PermissionScope.ReadDocuments, PermissionScope.WriteWorkspace,
            ),
            defaultScopes = listOf(PermissionScope.ReadDocuments),
            engineRef = "ecosystem KnowledgeHub / AgentNetwork KNOWLEDGE",
        ),
        BuiltInAgent(
            id = "planner",
            name = "Planner",
            category = AgentCategory.Productivity,
            summary = "Tasks, reminders and day plans from your workspace.",
            capabilities = listOf(
                AgentCapability("Plan your day", "Orders tasks and reminders.", "On-device"),
                AgentCapability("Remind you", "Notifications at the time you set.", "On-device"),
            ),
            allowedScopes = listOf(
                PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace,
                PermissionScope.Notifications,
            ),
            defaultScopes = listOf(
                PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace,
                PermissionScope.Notifications,
            ),
            engineRef = "intelligence routines / ecosystem tasks",
            enabledByDefault = true,
        ),
        BuiltInAgent(
            id = "message-drafter",
            name = "Message Drafter",
            category = AgentCategory.Communication,
            summary = "Drafts messages for your review. It never sends them.",
            capabilities = listOf(
                AgentCapability("Draft messages", "Polite, clear drafts you approve first.", "AI provider key"),
            ),
            allowedScopes = listOf(
                PermissionScope.DraftMessages, PermissionScope.ReadMemory,
            ),
            defaultScopes = listOf(PermissionScope.DraftMessages),
            engineRef = "brain chat (draft only)",
        ),
        BuiltInAgent(
            id = "data-analyst",
            name = "Data Analyst",
            category = AgentCategory.DataAnalysis,
            summary = "Explains numbers and tables you provide; shows its working.",
            capabilities = listOf(
                AgentCapability("Analyse tables", "Totals, trends and plain-English findings.", "AI provider key"),
            ),
            allowedScopes = listOf(PermissionScope.ReadDocuments, PermissionScope.ReadWorkspace),
            defaultScopes = listOf(PermissionScope.ReadWorkspace),
            engineRef = "AgentNetwork CODING (analysis prompts)",
        ),
        BuiltInAgent(
            id = "project-coordinator",
            name = "Project Coordinator",
            category = AgentCategory.ProjectManagement,
            summary = "Milestones, status reports and next steps for your projects.",
            capabilities = listOf(
                AgentCapability("Status reports", "Progress from real task state, no fake percentages.", "On-device"),
                AgentCapability("Milestone tracking", "Flags milestones that are due or blocked.", "On-device"),
            ),
            allowedScopes = listOf(
                PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace,
                PermissionScope.Notifications,
            ),
            defaultScopes = listOf(PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace),
            engineRef = "ecosystem Workspace projects/tasks",
        ),
        BuiltInAgent(
            id = "security-guard",
            name = "Security Guard",
            category = AgentCategory.Security,
            summary = "Reviews permissions and integration state; warns, never changes silently.",
            capabilities = listOf(
                AgentCapability("Permission review", "Lists what AURA can access and why.", "On-device"),
                AgentCapability("Integration check", "Shows real connection-test results.", "On-device"),
            ),
            allowedScopes = listOf(PermissionScope.Notifications),
            defaultScopes = listOf(PermissionScope.Notifications),
            engineRef = "ecosystem Security / PermissionRegistry",
            enabledByDefault = true,
        ),
        BuiltInAgent(
            id = "memory-keeper",
            name = "Memory Keeper",
            category = AgentCategory.PersonalKnowledge,
            summary = "Your saved memory and notes, searchable and correctable by you.",
            capabilities = listOf(
                AgentCapability("Recall", "Answers from what you saved, labelled as such.", "On-device"),
                AgentCapability("Organise notes", "Groups related notes and documents.", "On-device"),
            ),
            allowedScopes = listOf(
                PermissionScope.ReadMemory, PermissionScope.ReadWorkspace,
                PermissionScope.WriteWorkspace,
            ),
            defaultScopes = listOf(PermissionScope.ReadMemory, PermissionScope.ReadWorkspace),
            engineRef = "agent memory / AgentNetwork MEMORY",
        ),
        BuiltInAgent(
            id = "workflow-runner",
            name = "Workflow Runner",
            category = AgentCategory.Automation,
            summary = "Runs saved workflows; approval steps always wait for you.",
            capabilities = listOf(
                AgentCapability("Run workflows", "Step-by-step, with a run log.", "On-device"),
                AgentCapability("Approval gates", "Pauses before consequential steps.", "On-device"),
            ),
            allowedScopes = listOf(
                PermissionScope.ReadWorkspace, PermissionScope.WriteWorkspace,
                PermissionScope.PhoneActions, PermissionScope.Notifications,
            ),
            defaultScopes = listOf(PermissionScope.ReadWorkspace, PermissionScope.Notifications),
            engineRef = "ecosystem WorkflowEngine",
        ),
        BuiltInAgent(
            id = "verifier",
            name = "Verifier",
            category = AgentCategory.Security,
            summary = "Checks results before they are reported as done.",
            capabilities = listOf(
                AgentCapability("Verify outcomes", "Unverified output is never called success.", "On-device"),
            ),
            allowedScopes = listOf(PermissionScope.ReadWorkspace),
            defaultScopes = listOf(PermissionScope.ReadWorkspace),
            engineRef = "AgentNetwork VERIFICATION",
            enabledByDefault = true,
        ),
        BuiltInAgent(
            id = "orchestrator",
            name = "Orchestrator",
            category = AgentCategory.Productivity,
            summary = "Routes a request to the right specialist agent.",
            capabilities = listOf(
                AgentCapability("Route requests", "Picks the specialist and shows the plan.", "AI provider key"),
            ),
            allowedScopes = listOf(PermissionScope.ReadWorkspace, PermissionScope.Notifications),
            defaultScopes = listOf(PermissionScope.ReadWorkspace),
            engineRef = "AgentNetwork ORCHESTRATOR",
        ),
    )

    fun builtInById(id: String): BuiltInAgent? = builtIns.firstOrNull { it.id == id }

    fun byCategory(category: AgentCategory): List<BuiltInAgent> =
        builtIns.filter { it.category == category }

    /** Categories that actually have at least one built-in agent, in spec order. */
    fun populatedCategories(): List<AgentCategory> =
        AgentCategory.entries.filter { byCategory(it).isNotEmpty() }

    // ── Enable / disable + scopes (pure) ─────────────────────────────────────

    /** The state in force: the user's saved row, or the catalog defaults. */
    fun effectiveState(agent: BuiltInAgent, saved: AgentUserState?): AgentUserState =
        saved?.takeIf { it.agentId == agent.id }
            ?: AgentUserState(
                agentId = agent.id,
                enabled = agent.enabledByDefault,
                grantedScopes = agent.defaultScopes,
            )

    /**
     * Enable or disable an agent. Disabling keeps the granted scopes saved
     * (so re-enabling restores them) but a disabled agent holds no effective
     * permission — see [effectiveScopes].
     */
    fun setEnabled(
        agent: BuiltInAgent,
        current: AgentUserState,
        enabled: Boolean,
        nowEpochMs: Long,
    ): AgentUserState = current.copy(enabled = enabled, updatedAtEpochMs = nowEpochMs)

    /** Scopes actually in force right now: none while the agent is disabled. */
    fun effectiveScopes(state: AgentUserState): Set<PermissionScope> =
        if (state.enabled) state.grantedScopes.toSet() else emptySet()

    /**
     * Validate a proposed scope grant for a built-in agent. A grant is legal
     * only if every scope is in the agent's allowed set. Duplicates are
     * rejected so the saved state stays canonical.
     */
    fun validateScopes(agent: BuiltInAgent, proposed: List<PermissionScope>): ValidationResult {
        val errors = mutableListOf<String>()
        if (proposed.size != proposed.toSet().size) {
            errors += "Duplicate permission scopes are not allowed."
        }
        val notAllowed = proposed.filter { it !in agent.allowedScopes }
        if (notAllowed.isNotEmpty()) {
            errors += "${agent.name} cannot be granted: " +
                notAllowed.joinToString(", ") { it.label } + "."
        }
        return ValidationResult(errors)
    }

    /** Apply a scope grant if legal; returns null (and changes nothing) if not. */
    fun setScopes(
        agent: BuiltInAgent,
        current: AgentUserState,
        proposed: List<PermissionScope>,
        nowEpochMs: Long,
    ): AgentUserState? =
        if (validateScopes(agent, proposed).isValid) {
            current.copy(grantedScopes = proposed, updatedAtEpochMs = nowEpochMs)
        } else {
            null
        }

    // ── Custom agents (profile only) ─────────────────────────────────────────

    /**
     * Validate a custom-agent profile. There is no code field to validate —
     * that is the point. Name/role/prompt are bounded plain text, and scopes
     * must stay inside [customAgentScopeCeiling].
     */
    fun validateCustomAgent(
        name: String,
        role: String,
        prompt: String,
        scopes: List<PermissionScope>,
        existingCount: Int,
        isNew: Boolean,
    ): ValidationResult {
        val errors = mutableListOf<String>()
        if (name.isBlank()) errors += "Give the agent a name."
        if (name.trim().length > MAX_NAME_CHARS) {
            errors += "Name must be at most $MAX_NAME_CHARS characters."
        }
        if (role.isBlank()) errors += "Describe the agent's role in one line."
        if (role.trim().length > MAX_ROLE_CHARS) {
            errors += "Role must be at most $MAX_ROLE_CHARS characters."
        }
        if (prompt.isBlank()) errors += "Write the instruction prompt for this agent."
        if (prompt.length > MAX_PROMPT_CHARS) {
            errors += "Prompt must be at most $MAX_PROMPT_CHARS characters."
        }
        if (scopes.size != scopes.toSet().size) {
            errors += "Duplicate permission scopes are not allowed."
        }
        val aboveCeiling = scopes.filter { it !in customAgentScopeCeiling }
        if (aboveCeiling.isNotEmpty()) {
            errors += "A custom profile agent cannot hold: " +
                aboveCeiling.joinToString(", ") { it.label } +
                ". Consequential scopes are reserved for built-in agents, " +
                "and still need your confirmation per action."
        }
        if (isNew && existingCount >= MAX_CUSTOM_AGENTS) {
            errors += "You can keep at most $MAX_CUSTOM_AGENTS custom agents."
        }
        return ValidationResult(errors)
    }

    // ── Activity log (pure) ──────────────────────────────────────────────────

    /** Prepend an entry and cap the log; newest first. */
    fun appendActivity(
        log: List<AgentActivityEntry>,
        entry: AgentActivityEntry,
    ): List<AgentActivityEntry> = (listOf(entry) + log).take(MAX_ACTIVITY_ENTRIES)

    fun activityFor(log: List<AgentActivityEntry>, agentId: String): List<AgentActivityEntry> =
        log.filter { it.agentId == agentId }
}
