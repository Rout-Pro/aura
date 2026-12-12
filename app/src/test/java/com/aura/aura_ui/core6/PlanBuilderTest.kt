package com.aura.aura_ui.core6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanBuilderTest {

    private val allConfigured = ProviderAvailability(
        configured = setOf(
            ModelRequirement.AiText,
            ModelRequirement.WebSearch,
            ModelRequirement.ImageGeneration,
            ModelRequirement.OnDevice,
        ),
        labels = mapOf(
            ModelRequirement.AiText to "Gemini · test-model",
            ModelRequirement.WebSearch to "Tavily web search",
        ),
    )

    private var idCounter = 0
    private fun ids(): () -> String = { "step-${++idCounter}" }

    @Test
    fun `complex hinglish request becomes ordered steps with dependencies and QA gate`() {
        idCounter = 0
        val plan = PlanBuilder.build(
            "Research karo latest phones phir caption likho phir WhatsApp par bhej do",
            nowEpochMs = 1_000L,
            providers = allConfigured,
            newId = ids(),
        )
        assertEquals(PlanState.Planned, plan.state)
        assertEquals(4, plan.steps.size) // 3 work steps + QA
        assertEquals(SpecialistId.Research, plan.steps[0].specialist)
        assertEquals(SpecialistId.Creative, plan.steps[1].specialist)
        assertEquals(SpecialistId.Communication, plan.steps[2].specialist)
        assertEquals(SpecialistId.QA, plan.steps[3].specialist)
        // Sequential dependencies in the order the user stated.
        assertTrue(plan.steps[0].dependsOn.isEmpty())
        assertEquals(listOf(plan.steps[0].id), plan.steps[1].dependsOn)
        assertEquals(listOf(plan.steps[1].id), plan.steps[2].dependsOn)
        // QA depends on every work step.
        assertEquals(
            plan.steps.take(3).map { it.id }.toSet(),
            plan.steps[3].dependsOn.toSet(),
        )
        // Sending is consequential; research/caption are not.
        assertEquals(PermissionNeed.None, plan.steps[0].permissionNeed)
        assertEquals(PermissionNeed.UserConfirmation, plan.steps[2].permissionNeed)
        // Real provider labels assigned from availability.
        assertEquals("Tavily web search", plan.steps[0].assignedProvider)
        assertEquals("Gemini · test-model", plan.steps[1].assignedProvider)
        assertTrue(PlanBuilder.validate(plan).isRunnable)
    }

    @Test
    fun `drafting a message needs no confirmation but sending does`() {
        val draft = PlanBuilder.build("message likho dost ko", 0L, allConfigured)
        assertEquals(SpecialistId.Communication, draft.steps[0].specialist)
        assertEquals(PermissionNeed.None, draft.steps[0].permissionNeed)

        val send = PlanBuilder.build("message bhej do dost ko", 0L, allConfigured)
        assertEquals(PermissionNeed.UserConfirmation, send.steps[0].permissionNeed)
    }

    @Test
    fun `open whatsapp is automation not communication`() {
        val plan = PlanBuilder.build("open WhatsApp", 0L, allConfigured)
        assertEquals(SpecialistId.Automation, plan.steps[0].specialist)
    }

    @Test
    fun `unconfigured providers mark steps NOT CONFIGURED in the plan`() {
        val plan = PlanBuilder.build(
            "Research karo phones phir kotlin code mein bug fix karo",
            nowEpochMs = 0L,
            providers = ProviderAvailability(), // nothing configured
        )
        val research = plan.steps[0]
        val coding = plan.steps[1]
        assertTrue(research.isBlocked)
        assertTrue(research.blockedReason.contains("NOT CONFIGURED"))
        assertTrue(research.blockedReason.contains("Tavily"))
        assertTrue(coding.isBlocked)
        assertTrue(coding.blockedReason.contains("NOT CONFIGURED"))
        // Blocked steps are warnings (plan may run partially), not problems.
        val validation = PlanBuilder.validate(plan)
        assertTrue(validation.isRunnable)
        assertEquals(2, validation.warnings.size)
    }

    @Test
    fun `video generation is honestly unavailable, image is not blocked`() {
        val video = PlanBuilder.build("video banao mere liye", 0L, allConfigured)
        assertEquals(ModelRequirement.Unavailable, video.steps[0].modelRequirement)
        assertTrue(video.steps[0].isBlocked)

        val image = PlanBuilder.build("image banao poster ki", 0L, ProviderAvailability())
        assertEquals(SpecialistId.Creative, image.steps[0].specialist)
        assertEquals(ModelRequirement.ImageGeneration, image.steps[0].modelRequirement)
        assertFalse(image.steps[0].isBlocked)
        assertEquals(
            VerificationRequirement.FileIntegrity,
            image.steps[0].verification,
        )
    }

    @Test
    fun `parallel clause does not wait for the previous step`() {
        val plan = PlanBuilder.build(
            "Research karo phones phir caption likho phir saath mein image banao",
            nowEpochMs = 0L,
            providers = allConfigured,
        )
        val research = plan.steps[0]
        val caption = plan.steps[1]
        val image = plan.steps[2]
        assertEquals(listOf(research.id), caption.dependsOn)
        // Parallel with caption: depends on research only, not on caption.
        assertEquals(listOf(research.id), image.dependsOn)
    }

    @Test
    fun `numbered list splits into clauses`() {
        val clauses = PlanBuilder.splitClauses(
            "1. research karo phones 2. caption likho 3. torch on karo",
        )
        assertEquals(3, clauses.size)
    }

    @Test
    fun `blank request produces no steps and fails validation`() {
        val plan = PlanBuilder.build("   ", 0L, allConfigured)
        assertTrue(plan.steps.isEmpty())
        assertNull(plan.progressFraction)
        assertFalse(PlanBuilder.validate(plan).isRunnable)
    }

    @Test
    fun `dependency cycle is detected and topological order is null`() {
        val a = PlanStep("a", "A", "do a", SpecialistId.Research, dependsOn = listOf("b"))
        val b = PlanStep("b", "B", "do b", SpecialistId.Creative, dependsOn = listOf("a"))
        val plan = ExecutionPlan("p", "req", listOf(a, b), createdAtEpochMs = 0L)
        assertNull(PlanBuilder.topologicalOrder(plan))
        assertTrue(
            PlanBuilder.validate(plan).problems.any { "cycle" in it },
        )
    }

    @Test
    fun `unknown dependency and duplicate ids are problems`() {
        val a = PlanStep("a", "A", "do a", SpecialistId.Research, dependsOn = listOf("ghost"))
        val dup = PlanStep("a", "A2", "do a2", SpecialistId.Creative)
        val plan = ExecutionPlan("p", "req", listOf(a, dup), createdAtEpochMs = 0L)
        val problems = PlanBuilder.validate(plan).problems
        assertTrue(problems.any { "unknown" in it })
        assertTrue(problems.any { "Duplicate" in it })
    }

    @Test
    fun `topological order puts dependencies first`() {
        val plan = PlanBuilder.build(
            "Research karo phones phir caption likho",
            0L,
            allConfigured,
        )
        val order = PlanBuilder.topologicalOrder(plan)
        assertNotNull(order)
        assertEquals(plan.steps.map { it.id }, order!!.map { it.id })
    }

    @Test
    fun `dedupe key is stable for same request and differs for others`() {
        assertEquals(
            PlanBuilder.dedupeKey("Caption likho!"),
            PlanBuilder.dedupeKey("caption likho"),
        )
        assertFalse(
            PlanBuilder.dedupeKey("caption likho") ==
                PlanBuilder.dedupeKey("research karo"),
        )
    }

    @Test
    fun `ready steps respect completed dependencies`() {
        val plan = PlanBuilder.build(
            "Research karo phones phir caption likho",
            0L,
            allConfigured,
        )
        assertEquals(listOf(plan.steps[0].id), PlanBuilder.readySteps(plan).map { it.id })
        val afterFirst = plan.withStep(
            plan.steps[0].copy(state = StepState.Completed),
        )
        assertEquals(
            listOf(plan.steps[1].id),
            PlanBuilder.readySteps(afterFirst).map { it.id },
        )
    }
}
