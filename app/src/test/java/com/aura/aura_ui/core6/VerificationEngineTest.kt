package com.aura.aura_ui.core6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class VerificationEngineTest {

    private fun step(
        id: String,
        state: StepState = StepState.Completed,
        verification: VerificationRequirement = VerificationRequirement.OutputExists,
        specialist: SpecialistId = SpecialistId.Creative,
    ) = PlanStep(
        id = id,
        title = "Step $id",
        instruction = "do $id",
        specialist = specialist,
        verification = verification,
        state = state,
    )

    private fun output(id: String, text: String = "real result") = StepOutput(
        stepId = id,
        specialist = SpecialistId.Creative,
        text = text,
        producedAtEpochMs = 1L,
    )

    @Test
    fun `blank output never verifies as success`() {
        val result = VerificationEngine.verifyStep(step("s1"), output("s1", "   "))
        assertFalse(result.passed)
        assertTrue(result.problems.any { "empty" in it })
    }

    @Test
    fun `completed step without output is unverified`() {
        val result = VerificationEngine.verifyStep(step("s1"), null)
        assertFalse(result.passed)
        assertTrue(result.problems.any { "no output" in it })
    }

    @Test
    fun `failed and skipped steps do not pass`() {
        val failed = VerificationEngine.verifyStep(
            step("s1", StepState.Failed).copy(failureMessage = "provider down"),
            null,
        )
        assertFalse(failed.passed)
        assertTrue(failed.problems.any { "provider down" in it })

        val skipped = VerificationEngine.verifyStep(step("s2", StepState.Skipped), null)
        assertFalse(skipped.passed)
    }

    @Test
    fun `research without sources is unverified`() {
        val research = step(
            "s1",
            verification = VerificationRequirement.SourcesRequired,
            specialist = SpecialistId.Research,
        )
        val noSources = VerificationEngine.verifyStep(research, output("s1"))
        assertFalse(noSources.passed)
        assertTrue(noSources.problems.any { "sources" in it.lowercase() })

        val withSources = VerificationEngine.verifyStep(
            research,
            output("s1").copy(sources = listOf("Example — https://example.com")),
        )
        assertTrue(withSources.passed)
    }

    @Test
    fun `file integrity checks existence size and hash`() {
        val dir = Files.createTempDirectory("core6-verify").toFile()
        try {
            val file = File(dir, "image.jpg")
            file.writeBytes(byteArrayOf(1, 2, 3, 4, 5))
            val hash = VerificationEngine.sha256Hex(file)!!
            val imageStep = step(
                "s1",
                verification = VerificationRequirement.FileIntegrity,
            )
            val ok = VerificationEngine.verifyStep(
                imageStep,
                output("s1").copy(filePath = file.absolutePath, fileSha256 = hash),
            )
            assertTrue(ok.passed)

            // Tampered file: hash no longer matches.
            file.writeBytes(byteArrayOf(9, 9, 9))
            val tampered = VerificationEngine.verifyStep(
                imageStep,
                output("s1").copy(filePath = file.absolutePath, fileSha256 = hash),
            )
            assertFalse(tampered.passed)
            assertTrue(tampered.problems.any { "integrity" in it })

            // Missing file.
            val missing = VerificationEngine.verifyStep(
                imageStep,
                output("s1").copy(filePath = File(dir, "nope.jpg").absolutePath),
            )
            assertFalse(missing.passed)
            assertTrue(missing.problems.any { "missing" in it })
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `output conditions are enforced`() {
        val result = VerificationEngine.verifyStep(
            step("s1"),
            output("s1", "short"),
            conditions = listOf(
                OutputCondition.MinLength(20),
                OutputCondition.ContainsText("hashtags"),
            ),
        )
        assertFalse(result.passed)
        assertEquals(2, result.problems.size)
    }

    @Test
    fun `plan verdict and confidence come from real counts`() {
        val qa = step("qa", specialist = SpecialistId.QA)
            .copy(verification = VerificationRequirement.FinalQaReview)
        val plan = ExecutionPlan(
            id = "p1",
            request = "req",
            steps = listOf(step("s1"), step("s2", StepState.Failed), qa),
            state = PlanState.Failed,
            createdAtEpochMs = 0L,
        )
        val report = VerificationEngine.verifyPlan(
            plan,
            outputs = mapOf("s1" to output("s1")),
            nowEpochMs = 10L,
        )
        assertEquals(VerificationVerdict.PartiallyVerified, report.verdict)
        assertEquals(1.0 / 3.0, report.confidence, 0.001)
        assertEquals(setOf("s1"), report.verifiedStepIds)
        // QA cannot pass while a work step failed.
        assertFalse(report.steps.first { it.stepId == "qa" }.passed)
    }

    @Test
    fun `fully verified plan reports Verified with confidence 1`() {
        val qa = step("qa", specialist = SpecialistId.QA)
            .copy(verification = VerificationRequirement.FinalQaReview)
        val plan = ExecutionPlan(
            id = "p1",
            request = "req",
            steps = listOf(step("s1"), qa),
            state = PlanState.Completed,
            createdAtEpochMs = 0L,
        )
        val report = VerificationEngine.verifyPlan(
            plan,
            outputs = mapOf(
                "s1" to output("s1"),
                "qa" to output("qa", "All steps verified."),
            ),
            nowEpochMs = 10L,
        )
        assertEquals(VerificationVerdict.Verified, report.verdict)
        assertEquals(1.0, report.confidence, 0.001)
    }

    @Test
    fun `nothing verified is Unverified never success`() {
        val plan = ExecutionPlan(
            id = "p1",
            request = "req",
            steps = listOf(step("s1", StepState.Planned)),
            state = PlanState.Planned,
            createdAtEpochMs = 0L,
        )
        val report = VerificationEngine.verifyPlan(plan, emptyMap(), 10L)
        assertEquals(VerificationVerdict.Unverified, report.verdict)
        assertEquals(0.0, report.confidence, 0.001)
    }
}
