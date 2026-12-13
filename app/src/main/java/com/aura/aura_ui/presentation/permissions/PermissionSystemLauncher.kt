package com.aura.aura_ui.presentation.permissions

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.aura.aura_ui.compat.OemCompat

// ============================================================================
// PERMISSION SYSTEM LAUNCHER — opens the correct Android settings page for a
// SPECIAL-access permission (accessibility, overlay, notification-listener,
// exact-alarms, battery, screen-capture). RUNTIME permissions are handled by
// each screen's own ActivityResult launcher, not here.
//
// Shared by Settings and Permissions Health so the routing lives in one place.
//
// Every route has a fallback: several OEM skins refuse or lack the specific
// settings intent, and a tap that silently does nothing reads as a frozen
// app. If the specific page cannot open, the app's own system page opens
// instead — the user always lands somewhere they can act.
// ============================================================================

/** Open the system page that grants [permission]. Screen-capture defers to [onScreenCapture].
 *  Returns true only when a page actually opened — callers must not claim
 *  "page khol diya" on false. */
fun openPermissionSystemPage(
    context: Context,
    permission: AuraPermission,
    onScreenCapture: () -> Unit,
): Boolean {
    val pkg = Uri.parse("package:${context.packageName}")

    // Overlay is the one permission where "granted" can still mean "not working".
    // MIUI/HyperOS, ColorOS, Funtouch and EMUI gate floating windows behind a
    // SECOND, private toggle that Settings.canDrawOverlays() cannot see. Once the
    // AOSP toggle is on, the only useful destination is the vendor screen that
    // owns the hidden one — the AOSP page would just show an already-on switch.
    if (permission.id == "overlay" &&
        Settings.canDrawOverlays(context) &&
        OemCompat.hasHiddenOverlayGate(OemCompat.current)
    ) {
        OemCompat.openOverlaySettings(context)
        return true
    }

    val intent = when (permission.id) {
        "overlay" -> Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pkg)
        "accessibility" -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        "notification_access" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        // Opens Languages & input → On-screen keyboards, where the user enables AURA Keyboard.
        "aura_keyboard" -> Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
        "battery" -> Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
        "usage_access" -> Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        "modify_settings" -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pkg)
        "dnd_access" -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        "exact_alarms" ->
            if (Build.VERSION.SDK_INT >= 31) {
                Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)
            } else {
                null
            }
        "screen_capture" -> {
            onScreenCapture()
            null
        }
        // RUNTIME perms never reach here; fall back to app details if an unknown
        // special id appears.
        else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)
    }
    if (intent == null) {
        // Screen-capture defers to the caller's consent flow; exact-alarms
        // below API 31 needs no page. Either way nothing was opened here.
        return permission.id == "screen_capture"
    }
    if (launchSettings(context, intent)) return true
    android.util.Log.w(
        "PermissionSystem",
        "Specific settings page unavailable for ${permission.id}; opening app page",
    )
    return launchSettings(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
}

/**
 * Open AURA's own system page (App info → Permissions). This is the correct
 * destination for a permanently denied runtime permission, where Android
 * will no longer show the in-app dialog.
 */
fun openAppPermissionSettings(context: Context): Boolean {
    val pkg = Uri.parse("package:${context.packageName}")
    return launchSettings(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg))
}

/** Start a settings intent; false instead of a crash when the OEM has no such page. */
private fun launchSettings(context: Context, intent: Intent): Boolean = try {
    // Service/application contexts cannot start an activity without this flag;
    // an Activity context keeps its own task behaviour.
    if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
    true
} catch (e: Exception) {
    android.util.Log.e("PermissionSystem", "Failed to open settings page", e)
    false
}
