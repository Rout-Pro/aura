package com.aura.aura_ui.videoedit

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The real export (Iris v19): platform MediaCodec transcode, no ffmpeg,
 * no media3 (neither is on the classpath).
 *
 * Pipeline, one thread, streaming throughout (long videos cost the same
 * memory as short ones):
 *  - Video: decoder → [GlRenderer] (9:16 crop + rotation + caption
 *    burn-in) → H.264 encoder. Frames inside a silence cut are decoded
 *    and dropped; long cuts are skipped with an extractor seek + decoder
 *    flush. Output timestamps come from [TimelineMap], so audio and
 *    video stay in sync across cuts.
 *  - Audio: decoder → PCM, cut samples removed sample-accurately → AAC
 *    encoder. If the audio track cannot be decoded/encoded on this
 *    phone, the export is video-only and [Result.Success.audioNote]
 *    says so plainly — never a silent surprise.
 *  - Muxer writes MP4 to the user-chosen document. Progress is the real
 *    output-timeline position. [cancel] is checked every loop turn; a
 *    cancelled/failed export leaves a partial file that the CALLER
 *    deletes — success is only reported after the muxer has stopped
 *    cleanly with both tracks finished.
 */
object VideoExporter {

    sealed interface Result {
        data class Success(
            val outputDurationMs: Long,
            val cutMs: Long,
            val hasAudio: Boolean,
            val audioNote: String?,
        ) : Result

        data object Cancelled : Result
        data class Failed(val reason: String) : Result
    }

    private class PendingSample(val data: ByteArray, val info: MediaCodec.BufferInfo)

    fun export(
        context: Context,
        sourceUri: Uri,
        outputUri: Uri,
        info: VideoInfo,
        segments: List<KeepSegment>,
        plan: CropMath.ShortsPlan,
        cues: List<CaptionCue>,
        cancel: AtomicBoolean,
        onProgress: (Float) -> Unit = {},
    ): Result {
        if (!info.hasVideo) return Result.Failed("Is file mein video track nahi hai.")
        if (segments.isEmpty()) return Result.Failed("Edit plan khaali hai — kuch export nahi hoga.")
        val timeline = TimelineMap(segments)
        if (timeline.outputDurationMs <= 0) {
            return Result.Failed("Silence cut ke baad kuch bacha hi nahi — export rok diya.")
        }

        val resolver = context.contentResolver
        val videoPfd = runCatching { resolver.openFileDescriptor(sourceUri, "r") }
            .getOrNull() ?: return Result.Failed("Video file khul nahi payi.")
        val audioPfd = runCatching { resolver.openFileDescriptor(sourceUri, "r") }.getOrNull()
        val outputPfd = runCatching { resolver.openFileDescriptor(outputUri, "w") }
            .getOrNull() ?: run {
            videoPfd.close(); audioPfd?.close()
            return Result.Failed("Export ki jagah par file khul nahi payi — doosri jagah chuno.")
        }

        val frameThread = HandlerThread("iris-video-frames").apply { start() }
        var renderer: GlRenderer? = null
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var videoDecoder: MediaCodec? = null
        var videoEncoder: MediaCodec? = null
        var audioDecoder: MediaCodec? = null
        var audioEncoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var completedCleanly = false

        try {
            // ── Extractors ────────────────────────────────────────────
            videoExtractor = MediaExtractor().apply {
                setDataSource(videoPfd.fileDescriptor)
            }
            var videoTrack = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val f = videoExtractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/")) {
                    videoTrack = i; videoFormat = f; break
                }
            }
            val srcVideoFormat = videoFormat
                ?: return Result.Failed("Video track nahi mila.")
            videoExtractor.selectTrack(videoTrack)

