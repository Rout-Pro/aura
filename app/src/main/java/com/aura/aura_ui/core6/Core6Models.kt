package com.aura.aura_ui.core6

import kotlinx.serialization.Serializable

// ============================================================================
// AURA v9 — Central Intelligence Core (core6): shared vocabulary.
//
// This package sits ON TOP of the existing engines, it does not replace them:
//   - ecosystem/AgentNetwork      → the actual specialist execution (10 roles)
//   - ecosystem/EcosystemAi       → provider/model routing + AI text calls
//   - ecosystem/EcosystemStore    → workspace projects/tasks/notes/audit
//   - ecosystem/WorkflowEngine    → saved user workflows
//   - intelligence/IntelligenceStore → routines / outcomes / project memory
//   - agent/commands/NaturalCommandExecutor → deterministic phone actions
//     (reached through AgentNetwork's AUTOMATION role, confirmation intact)
//
// Honesty rules (same as the rest of AURA):
//   - Progress is counted from real finished steps only. No fake percentages.
//   - A step whose provider is not configured is labelled NOT CONFIGURED and
//     is never reported as done.
//   - Unverified output is never reported as success (see VerificationEngine).
//   - Consequential steps (send / post / delete / pay) always wait for the
//     user's explicit permission; silence is a no.
// ============================================================================

/** Lifecycle of a whole execution plan. Names match the v9 spec exactly. */
@Serializable
enum class PlanState {
    Planned,
    Running,
    WaitingPermission,
    Completed,
    Failed,
    Cancelled,
    ;

    val isTerminal: Boolean
        get() = this == Completed || this == Failed || this == Cancelled
}

/** Lifecycle of one step inside a plan. */
@Serializable
enum class StepState {
    Planned,
    Running,
    WaitingPermission,
    Completed,
    Failed,
    Skipped,
    Cancelled,
    ;

    val isTerminal: Boolean
        get() = this == Completed || this == Failed || this == Skipped || this == Cancelled
}

/**
 * Legal state transitions. Everything else is rejected so a plan can never
 * silently jump e.g. Failed → Completed, or resurrect after Cancelled.
 * A Failed plan may be re-Planned (explicit retry by the user / recovery),
 * which is the only way back from a terminal state, and it is deliberate.
 */
object PlanStateMachine {

    private val planTransitions: Map<PlanState, Set<PlanState>> = mapOf(
        PlanState.Planned to setOf(PlanState.Running, PlanState.Cancelled),
        PlanState.Running to setOf(
            PlanState.WaitingPermission,
            PlanState.Completed,
            PlanState.Failed,
            PlanState.Cancelled,
        ),
        PlanState.WaitingPermission to setOf(
            PlanState.Running,
            PlanState.Failed,
            PlanState.Cancelled,
        ),
        PlanState.Completed to emptySet(),
        // Explicit retry / interrupted-recovery re-plans a failed plan.
        PlanState.Failed to setOf(PlanState.Planned),
        PlanState.Cancelled to setOf(PlanState.Planned),
    )

    private val stepTransitions: Map<StepState, Set<StepState>> = mapOf(
        StepState.Planned to setOf(
            StepState.Running,
            StepState.WaitingPermission,
            StepState.Skipped,
            StepState.Cancelled,
        ),
        StepState.Running to setOf(
            StepState.WaitingPermission,
            StepState.Completed,
            StepState.Failed,
            StepState.Cancelled,
        ),
        StepState.WaitingPermission to setOf(
            StepState.Running,
            StepState.Skipped,
            StepState.Failed,
            StepState.Cancelled,
        ),
        StepState.Completed to emptySet(),
        // Retry of a failed / skipped step goes back through Planned.
        StepState.Failed to setOf(StepState.Planned),
        StepState.Skipped to setOf(StepState.Planned),
        StepState.Cancelled to setOf(StepState.Planned),
    )

    fun canTransition(from: PlanState, to: PlanState): Boolean =
        from == to || to in (planTransitions[from] ?: emptySet())

