package com.aura.aura_ui.guardian

import org.junit.Assert.assertTrue
import org.junit.Test

/** Voice Guardian decision rules: guard off = old behaviour, always. */
class GuardPolicyTest {

    @Test
    fun guardOffAllowsEverything() {
        for (action in GuardAction.entries) {
            val decision = GuardPolicy.decide(
                action, guardEnabled = false, enrolled = true, sessionVerified = false,
            )
            assertTrue("$action", decision is GuardDecision.Allow)
        }
    }

    @Test
    fun notEnrolledAllowsEverything() {
        val decision = GuardPolicy.decide(
            GuardAction.SEND_MESSAGE,
            guardEnabled = true, enrolled = false, sessionVerified = false,
        )
        assertTrue(decision is GuardDecision.Allow)
    }

    @Test
    fun everydayActionsNeverGated() {
        val decision = GuardPolicy.decide(
            GuardAction.EVERYDAY,
            guardEnabled = true, enrolled = true, sessionVerified = false,
        )
        assertTrue(decision is GuardDecision.Allow)
    }

    @Test
    fun consequentialWithoutVerificationIsDeniedWithReason() {
        for (action in GuardAction.entries.filter { it.consequential }) {
            val decision = GuardPolicy.decide(
                action, guardEnabled = true, enrolled = true, sessionVerified = false,
            )
            assertTrue("$action", decision is GuardDecision.Deny)
            assertTrue(
                (decision as GuardDecision.Deny).spokenReason.contains("Voice Guardian"),
            )
        }
    }

    @Test
    fun verifiedSessionAllowsConsequential() {
        val decision = GuardPolicy.decide(
            GuardAction.PLACE_CALL,
            guardEnabled = true, enrolled = true, sessionVerified = true,
        )
        assertTrue(decision is GuardDecision.Allow)
    }

    @Test
    fun verdictDecisions() {
        assertTrue(
            GuardPolicy.decideFromVerdict(
                GuardAction.SEND_MESSAGE, true, true, VoiceVerdict.OWNER,
            ) is GuardDecision.Allow,
        )
        assertTrue(
            GuardPolicy.decideFromVerdict(
                GuardAction.SEND_MESSAGE, true, true, VoiceVerdict.UNCERTAIN,
            ) is GuardDecision.RequireRepeat,
        )
        assertTrue(
            GuardPolicy.decideFromVerdict(
                GuardAction.SEND_MESSAGE, true, true, VoiceVerdict.NOT_OWNER,
            ) is GuardDecision.Deny,
        )
        // No verdict (sample unusable) never counts as the owner.
        assertTrue(
            GuardPolicy.decideFromVerdict(
                GuardAction.SEND_MESSAGE, true, true, null,
            ) is GuardDecision.Deny,
        )
    }
}
