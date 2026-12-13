package com.aura.aura_ui.presentation.permissions

import android.Manifest
import android.app.AlarmManager
import android.app.AppOpsManager
import android.app.NotificationManager
import android.os.Process
import android.view.inputmethod.InputMethodManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aura.aura_ui.compat.OemCompat
import com.aura.aura_ui.compat.OemFixStep

// ============================================================================
// PERMISSION REGISTRY — single source of truth for every permission / special
// access AURA needs, split into two tiers (spec §4):
//
//   Tier 1 — requested during onboarding; nothing works without them.
//   Tier 2 — requested contextually, the first time a tool needs them.
//   Tier 3 — install-time ("normal") permissions Android grants automatically;
//            listed on Check Permissions for completeness, never toggled in-app.
//            (BIND_* service protections and WRITE_SECURE_SETTINGS are not user
//            permissions and are deliberately not listed.)
//
// Consumed by: the onboarding wizard, the Permissions Health page, the Home
// health banner, and (later) tool-dispatch "needs permission X" errors.
// Closes the gap where 31 manifest permissions existed but only 2 were ever
// requested at runtime.
// ============================================================================

/** How a permission is granted: runtime dialog, system settings, or install-time. */
enum class PermissionKind { RUNTIME, SPECIAL, INSTALL_TIME }

/** Full, partial (some of a runtime group), or no grant. */
enum class PermissionGrantState { GRANTED, PARTIAL, NOT_GRANTED }

/** Pure group verdict: all = granted, some = partial, none = not granted. */
fun grantStateOf(grantedCount: Int, total: Int): PermissionGrantState = when {
    total <= 0 -> PermissionGrantState.NOT_GRANTED
    grantedCount >= total -> PermissionGrantState.GRANTED
    grantedCount > 0 -> PermissionGrantState.PARTIAL
    else -> PermissionGrantState.NOT_GRANTED
}

/**
 * How many of [permissions] read granted in [granted] (id → granted, as
 * published by PermissionStatuses). Pure, so the Settings
 * "ACCESS — x/N Ready" count is unit-testable and the denominator always
 * comes from the caller's list (`tier1.size`), never a hardcoded number.
 * Ids outside [permissions] never inflate the count; a missing id reads
 * not-ready. Partial runtime groups are already `false` in the map
 * (their isGranted requires every member), so partial never counts ready.
 */
fun readyCount(permissions: List<AuraPermission>, granted: Map<String, Boolean>): Int =
    permissions.count { granted[it.id] == true }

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
     * Structured (not a pre-formatted string) so Settings can render them
     * expandable with a real settings tap per step; Check Permissions
     * renders the same steps as the plain always-open note.
     */
    val oemSteps: ((Context) -> List<OemFixStep>?)? = null,
)

object PermissionRegistry {

