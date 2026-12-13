package com.aura.aura_ui.presentation.permissions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionRegistryTest {

    @Test
    fun `ids are unique`() {
        val ids = PermissionRegistry.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun `every permission is tier 1 2 or 3`() {
        assertTrue(PermissionRegistry.all.all { it.tier in 1..3 })
    }

    @Test
    fun `check permissions covers sms bluetooth and special access`() {
        val ids = PermissionRegistry.all.map { it.id }.toSet()
        listOf(
            "sms", "bluetooth", "usage_access", "modify_settings", "dnd_access",
            "internet_network", "background_work", "vibration_flashlight",
            "installed_apps_list",
        ).forEach { assertTrue("$it missing from Check Permissions", it in ids) }
        assertTrue(PermissionRegistry.tier3.all { it.kind == PermissionKind.INSTALL_TIME })
    }

    @Test
    fun `keyboard component list parsing handles real entry forms`() {
        val pkg = "com.aura.aura_ui.feature"
        val cls = "com.aura.aura_ui.ime.AuraKeyboardService"
        // Full form under the applicationId (the v12 OFF-bug shape).
        assertTrue(componentListContains("$pkg/$cls", pkg, cls))
        // With an IME subtype suffix, among other keyboards.
        assertTrue(componentListContains("com.google.android.inputmethod.latin/.LatinIME;$pkg/$cls;en_US", pkg, cls))
        // Relative class form.
        assertTrue(componentListContains("com.aura.aura_ui/.ime.AuraKeyboardService", "com.aura.aura_ui", cls))
        // A different app sharing the class name must not match.
        assertTrue(!componentListContains("com.evil.app/$cls", pkg, cls))
        assertTrue(!componentListContains("", pkg, cls))
    }

    @Test
    fun `tier 1 is exactly the five core permissions`() {
        // aura_keyboard is core, not optional: apps built on React Native/Flutter
        // expose no editable node, so the IME is the only path that can type there.
        assertEquals(
            setOf("microphone", "overlay", "accessibility", "notifications", "aura_keyboard"),
            PermissionRegistry.tier1.map { it.id }.toSet(),
        )
    }

    @Test
    fun `new tool planes are covered by tier 2`() {
        val tier2 = PermissionRegistry.tier2.map { it.id }.toSet()
        assertTrue("contacts missing", "contacts" in tier2)
        assertTrue("files missing", "files" in tier2)
        assertTrue("notification access missing", "notification_access" in tier2)
    }

    @Test
    fun `runtime permissions declare manifest strings, special ones do not need them`() {
        PermissionRegistry.all.filter { it.kind == PermissionKind.RUNTIME }.forEach { p ->
            // notifications is legitimately empty below API 33 at test-JVM time only
            // when the list is built for pre-33; structurally we accept empty there.
            if (p.id != "notifications" && p.id != "bluetooth") {
                assertTrue("${p.id} has no runtime permission strings", p.runtimePermissions.isNotEmpty())
            }
        }
        PermissionRegistry.all.filter { it.kind != PermissionKind.RUNTIME }.forEach { p ->
            assertTrue("${p.id} should not declare runtime strings", p.runtimePermissions.isEmpty())
        }
    }

    @Test
    fun `every permission has user-facing copy`() {
        PermissionRegistry.all.forEach { p ->
            assertTrue("${p.id} title blank", p.title.isNotBlank())
            assertTrue("${p.id} why blank", p.why.length > 10)
        }
    }
}
