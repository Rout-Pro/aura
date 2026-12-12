package com.aura.aura_ui.presentation.permissions

import android.Manifest
import android.app.AlarmManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aura.aura_ui.compat.OemCompat

// ============================================================================
// PERMISSION REGISTRY — single source of truth for every permission / special
// access AURA needs, split into two tiers (spec §4):
//
//   Tier 1 — requested during onboarding; nothing works without them.
//   Tier 2 — requested contextually, the first time a tool needs them.
//
// Consumed by: the onboarding wizard, the Permissions Health page, the Home
// health banner, and (later) tool-dispatch "needs permission X" errors.
// Closes the gap where 31 manifest permissions existed but only 2 were ever
// requested at runtime.
// ============================================================================

/** How a permission is granted: a runtime dialog or a system settings screen. */
enum class PermissionKind { RUNTIME, SPECIAL }

data class AuraPermission(
    val id: String,
    val title: String,
    /** Plain-language reason shown to the user BEFORE any system dialog. */
    val why: String,
    val tier: Int,
    val kind: PermissionKind,
    /** Manifest permission strings to request (RUNTIME kind only). */
    val runtimePermissions: List<String> = emptyList(),
    val isGranted: (Context) -> Boolean,
    /**
     * Device-specific extra steps, or null when the standard Android toggle is
     * enough. Non-null only on skins that add a permission the Android API
     * cannot see — where `isGranted` returning true is NOT proof it works.
     */
    val oemNote: ((Context) -> String?)? = null,
)

object PermissionRegistry {

