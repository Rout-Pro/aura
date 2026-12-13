package com.aura.aura_ui.sms

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Team D audit: owner whitelist must not be spoofable by last-10-digits. */
class SmsNumbersTest {

    private val owner = "9876543210"

    @Test fun `indian forms of the same number match`() {
        assertTrue(SmsNumbers.same("+919876543210", owner))
        assertTrue(SmsNumbers.same("919876543210", owner))
        assertTrue(SmsNumbers.same("09876543210", owner))
        assertTrue(SmsNumbers.same("00919876543210", owner))
        assertTrue(SmsNumbers.same("+91 98765 43210", owner))
    }

    @Test fun `foreign number ending in owner digits does not match`() {
        // +1 followed by the owner's 10 digits: the old takeLast(10)
        // comparison accepted this as the owner.
        assertFalse(SmsNumbers.same("+19876543210", owner))
        assertFalse(SmsNumbers.same("+449876543210", owner))
    }

    @Test fun `short and blank numbers never match`() {
        assertFalse(SmsNumbers.same("12345", "12345"))
        assertFalse(SmsNumbers.same("", ""))
        assertFalse(SmsNumbers.same(owner, ""))
    }

    @Test fun `webhook must be https with a host`() {
        assertTrue(SmsForwarder.isHttpsWebhook("https://hooks.example.com/abc"))
        assertFalse(SmsForwarder.isHttpsWebhook("http://hooks.example.com/abc"))
        assertFalse(SmsForwarder.isHttpsWebhook("https://"))
        assertFalse(SmsForwarder.isHttpsWebhook("https://exa mple.com"))
        assertFalse(SmsForwarder.isHttpsWebhook(""))
    }

    @Test fun `dialable destinations`() {
        assertTrue(SmsSender.isDialable("+919876543210"))
        assertTrue(SmsSender.isDialable("9876543210"))
        assertFalse(SmsSender.isDialable("123"))
        assertFalse(SmsSender.isDialable("98765abc10"))
        assertFalse(SmsSender.isDialable("+91+9876543210"))
        assertFalse(SmsSender.isDialable("1".repeat(16)))
    }
}
