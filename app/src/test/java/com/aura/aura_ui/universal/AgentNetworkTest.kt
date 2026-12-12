package com.aura.aura_ui.universal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentNetworkTest {

    @Test
    fun `network ships exactly the 18 named agents`() {
        val network = AgentNetwork()
        assertEquals(18, network.allAgents().size)
        assertEquals(
            UniversalAgentId.entries.map { it.name }.toSet(),
            network.allAgents().map { it.id }.toSet(),
        )
        for (agent in network.allAgents()) {
            assertTrue(agent.responsibility.isNotBlank())
            assertTrue(agent.capabilities.isNotEmpty())
        }
    }

    @Test
    fun `no agent holds a consequential permission in standing scope`() {
        val consequential = PermissionRegistry.consequentialIds()
        for (agent in AgentNetwork().allAgents()) {
            assertTrue(
                "${agent.id} must not hold consequential scope",
                agent.permissionScope.intersect(consequential).isEmpty(),
            )
        }
    }

    @Test
    fun `dynamic selection picks capability owner and ranks by keywords`() {
        val network = AgentNetwork()
        val picked = network.selectFor("code.write", "fix this kotlin bug")
        assertEquals(UniversalAgentId.CODING.name, picked.first().id)

        val research = network.selectFor("research.web", "research and compare phones")
        assertEquals(UniversalAgentId.RESEARCH.name, research.first().id)
    }

    @Test
    fun `selection never silently returns not-configured agents`() {
        val network = AgentNetwork()
        assertTrue(
            network.register(
                UniversalAgent(
                    id = "VIDEO_GEN", displayName = "Video Gen",
                    responsibility = "video",
                    capabilities = listOf("creative.video"),
                    availability = Availability.NOT_CONFIGURED,
                )
            )
        )
        assertTrue(network.selectFor("creative.video", "make a video").isEmpty())
        assertEquals(
            listOf("VIDEO_GEN"),
            network.unavailableMatches("creative.video").map { it.id },
        )
        // Extensible registry still refuses to replace an existing agent.
        assertFalse(
            network.register(
                UniversalAgent("VIDEO_GEN", "x", "x", listOf("creative.video"))
            )
        )
    }

    @Test
    fun `delegation cannot widen permission scope`() {
        val network = AgentNetwork()
        // Master (memory.read, workspace.read) -> Coding (workspace.*).
        val ok = network.delegate(
            Delegation(
                id = "d1",
                fromAgentId = UniversalAgentId.MASTER_INTELLIGENCE.name,
                toAgentId = UniversalAgentId.CODING.name,
                taskSummary = "write file",
                capabilityId = "code.write",
                grantedPermissions = setOf("workspace.read"),
            )
        )
        assertTrue(ok.isEmpty())
        assertEquals(1, network.delegations().size)

        // Granting message.send: in neither scope -> overreach conflict.
        val bad = network.delegate(
            Delegation(
                id = "d2",
                fromAgentId = UniversalAgentId.MASTER_INTELLIGENCE.name,
                toAgentId = UniversalAgentId.COMMUNICATION.name,
                taskSummary = "send it",
                capabilityId = "communication.draft",
                grantedPermissions = setOf("message.send"),
            )
        )
        assertTrue(bad.any { it.kind == AgentConflict.Kind.PERMISSION_OVERREACH })
        assertEquals(1, network.delegations().size)
    }

    @Test
    fun `self delegation and unknown capability are conflicts`() {
        val network = AgentNetwork()
        val self = network.delegate(
            Delegation("d", "CODING", "CODING", "x", "code.write")
        )
        assertTrue(self.any { it.kind == AgentConflict.Kind.DELEGATION_CYCLE })

        val wrongCap = network.delegate(
            Delegation("d2", "MASTER_INTELLIGENCE", "CODING", "x", "research.web")
        )
        assertTrue(wrongCap.isNotEmpty())
    }

    @Test
    fun `performance counts only verified success as success`() {
        val network = AgentNetwork()
        network.recordOutcome("CODING", verifiedSuccess = true, failed = false, durationMs = 100)
        network.recordOutcome("CODING", verifiedSuccess = false, failed = true, durationMs = 300)
        network.recordOutcome("CODING", verifiedSuccess = false, failed = false, durationMs = 200)
        val perf = network.performanceOf("CODING")
        assertEquals(1, perf.tasksCompletedVerified)
        assertEquals(1, perf.tasksFailed)
        assertEquals(1, perf.tasksUnverified)
        assertEquals(0.5, perf.successRate, 0.001)
        assertEquals(200L, perf.averageDurationMs)
    }
}
