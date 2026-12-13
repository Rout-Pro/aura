package com.aura.aura_ui.remote

import org.junit.Assert.assertEquals
import org.junit.Test

/** Team D audit: remote-config values are sanitized before the UI opens them. */
class GateSanitizeTest {

    @Test fun `only https update urls survive`() {
        assertEquals(
            "https://example.com/update",
            sanitizeUpdateUrl("https://example.com/update"),
        )
        assertEquals("", sanitizeUpdateUrl("http://example.com/update"))
        assertEquals("", sanitizeUpdateUrl("javascript:alert(1)"))
        assertEquals("", sanitizeUpdateUrl("intent://scan#Intent;scheme=zxing;end"))
        assertEquals("", sanitizeUpdateUrl("https://"))
        assertEquals("", sanitizeUpdateUrl("https://exa mple.com"))
    }

    @Test fun `gate messages capped with fallback`() {
        assertEquals("fallback", sanitizeGateMessage("   ", "fallback"))
        assertEquals(500, sanitizeGateMessage("x".repeat(5_000), "fallback").length)
    }
}
