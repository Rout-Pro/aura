package com.aura.aura_ui.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.aura.aura_ui.data.preferences.AudioOutputMode
import com.aura.aura_ui.data.preferences.VoicePreferences

/**
 * Where AURA's voice comes out during a Live conversation, and how it stays there.
 *
 * - Why this exists: the Live loop runs in MODE_IN_COMMUNICATION (hardware AEC + barge-in),
 *   and comm audio does NOT follow the media route — Android picks a *communication device*.
 *   The old code always forced the built-in speaker, so with Bluetooth earbuds connected the
 *   voice still came out of the phone. This router picks the best connected device instead:
 *   Bluetooth headset first (its mic then feeds the loop too, via SCO/HFP), then wired/USB,
 *   then the loudspeaker. The user's Settings choice ([AudioOutputMode.PHONE_SPEAKER])
 *   always wins over Auto.
 *
 * - STABILITY (the "awaaz kat jaati hai, phir wapas aati hai" fix). The first version
 *   re-applied routing synchronously on EVERY audio-device added/removed callback and
 *   trusted each snapshot completely. Bringing SCO up is itself a burst of device events
 *   (SCO appears, A2DP suspends, BLE endpoints come and go), and mid-negotiation
 *   `availableCommunicationDevices` can transiently omit the headset — so the router fell
 *   back to the speaker, which tore SCO down; the headset reappeared, the router switched
 *   back, SCO renegotiated (a second or more of silence), and the cycle repeated. Rules now:
 *   1. Device callbacks are debounced/coalesced and irrelevant device types are ignored;
 *      routing is re-evaluated once the burst settles, not per event.
 *   2. Stickiness: a Bluetooth/wired communication device that is still available is kept,
 *      even if a "better" one appears — SCO↔BLE upgrades mid-session are renegotiations.
 *   3. Hysteresis: a headset vanishing from one snapshot never drops us to the speaker.
 *      While any Bluetooth output is still connected we hold the current route for a grace
 *      window and re-check; only a headset that stays gone earns the speaker fallback.
 *   4. `setCommunicationDevice` is only called for an actual change, its result is checked,
 *      and a refused device is not retried in a tight loop (e.g. no BLUETOOTH_CONNECT).
 *   5. Audio focus (voice-communication, transient) is taken once and held for the whole
 *      session. Without it another app's sound — or our own media-usage TTS — could move
 *      the comm device / force an A2DP↔SCO profile switch on the earbuds mid-sentence.
 *      Focus LOSS never tears routing down (that would flap); focus GAIN re-asserts it once.
 *   6. Pre-31 SCO is a state machine (off/connecting/on) driven by the SCO state broadcast:
 *      `startBluetoothSco` is asynchronous, so it is never re-issued while a connect is in
 *      flight, and a transient disappearance does not stop SCO inside the grace window.
 *
 * - Contract: [applyCommRouting] is idempotent and safe to call before every mic start /
 *   playback drain; [clearCommRouting] hands routing back to the system (session end only —
 *   calling it mid-session is exactly the mode flip this class exists to prevent).
 * - Media-usage speech (system TTS / Piper) normally follows the media route (Bluetooth
 *   A2DP). DURING a comm session that would fight the SCO link, so those paths ask
 *   [speechUsage] and speak as voice-communication while a session is live.
 */
object AudioOutputRouter {

    private const val TAG = "AudioOutputRouter"

    /** Coalesce the burst of device events SCO negotiation produces into one re-evaluation. */
    private const val DEVICE_EVENT_DEBOUNCE_MS = 600L

    /** How long a headset may be missing from snapshots before we accept it is really gone. */
    private const val BT_MISSING_GRACE_MS = 3_000L

    /** A device `setCommunicationDevice` refused is not retried inside this window. */
    private const val SET_DEVICE_FAIL_BACKOFF_MS = 5_000L

    /** Focus re-requests (when not granted) are throttled to this interval. */
    private const val FOCUS_RETRY_MS = 5_000L

    /** Legacy SCO connect that takes longer than this is restarted (bounded, see below). */
    private const val SCO_CONNECT_TIMEOUT_MS = 6_000L
    private const val SCO_MAX_RESTARTS = 2

    /** Legacy SCO restarts are never issued more often than this. */
    private const val SCO_MIN_RESTART_INTERVAL_MS = 4_000L

    private val lock = Any()
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var sessionActive = false

