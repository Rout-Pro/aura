package com.aura.aura_ui.videoedit

import android.content.Context
import android.net.Uri
import com.aura.aura_ui.voice.MoonshineStt
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Captions from speech, on-device only (Iris v19).
 *
 * Uses the existing Moonshine speech model (Settings → Voice download)
 * over the KEPT parts of the audio, in chunks of at most
 * [MAX_CHUNK_MS] so memory stays bounded on long videos. Honest limits,
 * stated in the UI as well:
 *  - No model downloaded → [Result.NotConfigured]; the manual caption
 *    box is the working alternative. Nothing is faked.
 *  - The model is an English speech model. Hindi speech may transcribe
 *    poorly or not at all — the result is labelled, never dressed up.
 *  - Cue timing is chunk-level (the span that was transcribed), not
 *    word-level. [CaptionPlanner.remapCues] puts cues on the output
 *    timeline afterwards.
 */
object CaptionTranscriber {

    const val MAX_CHUNK_MS = 25_000L

    const val NOT_CONFIGURED_LINE =
        "Auto-caption ke liye on-device speech model download nahi hai " +
            "(Settings → Voice se download hota hai). Tab tak neeche apna " +
            "caption text likh do — wohi video par lagega, manual caption " +
            "ke naam se."

    const val MODEL_LIMIT_LINE =
        "Auto-caption phone ke andar wale English speech model se banta " +
            "hai — Hindi boli par galti ho sakti hai. Export se pehle " +
            "caption padh lena; galat lage to manual text use karna."

    sealed interface Result {
        /** Source-timeline cues; remap through the cuts before export. */
        data class Done(val cues: List<CaptionCue>, val transcript: String) : Result
        data class NotConfigured(val reason: String) : Result
        data object Cancelled : Result
        data class Failed(val reason: String) : Result
    }

    fun isConfigured(context: Context): Boolean =
        runCatching { MoonshineStt.isAvailable(context) }.getOrDefault(false)

    fun transcribe(
        context: Context,
        uri: Uri,
        segments: List<KeepSegment>,
        cancel: AtomicBoolean,
        onProgress: (Float) -> Unit = {},
    ): Result {
        if (!isConfigured(context)) return Result.NotConfigured(NOT_CONFIGURED_LINE)

        val cues = mutableListOf<CaptionCue>()
        // Current chunk: mono PCM at the track's native rate.
        var chunkSamples = ShortArray(0)
        var chunkStartMs = -1L
        var chunkEndMs = -1L
        var nativeRate = 0

        fun flushChunk() {
            if (chunkSamples.isEmpty() || chunkStartMs < 0) return
            val pcm16k = PcmResampler.resample(chunkSamples, nativeRate, 16000)
            val text = runCatching {
                MoonshineStt.transcribe(context, PcmResampler.toBytes(pcm16k))
            }.getOrDefault("").trim()
            if (text.isNotEmpty()) {
                cues += CaptionCue(chunkStartMs, maxOf(chunkEndMs, chunkStartMs + 500), text)
            }
            chunkSamples = ShortArray(0)
            chunkStartMs = -1L
            chunkEndMs = -1L
        }

        val decodeResult = AudioDecode.decode(
            context, uri, cancel, onProgress,
        ) { chunk, sampleRate, channels ->
            nativeRate = sampleRate
            val mono = PcmResampler.toMono(chunk.samples, channels)
            // Walk frames with their source-timeline position; only kept
            // audio is transcribed (cut silence needs no caption).
            var frame = 0
            while (frame < mono.size) {
                val frameMs = chunk.startMs + frame * 1000L / sampleRate
                val segment = segments.firstOrNull { frameMs in it }
                if (segment == null) {
                    // In a cut: close any open chunk at the cut boundary.
                    if (chunkStartMs >= 0) flushChunk()
                    // Skip to the next segment start (or chunk end).
                    val nextStart = segments.firstOrNull { it.startMs > frameMs }?.startMs
                    frame = if (nextStart == null) {
                        mono.size
                    } else {
                        val skipTo = ((nextStart - chunk.startMs) * sampleRate / 1000)
                            .toInt().coerceIn(frame + 1, mono.size)
                        skipTo
                    }
                    continue
                }
                val segmentEndFrame = ((segment.endMs - chunk.startMs) * sampleRate / 1000)
                    .toInt().coerceIn(frame, mono.size)
                val chunkCapFrames = (MAX_CHUNK_MS * sampleRate / 1000).toInt()
                val room = chunkCapFrames - chunkSamples.size
                val take = minOf(segmentEndFrame - frame, room).coerceAtLeast(0)
                if (take == 0) {
                    flushChunk()
                    continue
                }
                if (chunkStartMs < 0) chunkStartMs = frameMs
                chunkSamples += mono.copyOfRange(frame, frame + take)
                frame += take
                chunkEndMs = chunk.startMs + frame * 1000L / sampleRate
                if (chunkSamples.size >= chunkCapFrames) flushChunk()
            }
        }

        return when (decodeResult) {
            is AudioDecode.Result.Done -> {
                flushChunk()
                if (cues.isEmpty()) {
                    Result.Failed(
                        "Speech model ko is video mein samajh aane wali boli " +
                            "nahi mili — caption khaali rahega. Manual text " +
                            "likhkar caption laga sakte ho.",
                    )
                } else {
                    Result.Done(cues, cues.joinToString(" ") { it.text })
                }
            }
            AudioDecode.Result.NoAudioTrack -> Result.Failed(
                "Is video mein awaaz hi nahi hai — auto-caption ban hi nahi " +
                    "sakta. Manual text likhkar caption laga sakte ho.",
            )
            AudioDecode.Result.Cancelled -> Result.Cancelled
            is AudioDecode.Result.Failed -> Result.Failed(decodeResult.reason)
        }
    }
}
