package com.aura.aura_ui.automation.registry

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.aura.aura_ui.utils.AgentLogger

/**
 * Keeps the app registry honest across installs and uninstalls.
 *
 * The registry caches its launcher scan for minutes; without this, an app
 * installed a moment ago reads as "not installed" and an uninstalled app
 * still resolves (then fails to launch, confusingly). PACKAGE_ADDED /
 * REMOVED / REPLACED are protected system broadcasts — only the OS can send
 * them — so the receiver needs no permission and trusts no other sender.
 * It does the minimum: drop the cache. The next resolve rescans.
 */
class AppPackageChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_PACKAGE_ADDED,
            Intent.ACTION_PACKAGE_REMOVED,
            Intent.ACTION_PACKAGE_REPLACED,
            -> {
                AgentLogger.Auto.d(
                    "App registry invalidated: ${intent.action} ${intent.dataString}",
                )
                AppCapabilityRegistry.shared(context).invalidate()
            }
        }
    }
}
