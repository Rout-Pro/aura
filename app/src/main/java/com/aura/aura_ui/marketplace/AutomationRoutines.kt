package com.aura.aura_ui.marketplace

import kotlinx.serialization.Serializable

// ============================================================================
// Advanced automation routines catalog (AURA 7.0).
//
// A catalog + state model, not a new scheduler: scheduled runs reuse the
// existing intelligence RoutineScheduler pattern (AlarmManager) at wiring
// time, and each routine declares only the trigger types that are honestly
// supported for it. A routine that touches the user's files works only in a
// folder the user selected; a message routine only ever drafts for review.
// ============================================================================

@Serializable
enum class RoutineTriggerType(val label: String) {
    Manual("Manual"),
    Scheduled("Scheduled"),
    Event("Event"),
}

@Serializable
enum class RoutineRunStatus {
    Idle, Running, Paused, AwaitingConfirmation, Completed, Failed, Cancelled,
}

/**
 * One advanced routine AURA offers. [supportedTriggers] is the honest list —
 * the UI must not offer a trigger that is not in it. [verificationRequired]
 * means a run is only "Completed" after its result was checked;
 * [confirmationRequired] means a consequential step waits for the user.
 */
@Serializable
data class AutomationRoutineDef(
    val id: String,
    val name: String,
    val summary: String,
    val supportedTriggers: List<RoutineTriggerType>,
    val needs: String,
    val verificationRequired: Boolean = true,
    val confirmationRequired: Boolean = false,
    /** True when the routine may only act inside a user-selected folder. */
    val userSelectedFolderOnly: Boolean = false,
    /** True when the output is a draft for review and is never auto-sent. */
    val draftOnly: Boolean = false,
    val engineRef: String,
)

@Serializable
data class RoutineLogEntry(
    val atEpochMs: Long,
    val line: String,
)

/** Saved state for one routine: on/off, pause, last run, and its log. */
@Serializable
data class RoutineState(
    val routineId: String,
    val enabled: Boolean = false,
    val trigger: RoutineTriggerType = RoutineTriggerType.Manual,
    /** e.g. "09:00" for a scheduled routine; blank for manual. */
    val scheduleLabel: String = "",
    val status: RoutineRunStatus = RoutineRunStatus.Idle,
    val lastRunEpochMs: Long = 0L,
    val lastResult: String = "",
    val log: List<RoutineLogEntry> = emptyList(),
    val updatedAtEpochMs: Long = 0L,
)

object AutomationRoutines {

    const val MAX_LOG_ENTRIES = 100

    val catalog: List<AutomationRoutineDef> = listOf(
        AutomationRoutineDef(
            id = "file-organize",
            name = "Organise files",
            summary = "Sorts files inside a folder you select — nowhere else. " +
                "Moves are listed for your confirmation first.",
            supportedTriggers = listOf(RoutineTriggerType.Manual),
            needs = "A folder you select",
            verificationRequired = true,
            confirmationRequired = true,
            userSelectedFolderOnly = true,
            engineRef = "Storage Access Framework folder picker (wiring)",
        ),
        AutomationRoutineDef(
            id = "content-plan",
            name = "Content plan",
            summary = "Drafts a content plan on your schedule; you approve before anything is used.",
            supportedTriggers = listOf(RoutineTriggerType.Manual, RoutineTriggerType.Scheduled),
            needs = "AI provider key",
            verificationRequired = true,
            confirmationRequired = true,
            engineRef = "WorkflowTemplates tpl-content-plan + RoutineScheduler",
        ),
        AutomationRoutineDef(
            id = "document-summary",
            name = "Document summary",
            summary = "Summarises a document you pick and saves the summary beside it.",
            supportedTriggers = listOf(RoutineTriggerType.Manual),
            needs = "AI provider key + an imported document",
            verificationRequired = true,
            engineRef = "WorkflowTemplates tpl-document-summary / KnowledgeHub",
        ),
        AutomationRoutineDef(
            id = "project-report",
            name = "Project report",
            summary = "Status report from real task state, on your schedule.",
            supportedTriggers = listOf(RoutineTriggerType.Manual, RoutineTriggerType.Scheduled),
            needs = "A workspace project",
            verificationRequired = true,
            confirmationRequired = true,
            engineRef = "WorkflowTemplates tpl-project-report + RoutineScheduler",
        ),
        AutomationRoutineDef(
            id = "message-draft",
            name = "Message draft",
            summary = "Prepares a message draft for your review. It never sends. " +
                MarketplaceLimits.NO_AUTO_SEND,
            supportedTriggers = listOf(RoutineTriggerType.Manual),
            needs = "AI provider key",
            verificationRequired = true,
            confirmationRequired = true,
            draftOnly = true,
            engineRef = "brain chat (draft only)",
        ),
        AutomationRoutineDef(
            id = "research-workflow",
            name = "Research workflow",
            summary = "Researches a topic with sources and saves a cited summary.",
            supportedTriggers = listOf(RoutineTriggerType.Manual, RoutineTriggerType.Scheduled),
            needs = "Tavily key",
            verificationRequired = true,
            engineRef = "WorkflowTemplates tpl-research / WebResearch",
        ),
        AutomationRoutineDef(
            id = "milestone-tracking",
            name = "Milestone tracking",
            summary = "Checks project milestones and notifies you about due or blocked ones.",
            supportedTriggers = listOf(
                RoutineTriggerType.Manual, RoutineTriggerType.Scheduled,
                RoutineTriggerType.Event,
            ),
            needs = "A workspace project with milestones",
            verificationRequired = true,
            engineRef = "ecosystem Workspace tasks + notifications",
        ),
    )

