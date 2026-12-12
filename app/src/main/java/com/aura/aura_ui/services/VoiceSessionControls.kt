package com.aura.aura_ui.services

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-global bridge for the call-style voice-session controls
 * (Mute / Hold / End) shown on [AssistantForegroundService]'s notification
 * while a voice session is live.
 *
 * Why a registry instead of direct calls: the notification actions land in
 * [AssistantForegroundService] (it owns the single chip, id 7001), but the
 * session itself — mic capture, TTS, the Live socket — is owned by
 * `AuraOverlayService`, which registers itself here as the [Handler] for its
 * lifetime. This mirrors [VoiceStatusRegistry], which already bridges the
 * overlay's voice phase into the same notification.
 *
 * [muted] / [held] are the single source of truth for the button labels:
 * the foreground service renders from [state], the overlay gates its mic /
 * speaker paths on the same values, so the notification can never claim
 * "Muted" while the mic is actually open (or the reverse).
 *
 * A session counts as "active" for notification purposes when the voice
 * phase is not Idle **or** [muted]/[held] is set: muting the cascade path
 * stops capture and drops the phase to Idle, and the controls must stay
 * reachable precisely so the user can unmute / resume.
 */
object VoiceSessionControls {

    private const val TAG = "VoiceSessionControls"

    /** Immutable snapshot the notification renders from. */
    data class State(val muted: Boolean = false, val held: Boolean = false) {
        val anyEngaged: Boolean get() = muted || held
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    val muted: Boolean get() = _state.value.muted
    val held: Boolean get() = _state.value.held

    /**
     * Implemented by `AuraOverlayService` — the only component that can
     * actually gate the mic, silence the speaker, or end the session.
     * Callbacks may arrive on any thread; the handler posts to main itself.
     */
    interface Handler {
        /** [muted] is the NEW value; [state] already reflects it when called. */
        fun onMuteChanged(muted: Boolean)

        /** [held] is the NEW value; [state] already reflects it when called. */
        fun onHoldChanged(held: Boolean)

        /** End the voice session entirely (capture, reply, overlay). */
        fun onEndSession()
    }

    @Volatile
    private var handler: Handler? = null

    fun register(handler: Handler) {
        this.handler = handler
    }

    /** Only the registered instance may unregister itself (a recreated overlay wins). */
    fun unregister(handler: Handler) {
        if (this.handler === handler) {
            this.handler = null
            reset()
        }
    }

    /** Notification "Mute"/"Unmute" button. */
    fun toggleMute() = setMuted(!muted)

    /** Notification "Hold"/"Resume" button. */
    fun toggleHold() = setHeld(!held)

    fun setMuted(muted: Boolean) {
        if (_state.value.muted == muted) return
        // State first, handler second: the handler's mic-restart path reads
        // [muted] as its gate, so unmuting must already read false there.
        _state.value = _state.value.copy(muted = muted)
        Log.i(TAG, "muted=$muted")
        runCatching { handler?.onMuteChanged(muted) }
            .onFailure { Log.w(TAG, "onMuteChanged failed", it) }
    }

    fun setHeld(held: Boolean) {
        if (_state.value.held == held) return
        _state.value = _state.value.copy(held = held)
        Log.i(TAG, "held=$held")
        runCatching { handler?.onHoldChanged(held) }
            .onFailure { Log.w(TAG, "onHoldChanged failed", it) }
    }

    /**
     * Clear both flags through the handler — used when the user taps the
     * overlay mic while muted/held: that tap means "I want to talk", so it
     * unmutes/unholds (and the handler reopens the mic) instead of doing
     * whatever the mic button would do mid-session.
     */
    fun clearMuteAndHold() {
        // Hold first: releasing hold while still muted must not reopen the mic.
        if (held) setHeld(false)
        if (muted) setMuted(false)
    }

    /**
     * Notification "End" button. Flags reset even with no handler (overlay
     * already gone but a stale status kept the controls up) so the
     * notification always falls back to its normal chip/silent state.
     */
    fun endSession() {
        Log.i(TAG, "endSession handler=${handler != null}")
        val h = handler
        reset()
        if (h != null) {
            runCatching { h.onEndSession() }
                .onFailure { Log.w(TAG, "onEndSession failed", it) }
        } else {
            // Nothing owns the session any more — don't leave a stale phase
            // pinning the call controls on screen.
            VoiceStatusRegistry.set(AuraStatus.Idle)
            VoiceStatusRegistry.setAudioLevel(0f)
        }
    }

    /** Session over (overlay hidden / destroyed): both flags back to off, silently. */
    fun reset() {
        if (_state.value != State()) {
            _state.value = State()
        }
    }
}
