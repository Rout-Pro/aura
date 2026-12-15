package com.aura.aura_ui.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.aura.aura_ui.R
import com.aura.aura_ui.presentation.components.ReactionKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// ROMANTIC NI-NI SOUND (v28) — a soft, cute, ORIGINAL synthesized
// "ni ni~" (two vocal-like notes generated programmatically, bundled
// as res/raw/iris_ni_ni.ogg). It is NOT a clip from any show and not
// a voice-actor imitation. When a romantic reaction (Love, Rose,
// Romantic calm, Romantic teasing) finishes, the sound plays once at
// the end — tasteful volume, offline, never overlapping speech: it
// is scheduled for the reaction's end, skipped during calls and
// while muted (R2 BIG MUTE), and takes transient audio focus.
// Settings toggle: "Romantic Ni-Ni Sound", default ON.
// PLACEHOLDER ASSET: option 1 "soft-sweet" original synthesis.
// The user will send his own sound file; swapping it in is a
// one-file change — replace res/raw/iris_ni_ni.ogg only.
// ============================================================================

object RomanticNiNiSound {

    private const val PREFS = "aura_settings"
    private const val KEY_ENABLED = "romantic_ni_ni_sound_enabled"

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    /** Set by R2 BIG MUTE; while true the sound never plays. */
    @Volatile
    var muted: Boolean = false

    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var player: MediaPlayer? = null

    /** Romantic reactions that end with the ni-ni sound. */
    val romanticKinds: Set<ReactionKind> = setOf(
        ReactionKind.LOVE,
        ReactionKind.ROSE,
        ReactionKind.ROMANTIC,
        ReactionKind.ROMANTIC_TEASE,
    )

    fun isRomantic(kind: ReactionKind): Boolean = kind in romanticKinds

    /** Pure gate, unit-tested: play only romantic + enabled + unmuted. */
    fun shouldPlay(kind: ReactionKind, enabled: Boolean, muted: Boolean): Boolean =
        isRomantic(kind) && enabled && !muted

    fun hydrate(context: Context) {
        appContext = context.applicationContext
        _enabled.value = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)
    }

    fun setEnabled(context: Context, value: Boolean) {
        appContext = context.applicationContext
        _enabled.value = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, value).apply()
        if (!value) cancelPending()
    }

    /**
     * Schedule the sound for when the romantic reaction ends
     * ([delayMs] from now). A newer reaction replaces the schedule;
     * a non-romantic reaction cancels it, so it never plays late
     * over unrelated chat.
     */
    fun onReaction(kind: ReactionKind, delayMs: Long) {
        cancelPending()
        if (!shouldPlay(kind, _enabled.value, muted)) return
        val runnable = Runnable { playNow() }
        pending = runnable
        handler.postDelayed(runnable, delayMs.coerceAtLeast(0L))
    }

    fun cancelPending() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
    }

    private fun playNow() {
        pending = null
        if (!shouldPlay(ReactionKind.ROMANTIC, _enabled.value, muted)) return
        val context = appContext ?: return
        val audioManager =
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        // Never during a call.
        if (audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
        ) {
            return
        }
        runCatching {
            val focusRequest = AudioFocusRequest.Builder(
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
            audioManager.requestAudioFocus(focusRequest)
            player?.release()
            player = MediaPlayer.create(context, R.raw.iris_ni_ni)?.apply {
                // Tasteful volume, below speech level.
                setVolume(0.55f, 0.55f)
                setOnCompletionListener {
                    it.release()
                    if (player === it) player = null
                    audioManager.abandonAudioFocusRequest(focusRequest)
                }
                setOnErrorListener { mp, _, _ ->
                    mp.release()
                    if (player === mp) player = null
                    audioManager.abandonAudioFocusRequest(focusRequest)
                    true
                }
                start()
            }
        }
    }
}