    // Everything below is guarded by [lock] (the focus/SCO callbacks re-enter through it).
    private var appContext: Context? = null
    private var callback: AudioDeviceCallback? = null
    private var onDevicesChanged: (() -> Unit)? = null
    private var pendingRecheck: Runnable? = null

    private var lastChosenDeviceId = -1
    private var lastChosenType = -1
    private var btMissingSinceMs = 0L
    private var failedDeviceId = -1
    private var failedAtMs = 0L

    private var focusRequest: AudioFocusRequest? = null
    private var focusHeld = false
    private var lastFocusRequestMs = 0L

    private enum class ScoState { OFF, CONNECTING, ON }
    private var scoState = ScoState.OFF
    private var scoReceiver: BroadcastReceiver? = null
    private var scoConnectStartedMs = 0L
    private var scoLastStartMs = 0L
    private var scoRestarts = 0

    private fun audioManager(context: Context): AudioManager =
        context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    /** True between the first [applyCommRouting] of a session and [clearCommRouting]. */
    fun isCommSessionActive(): Boolean = sessionActive

    /**
     * Usage for spoken replies (system TTS / Piper). Media normally — full band, media
     * volume, follows A2DP. Voice-communication while a Live session owns the route, so a
     * TTS line spoken mid-session rides the same SCO device instead of forcing the earbuds
     * to switch profiles (A2DP↔SCO), which is heard as the voice cutting out and returning.
     */
    fun speechUsage(): Int =
        if (sessionActive) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA

    /** Put the Live loop on the best output (Bluetooth first in Auto). Returns a short label. */
    fun applyCommRouting(context: Context): String = synchronized(lock) {
        sessionActive = true
        appContext = context.applicationContext
        runCatching {
            val am = audioManager(context)
            ensureAudioFocusLocked(context, am)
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
            // Includes SecurityException without BLUETOOTH_CONNECT: routing stays wherever
            // the system put it, the session carries on, nothing crashes.
            Log.w(TAG, "applyCommRouting failed: ${it.message}")
            "Phone speaker"
        }
    }

