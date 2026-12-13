package com.aura.aura_ui.homecontrol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Smart home honesty: phone controls real, house devices NOT CONFIGURED. */
class PhoneHomeTest {

    private fun facts(
        torch: Boolean = true,
        dndAccess: Boolean = true,
        dndOn: Boolean = false,
        canWrite: Boolean = true,
        brightness: Int? = 60,
        wifi: Boolean? = true,
        bluetooth: Boolean? = null,
    ) = PhoneHome.Facts(
        torchAvailable = torch,
        dndAccessGranted = dndAccess,
        dndOn = dndOn,
        canWriteSettings = canWrite,
        brightnessPct = brightness,
        musicVolumePct = 40,
        wifiOn = wifi,
        bluetoothOn = bluetooth,
    )

    @Test
    fun `controls report live state and real controllability`() {
        val controls = PhoneHome.controls(facts()).associateBy { it.id }
        assertEquals("Ready", controls.getValue("torch").stateLabel)
        assertTrue(controls.getValue("torch").controllable)
        assertEquals("Off", controls.getValue("dnd").stateLabel)
        assertEquals("40%", controls.getValue("volume").stateLabel)
        assertEquals("60%", controls.getValue("brightness").stateLabel)
        // Wi-Fi/Bluetooth state is readable; apps cannot switch them.
        assertEquals("On", controls.getValue("wifi").stateLabel)
        assertFalse(controls.getValue("wifi").controllable)
        assertEquals("Unknown", controls.getValue("bluetooth").stateLabel)
        assertFalse(controls.getValue("bluetooth").controllable)
    }

    @Test
    fun `missing permissions are labelled, not hidden`() {
        val controls = PhoneHome.controls(
            facts(torch = false, dndAccess = false, canWrite = false),
        ).associateBy { it.id }
        assertEquals("No flashlight", controls.getValue("torch").stateLabel)
        assertFalse(controls.getValue("torch").controllable)
        assertEquals("Needs access", controls.getValue("dnd").stateLabel)
        assertFalse(controls.getValue("dnd").controllable)
        assertEquals("Needs permission", controls.getValue("brightness").stateLabel)
        assertFalse(controls.getValue("brightness").controllable)
    }

    @Test
    fun `house devices stay NOT CONFIGURED with real routes named`() {
        assertTrue(PhoneHome.NOT_CONFIGURED_LABEL.contains("NOT CONFIGURED"))
        assertTrue(PhoneHome.NOT_CONFIGURED_DEVICES.isNotEmpty())
        assertTrue(PhoneHome.CONNECTION_ROUTES.any { it.contains("Home Assistant") })
        assertTrue(PhoneHome.CONNECTION_ROUTES.any { it.contains("Matter") })
    }

    @Test
    fun `unreadable brightness is unknown, never a fake zero percent`() {
        val controls = PhoneHome.controls(facts(brightness = null)).associateBy { it.id }
        assertEquals("Unknown", controls.getValue("brightness").stateLabel)
    }
}
