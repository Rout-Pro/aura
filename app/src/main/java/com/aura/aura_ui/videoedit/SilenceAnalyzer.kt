package com.aura.aura_ui.videoedit

import android.content.Context
import android.net.Uri
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Measures the audio track's loudness in [SilencePlanner.WINDOW_MS]
 * windows so [SilencePlanner] can plan the silence cut. Streaming: the
 * only accumulation is one RMS value per 100 ms (a 1-hour video is
 * 36,000 doubles — bounded and small).
 */
object SilenceAnalyzer {

    sealed interface Result {
        data class Done(
            val windows: List<LoudnessWindow>,
            val thresholdDb: Double,
            val segments: List<KeepSegment>,
        ) : Result

        /** No audio track: there is no silence to cut. Plan = keep all. */
        data class NoAudio(val segments: List<KeepSegment>) : Result

        data object Cancelled : Result
        data class Failed(val reason: String) : Result
    }

    fun analyze(
        context: Context,
        uri: Uri,
        durationMs: Long,
        cancel: AtomicBoolean,
        onProgress: (Float) -> Unit = {},
    ): Result {
        val windows = mutableListOf<LoudnessWindow>()
        // Current window accumulator (mono sum of squares).
        var windowStartMs = 0L
        var sumSquares = 0.0
        var sampleCount = 0L
        var windowFramesTarget = 0L // set once the sample rate is known

        fun flushWindow(endMs: Long) {
            if (sampleCount == 0L) return
            val rms = kotlin.math.sqrt(sumSquares / sampleCount)
            val db = if (rms <= 0.0) -90.0
            else max(-90.0, 20.0 * kotlin.math.log10(rms))
            windows += LoudnessWindow(
                startMs = windowStartMs,
                durationMs = max(1L, endMs - windowStartMs),
                rmsDb = db,
            )
            sumSquares = 0.0
            sampleCount = 0L
            windowStartMs = endMs
        }

        val decodeResult = AudioDecode.decode(
            context, uri, cancel, onProgress,
        ) { chunk, sampleRate, channels ->
            if (windowFramesTarget == 0L) {
                windowFramesTarget = sampleRate * SilencePlanner.WINDOW_MS / 1000
                windowStartMs = chunk.startMs
            }
            val mono = PcmResampler.toMono(chunk.samples, channels)
            var i = 0
            while (i < mono.size) {
                val take = minOf(
                    mono.size - i,
                    (windowFramesTarget - sampleCount).toInt().coerceAtLeast(1),
                )
                for (j in i until i + take) {
                    val v = mono[j] / 32768.0
                    sumSquares += v * v
                }
                sampleCount += take
                i += take
                if (sampleCount >= windowFramesTarget) {
                    flushWindow(windowStartMs + SilencePlanner.WINDOW_MS)
                }
            }
        }

        return when (decodeResult) {
            is AudioDecode.Result.Done -> {
                flushWindow(durationMs)
                val threshold = SilencePlanner.thresholdDb(windows)
                Result.Done(
                    windows = windows,
                    thresholdDb = threshold,
                    segments = SilencePlanner.keepSegments(windows, durationMs, threshold),
                )
            }
            AudioDecode.Result.NoAudioTrack ->
                Result.NoAudio(listOf(KeepSegment(0, durationMs)))
            AudioDecode.Result.Cancelled -> Result.Cancelled
            is AudioDecode.Result.Failed -> Result.Failed(decodeResult.reason)
        }
    }
}
