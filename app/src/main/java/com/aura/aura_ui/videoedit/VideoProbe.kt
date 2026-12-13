package com.aura.aura_ui.videoedit

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns

/**
 * What the chosen video actually is — read from its own tracks, never
 * guessed from the file name. A video Iris cannot decode is reported
 * as such before any edit is promised.
 */
data class VideoInfo(
    val displayName: String,
    val durationMs: Long,
    /** Coded size as stored; display size swaps on 90/270 rotation. */
    val codedWidth: Int,
    val codedHeight: Int,
    val rotationDegrees: Int,
    val videoMime: String?,
    val frameRate: Int,
    val audioMime: String?,
    val audioSampleRate: Int,
    val audioChannels: Int,
) {
    val displayWidth: Int get() = if (rotationDegrees % 180 == 90) codedHeight else codedWidth
    val displayHeight: Int get() = if (rotationDegrees % 180 == 90) codedWidth else codedHeight
    val hasVideo: Boolean get() = videoMime != null && codedWidth > 0 && codedHeight > 0
    val hasAudio: Boolean get() = audioMime != null
}

object VideoProbe {

    sealed interface Result {
        data class Ok(val info: VideoInfo) : Result
        data class Failed(val reason: String) : Result
    }

    fun probe(context: Context, uri: Uri): Result {
        val name = displayName(context, uri)
        val extractor = MediaExtractor()
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                extractor.setDataSource(pfd.fileDescriptor)
            } ?: return Result.Failed("Video file khul nahi payi — phir se chuno.")

            var videoMime: String? = null
            var audioMime: String? = null
            var width = 0
            var height = 0
            var rotation = 0
            var frameRate = 30
            var durationUs = 0L
            var sampleRate = 0
            var channels = 0

            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    durationUs = maxOf(durationUs, format.getLong(MediaFormat.KEY_DURATION))
                }
                when {
                    mime.startsWith("video/") && videoMime == null -> {
                        videoMime = mime
                        width = format.intOr(MediaFormat.KEY_WIDTH, 0)
                        height = format.intOr(MediaFormat.KEY_HEIGHT, 0)
                        rotation = format.intOr(MediaFormat.KEY_ROTATION, 0)
                        frameRate = format.intOr(MediaFormat.KEY_FRAME_RATE, 30)
                            .coerceIn(1, 60)
                    }
                    mime.startsWith("audio/") && audioMime == null -> {
                        audioMime = mime
                        sampleRate = format.intOr(MediaFormat.KEY_SAMPLE_RATE, 0)
                        channels = format.intOr(MediaFormat.KEY_CHANNEL_COUNT, 0)
                    }
                }
            }
            if (videoMime == null) {
                return Result.Failed(
                    "Is file mein video track nahi mila — ye sirf audio ya " +
                        "kisi aur format ki file lagti hai.",
                )
            }
            if (durationUs <= 0) {
                return Result.Failed("Video ki lambai padh nahi payi — file kharab ho sakti hai.")
            }
            Result.Ok(
                VideoInfo(
                    displayName = name,
                    durationMs = durationUs / 1000,
                    codedWidth = width,
                    codedHeight = height,
                    rotationDegrees = ((rotation % 360) + 360) % 360,
                    videoMime = videoMime,
                    frameRate = frameRate,
                    audioMime = audioMime,
                    audioSampleRate = sampleRate,
                    audioChannels = channels,
                ),
            )
        } catch (e: Exception) {
            Result.Failed("Video padh nahi payi (${e.message ?: "unknown error"}).")
        } finally {
            extractor.release()
        }
    }

    private fun MediaFormat.intOr(key: String, fallback: Int): Int =
        if (containsKey(key)) runCatching { getInteger(key) }.getOrDefault(fallback) else fallback

    private fun displayName(context: Context, uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "video"
}
