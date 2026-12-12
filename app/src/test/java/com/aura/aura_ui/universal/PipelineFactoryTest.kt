package com.aura.aura_ui.universal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipelineFactoryTest {

    @Test
    fun `big request pipeline runs stages in order and asks questions`() {
        var pipeline = UniversalTaskPipeline.forBigRequest(
            "t1", "Create a complete Android application from my idea",
        )
        assertEquals(TaskStage.REQUIREMENTS, pipeline.currentStage())
        // Cannot begin a later stage first.
        assertNull(pipeline.beginStage(TaskStage.ARCHITECTURE))

        pipeline = pipeline.startOrResume()!!
        pipeline = pipeline.beginStage(TaskStage.REQUIREMENTS)!!
        pipeline = pipeline.completeStage(TaskStage.REQUIREMENTS, verified = true)!!
        pipeline = pipeline.askQuestions(listOf("App name?", "Offline ya online?"))!!
        assertEquals(PipelineStatus.WAITING_USER, pipeline.status)
        assertEquals(2, pipeline.openQuestions.size)
        pipeline = pipeline.answerQuestions()!!
        assertEquals(PipelineStatus.RUNNING, pipeline.status)
        assertTrue(pipeline.history.isNotEmpty())
    }

    @Test
    fun `build and test are honestly blocked on phone, never faked`() {
        var pipeline = UniversalTaskPipeline.forBigRequest("t2", "build app")
        pipeline = pipeline.startOrResume()!!
        // Skip everything before BUILD (user decision, recorded).
        for (stage in TaskStage.entries.takeWhile { it != TaskStage.BUILD }) {
            pipeline = pipeline.skipStage(stage, "test setup")!!
        }
        assertEquals(TaskStage.BUILD, pipeline.currentStage())
        pipeline = pipeline.beginStage(TaskStage.BUILD)!!
        val build = pipeline.stageState(TaskStage.BUILD)!!
        assertEquals(StageStatus.BLOCKED_NOT_CONFIGURED, build.status)
        assertTrue(build.honestLabel().contains("computer/GitHub"))
        assertFalse(build.countsAsComplete)
        assertTrue(pipeline.statusReport().contains("NOT CONFIGURED"))
    }

    @Test
    fun `pause resume cancel retry state machine`() {
        var pipeline = UniversalTaskPipeline.forBigRequest("t3", "x")
        assertNull(pipeline.pause()) // not running yet
        pipeline = pipeline.startOrResume()!!
        pipeline = pipeline.beginStage(TaskStage.REQUIREMENTS)!!
        pipeline = pipeline.pause()!!
        assertEquals(PipelineStatus.PAUSED, pipeline.status)
        assertEquals(
            StageStatus.PAUSED,
            pipeline.stageState(TaskStage.REQUIREMENTS)!!.status,
        )
        pipeline = pipeline.startOrResume()!!
        // Paused stage must be re-begun via retry path after failure only;
        // here simulate failure recovery on a fresh pipeline instead.
        var p2 = UniversalTaskPipeline.forBigRequest("t4", "y").startOrResume()!!
        p2 = p2.beginStage(TaskStage.REQUIREMENTS)!!
        p2 = p2.failStage(TaskStage.REQUIREMENTS, "boom")!!
        assertEquals(PipelineStatus.FAILED, p2.status)
        p2 = p2.retryStage(TaskStage.REQUIREMENTS)!!
        assertEquals(StageStatus.PENDING, p2.stageState(TaskStage.REQUIREMENTS)!!.status)
        p2 = p2.startOrResume()!!
        p2 = p2.cancel()!!
        assertEquals(PipelineStatus.CANCELLED, p2.status)
        assertNull(p2.startOrResume()) // terminal
    }

    @Test
    fun `software factory android build needs external result`() {
        var project = SoftwareFactoryProject(
            id = "f1", name = "MyApp", type = FactoryProjectType.ANDROID_APP,
            idea = "notes app",
        )
        project = project.advanceStage(FactoryStage.BUILD, verified = true)
        assertEquals(
            FactoryStageStatus.NOT_CONFIGURED_ON_PHONE,
            project.stageState(FactoryStage.BUILD)!!.status,
        )
        assertTrue(project.statusReport().contains("computer/GitHub"))

        // With a real external result it may be marked verified.
        project = project.advanceStage(
            FactoryStage.BUILD, verified = true,
            externalResult = "GitHub Actions run 123 success",
        )
        assertEquals(
            FactoryStageStatus.DONE_VERIFIED,
            project.stageState(FactoryStage.BUILD)!!.status,
        )
    }

    @Test
    fun `factory files versions rollback and export`() {
        var project = SoftwareFactoryProject(
            "f2", "Site", FactoryProjectType.HTML_PAGE, "landing page",
        )
        project = project.addFile(FactoryFile("index.html", "html", 1200))
        project = project.saveVersion("v1", "first")
        project = project.addFile(FactoryFile("style.css", "css", 300))
        project = project.saveVersion("v2", "styled")
        assertEquals("v2", project.currentVersionLabel)

        val rolled = project.rollbackTo("v1")
        assertNotNull(rolled)
        assertEquals("v1", rolled!!.currentVersionLabel)
        assertEquals(2, rolled.versions.size) // newer version kept
        assertNull(project.rollbackTo("v99"))

        project = project.recordExport(
            ExportRecord(ExportFormat.ZIP_SOURCE, "Downloads", note = "source only")
        )
        assertEquals(1, project.exports.size)
        // HTML build is on-device; Android-style block does not apply.
        project = project.advanceStage(FactoryStage.BUILD, verified = true)
        assertEquals(
            FactoryStageStatus.DONE_VERIFIED,
            project.stageState(FactoryStage.BUILD)!!.status,
        )
    }
}
