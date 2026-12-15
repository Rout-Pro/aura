package com.aura.aura_ui.overlay

import android.content.Context
import com.aura.aura_ui.data.preferences.ScreenVisionStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// SCREEN SHARE SESSION (v33) — the ONE owner of the green edge frame.
//
// Bug it fixes (user report 2026-12-15, Chat Hub screenshot): two green
// edge glows at once, and the frame never went away after going back —
// it showed everywhere. Root cause: the frame was keyed off
// [ScreenVisionStore.enabled], which is the user's persistent Screen
// Vision *permission* switch and defaults ON. Entering Chat Hub
// therefore always showed the overlay frame (plus the in-app border
// boxes, plus the shell Edge Light — up to three frames), and nothing
// hid the overlay window when leaving Chat, so it stuck over every
// screen and app.
//
// A share session is different from the permission switch: it starts
// only when the user explicitly starts Screen Share (pod Tools / deck),
// lives only in memory (never persisted, never restored on entering a
// screen), and stopping it — Stop Share, leaving Chat Hub, or the
// floating bar service dying — always removes the frame and annotate
// layer. Stopping a session does NOT flip the Screen Vision permission
// switch off; that stays the user's own Settings/attach-menu choice.
// Starting a session does turn the permission on (sharing implies Iris
// may look), which is the only coupling left.
// ============================================================================

/** Which single edge glow may draw right now — exactly one, never two. */
enum class EdgeFrameOwner {
    /** Active screen-share session: the green share frame only. */
    SCREEN_SHARE,

    /** No share session: the normal Edge Light / automation glow. */
    EDGE_LIGHT,
}

/**
 * Dedupe rule for every edge-glow surface (shell Edge Light, automation
 * rim glow, share frame): while a share session is active the green
 * frame is the only glow; otherwise the ordinary edge light owns it.
 */
fun edgeFrameOwner(screenShareActive: Boolean): EdgeFrameOwner =
    if (screenShareActive) EdgeFrameOwner.SCREEN_SHARE else EdgeFrameOwner.EDGE_LIGHT

object ScreenShareSession {
    private val _active = MutableStateFlow(false)

    /** True only between an explicit start and stop of Screen Share. */
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val _frameShowing = MutableStateFlow(false)

    /**
     * True when the overlay frame window is actually up. False during a
     * session without overlay permission — the in-app fallback border
     * may draw then (inside Chat Hub only), never both.
     */
    val frameShowing: StateFlow<Boolean> = _frameShowing.asStateFlow()

    private val _startedAtMs = MutableStateFlow(0L)
    val startedAtMs: StateFlow<Long> = _startedAtMs.asStateFlow()

    /**
     * Start (or keep) the share session and show the green frame.
     * Returns true when the overlay frame is showing.
     */
    @Synchronized
    fun start(context: Context): Boolean {
        ScreenVisionStore.hydrate(context)
        ScreenVisionStore.setEnabled(context, true)
        if (!_active.value) {
            _active.value = true
            _startedAtMs.value = System.currentTimeMillis()
        }
        val framed = ScreenShareFrame.show(context)
        _frameShowing.value = framed
        return framed
    }

    /**
     * End the session and remove every share surface. Safe to call when
     * nothing is active (navigation/dispose cleanup calls it blindly).
     */
    @Synchronized
    fun stop(context: Context) {
        _active.value = false
        _frameShowing.value = false
        _startedAtMs.value = 0L
        ScreenShareFrame.hide(context)
        AnnotateOverlay.hide(context)
    }
}
