package com.aura.aura_ui.telemetry

import org.junit.Assert.assertEquals
import org.junit.Test

/** Team D audit: telemetry labels are whitelisted, counts clamped. */
class AnalyticsBucketsHardeningTest {

    @Test fun `unknown labels degrade to other`() {
        assertEquals("app", AnalyticsBuckets.openSource("app"))
        assertEquals("other", AnalyticsBuckets.openSource("user typed content here"))
        assertEquals("voice", AnalyticsBuckets.taskSource("voice"))
        assertEquals("other", AnalyticsBuckets.taskSource("whatsapp message text"))
        assertEquals("done", AnalyticsBuckets.taskOutcome("done"))
        assertEquals("other", AnalyticsBuckets.taskOutcome("sent to mom"))
    }

    @Test fun `counts and step clamped`() {
        assertEquals(0L, AnalyticsBuckets.clampCount(-5))
        assertEquals(10_000L, AnalyticsBuckets.clampCount(999_999))
        assertEquals(9L, AnalyticsBuckets.clampStep(42))
        assertEquals(0L, AnalyticsBuckets.clampStep(-1))
    }

    @Test fun `provider family shape checked`() {
        assertEquals("gemini", AnalyticsBuckets.providerFamily("gemini", isBuiltin = true))
        assertEquals("unknown", AnalyticsBuckets.providerFamily("https://evil.example", isBuiltin = true))
        assertEquals("custom", AnalyticsBuckets.providerFamily("my-endpoint", isBuiltin = false))
    }
}
