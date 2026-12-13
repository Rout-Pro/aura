package com.aura.aura_ui.presentation.permissions

// ============================================================================
// PERMISSION TOGGLE MODEL — pure logic that lets every permission render as a
// switch honestly (spec v2 §1.4).
//
//   RUNTIME  perms flip via the OS runtime dialog (turning ON requests them).
//   SPECIAL  perms (accessibility, overlay, notification-listener, screen-
//            capture, exact-alarms, battery) can only be changed on a system
//            settings page — so the switch mirrors real state and any toggle
//            routes to that page. No fake in-app "off".
// ============================================================================

enum class ToggleAction { REQUEST_RUNTIME, OPEN_SYSTEM, NONE }

data class ToggleUiState(
    val checked: Boolean,
    val routesToSystem: Boolean,
    val caption: String?,
)

private const val SYSTEM_CAPTION = "Opens Android settings"

/** How the switch should look for [p] given its current [granted] state. */
fun toggleUiState(p: AuraPermission, granted: Boolean): ToggleUiState {
    val special = p.kind == PermissionKind.SPECIAL
    return ToggleUiState(
        checked = granted,
        routesToSystem = special || p.kind == PermissionKind.INSTALL_TIME,
        caption = when (p.kind) {
            PermissionKind.SPECIAL -> SYSTEM_CAPTION
            PermissionKind.INSTALL_TIME -> "Granted by Android automatically"
            PermissionKind.RUNTIME -> null
        },
    )
}

/** What to do when the user flips [p]'s switch toward [desired] from [granted]. */
fun toggleAction(p: AuraPermission, granted: Boolean, desired: Boolean): ToggleAction = when {
    p.kind == PermissionKind.SPECIAL -> ToggleAction.OPEN_SYSTEM
    p.kind == PermissionKind.INSTALL_TIME -> ToggleAction.OPEN_SYSTEM
    !granted && desired -> ToggleAction.REQUEST_RUNTIME
    // Turning a granted runtime permission OFF cannot be done in-app; Android
    // only allows it from App Info. Route there instead of a dead switch.
    granted && !desired -> ToggleAction.OPEN_SYSTEM
    else -> ToggleAction.NONE
}

/** The four states a permission row can honestly be in. */
enum class PermissionStatus { GRANTED, PARTIALLY_GRANTED, NOT_GRANTED, PERMANENTLY_DENIED, OPENS_SETTINGS }

/**
 * True when a runtime permission was denied in a way Android will no longer
 * show a dialog for ("Don't ask again" / repeated denial). The only honest
 * next step then is the app's system permission page — re-requesting would
 * silently do nothing and reads as a frozen button.
 */
fun isPermanentlyDenied(
    granted: Boolean,
    hasRequestedBefore: Boolean,
    shouldShowRationale: Boolean,
): Boolean = !granted && hasRequestedBefore && !shouldShowRationale

/** Status for [p]; [permanentlyDenied] only applies to runtime permissions. */
fun permissionStatus(
    p: AuraPermission,
    granted: Boolean,
    permanentlyDenied: Boolean = false,
    partiallyGranted: Boolean = false,
): PermissionStatus = when {
    granted -> PermissionStatus.GRANTED
    partiallyGranted -> PermissionStatus.PARTIALLY_GRANTED
    p.kind != PermissionKind.RUNTIME -> PermissionStatus.OPENS_SETTINGS
    permanentlyDenied -> PermissionStatus.PERMANENTLY_DENIED
    else -> PermissionStatus.NOT_GRANTED
}

/** One professional status line shown under the permission's reason. */
fun permissionStatusLine(status: PermissionStatus): String = when (status) {
    PermissionStatus.GRANTED -> "Allowed"
    PermissionStatus.PARTIALLY_GRANTED -> "Partially allowed — tap to allow the rest."
    PermissionStatus.NOT_GRANTED -> "Not allowed yet. Tap to allow."
    PermissionStatus.PERMANENTLY_DENIED -> "Blocked in Android settings. Tap to open settings."
    PermissionStatus.OPENS_SETTINGS -> "Not allowed yet. Tap to open Android settings."
}
