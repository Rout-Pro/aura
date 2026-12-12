package com.aura.aura_ui.core6

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

// ============================================================================
// Task Execution Engine — queue, history, retry with backoff, cancel,
// checkpoints, timeout, interrupted recovery, duplicate prevention.
//
// Generic on purpose: the Central Intelligence Core submits a whole plan as
// one task (checkpointing after each step), and other callers can submit
// single jobs. Work always runs on a background dispatcher — never the UI
// thread. One task at a time by default: phone actions must not race.
// ============================================================================

@Serializable
enum class TaskState {
    Queued,
    Running,
    Completed,
    Failed,
    Cancelled,

    /** App died while this was queued/running; needs the user's decision. */
    Interrupted,
    ;

    val isActive: Boolean get() = this == Queued || this == Running
    val isTerminal: Boolean get() = !isActive
}

@Serializable
data class TaskRecord(
    val id: String,
    /** Idempotency key; same key while active/recently done = duplicate. */
    val dedupeKey: String,
    val title: String,
    val state: TaskState = TaskState.Queued,
    val attempts: Int = 0,
    /** Opaque resume marker written by the work itself (e.g. done step ids). */
    val checkpoint: String = "",
    val resultSummary: String = "",
    val failureMessage: String = "",
    val createdAtEpochMs: Long = 0L,
    val startedAtEpochMs: Long = 0L,
    val finishedAtEpochMs: Long = 0L,
)

/** Retry with capped exponential backoff. Pure and unit-tested. */
data class RetryPolicy(
    val maxAttempts: Int = 3,
    val baseDelayMs: Long = 1_000L,
    val maxDelayMs: Long = 30_000L,
    val multiplier: Double = 2.0,
) {
    /** Delay before retry number [retryIndex] (1 = first retry). */
    fun delayForRetry(retryIndex: Int): Long {
        if (retryIndex <= 0) return 0L
        var value = baseDelayMs.toDouble()
        repeat(retryIndex - 1) { value *= multiplier }
        return value.toLong().coerceIn(0L, maxDelayMs)
    }

    fun shouldRetry(attemptsSoFar: Int): Boolean = attemptsSoFar < maxAttempts
}

/** Persistence for task records/checkpoints (Core6Store on Android). */
interface TaskRecordStore {
    fun loadAll(): List<TaskRecord>
    fun saveAll(records: List<TaskRecord>)
}

/** In-memory store for tests and previews. */
class InMemoryTaskRecordStore(initial: List<TaskRecord> = emptyList()) : TaskRecordStore {
    private var records: List<TaskRecord> = initial
    @Synchronized
    override fun loadAll(): List<TaskRecord> = records
    @Synchronized
    override fun saveAll(records: List<TaskRecord>) {
        this.records = records
    }
}

sealed interface SubmitResult {
    data class Accepted(val record: TaskRecord) : SubmitResult

    /** Same dedupe key already active or recently completed; not run again. */
    data class Duplicate(val existing: TaskRecord) : SubmitResult
    data class Rejected(val reason: String) : SubmitResult
}

