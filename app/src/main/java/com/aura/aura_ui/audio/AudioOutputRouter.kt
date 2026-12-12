package com.aura.aura_ui.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.aura.aura_ui.data.preferences.AudioOutputMode
import com.aura.aura_ui.data.preferences.VoicePreferences

/**
 * Where AURA's voice comes out during a Live conversation.
 *
 * - Why this exists: the Live loop runs in MODE_IN_COMMUNICATION (hardware AEC + barge-in),
 *   and comm audio does NOT follow the media route — Android picks a *communication device*.
 *   The old code always forced the built-in speaker, so with Bluetooth earbuds connected the
 *   voice still came out of the phone. This router picks the best connected device instead:
 *   Bluetooth headset first (its mic then feeds the loop too, via SCO/HFP), then wired/USB,
 *   then the loudspeaker.
 * - Contract: [applyCommRouting] is idempotent and safe to call before every mic start /
 *   playback drain; [clearCommRouting] hands routing back to the system. [startWatching]
 *   re-applies routing when devices connect/disconnect mid-session, so unplugging earbuds
 *   falls back to the speaker instead of stranding audio on a dead device.
 * - The user's Settings choice ([AudioOutputMode.PHONE_SPEAKER]) always wins over Auto.
 * - Media-usage speech (system TTS / Piper) already follows the normal media route
 *   (Bluetooth A2DP when connected); only the comm-mode Live loop needs this.
 */
object AudioOutputRouter {

    private const val TAG = "AudioOutputRouter"

    @Volatile
    private var callback: AudioDeviceCallback? = null

    private fun audioManager(context: Context): AudioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** Put the Live loop on the best output (Bluetooth first in Auto). Returns a short label. */
    fun applyCommRouting(context: Context): String {
        val am = audioManager(context)
        return runCatching {
            if (am.mode != AudioManager.MODE_IN_COMMUNICATION) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
            }
            val label = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                applyCommDeviceS(context, am)
            } else {
                applyCommDeviceLegacy(context, am)
            }
            Log.i(TAG, "comm routing -> $label")
            label
        }.getOrElse {
            Log.w(TAG, "applyCommRouting failed: ${it.message}")
            "Phone speaker"
        }
    }

    /** Hand routing back to Android and leave comm mode. Safe to call when nothing is set. */
    fun clearCommRouting(context: Context) {
        stopWatching(context)
        val am = audioManager(context)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.clearCommunicationDevice()
            } else {
                @Suppress("DEPRECATION")
                run {
                    if (am.isBluetoothScoOn) am.isBluetoothScoOn = false
                    am.stopBluetoothSco()
                    am.isSpeakerphoneOn = false
                }
            }
            am.mode = AudioManager.MODE_NORMAL
        }.onFailure { Log.w(TAG, "clearCommRouting failed: ${it.message}") }
    }

    /**
     * Re-apply routing whenever an audio device appears/disappears (earbuds connected or
     * removed mid-conversation). [onChange] runs after routing is re-applied.
     */
    fun startWatching(context: Context, onChange: () -> Unit = {}) {
        if (callback != null) return
        val app = context.applicationContext
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                applyCommRouting(app); onChange()
            }

            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                applyCommRouting(app); onChange()
            }
        }
        callback = cb
        runCatching {
            audioManager(app).registerAudioDeviceCallback(cb, Handler(Looper.getMainLooper()))
        }.onFailure {
            Log.w(TAG, "registerAudioDeviceCallback failed: ${it.message}")
            callback = null
        }
    }

    fun stopWatching(context: Context) {
        val cb = callback ?: return
        callback = null
        runCatching { audioManager(context).unregisterAudioDeviceCallback(cb) }
    }

    /**
     * Human label for where voice will play right now, for Settings. Bluetooth device names
     * need BLUETOOTH_CONNECT on Android 12+; without it we still report "Bluetooth" rather
     * than crashing or pretending nothing is connected.
     */
    fun currentOutputLabel(context: Context): String {
        if (VoicePreferences.audioOutputMode(context) == AudioOutputMode.PHONE_SPEAKER) {
            return "Phone speaker (chosen in settings)"
        }
        val am = audioManager(context)
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() }
            .getOrDefault(emptyList())
        val bt = outputs.firstOrNull { it.type in BLUETOOTH_TYPES }
        if (bt != null) return deviceName(bt, "Bluetooth")
        val wired = outputs.firstOrNull { it.type in WIRED_TYPES }
        if (wired != null) return deviceName(wired, "Wired headset")
        return "Phone speaker"
    }

    /** True when a Bluetooth audio output is connected (A2DP, SCO or BLE). */
    fun bluetoothConnected(context: Context): Boolean {
        val am = audioManager(context)
        return runCatching {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in BLUETOOTH_TYPES }
        }.getOrDefault(false)
    }

    // ─── API 31+: communication-device API ───────────────────────────────────

    private fun applyCommDeviceS(context: Context, am: AudioManager): String {
        val available = am.availableCommunicationDevices
        val speaker = available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val chosen = if (VoicePreferences.audioOutputMode(context) == AudioOutputMode.PHONE_SPEAKER) {
            speaker
        } else {
            // Bluetooth headset first: output AND mic move to the earbuds (SCO/HFP), which is
            // what the user expects when they connect them. BLE headsets expose the same path.
            available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
                ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_HEADSET }
                ?: available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER }
                ?: available.firstOrNull { it.type in WIRED_TYPES }
                ?: speaker
        }
        if (chosen != null && am.communicationDevice?.id != chosen.id) {
            am.setCommunicationDevice(chosen)
        }
        return chosen?.let { deviceName(it, labelFor(it.type)) } ?: "Phone speaker"
    }

    // ─── Pre-31: SCO + speakerphone flags ────────────────────────────────────

    @Suppress("DEPRECATION")
    private fun applyCommDeviceLegacy(context: Context, am: AudioManager): String {
        val wantBluetooth =
            VoicePreferences.audioOutputMode(context) == AudioOutputMode.AUTO &&
                bluetoothConnected(context) &&
                am.isBluetoothScoAvailableOffCall
        if (wantBluetooth) {
            if (!am.isBluetoothScoOn) {
                am.startBluetoothSco()
                am.isBluetoothScoOn = true
            }
            if (am.isSpeakerphoneOn) am.isSpeakerphoneOn = false
            return "Bluetooth"
        }
        if (am.isBluetoothScoOn) {
            am.isBluetoothScoOn = false
            am.stopBluetoothSco()
        }
        if (!am.isSpeakerphoneOn) am.isSpeakerphoneOn = true
        return "Phone speaker"
    }

    private fun deviceName(device: AudioDeviceInfo, fallback: String): String =
        runCatching { device.productName?.toString()?.takeIf { it.isNotBlank() } }
            .getOrNull() ?: fallback

    private fun labelFor(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth"
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET -> "Wired headset"
        else -> "Phone speaker"
    }

    private val BLUETOOTH_TYPES = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
        AudioDeviceInfo.TYPE_BLE_BROADCAST,
    )

    private val WIRED_TYPES = setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE,
    )
}
