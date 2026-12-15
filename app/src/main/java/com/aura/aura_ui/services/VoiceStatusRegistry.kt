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
     * Live voice level 0f..1f: the microphone level while listening, and
     * the SPEAKING level while Iris talks — published by whichever engine
     * is producing her voice (Gemini Live playback PCM, Piper PCM RMS,
     * ElevenLabs visualizer, system-TTS word timing). Feeds the in-app
     * Edge Light and the character Orb's lip-sync with a real signal —
     * no fake beat, no timer. Zero when neither side is talking.
     */
    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    fun setAudioLevel(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        if (kotlin.math.abs(_audioLevel.value - clamped) < 0.02f) return
        _audioLevel.value = clamped
    }

    /**
     * Live caption (v29 Flow Bar): the real partial transcript of what
     * the user is saying, published by ConversationViewModel, shown as
     * the yellow italic line above the floating/chat bar. Empty when
     * nothing is being heard — never a fabricated caption.
     */
    private val _caption = MutableStateFlow("")
    val caption: StateFlow<String> = _caption.asStateFlow()

    fun setCaption(text: String) {
        val clean = text.trim().take(160)
        if (_caption.value == clean) return
        _caption.value = clean
    }
}

/**
 * RMS level 0f..1f of float PCM [samples] in [offset, offset+length),
 * mapped for display: speech RMS sits well below full scale, so a
 * gentle gain + power curve makes quiet speech visible without loud
 * speech pinning at 1. Pure and unit-tested; used by the Piper
 * lip-sync publisher.
 */
internal fun pcmLevelRms(samples: FloatArray, offset: Int, length: Int): Float {
    if (samples.isEmpty() || length <= 0) return 0f
    val start = offset.coerceIn(0, samples.size)
    val end = (start + length).coerceAtMost(samples.size)
    if (end <= start) return 0f
    var sumSquares = 0.0
    for (i in start until end) {
        val v = samples[i].toDouble()
        sumSquares += v * v
    }
    val rms = kotlin.math.sqrt(sumSquares / (end - start))
    return (rms * 2.6).toFloat().coerceIn(0f, 1f)
}
