package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Device Intelligence dashboard: real battery / network / storage /
 * permission data, app usage only with Usage Access, and shortcuts into
 * the real system settings pages. No notification access or content.
 */
@Composable
fun DeviceIntelligenceScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var snapshot by remember { mutableStateOf<DeviceIntelligence.Snapshot?>(null) }
    var topApps by remember { mutableStateOf<List<DeviceIntelligence.AppUsage>?>(null) }
    var usageChecked by remember { mutableStateOf(false) }

    LaunchedEffect(refresh) {
        withContext(Dispatchers.IO) {
            snapshot = DeviceIntelligence.snapshot(context)
            topApps = DeviceIntelligence.topAppsToday(context)
            usageChecked = true
        }
    }

    EcoScreen(
        title = "Device Intelligence",
        subtitle = "Real device facts — nothing guessed.",
        onBack = onBack,
    ) {
        val device = snapshot
        if (device == null) {
            item { EcoCard { EcoBody("Reading device status…", dim = true) } }
        } else {
            item {
                EcoCard {
                    Column {
                        Row {
                            Column(modifier = Modifier.weight(1f)) {
                                EcoTitle("Battery")
                                EcoBody(
                                    if (device.batteryPercent >= 0) {
                                        "${device.batteryPercent}% · " +
                                            if (device.isCharging) "charging" else "not charging"
                                    } else {
                                        "Battery level unavailable"
                                    },
                                    dim = true,
                                )
                                EcoBody("Health: ${device.batteryHealth}", dim = true)
                            }
                            EcoStatusPill(
                                label = when {
                                    device.batteryPercent < 0 -> "UNKNOWN"
                                    device.batteryPercent >= 20 -> "OK"
                                    else -> "LOW"
                                },
                                ready = device.batteryPercent >= 20,
                            )
                        }
                        if (device.batteryPercent >= 0) {
                            Spacer(Modifier.height(10.dp))
                            EcoProgressBar(device.batteryPercent / 100f)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            item {
                EcoCard {
                    Column {
                        Row {
                            Column(modifier = Modifier.weight(1f)) {
                                EcoTitle("Network")
                                EcoBody(device.networkLabel, dim = true)
                            }
                            EcoStatusPill(
                                label = if (device.isOnline) "ONLINE" else "OFFLINE",
                                ready = device.isOnline,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            item {
                EcoCard {
                    Column {
                        EcoTitle("Storage")
                        Spacer(Modifier.height(6.dp))
                        val used = (device.storageTotalBytes - device.storageFreeBytes)
                            .coerceAtLeast(0)
                        EcoBody(
                            "${EcosystemLogic.formatBytes(device.storageFreeBytes)} free of " +
                                EcosystemLogic.formatBytes(device.storageTotalBytes),
                            dim = true,
                        )
                        if (device.storageTotalBytes > 0) {
                            Spacer(Modifier.height(10.dp))
                            EcoProgressBar(
                                used.toFloat() / device.storageTotalBytes.toFloat(),
                            )
                            Spacer(Modifier.height(4.dp))
                            EcoBody(
                                "${EcosystemLogic.formatBytes(used)} used",
                                dim = true,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            item {
                EcoCard {
                    Column {
                        Row {
                            Column(modifier = Modifier.weight(1f)) {
                                EcoTitle("Permissions")
                                EcoBody(
                                    "${device.permissionsGranted} of ${device.permissionsTotal} granted · " +
                                        if (device.corePermissionsHealthy) {
                                            "core permissions healthy"
                                        } else {
                                            "some core permissions missing"
                                        },
                                    dim = true,
                                )
                            }
                            EcoStatusPill(
                                label = if (device.corePermissionsHealthy) "HEALTHY" else "CHECK",
                                ready = device.corePermissionsHealthy,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        EcoButton("Open permissions", onClick = onOpenPermissions)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }

        item { EcoSectionLabel("App usage today") }
        item {
            EcoCard {
                Column {
                    val apps = topApps
                    when {
                        !usageChecked -> EcoBody("Checking usage access…", dim = true)
                        apps == null -> {
                            EcoBody(
                                "App usage is shown only if you grant Usage Access. " +
                                    "Iris does not read it without your permission.",
                                dim = true,
                            )
                            Spacer(Modifier.height(12.dp))
                            EcoButton("Open Usage Access settings") {
                                DeviceIntelligence.openUsageAccessSettings(context)
                            }
                        }
                        apps.isEmpty() -> EcoBody(
                            "No app usage recorded yet today.",
                            dim = true,
                        )
                        else -> apps.forEach { app ->
                            Row {
                                EcoBody(app.appLabel, modifier = Modifier.weight(1f))
                                EcoBody("${app.foregroundMinutes} min", dim = true)
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }
        }

        item { EcoSectionLabel("System shortcuts") }
        item {
            EcoCard {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoButton("Settings") { DeviceIntelligence.openSettings(context) }
                        EcoButton("Battery") { DeviceIntelligence.openBatterySettings(context) }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoButton("Storage") { DeviceIntelligence.openStorageSettings(context) }
                        EcoButton("Accessibility") {
                            DeviceIntelligence.openAccessibilitySettings(context)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    EcoButton("Refresh") { refresh++ }
                }
            }
        }
    }
}

@Composable
private fun EcoProgressBar(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(LiquidGlass.Fill),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(LiquidGlass.AccentGreen),
        )
    }
}
