package com.aura.aura_ui.universal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalCoreTest {

    private fun module(id: String, vararg caps: Capability) =
        DeclaredModule(id, id, "10.0", caps.toList())

    @Test
    fun `registry rejects duplicate module ids and finds providers`() {
        val registry = ModuleRegistry()
        assertTrue(registry.register(module("a", Capability("research.web", "web"))))
        assertFalse(registry.register(module("a", Capability("other", "x"))))
        assertTrue(registry.register(module("b", Capability("research.web", "web2"))))
        assertEquals(listOf("a", "b"), registry.providersOf("research.web").map { it.moduleId })
        assertEquals(2, registry.healthReport().size)
    }

    @Test
    fun `coverage honestly separates available key not-configured refused missing`() {
        val registry = ModuleRegistry()
        registry.register(
            module(
                "m",
                Capability("ok", "ok"),
                Capability("key", "k", Availability.NEEDS_USER_KEY),
                Capability("cloud", "c", Availability.NOT_CONFIGURED),
                Capability("spy", "s", Availability.REFUSED_BY_POLICY),
            )
        )
        val intent = UniversalIntent(
            "i1", "do everything",
            requiredCapabilities = listOf("ok", "key", "cloud", "spy", "ghost"),
        )
        val coverage = registry.coverageFor(intent)
        assertEquals(listOf("ok"), coverage.available)
        assertEquals(listOf("key"), coverage.needsUserKey)
        assertEquals(listOf("cloud"), coverage.notConfigured)
        assertEquals(listOf("spy"), coverage.refusedByPolicy)
        assertEquals(listOf("ghost"), coverage.missing)
        assertFalse(coverage.fullyRunnable)
        assertTrue(coverage.summary().contains("NOT CONFIGURED"))
    }

    @Test
    fun `plan ready steps respect verified dependencies`() {
        val plan = ExecutionPlan(
            id = "p1",
            intent = UniversalIntent("i", "build app"),
            steps = listOf(
                PlanStep("s1", "spec", "plan.strategic",
                    status = PlanStepStatus.SUCCEEDED, verified = true),
                PlanStep("s2", "code", "code.write", dependsOn = listOf("s1")),
                PlanStep("s3", "test", "test.run", dependsOn = listOf("s2")),
            ),
        )
        assertEquals(listOf("s2"), plan.readySteps().map { it.id })
        assertFalse(plan.isComplete)
        assertTrue(plan.danglingDependencies().isEmpty())
        assertFalse(plan.hasCycle())
    }

    @Test
    fun `unverified success does not complete a plan or unlock dependents`() {
        val plan = ExecutionPlan(
            id = "p2",
            intent = UniversalIntent("i", "x"),
            steps = listOf(
                PlanStep("s1", "a", "c", status = PlanStepStatus.SUCCEEDED, verified = false),
                PlanStep("s2", "b", "c", dependsOn = listOf("s1")),
            ),
        )
        assertTrue(plan.readySteps().isEmpty())
        assertFalse(plan.isComplete)
    }

    @Test
    fun `coordinator rejects cycles and surfaces capability conflicts`() {
        val coordinator = WorkflowCoordinator()
        val cyclic = ExecutionPlan(
            "cyc", UniversalIntent("i", "x"),
            listOf(
                PlanStep("a", "a", "c", dependsOn = listOf("b")),
                PlanStep("b", "b", "c", dependsOn = listOf("a")),
            ),
        )
        assertTrue(cyclic.hasCycle())
        var threw = false
        try {
            coordinator.submit(cyclic)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)

        fun runningPlan(id: String) = ExecutionPlan(
            id, UniversalIntent("i$id", "x"),
            listOf(PlanStep("s", "listen", "voice.listen", status = PlanStepStatus.RUNNING)),
        )
        assertTrue(coordinator.submit(runningPlan("p1")))
        assertTrue(coordinator.submit(runningPlan("p2")))
        assertEquals(listOf("p1", "p2"), coordinator.capabilityConflicts()["voice.listen"])
        assertEquals(2, coordinator.activePlanCount)
    }
}
