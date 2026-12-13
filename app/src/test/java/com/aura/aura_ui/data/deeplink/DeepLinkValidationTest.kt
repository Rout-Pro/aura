package com.aura.aura_ui.data.deeplink

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Team D audit: manifest-declared links from other apps are validated. */
class DeepLinkValidationTest {

    @Test fun `scheme validation`() {
        assertTrue(DiscoveredLinkSynthesizer.isValidScheme("https"))
        assertTrue(DiscoveredLinkSynthesizer.isValidScheme("myapp"))
        assertFalse(DiscoveredLinkSynthesizer.isValidScheme("javascript"))
        assertFalse(DiscoveredLinkSynthesizer.isValidScheme("file"))
        assertFalse(DiscoveredLinkSynthesizer.isValidScheme("intent"))
        assertFalse(DiscoveredLinkSynthesizer.isValidScheme("1bad"))
        assertFalse(DiscoveredLinkSynthesizer.isValidScheme("bad scheme"))
    }

    @Test fun `host validation rejects smuggling`() {
        assertTrue(DiscoveredLinkSynthesizer.isValidHost("example.com"))
        assertFalse(DiscoveredLinkSynthesizer.isValidHost("user@example.com"))
        assertFalse(DiscoveredLinkSynthesizer.isValidHost("exa mple.com"))
        assertFalse(DiscoveredLinkSynthesizer.isValidHost("example.com?x=1"))
        assertFalse(DiscoveredLinkSynthesizer.isValidHost("-example.com"))
        assertFalse(DiscoveredLinkSynthesizer.isValidHost("example..com"))
    }

    @Test fun `path validation rejects query and fragment`() {
        assertTrue(DiscoveredLinkSynthesizer.isValidPath("/home"))
        assertFalse(DiscoveredLinkSynthesizer.isValidPath("/home?next=evil"))
        assertFalse(DiscoveredLinkSynthesizer.isValidPath("/home#frag"))
        assertFalse(DiscoveredLinkSynthesizer.isValidPath("home"))
        assertFalse(DiscoveredLinkSynthesizer.isValidPath("/a b"))
    }

    @Test fun `consequential schemes need confirmation`() {
        assertTrue("tel" in DiscoveredLinkSynthesizer.CONFIRMATION_SCHEMES)
        assertTrue("sms" in DiscoveredLinkSynthesizer.CONFIRMATION_SCHEMES)
        assertTrue("mailto" in DiscoveredLinkSynthesizer.CONFIRMATION_SCHEMES)
    }
}
