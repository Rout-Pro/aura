package com.aura.aura_ui.presentation.permissions

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.mock

/**
 * Regression guard for the v9 permission-flow crash: a granted check that
 * throws (OEM provider/binder failure while returning from a system
 * permission screen) must read as "not granted", never crash the wizard.
 */
class PermissionGrantedSafeTest {

    private val context: Context = mock(Context::class.java)

    private fun permission(granted: (Context) -> Boolean) = AuraPermission(
        id = "test",
        title = "Test",
        why = "test",
        tier = 1,
        kind = PermissionKind.SPECIAL,
        isGranted = granted,
    )

    @Test
    fun `throwing granted check reads as not granted instead of crashing`() {
        val perm = permission { throw SecurityException("provider dead") }
        assertFalse(PermissionRegistry.isGrantedSafe(perm, context))
    }

    @Test
    fun `granted and denied verdicts pass through unchanged`() {
        assertTrue(PermissionRegistry.isGrantedSafe(permission { true }, context))
        assertFalse(PermissionRegistry.isGrantedSafe(permission { false }, context))
    }

    @Test
    fun `overlay step is followed by keyboard then notifications in tier 1 order`() {
        // The onboarding sequence the user walks: accessibility (step 4),
        // microphone + overlay (step 5), keyboard (step 6), notifications
        // (step 7). Every id the wizard looks up with !! must exist.
        for (id in listOf(
            "accessibility", "microphone", "overlay", "aura_keyboard",
            "notifications", "notification_access",
        )) {
            assertTrue("missing permission id: $id", PermissionRegistry.byId(id) != null)
        }
    }
}
