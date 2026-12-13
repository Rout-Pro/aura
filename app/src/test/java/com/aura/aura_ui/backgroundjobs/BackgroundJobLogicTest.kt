package com.aura.aura_ui.backgroundjobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class BackgroundJobLogicTest {

    private val zone: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun millisAt(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        LocalDateTime.of(year, month, day, hour, minute).atZone(zone)
            .toInstant().toEpochMilli()

    private fun job(
        schedule: JobSchedule = JobSchedule(JobScheduleKind.DAILY, 7, 0),
        enabled: Boolean = true,
        stage: JobRunStage = JobRunStage.NEVER_RUN,
        started: Long = 0,
        finished: Long = 0,
        created: Long = millisAt(2026, 12, 13, 20, 0),
    ) = BackgroundJob(
        id = "job-1",
        title = "Morning news",
        query = "aaj ki tech khabar",
        schedule = schedule,
        constraints = JobConstraintsSpec(requiresUnmeteredNetwork = true),
        enabled = enabled,
        createdAtMillis = created,
        lastStartedAtMillis = started,
        lastFinishedAtMillis = finished,
        stage = stage,
    )

    @Test fun `daily job created in evening first runs next morning`() {
        val now = millisAt(2026, 12, 13, 20, 30)
        assertEquals(
            millisAt(2026, 12, 14, 7, 0),
            BackgroundJobLogic.nextDailyRunMillis(7, 0, now, zone),
        )
    }

    @Test fun `daily job created before its time runs today`() {
        val now = millisAt(2026, 12, 13, 5, 15)
        assertEquals(
            millisAt(2026, 12, 13, 7, 0),
            BackgroundJobLogic.nextDailyRunMillis(7, 0, now, zone),
        )
    }

    @Test fun `daily job created exactly at its time waits until tomorrow`() {
        val now = millisAt(2026, 12, 13, 7, 0)
        assertEquals(
            millisAt(2026, 12, 14, 7, 0),
            BackgroundJobLogic.nextDailyRunMillis(7, 0, now, zone),
        )
    }

    @Test fun `initial delay matches schedule kind`() {
        val now = millisAt(2026, 12, 13, 20, 0)
        val daily = JobSchedule(JobScheduleKind.DAILY, 7, 0)
        assertEquals(
            11L * 60 * 60 * 1000,
            BackgroundJobLogic.initialDelayMillis(daily, now, zone),
        )
        val interval = JobSchedule(JobScheduleKind.INTERVAL, intervalHours = 6)
        assertEquals(
            6L * 60 * 60 * 1000,
            BackgroundJobLogic.initialDelayMillis(interval, now, zone),
        )
        assertEquals(
            24L * 60 * 60 * 1000,
            BackgroundJobLogic.repeatIntervalMillis(daily),
        )
    }

    @Test fun `validation rejects blank and out of range jobs`() {
        val daily = JobSchedule(JobScheduleKind.DAILY, 7, 0)
        assertNull(BackgroundJobLogic.validationError("News", "query", daily))
        assertNotNull(BackgroundJobLogic.validationError("", "query", daily))
        assertNotNull(BackgroundJobLogic.validationError("News", " ", daily))
        assertNotNull(
            BackgroundJobLogic.validationError(
                "News", "query", JobSchedule(JobScheduleKind.DAILY, 24, 0),
            ),
        )
        assertNotNull(
            BackgroundJobLogic.validationError(
                "News", "query",
                JobSchedule(JobScheduleKind.INTERVAL, intervalHours = 0),
            ),
        )
        assertNotNull(
            BackgroundJobLogic.validationError(
                "News", "query",
                JobSchedule(JobScheduleKind.INTERVAL, intervalHours = 200),
            ),
        )
    }

    @Test fun `status comes from the checkpoint honestly`() {
        val now = millisAt(2026, 12, 14, 8, 0)
        assertEquals(
            JobDisplayStatus.DISABLED,
            BackgroundJobLogic.displayStatus(job(enabled = false), now),
        )
        assertEquals(
            JobDisplayStatus.WAITING_FIRST_RUN,
            BackgroundJobLogic.displayStatus(job(), now),
        )
        assertEquals(
            JobDisplayStatus.RUNNING,
            BackgroundJobLogic.displayStatus(
                job(stage = JobRunStage.RUNNING, started = now - 60_000), now,
            ),
        )
        // A RUNNING checkpoint from hours ago was cut off — never shown done.
        assertEquals(
            JobDisplayStatus.INTERRUPTED,
            BackgroundJobLogic.displayStatus(
                job(
                    stage = JobRunStage.RUNNING,
                    started = now - BackgroundJobLogic.INTERRUPTED_AFTER_MILLIS - 1,
                ),
                now,
            ),
        )
        assertEquals(
            JobDisplayStatus.DONE,
            BackgroundJobLogic.displayStatus(
                job(stage = JobRunStage.DONE, finished = now - 60_000), now,
            ),
        )
        assertEquals(
            JobDisplayStatus.FAILED,
            BackgroundJobLogic.displayStatus(
                job(stage = JobRunStage.FAILED, finished = now - 60_000), now,
            ),
        )
    }

    @Test fun `estimated next run respects enabled and schedule`() {
        val now = millisAt(2026, 12, 13, 20, 0)
        assertEquals(
            millisAt(2026, 12, 14, 7, 0),
            BackgroundJobLogic.estimatedNextRunMillis(job(), now, zone),
        )
        assertNull(
            BackgroundJobLogic.estimatedNextRunMillis(job(enabled = false), now, zone),
        )
        val intervalJob = job(
            schedule = JobSchedule(JobScheduleKind.INTERVAL, intervalHours = 6),
            stage = JobRunStage.DONE,
            finished = millisAt(2026, 12, 13, 18, 0),
        )
        assertEquals(
            millisAt(2026, 12, 14, 0, 0),
            BackgroundJobLogic.estimatedNextRunMillis(intervalJob, now, zone),
        )
    }

    @Test fun `constraints summary is plain and complete`() {
        assertEquals(
            "only while charging · Wi-Fi only · pauses on low battery",
            JobConstraintsSpec(
                requiresCharging = true,
                requiresUnmeteredNetwork = true,
                batteryNotLow = true,
            ).summary(),
        )
        assertTrue(
            JobConstraintsSpec(batteryNotLow = false).summary().isNotBlank(),
        )
    }

    @Test fun `store json round trips a job with its checkpoint`() {
        val original = job(
            stage = JobRunStage.DONE,
            started = millisAt(2026, 12, 14, 7, 1),
            finished = millisAt(2026, 12, 14, 7, 4),
        ).copy(lastReport = "Report text", runCount = 3)
        val decoded = BackgroundJobStore.decodeJobs(
            BackgroundJobStore.encodeJobs(listOf(original)),
        )
        assertEquals(listOf(original), decoded)
        assertTrue(BackgroundJobStore.decodeJobs("not json").isEmpty())
        assertTrue(BackgroundJobStore.decodeJobs("[]").isEmpty())
    }

    @Test fun `unique work names are per job`() {
        assertEquals("iris_bg_job_abc", BackgroundJobLogic.uniqueWorkName("abc"))
        assertEquals("iris_bg_job_now_abc", BackgroundJobLogic.runNowWorkName("abc"))
    }
}
