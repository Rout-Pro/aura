package com.aura.aura_ui.presentation.permissions

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================
// PERMISSION STATUS STATE — granted + permanently-denied for the whole
// registry, refreshed off the main thread.
//
// Why: Settings and Permissions Health used to call `p.isGranted(context)`
// inside composition for every row. Each call is binder/provider IPC
// (Settings.canDrawOverlays, Settings.Secure reads, the notification-listener
// package parse), and the refresh that matters most — returning from a
// system settings page, ON_RESUME — ran all of them on the main thread in
// the exact frame the return transition was trying to draw. That is the
// "permission dekar back aane par lag" path.
//
// Contract:
//  - The first value is read once, synchronously, when the screen enters
//    composition, so rows never flash a wrong OFF state on entry (same cost
//    the screens already paid before; it happens once, not per resume).
//  - Every later refresh (the caller bumps [refreshTrigger] on ON_RESUME and
//    after a runtime-dialog result) reads the whole registry once on
//    Dispatchers.IO and publishes a single state update.
//  - Permanently-denied is derived the honest way (asked before +
//    shouldShowRequestPermissionRationale == false) for runtime permissions
//    that are not granted, so a tap can route to App Info instead of
//    launching a dialog Android will silently never show.
// ============================================================================

/** Granted state by permission id, plus the ids Android will not dialog for again. */
data class PermissionStatuses(
    val granted: Map<String, Boolean>,
    val permanentlyDenied: Set<String>,
    /** Ids where only some of a runtime group is granted — "Partially allowed", never ON. */
    val partiallyGranted: Set<String> = emptySet(),
) {
    fun isGranted(id: String): Boolean = granted[id] == true
    fun isPermanentlyDenied(id: String): Boolean = id in permanentlyDenied
    fun isPartiallyGranted(id: String): Boolean = id in partiallyGranted
}

@Composable
fun rememberPermissionStatuses(
    refreshTrigger: Int,
    onlyIds: Set<String>? = null,
): PermissionStatuses {
    val context = LocalContext.current
    var statuses by remember {
        mutableStateOf(readPermissionStatuses(context, onlyIds))
    }
    var firstTrigger by remember { mutableStateOf(true) }
    LaunchedEffect(refreshTrigger) {
        if (firstTrigger) {
            // The synchronous seed above already covers this value.
            firstTrigger = false
            return@LaunchedEffect
        }
        val fresh = withContext(Dispatchers.IO) { readPermissionStatuses(context, onlyIds) }
        if (fresh != statuses) statuses = fresh
    }
    return statuses
}

/**
 * One full-registry read. Safe on a background dispatcher: the granted checks
 * are IPC, and `shouldShowRequestPermissionRationale` is a PackageManager
 * query that does not touch UI state.
 */
fun readPermissionStatuses(
    context: Context,
    onlyIds: Set<String>? = null,
): PermissionStatuses {
    // Subset reads matter: Settings shows only Tier 1, so it must not pay
    // for Tier 2 IPC (notification-listener parse, battery, exact alarms…)
    // on entry or on every resume.
    val granted = if (onlyIds == null) {
        PermissionRegistry.grantedSnapshot(context)
    } else {
        PermissionRegistry.all
            .filter { it.id in onlyIds }
            .associate { it.id to PermissionRegistry.isGrantedSafe(it, context) }
    }
    val partial = PermissionRegistry.all
        // Only multi-permission runtime groups can be partial; don't pay
        // extra IPC re-checking binary/special permissions here.
        .filter { it.runtimePermissions.size > 1 }
        .filter { onlyIds == null || it.id in onlyIds }
        .filter {
            PermissionRegistry.grantState(it, context) == PermissionGrantState.PARTIAL
        }
        .map { it.id }
        .toSet()
    return PermissionStatuses(
        granted = granted,
        permanentlyDenied = permanentlyDeniedIds(context, granted, onlyIds),
        partiallyGranted = partial,
    )
}

/**
 * Permanently-denied runtime permission ids, optionally limited to [onlyIds]
 * (onboarding only ever asks for microphone + notifications, so it must not
 * pay for a whole-registry read to seed two rows). [granted] may be supplied
 * when the caller already read it; otherwise each candidate is checked.
 */
fun permanentlyDeniedIds(
    context: Context,
    granted: Map<String, Boolean>? = null,
    onlyIds: Set<String>? = null,
): Set<String> {
    val activity = context.findActivity() ?: return emptySet()
    return PermissionRegistry.all
        .filter { perm ->
            perm.kind == PermissionKind.RUNTIME &&
                (onlyIds == null || perm.id in onlyIds) &&
                (granted?.get(perm.id) ?: PermissionRegistry.isGrantedSafe(perm, context)) != true &&
                perm.runtimePermissions.isNotEmpty() &&
                isPermanentlyDenied(
                    granted = false,
                    hasRequestedBefore =
                        PermissionRequestStore.hasRequested(context, perm.id),
                    // Permanently denied only when NO permission in the
                    // group would show rationale any more; if any would,
                    // the dialog can still appear for that one.
                    shouldShowRationale = perm.runtimePermissions.any {
                        runCatching { activity.shouldShowRequestPermissionRationale(it) }
                            .getOrDefault(true)
                    },
                )
        }
        .map { it.id }
        .toSet()
}

/** Unwrap a Compose/service context to its Activity, for rationale checks. */
internal fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? Activity
}
