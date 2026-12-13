package com.aura.aura_ui.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The approval gate is the safety property of self-written tools: a draft
 * is data, nothing runs from it, and only a PENDING proposal with steps can
 * become a routine — with exactly the reviewed steps, in order.
 */
class ToolProposalTest {

    private fun compose(goal: String) =
        ToolProposalComposer.compose(goal, id = "p1", nowEpochMs = 1_000L)

    @Test
    fun `composer drafts safe steps in order with permissions and risks`() {
        val proposal = compose("subah 7 baje weather batao aur khabar sunao")
        assertNotNull(proposal)
        proposal!!
        assertEquals(ProposalStatus.PENDING, proposal.proposalStatus)
        assertEquals(2, proposal.steps.size)
        assertTrue(proposal.permissions.isNotEmpty())
        assertTrue(proposal.risks.isNotEmpty())
        assertEquals(7, proposal.hour)
    }

    @Test
    fun `unmappable goal drafts nothing instead of a fake tool`() {
        assertNull(compose("mere liye ek poori film bana do aur duniya ghuma do"))
        assertNull(compose(""))
    }

    @Test
    fun `consequential step is flagged and needs confirmation`() {
        val proposal = compose("WhatsApp kholo aur message bhejo")
        assertNotNull(proposal)
        proposal!!
        assertTrue(proposal.steps.any { it.consequential })
        assertTrue(
            proposal.permissions.any { "confirmation" in it.lowercase() },
        )
        assertTrue(proposal.risks.any { "ask you first" in it })
    }

    @Test
    fun `only pending proposals can be approved, exactly as reviewed`() {
        val proposal = compose("weather batao aur WhatsApp kholo")!!
        assertTrue(ProposalGate.canApprove(proposal))

        val routine = ProposalGate.routineFor(proposal, "r1", 2_000L)
        assertNotNull(routine)
        assertEquals(proposal.steps, routine!!.steps)
        assertEquals(proposal.title, routine.name)

        val approved = proposal.copy(status = ProposalStatus.APPROVED.name)
        assertFalse(ProposalGate.canApprove(approved))
        assertNull(ProposalGate.routineFor(approved, "r2", 3_000L))

        val rejected = proposal.copy(status = ProposalStatus.REJECTED.name)
        assertFalse(ProposalGate.canApprove(rejected))
        assertFalse(ProposalGate.canReject(rejected))
        assertNull(ProposalGate.routineFor(rejected, "r3", 3_000L))
    }

    @Test
    fun `empty proposal can never become a routine`() {
        val empty = ToolProposal(
            id = "p0",
            title = "Empty",
            goal = "kuch bhi",
            steps = emptyList(),
            permissions = emptyList(),
            risks = listOf("none"),
        )
        assertFalse(ProposalGate.canApprove(empty))
        assertNull(ProposalGate.routineFor(empty, "r0", 0L))
    }

    @Test
    fun `routine steps keep execution order from the goal`() {
        val proposal = compose("volume badhao, WhatsApp kholo, khabar sunao")!!
        val texts = proposal.steps.map { it.text.lowercase() }
        assertTrue(texts[0].contains("volume"))
        assertTrue(texts[1].contains("whatsapp"))
        assertTrue(texts[2].contains("khabar"))
    }
}
