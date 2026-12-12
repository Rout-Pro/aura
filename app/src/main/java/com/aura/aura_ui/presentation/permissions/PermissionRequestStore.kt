package com.aura.aura_ui.presentation.permissions

import android.content.Context

// ============================================================================
// PERMISSION REQUEST STORE — remembers which runtime permissions AURA has
// already asked for, so a denial can be classified honestly.
//
// Android gives no direct "permanently denied" flag: it is inferred from
// "we asked before" + shouldShowRequestPermissionRationale() == false.
// Without the persisted "asked before" half, a first-ever denial and a
// permanent denial look identical after process death (common while the
// user is away in system settings), and the UI would either re-request a
// dialog that never appears or send a first-time user to Settings.
// ============================================================================

object PermissionRequestStore {

    private const val PREFS_NAME = "aura_permission_requests"
    private const val KEY_PREFIX = "requested_"

    /** Record that the system dialog for [permissionId] is about to be shown. */
    fun markRequested(context: Context, permissionId: String) {
        prefs(context).edit().putBoolean(KEY_PREFIX + permissionId, true).apply()
    }

    fun hasRequested(context: Context, permissionId: String): Boolean =
        prefs(context).getBoolean(KEY_PREFIX + permissionId, false)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
