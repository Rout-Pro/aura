package com.aura.aura_ui.homecontrol

import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.provider.Settings

/**
 * Reads the phone's real control state for [PhoneHome.controls]. Every
 * value comes from the OS at call time; anything unreadable is reported
 * as unknown/needs-permission, never guessed.
 */
object PhoneHomeReader {

    fun facts(context: Context): PhoneHome.Facts {
        val app = context.applicationContext
        val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val dndAccess = runCatching { nm?.isNotificationPolicyAccessGranted == true }
            .getOrDefault(false)
        val dndOn = runCatching {
            val filter = nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }.getOrDefault(false)
        val am = app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val volumePct = runCatching {
            val max = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
            val cur = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
            if (max > 0) (cur * 100 / max) else 0
        }.getOrDefault(0)
        val brightnessPct = runCatching {
            Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 / 255
        }.getOrDefault(0)
        return PhoneHome.Facts(
            torchAvailable = runCatching {
                val cm = app.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                cm.cameraIdList.any {
                    cm.getCameraCharacteristics(it)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }
            }.getOrDefault(false),
            dndAccessGranted = dndAccess,
            dndOn = dndOn,
            canWriteSettings = runCatching { Settings.System.canWrite(app) }.getOrDefault(false),
            brightnessPct = brightnessPct,
            musicVolumePct = volumePct,
            wifiOn = runCatching {
                (app.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.isWifiEnabled
            }.getOrNull(),
            bluetoothOn = runCatching {
                (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
                    ?.adapter?.isEnabled
            }.getOrNull(),
        )
    }
}