    val all: List<AuraPermission> = listOf(
        // ── Tier 1 — core, requested at onboarding ─────────────────────────
        AuraPermission(
            id = "microphone",
            title = "Microphone",
            why = "Lets Iris hear your voice commands and talk with you.",
            tier = 1,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(Manifest.permission.RECORD_AUDIO),
            isGranted = { it.has(Manifest.permission.RECORD_AUDIO) },
        ),
        AuraPermission(
            id = "overlay",
            title = "Display over other apps",
            why = "Lets Iris show its chat bubble over the app you are using.",
            tier = 1,
            kind = PermissionKind.SPECIAL,
            isGranted = { Settings.canDrawOverlays(it) },
            // On MIUI/HyperOS, ColorOS, Funtouch and EMUI this switch can read
            // "on" while a second, vendor-private permission still blocks the
            // window — the "AURA's bubble never appears on my Redmi" report.
            oemSteps = { _ -> OemCompat.overlayFixStepItems(OemCompat.current) },
        ),
        AuraPermission(
            id = "accessibility",
            title = "Accessibility service",
            why = "Lets Iris read the screen and tap, swipe and type for you. Banking and payment apps are always blocked.",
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
            why = "Lets Iris update you on task progress while it works in the background.",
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
            why = "Lets Iris find a contact's number on this phone. Numbers never leave your device.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(Manifest.permission.READ_CONTACTS),
            isGranted = { it.has(Manifest.permission.READ_CONTACTS) },
        ),
        AuraPermission(
            id = "call_control",
            title = "Call Control (answer/end calls)",
            why = "Lets Iris answer and end calls by voice and announce who is calling. Calls are never recorded.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(
                Manifest.permission.ANSWER_PHONE_CALLS,
                Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.READ_CALL_LOG,
            ),
            isGranted = { ctx ->
                ctx.has(Manifest.permission.ANSWER_PHONE_CALLS) &&
                    ctx.has(Manifest.permission.READ_PHONE_STATE) &&
                    ctx.has(Manifest.permission.READ_CALL_LOG)
            },
        ),
        AuraPermission(
            id = "files",
            title = "Photos, media & files",
            why = "Lets Iris search and open your photos and files when you ask.",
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
            // All media types, not any one: images-only is PARTIAL (see
            // grantState), and must never read as a plain ON.
            isGranted = { ctx ->
                if (Build.VERSION.SDK_INT >= 33) {
                    ctx.has(Manifest.permission.READ_MEDIA_IMAGES) &&
                        ctx.has(Manifest.permission.READ_MEDIA_VIDEO) &&
                        ctx.has(Manifest.permission.READ_MEDIA_AUDIO)
                } else {
                    ctx.has(Manifest.permission.READ_EXTERNAL_STORAGE)
                }
            },
        ),
        AuraPermission(
            id = "notification_access",
            title = "Notification access",
            why = "Lets Iris read and reply to notifications for you. Banking and security alerts are always filtered out.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = {
                NotificationManagerCompat.getEnabledListenerPackages(it).contains(it.packageName)
            },
        ),
        AuraPermission(
            id = "camera",
            title = "Camera",
            why = "Lets Iris use the camera and flashlight when a task needs them.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(Manifest.permission.CAMERA),
            isGranted = { it.has(Manifest.permission.CAMERA) },
        ),
        AuraPermission(
            id = "location",
            title = "Location",
            why = "Lets Iris answer location questions and share your location when you ask.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            ),
            // Approximate-only (coarse without fine) is PARTIAL, not ON.
            isGranted = {
                it.has(Manifest.permission.ACCESS_FINE_LOCATION) &&
                    it.has(Manifest.permission.ACCESS_COARSE_LOCATION)
            },
        ),
        AuraPermission(
            id = "exact_alarms",
            title = "Alarms & reminders",
            why = "Lets Iris set alarms and reminders at the exact time you ask.",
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
            why = "Lets Iris keep long tasks running while the screen is off.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx ->
                (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager)
                    .isIgnoringBatteryOptimizations(ctx.packageName)
            },
        ),
        AuraPermission(
            id = "aura_keyboard",
            title = "Iris Keyboard",
            why = "Lets Iris type in apps where standard typing does not work. It never reads what you type.",
            tier = 1,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx -> isAuraKeyboardEnabled(ctx) },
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

        AuraPermission(
            id = "sms",
            title = "SMS (Remote SMS)",
            why = "Lets Remote SMS receive owner commands and send replies. Only your saved owner number can command Iris.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = listOf(
                Manifest.permission.SEND_SMS,
                Manifest.permission.RECEIVE_SMS,
                Manifest.permission.READ_SMS,
            ),
            // READ_SMS is part of the group the row requests; without it the
            // grant is PARTIAL, not ON.
            isGranted = { ctx ->
                ctx.has(Manifest.permission.SEND_SMS) &&
                    ctx.has(Manifest.permission.RECEIVE_SMS) &&
                    ctx.has(Manifest.permission.READ_SMS)
            },
        ),
        AuraPermission(
            id = "bluetooth",
            title = "Bluetooth",
            why = "Lets Iris route voice to your Bluetooth earbuds or speaker and check Bluetooth state.",
            tier = 2,
            kind = PermissionKind.RUNTIME,
            runtimePermissions = if (Build.VERSION.SDK_INT >= 31) {
                listOf(Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                emptyList()
            },
            isGranted = { ctx ->
                Build.VERSION.SDK_INT < 31 || ctx.has(Manifest.permission.BLUETOOTH_CONNECT)
            },
        ),
        AuraPermission(
            id = "usage_access",
            title = "Usage access",
            why = "Lets Iris show screen-time and app-usage in Device Intelligence and the daily briefing.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx ->
                val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ops != null && ops.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    ctx.packageName,
                ) == AppOpsManager.MODE_ALLOWED
            },
        ),
        AuraPermission(
            id = "modify_settings",
            title = "Modify system settings",
            why = "Lets Iris change brightness and similar system settings when you ask.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = { Settings.System.canWrite(it) },
        ),
        AuraPermission(
            id = "dnd_access",
            title = "Do Not Disturb access",
            why = "Lets Iris turn Do Not Disturb on or off when you ask.",
            tier = 2,
            kind = PermissionKind.SPECIAL,
            isGranted = { ctx ->
                (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)
                    ?.isNotificationPolicyAccessGranted == true
            },
        ),

        // ── Tier 3 — granted by Android automatically at install ────────
        AuraPermission(
            id = "internet_network",
            title = "Internet & network state",
            why = "Lets Iris reach AI services and check whether Wi-Fi or mobile data is on. Android grants this automatically.",
            tier = 3,
            kind = PermissionKind.INSTALL_TIME,
            isGranted = { it.has(Manifest.permission.INTERNET) },
        ),
        AuraPermission(
            id = "background_work",
            title = "Background work & wake lock",
            why = "Lets Iris keep a voice session or long task running, wake the screen for alarms, and restart after reboot. Android grants this automatically.",
            tier = 3,
            kind = PermissionKind.INSTALL_TIME,
            isGranted = { it.has(Manifest.permission.WAKE_LOCK) },
        ),
        AuraPermission(
            id = "vibration_flashlight",
            title = "Vibration, flashlight & audio routing",
            why = "Lets Iris vibrate for feedback, use the torch, and route call/voice audio. Android grants this automatically.",
            tier = 3,
            kind = PermissionKind.INSTALL_TIME,
            isGranted = { it.has(Manifest.permission.VIBRATE) },
        ),
        AuraPermission(
            id = "installed_apps_list",
            title = "See installed apps",
            why = "Lets Iris list your launchable apps so \"open <app>\" finds the right one. Used only for app list/open. Android grants this automatically.",
            tier = 3,
            kind = PermissionKind.INSTALL_TIME,
            isGranted = { it.has("android.permission.QUERY_ALL_PACKAGES") },
        ),
    )

    // Computed once: these were getters re-filtering the list on every access,
    // including inside composition.
    val tier1: List<AuraPermission> = all.filter { it.tier == 1 }
    val tier2: List<AuraPermission> = all.filter { it.tier == 2 }
    val tier3: List<AuraPermission> = all.filter { it.tier == 3 }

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

    /**
     * Full / partial / not granted. A multi-permission runtime group
     * (SMS, Files, Location) where only some members are granted is
     * [PermissionGrantState.PARTIAL] — the UI must say "Partially allowed",
     * never ON. Single/special permissions are binary via [isGrantedSafe].
     */
    fun grantState(permission: AuraPermission, context: Context): PermissionGrantState {
        if (permission.kind != PermissionKind.RUNTIME ||
            permission.runtimePermissions.size <= 1
        ) {
            return if (isGrantedSafe(permission, context)) {
                PermissionGrantState.GRANTED
            } else {
                PermissionGrantState.NOT_GRANTED
            }
        }
        val grantedCount = permission.runtimePermissions.count { perm ->
            runCatching { context.has(perm) }.getOrDefault(false)
        }
        return grantStateOf(grantedCount, permission.runtimePermissions.size)
    }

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
 * list (enabled accessibility services / input methods).
 */
