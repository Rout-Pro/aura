package com.aura.aura_ui.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncLogicTest {

    // ── Encryption round-trip ──────────────────────────────────────────────

    @Test
    fun `export encrypts and decrypts with the right passphrase`() {
        val plaintext = "tasks and memory payload".toByteArray(Charsets.UTF_8)
        val envelope = SyncCrypto.encrypt(
            plaintext = plaintext,
            passphrase = "correct horse battery".toCharArray(),
            sourceDeviceId = "device-a",
            sourceDeviceName = "Phone A",
            categories = listOf("TASKS"),
            nowEpochMs = 1_000L,
        )
        assertNotNull(envelope)
        // Ciphertext must not leak the plaintext.
        assertFalse(envelope!!.contains("tasks and memory payload"))
        // Header is readable before decryption (import preview).
        val header = SyncCrypto.peekHeader(envelope)
        assertEquals("Phone A", header?.sourceDeviceName)
        assertEquals(listOf("TASKS"), header?.categories)

        val result = SyncCrypto.decrypt(envelope, "correct horse battery".toCharArray())
        assertTrue(result is SyncDecryptResult.Success)
        assertEquals(
            "tasks and memory payload",
            (result as SyncDecryptResult.Success).plaintext.toString(Charsets.UTF_8),
        )
    }

    @Test
    fun `wrong passphrase and tampered header are rejected`() {
        val envelope = SyncCrypto.encrypt(
            plaintext = "secret".toByteArray(Charsets.UTF_8),
            passphrase = "right-passphrase".toCharArray(),
            sourceDeviceId = "device-a",
            sourceDeviceName = "Phone A",
            categories = listOf("MEMORY"),
            nowEpochMs = 2_000L,
        )!!
        assertEquals(
            SyncDecryptResult.WrongPassphraseOrCorrupt,
            SyncCrypto.decrypt(envelope, "wrong-passphrase".toCharArray()),
        )
        // Header fields are AAD-bound: editing the timestamp breaks decryption.
        val tampered = envelope.replace("2000", "3000")
        assertEquals(
            SyncDecryptResult.WrongPassphraseOrCorrupt,
            SyncCrypto.decrypt(tampered, "right-passphrase".toCharArray()),
        )
        // Not an export file at all.
        assertTrue(
            SyncCrypto.decrypt("{\"hello\":1}", "right-passphrase".toCharArray())
                is SyncDecryptResult.UnsupportedFormat,
        )
    }

    @Test
    fun `short passphrase is refused and passphrase array is wiped`() {
        val short = "short".toCharArray()
        assertNull(
            SyncCrypto.encrypt(
                "x".toByteArray(), short, "device-a", "Phone A", emptyList(), 0L,
            ),
        )
        assertTrue(short.all { it == '\u0000' })

        val pass = "long-enough-passphrase".toCharArray()
        SyncCrypto.encrypt("x".toByteArray(), pass, "device-a", "Phone A", emptyList(), 0L)
        assertTrue(pass.all { it == '\u0000' })
    }

    // ── Selective export ───────────────────────────────────────────────────

    private fun record(
        id: String,
        category: ExportCategory,
        version: Long = 1L,
        payload: String = "{\"v\":$version}",
        memoryCategory: SyncMemoryCategory? = null,
        sensitive: Boolean = false,
        deleted: Boolean = false,
        updatedAt: Long = 100L,
        origin: String = "device-a",
    ): SyncRecord = SyncExportLogic.stamped(
        SyncRecord(
            id = id,
            category = category.name,
            memoryCategory = memoryCategory?.name ?: "",
            version = version,
            updatedAtEpochMs = updatedAt,
            originDeviceId = origin,
            deleted = deleted,
            sensitive = sensitive,
            payloadJson = payload,
        ),
    )

    @Test
    fun `sensitive data is not exported by default`() {
        val records = listOf(
            record("t1", ExportCategory.TASKS),
            record("p1", ExportCategory.PREFERENCES),
            record("c1", ExportCategory.CONTEXT),
            record("m1", ExportCategory.MEMORY, memoryCategory = SyncMemoryCategory.FACTS),
            record("s1", ExportCategory.PREFERENCES, sensitive = true),
        )
        val defaults = ExportCategory.entries.filter { it.defaultIncluded }.toSet()
        val selected = SyncExportLogic.selectRecords(records, defaults)
        assertEquals(setOf("t1", "p1"), selected.map { it.id }.toSet())

        // Opting MEMORY in still needs the subcategory; FACTS is sensitive,
        // so it additionally needs the explicit sensitive switch.
        val withMemory = SyncExportLogic.selectRecords(
            records,
            defaults + ExportCategory.MEMORY,
            memoryCategories = setOf(SyncMemoryCategory.FACTS),
        )
        assertFalse(withMemory.any { it.id == "m1" })
        val withSensitive = SyncExportLogic.selectRecords(
            records,
            defaults + ExportCategory.MEMORY,
            memoryCategories = setOf(SyncMemoryCategory.FACTS),
            includeSensitive = true,
        )
        assertTrue(withSensitive.any { it.id == "m1" })
        assertTrue(withSensitive.any { it.id == "s1" })
        // Context was never opted into.
        assertFalse(withSensitive.any { it.id == "c1" })
    }

    @Test
    fun `ledger rides along only with tasks category`() {
        val task = task("task-1", TaskState.PLANNED)
        val ledger = listOf(ExecutedAction("task-1", "task-1", 50L, "device-a"))
        val without = SyncExportLogic.buildBundle(
            "b1", "device-a", 100L, setOf(ExportCategory.PREFERENCES),
            records = emptyList(), tasks = listOf(task), ledger = ledger,
        )
        assertTrue(without.tasks.isEmpty())
        assertTrue(without.executedActions.isEmpty())
        val with = SyncExportLogic.buildBundle(
            "b2", "device-a", 100L, setOf(ExportCategory.TASKS),
            records = emptyList(), tasks = listOf(task), ledger = ledger,
        )
        assertEquals(1, with.tasks.size)
        assertEquals(100L, with.tasks.first().lastTransferredAtEpochMs)
        assertEquals(1, with.executedActions.size)
        // Bundle JSON round-trips.
        val decoded = SyncExportLogic.decodeBundle(SyncExportLogic.encodeBundle(with))
        assertEquals(with, decoded)
    }

    // ── Conflict detection ─────────────────────────────────────────────────

    @Test
    fun `classify covers new identical newer older conflict`() {
        val local = record("r1", ExportCategory.MEMORY, version = 2L, payload = "{\"a\":1}",
            memoryCategory = SyncMemoryCategory.PROFILE)
        assertEquals(RecordVerdict.NEW, SyncExportLogic.classify(null, local))
        assertEquals(RecordVerdict.IDENTICAL, SyncExportLogic.classify(local, local.copy()))
        val newer = record("r1", ExportCategory.MEMORY, version = 3L, payload = "{\"a\":2}",
            memoryCategory = SyncMemoryCategory.PROFILE)
        assertEquals(RecordVerdict.INCOMING_NEWER, SyncExportLogic.classify(local, newer))
        assertEquals(RecordVerdict.LOCAL_NEWER, SyncExportLogic.classify(newer, local))
        val divergent = record("r1", ExportCategory.MEMORY, version = 2L, payload = "{\"a\":9}",
            memoryCategory = SyncMemoryCategory.PROFILE, origin = "device-b")
        assertEquals(RecordVerdict.CONFLICT, SyncExportLogic.classify(local, divergent))
        // A newer tombstone wins over an older live copy (deletion propagates).
        val tombstone = record("r1", ExportCategory.MEMORY, version = 3L, payload = "",
            memoryCategory = SyncMemoryCategory.PROFILE, deleted = true)
        assertEquals(RecordVerdict.INCOMING_NEWER, SyncExportLogic.classify(local, tombstone))
    }

    @Test
    fun `merge plan applies safe records and surfaces conflicts`() {
        val local = listOf(
            record("keep", ExportCategory.PREFERENCES, version = 2L, payload = "{\"x\":1}"),
            record("clash", ExportCategory.PREFERENCES, version = 1L, payload = "{\"x\":1}"),
        )
        val bundle = SyncBundle(
            bundleId = "b", exportedAtEpochMs = 200L, sourceDeviceId = "device-b",
            categories = listOf("PREFERENCES"),
            records = listOf(
                record("fresh", ExportCategory.PREFERENCES, origin = "device-b"),
                record("keep", ExportCategory.PREFERENCES, version = 1L,
                    payload = "{\"x\":0}", origin = "device-b"),
                record("clash", ExportCategory.PREFERENCES, version = 1L,
                    payload = "{\"x\":2}", origin = "device-b"),
            ),
        )
        val plan = SyncExportLogic.planMerge(local, emptyList(), emptyList(), bundle, nowEpochMs = 300L)
        assertEquals(listOf("fresh"), plan.toApply.map { it.id })
        assertEquals(1, plan.localNewerCount)
        assertEquals(1, plan.conflicts.size)
        assertEquals("clash", plan.conflicts.first().incoming.id)

        // KEEP_BOTH stores the incoming copy under a derived id instead.
        val both = SyncExportLogic.planMerge(
            local, emptyList(), emptyList(), bundle,
            policy = MemoryConflictPolicy.KEEP_BOTH, nowEpochMs = 300L,
        )
        assertTrue(both.conflicts.isEmpty())
        assertTrue(both.toApply.any { it.id.startsWith("clash#conflict-") })
    }

    // ── Task state transitions ─────────────────────────────────────────────

    private fun task(
        id: String,
        state: TaskState,
        owner: String = "device-a",
        version: Long = 1L,
        cancelRequested: Boolean = false,
        updatedAt: Long = 100L,
    ): SyncTask = SyncTask(
        id = id,
        title = "Task $id",
        state = state.name,
        originDeviceId = "device-a",
        ownerDeviceId = owner,
        createdAtEpochMs = 10L,
        updatedAtEpochMs = updatedAt,
        version = version,
        cancelRequested = cancelRequested,
    )

    @Test
    fun `legal transitions apply and bump version, illegal ones refuse`() {
        val created = task("t", TaskState.CREATED)
        val planned = TaskContinuity.transition(created, TaskState.PLANNED, 200L)
        assertNotNull(planned)
        assertEquals(2L, planned!!.version)
        val running = TaskContinuity.transition(planned, TaskState.RUNNING, 300L)
        assertNotNull(running)
        val done = TaskContinuity.transition(running!!, TaskState.COMPLETED, 400L)
        assertNotNull(done)
        // Terminal is final.
        assertNull(TaskContinuity.transition(done!!, TaskState.RUNNING, 500L))
        assertNull(TaskContinuity.transition(done, TaskState.PLANNED, 500L))
        // Skipping the lifecycle is refused.
        assertNull(TaskContinuity.transition(created, TaskState.COMPLETED, 200L))
        assertNull(TaskContinuity.transition(created, TaskState.RUNNING, 200L))
        // A cancel-requested task must never start.
        val cancelled = TaskContinuity.requestCancel(planned, 250L)
        assertTrue(cancelled.cancelRequested)
        assertNull(TaskContinuity.transition(cancelled, TaskState.RUNNING, 260L))
    }

    @Test
    fun `recovery pauses interrupted work and applies pending cancellation`() {
        val running = task("r", TaskState.RUNNING)
        val recovered = TaskContinuity.recoverAfterDisconnect(running, 999L)
        assertEquals(TaskState.PAUSED, recovered.taskState)

        val cancelPending = task("c", TaskState.WAITING, cancelRequested = true)
        assertEquals(
            TaskState.CANCELLED,
            TaskContinuity.recoverAfterDisconnect(cancelPending, 999L).taskState,
        )
        // Terminal and resting tasks are untouched.
        val done = task("d", TaskState.COMPLETED)
        assertEquals(done, TaskContinuity.recoverAfterDisconnect(done, 999L))
        val waiting = task("w", TaskState.WAITING)
        assertEquals(waiting, TaskContinuity.recoverAfterDisconnect(waiting, 999L))
    }

    @Test
    fun `task merge keeps terminal state and propagates cancellation`() {
        val localDone = task("t", TaskState.COMPLETED, version = 3L)
        val incomingRunning = task("t", TaskState.RUNNING, version = 5L, updatedAt = 500L)
        // Even a higher-version running copy cannot resurrect finished work.
        assertEquals(
            TaskState.COMPLETED,
            TaskContinuity.mergeTask(localDone, incomingRunning).taskState,
        )
        val localPlanned = task("t", TaskState.PLANNED, version = 2L)
        val incomingCancel = task("t", TaskState.PLANNED, version = 2L, cancelRequested = true)
        assertTrue(TaskContinuity.mergeTask(localPlanned, incomingCancel).cancelRequested)
    }

    // ── Duplicate execution prevention ─────────────────────────────────────

    @Test
    fun `executed actions never run twice, on any device`() {
        val t = task("task-9", TaskState.PLANNED, owner = "device-a")
        var ledger = emptyList<ExecutedAction>()
        assertTrue(ExecutionGuard.mayExecute(t, "device-a", ledger))
        // Only the owner may execute.
        assertFalse(ExecutionGuard.mayExecute(t, "device-b", ledger))

        ledger = ExecutionGuard.record(ledger, t, "device-a", 500L)
        assertFalse(ExecutionGuard.mayExecute(t, "device-a", ledger))
        // Recording twice is a no-op.
        assertEquals(1, ExecutionGuard.record(ledger, t, "device-a", 600L).size)

        // Import path: the same task arriving non-terminal with its action
        // already in the merged ledger is flagged as a duplicate.
        val bundle = SyncBundle(
            bundleId = "b", exportedAtEpochMs = 700L, sourceDeviceId = "device-b",
            categories = listOf("TASKS"),
            tasks = listOf(t.copy(state = TaskState.PLANNED.name, version = 4L)),
            executedActions = ledger,
        )
        val plan = SyncExportLogic.planMerge(
            emptyList(), emptyList(), emptyList(), bundle, nowEpochMs = 800L,
        )
        assertEquals(listOf("task-9"), plan.duplicateTaskIds)
        assertFalse(
            ExecutionGuard.mayExecute(plan.mergedTasks.first(), "device-a", plan.mergedLedger),
        )
    }

    @Test
    fun `imported running task is paused, not raced`() {
        val runningElsewhere = task("task-7", TaskState.RUNNING, owner = "device-b", version = 2L)
        val bundle = SyncBundle(
            bundleId = "b", exportedAtEpochMs = 700L, sourceDeviceId = "device-b",
            categories = listOf("TASKS"),
            tasks = listOf(runningElsewhere),
        )
        val plan = SyncExportLogic.planMerge(
            emptyList(), emptyList(), emptyList(), bundle, nowEpochMs = 800L,
        )
        assertEquals(TaskState.PAUSED, plan.mergedTasks.first().taskState)
        // Ownership stays with the other device until explicit takeover.
        assertEquals("device-b", plan.mergedTasks.first().ownerDeviceId)
        val taken = TaskContinuity.takeOver(plan.mergedTasks.first(), "device-a", 900L)
        assertEquals("device-a", taken.ownerDeviceId)
    }
}
