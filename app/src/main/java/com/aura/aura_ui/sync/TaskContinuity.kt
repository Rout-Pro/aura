package com.aura.aura_ui.sync

import kotlinx.serialization.Serializable

// ============================================================================
// Task continuity: one task, possibly started on one phone and finished on
// another (via encrypted export/import — there is no live connection).
//
// Pure logic, no Android imports, so every rule here is unit-testable.
// Invariants:
//  - A task has one unique id for its whole life, on every device.
//  - [SyncTask.ownerDeviceId] says which device currently owns execution;
//    only the owner may run it. Importing a task does not steal ownership
//    unless the user explicitly takes over (see [TaskContinuity.takeOver]).
//  - [SyncTask.cancelRequested] is the cancellation-propagation flag: once
//    set anywhere, it merges as OR and the task must stop / never start.
//  - Terminal states (COMPLETED / FAILED / CANCELLED) never leave terminal.
//  - The executed-action ledger ([ExecutedAction]) is the duplicate guard:
//    an action id present in the ledger must never execute again.
// ============================================================================

enum class TaskState {
    CREATED,
    PLANNED,
    WAITING,
    RUNNING,
    PAUSED,
    AWAITING_USER,
    SYNCHRONIZED,
    COMPLETED,
    FAILED,
    CANCELLED,
    ;

    val isTerminal: Boolean get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

@Serializable
data class SyncTask(
    val id: String,
    val title: String,
    val detail: String = "",
    /** [TaskState] name. */
    val state: String = TaskState.CREATED.name,
    /** Device that created the task. */
    val originDeviceId: String,
    /** Device currently allowed to execute it. */
    val ownerDeviceId: String,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
    /** Bumped on every change; conflict authority when merging. */
    val version: Long = 1L,
    /** Cancellation propagation flag — merges as OR, never un-set by a merge. */
    val cancelRequested: Boolean = false,
    /** Last time this copy was exported/imported; 0 = never left this phone. */
    val lastTransferredAtEpochMs: Long = 0L,
    /** Human-readable note on the last transition (e.g. recovery reason). */
    val lastTransitionNote: String = "",
) {
    val taskState: TaskState
        get() = TaskState.entries.firstOrNull { it.name == state } ?: TaskState.CREATED
}

object TaskContinuity {

    /** Version bump that cannot wrap a poisoned Long.MAX_VALUE to negative. */
    internal fun nextVersion(version: Long): Long =
        if (version >= Long.MAX_VALUE - 1) Long.MAX_VALUE - 1 else version + 1

    /**
     * Legal transitions. SYNCHRONIZED means "this copy matches the last
     * export/import" — it is a resting state a task returns to planning
     * from, not a claim of live cloud sync (there is none).
     */
    private val TRANSITIONS: Map<TaskState, Set<TaskState>> = mapOf(
        TaskState.CREATED to setOf(
            TaskState.PLANNED, TaskState.WAITING, TaskState.SYNCHRONIZED, TaskState.CANCELLED,
        ),
        TaskState.PLANNED to setOf(
            TaskState.WAITING, TaskState.RUNNING, TaskState.PAUSED,
            TaskState.AWAITING_USER, TaskState.SYNCHRONIZED, TaskState.CANCELLED,
        ),
        TaskState.WAITING to setOf(
            TaskState.PLANNED, TaskState.RUNNING, TaskState.PAUSED,
            TaskState.AWAITING_USER, TaskState.SYNCHRONIZED, TaskState.CANCELLED,
        ),
        TaskState.RUNNING to setOf(
            TaskState.PAUSED, TaskState.AWAITING_USER, TaskState.WAITING,
            TaskState.COMPLETED, TaskState.FAILED, TaskState.CANCELLED,
        ),
        TaskState.PAUSED to setOf(
            TaskState.PLANNED, TaskState.WAITING, TaskState.RUNNING,
            TaskState.SYNCHRONIZED, TaskState.CANCELLED,
        ),
        TaskState.AWAITING_USER to setOf(
            TaskState.PLANNED, TaskState.RUNNING, TaskState.PAUSED,
            TaskState.SYNCHRONIZED, TaskState.CANCELLED, TaskState.FAILED,
        ),
        TaskState.SYNCHRONIZED to setOf(
            TaskState.PLANNED, TaskState.WAITING, TaskState.CANCELLED,
        ),
        TaskState.COMPLETED to emptySet(),
        TaskState.FAILED to emptySet(),
        TaskState.CANCELLED to emptySet(),
    )

    fun canTransition(from: TaskState, to: TaskState): Boolean =
        from == to || TRANSITIONS[from]?.contains(to) == true

    /**
     * Apply a transition, or return null if it is illegal (including any
     * move out of a terminal state, and starting a cancel-requested task).
     */
    fun transition(
        task: SyncTask,
        to: TaskState,
        nowEpochMs: Long,
        note: String = "",
    ): SyncTask? {
        if (!canTransition(task.taskState, to)) return null
        if (task.cancelRequested && to == TaskState.RUNNING) return null
        return task.copy(
            state = to.name,
            updatedAtEpochMs = nowEpochMs,
            version = nextVersion(task.version),
            cancelRequested = task.cancelRequested || to == TaskState.CANCELLED,
            lastTransitionNote = note,
        )
    }

    /** Request cancellation; propagates to other devices on next transfer. */
    fun requestCancel(task: SyncTask, nowEpochMs: Long): SyncTask =
        if (task.taskState.isTerminal) task
        else task.copy(
            cancelRequested = true,
            updatedAtEpochMs = nowEpochMs,
            version = nextVersion(task.version),
            lastTransitionNote = "Cancellation requested",
        )

