package com.aura.aura_ui.core6

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpecialistRegistryTest {

    @Test
    fun `registry has exactly the 12 v9 specialists`() {
        assertEquals(12, SpecialistRegistry.specialists.size)
        assertEquals(
            SpecialistId.entries.toSet(),
            SpecialistRegistry.specialists.map { it.id }.toSet(),
        )
    }

    @Test
    fun `every specialist declares responsibility tools scope and contract`() {
        for (specialist in SpecialistRegistry.specialists) {
            assertTrue(specialist.responsibility.isNotBlank())
            assertTrue(specialist.tools.isNotEmpty())
            assertTrue(specialist.dataScopes.isNotEmpty())
            assertTrue(specialist.inputDescription.isNotBlank())
            assertTrue(specialist.outputDescription.isNotBlank())
        }
    }

    @Test
    fun `specialists map onto existing ecosystem roles`() {
        // Names must match ecosystem/AgentNetwork.RoleId entries exactly;
        // Core6Android resolves them with valueOf at runtime.
        val knownRoles = setOf(
            "ORCHESTRATOR", "RESEARCH", "AUTOMATION", "CREATIVE", "CODING",
            "MEMORY", "KNOWLEDGE", "WORKFLOW", "VERIFICATION", "MODEL_ROUTING",
        )
        for (specialist in SpecialistRegistry.specialists) {
            val role = specialist.ecosystemRoleName
            assertTrue(
                "${specialist.id} maps to unknown role $role",
                role == null || role in knownRoles,
            )
        }
        assertEquals(
            "KNOWLEDGE",
            SpecialistRegistry.specialist(SpecialistId.Document).ecosystemRoleName,
        )
        assertEquals(
            "VERIFICATION",
            SpecialistRegistry.specialist(SpecialistId.QA).ecosystemRoleName,
        )
        assertEquals(
            "WORKFLOW",
            SpecialistRegistry.specialist(SpecialistId.ProjectManagement)
                .ecosystemRoleName,
        )
    }

    @Test
    fun `only automation and communication may act consequentially`() {
        val consequential = SpecialistRegistry.specialists
            .filter { it.mayActConsequentially }
            .map { it.id }
            .toSet()
        assertEquals(
            setOf(SpecialistId.Automation, SpecialistId.Communication),
            consequential,
        )
    }

    @Test
    fun `status comes from real configuration and working state`() {
        // Research without a search key is NOT CONFIGURED, not Ready.
        assertEquals(
            SpecialistStatus.NotConfigured,
            SpecialistRegistry.statusOf(SpecialistId.Research, emptySet()),
        )
        assertEquals(
            SpecialistStatus.Ready,
            SpecialistRegistry.statusOf(
                SpecialistId.Research,
                setOf(ModelRequirement.WebSearch),
            ),
        )
        // On-device specialists are ready without any key.
        assertEquals(
            SpecialistStatus.Ready,
            SpecialistRegistry.statusOf(SpecialistId.Memory, emptySet()),
        )
        // Working wins over everything while actually executing.
        assertEquals(
            SpecialistStatus.Working,
            SpecialistRegistry.statusOf(
                SpecialistId.Research,
                emptySet(),
                working = setOf(SpecialistId.Research),
            ),
        )
    }

    @Test
    fun `delegation refuses consequential work for read-only specialists`() {
        val step = PlanStep(
            id = "s1",
            title = "Send it",
            instruction = "message bhej do",
            specialist = SpecialistId.Research,
            permissionNeed = PermissionNeed.UserConfirmation,
        )
        val check = DelegationPolicy.check(DelegationRequest("p1", step))
        assertTrue(check is DelegationCheck.Refused)
    }

    @Test
    fun `delegation refuses context outside declared dependencies`() {
        val step = PlanStep(
            id = "s2",
            title = "Caption",
            instruction = "caption likho",
            specialist = SpecialistId.Creative,
            dependsOn = listOf("s1"),
        )
        val leaked = StepOutput(
            stepId = "someone-elses-step",
            specialist = SpecialistId.Memory,
            text = "private note",
        )
        val check = DelegationPolicy.check(
            DelegationRequest("p1", step, contextOutputs = listOf(leaked)),
        )
        assertTrue(check is DelegationCheck.Refused)

        val allowed = DelegationPolicy.check(
            DelegationRequest(
                "p1",
                step,
                contextOutputs = listOf(leaked.copy(stepId = "s1")),
            ),
        )
        assertEquals(DelegationCheck.Allowed, allowed)
    }

    @Test
    fun `delegation refuses blocked steps with their reason`() {
        val step = PlanStep(
            id = "s1",
            title = "Research",
            instruction = "research karo",
            specialist = SpecialistId.Research,
            blockedReason = "NOT CONFIGURED — Tavily key needed",
        )
        val check = DelegationPolicy.check(DelegationRequest("p1", step))
        assertTrue(check is DelegationCheck.Refused)
        assertTrue(
            (check as DelegationCheck.Refused).reason.contains("NOT CONFIGURED"),
        )
    }
}

