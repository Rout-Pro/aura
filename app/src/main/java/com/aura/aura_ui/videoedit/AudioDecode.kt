package com.aura.aura_ui.videoedit

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Streaming decode of a video's audio track to PCM16, shared by silence
 * analysis and caption transcription. One compressed sample and one PCM
 * chunk in memory at a time — a long video costs the same memory as a
 * short one. Blocking; call off the main thread. [cancel] is checked
 * every loop turn, so stopping is prompt.
 */
object AudioDecode {

    /** One decoded chunk: interleaved PCM16, [startMs] on the source timeline. */
    class Chunk(val samples: ShortArray, val startMs: Long)

    sealed interface Result {
        data class Done(val sampleRate: Int, val channels: Int) : Result
        data object NoAudioTrack : Result
        data object Cancelled : Result
        data class Failed(val reason: String) : Result
    }

    fun decode(
        context: Context,
        uri: Uri,
        cancel: AtomicBoolean,
        onProgress: (fraction: Float) -> Unit = {},
        onChunk: (Chunk, sampleRate: Int, channels: Int) -> Unit,
    ): Result {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                extractor.setDataSource(pfd.fileDescriptor)
            } ?: return Result.Failed("Video file khul nahi payi.")

            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    format = f
                    break
                }
            }
            val audioFormat = format ?: return Result.NoAudioTrack
            val mime = audioFormat.getString(MediaFormat.KEY_MIME)
                ?: return Result.NoAudioTrack
            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            extractor.selectTrack(track)

            codec = try {
                MediaCodec.createDecoderByType(mime)
            } catch (e: Exception) {
                return Result.Failed(
                    "Is video ki awaaz ($mime) is phone par decode nahi hoti, " +
                        "isliye silence/caption analysis nahi ho sakta.",
                )
            }
            codec.configure(audioFormat, null, null, 0)
            codec.start()

            var sampleRate = audioFormat.intOr(MediaFormat.KEY_SAMPLE_RATE, 44100)
            var channels = audioFormat.intOr(MediaFormat.KEY_CHANNEL_COUNT, 2).coerceAtLeast(1)
            var pcmFloat = false

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (cancel.get()) return Result.Cancelled

                if (!inputDone) {
                    val inIndex = codec.dequeueInputBuffer(10_000)
                    if (inIndex >= 0) {
                        val buffer = codec.getInputBuffer(inIndex)
                        val size = if (buffer != null) {
                            extractor.readSampleData(buffer, 0)
                        } else {
                            -1
                        }
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(
                                inIndex, 0, size, extractor.sampleTime, 0,
                            )
                            extractor.advance()
                        }
                    }
                }

                when (val outIndex = codec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val out = codec.outputFormat
                        sampleRate = out.intOr(MediaFormat.KEY_SAMPLE_RATE, sampleRate)
                        channels = out.intOr(MediaFormat.KEY_CHANNEL_COUNT, channels)
                            .coerceAtLeast(1)
                        pcmFloat = out.intOr(MediaFormat.KEY_PCM_ENCODING, 2) ==
                            android.media.AudioFormat.ENCODING_PCM_FLOAT
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                    else -> if (outIndex >= 0) {
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputDone = true
                        }
                        val buffer = codec.getOutputBuffer(outIndex)
                        if (buffer != null && info.size > 0) {
                            buffer.position(info.offset)
                            buffer.limit(info.offset + info.size)
                            val samples = toPcm16(buffer, pcmFloat)
                            if (samples.isNotEmpty()) {
                                onChunk(
                                    Chunk(samples, info.presentationTimeUs / 1000),
                                    sampleRate,
                                    channels,
                                )
                            }
                        }
                        codec.releaseOutputBuffer(outIndex, false)
                        if (durationUs > 0) {
                            onProgress(
                                (info.presentationTimeUs.toFloat() / durationUs)
                                    .coerceIn(0f, 1f),
                            )
                        }
                    }
                }
            }
            return Result.Done(sampleRate, channels)
        } catch (e: Exception) {
            return Result.Failed("Awaaz decode nahi ho payi (${e.message ?: "error"}).")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            extractor.release()
        }
    }

    private fun toPcm16(buffer: ByteBuffer, floatPcm: Boolean): ShortArray {
        val ordered = buffer.order(ByteOrder.LITTLE_ENDIAN)
        return if (floatPcm) {
            val floats = ordered.asFloatBuffer()
            ShortArray(floats.remaining()) { i ->
                (floats.get(i).coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            }
        } else {
            val shorts = ordered.asShortBuffer()
            ShortArray(shorts.remaining()).also { shorts.get(it) }
        }
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(fallback) else fallback
}
