package com.aura.aura_ui.ui.ambient

// ============================================================================
// AMBIENT UI MODELS (v9) — plain state the coordinator fills with real data.
//
// Every list defaults to empty and every flag defaults to its honest
// "nothing configured yet" value, so each screen renders a truthful empty
// state with zero arguments (and previews work without a backend). No sample
// devices, tasks or activity are ever invented here — if it is on screen,
// the coordinator put it there.
// ============================================================================

// ── Presence ────────────────────────────────────────────────────────────────

/** How reachable the user wants AURA to treat them as right now. */
enum class PresenceMode(val label: String, val detail: String) {
    AVAILABLE("Available", "Suggestions and proactive help are welcome."),
    BUSY("Busy", "Only important updates break through."),
    FOCUS("Focus", "Quiet, except urgent items you approved."),
    DO_NOT_DISTURB("Do Not Disturb", "Nothing proactive. Iris waits to be asked."),
    AWAY("Away", "Iris keeps working and summarises when you return."),
    OFFLINE("Offline", "No proactive activity at all."),
}

/**
 * Quiet hours window. Labels are pre-formatted by the coordinator
 * (locale-aware), so the UI never guesses a time format.
 */
data class QuietHours(
    val enabled: Boolean = false,
    /** Blank = no window supplied; the UI must not invent a time. */
    val startLabel: String = "",
    val endLabel: String = "",
)

// ── Devices ─────────────────────────────────────────────────────────────────

enum class DeviceKind { PHONE, WATCH, LAPTOP, TABLET, TV, SPEAKER, CAR, OTHER }

/**
 * One device AURA knows about. [statusLabel] is the honest, human status
 * ("Connected", "Last seen 2 h ago", "NOT CONFIGURED", …) supplied by the
 * coordinator; the UI only colours it via [connected].
 */
data class AmbientDevice(
    val id: String,
    val name: String,
    val kind: DeviceKind = DeviceKind.OTHER,
    val statusLabel: String,
    val connected: Boolean = false,
    val batteryLabel: String? = null,
    val isThisDevice: Boolean = false,
)

// ── Ambient Command Center ──────────────────────────────────────────────────

/** One line of current context, e.g. Location / Activity / Focus. */
data class AmbientContextItem(
    val id: String,
    val label: String,
    val value: String,
    val detail: String? = null,
)

/** A task currently running, on this device or another one. */
data class AmbientTask(
    val id: String,
    val title: String,
    val detail: String? = null,
    /** 0f..1f, or null when progress is genuinely unknown. */
    val progress: Float? = null,
    val deviceLabel: String? = null,
)

/** One entry in the cross-device activity feed. */
data class AmbientActivity(
    val id: String,
    val title: String,
    val detail: String? = null,
    val timeLabel: String,
)

/** A smart routine the user can switch on or off. */
data class SmartRoutine(
    val id: String,
    val name: String,
    val triggerLabel: String,
    val enabled: Boolean = false,
    val lastRunLabel: String? = null,
)

/** A contextual suggestion awaiting the user's decision. */
data class ContextualSuggestion(
    val id: String,
    val title: String,
    val body: String,
    val categoryLabel: String? = null,
)

enum class SuggestionAction { ACCEPT, DISMISS, REMIND_LATER, DISABLE_SIMILAR }

data class AmbientCommandCenterState(
    val devices: List<AmbientDevice> = emptyList(),
    /** False until a real cloud sync account exists — shown as NOT CONFIGURED. */
    val cloudSyncConfigured: Boolean = false,
    val currentContext: List<AmbientContextItem> = emptyList(),
    val activeTasks: List<AmbientTask> = emptyList(),
    val crossDeviceActivity: List<AmbientActivity> = emptyList(),
    val routines: List<SmartRoutine> = emptyList(),
    val suggestions: List<ContextualSuggestion> = emptyList(),
    val presence: PresenceMode = PresenceMode.AVAILABLE,
    val quietHours: QuietHours = QuietHours(),
    /** e.g. "Female — Warm · Hindi + English"; null when voice is not set up. */
    val voiceSummaryLabel: String? = null,
    /** Result of the last action, shown so a tap never looks dead. */
    val actionNotice: String? = null,
)

// ── Privacy Center ──────────────────────────────────────────────────────────

/** An external service connected to AURA (mail, calendar, …). */
data class ConnectedService(
    val id: String,
    val name: String,
    val detail: String,
    val connected: Boolean = false,
)

/** One system permission and whether it is currently granted. */
data class PermissionStatusItem(
    val id: String,
    val name: String,
    val detail: String,
    val granted: Boolean = false,
    /** Some of a runtime group granted — shown as PARTIALLY ALLOWED, never GRANTED. */
    val partial: Boolean = false,
)

/** One context-sharing switch (location, activity, calendar, …). */
data class ContextSharingToggle(
    val id: String,
    val label: String,
    val detail: String,
    val enabled: Boolean = false,
)

/** An automation that can run without being asked each time. */
data class ActiveAutomation(
    val id: String,
    val name: String,
    val detail: String,
    val enabled: Boolean = false,
)

/** One access-log line: who/what touched which data, and when. */
data class AccessLogEntry(
    val id: String,
    val title: String,
    val detail: String? = null,
    val timeLabel: String,
)