    /** Explicit user takeover: this device becomes the execution owner. */
    fun takeOver(task: SyncTask, thisDeviceId: String, nowEpochMs: Long): SyncTask =
        if (task.taskState.isTerminal || task.ownerDeviceId == thisDeviceId) task
        else task.copy(
            ownerDeviceId = thisDeviceId,
            updatedAtEpochMs = nowEpochMs,
            version = nextVersion(task.version),
            lastTransitionNote = "Taken over on this device",
        )

    /**
     * Recovery after a disconnect / process death / import: a task left
     * RUNNING was interrupted, so it becomes PAUSED (never silently
     * "completed", never auto-restarted — restarting could duplicate a
     * half-done action). A pending cancellation is applied. Everything
     * else, including terminal tasks, is returned unchanged.
     */
    fun recoverAfterDisconnect(task: SyncTask, nowEpochMs: Long): SyncTask = when {
        task.taskState.isTerminal -> task
        task.cancelRequested -> task.copy(
            state = TaskState.CANCELLED.name,
            updatedAtEpochMs = nowEpochMs,
            version = nextVersion(task.version),
            lastTransitionNote = "Cancelled (cancellation arrived while disconnected)",
        )
        task.taskState == TaskState.RUNNING -> task.copy(
            state = TaskState.PAUSED.name,
            updatedAtEpochMs = nowEpochMs,
            version = nextVersion(task.version),
            lastTransitionNote = "Paused after disconnect — check before resuming",
        )
        else -> task
    }

    fun recoverAll(tasks: List<SyncTask>, nowEpochMs: Long): List<SyncTask> =
        tasks.map { recoverAfterDisconnect(it, nowEpochMs) }

    /**
     * Merge two copies of the same task. Rules, in order:
     *  1. cancelRequested merges as OR.
     *  2. A terminal copy beats a non-terminal copy (work already finished
     *     somewhere must not be resurrected), unless the non-terminal copy
     *     is strictly newer AND the terminal copy is CANCELLED-by-flag only…
     *     no exceptions: terminal wins, full stop. Re-running finished work
     *     is the failure this layer exists to prevent.
     *  3. Otherwise the higher [SyncTask.version] wins; ties go to the
     *     later [SyncTask.updatedAtEpochMs], then to the local copy.
     * The merged version is max(both) so neither side re-wins next merge.
     */
    fun mergeTask(local: SyncTask, incoming: SyncTask): SyncTask {
        require(local.id == incoming.id) { "mergeTask needs two copies of the same task" }
        val winner = when {
            local.taskState.isTerminal && !incoming.taskState.isTerminal -> local
            incoming.taskState.isTerminal && !local.taskState.isTerminal -> incoming
            incoming.version != local.version ->
                if (incoming.version > local.version) incoming else local
            incoming.updatedAtEpochMs > local.updatedAtEpochMs -> incoming
            else -> local
        }
        return winner.copy(
            version = maxOf(local.version, incoming.version),
            cancelRequested = local.cancelRequested || incoming.cancelRequested ||
                winner.taskState == TaskState.CANCELLED,
            lastTransferredAtEpochMs = maxOf(
                local.lastTransferredAtEpochMs, incoming.lastTransferredAtEpochMs,
            ),
        )
    }
}

/** Duplicate-execution guard over the executed-action ledger. */
object ExecutionGuard {

    fun actionId(taskId: String, stepKey: String = ""): String =
        if (stepKey.isBlank()) taskId else "$taskId#$stepKey"

    fun alreadyExecuted(ledger: List<ExecutedAction>, actionId: String): Boolean =
        ledger.any { it.actionId == actionId }

    /**
     * May this task execute on this device right now? Only its owner, only
     * from a runnable state, never when cancellation was requested, and
     * never if the ledger says the action already ran (on any device).
     */
    fun mayExecute(
        task: SyncTask,
        thisDeviceId: String,
        ledger: List<ExecutedAction>,
        stepKey: String = "",
    ): Boolean {
        if (task.ownerDeviceId != thisDeviceId) return false
        // A corrupt/foreign state string must fail closed, not default to a
        // runnable state.
        if (TaskState.entries.none { it.name == task.state }) return false
        if (task.cancelRequested || task.taskState.isTerminal) return false
        if (task.taskState == TaskState.RUNNING && stepKey.isBlank()) return false
        return !alreadyExecuted(ledger, actionId(task.id, stepKey))
    }

    /** Append a ledger entry; returns the ledger unchanged if already present. */
    fun record(
        ledger: List<ExecutedAction>,
        task: SyncTask,
        thisDeviceId: String,
        nowEpochMs: Long,
        stepKey: String = "",
        outcome: String = "completed",
    ): List<ExecutedAction> {
        val id = actionId(task.id, stepKey)
        if (alreadyExecuted(ledger, id)) return ledger
        return ledger + ExecutedAction(
            actionId = id,
            taskId = task.id,
            executedAtEpochMs = nowEpochMs,
            deviceId = thisDeviceId,
            outcome = outcome,
        )
    }

    /** Union of two ledgers (import): first entry per actionId wins. */
    fun mergeLedgers(
        local: List<ExecutedAction>,
        incoming: List<ExecutedAction>,
    ): List<ExecutedAction> {
        val seen = HashSet<String>()
        return (local + incoming).filter { seen.add(it.actionId) }
    }
}
