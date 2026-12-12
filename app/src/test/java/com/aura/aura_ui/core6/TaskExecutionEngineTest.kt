package com.aura.aura_ui.core6

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskExecutionEngineTest {

    private fun engine(
        store: TaskRecordStore = InMemoryTaskRecordStore(),
        delays: MutableList<Long> = mutableListOf(),
        clock: () -> Long = { 1_000L },
    ): TaskExecutionEngine = TaskExecutionEngine(
        store = store,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        clock = clock,
        sleeper = { ms -> delays += ms },
    )

    @Test
    fun `retry policy backoff is exponential and capped`() {
        val policy = RetryPolicy(maxAttempts = 5, baseDelayMs = 100, maxDelayMs = 250)
        assertEquals(100L, policy.delayForRetry(1))
        assertEquals(200L, policy.delayForRetry(2))
        assertEquals(250L, policy.delayForRetry(3))
        assertEquals(250L, policy.delayForRetry(10))
        assertTrue(policy.shouldRetry(4))
        assertEquals(false, policy.shouldRetry(5))
    }

    @Test
    fun `task runs, checkpoints and completes with history`() = runBlocking {
        val engine = engine()
        val result = engine.submit("t1", "key-1", "Do thing") { _, _, checkpoint ->
            checkpoint("step-a-done")
            "all done"
        }
        assertTrue(result is SubmitResult.Accepted)
        val record = engine.await("t1")!!
        assertEquals(TaskState.Completed, record.state)
        assertEquals("all done", record.resultSummary)
        assertEquals("step-a-done", record.checkpoint)
        assertEquals(1, record.attempts)
        assertEquals(listOf("t1"), engine.history.value.map { it.id })
    }

    @Test
    fun `retryable failures retry with backoff then succeed`() = runBlocking {
        val delays = mutableListOf<Long>()
        val engine = engine(delays = delays)
        var calls = 0
        engine.submit(
            "t1", "key-1", "Flaky",
            retryPolicy = RetryPolicy(maxAttempts = 3, baseDelayMs = 100),
        ) { _, _, _ ->
            calls += 1
            if (calls < 3) throw IllegalStateException("provider busy")
            "ok on third"
        }
        val record = engine.await("t1")!!
        assertEquals(TaskState.Completed, record.state)
        assertEquals(3, record.attempts)
        assertEquals(listOf(100L, 200L), delays)
    }

    @Test
    fun `exhausted retries fail with a clear message`() = runBlocking {
        val engine = engine()
        engine.submit(
            "t1", "key-1", "Always fails",
            retryPolicy = RetryPolicy(maxAttempts = 2, baseDelayMs = 1),
        ) { _, _, _ -> throw IllegalStateException("no network") }
        val record = engine.await("t1")!!
        assertEquals(TaskState.Failed, record.state)
        assertTrue(record.failureMessage.contains("no network"))
        assertTrue(record.failureMessage.contains("Gave up after 2"))
    }

    @Test
    fun `duplicate active or recently completed task is not run twice`() = runBlocking {
        var now = 1_000L
        val engine = engine(clock = { now })
        var calls = 0
        engine.submit("t1", "same-key", "Thing") { _, _, _ -> calls += 1; "done" }
        engine.await("t1")

        val duplicate = engine.submit("t2", "same-key", "Thing again") { _, _, _ ->
            calls += 1; "done again"
        }
        assertTrue(duplicate is SubmitResult.Duplicate)
        assertEquals(1, calls)

        // Explicit force (user retry) runs it again.
        val forced = engine.submit("t3", "same-key", "Thing again", force = true) { _, _, _ ->
            calls += 1; "done again"
        }
        assertTrue(forced is SubmitResult.Accepted)
        engine.await("t3")
        assertEquals(2, calls)

        // After the dedupe window it may run without force.
        now += 11 * 60_000L
        val later = engine.submit("t4", "same-key", "Thing later") { _, _, _ ->
            calls += 1; "done later"
        }
        assertTrue(later is SubmitResult.Accepted)
        engine.await("t4")
        assertEquals(3, calls)
    }

    @Test
    fun `timeout fails the task with a clear message`() = runBlocking {
        val engine = engine()
        engine.submit(
            "t1", "key-1", "Slow",
            retryPolicy = RetryPolicy(maxAttempts = 1),
            timeoutMs = 50,
        ) { _, _, _ ->
            delay(5_000)
            "never"
        }
        val record = engine.await("t1")!!
        assertEquals(TaskState.Failed, record.state)
        assertTrue(record.failureMessage.contains("Timed out"))
    }

    @Test
    fun `queued task can be cancelled before it runs`() = runBlocking {
        val engine = engine()
        val first = async {
            engine.submit("t1", "k1", "First") { _, _, _ ->
                delay(300)
                "first done"
            }
            engine.await("t1")
        }
        // Wait until first is actually running so second stays queued.
        while (engine.active.value?.id != "t1") delay(10)
        engine.submit("t2", "k2", "Second") { _, _, _ -> "second done" }
        assertTrue(engine.cancel("t2"))
        val second = engine.await("t2")!!
        assertEquals(TaskState.Cancelled, second.state)
        assertTrue(second.failureMessage.contains("Nothing ran"))
        assertEquals(TaskState.Completed, first.await()!!.state)
    }

    @Test
    fun `running task can be cancelled`() = runBlocking {
        val engine = engine()
        engine.submit("t1", "k1", "Long") { _, _, _ ->
            delay(5_000)
            "never"
        }
        while (engine.active.value?.id != "t1") delay(10)
        assertTrue(engine.cancel("t1"))
        val record = engine.await("t1")!!
        assertEquals(TaskState.Cancelled, record.state)
    }

    @Test
    fun `interrupted recovery marks dead-process tasks honestly`() = runBlocking {
        val store = InMemoryTaskRecordStore(
            listOf(
                TaskRecord(
                    id = "old-running",
                    dedupeKey = "k1",
                    title = "Was running",
                    state = TaskState.Running,
                    checkpoint = "step-1",
                    createdAtEpochMs = 10L,
                ),
                TaskRecord(
                    id = "old-done",
                    dedupeKey = "k2",
                    title = "Finished",
                    state = TaskState.Completed,
                    createdAtEpochMs = 5L,
                    finishedAtEpochMs = 6L,
                ),
            ),
        )
        val engine = engine(store = store)
        val recovered = engine.recoverInterrupted()
        assertEquals(listOf("old-running"), recovered.map { it.id })
        val record = engine.history.value.first { it.id == "old-running" }
        assertEquals(TaskState.Interrupted, record.state)
        assertEquals("step-1", record.checkpoint) // checkpoint kept for resume
        assertTrue(record.failureMessage.contains("Interrupted"))
        // Completed history is untouched.
        assertEquals(
            TaskState.Completed,
            engine.history.value.first { it.id == "old-done" }.state,
        )
    }

    @Test
    fun `blank title is rejected`() = runBlocking {
        val engine = engine()
        val result = engine.submit("t1", "k1", "  ") { _, _, _ -> "x" }
        assertTrue(result is SubmitResult.Rejected)
    }
}