            var audioNote: String? = null
            var audioFormat: MediaFormat? = null
            var audioTrack = -1
            if (info.hasAudio && audioPfd != null) {
                audioExtractor = MediaExtractor().apply {
                    setDataSource(audioPfd.fileDescriptor)
                }
                for (i in 0 until audioExtractor.trackCount) {
                    val f = audioExtractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) {
                        audioTrack = i; audioFormat = f; break
                    }
                }
                if (audioFormat != null) audioExtractor.selectTrack(audioTrack)
            }

            // ── Video encoder + GL ────────────────────────────────────
            val fps = info.frameRate.coerceIn(1, 60)
            val bitRate = (plan.outputWidth.toLong() * plan.outputHeight * fps / 10)
                .coerceIn(800_000L, 12_000_000L).toInt()
            val encoderFormat = MediaFormat.createVideoFormat(
                MediaFormat.MIMETYPE_VIDEO_AVC, plan.outputWidth, plan.outputHeight,
            ).apply {
                setInteger(
                    MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface,
                )
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            }
            videoEncoder = try {
                MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                    configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                }
            } catch (e: Exception) {
                return Result.Failed(
                    "Is phone par H.264 encoder nahi mila (${e.message}) — " +
                        "export nahi ho sakta.",
                )
            }
            val encoderSurface = videoEncoder.createInputSurface()
            renderer = GlRenderer(plan.outputWidth, plan.outputHeight)
            try {
                renderer.init(encoderSurface)
            } catch (e: Exception) {
                return Result.Failed("Graphics pipeline shuru nahi hua (${e.message}).")
            }
            renderer.setCrop(
                plan.crop, info.displayWidth, info.displayHeight, info.rotationDegrees,
            )
            renderer.decoderSurfaceTexture.setDefaultBufferSize(
                info.codedWidth, info.codedHeight,
            )

            val frameLock = Object()
            var frameAvailable = false
            renderer.decoderSurfaceTexture.setOnFrameAvailableListener({
                synchronized(frameLock) {
                    frameAvailable = true
                    frameLock.notifyAll()
                }
            }, Handler(frameThread.looper))

            videoDecoder = try {
                MediaCodec.createDecoderByType(info.videoMime!!).apply {
                    configure(srcVideoFormat, renderer.decoderSurface, null, 0)
                }
            } catch (e: Exception) {
                return Result.Failed(
                    "Is video ka format (${info.videoMime}) is phone par decode " +
                        "nahi hota — export nahi ho sakta.",
                )
            }

            // ── Audio codecs (optional, honestly reported) ────────────
            var audioSampleRate = 0
            var audioChannels = 0
            var pcmFloat = false
            val srcAudioFormat = audioFormat
            if (srcAudioFormat != null) {
                audioSampleRate = srcAudioFormat.intOr(MediaFormat.KEY_SAMPLE_RATE, 44100)
                audioChannels = srcAudioFormat.intOr(MediaFormat.KEY_CHANNEL_COUNT, 2)
                    .coerceAtLeast(1)
                val outChannels = minOf(audioChannels, 2)
                try {
                    audioDecoder = MediaCodec.createDecoderByType(info.audioMime!!).apply {
                        configure(srcAudioFormat, null, null, 0)
                    }
                    val aacFormat = MediaFormat.createAudioFormat(
                        MediaFormat.MIMETYPE_AUDIO_AAC, audioSampleRate, outChannels,
                    ).apply {
                        setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
                        setInteger(
                            MediaFormat.KEY_AAC_PROFILE,
                            MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                        )
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                    }
                    audioEncoder = MediaCodec.createEncoderByType(
                        MediaFormat.MIMETYPE_AUDIO_AAC,
                    ).apply {
                        configure(aacFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                    }
                } catch (e: Exception) {
                    runCatching { audioDecoder?.release() }
                    runCatching { audioEncoder?.release() }
                    audioDecoder = null
                    audioEncoder = null
                    audioNote = "Awaaz (${info.audioMime}) is phone par convert nahi " +
                        "hui, isliye export sirf video hai — awaaz nahi hai."
                }
            } else if (info.hasAudio) {
                audioNote = "Awaaz wala track padh nahi payi, isliye export sirf video hai."
            }
            val hasAudio = audioDecoder != null && audioEncoder != null

            muxer = MediaMuxer(
                outputPfd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
            )

            videoDecoder.start()
            videoEncoder.start()
            audioDecoder?.start()
            audioEncoder?.start()

            // ── Muxer bookkeeping ─────────────────────────────────────
            var muxVideoTrack = -1
            var muxAudioTrack = -1
            val pendingVideo = ArrayDeque<PendingSample>()
            val pendingAudio = ArrayDeque<PendingSample>()
            var pendingBytes = 0L

            fun maybeStartMuxer() {
                if (muxerStarted || muxVideoTrack < 0) return
                if (hasAudio && muxAudioTrack < 0) return
                muxer.start()
                muxerStarted = true
                for (p in pendingVideo) {
                    muxer.writeSampleData(
                        muxVideoTrack, ByteBuffer.wrap(p.data), p.info,
                    )
                }
                pendingVideo.clear()
                for (p in pendingAudio) {
                    muxer.writeSampleData(
                        muxAudioTrack, ByteBuffer.wrap(p.data), p.info,
                    )
                }
                pendingAudio.clear()
                pendingBytes = 0
            }

            fun writeSample(isVideo: Boolean, buffer: ByteBuffer, info2: MediaCodec.BufferInfo) {
                if (info2.size <= 0) return
                if (muxerStarted) {
                    muxer.writeSampleData(
                        if (isVideo) muxVideoTrack else muxAudioTrack, buffer, info2,
                    )
                } else {
                    val copy = ByteArray(info2.size)
                    val dup = buffer.duplicate()
                    dup.position(info2.offset)
                    dup.limit(info2.offset + info2.size)
                    dup.get(copy)
                    val copiedInfo = MediaCodec.BufferInfo().apply {
                        set(0, copy.size, info2.presentationTimeUs, info2.flags)
                    }
                    (if (isVideo) pendingVideo else pendingAudio) +=
                        PendingSample(copy, copiedInfo)
                    pendingBytes += copy.size
                    check(pendingBytes < 32L * 1024 * 1024) {
                        "Encoder format nahi de raha — export rok diya."
                    }
                }
            }

            // ── Loop state ────────────────────────────────────────────
            var videoInputDone = false
            var videoDecoderDone = false
            var videoEncoderDone = false
            var audioInputDone = !hasAudio
            var audioDecoderDone = !hasAudio
            var audioEncoderDone = !hasAudio
            var lastDecodedPtsMs = -1L
            var lastOutputPtsUs = -1L
            var seekedForSegment = -1
            val frameDurationUs = 1_000_000L / fps

            // Audio PCM queue (kept samples only, output channels).
            var pcmQueue = ByteArray(0)
            var pcmFramesWritten = 0L
            val outChannels = minOf(audioChannels, 2).coerceAtLeast(1)

            val videoInfo = MediaCodec.BufferInfo()
            val audioInfo = MediaCodec.BufferInfo()

            while (!videoEncoderDone || !audioEncoderDone) {
                if (cancel.get()) return Result.Cancelled
                var progressed = false

                // ── Feed video decoder ──
                if (!videoInputDone) {
                    // Skip long cuts with a seek once the previous kept
                    // segment has fully drained out of the decoder.
                    val sampleMs = videoExtractor.sampleTime / 1000
                    val nextSegIndex = segments.indexOfFirst { it.endMs > sampleMs }
                    if (nextSegIndex >= 0 && seekedForSegment != nextSegIndex) {
                        val seg = segments[nextSegIndex]
                        val prevEnd = if (nextSegIndex == 0) 0L
                        else segments[nextSegIndex - 1].endMs
                        if (sampleMs < seg.startMs - 3_000 &&
                            lastDecodedPtsMs >= prevEnd - 1
                        ) {
                            videoExtractor.seekTo(
                                seg.startMs * 1000,
                                MediaExtractor.SEEK_TO_PREVIOUS_SYNC,
                            )
                            videoDecoder.flush()
                            seekedForSegment = nextSegIndex
                            progressed = true
                        }
                    }
                    val inIndex = videoDecoder.dequeueInputBuffer(5_000)
                    if (inIndex >= 0) {
                        progressed = true
                        val buffer = videoDecoder.getInputBuffer(inIndex)
                        val size = if (buffer != null) {
                            videoExtractor.readSampleData(buffer, 0)
                        } else {
                            -1
                        }
                        if (size < 0) {
                            videoDecoder.queueInputBuffer(
                                inIndex, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            videoInputDone = true
                        } else {
                            videoDecoder.queueInputBuffer(
                                inIndex, 0, size, videoExtractor.sampleTime, 0,
                            )
                            videoExtractor.advance()
                        }
                    }
                }

                // ── Drain video decoder → GL → encoder ──
                if (!videoDecoderDone) {
                    when (val outIndex = videoDecoder.dequeueOutputBuffer(videoInfo, 5_000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED,
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (outIndex >= 0) {
                            progressed = true
                            val ptsMs = videoInfo.presentationTimeUs / 1000
                            lastDecodedPtsMs = maxOf(lastDecodedPtsMs, ptsMs)
                            val isEos = videoInfo.flags and
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            val outputMs = timeline.toOutputMs(ptsMs)
                            if (outputMs != null && videoInfo.size > 0) {
                                synchronized(frameLock) { frameAvailable = false }
                                videoDecoder.releaseOutputBuffer(outIndex, true)
                                // Wait for the frame to land on the texture.
                                val deadline = System.currentTimeMillis() + 2_000
                                synchronized(frameLock) {
                                    while (!frameAvailable &&
                                        System.currentTimeMillis() < deadline
                                    ) {
                                        frameLock.wait(100)
                                    }
                                }
                                val cue = cues.firstOrNull {
                                    outputMs in it.startMs until it.endMs
                                }
                                renderer.setCaption(cue?.text)
                                renderer.drawFrame()
                                var outPtsUs = outputMs * 1000
                                if (outPtsUs <= lastOutputPtsUs) {
                                    outPtsUs = lastOutputPtsUs + frameDurationUs
                                }
                                lastOutputPtsUs = outPtsUs
                                renderer.swapBuffers(outPtsUs)
                                onProgress(
                                    (outputMs.toFloat() / timeline.outputDurationMs)
                                        .coerceIn(0f, 1f),
                                )
                            } else {
                                videoDecoder.releaseOutputBuffer(outIndex, false)
                            }
                            if (isEos) {
                                videoDecoderDone = true
                                videoEncoder.signalEndOfInputStream()
                            }
                        }
                    }
                }

                // ── Drain video encoder → muxer ──
                if (!videoEncoderDone) {
                    when (val outIndex = videoEncoder.dequeueOutputBuffer(videoInfo, 5_000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            muxVideoTrack = muxer.addTrack(videoEncoder.outputFormat)
                            maybeStartMuxer()
                            progressed = true
                        }
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (outIndex >= 0) {
                            progressed = true
                            val buffer = videoEncoder.getOutputBuffer(outIndex)
                            if (buffer != null &&
                                videoInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                            ) {
                                writeSample(true, buffer, videoInfo)
                            }
                            if (videoInfo.flags and
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            ) {
                                videoEncoderDone = true
                            }
                            videoEncoder.releaseOutputBuffer(outIndex, false)
                        }
                    }
                }

                if (hasAudio) {
                    // ── Feed audio decoder (skip cut samples outright;
                    //    AAC frames are independent). Paused while the PCM
                    //    queue is deep so a slow encoder cannot grow memory
                    //    on a long video. ──
                    if (!audioInputDone && pcmQueue.size < 16 * 1024 * 1024) {
                        val inIndex = audioDecoder!!.dequeueInputBuffer(5_000)
                        if (inIndex >= 0) {
                            progressed = true
                            var queued = false
                            while (!queued) {
                                val sampleMs = audioExtractor!!.sampleTime / 1000
                                if (sampleMs < 0) {
                                    audioDecoder.queueInputBuffer(
                                        inIndex, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                    )
                                    audioInputDone = true
                                    queued = true
                                    break
                                }
                                // Keep a sample if any part overlaps a segment.
                                val overlaps = segments.any {
                                    sampleMs < it.endMs && sampleMs + 100 > it.startMs
                                }
                                if (!overlaps) {
                                    if (!audioExtractor.advance()) {
                                        audioDecoder.queueInputBuffer(
                                            inIndex, 0, 0, 0,
                                            MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                        )
                                        audioInputDone = true
                                        queued = true
                                    }
                                    continue
                                }
                                val buffer = audioDecoder.getInputBuffer(inIndex)
                                val size = if (buffer != null) {
                                    audioExtractor.readSampleData(buffer, 0)
                                } else {
                                    -1
                                }
                                if (size < 0) {
                                    audioDecoder.queueInputBuffer(
                                        inIndex, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                    )
                                    audioInputDone = true
                                } else {
                                    audioDecoder.queueInputBuffer(
                                        inIndex, 0, size,
                                        audioExtractor.sampleTime, 0,
                                    )
                                    audioExtractor.advance()
                                }
                                queued = true
                            }
                        }
                    }

                    // ── Drain audio decoder → PCM queue (kept frames) ──
                    if (!audioDecoderDone) {
                        when (val outIndex =
                            audioDecoder!!.dequeueOutputBuffer(audioInfo, 5_000)) {
                            MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                val out = audioDecoder.outputFormat
                                audioSampleRate = out.intOr(
                                    MediaFormat.KEY_SAMPLE_RATE, audioSampleRate,
                                )
                                audioChannels = out.intOr(
                                    MediaFormat.KEY_CHANNEL_COUNT, audioChannels,
                                ).coerceAtLeast(1)
                                pcmFloat = out.intOr(MediaFormat.KEY_PCM_ENCODING, 2) ==
                                    android.media.AudioFormat.ENCODING_PCM_FLOAT
                                progressed = true
                            }
                            MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                            else -> if (outIndex >= 0) {
                                progressed = true
                                val buffer = audioDecoder.getOutputBuffer(outIndex)
                                if (buffer != null && audioInfo.size > 0) {
                                    buffer.position(audioInfo.offset)
                                    buffer.limit(audioInfo.offset + audioInfo.size)
                                    val kept = keptPcmBytes(
                                        buffer, pcmFloat, audioChannels, outChannels,
                                        audioInfo.presentationTimeUs / 1000,
                                        audioSampleRate, segments,
                                    )
                                    if (kept.isNotEmpty()) pcmQueue += kept
                                }
                                if (audioInfo.flags and
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                                ) {
                                    audioDecoderDone = true
                                }
                                audioDecoder.releaseOutputBuffer(outIndex, false)
                            }
                        }
                    }

                    // ── Feed audio encoder from PCM queue ──
                    if (!audioEncoderDone &&
                        (pcmQueue.isNotEmpty() || audioDecoderDone)
                    ) {
                        val inIndex = audioEncoder!!.dequeueInputBuffer(5_000)
                        if (inIndex >= 0) {
                            progressed = true
                            val buffer = audioEncoder.getInputBuffer(inIndex)
                            val capacity = buffer?.capacity() ?: 0
                            val take = minOf(pcmQueue.size, capacity)
                            val ptsUs = if (audioSampleRate > 0) {
                                pcmFramesWritten * 1_000_000L / audioSampleRate
                            } else {
                                0L
                            }
                            if (buffer != null && take > 0) {
                                buffer.clear()
                                buffer.put(pcmQueue, 0, take)
                                pcmQueue = pcmQueue.copyOfRange(take, pcmQueue.size)
                                pcmFramesWritten += take / (2 * outChannels)
                            }
                            val isEos = audioDecoderDone && pcmQueue.isEmpty()
                            audioEncoder.queueInputBuffer(
                                inIndex, 0, take, ptsUs,
                                if (isEos) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0,
                            )
                        }
                    }

                    // ── Drain audio encoder → muxer ──
                    if (!audioEncoderDone) {
                        when (val outIndex =
                            audioEncoder!!.dequeueOutputBuffer(audioInfo, 5_000)) {
                            MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                muxAudioTrack = muxer.addTrack(audioEncoder.outputFormat)
                                maybeStartMuxer()
                                progressed = true
                            }
                            MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                            else -> if (outIndex >= 0) {
                                progressed = true
                                val buffer = audioEncoder.getOutputBuffer(outIndex)
                                if (buffer != null &&
                                    audioInfo.flags and
                                    MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                                ) {
                                    writeSample(false, buffer, audioInfo)
                                }
                                if (audioInfo.flags and
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                                ) {
                                    audioEncoderDone = true
                                }
                                audioEncoder.releaseOutputBuffer(outIndex, false)
                            }
                        }
                    }
                }

                if (!progressed) Thread.sleep(2)
            }

            if (!muxerStarted) {
                return Result.Failed("Encoder ne output format hi nahi diya — export fail.")
            }
            muxer.stop()
            completedCleanly = true
            onProgress(1f)
            return Result.Success(
                outputDurationMs = timeline.outputDurationMs,
                cutMs = timeline.cutMs,
                hasAudio = hasAudio,
                audioNote = audioNote,
            )
        } catch (e: Exception) {
            return Result.Failed("Export beech mein fail ho gaya (${e.message ?: "error"}).")
        } finally {
            runCatching { videoDecoder?.stop() }
            runCatching { videoDecoder?.release() }
            runCatching { videoEncoder?.stop() }
            runCatching { videoEncoder?.release() }
            runCatching { audioDecoder?.stop() }
            runCatching { audioDecoder?.release() }
            runCatching { audioEncoder?.stop() }
            runCatching { audioEncoder?.release() }
            runCatching { renderer?.release() }
            runCatching { videoExtractor?.release() }
            runCatching { audioExtractor?.release() }
            // A muxer that never stopped cleanly holds a partial file;
            // release without stop and let the caller delete it.
            if (!completedCleanly && muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            frameThread.quitSafely()
            runCatching { videoPfd.close() }
            runCatching { audioPfd?.close() }
            runCatching { outputPfd.close() }
        }
    }

    /**
     * PCM bytes for the frames of one decoded buffer that fall inside
     * [segments], converted to PCM16 with [outChannels]. Frame timing
     * derives from the buffer PTS — sample-accurate enough that cuts do
     * not drift against the video.
     */
    private fun keptPcmBytes(
        buffer: ByteBuffer,
        floatPcm: Boolean,
        inChannels: Int,
        outChannels: Int,
        bufferStartMs: Long,
        sampleRate: Int,
        segments: List<KeepSegment>,
    ): ByteArray {
        val ordered = buffer.order(ByteOrder.LITTLE_ENDIAN)
        val totalSamples = if (floatPcm) ordered.remaining() / 4 else ordered.remaining() / 2
        val frames = totalSamples / inChannels.coerceAtLeast(1)
        if (frames <= 0 || sampleRate <= 0) return ByteArray(0)
        val out = java.io.ByteArrayOutputStream(frames * outChannels * 2)
        for (frame in 0 until frames) {
            val frameMs = bufferStartMs + frame * 1000L / sampleRate
            if (segments.none { frameMs in it }) continue
            for (ch in 0 until outChannels) {
                val srcCh = minOf(ch, inChannels - 1)
                val sampleIndex = frame * inChannels + srcCh
                val value: Int = if (floatPcm) {
                    (ordered.getFloat(sampleIndex * 4).coerceIn(-1f, 1f) * 32767f).toInt()
                } else {
                    ordered.getShort(sampleIndex * 2).toInt()
                }
                out.write(value and 0xff)
                out.write(value shr 8 and 0xff)
            }
        }
        return out.toByteArray()
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(fallback) else fallback
}
