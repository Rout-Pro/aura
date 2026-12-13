package com.aura.aura_ui.voice.neural

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.aura.aura_ui.audio.AudioOutputRouter

/**
 * One speech utterance's claim on the audio output (Iris v21): audio focus,
 * headphone-unplug ("becoming noisy") and phone-call interruption, in one
 * lifecycle the caller cannot half-close.
 *
 * Usage: create per utterance (or reuse after [stop]), [start] before the
 * first sample, [stop] when speech ends for any reason. [start]/[stop] are
 * idempotent and the session is reusable after [stop]. Only the application
 * context is held, so a forgotten session cannot leak an Activity; and when
 * a stop-worthy event fires the session cleans itself up *before* invoking
 * [Listener.onStop], so even a caller that ignores the callback leaks
 * nothing (its later [stop] is a no-op). All listener callbacks run on the
 * main thread.
 *
 * Focus: `AUDIOFOCUS_GAIN_TRANSIENT` with speech attributes — [usage]
 * defaults to [AudioOutputRouter.speechUsage] so the focus claim matches
 * where the audio actually plays (media normally, voice-communication
 * during a Live session); pass `USAGE_ALARM` for loud/remote-SAY speech.
 * `setWillPauseWhenDucked(false)`: the system does not duck us itself, the
 * caller decides what ducking means (lower gain, keep talking).
 * Mapping: `LOSS_TRANSIENT_CAN_DUCK` and `LOSS_TRANSIENT` → [Listener.onDuck]
 * (once, until focus returns), `GAIN` after a duck → [Listener.onUnduck],
 * `LOSS` → [Listener.onStop] with [StopReason.FOCUS_LOST].
 *
 * Phone calls without `READ_PHONE_STATE`: `TelephonyCallback` needs that
 * permission, so call state is read from `AudioManager.mode` instead, which
 * needs none — `MODE_RINGTONE` / `MODE_IN_CALL` mean a telecom call owns
 * the audio. API 31+ uses `OnModeChangedListener`; older versions poll the
 * mode once a second for the life of the utterance. `MODE_IN_COMMUNICATION`
 * is deliberately *not* a stop: VoIP apps set it, including our own Live
 * session, and speech must survive that. If a call is already up when
 * [start] is called, [start] returns false and registers nothing — the
 * caller decides whether to stay silent or speak anyway.
 */
