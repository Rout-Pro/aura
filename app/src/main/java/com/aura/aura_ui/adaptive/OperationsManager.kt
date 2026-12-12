package com.aura.aura_ui.adaptive

/**
 * Autonomous Operations Manager model: long-running tasks with
 * dependencies, priority, checkpoints, pause/resume, recovery, retry,
 * failure detection and completion verification.
 *
 * Honesty rule: a task is COMPLETE only after verification passes.
 * Anything else keeps its real status (RUNNING / PAUSED / FAILED /
 * AWAITING_VERIFICATION) — never silently "done".
 */
enum class OpTaskStatus {
    QUEUED, RUNNING, PAUSED, BLOCKED, AWAITING_VERIFICATION,
    COMPLETE, FAILED, CANCELLED,
}

enum class OpPriority { LOW, NORMAL, HIGH, CRITICAL }

data class OpCheckpoint(val label: String, val atEpochMs: Long, val note: String = "")

data class OpHistoryEntry(val atEpochMs: Long, val event: String)

data class OpTask(
    val id: String,
    val title: String,
    val status: OpTaskStatus = OpTaskStatus.QUEUED,
    val priority: OpPriority = OpPriority.NORMAL,
    val dependsOn: List<String> = emptyList(),
    val checkpoints: List<OpCheckpoint> = emptyList(),
    val history: List<OpHistoryEntry> = emptyList(),
    val attempts: Int = 0,
    val maxAttempts: Int = 3,
    val lastError: String = "",
    val verifiedComplete: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
) {
    val isTerminal: Boolean
        get() = status == OpTaskStatus.COMPLETE || status == OpTaskStatus.CANCELLED ||
            (status == OpTaskStatus.FAILED && attempts >= maxAttempts)
}

class OperationsManager {
    private val tasks = linkedMapOf<String, OpTask>()

    fun tasks(): List<OpTask> = tasks.values.toList()
    fun task(id: String): OpTask? = tasks[id]

    fun add(task: OpTask): OpTask {
        require(task.id !in tasks) { "duplicate task id ${task.id}" }
        val stored = task.copy(
            history = task.history + OpHistoryEntry(task.createdAtEpochMs, "created"))
        tasks[task.id] = stored
        return stored
    }

    private fun update(id: String, now: Long, event: String, change: (OpTask) -> OpTask): OpTask? {
        val current = tasks[id] ?: return null
        val next = change(current).copy(
            updatedAtEpochMs = now,
            history = current.history + OpHistoryEntry(now, event),
        )
        tasks[id] = next
        return next
    }

    /** Dependencies that are not verified-complete block the task. */
    fun unmetDependencies(id: String): List<String> {
        val t = tasks[id] ?: return emptyList()
        return t.dependsOn.filter { dep -> tasks[dep]?.verifiedComplete != true }
    }

    fun start(id: String, now: Long = 0L): OpTask? {
        val t = tasks[id] ?: return null
        if (t.isTerminal) return t
        if (unmetDependencies(id).isNotEmpty()) {
            return update(id, now, "blocked: unmet dependencies") {
                it.copy(status = OpTaskStatus.BLOCKED)
            }
        }
        return update(id, now, "started (attempt ${t.attempts + 1})") {
            it.copy(status = OpTaskStatus.RUNNING, attempts = it.attempts + 1, lastError = "")
        }
    }

    fun pause(id: String, now: Long = 0L): OpTask? {
        val t = tasks[id] ?: return null
        if (t.status != OpTaskStatus.RUNNING) return t
        return update(id, now, "paused") { it.copy(status = OpTaskStatus.PAUSED) }
    }

    fun resume(id: String, now: Long = 0L): OpTask? {
        val t = tasks[id] ?: return null
        if (t.status != OpTaskStatus.PAUSED && t.status != OpTaskStatus.BLOCKED) return t
        if (unmetDependencies(id).isNotEmpty()) {
            return update(id, now, "still blocked") { it.copy(status = OpTaskStatus.BLOCKED) }
        }
        return update(id, now, "resumed") { it.copy(status = OpTaskStatus.RUNNING) }
    }

    fun checkpoint(id: String, label: String, now: Long = 0L, note: String = ""): OpTask? =
        update(id, now, "checkpoint: $label") {
            it.copy(checkpoints = it.checkpoints + OpCheckpoint(label, now, note))
        }

    /** Work finished but NOT yet verified — status stays honest. */
    fun markAwaitingVerification(id: String, now: Long = 0L): OpTask? =
        update(id, now, "awaiting verification") {
            it.copy(status = OpTaskStatus.AWAITING_VERIFICATION)
        }

    /**
     * Completion verification: only a passing verification completes a
     * task. A failing verification sends it back to FAILED (retryable).
     */
    fun verify(id: String, passed: Boolean, now: Long = 0L, detail: String = ""): OpTask? {
        val t = tasks[id] ?: return null
        if (t.status != OpTaskStatus.AWAITING_VERIFICATION) return t
        return if (passed) {
            update(id, now, "verified complete $detail".trim()) {
                it.copy(status = OpTaskStatus.COMPLETE, verifiedComplete = true)
            }
        } else {
            update(id, now, "verification failed $detail".trim()) {
                it.copy(status = OpTaskStatus.FAILED, verifiedComplete = false,
                    lastError = detail.ifBlank { "verification failed" })
            }
        }
    }

    fun fail(id: String, error: String, now: Long = 0L): OpTask? =
        update(id, now, "failed: $error") {
            it.copy(status = OpTaskStatus.FAILED, lastError = error)
        }

    /** Retry only when attempts remain; otherwise stays FAILED. */
    fun retry(id: String, now: Long = 0L): OpTask? {
        val t = tasks[id] ?: return null
        if (t.status != OpTaskStatus.FAILED) return t
        if (t.attempts >= t.maxAttempts) {
            return update(id, now, "retry refused: attempts exhausted") { it }
        }
        return update(id, now, "retry queued") { it.copy(status = OpTaskStatus.QUEUED) }
    }

    fun cancel(id: String, now: Long = 0L): OpTask? {
        val t = tasks[id] ?: return null
        if (t.status == OpTaskStatus.COMPLETE) return t
        return update(id, now, "cancelled") { it.copy(status = OpTaskStatus.CANCELLED) }
    }

    /**
     * Recovery after a restart: tasks that were RUNNING are NOT assumed
     * done — they return to PAUSED at their last checkpoint for review.
     */
    fun recoverAfterRestart(now: Long = 0L): List<OpTask> =
        tasks.values.filter { it.status == OpTaskStatus.RUNNING }.mapNotNull { t ->
            update(t.id, now, "recovered after restart; paused at last checkpoint") {
                it.copy(status = OpTaskStatus.PAUSED)
            }
        }

    /** Next runnable tasks: queued, dependencies met, priority first. */
    fun runnable(): List<OpTask> =
        tasks.values
            .filter { it.status == OpTaskStatus.QUEUED && unmetDependencies(it.id).isEmpty() }
            .sortedByDescending { it.priority.ordinal }

    /** Failure detection: failed-exhausted + long-blocked tasks. */
    fun detectedFailures(): List<OpTask> =
        tasks.values.filter {
            (it.status == OpTaskStatus.FAILED && it.attempts >= it.maxAttempts) ||
                it.status == OpTaskStatus.BLOCKED
        }
}
