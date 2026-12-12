package com.aura.aura_ui.sms

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony

/**
 * Runtime permissions + the optional "make this the default SMS app" request.
 *
 * Being the default SMS app is not required for SMS_RECEIVED, but several OEM
 * builds only deliver it reliably to the default handler, so the app should
 * offer the switch.
 */
object SmsPermissions {

    const val REQUEST_CODE_SMS = 4242
    const val REQUEST_CODE_DEFAULT_SMS = 4243

    fun required(): List<String> {
        val list = mutableListOf(
            Manifest.permission.SEND_SMS,
            Manifest.permission.RECEIVE_SMS,
            Manifest.permission.READ_SMS
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        return list
    }

    fun missing(context: Context): List<String> {
        val out = ArrayList<String>()
        for (permission in required()) {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                out.add(permission)
            }
        }
        return out
    }

    fun hasAll(context: Context): Boolean = missing(context).isEmpty()

    fun hasSmsPermissions(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED &&
            context.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED

    fun request(activity: Activity, requestCode: Int = REQUEST_CODE_SMS) {
        val missing = missing(activity)
        if (missing.isEmpty()) return
        activity.requestPermissions(missing.toTypedArray(), requestCode)
    }

    fun isDefaultSmsApp(context: Context): Boolean {
        val current = Telephony.Sms.getDefaultSmsPackage(context)
        return current != null && current == context.packageName
    }

    /** Asks the user to make this app the default SMS handler. */
    fun requestDefaultSmsRole(activity: Activity) {
        if (isDefaultSmsApp(activity)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = activity.getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS) && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                    activity.startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS), REQUEST_CODE_DEFAULT_SMS)
                    return
                }
            } catch (t: Throwable) {
                // fall through to the legacy intent
            }
        }
        try {
            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
                .putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, activity.packageName)
            activity.startActivity(intent)
        } catch (t: Throwable) {
            // No settings screen available on this build; ignore.
        }
    }

    /** Human readable summary for a settings screen. */
    fun describe(context: Context): String = buildString {
        append("SEND_SMS: ").append(granted(context, Manifest.permission.SEND_SMS)).append('\n')
        append("RECEIVE_SMS: ").append(granted(context, Manifest.permission.RECEIVE_SMS)).append('\n')
        append("READ_SMS: ").append(granted(context, Manifest.permission.READ_SMS)).append('\n')
        append("Default SMS app: ").append(if (isDefaultSmsApp(context)) "yes" else "no")
    }

    private fun granted(context: Context, permission: String): String =
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) "granted" else "missing"
}