class TtsAudioSession(
    context: Context,
    private val listener: Listener,
    private val usage: Int = AudioOutputRouter.speechUsage(),
) : AutoCloseable {

    enum class StopReason { FOCUS_LOST, NOISY, PHONE_CALL }

    interface Listener {
        /** Transient focus loss: lower the gain (or pause) until [onUnduck]. */
        fun onDuck()

        /** Focus returned after [onDuck]: restore full gain. */
        fun onUnduck()

        /**
         * Speech must stop now (focus taken permanently, headphones
         * unplugged, or a phone call). The session has already released
         * focus and unregistered everything when this runs.
         */
        fun onStop(reason: StopReason)
    }

    private val app = context.applicationContext
    private val audioManager: AudioManager? =
        app.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private var active = false
    private var ducked = false
    private var focusRequest: AudioFocusRequest? = null
    private var noisyReceiver: BroadcastReceiver? = null
    private var modeListener: AudioManager.OnModeChangedListener? = null
    private var modePoll: Runnable? = null

    val isActive: Boolean get() = synchronized(lock) { active }

    /**
     * Claim focus and arm the interruption watchers. Returns true when
     * focus was granted (or the session is already running); false when
     * focus was denied or a phone call is already up — in that case
     * nothing is registered and no callback will fire.
     */
    fun start(): Boolean {
        synchronized(lock) {
            if (active) return true
            val am = audioManager ?: return false
            if (isCallMode(am.mode)) {
                Log.i(TAG, "not starting TTS audio session: phone call in progress")
                return false
            }
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setWillPauseWhenDucked(false)
                .setAcceptsDelayedFocusGain(false)
                .setOnAudioFocusChangeListener({ change -> onFocusChange(change) }, handler)
                .build()
            val result = runCatching { am.requestAudioFocus(request) }
                .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                Log.i(TAG, "audio focus denied for TTS session")
                return false
            }
            focusRequest = request
            ducked = false
            active = true
            registerNoisyReceiverLocked()
            startCallWatchLocked(am)
            return true
        }
    }

    /** Release focus and unregister everything. Safe to call repeatedly. */
    fun stop() {
        synchronized(lock) { stopLocked() }
    }

    override fun close() = stop()

    private fun stopLocked() {
        if (!active) return
        active = false
        ducked = false
        val am = audioManager
        focusRequest?.let { request ->
            if (am != null) runCatching { am.abandonAudioFocusRequest(request) }
        }
        focusRequest = null
        noisyReceiver?.let { receiver -> runCatching { app.unregisterReceiver(receiver) } }
        noisyReceiver = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            modeListener?.let { ml ->
                if (am != null) runCatching { am.removeOnModeChangedListener(ml) }
            }
        }
        modeListener = null
        modePoll?.let { handler.removeCallbacks(it) }
        modePoll = null
    }

    /** Terminal event: clean up first, then tell the caller exactly once. */
    private fun stopWithCallback(reason: StopReason) {
        synchronized(lock) {
            if (!active) return
            stopLocked()
        }
        listener.onStop(reason)
    }

    private fun onFocusChange(change: Int) {
        when (focusAction(change)) {
            FocusAction.DUCK -> {
                val fire = synchronized(lock) {
                    if (active && !ducked) {
                        ducked = true
                        true
                    } else {
                        false
                    }
                }
                if (fire) listener.onDuck()
            }
            FocusAction.UNDUCK -> {
                val fire = synchronized(lock) {
                    if (active && ducked) {
                        ducked = false
                        true
                    } else {
                        false
                    }
                }
                if (fire) listener.onUnduck()
            }
            FocusAction.STOP -> stopWithCallback(StopReason.FOCUS_LOST)
            FocusAction.NONE -> Unit
        }
    }

    private fun registerNoisyReceiverLocked() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    stopWithCallback(StopReason.NOISY)
                }
            }
        }
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        val registered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // System broadcast; NOT_EXPORTED is accepted and safest.
                app.registerReceiver(receiver, filter, null, handler, Context.RECEIVER_NOT_EXPORTED)
            } else {
                app.registerReceiver(receiver, filter, null, handler)
            }
        }.isSuccess
        if (registered) {
            noisyReceiver = receiver
        } else {
            Log.w(TAG, "could not register noisy receiver")
        }
    }

    private fun startCallWatchLocked(am: AudioManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val ml = AudioManager.OnModeChangedListener { mode ->
                if (isCallMode(mode)) stopWithCallback(StopReason.PHONE_CALL)
            }
            val added = runCatching {
                am.addOnModeChangedListener(app.mainExecutor, ml)
            }.isSuccess
            if (added) {
                modeListener = ml
                return
            }
            Log.w(TAG, "mode listener unavailable; falling back to polling")
        }
        // API 26–30 (or listener failure): poll AudioManager.mode, which is
        // permission-free. One cheap read a second, only while speaking;
        // the runnable is removed in stopLocked, so nothing outlives speech.
        val poll = object : Runnable {
            override fun run() {
                synchronized(lock) { if (!active) return }
                if (isCallMode(am.mode)) {
                    stopWithCallback(StopReason.PHONE_CALL)
                    return
                }
                handler.postDelayed(this, MODE_POLL_MS)
            }
        }
        modePoll = poll
        handler.postDelayed(poll, MODE_POLL_MS)
    }

    internal enum class FocusAction { DUCK, UNDUCK, STOP, NONE }

    companion object {
        private const val TAG = "TtsAudioSession"
        private const val MODE_POLL_MS = 1_000L

        /** Pure focus-change mapping; see class doc for the rationale. */
        internal fun focusAction(change: Int): FocusAction = when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> FocusAction.DUCK
            AudioManager.AUDIOFOCUS_GAIN -> FocusAction.UNDUCK
            AudioManager.AUDIOFOCUS_LOSS -> FocusAction.STOP
            else -> FocusAction.NONE
        }

        /**
         * True when a telecom call owns the audio. `MODE_IN_COMMUNICATION`
         * is excluded on purpose (VoIP, including our own Live session).
         */
        internal fun isCallMode(mode: Int): Boolean =
            mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL
    }
}