    fun canTransition(from: StepState, to: StepState): Boolean =
        from == to || to in (stepTransitions[from] ?: emptySet())

    /** Returns [to] when legal, otherwise null — callers must not force it. */
    fun transition(from: PlanState, to: PlanState): PlanState? =
        if (canTransition(from, to)) to else null

    fun transition(from: StepState, to: StepState): StepState? =
        if (canTransition(from, to)) to else null
}

/** The 12 v9 specialists. See [SpecialistRegistry] for what each one owns. */
@Serializable
enum class SpecialistId {
    Orchestrator,
    Research,
    Automation,
    Coding,
    Creative,
    Memory,
    Document,
    Communication,
    DataAnalysis,
    Security,
    QA,
    ProjectManagement,
}

/** What a step needs from the user / system before it may run. */
@Serializable
enum class PermissionNeed {
    /** Safe to run without asking (read-only or local deterministic work). */
    None,

    /** Consequential: send / post / delete / pay / message someone. Ask first. */
    UserConfirmation,

    /** Needs a runtime Android permission or special access the user grants. */
    SystemPermission,

    /** Needs a provider key the user has not configured yet (NOT CONFIGURED). */
    ProviderKey,
}

/** Which kind of model/provider a step needs, if any. */
@Serializable
enum class ModelRequirement {
    /** Deterministic on-device work — no model call. */
    OnDevice,

    /** AI text via the existing EcosystemAi brain path. */
    AiText,

    /** Web search with sources (Tavily key, via AgentNetwork RESEARCH). */
    WebSearch,

    /** Image generation (Pollinations free endpoint, via CREATIVE role). */
    ImageGeneration,

    /** No provider exists for this yet — honestly NOT CONFIGURED. */
    Unavailable,
}

/** How a step's output must be checked before it may count as done. */
@Serializable
enum class VerificationRequirement {
    /** Output must exist and be non-blank. */
    OutputExists,

    /** Output file must exist, be non-empty and match its recorded hash. */
    FileIntegrity,

    /** Output must carry sources (research / document answers). */
    SourcesRequired,

    /** A human-visible result the user confirms (phone action outcome). */
    UserVisibleResult,

    /** The QA specialist re-checks the whole plan at the end. */
    FinalQaReview,
}

/**
 * One structured step of an execution plan.
 *
 * [dependsOn] holds ids of steps that must Complete before this one starts.
 * [assignedProvider] is filled from the real configured providers at plan
 * time (see Core6Android); blank + [blockedReason] set means NOT CONFIGURED.
 */
@Serializable
data class PlanStep(
    val id: String,
    val title: String,
    /** The exact instruction handed to the specialist (user's own words). */
    val instruction: String,
    val specialist: SpecialistId,
    val dependsOn: List<String> = emptyList(),
    val permissionNeed: PermissionNeed = PermissionNeed.None,
    val modelRequirement: ModelRequirement = ModelRequirement.OnDevice,
    val verification: VerificationRequirement = VerificationRequirement.OutputExists,
    /** Real provider label, e.g. "Gemini · gemini-2.5-flash"; blank if none. */
    val assignedProvider: String = "",
    /** Non-blank ⇒ this step cannot run yet; the reason is shown to the user. */
    val blockedReason: String = "",
    val state: StepState = StepState.Planned,
    val attempts: Int = 0,
    /** Short real outcome line once the step ran; never invented. */
    val outcomeSummary: String = "",
    val failureMessage: String = "",
    val startedAtEpochMs: Long = 0L,
    val finishedAtEpochMs: Long = 0L,
) {
    val isBlocked: Boolean get() = blockedReason.isNotBlank()
    val isConsequential: Boolean get() = permissionNeed == PermissionNeed.UserConfirmation
}