    val all: List<AuraPermission> = listOf(
        // ── Tier 1 — core, requested at onboarding ─────────────────────────
        AuraPermission(
            id = "microphone",
            title = "Microphone",
            why = "Lets AURA hear your voice commands and talk with you.",
            tier = 1,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(Manifest.permission.RECORD_AUDIO),
            isGranted = { it.has(Manifest.permission.RECORD_AUDIO) },
        ),
        AuraPermission(
            id = "overlay",
            title = "Display over other apps",
            why = "Lets AURA show its chat bubble over the app you are using.",
            tier = 1,
            kind = PermissionKind.SPECIAL,
            isGranted = { Settings.canDrawOverlays(it) },
            // On MIUI/HyperOS, ColorOS, Funtouch and EMUI this switch can read
            // "on" while a second, vendor-private permission still blocks the
            // window — the "AURA's bubble never appears on my Redmi" report.
            oemNote = { _ ->
                OemCompat.overlayFixSteps(OemCompat.current)?.let { steps ->
                    "Your phone needs one extra step:\n" +
                        steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n")
                }
            },
        ),
        AuraPermission(
            id = "accessibility",
            title = "Accessibility service",
            why = "Lets AURA read the screen and tap, swipe and type for you. Banking and payment apps are always blocked.",
            tier = 1,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx ->
                // Settings.Secure string read instead of
                // getEnabledAccessibilityServiceList(): the list call parcels a
                // full AccessibilityServiceInfo for every enabled service on the
                // phone and runs on the main thread in composition (onboarding /
                // Permissions Health re-check on every ON_RESUME). Same verdict:
                // accessibility globally on AND our component in the enabled set.
                val enabled = Settings.Secure.getInt(
                    ctx.contentResolver,
                    Settings.Secure.ACCESSIBILITY_ENABLED,
                    0,
                ) == 1
                enabled && secureComponentListContains(
                    ctx,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                    ComponentName(
                        ctx,
                        com.aura.aura_ui.accessibility.AuraAccessibilityService::class.java,
                    ),
                )
            },
        ),
        AuraPermission(
            id = "notifications",
            title = "Notifications",
            why = "Lets AURA update you on task progress while it works in the background.",
            tier = 1,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = if (Build.VERSION.SDK_INT >= 33) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                emptyList()
            },
            isGranted = {
                Build.VERSION.SDK_INT < 33 || it.has(Manifest.permission.POST_NOTIFICATIONS)
            },
        ),

        // ── Tier 2 — contextual, granted the first time a tool needs them ──
        AuraPermission(
            id = "contacts",
            title = "Contacts",
            why = "Lets AURA find a contact's number on this phone. Numbers never leave your device.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(Manifest.permission.READ_CONTACTS),
            isGranted = { it.has(Manifest.permission.READ_CONTACTS) },
        ),
        AuraPermission(
            id = "files",
            title = "Photos, media & files",
            why = "Lets AURA search and open your photos and files when you ask.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = if (Build.VERSION.SDK_INT >= 33) {
                listOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_AUDIO,
                )
            } else {
                listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            },
            isGranted = { ctx ->
                if (Build.VERSION.SDK_INT >= 33) {
                    ctx.has(Manifest.permission.READ_MEDIA_IMAGES) ||
                        ctx.has(Manifest.permission.READ_MEDIA_VIDEO) ||
                        ctx.has(Manifest.permission.READ_MEDIA_AUDIO)
                } else {
                    ctx.has(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            },
        ),
        AuraPermission(
            id = "notification_access",
            title = "Notification access",
            why = "Lets AURA read and reply to notifications for you. Banking and security alerts are always filtered out.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = {
                NotificationManagerCompat.getEnabledListenerPackages(it).contains(it.packageName)
            },
        ),
        AuraPermission(
            id = "camera",
            title = "Camera",
            why = "Lets AURA use the camera and flashlight when a task needs them.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(Manifest.permission.CAMERA),
            isGranted = { it.has(Manifest.permission.CAMERA) },
        ),
        AuraPermission(
            id = "location",
            title = "Location",
            why = "Lets AURA answer location questions and share your location when you ask.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
            isGranted = {
                it.has(Manifest.permission.ACCESS_FINE_LOCATION) ||
                    it.has(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
        ),
        AuraPermission(
            id = "exact_alarms",
            title = "Alarms & reminders",
            why = "Lets AURA set alarms and reminders at the exact time you ask.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx ->
                if (Build.VERSION.SDK_INT >= 31) {
                    (ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).canScheduleExactAlarms()
                } else {
                    true
                }
            },
        ),
        AuraPermission(
            id = "battery",
            title = "Unrestricted battery",
            why = "Lets AURA keep long tasks running while the screen is off.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx ->
                (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager)
                    .isIgnoringBatteryOptimizations(ctx.packageName)
            },
        ),
        AuraPermission(
            id = "aura_keyboard",
            title = "AURA Keyboard",
            why = "Lets AURA type in apps where standard typing does not work. It never reads what you type.",
            tier = 1,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx ->
                // Same reasoning as accessibility above: parse the enabled-IME
                // secure setting instead of an InputMethodManager list IPC.
                secureComponentListContains(
                    ctx,
                    Settings.Secure.ENABLED_INPUT_METHODS,
                    ComponentName(ctx, com.aura.aura_ui.ime.AuraKeyboardService::class.java),
                )
            },
        ),
        // NOTE (2026-08-12): the "Screen capture" entry was REMOVED, not disabled.
        //
        // It asked for MediaProjection, which perception no longer uses — screenshots now go
        // through AccessibilityService.takeScreenshot(), covered by the Accessibility permission
        // the user already grants in Tier 1. Leaving the entry would have asked users to approve
        // a capability nothing consumes, and (because the mirror is now gated off) it could
        // never report "granted" — a permanently-red row in Permissions Health with no fix.
        //
        // Re-add it if the screen-mirroring feature lands; that feature genuinely needs consent.
    )

    // Computed once: these were getters re-filtering the list on every access,
    // including inside composition.
    val tier1: List<AuraPermission> = all.filter { it.tier == 1 }
    val tier2: List<AuraPermission> = all.filter { it.tier == 2 }

    fun byId(id: String): AuraPermission? = all.firstOrNull { it.id == id }

    /**
     * Granted check that can never crash the caller. The underlying checks are
     * binder/provider IPC (Settings.canDrawOverlays, Settings.Secure reads,
     * notification-listener parse); on some OEM builds a provider can throw
     * (dead binder, restricted profile) and an uncaught throw inside
     * composition / ON_RESUME took the whole app down mid-permission-flow.
     * A failed check reads as "not granted" — the user can retry the step,
     * which is always recoverable, unlike a crash.
     */
    fun isGrantedSafe(permission: AuraPermission, context: Context): Boolean =
        runCatching { permission.isGranted(context) }.getOrDefault(false)

    /** True when every Tier-1 permission is granted (the Home banner's condition). */
    fun coreHealthy(context: Context): Boolean = tier1.all { isGrantedSafe(it, context) }

    /**
     * Granted state for every permission, keyed by id. For callers refreshing a
     * whole screen at once (return from system settings) so each status is read
     * exactly once per refresh instead of once per recomposition.
     */
    fun grantedSnapshot(context: Context): Map<String, Boolean> =
        all.associate { it.id to isGrantedSafe(it, context) }

    private fun Context.has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}

/**
 * True when [component] appears in a colon-separated Settings.Secure component
 * list (enabled accessibility services / input methods). Entries may use the
 * full form (`pkg/pkg.Class`), the short form (`pkg/.Class`), and input-method
 * entries may carry a `;subtype` suffix — all three are handled.
 */
internal fun secureComponentListContains(
    context: Context,
    settingKey: String,
    component: ComponentName,
): Boolean {
    val raw = Settings.Secure.getString(context.contentResolver, settingKey)
        ?: return false
    val full = component.flattenToString()
    val short = component.flattenToShortString()
    return raw.split(':').any { entry ->
        val name = entry.substringBefore(';').trim()
        name == full || name == short
    }
}
