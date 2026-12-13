package com.aura.aura_ui.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Screen Vision safety table: which sense may look at which screen.
 * These are the rules the user set — banking/payment/password screens are
 * never captured, vision is on-demand only, and a refusal always carries
 * an honest reason instead of a fake description.
 */
class ScreenVisionPolicyTest {

    private fun decide(
        visionEnabled: Boolean = true,
        restrictedApp: Boolean = false,
        sensitivePackage: Boolean = false,
        passwordFieldPresent: Boolean = false,
        elementCount: Int = 40,
        labelledCount: Int = 20,
        userAskedVision: Boolean = false,
    ) = ScreenVisionPolicy.decide(
        visionEnabled, restrictedApp, sensitivePackage, passwordFieldPresent,
        elementCount, labelledCount, userAskedVision,
    )

    @Test
    fun `ordinary screen with a good tree needs no screenshot`() {
        val d = decide()
        assertEquals(ScreenVisionPolicy.Route.TREE, d.route)
        assertFalse(d.mayCapture)
        assertTrue(d.mayReadTree)
    }

    @Test
    fun `restricted app is not read at all`() {
        val d = decide(restrictedApp = true, userAskedVision = true)
        assertEquals(ScreenVisionPolicy.Route.BLOCKED, d.route)
        assertFalse(d.mayReadTree)
        assertFalse(d.mayCapture)
        assertNotNull(d.userMessage)
    }

    @Test
    fun `banking or payment package is not read at all`() {
        val d = decide(sensitivePackage = true)
        assertEquals(ScreenVisionPolicy.Route.BLOCKED, d.route)
        assertNotNull(d.userMessage)
    }

    @Test
    fun `password screen may be read masked but never captured`() {
        val d = decide(passwordFieldPresent = true, userAskedVision = true)
        assertEquals(ScreenVisionPolicy.Route.TREE, d.route)
        assertTrue(d.mayReadTree)
        assertFalse(d.mayCapture)
        assertNotNull(d.userMessage)
    }

    @Test
    fun `vision off in settings means tree only with an honest note`() {
        val d = decide(visionEnabled = false, userAskedVision = true)
        assertEquals(ScreenVisionPolicy.Route.TREE, d.route)
        assertFalse(d.mayCapture)
        assertNotNull(d.userMessage)
    }

    @Test
    fun `user asking about the picture uses vision when allowed`() {
        val d = decide(userAskedVision = true)
        assertEquals(ScreenVisionPolicy.Route.TREE_AND_VISION, d.route)
        assertTrue(d.mayCapture)
    }

    @Test
    fun `thin tree escalates to vision - game canvas photo`() {
        val d = decide(elementCount = 2, labelledCount = 1)
        assertEquals(ScreenVisionPolicy.Route.VISION, d.route)
        assertTrue(d.mayCapture)
    }

    @Test
    fun `thin tree with vision off stays tree and says why`() {
        val d = decide(visionEnabled = false, elementCount = 2, labelledCount = 1)
        assertEquals(ScreenVisionPolicy.Route.TREE, d.route)
        assertNotNull(d.userMessage)
    }

    @Test
    fun `capture gate refuses restricted sensitive password and vision-off`() {
        assertNotNull(ScreenVisionPolicy.captureBlockReason(true, true, false, false))
        assertNotNull(ScreenVisionPolicy.captureBlockReason(true, false, true, false))
        assertNotNull(ScreenVisionPolicy.captureBlockReason(true, false, false, true))
        assertNotNull(ScreenVisionPolicy.captureBlockReason(false, false, false, false))
        assertNull(ScreenVisionPolicy.captureBlockReason(true, false, false, false))
    }
}