data class PrivacyCenterState(
    val devices: List<AmbientDevice> = emptyList(),
    val services: List<ConnectedService> = emptyList(),
    val permissions: List<PermissionStatusItem> = emptyList(),
    /** False until memory sync has a real backend — shown as NOT CONFIGURED. */
    val memorySyncConfigured: Boolean = false,
    val memorySyncEnabled: Boolean = false,
    val memorySyncDetail: String? = null,
    val contextSharing: List<ContextSharingToggle> = emptyList(),
    val automations: List<ActiveAutomation> = emptyList(),
    /** Honest one-liner about background work; null = nothing running. */
    val backgroundActivityLabel: String? = null,
    val accessLogs: List<AccessLogEntry> = emptyList(),
    /** Proactive master switch; default OFF, matching IntelligenceStore. */
    val proactiveEnabled: Boolean = false,
    /** Result of the last control action, shown so a tap never looks dead. */
    val actionNotice: String? = null,
)

// ── Command Center 6.0 ──────────────────────────────────────────────────────

data class AgentStatusItem(
    val id: String,
    val name: String,
    val roleLabel: String,
    val stateLabel: String,
    val active: Boolean = false,
)

data class RunningTaskItem(
    val id: String,
    val title: String,
    val agentLabel: String? = null,
    val detail: String? = null,
    /** 0f..1f, or null when progress is genuinely unknown. */
    val progress: Float? = null,
)

data class PendingApprovalItem(
    val id: String,
    val title: String,
    val detail: String,
    val requestedLabel: String? = null,
)

data class ProjectProgressItem(
    val id: String,
    val name: String,
    /** 0f..1f. */
    val progress: Float,
    val detail: String? = null,
)

data class ExecutionItem(
    val id: String,
    val title: String,
    val resultLabel: String,
    val timeLabel: String,
    /** true = succeeded, false = failed, null = still running / unknown. */
    val succeeded: Boolean? = null,
)

data class ProviderStatusItem(
    val id: String,
    val name: String,
    val detail: String,
    val configured: Boolean = false,
)

data class SystemHealthItem(
    val id: String,
    val label: String,
    val valueLabel: String,
    /** true = healthy, false = needs attention, null = unknown. */
    val healthy: Boolean? = null,
)

data class MemoryActivityItem(
    val id: String,
    val title: String,
    val detail: String? = null,
    val timeLabel: String,
)

data class FailedOperationItem(
    val id: String,
    val title: String,
    val detail: String,
    val timeLabel: String,
    val canRetry: Boolean = false,
)

data class VerificationItem(
    val id: String,
    val title: String,
    val detail: String? = null,
    /** true = passed, false = failed, null = not verified yet. */
    val passed: Boolean? = null,
)

data class CommandCenterSixState(
    val agents: List<AgentStatusItem> = emptyList(),
    val runningTasks: List<RunningTaskItem> = emptyList(),
    val pendingApprovals: List<PendingApprovalItem> = emptyList(),
    val projects: List<ProjectProgressItem> = emptyList(),
    val recentExecutions: List<ExecutionItem> = emptyList(),
    val providers: List<ProviderStatusItem> = emptyList(),
    val systemHealth: List<SystemHealthItem> = emptyList(),
    val memoryActivity: List<MemoryActivityItem> = emptyList(),
    val failedOperations: List<FailedOperationItem> = emptyList(),
    val verifications: List<VerificationItem> = emptyList(),
)

// ── Personal AI Identity ────────────────────────────────────────────────────

/**
 * The real conversation modes (VoicePreferences PersonaStyle) — not invented
 * styles. Selecting one writes the same store Settings → Voice uses.
 */
enum class PersonalityStyle(val label: String, val detail: String) {
    PROFESSIONAL(
        "Professional",
        "Sharp, warm and loyal — calls you Boss, gives the best option first.",
    ),
    RUBY(
        "Ruby (GF Mode)",
        "Loving, caring and playful Hinglish companion. Technical questions " +
            "switch her back to sharp instantly.",
    ),
    STANDARD(
        "Standard",
        "The friendly companion voice, without Professional or Ruby styling.",
    ),
    BUTLER(
        "Butler",
        "Calm, loyal household aide — measured, dry wit, calls you Sir.",
    ),
    DARK(
        "Dark",
        "Deep, heavy, slow-spoken presence. A persona, not a theme.",
    ),
    DOST(
        "Dost",
        "Fast, warm best-friend energy in Hinglish.",
    ),
}

enum class ResponseStyle(val label: String) {
    CONVERSATIONAL("Conversational"),
    STRUCTURED("Structured"),
    STEP_BY_STEP("Step by step"),
}

enum class FormalityLevel(val label: String) {
    CASUAL("Casual"),
    NEUTRAL("Neutral"),
    FORMAL("Formal"),
}

enum class VerbosityLevel(val label: String) {
    BRIEF("Brief"),
    BALANCED("Balanced"),
    DETAILED("Detailed"),
}

/** A selectable option supplied by the coordinator (language, voice, …). */
data class IdentityOption(
    val id: String,
    val label: String,
    val detail: String? = null,
)

data class PersonalAiIdentityState(
    val personality: PersonalityStyle = PersonalityStyle.PROFESSIONAL,
    /** Languages AURA actually supports; coordinator may extend the list. */
    /** Real VoiceLanguage entries, filled by the wired route. */
    val languageOptions: List<IdentityOption> = emptyList(),
    val selectedLanguageId: String? = null,
    /** Real configured voices only — empty until a voice provider is set up. */
    val voiceOptions: List<IdentityOption> = emptyList(),
    val selectedVoiceId: String? = null,
    val responseStyle: ResponseStyle = ResponseStyle.CONVERSATIONAL,
    val formality: FormalityLevel = FormalityLevel.NEUTRAL,
    val verbosity: VerbosityLevel = VerbosityLevel.BALANCED,
    // Proactive master defaults OFF; these mirror it until wired state loads.
    val proactiveSuggestions: Boolean = false,
    val proactiveReminders: Boolean = false,
    val proactiveBriefings: Boolean = false,
)
