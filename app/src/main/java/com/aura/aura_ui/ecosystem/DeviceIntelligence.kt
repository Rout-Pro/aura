package com.aura.aura_ui.ecosystem

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.provider.Settings
import com.aura.aura_ui.presentation.permissions.PermissionRegistry

/**
 * Device Intelligence: real on-device facts only — battery, network, storage,
 * permission summary, and (only when the user has granted Usage Access) app
 * usage. No notification access or content is read here, ever.
 */
object DeviceIntelligence {

    data class Snapshot(
        val batteryPercent: Int,
        val isCharging: Boolean,
        val batteryHealth: String,
        val networkLabel: String,
        val isOnline: Boolean,
        val storageFreeBytes: Long,
        val storageTotalBytes: Long,
        val permissionsGranted: Int,
        val permissionsTotal: Int,
        val corePermissionsHealthy: Boolean,
    )

    fun snapshot(context: Context): Snapshot {
        val app = context.applicationContext
        val batteryIntent = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val percent = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val health = when (batteryIntent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            else -> "Unknown"
        }

        val connectivity = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val capabilities = connectivity?.activeNetwork?.let { connectivity.getNetworkCapabilities(it) }
        val online = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val networkLabel = when {
            capabilities == null -> "No network"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Connected"
        }

        val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
        val free = stat?.availableBytes ?: 0L
        val total = stat?.totalBytes ?: 0L

        val all = PermissionRegistry.tier1 + PermissionRegistry.tier2
        val granted = runCatching { all.count { it.isGranted(app) } }.getOrDefault(0)

        return Snapshot(
            batteryPercent = percent,
            isCharging = charging,
            batteryHealth = health,
            networkLabel = networkLabel,
            isOnline = online,
            storageFreeBytes = free,
            storageTotalBytes = total,
            permissionsGranted = granted,
            permissionsTotal = all.size,
            corePermissionsHealthy = runCatching { PermissionRegistry.coreHealthy(app) }
                .getOrDefault(false),
        )
    }

    data class AppUsage(val packageName: String, val appLabel: String, val foregroundMinutes: Long)

    /** True only when the user granted Usage Access in system settings. */
    fun hasUsageAccess(context: Context): Boolean {
        val app = context.applicationContext
        val appOps = app.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = runCatching {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                app.packageName,
            )
        }.getOrDefault(AppOpsManager.MODE_IGNORED)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /** Today's top apps by foreground time, or null without Usage Access. */
    fun topAppsToday(context: Context, limit: Int = 6): List<AppUsage>? {
        val app = context.applicationContext
        if (!hasUsageAccess(app)) return null
        val manager = app.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null
        val now = System.currentTimeMillis()
        // Local midnight, not UTC: "today" must match the user's day.
        val startOfDay = java.time.LocalDate.now()
            .atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        val stats = runCatching {
            manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, startOfDay, now)
        }.getOrNull() ?: return null
        val packageManager = app.packageManager
        return stats
            .filter { it.totalTimeInForeground > 60_000 }
            .sortedByDescending { it.totalTimeInForeground }
            .take(limit)
            .map { stat ->
                val label = runCatching {
                    packageManager.getApplicationLabel(
                        packageManager.getApplicationInfo(stat.packageName, 0),
                    ).toString()
                }.getOrDefault(stat.packageName)
                AppUsage(stat.packageName, label, stat.totalTimeInForeground / 60_000)
            }
    }

    // ── System shortcuts (open the real system pages) ──────────────────────

    fun openSettings(context: Context) = open(context, Intent(Settings.ACTION_SETTINGS))

    fun openBatterySettings(context: Context) =
        open(context, Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))

    fun openStorageSettings(context: Context) =
        open(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))

    fun openAccessibilitySettings(context: Context) =
        open(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    fun openUsageAccessSettings(context: Context) =
        open(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))

    private fun open(context: Context, intent: Intent) {
        runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