class TaskExecutionEngine(
    private val store: TaskRecordStore = InMemoryTaskRecordStore(),
    private val scope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
    /** Completed task with same dedupe key inside this window blocks re-runs. */
    private val dedupeWindowMs: Long = 10 * 60_000L,
    private val maxHistory: Int = 100,
) {
    private class Pending(
        val record: TaskRecord,
        val retryPolicy: RetryPolicy,
        val timeoutMs: Long,
        val work: suspend (attempt: Int, checkpoint: String, reportCheckpoint: (String) -> Unit) -> String,
        val completion: CompletableDeferred<TaskRecord>,
    )

    private val mutex = Mutex()
    private val queue = ArrayDeque<Pending>()
    private var workerJob: Job? = null
    private var running: Pending? = null
    private var runningJob: Job? = null

    private val _history = MutableStateFlow<List<TaskRecord>>(emptyList())

    /** Newest first. Real records only — this is the Command Center source. */
    val history: StateFlow<List<TaskRecord>> = _history.asStateFlow()

    private val _active = MutableStateFlow<TaskRecord?>(null)
    val active: StateFlow<TaskRecord?> = _active.asStateFlow()

    init {
        _history.value = store.loadAll()
            .sortedByDescending { it.createdAtEpochMs }
            .take(maxHistory)
    }

    /**
     * Queue [work]. Returns immediately; use [await] for the final record.
     * Duplicate prevention: an active task, or one completed within
     * [dedupeWindowMs], with the same [dedupeKey] is returned as
     * [SubmitResult.Duplicate] and the work is NOT run again (unless
     * [force] — an explicit user retry).
     */
    suspend fun submit(
        id: String,
        dedupeKey: String,
        title: String,
        retryPolicy: RetryPolicy = RetryPolicy(),
        timeoutMs: Long = 10 * 60_000L,
        force: Boolean = false,
        resumeCheckpoint: String = "",
        work: suspend (attempt: Int, checkpoint: String, reportCheckpoint: (String) -> Unit) -> String,
    ): SubmitResult {
        if (title.isBlank()) return SubmitResult.Rejected("Task title is empty.")
        return mutex.withLock {
            if (!force && dedupeKey.isNotBlank()) {
                val now = clock()
                val duplicate = _history.value.firstOrNull { record ->
                    record.dedupeKey == dedupeKey && (
                        record.state.isActive ||
                            (record.state == TaskState.Completed &&
                                now - record.finishedAtEpochMs < dedupeWindowMs)
                        )
                }
                if (duplicate != null) return@withLock SubmitResult.Duplicate(duplicate)
            }
            val record = TaskRecord(
                id = id,
                dedupeKey = dedupeKey,
                title = title,
                state = TaskState.Queued,
                checkpoint = resumeCheckpoint,
                createdAtEpochMs = clock(),
            )
            val pending = Pending(record, retryPolicy, timeoutMs, work, CompletableDeferred())
            queue.addLast(pending)
            completions[id] = pending.completion
            upsert(record)
            ensureWorkerLocked()
            SubmitResult.Accepted(record)
        }
    }

    private val completions = mutableMapOf<String, CompletableDeferred<TaskRecord>>()

    /** Suspend until the task reaches a terminal state. */
    suspend fun await(id: String): TaskRecord? {
        val deferred = mutex.withLock { completions[id] }
            ?: return _history.value.firstOrNull { it.id == id }
        return deferred.await()
    }

    /** Cancel a queued or running task. Returns false if it already finished. */
    suspend fun cancel(id: String): Boolean = mutex.withLock {
        val queued = queue.firstOrNull { it.record.id == id }
        if (queued != null) {
            queue.remove(queued)
            val cancelled = queued.record.copy(
                state = TaskState.Cancelled,
                failureMessage = "Cancelled before it started. Nothing ran.",
                finishedAtEpochMs = clock(),
            )
            upsert(cancelled)
            queued.completion.complete(cancelled)
            return@withLock true
        }
        if (running?.record?.id == id) {
            runningJob?.cancel()
            return@withLock true
        }
        false
    }

    fun isActive(id: String): Boolean =
        _history.value.any { it.id == id && it.state.isActive }

    /**
     * Interrupted recovery, called once after process start: anything left
     * Queued/Running in the persisted history belongs to a dead process
     * (its work lambda is gone), so it is marked Interrupted with a clear
     * message instead of pretending it is still running. The user can
     * retry it explicitly, resuming from its checkpoint.
     */
    suspend fun recoverInterrupted(): List<TaskRecord> = mutex.withLock {
        val recovered = mutableListOf<TaskRecord>()
        _history.value = _history.value.map { record ->
            if (record.state.isActive && running?.record?.id != record.id &&
                queue.none { it.record.id == record.id }
            ) {
                val interrupted = record.copy(
                    state = TaskState.Interrupted,
                    failureMessage = "Interrupted — the app closed while this was " +
                        "${record.state.name.lowercase()}. Nothing after the last " +
                        "checkpoint ran. Retry to resume.",
                    finishedAtEpochMs = clock(),
                )
                recovered += interrupted
                interrupted
            } else {
                record
            }
        }
        if (recovered.isNotEmpty()) persist()
        recovered
    }

    private fun ensureWorkerLocked() {
        if (workerJob?.isActive == true) return
        workerJob = scope.launch { workerLoop() }
    }

    private suspend fun workerLoop() {
        while (true) {
            val pending = mutex.withLock {
                val next = queue.removeFirstOrNull()
                if (next == null) {
                    workerJob = null
                } else {
                    running = next
                }
                next
            } ?: return
            val job = scope.launch { execute(pending) }
            mutex.withLock { runningJob = job }
            job.join()
            mutex.withLock {
                running = null
                runningJob = null
                _active.value = null
            }
        }
    }

    private suspend fun execute(pending: Pending) {
        var record = pending.record.copy(
            state = TaskState.Running,
            startedAtEpochMs = clock(),
        )
        upsert(record)
        _active.value = record

        var checkpoint = record.checkpoint
        var attempt = 0
        var lastFailure = ""
        while (true) {
            attempt += 1
            record = record.copy(attempts = attempt, state = TaskState.Running)
            upsert(record)
            _active.value = record
            try {
                val summary = withTimeoutOrNull(pending.timeoutMs) {
                    pending.work(attempt, checkpoint) { newCheckpoint ->
                        checkpoint = newCheckpoint
                        record = record.copy(checkpoint = newCheckpoint)
                        upsert(record)
                    }
                }
                if (summary == null) {
                    lastFailure = "Timed out after ${pending.timeoutMs / 1_000}s " +
                        "on attempt $attempt. The step did not finish."
                } else {
                    val done = record.copy(
                        state = TaskState.Completed,
                        checkpoint = checkpoint,
                        resultSummary = summary.take(500),
                        failureMessage = "",
                        finishedAtEpochMs = clock(),
                    )
                    upsert(done)
                    pending.completion.complete(done)
                    return
                }
            } catch (cancelled: CancellationException) {
                val done = record.copy(
                    state = TaskState.Cancelled,
                    checkpoint = checkpoint,
                    failureMessage = "Cancelled by you. Steps after the last " +
                        "checkpoint did not run.",
                    finishedAtEpochMs = clock(),
                )
                upsert(done)
                pending.completion.complete(done)
                return
            } catch (t: Throwable) {
                lastFailure = clearFailure(t, attempt)
            }

            if (!pending.retryPolicy.shouldRetry(attempt)) {
                val done = record.copy(
                    state = TaskState.Failed,
                    checkpoint = checkpoint,
                    failureMessage = lastFailure +
                        " Gave up after $attempt attempt(s). You can retry manually.",
                    finishedAtEpochMs = clock(),
                )
                upsert(done)
                pending.completion.complete(done)
                return
            }
            // Backoff before the next attempt; cancellation interrupts it.
            try {
                sleeper(pending.retryPolicy.delayForRetry(attempt))
            } catch (cancelled: CancellationException) {
                val done = record.copy(
                    state = TaskState.Cancelled,
                    checkpoint = checkpoint,
                    failureMessage = "Cancelled while waiting to retry.",
                    finishedAtEpochMs = clock(),
                )
                upsert(done)
                pending.completion.complete(done)
                return
            }
        }
    }

    private fun clearFailure(t: Throwable, attempt: Int): String {
        val detail = t.message?.takeIf { it.isNotBlank() }
            ?: t.javaClass.simpleName
        return "Attempt $attempt failed: $detail"
    }

    @Synchronized
    private fun upsert(record: TaskRecord) {
        val existing = _history.value
        _history.value = if (existing.any { it.id == record.id }) {
            existing.map { if (it.id == record.id) record else it }
        } else {
            (listOf(record) + existing).take(maxHistory)
        }
        persist()
    }

    private fun persist() {
        runCatching { store.saveAll(_history.value) }
    }
}
