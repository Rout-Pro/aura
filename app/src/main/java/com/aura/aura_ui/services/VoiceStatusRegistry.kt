package com.aura.aura_ui.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-global bridge that lets [com.aura.aura_ui.overlay.AuraOverlayService]
 * publish voice phase changes (Listening / Thinking / Speaking) without posting
 * its own promoted-chip notification.
 *
 * [AssistantForegroundService] reads [status] inside its 3-way combine() collector
 * and re-posts the single authoritative chip via startForeground(). This avoids the
 * "two foreground services fighting over the status bar" problem — only
 * AssistantForegroundService (id=7001) ever calls startForeground for the chip.
 */
object VoiceStatusRegistry {
    private val _status = MutableStateFlow<AuraStatus>(AuraStatus.Idle)
    val status: StateFlow<AuraStatus> = _status.asStateFlow()

    fun set(next: AuraStatus) {
        if (_status.value == next) return
        _status.value = next
        // Keep the Quick Settings tile's active state/subtitle honest even
        // when the panel is closed. No-op if the tile was never added, and
        // guarded: a tile-refresh failure must never break a voice session
        // (instance is lateinit until AuraApplication.onCreate runs).
        runCatching {
            AuraTileService.requestUpdate(com.aura.aura_ui.AuraApplication.instance)
        }
    }

    /**
     * Live microphone level 0f..1f while listening (0 otherwise), published
     * by the overlay service from the conversation state. Feeds the in-app
     * Edge Light Music Sync preset with a real signal — no fake beat.
     */
    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    fun setAudioLevel(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        if (kotlin.math.abs(_audioLevel.value - clamped) < 0.02f) return
        _audioLevel.value = clamped
    }
}
