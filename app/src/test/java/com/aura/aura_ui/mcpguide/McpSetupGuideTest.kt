package com.aura.aura_ui.mcpguide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** MCP setup diagnosis: one honest next step, ticks only for real progress. */
class McpSetupGuideTest {

    @Test
    fun `stopped without LAN asks for Wi-Fi first`() {
        val d = McpSetupGuide.diagnose(
            McpSetupGuide.HealthKind.STOPPED,
            hasLanAddress = false, pinPresent = false, connectedClients = 0,
        )
        assertEquals(McpSetupGuide.Severity.ACTION_NEEDED, d.severity)
        assertTrue(d.headline.contains("Wi-Fi"))
        assertTrue(d.checklist.none { it.done })
    }

    @Test
    fun `stopped with LAN asks to start the server`() {
        val d = McpSetupGuide.diagnose(
            McpSetupGuide.HealthKind.STOPPED,
            hasLanAddress = true, pinPresent = false, connectedClients = 0,
        )
        assertTrue(d.nextStep.contains("Start server"))
        assertTrue(d.checklist[1].done)
        assertFalse(d.checklist[0].done)
    }

    @Test
    fun `listening without LAN is a problem, not ready`() {
        val d = McpSetupGuide.diagnose(
            McpSetupGuide.HealthKind.LISTENING,
            hasLanAddress = false, pinPresent = true, connectedClients = 0,
        )
        assertEquals(McpSetupGuide.Severity.PROBLEM, d.severity)
    }

    @Test
    fun `listening without PIN asks for a new code`() {
        val d = McpSetupGuide.diagnose(
            McpSetupGuide.HealthKind.LISTENING,
            hasLanAddress = true, pinPresent = false, connectedClients = 0,
        )
        assertTrue(d.nextStep.contains("New Code"))
        assertFalse(d.checklist[2].done)
    }

    @Test
    fun `ready to pair warns never to share the code`() {
        val d = McpSetupGuide.diagnose(
            McpSetupGuide.HealthKind.LISTENING,
            hasLanAddress = true, pinPresent = true, connectedClients = 0,
        )
        assertEquals(McpSetupGuide.Severity.OK, d.severity)
        assertTrue(d.nextStep.contains("Never share"))
        assertFalse(d.checklist[3].done)
    }

    @Test
    fun `connected shows all ticks and the count`() {
        val d = McpSetupGuide.diagnose(
            McpSetupGuide.HealthKind.LISTENING,
            hasLanAddress = true, pinPresent = true, connectedClients = 2,
        )
        assertTrue(d.checklist.all { it.done })
        assertTrue(d.nextStep.contains("2 computer"))
    }

    @Test
    fun `crash advice matches the cause`() {
        assertTrue(McpSetupGuide.crashAdvice("Couldn't open the local network port")
            .contains("Restart"))
        assertTrue(McpSetupGuide.crashAdvice("permission denied").contains("Permissions"))
        assertTrue(McpSetupGuide.crashAdvice(null).contains("Activity Log"))
        val d = McpSetupGuide.diagnose(
            McpSetupGuide.HealthKind.CRASHED,
            hasLanAddress = true, pinPresent = false, connectedClients = 0,
            crashReason = "port bind failed",
        )
        assertEquals(McpSetupGuide.Severity.PROBLEM, d.severity)
    }
}