    /** Hand routing back to Android and leave comm mode. Session end only. */
    fun clearCommRouting(context: Context) {
        synchronized(lock) {
            sessionActive = false
            cancelPendingRecheckLocked()
            stopWatchingLocked(context)
            val am = audioManager(context)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    am.clearCommunicationDevice()
                } else {
                    stopScoLocked(context, am)
                    @Suppress("DEPRECATION")
                    if (am.isSpeakerphoneOn) am.isSpeakerphoneOn = false
                }
                // Only leave a mode WE set. Stomping MODE_IN_CALL (a real phone call took
                // over) or another app's comm mode would break their audio, not ours.
                if (am.mode == AudioManager.MODE_IN_COMMUNICATION) {
                    am.mode = AudioManager.MODE_NORMAL
                }
            }.onFailure { Log.w(TAG, "clearCommRouting failed: ${it.message}") }
            abandonAudioFocusLocked(am)
            lastChosenDeviceId = -1
            lastChosenType = -1
            btMissingSinceMs = 0L
            failedDeviceId = -1
            scoRestarts = 0
        }
    }

    /**
     * Re-evaluate routing when devices connect/disconnect mid-session (earbuds put in or
     * taken out). Events are filtered to types that can change the decision and debounced:
     * SCO negotiation fires a burst of added/removed events, and reacting to each one is
     * what used to flip the route speaker↔Bluetooth and chop the voice. [onChange] runs
     * after the settled re-evaluation.
     */
    fun startWatching(context: Context, onChange: () -> Unit = {}) {
        synchronized(lock) {
            appContext = context.applicationContext
            onDevicesChanged = onChange
            if (callback != null) return
            val app = context.applicationContext
            val cb = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                    if (added.any { it.type in RELEVANT_TYPES }) scheduleRecheck(app)
                }

                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) {
                    if (removed.any { it.type in RELEVANT_TYPES }) scheduleRecheck(app)
                }
            }
            callback = cb
            runCatching {
                audioManager(app).registerAudioDeviceCallback(cb, handler)
            }.onFailure {
                Log.w(TAG, "registerAudioDeviceCallback failed: ${it.message}")
                callback = null
            }
        }
    }

    fun stopWatching(context: Context) {
        synchronized(lock) { stopWatchingLocked(context) }
    }

    private fun stopWatchingLocked(context: Context) {
        val cb = callback ?: return
        callback = null
        onDevicesChanged = null
        runCatching { audioManager(context).unregisterAudioDeviceCallback(cb) }
    }

    /** Debounced, coalesced re-evaluation after device churn settles. */
    private fun scheduleRecheck(context: Context) {
        synchronized(lock) {
            if (!sessionActive) return
            cancelPendingRecheckLocked()
            val runnable = Runnable {
                synchronized(lock) { pendingRecheck = null }
                if (!sessionActive) return@Runnable
                applyCommRouting(context)
                synchronized(lock) { onDevicesChanged }?.invoke()
            }
            pendingRecheck = runnable
            handler.postDelayed(runnable, DEVICE_EVENT_DEBOUNCE_MS)
        }
    }

    /** One-shot re-check after [delayMs] (hysteresis expiry, SCO timeout) — same coalescing. */
    private fun scheduleRecheckAfterLocked(context: Context, delayMs: Long) {
        if (!sessionActive) return
        cancelPendingRecheckLocked()
        val runnable = Runnable {
            synchronized(lock) { pendingRecheck = null }
            if (sessionActive) applyCommRouting(context)
        }
        pendingRecheck = runnable
        handler.postDelayed(runnable, delayMs.coerceAtLeast(50L))
    }

    private fun cancelPendingRecheckLocked() {
        pendingRecheck?.let { handler.removeCallbacks(it) }
        pendingRecheck = null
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
    fun bluetoothConnected(context: Context): Boolean =
        bluetoothConnected(audioManager(context))

    private fun bluetoothConnected(am: AudioManager): Boolean = runCatching {
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in BLUETOOTH_TYPES }
    }.getOrDefault(false)

    // ─── Audio focus: taken once, held for the session ───────────────────────

    private fun ensureAudioFocusLocked(context: Context, am: AudioManager) {
        if (focusHeld) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastFocusRequestMs < FOCUS_RETRY_MS) return
        lastFocusRequestMs = now
        val app = context.applicationContext
        val request = focusRequest ?: AudioFocusRequest.Builder(
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT,
        )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener({ change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        synchronized(lock) { focusHeld = true }
                        // Something else held focus and may have moved the comm device.
                        // Re-assert ONCE, debounced — never flip routing on the loss itself.
                        Log.i(TAG, "audio focus regained — re-asserting routing")
                        scheduleRecheck(app)
                    }
                    AudioManager.AUDIOFOCUS_LOSS,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
                    -> {
                        // A call / another assistant took over. Do NOT clear routing or
                        // leave comm mode here: tearing down and rebuilding on every
                        // transient loss is itself a dropout. The system owns the route
                        // until focus returns; the session resumes on GAIN.
                        synchronized(lock) { focusHeld = false }
                        Log.i(TAG, "audio focus lost ($change) — holding routing, waiting for gain")
                    }
                }
            }, handler)
            .build()
            .also { focusRequest = it }
        val result = runCatching { am.requestAudioFocus(request) }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        Log.i(TAG, "audio focus request -> $result (held=$focusHeld)")
    }

    private fun abandonAudioFocusLocked(am: AudioManager) {
        val request = focusRequest ?: return
        focusRequest = null
        focusHeld = false
        runCatching { am.abandonAudioFocusRequest(request) }
    }

    // ─── API 31+: communication-device API ───────────────────────────────────

    private fun applyCommDeviceS(context: Context, am: AudioManager): String {
        val available = am.availableCommunicationDevices
        val speaker = available.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val current = runCatching { am.communicationDevice }.getOrNull()

        if (VoicePreferences.audioOutputMode(context) == AudioOutputMode.PHONE_SPEAKER) {
            btMissingSinceMs = 0L
            setCommDeviceLocked(am, speaker)
            return "Phone speaker"
        }

        // Stickiness first: the headset we are already on (Bluetooth or wired) is still
        // available — stay on it. Switching to a nominally "better" endpoint that just
        // appeared (SCO vs BLE) renegotiates the link and chops the voice mid-sentence.
        if (current != null &&
            (current.type in COMM_BLUETOOTH_TYPES || current.type in WIRED_TYPES) &&
            available.any { it.id == current.id }
        ) {
            btMissingSinceMs = 0L
            lastChosenDeviceId = current.id
            lastChosenType = current.type
            return deviceName(current, labelFor(current.type))
        }

        val headset = COMM_BLUETOOTH_PREFERENCE.firstNotNullOfOrNull { type ->
            available.firstOrNull { it.type == type }
        } ?: available.firstOrNull { it.type in WIRED_TYPES }

        if (headset != null) {
            btMissingSinceMs = 0L
            setCommDeviceLocked(am, headset)
            return deviceName(headset, labelFor(headset.type))
        }

        // No headset in the comm-device snapshot. If a Bluetooth output is still connected
        // (A2DP/BLE visible in the output list), the headset has not gone anywhere — the
        // comm list is transiently incomplete while SCO negotiates. Hold the current route
        // for the grace window instead of dropping to the speaker and killing SCO.
        val wasOnBluetooth = lastChosenType in COMM_BLUETOOTH_TYPES ||
            (current?.type ?: -1) in COMM_BLUETOOTH_TYPES
        if (wasOnBluetooth && bluetoothConnected(am)) {
            val now = SystemClock.elapsedRealtime()
            if (btMissingSinceMs == 0L) btMissingSinceMs = now
            val missingFor = now - btMissingSinceMs
            if (missingFor < BT_MISSING_GRACE_MS) {
                Log.i(TAG, "headset missing from comm snapshot (${missingFor}ms) — holding route")
                scheduleRecheckAfterLocked(context, BT_MISSING_GRACE_MS - missingFor + 100L)
                return current?.let { deviceName(it, labelFor(it.type)) } ?: "Bluetooth"
            }
            Log.i(TAG, "headset still gone after ${missingFor}ms — falling back to speaker")
        }

        btMissingSinceMs = 0L
        setCommDeviceLocked(am, speaker)
        return "Phone speaker"
    }

    /**
     * The only place `setCommunicationDevice` is called. No-op when already on [device];
     * a refusal (false / SecurityException, e.g. BLUETOOTH_CONNECT not granted) is recorded
     * and not retried inside the backoff window, so a permission problem cannot turn into a
     * per-callback retry storm that keeps disturbing the route.
     */
    private fun setCommDeviceLocked(am: AudioManager, device: AudioDeviceInfo?) {
        if (device == null) return
        if (runCatching { am.communicationDevice?.id }.getOrNull() == device.id) {
            lastChosenDeviceId = device.id
            lastChosenType = device.type
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (device.id == failedDeviceId && now - failedAtMs < SET_DEVICE_FAIL_BACKOFF_MS) {
            Log.d(TAG, "setCommunicationDevice(${device.type}) in fail backoff — skipping")
            return
        }
        val ok = runCatching { am.setCommunicationDevice(device) }
            .onFailure { Log.w(TAG, "setCommunicationDevice failed: ${it.message}") }
            .getOrDefault(false)
        if (ok) {
            lastChosenDeviceId = device.id
            lastChosenType = device.type
            failedDeviceId = -1
            Log.i(TAG, "communication device -> type=${device.type} id=${device.id}")
        } else {
            failedDeviceId = device.id
            failedAtMs = now
            Log.w(TAG, "setCommunicationDevice refused type=${device.type} — backing off")
        }
    }

    // ─── Pre-31: SCO + speakerphone flags ────────────────────────────────────

    @Suppress("DEPRECATION")
    private fun applyCommDeviceLegacy(context: Context, am: AudioManager): String {
        val wantBluetooth =
            VoicePreferences.audioOutputMode(context) == AudioOutputMode.AUTO &&
                am.isBluetoothScoAvailableOffCall

        if (wantBluetooth && bluetoothConnected(am)) {
            btMissingSinceMs = 0L
            if (am.isSpeakerphoneOn) am.isSpeakerphoneOn = false
            when (scoState) {
                ScoState.ON -> Unit // already on the headset — touch nothing
                ScoState.CONNECTING -> {
                    // startBluetoothSco is asynchronous and can take seconds. Re-issuing it
                    // (the old code did, on every callback where isBluetoothScoOn still read
                    // false) restarts negotiation and the voice never settles.
                    val waited = SystemClock.elapsedRealtime() - scoConnectStartedMs
                    if (waited > SCO_CONNECT_TIMEOUT_MS && scoRestarts < SCO_MAX_RESTARTS) {
                        Log.w(TAG, "SCO connect timed out (${waited}ms) — restarting once")
                        scoRestarts++
                        stopScoLocked(context, am)
                        startScoLocked(context, am)
                    } else {
                        scheduleRecheckAfterLocked(context, SCO_CONNECT_TIMEOUT_MS)
                    }
                }
                ScoState.OFF -> startScoLocked(context, am)
            }
            return "Bluetooth"
        }

        // Bluetooth not (or no longer) visible. Inside the grace window keep SCO up: a
        // transient disappearance during negotiation must not stop SCO + flip to speaker.
        if (wantBluetooth && scoState != ScoState.OFF) {
            val now = SystemClock.elapsedRealtime()
            if (btMissingSinceMs == 0L) btMissingSinceMs = now
            val missingFor = now - btMissingSinceMs
            if (missingFor < BT_MISSING_GRACE_MS) {
                scheduleRecheckAfterLocked(context, BT_MISSING_GRACE_MS - missingFor + 100L)
                return "Bluetooth"
            }
        }

        btMissingSinceMs = 0L
        if (scoState != ScoState.OFF) stopScoLocked(context, am)
        if (!am.isSpeakerphoneOn) am.isSpeakerphoneOn = true
        lastChosenType = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        return "Phone speaker"
    }

    @Suppress("DEPRECATION")
    private fun startScoLocked(context: Context, am: AudioManager) {
        val now = SystemClock.elapsedRealtime()
        val sinceLast = now - scoLastStartMs
        if (scoLastStartMs != 0L && sinceLast < SCO_MIN_RESTART_INTERVAL_MS) {
            Log.i(TAG, "SCO restart throttled (${sinceLast}ms since last start)")
            scheduleRecheckAfterLocked(context, SCO_MIN_RESTART_INTERVAL_MS - sinceLast + 100L)
            return
        }
        registerScoReceiverLocked(context)
        runCatching {
            am.startBluetoothSco()
            am.isBluetoothScoOn = true
        }.onFailure { Log.w(TAG, "startBluetoothSco failed: ${it.message}") }
        scoState = ScoState.CONNECTING
        scoConnectStartedMs = now
        scoLastStartMs = now
        lastChosenType = AudioDeviceInfo.TYPE_BLUETOOTH_SCO
        // If neither CONNECTED nor DISCONNECTED ever arrives, the timeout path re-checks.
        scheduleRecheckAfterLocked(context, SCO_CONNECT_TIMEOUT_MS + 100L)
        Log.i(TAG, "SCO connect started")
    }

    @Suppress("DEPRECATION")
    private fun stopScoLocked(context: Context, am: AudioManager) {
        unregisterScoReceiverLocked(context)
        runCatching {
            if (am.isBluetoothScoOn) am.isBluetoothScoOn = false
            am.stopBluetoothSco()
        }.onFailure { Log.w(TAG, "stopBluetoothSco failed: ${it.message}") }
        scoState = ScoState.OFF
    }

    private fun registerScoReceiverLocked(context: Context) {
        if (scoReceiver != null) return
        val app = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != AudioManager.ACTION_SCO_AUDIO_STATE_CHANGED) return
                val state = intent.getIntExtra(
                    AudioManager.EXTRA_SCO_AUDIO_STATE,
                    AudioManager.SCO_AUDIO_STATE_ERROR,
                )
                synchronized(lock) {
                    when (state) {
                        AudioManager.SCO_AUDIO_STATE_CONNECTED -> {
                            scoState = ScoState.ON
                            scoRestarts = 0
                            Log.i(TAG, "SCO connected")
                        }
                        AudioManager.SCO_AUDIO_STATE_DISCONNECTED,
                        AudioManager.SCO_AUDIO_STATE_ERROR,
                        -> {
                            if (scoState != ScoState.OFF) {
                                scoState = ScoState.OFF
                                Log.w(TAG, "SCO disconnected (state=$state)")
                                // Do not restart inline — that is the flap. The debounced
                                // re-evaluation decides, with restart throttling applied.
                                if (sessionActive) scheduleRecheck(app)
                            }
                        }
                        else -> Unit // CONNECTING: wait, touch nothing
                    }
                }
            }
        }
        scoReceiver = receiver
        runCatching {
            app.registerReceiver(
                receiver,
                IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_CHANGED),
            )
        }.onFailure {
            Log.w(TAG, "SCO receiver registration failed: ${it.message}")
            scoReceiver = null
        }
    }

    private fun unregisterScoReceiverLocked(context: Context) {
        val receiver = scoReceiver ?: return
        scoReceiver = null
        runCatching { context.applicationContext.unregisterReceiver(receiver) }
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

    /** Preference order when picking a headset from scratch (stickiness overrides this). */
    private val COMM_BLUETOOTH_PREFERENCE = listOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER,
    )

    private val COMM_BLUETOOTH_TYPES = COMM_BLUETOOTH_PREFERENCE.toSet()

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

    /** Device types whose arrival/removal can change the routing decision. */
    private val RELEVANT_TYPES =
        BLUETOOTH_TYPES + WIRED_TYPES + AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
}
