package com.aura.aura_ui.marketplace

import kotlinx.serialization.Serializable

// ============================================================================
// AURA 7.0 — Agent Marketplace / Integration Hub / Workflow Templates /
// Advanced Automation Routines: shared vocabulary.
//
// This package is ADDITIVE and SELF-CONTAINED. It has its own encrypted store
// ("aura_marketplace_data", see MarketplaceStore) and never reads or writes
// existing memory / notes / tasks / routines / ecosystem data, so no
// migration can destroy what the user already has. It does not depend on the
// parallel v9 packages (core6 / ambient / workspace6).
//
// Hard limits, stated plainly in the model and in the UI text:
//  - The marketplace is INTERNAL. It lists agents that ship inside AURA.
//    There is no store, no download, and no third-party extension code is
//    ever installed or run.
//  - A custom agent is only a user-defined PROFILE (name, role, prompt,
//    category, permission scopes). It carries no code and cannot execute
//    code. The model has no field that could hold code.
//  - An integration is never shown as "Working" without a real, recorded
//    connection-test result (see IntegrationHub).
//  - Consequential actions (sending, posting, deleting, paying) always need
//    the user's explicit confirmation. Message routines draft for review;
//    they never auto-send.
// ============================================================================

/** User-visible statement of the marketplace limits. Shown verbatim in the UI. */
object MarketplaceLimits {
    const val INTERNAL_ONLY =
        "Internal catalog only. These agents ship inside AURA — nothing is " +
            "downloaded, and no outside extension code is installed or run."
    const val CUSTOM_AGENT_PROFILE_ONLY =
        "A custom agent is only a profile you define: name, role, prompt, " +
            "category and permission scopes. It contains no code and cannot " +
            "run code."
    const val NO_AUTO_SEND =
        "Drafts are prepared for your review. AURA never sends them for you."
}

/** Marketplace categories (AURA 7.0 spec list, exact). */
@Serializable
enum class AgentCategory(val label: String) {
    Research("Research"),
    Automation("Automation"),
    Coding("Coding"),
    Creative("Creative"),
    Documents("Documents"),
    Productivity("Productivity"),
    Communication("Communication"),
    DataAnalysis("Data Analysis"),
    ProjectManagement("Project Management"),
    Security("Security"),
    PersonalKnowledge("Personal Knowledge"),
}

/**
 * A permission scope an agent may be granted. Scopes are grants the user
 * configures per agent; an agent can only ever hold scopes from its own
 * allowed set (see [AgentCatalog.validateScopes]).
 *
 * [consequential] scopes can change things outside AURA (send / post /
 * delete). Granting one never removes the per-action confirmation rule —
 * it only lets the agent propose the action.
 */
@Serializable
enum class PermissionScope(
    val label: String,
    val description: String,
    val consequential: Boolean = false,
) {
    ReadWorkspace("Read workspace", "Read your projects, notes and tasks in AURA."),
    WriteWorkspace("Write workspace", "Create or edit notes, tasks and drafts in AURA."),
    ReadDocuments("Read documents", "Read documents you imported into AURA."),
    ReadMemory("Read memory", "Use your saved AURA memory as context."),
    WebSearch("Web search", "Search the web through your configured search provider."),
    PhoneActions("Phone actions", "Open apps and perform verified on-device actions."),
    Notifications("Notifications", "Show you notifications and reminders."),
    DraftMessages("Draft messages", "Prepare message drafts for your review. Never sends."),
    SendMessages(
        "Send messages",
        "Propose sending a message. You still confirm every send.",
        consequential = true,
    ),
    DeleteData(
        "Delete data",
        "Propose deleting items. You still confirm every deletion.",
        consequential = true,
    ),
    ManageIntegrations(
        "Manage integrations",
        "Change integration settings. Keys are never shown to an agent.",
        consequential = true,
    ),
}

/** One thing an agent can do, in plain words, with what it needs to do it. */
@Serializable
data class AgentCapability(
    val title: String,
    val detail: String,
    /** Provider/feature this needs, e.g. "AI provider key", "On-device", "Tavily key". */
    val needs: String,
)

/**
 * A built-in marketplace agent definition. Definitions ship with the app and
 * are immutable; the user's choices about them live in [AgentUserState].
 * [engineRef] names the existing AURA engine that does the work (by name
 * only, so this package stays self-contained); it is documentation for the
 * wiring layer, not a code reference.
 */
@Serializable
data class BuiltInAgent(
    val id: String,
    val name: String,
    val category: AgentCategory,
    val summary: String,
    val capabilities: List<AgentCapability>,
    /** The only scopes this agent may ever be granted. */
    val allowedScopes: List<PermissionScope>,
    /** Scopes granted by default when the user first enables the agent. */
    val defaultScopes: List<PermissionScope>,
    val engineRef: String,
    val enabledByDefault: Boolean = false,
)

/**
 * The user's saved choices for one agent (built-in or custom): enabled or
 * not, and exactly which scopes are granted. Absence of a state row means
 * "never touched" — defaults apply (see [AgentCatalog.effectiveState]).
 */
@Serializable
data class AgentUserState(
    val agentId: String,
    val enabled: Boolean,
    val grantedScopes: List<PermissionScope> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
)

/**
 * A user-defined agent profile. Deliberately has NO code, script, URL or
 * executable field of any kind — see [MarketplaceLimits.CUSTOM_AGENT_PROFILE_ONLY].
 */
@Serializable
data class CustomAgentProfile(
    val id: String,
    val name: String,
    val role: String,
    val prompt: String,
    val category: AgentCategory,
    val grantedScopes: List<PermissionScope> = emptyList(),
    val enabled: Boolean = true,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

enum class AgentActivityKind {
    Enabled, Disabled, ScopesChanged, CustomCreated, CustomUpdated, CustomDeleted,
    IntegrationChanged, RoutineChanged, TemplateImported, TemplateExported,
}

/**
 * One marketplace activity-log entry. Local only; never contains keys,
 * prompts, document bodies or message text — only what changed.
 */
@Serializable
data class AgentActivityEntry(
    val id: String,
    val atEpochMs: Long,
    val agentId: String,
    val agentName: String,
    val kind: String,
    val detail: String = "",
)

/** Result of a pure-logic validation: either ok, or the reasons it is not. */
data class ValidationResult(val errors: List<String>) {
    val isValid: Boolean get() = errors.isEmpty()

    companion object {
        val Ok = ValidationResult(emptyList())
        fun of(vararg errors: String) = ValidationResult(errors.filter { it.isNotBlank() })
    }
}
