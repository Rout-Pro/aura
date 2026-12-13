package com.aura.aura_ui.utils

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Team D audit: keys/tokens/OTPs must never reach logcat. */
class LogRedactorTest {

    @Test fun `secret assignments are redacted`() {
        val out = LogRedactor.redact("api_key=sk-abc123456789 token: xyz987 password=hunter2 otp=482910")
        assertFalse(out.contains("sk-abc123456789"))
        assertFalse(out.contains("xyz987"))
        assertFalse(out.contains("hunter2"))
        assertFalse(out.contains("482910"))
    }

    @Test fun `bearer and telegram tokens are redacted`() {
        val out = LogRedactor.redact(
            "Authorization: Bearer abcDEF123456 https://api.telegram.org/bot123456789:AAEabcdefghijklmnopqrstuvwxyz012/sendMessage",
        )
        assertFalse(out.contains("abcDEF123456"))
        assertFalse(out.contains("AAEabcdefghijklmnopqrstuvwxyz012"))
    }

    @Test fun `url query secrets are redacted but host survives`() {
        val out = LogRedactor.redact("GET https://example.com/v1?api_key=SECRETVALUE&model=x")
        assertFalse(out.contains("SECRETVALUE"))
        assertTrue(out.contains("example.com"))
    }

    @Test fun `normal message unchanged and long message truncated`() {
        assertTrue(LogRedactor.redact("wake word detected") == "wake word detected")
        assertTrue(LogRedactor.redact("a".repeat(5_000)).length <= 2_100)
    }

    @Test fun `secret context keys detected`() {
        assertTrue(LogRedactor.isSecretKey("apiKey"))
        assertTrue(LogRedactor.isSecretKey("bot_token"))
        assertFalse(LogRedactor.isSecretKey("model"))
    }
}
