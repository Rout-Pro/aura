package com.aura.aura_ui.universal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkspaceGovernanceTest {

    @Test
    fun `workspace keyword search ranks title over body and filters kinds`() {
        val index = UniversalWorkspaceIndex()
        index.upsert(
            WorkspaceItem("p1", WorkspaceItemKind.PROJECT, "Snake game project",
                body = "funny snake animation", updatedAtEpochMs = 10)
        )
        index.upsert(
            WorkspaceItem("d1", WorkspaceItemKind.DOCUMENT, "Meeting notes",
                body = "discussed the snake game budget", updatedAtEpochMs = 20)
        )
        index.upsert(
            WorkspaceItem("t1", WorkspaceItemKind.TASK, "Buy groceries",
                body = "milk and eggs", updatedAtEpochMs = 30)
        )
        val hits = index.search("snake game")
        assertEquals(listOf("p1", "d1"), hits.map { it.item.id })
        assertTrue(hits.first().score > hits.last().score)
        assertEquals(
            listOf("d1"),
            index.search("snake", kinds = setOf(WorkspaceItemKind.DOCUMENT))
                .map { it.item.id },
        )
        assertTrue(index.search("zzz").isEmpty())
        assertEquals(1, index.summaryCounts()[WorkspaceItemKind.PROJECT])
    }

    @Test
    fun `cross references timeline and continuity`() {
        val index = UniversalWorkspaceIndex()
        index.upsert(WorkspaceItem("proj", WorkspaceItemKind.PROJECT, "Aura",
            createdAtEpochMs = 1, updatedAtEpochMs = 1))
        index.upsert(
            WorkspaceItem("doc", WorkspaceItemKind.DOCUMENT, "Spec",
                projectId = "proj", references = listOf("proj"),
                createdAtEpochMs = 2, updatedAtEpochMs = 2)
        )
        assertEquals(listOf("doc"), index.crossReferences("proj").map { it.id })
        assertEquals(2, index.itemsInProject("proj").size)
        assertEquals(2, index.timeline("proj").size)
        assertEquals("doc", index.timeline().first().itemId) // newest first

        index.saveContinuity(
            ContinuityState("proj", lastStageLabel = "CODE",
                nextStep = "GitHub build", lastActiveEpochMs = 99)
        )
        assertEquals("GitHub build", index.continuityFor("proj")!!.nextStep)
        assertEquals(1, index.resumableProjects().size)
    }

    @Test
    fun `governance scope confirmation policy and not-configured`() {
        val governance = Governance(AgentNetwork())

        // In scope, low risk -> allowed.
        assertEquals(
            PermissionDecision.ALLOWED,
            governance.check(PermissionRequest("CODING", "workspace.read", "read file")),
        )
        // Out of scope -> denied; agent cannot self-grant.
        assertEquals(
            PermissionDecision.DENIED_OUT_OF_SCOPE,
            governance.check(PermissionRequest("CODING", "device.control", "tap")),
        )
        assertFalse(
            governance.grantScope("CODING", "device.control",
                userApproved = true, requestedByAgentId = "CODING")
        )
        // User-approved grant by user works for non-consequential.
        assertTrue(governance.grantScope("CODING", "device.read", userApproved = true))
        assertEquals(
            PermissionDecision.ALLOWED,
            governance.check(PermissionRequest("CODING", "device.read", "battery")),
        )
        // Consequential can never become standing scope.
        assertFalse(governance.grantScope("COMMUNICATION", "message.send", userApproved = true))
        // Consequential one-off: needs confirmation, then allowed once.
        assertEquals(
            PermissionDecision.DENIED_OUT_OF_SCOPE,
            governance.check(PermissionRequest("COMMUNICATION", "message.send", "send hi")),
        )
        assertEquals(
            PermissionDecision.ALLOWED,
            governance.check(
                PermissionRequest("COMMUNICATION", "message.send", "send hi",
                    userConfirmedThisAction = true)
            ),
        )
        // Policy refusal + not configured + unknown.
        assertEquals(
            PermissionDecision.DENIED_BY_POLICY,
            governance.check(
                PermissionRequest("MASTER_INTELLIGENCE",
                    "notifications.read_background", "read whatsapp",
                    userConfirmedThisAction = true)
            ),
        )
        assertEquals(
            PermissionDecision.NOT_CONFIGURED,
            governance.check(PermissionRequest("MASTER_INTELLIGENCE", "cloud.sync", "sync")),
        )
        assertEquals(
            PermissionDecision.DENIED_UNKNOWN_PERMISSION,
            governance.check(PermissionRequest("CODING", "made.up", "x")),
        )
        assertTrue(governance.auditHistory().isNotEmpty())
    }

    @Test
    fun `minimum permissions report flags nothing consequential by default`() {
        val governance = Governance(AgentNetwork())
        governance.check(PermissionRequest("CODING", "workspace.read", "read"))
        val report = governance.minimumPermissionsReport()
        assertEquals(18, report.size)
        assertTrue(report.all { it.standingConsequential.isEmpty() })
        val coding = report.first { it.agentId == "CODING" }
        assertTrue("workspace.write" in coding.unusedScope)
        assertFalse("workspace.read" in coding.unusedScope)
    }

    @Test
    fun `improvement proposals need approval and are reversible`() {
        val book = ImprovementProposalBook()
        val proposal = UniversalImprovementProposal(
            id = "imp1", title = "Cache research results",
            kind = ProposalKind.WORKFLOW_CHANGE,
            rationale = "repeated identical searches",
            changeDescription = "cache for 1 hour",
            measurementPlan = "search latency over 20 runs",
            rollbackDescription = "disable cache flag",
            // Even if caller claims APPLIED, book forces PENDING.
            status = UniversalProposalStatus.APPLIED,
        )
        assertTrue(book.submit(proposal))
        assertEquals(
            UniversalProposalStatus.PENDING_APPROVAL, book.proposal("imp1")!!.status,
        )
        assertFalse(book.markApplied("imp1")) // gate: not approved
        assertTrue(book.approve("imp1"))
        assertTrue(book.markApplied("imp1"))
        assertTrue(book.markRolledBack("imp1"))

        val small = ImprovementMeasurement("imp1", "latency ms", 100.0, 50.0,
            sampleSize = 2, higherIsBetter = false)
        assertNull(small.improved) // honest: not enough data
        val enough = small.copy(sampleSize = 20)
        assertEquals(true, enough.improved)
    }

    @Test
    fun `simulation estimates carry assumptions and rank alternatives`() {
        var threw = false
        try {
            Estimate("time", 2.0, "h", assumptions = emptyList())
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)

        val current = TwinSnapshot(
            id = "now", subjectLabel = "project",
            facts = listOf("code written", "not built"),
            dependencies = listOf(
                TwinDependency("GitHub build", "github", satisfiedNow = false)
            ),
        )
        val risky = SimulationAlternative(
            id = "a", label = "ship now", changes = listOf("skip test"),
            risks = listOf(TwinRisk("crash", RiskLevel.HIGH, 0.6)),
        )
        val safe = SimulationAlternative(
            id = "b", label = "build on GitHub first",
            changes = listOf("run CI"),
            projectedOutcomes = listOf(
                Estimate("build time", 10.0, "min",
                    assumptions = listOf("GitHub Actions queue normal"))
            ),
        )
        val sim = Simulation(
            id = "s1", question = "ship kaise karein?",
            current = current, alternatives = listOf(risky, safe),
            history = listOf(
                TwinSnapshot("old", "project", facts = listOf("idea only"),
                    takenAtEpochMs = 1)
            ),
        )
        assertEquals("b", sim.rankedAlternatives().first().id)
        assertTrue(sim.report().contains("ESTIMATE"))
        assertTrue(sim.report().contains("not guarantees"))
        val diff = sim.historicalComparison()
        assertTrue("code written" in diff.addedFacts)
        assertTrue("idea only" in diff.removedFacts)
        assertNotNull(current.unsatisfiedDependencies.firstOrNull())
    }
}