internal fun secureComponentListContains(
    context: Context,
    settingKey: String,
    component: ComponentName,
): Boolean {
    val raw = Settings.Secure.getString(context.contentResolver, settingKey)
        ?: return false
    return componentListContains(raw, component.packageName, component.className)
}

/**
 * Pure parse of a Settings.Secure component list. Entries seen in the wild:
 * `pkg/pkg.Class`, `pkg/.Class` (relative), IME entries with a `;subtype`
 * suffix, and — when applicationId differs from the code package (AURA's is
 * `com.aura.aura_ui.feature` vs classes under `com.aura.aura_ui`) — entries
 * whose class part is the full class name under the applicationId. Matching
 * therefore compares the RESOLVED class name, and accepts the entry when the
 * class matches and the package is either ours or a prefix-parent of the
 * class (never a different app that merely shares a class name).
 */
internal fun componentListContains(
    raw: String,
    packageName: String,
    className: String,
): Boolean = raw.split(':').any { entry ->
    val name = entry.substringBefore(';').trim()
    val slash = name.indexOf('/')
    if (slash <= 0) return@any false
    val entryPackage = name.substring(0, slash)
    val entryClassRaw = name.substring(slash + 1)
    val entryClass = if (entryClassRaw.startsWith(".")) {
        entryPackage + entryClassRaw
    } else {
        entryClassRaw
    }
    entryClass == className &&
        (entryPackage == packageName || className.startsWith("$entryPackage."))
}

/**
 * AURA Keyboard enabled? The v12 bug: enabled in system settings, still OFF
 * in-app. The secure-string parse alone proved fragile across OEMs, so the
 * authoritative InputMethodManager list is checked first and the (now
 * robust) secure-string parse is the fallback. Either saying yes wins —
 * both are system records of the same fact.
 */
internal fun isAuraKeyboardEnabled(context: Context): Boolean {
    val className = com.aura.aura_ui.ime.AuraKeyboardService::class.java.name
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
    val viaManager = runCatching {
        imm?.enabledInputMethodList?.any { info ->
            info.packageName == context.packageName &&
                info.serviceInfo?.name == className
        } == true
    }.getOrDefault(false)
    if (viaManager) return true
    return secureComponentListContains(
        context,
        Settings.Secure.ENABLED_INPUT_METHODS,
        ComponentName(context, com.aura.aura_ui.ime.AuraKeyboardService::class.java),
    )
}
