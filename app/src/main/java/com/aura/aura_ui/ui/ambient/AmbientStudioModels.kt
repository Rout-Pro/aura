package com.aura.aura_ui.ui.ambient

// ============================================================================
// AURA 7.0 / 8.0 UI MODELS — state for Command Center 7.0 + 8.0 sections,
// Agent Marketplace, Integration Hub and the Reasoning / Simulation /
// Creation studios. Same rule as AmbientModels: everything defaults to
// empty / not-configured, the coordinator supplies real data, and nothing
// here invents activity, health or "working" status.
// ============================================================================

// ── Command Center 7.0 ──────────────────────────────────────────────────────

/** A workflow currently running (or most recently run). */
data class WorkflowRunItem(
    val id: String,
    val name: String,
    val detail: String? = null,
    val stateLabel: String,
    val running: Boolean = false,
    /** 0f..1f, or null when progress is genuinely unknown. */
    val progress: Float? = null,
)

enum class IntegrationStatus { CONNECTED, NOT_CONNECTED, ERROR, NOT_CONFIGURED, UNTESTED }

/** Health line for one integration in Command Center 7.0. */
data class IntegrationHealthItem(
    val id: String,
    val name: String,
    val status: IntegrationStatus,
    val detail: String? = null,
)

data class CommandCenterSevenState(
    val devices: List<AmbientDevice> = emptyList(),
    val agents: List<AgentStatusItem> = emptyList(),
    val workflows: List<WorkflowRunItem> = emptyList(),
    val pendingApprovals: List<PendingApprovalItem> = emptyList(),
    val projects: List<ProjectProgressItem> = emptyList(),
    val integrationHealth: List<IntegrationHealthItem> = emptyList(),
    val providers: List<ProviderStatusItem> = emptyList(),
    val recentActivity: List<AmbientActivity> = emptyList(),
    /** Memory status lines (count, last write, sync) — measured, not guessed. */
    val memoryStatus: List<SystemHealthItem> = emptyList(),
    /** Diagnostics lines (storage, battery, services) — measured, not guessed. */
    val diagnostics: List<SystemHealthItem> = emptyList(),
)

// ── Agent Marketplace ───────────────────────────────────────────────────────

/**
 * One marketplace agent. [permissionScopes] are plain-language scopes the
 * user grants by enabling it (e.g. "Read calendar", "Send messages").
 */
data class MarketplaceAgent(
    val id: String,
    val name: String,
    val description: String,
    val category: String,
    val permissionScopes: List<String> = emptyList(),
    val enabled: Boolean = false,
    /** True for user-created profiles (profile only — no code execution). */
    val isCustomProfile: Boolean = false,
)

data class AgentMarketplaceState(
    val agents: List<MarketplaceAgent> = emptyList(),
    /** Scope choices offered when creating a custom agent profile. */
    val availableScopes: List<String> = listOf(
        "Read calendar",
        "Read messages",
        "Send messages",
        "Control apps",
        "Access files",
        "Use microphone",
        "Use location",
    ),
)

// ── Integration Hub ─────────────────────────────────────────────────────────

/**
 * One integration. [status] is only ever CONNECTED when the coordinator has
 * a real, tested connection — an untested integration stays UNTESTED and
 * the UI says so instead of claiming it works.
 */
data class IntegrationItem(
    val id: String,
    val name: String,
    val detail: String,
    val status: IntegrationStatus = IntegrationStatus.NOT_CONFIGURED,
    val permissions: List<String> = emptyList(),
    val capabilities: List<String> = emptyList(),
    val lastConnectionLabel: String? = null,
    /** When the connection was last actually tested; null = never tested. */
    val lastTestedLabel: String? = null,
    val errorLabel: String? = null,
)

data class IntegrationHubState(
    val integrations: List<IntegrationItem> = emptyList(),
)

// ── Command Center 8.0 ──────────────────────────────────────────────────────

/** Intelligence status line (reasoning, memory, learning, …). */
data class IntelligenceStatusItem(
    val id: String,
    val label: String,
    val valueLabel: String,
    val detail: String? = null,
    /** true = ready, false = needs setup, null = unknown. */
    val ready: Boolean? = null,
)

/** A simulation currently running or most recently finished. */
data class SimulationRunItem(
    val id: String,
    val name: String,
    val detail: String? = null,
    val stateLabel: String,
    val running: Boolean = false,
    /** 0f..1f, or null when progress is genuinely unknown. */
    val progress: Float? = null,
)

enum class BuildState { NOT_STARTED, QUEUED, BUILDING, SUCCEEDED, FAILED, NEEDS_COMPUTER }

/**
 * Software build status. A prototype that cannot build on this phone must
 * use [BuildState.NEEDS_COMPUTER] so the UI labels it plainly:
 * "Prototype — build needs a computer/GitHub."
 */
data class SoftwareBuildItem(
    val id: String,
    val name: String,
    val state: BuildState,
    val detail: String? = null,
    val updatedLabel: String? = null,
)

/** One workflow activity entry. */
data class WorkflowActivityItem(
    val id: String,
    val title: String,
    val detail: String? = null,
    val timeLabel: String,
    /** true = succeeded, false = failed, null = running / unknown. */
    val succeeded: Boolean? = null,
)

/** One security event. Severity drives colour only; text stays factual. */
data class SecurityEventItem(
    val id: String,
    val title: String,
    val detail: String? = null,
    val timeLabel: String,
    val severity: AmbientTone = AmbientTone.NEUTRAL,
)

/** A verification report summary. */
data class VerificationReportItem(
    val id: String,
    val title: String,
    val detail: String? = null,
    val timeLabel: String,
    /** true = passed, false = failed, null = not verified yet. */
    val passed: Boolean? = null,
)

data class CommandCenterEightState(
    val intelligence: List<IntelligenceStatusItem> = emptyList(),
    val simulations: List<SimulationRunItem> = emptyList(),
    val builds: List<SoftwareBuildItem> = emptyList(),
    val workflowActivity: List<WorkflowActivityItem> = emptyList(),
    val securityEvents: List<SecurityEventItem> = emptyList(),
    val verificationReports: List<VerificationReportItem> = emptyList(),
)

// ── Studios (Reasoning / Simulation / Creation) ─────────────────────────────

/** One reasoning session in the list; [detail] is the full write-up. */
data class ReasoningSessionItem(
    val id: String,
    val title: String,
    val summary: String,
    val detail: String? = null,
    val timeLabel: String,
    val stateLabel: String? = null,
)

/** One scenario inside a simulation, for side-by-side comparison. */
data class SimulationScenarioItem(
    val id: String,
    val name: String,
    val summary: String,
    /** Metric label → value label, in display order. */
    val metrics: List<Pair<String, String>> = emptyList(),
    val recommended: Boolean = false,
)

/** One simulation with its scenarios. */
data class SimulationItem(
    val id: String,
    val title: String,
    val summary: String,
    val timeLabel: String,
    val scenarios: List<SimulationScenarioItem> = emptyList(),
)

/** One generated file in a creation project. */
data class GeneratedFileItem(
    val id: String,
    val path: String,
    val detail: String? = null,
    val sizeLabel: String? = null,
)

/**
 * One creation project. [isPrototype] must stay true until the project has
 * really been built — the UI labels prototypes plainly and never presents
 * generated files as a finished, installable app.
 */
data class CreationProjectItem(
    val id: String,
    val name: String,
    val summary: String,
    val timeLabel: String,
    val isPrototype: Boolean = true,
    val files: List<GeneratedFileItem> = emptyList(),
)