    fun defById(id: String): AutomationRoutineDef? = catalog.firstOrNull { it.id == id }

    fun initialState(routineId: String): RoutineState = RoutineState(routineId = routineId)

    // ── State transitions (pure) ─────────────────────────────────────────────

    /** Enable with a trigger the routine actually supports; null if not. */
    fun enable(
        def: AutomationRoutineDef,
        state: RoutineState,
        trigger: RoutineTriggerType,
        scheduleLabel: String,
        nowEpochMs: Long,
    ): RoutineState? {
        if (trigger !in def.supportedTriggers) return null
        if (trigger == RoutineTriggerType.Scheduled && scheduleLabel.isBlank()) return null
        return state.copy(
            enabled = true,
            trigger = trigger,
            scheduleLabel = scheduleLabel.trim(),
            status = if (state.status == RoutineRunStatus.Paused) {
                RoutineRunStatus.Idle
            } else {
                state.status
            },
            updatedAtEpochMs = nowEpochMs,
        ).withLog(nowEpochMs, "Enabled (${trigger.label.lowercase()} trigger).")
    }

    fun disable(state: RoutineState, nowEpochMs: Long): RoutineState =
        state.copy(
            enabled = false,
            status = if (state.status == RoutineRunStatus.Running) {
                RoutineRunStatus.Cancelled
            } else {
                RoutineRunStatus.Idle
            },
            updatedAtEpochMs = nowEpochMs,
        ).withLog(nowEpochMs, "Disabled.")

    /** Pause a running/enabled routine. Null when there is nothing to pause. */
    fun pause(state: RoutineState, nowEpochMs: Long): RoutineState? =
        if (state.enabled && state.status != RoutineRunStatus.Paused) {
            state.copy(status = RoutineRunStatus.Paused, updatedAtEpochMs = nowEpochMs)
                .withLog(nowEpochMs, "Paused.")
        } else {
            null
        }

    /** Resume a paused routine back to Idle (ready for its next trigger). */
    fun resume(state: RoutineState, nowEpochMs: Long): RoutineState? =
        if (state.enabled && state.status == RoutineRunStatus.Paused) {
            state.copy(status = RoutineRunStatus.Idle, updatedAtEpochMs = nowEpochMs)
                .withLog(nowEpochMs, "Resumed.")
        } else {
            null
        }

    /** Cancel the current run. The routine stays enabled for next time. */
    fun cancelRun(state: RoutineState, nowEpochMs: Long): RoutineState? =
        if (state.status == RoutineRunStatus.Running ||
            state.status == RoutineRunStatus.AwaitingConfirmation
        ) {
            state.copy(status = RoutineRunStatus.Cancelled, updatedAtEpochMs = nowEpochMs)
                .withLog(nowEpochMs, "Run cancelled by you.")
        } else {
            null
        }

    fun startRun(state: RoutineState, nowEpochMs: Long): RoutineState? =
        if (state.enabled && state.status != RoutineRunStatus.Running &&
            state.status != RoutineRunStatus.Paused
        ) {
            state.copy(
                status = RoutineRunStatus.Running,
                lastRunEpochMs = nowEpochMs,
                updatedAtEpochMs = nowEpochMs,
            ).withLog(nowEpochMs, "Run started.")
        } else {
            null
        }

    /**
     * Finish a run. When the routine requires verification, an unverified
     * finish is recorded as Failed with the reason — never as Completed.
     * When it requires confirmation and none was given, the run waits in
     * AwaitingConfirmation instead of completing.
     */
    fun finishRun(
        def: AutomationRoutineDef,
        state: RoutineState,
        success: Boolean,
        verified: Boolean,
        confirmed: Boolean,
        result: String,
        nowEpochMs: Long,
    ): RoutineState {
        if (state.status != RoutineRunStatus.Running &&
            state.status != RoutineRunStatus.AwaitingConfirmation
        ) {
            return state
        }
        return when {
            success && def.confirmationRequired && !confirmed ->
                state.copy(
                    status = RoutineRunStatus.AwaitingConfirmation,
                    lastResult = result,
                    updatedAtEpochMs = nowEpochMs,
                ).withLog(nowEpochMs, "Waiting for your confirmation.")
            success && def.verificationRequired && !verified ->
                state.copy(
                    status = RoutineRunStatus.Failed,
                    lastResult = result,
                    updatedAtEpochMs = nowEpochMs,
                ).withLog(nowEpochMs, "Finished but NOT verified — not counted as done.")
            success ->
                state.copy(
                    status = RoutineRunStatus.Completed,
                    lastResult = result,
                    updatedAtEpochMs = nowEpochMs,
                ).withLog(nowEpochMs, "Completed${if (verified) " (verified)" else ""}.")
            else ->
                state.copy(
                    status = RoutineRunStatus.Failed,
                    lastResult = result,
                    updatedAtEpochMs = nowEpochMs,
                ).withLog(nowEpochMs, "Failed: $result")
        }
    }

    fun RoutineState.withLog(atEpochMs: Long, line: String): RoutineState =
        copy(log = (listOf(RoutineLogEntry(atEpochMs, line)) + log).take(MAX_LOG_ENTRIES))
}