class PlanStateMachineTest {

    @Test
    fun `legal plan transitions`() {
        assertTrue(PlanStateMachine.canTransition(PlanState.Planned, PlanState.Running))
        assertTrue(
            PlanStateMachine.canTransition(
                PlanState.Running,
                PlanState.WaitingPermission,
            ),
        )
        assertTrue(
            PlanStateMachine.canTransition(
                PlanState.WaitingPermission,
                PlanState.Running,
            ),
        )
        assertTrue(PlanStateMachine.canTransition(PlanState.Running, PlanState.Completed))
        assertTrue(PlanStateMachine.canTransition(PlanState.Failed, PlanState.Planned))
    }

    @Test
    fun `illegal plan transitions are rejected`() {
        // A failed/cancelled plan can never jump straight to Completed.
        assertEquals(
            null,
            PlanStateMachine.transition(PlanState.Failed, PlanState.Completed),
        )
        assertEquals(
            null,
            PlanStateMachine.transition(PlanState.Cancelled, PlanState.Running),
        )
        assertEquals(
            null,
            PlanStateMachine.transition(PlanState.Completed, PlanState.Running),
        )
        assertEquals(
            null,
            PlanStateMachine.transition(PlanState.Planned, PlanState.Completed),
        )
    }

    @Test
    fun `step transitions require retry through Planned`() {
        assertEquals(
            null,
            PlanStateMachine.transition(StepState.Failed, StepState.Completed),
        )
        assertTrue(PlanStateMachine.canTransition(StepState.Failed, StepState.Planned))
        assertTrue(PlanStateMachine.canTransition(StepState.Planned, StepState.Running))
        assertEquals(
            null,
            PlanStateMachine.transition(StepState.Completed, StepState.Running),
        )
    }

    @Test
    fun `interrupted plans recover as failed with completed steps kept`() {
        val done = PlanStep(
            "s1", "Research", "research", SpecialistId.Research,
            state = StepState.Completed,
        )
        val running = PlanStep(
            "s2", "Caption", "caption", SpecialistId.Creative,
            state = StepState.Running,
        )
        val plan = ExecutionPlan(
            id = "p1",
            request = "req",
            steps = listOf(done, running),
            state = PlanState.Running,
            createdAtEpochMs = 0L,
        )
        val recovered = PlanRecovery.recoverInterrupted(listOf(plan), 5_000L).single()
        assertEquals(PlanState.Failed, recovered.state)
        assertTrue(recovered.interruptedNote.contains("Interrupted"))
        assertEquals(StepState.Completed, recovered.steps[0].state)
        assertEquals(StepState.Failed, recovered.steps[1].state)
        assertTrue(recovered.steps[1].failureMessage.contains("unknown"))
    }
}
