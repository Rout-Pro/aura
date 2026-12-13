package com.aura.aura_ui.marketplace

import org.junit.Assert.assertEquals
import org.junit.Test

/** v15 slice D: integration status follows the real credential store. */
class IntegrationEffectiveStatusTest {

    private fun state(status: IntegrationStatus) =
        IntegrationState(integrationId = "tavily", status = status)

    @Test fun `empty store is not configured whatever was saved`() {
        assertEquals(
            IntegrationStatus.NotConfigured,
            IntegrationHub.effectiveStatus(state(IntegrationStatus.Untested), false),
        )
        assertEquals(
            IntegrationStatus.NotConfigured,
            IntegrationHub.effectiveStatus(state(IntegrationStatus.Configured), false),
        )
    }

    @Test fun `key in store but never marked is untested not working`() {
        assertEquals(
            IntegrationStatus.Untested,
            IntegrationHub.effectiveStatus(state(IntegrationStatus.NotConfigured), true),
        )
    }

    @Test fun `disconnected stays disconnected and unknown store trusts saved`() {
        assertEquals(
            IntegrationStatus.Disconnected,
            IntegrationHub.effectiveStatus(state(IntegrationStatus.Disconnected), true),
        )
        assertEquals(
            IntegrationStatus.Untested,
            IntegrationHub.effectiveStatus(state(IntegrationStatus.Untested), null),
        )
    }
}