/** A structured execution plan built from one natural-language request. */
@Serializable
data class ExecutionPlan(
    val id: String,
    /** The user's original request, verbatim. */
    val request: String,
    val steps: List<PlanStep> = emptyList(),
    val state: PlanState = PlanState.Planned,
    val createdAtEpochMs: Long,
    val startedAtEpochMs: Long = 0L,
    val finishedAtEpochMs: Long = 0L,
    /** Set when the app died mid-run and the plan was recovered (see store). */
    val interruptedNote: String = "",
    /** Idempotency key: same request re-submitted while active is a duplicate. */
    val dedupeKey: String = "",
) {
    val completedSteps: Int get() = steps.count { it.state == StepState.Completed }

    /**
     * Real progress: finished steps / total steps. Null when there are no
     * steps — the UI must show "no steps", never a made-up percentage.
     */
    val progressFraction: Float?
        get() = if (steps.isEmpty()) null else completedSteps.toFloat() / steps.size

    fun step(id: String): PlanStep? = steps.firstOrNull { it.id == id }

    fun withStep(step: PlanStep): ExecutionPlan =
        copy(steps = steps.map { if (it.id == step.id) step else it })
}

/** Structured output of one executed step (specialist → orchestrator). */
@Serializable
data class StepOutput(
    val stepId: String,
    val specialist: SpecialistId,
    /** Main result text. Blank text can never verify as success. */
    val text: String = "",
    /** "Title — https://…" source lines, when the specialist used sources. */
    val sources: List<String> = emptyList(),
    /** Real file produced by the step (image, document…), if any. */
    val filePath: String = "",
    /** SHA-256 hex of [filePath] recorded at creation, for integrity checks. */
    val fileSha256: String = "",
    /** Provider that actually produced this, e.g. "Tavily web search". */
    val providerLabel: String = "",
    val producedAtEpochMs: Long = 0L,
)

/** One thing that still needs the user's attention in a final report. */
@Serializable
data class AttentionItem(
    val stepId: String = "",
    val title: String,
    val detail: String,
    /** True when retrying could plausibly fix it (not for NOT CONFIGURED). */
    val retryable: Boolean = false,
)

/**
 * The honest end-of-plan report. [completed] lists only steps that ran AND
 * verified; everything else lands in [needsAttention]. A plan is only
 * [fullyCompleted] when every step verified — partial work says so.
 */
@Serializable
data class FinalReport(
    val planId: String,
    val request: String,
    val state: PlanState,
    val completed: List<String> = emptyList(),
    val needsAttention: List<AttentionItem> = emptyList(),
    /** 0.0–1.0 from VerificationEngine; 0 when nothing could be verified. */
    val confidence: Double = 0.0,
    val limitations: List<String> = emptyList(),
    val finishedAtEpochMs: Long = 0L,
) {
    val fullyCompleted: Boolean
        get() = state == PlanState.Completed && needsAttention.isEmpty()
}

/**
 * Interrupted-plan recovery (pure): a plan left Running/WaitingPermission in
 * persisted history belongs to a dead process. It is marked Failed with an
 * honest note — never left "running" forever, never silently completed.
 * Completed steps keep their state, so an explicit retry resumes instead of
 * repeating work (see CentralIntelligenceCore.retryFailed).
 */
object PlanRecovery {

    fun recoverInterrupted(plans: List<ExecutionPlan>, nowEpochMs: Long): List<ExecutionPlan> =
        plans.map { plan ->
            when (plan.state) {
                PlanState.Running, PlanState.WaitingPermission -> plan.copy(
                    state = PlanState.Failed,
                    finishedAtEpochMs = nowEpochMs,
                    interruptedNote = "Interrupted — the app closed while this plan was " +
                        "${plan.state.name}. Completed steps are kept; retry resumes " +
                        "from the first unfinished step.",
                    steps = plan.steps.map { step ->
                        if (step.state == StepState.Running ||
                            step.state == StepState.WaitingPermission
                        ) {
                            step.copy(
                                state = StepState.Failed,
                                failureMessage = "Interrupted — the app closed while " +
                                    "this step was running, so its result is unknown.",
                                finishedAtEpochMs = nowEpochMs,
                            )
                        } else {
                            step
                        }
                    },
                )
                else -> plan
            }
        }
}
