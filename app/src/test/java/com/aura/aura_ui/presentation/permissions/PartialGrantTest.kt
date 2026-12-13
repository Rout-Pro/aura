package com.aura.aura_ui.presentation.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v15 slice D: partial runtime-group grants never read as ON. */
class PartialGrantTest {

    @Test fun `group verdict all some none`() {
        assertEquals(PermissionGrantState.GRANTED, grantStateOf(3, 3))
        assertEquals(PermissionGrantState.PARTIAL, grantStateOf(1, 3))
        assertEquals(PermissionGrantState.PARTIAL, grantStateOf(2, 3))
        assertEquals(PermissionGrantState.NOT_GRANTED, grantStateOf(0, 3))
        assertEquals(PermissionGrantState.NOT_GRANTED, grantStateOf(0, 0))
    }

    @Test fun `partial status line says partially allowed`() {
        val sms = PermissionRegistry.byId("sms")!!
        val status = permissionStatus(
            sms, granted = false, permanentlyDenied = false, partiallyGranted = true,
        )
        assertEquals(PermissionStatus.PARTIALLY_GRANTED, status)
        assertTrue(permissionStatusLine(status).contains("Partially allowed"))
    }

    @Test fun `multi permission groups exist for sms files location`() {
        // sms/location are multi-permission on every API level. files is a
        // 3-permission group on API 33+ but a single legacy permission
        // below that (and SDK_INT is 0 in JVM unit tests), so only its
        // presence is asserted here.
        listOf("sms", "location").forEach { id ->
            val perm = PermissionRegistry.byId(id)!!
            assertTrue("$id should be a runtime group", perm.runtimePermissions.size > 1)
        }
        assertTrue(PermissionRegistry.byId("files")!!.runtimePermissions.isNotEmpty())
    }
}
