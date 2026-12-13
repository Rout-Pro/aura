package com.aura.aura_ui.accessibility

import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import com.aura.aura_ui.utils.AgentLogger

class SystemControlsHelper(private val context: Context) {

    private var isFlashlightOn = false

    fun toggleWifi(enable: Boolean?): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                AgentLogger.Auto.d("WiFi toggle requested on Android 10+, opening connectivity panel")
                val intent = Intent(Settings.Panel.ACTION_WIFI)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                // Panel opened for the USER to toggle — WiFi state did not
                // change, and the ack must not claim it did.
                return false
            }

            @Suppress("DEPRECATION")
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            when (enable) {
                true -> wifiManager.isWifiEnabled = true
                false -> wifiManager.isWifiEnabled = false
                null -> wifiManager.isWifiEnabled = !wifiManager.isWifiEnabled
            }
            AgentLogger.Auto.d("WiFi toggled", mapOf("enabled" to (enable?.toString() ?: "toggle")))
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error toggling WiFi", e)
            false
        }
    }

    fun toggleBluetooth(enable: Boolean?): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                AgentLogger.Auto.d("Bluetooth toggle requested on Android 13+, opening bluetooth settings")
                val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return false // settings opened; state unchanged
            }

            @Suppress("DEPRECATION")
            val bluetoothAdapter = BluetoothAdapter.getDefaultAdapter()
            bluetoothAdapter ?: return false

            @Suppress("DEPRECATION")
            when (enable) {
                true -> bluetoothAdapter.enable()
                false -> bluetoothAdapter.disable()
                null -> if (bluetoothAdapter.isEnabled) bluetoothAdapter.disable() else bluetoothAdapter.enable()
            }
            AgentLogger.Auto.d("Bluetooth toggled", mapOf("enabled" to (enable?.toString() ?: "toggle")))
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error toggling Bluetooth", e)
            false
        }
    }

    /**
     * Set the torch explicitly. The old toggle flipped a local flag BEFORE
     * calling setTorchMode on cameraIdList.first() — often the front camera
     * with no flash — so one failure inverted the tracked state forever and
     * "flashlight_on"/"flashlight_off" both toggled. Now: flash-capable
     * camera only, flag flips only after the call succeeds.
     *
     * @return true only when setTorchMode was accepted.
     */
    fun setFlashlight(on: Boolean): Boolean {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cameraManager.setTorchMode(cameraId, on)
            isFlashlightOn = on
            AgentLogger.Auto.d("Flashlight set", mapOf("enabled" to on))
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error setting flashlight", e)
            false
        }
    }

    fun toggleFlashlight(): Boolean = setFlashlight(!isFlashlightOn)

    fun adjustVolume(direction: Int): Boolean {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val stream = AudioManager.STREAM_MUSIC
            val before = audioManager.getStreamVolume(stream)
            audioManager.adjustVolume(direction, AudioManager.FLAG_SHOW_UI)
            val after = audioManager.getStreamVolume(stream)
            // Changed, or already pinned at the limit the direction asks for.
            after != before ||
                (direction == AudioManager.ADJUST_RAISE &&
                    after >= audioManager.getStreamMaxVolume(stream)) ||
                (direction == AudioManager.ADJUST_LOWER && after <= 0) ||
                (direction == AudioManager.ADJUST_MUTE && after == 0) ||
                direction == AudioManager.ADJUST_UNMUTE
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error adjusting volume", e)
            false
        }
    }

    fun adjustBrightness(increase: Boolean): Boolean {
        return try {
            if (!Settings.System.canWrite(context)) return false
            val resolver = context.contentResolver
            val current = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            val delta = if (increase) 32 else -32
            val newValue = (current + delta).coerceIn(10, 255)
            val written = Settings.System.putInt(
                resolver, Settings.System.SCREEN_BRIGHTNESS, newValue,
            )
            written && Settings.System.getInt(
                resolver, Settings.System.SCREEN_BRIGHTNESS, -1,
            ) == newValue
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error adjusting brightness", e)
            false
        }
    }

    fun setDoNotDisturb(enable: Boolean): Boolean {
        return try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (notificationManager.isNotificationPolicyAccessGranted) {
                val filter = if (enable) {
                    NotificationManager.INTERRUPTION_FILTER_NONE
                } else {
                    NotificationManager.INTERRUPTION_FILTER_ALL
                }
                notificationManager.setInterruptionFilter(filter)
                AgentLogger.Auto.d("Do Not Disturb set", mapOf("enabled" to enable))
                notificationManager.currentInterruptionFilter == filter
            } else {
                val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                AgentLogger.Auto.w("DND access not granted, opening settings")
                false // settings opened; DND state unchanged
            }
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error setting Do Not Disturb", e)
            false
        }
    }

    fun toggleDoNotDisturb(): Boolean {
        return try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (notificationManager.isNotificationPolicyAccessGranted) {
                val currentFilter = notificationManager.currentInterruptionFilter
                val isCurrentlyEnabled = currentFilter != NotificationManager.INTERRUPTION_FILTER_ALL
                setDoNotDisturb(!isCurrentlyEnabled)
            } else {
                val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                false
            }
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error toggling Do Not Disturb", e)
            false
        }
    }

    fun setAutoRotate(enable: Boolean): Boolean {
        return try {
            if (!Settings.System.canWrite(context)) return false
            val written = Settings.System.putInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                if (enable) 1 else 0
            )
            AgentLogger.Auto.d("Auto-rotate set", mapOf("enabled" to enable))
            written && Settings.System.getInt(
                context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, -1,
            ) == if (enable) 1 else 0
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error setting auto-rotate", e)
            false
        }
    }

    fun toggleAutoRotate(): Boolean {
        return try {
            val currentValue = Settings.System.getInt(
                context.contentResolver,
                Settings.System.ACCELEROMETER_ROTATION,
                0
            )
            setAutoRotate(currentValue == 0)
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error toggling auto-rotate", e)
            false
        }
    }

    fun openAirplaneModeSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened airplane mode settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening airplane mode settings", e)
            false
        }
    }

    fun openBatterySaverSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened battery saver settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening battery saver settings", e)
            false
        }
    }

    fun openDisplaySettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_DISPLAY_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened display settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening display settings", e)
            false
        }
    }

    fun openLocationSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened location settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening location settings", e)
            false
        }
    }

    fun openMobileDataSettings(): Boolean {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened mobile data settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening mobile data settings", e)
            false
        }
    }

    fun openHotspotSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened hotspot settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening hotspot settings", e)
            false
        }
    }

    fun openNfcSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_NFC_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened NFC settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening NFC settings", e)
            false
        }
    }

    fun openSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened main settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening settings", e)
            false
        }
    }

    fun openWifiSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_WIFI_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened WiFi settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening WiFi settings", e)
            false
        }
    }

    fun openBluetoothSettings(): Boolean {
        return try {
            val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            AgentLogger.Auto.d("Opened Bluetooth settings")
            true
        } catch (e: Exception) {
            AgentLogger.Auto.e("Error opening Bluetooth settings", e)
            false
        }
    }
}
