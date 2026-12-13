package com.aura.aura_ui.videoedit

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Video Auto-Edit — the pure decision layer (Iris v19, TEAM H).
 *
 * Everything here is Android-free and unit-tested: which parts of the
 * video survive the silence cut, what the 9:16 Shorts crop is, where
 * captions land on the OUTPUT timeline, and how an input timestamp maps
 * to an output timestamp. The Android pipeline ([VideoExporter],
 * [SilenceAnalyzer], [CaptionTranscriber]) only executes this plan; it
 * makes no editing decisions of its own, so the plan the user sees
 * before export is the plan that gets exported.
 */

/** One kept span of the source video, in source-timeline milliseconds. */
data class KeepSegment(val startMs: Long, val endMs: Long) {
    val durationMs: Long get() = max(0L, endMs - startMs)
    operator fun contains(ms: Long): Boolean = ms in startMs until endMs
}

/** Loudness of one analysis window: [startMs] on the source timeline. */
data class LoudnessWindow(val startMs: Long, val durationMs: Long, val rmsDb: Double)

object SilencePlanner {

    /** Analysis window the analyzer reports; planner maths assumes it. */
    const val WINDOW_MS = 100L

    /** A silence shorter than this is a natural pause, not dead air. */
    const val MIN_SILENCE_MS = 700L

    /** Kept audio is padded so words are not clipped at the cut. */
    const val PAD_MS = 180L

    /** Kept spans shorter than this merge into their neighbours. */
    const val MIN_KEEP_MS = 350L

    /**
     * Adaptive silence threshold: the noise floor is the 10th-percentile
     * window; anything within [marginDb] of it counts as silence. The
     * result is clamped so a loud room does not eat speech and a silent
     * track does not keep everything.
     */
    fun thresholdDb(windows: List<LoudnessWindow>, marginDb: Double = 9.0): Double {
        if (windows.isEmpty()) return -42.0
        val sorted = windows.map { it.rmsDb }.sorted()
        val floor = sorted[(sorted.size / 10).coerceIn(0, sorted.lastIndex)]
        return (floor + marginDb).coerceIn(-52.0, -30.0)
    }

    /**
     * Keep-segments for [durationMs] of video given loudness [windows].
     * Only silences of at least [MIN_SILENCE_MS] are cut; kept spans get
     * [PAD_MS] of breathing room. If the whole track is silent (or there
     * are no windows — no audio track), the honest plan keeps everything:
     * cutting a video to nothing is never the right edit.
     */
    fun keepSegments(
        windows: List<LoudnessWindow>,
        durationMs: Long,
        thresholdDb: Double = thresholdDb(windows),
    ): List<KeepSegment> {
        if (durationMs <= 0) return emptyList()
        if (windows.isEmpty()) return listOf(KeepSegment(0, durationMs))

        // Raw speech spans from loud windows.
        val speech = mutableListOf<KeepSegment>()
        for (w in windows.sortedBy { it.startMs }) {
            if (w.rmsDb <= thresholdDb) continue
            val end = min(durationMs, w.startMs + w.durationMs)
            val last = speech.lastOrNull()
            if (last != null && w.startMs - last.endMs < MIN_SILENCE_MS) {
                speech[speech.lastIndex] = KeepSegment(last.startMs, max(last.endMs, end))
            } else {
                speech += KeepSegment(w.startMs, end)
            }
        }
        if (speech.isEmpty()) return listOf(KeepSegment(0, durationMs))

        // Pad, clamp, merge overlaps created by padding.
        val padded = mutableListOf<KeepSegment>()
        for (s in speech) {
            val seg = KeepSegment(
                max(0L, s.startMs - PAD_MS),
                min(durationMs, s.endMs + PAD_MS),
            )
            val last = padded.lastOrNull()
            if (last != null && seg.startMs <= last.endMs) {
                padded[padded.lastIndex] = KeepSegment(last.startMs, max(last.endMs, seg.endMs))
            } else {
                padded += seg
            }
        }
        // Drop crumbs too short to be a real moment, unless that empties the plan.
        val kept = padded.filter { it.durationMs >= MIN_KEEP_MS }
        return kept.ifEmpty { padded }
    }

    /** RMS in dBFS of 16-bit PCM samples; digital silence floors at -90. */
    fun rmsDb(samples: ShortArray, count: Int = samples.size): Double {
        if (count <= 0) return -90.0
        var sum = 0.0
        for (i in 0 until count) {
            val v = samples[i] / 32768.0
            sum += v * v
        }
        val rms = sqrt(sum / count)
        return if (rms <= 0.0) -90.0 else max(-90.0, 20.0 * log10(rms))
    }
}

/**
 * Maps source-timeline time to output-timeline time across the cuts.
 * A source instant inside a cut maps to the output instant where the
 * next kept segment begins (captions spanning a cut land there).
 */
class TimelineMap(val segments: List<KeepSegment>) {

    val outputDurationMs: Long = segments.sumOf { it.durationMs }
    val sourceDurationMs: Long = segments.lastOrNull()?.endMs ?: 0L
    val cutMs: Long get() = max(0L, sourceDurationMs - outputDurationMs)

    fun isKept(sourceMs: Long): Boolean = segments.any { sourceMs in it }

    /** Output ms for a kept source instant; null when it was cut away. */
    fun toOutputMs(sourceMs: Long): Long? {
        var offset = 0L
        for (s in segments) {
            if (sourceMs in s) return offset + (sourceMs - s.startMs)
            offset += s.durationMs
        }
        return null
    }

    /** Output ms for any source instant, clamping cut instants forward. */
    fun toOutputMsClamped(sourceMs: Long): Long {
        var offset = 0L
        for (s in segments) {
            if (sourceMs < s.startMs) return offset
            if (sourceMs in s) return offset + (sourceMs - s.startMs)
            offset += s.durationMs
        }
        return outputDurationMs
    }
}

object CropMath {

    /** Center-crop rectangle in display-oriented source pixels. */
    data class CropRect(val left: Int, val top: Int, val width: Int, val height: Int)

    data class ShortsPlan(
        val crop: CropRect,
        val outputWidth: Int,
        val outputHeight: Int,
        /** True when the source is already 9:16 (or narrower) — no crop needed. */
        val alreadyVertical: Boolean,
    )

    private fun even(v: Int): Int = if (v % 2 == 0) v else v - 1

    /**
     * 9:16 center crop for a [displayWidth]x[displayHeight] source
     * (rotation already applied). Output height is capped at 1920 and
     * never upscaled beyond the cropped source. All dimensions even —
     * H.264 requires it.
     */
    fun shortsPlan(displayWidth: Int, displayHeight: Int): ShortsPlan {
        require(displayWidth > 0 && displayHeight > 0) { "bad source size" }
        val targetRatio = 9.0 / 16.0
        val sourceRatio = displayWidth.toDouble() / displayHeight
        val crop = if (sourceRatio > targetRatio) {
            val w = even((displayHeight * targetRatio).toInt()).coerceAtLeast(2)
            CropRect(left = (displayWidth - w) / 2, top = 0, width = w, height = even(displayHeight))
        } else {
            val h = even((displayWidth / targetRatio).toInt()).coerceAtLeast(2)
            CropRect(left = 0, top = (displayHeight - h) / 2, width = even(displayWidth), height = h)
        }
        val outH = even(min(crop.height, 1920)).coerceAtLeast(2)
        val outW = even((outH * targetRatio).toInt()).coerceAtLeast(2)
        return ShortsPlan(
            crop = crop,
            outputWidth = outW,
            outputHeight = outH,
            alreadyVertical = sourceRatio <= targetRatio + 0.01,
        )
    }

    /** Output size when the user keeps the original framing (no crop). */
    fun originalPlan(displayWidth: Int, displayHeight: Int): ShortsPlan {
        val scale = min(1.0, 1920.0 / max(displayWidth, displayHeight))
        return ShortsPlan(
            crop = CropRect(0, 0, even(displayWidth), even(displayHeight)),
            outputWidth = even((displayWidth * scale).toInt()).coerceAtLeast(2),
            outputHeight = even((displayHeight * scale).toInt()).coerceAtLeast(2),
            alreadyVertical = displayHeight >= displayWidth,
        )
    }
}

/** One burned-in caption on the OUTPUT timeline. */
data class CaptionCue(val startMs: Long, val endMs: Long, val text: String)

enum class CaptionSource {
    /** On-device speech model transcribed the audio (chunk-level timing). */
    ON_DEVICE_SPEECH,

    /** The user typed the text; timing is spread by length, not heard. */
    MANUAL,

    NONE,
}

object CaptionPlanner {

    /** Reading speed the manual spread assumes. */
    const val CHARS_PER_SECOND = 14.0
    const val MAX_CUE_CHARS = 84
    const val MIN_CUE_MS = 900L

    /**
     * Split user-typed [text] into cues spread across [outputDurationMs]
     * proportional to cue length. Honest manual timing: Iris did not
     * hear the words, so the UI labels this as manual.
     */
    fun manualCues(text: String, outputDurationMs: Long): List<CaptionCue> {
        val chunks = chunkText(text)
        if (chunks.isEmpty() || outputDurationMs <= 0) return emptyList()
        val totalChars = chunks.sumOf { it.length }.toDouble()
        val cues = mutableListOf<CaptionCue>()
        var cursor = 0L
        chunks.forEachIndexed { i, chunk ->
            val span = if (i == chunks.lastIndex) {
                outputDurationMs - cursor
            } else {
                max(MIN_CUE_MS, (outputDurationMs * chunk.length / totalChars).toLong())
            }
            val end = min(outputDurationMs, cursor + span)
            if (end > cursor) cues += CaptionCue(cursor, end, chunk)
            cursor = end
        }
        return cues
    }

    /**
     * Remap source-timeline transcript cues onto the output timeline.
     * A cue fully inside a cut is dropped; a cue straddling a cut is
     * clamped to the kept part. Overlapping results merge by keeping the
     * earlier start (the exporter shows one cue at a time).
     */
    fun remapCues(cues: List<CaptionCue>, map: TimelineMap): List<CaptionCue> {
        val out = mutableListOf<CaptionCue>()
        for (cue in cues.sortedBy { it.startMs }) {
            if (cue.text.isBlank()) continue
            val start = map.toOutputMsClamped(cue.startMs)
            val end = map.toOutputMsClamped(cue.endMs)
            if (end - start < 200L) continue
            val last = out.lastOrNull()
            if (last != null && start < last.endMs) {
                out[out.lastIndex] = CaptionCue(last.startMs, max(last.endMs, end), last.text)
            } else {
                out += CaptionCue(start, end, cue.text.trim())
            }
        }
        return out
    }

    /** Sentence/line chunks of at most [MAX_CUE_CHARS], words never split. */
    fun chunkText(text: String): List<String> {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return emptyList()
        val chunks = mutableListOf<String>()
        var current = StringBuilder()
        for (word in cleaned.split(' ')) {
            if (current.isNotEmpty() && current.length + 1 + word.length > MAX_CUE_CHARS) {
                chunks += current.toString()
                current = StringBuilder()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(word)
        }
        if (current.isNotEmpty()) chunks += current.toString()
        return chunks
    }
}

/**
 * Deterministic title/hashtag SUGGESTIONS from the words the user or the
 * transcript actually provided. No model is consulted and the UI says
 * "suggestion" — Iris does not pretend she watched and understood.
 */
object TitleSuggester {

    data class Suggestion(val titles: List<String>, val hashtags: List<String>)

    private val STOP = setOf(
        "the", "a", "an", "and", "or", "to", "of", "in", "is", "it", "i", "you",
        "hai", "hain", "ka", "ki", "ke", "mein", "aur", "bhi", "ye", "wo", "se",
        "par", "kya", "nahi", "mera", "meri", "hum", "tum", "main", "kar", "karo",
    )

    /** Camera/app default names: a known prefix plus only digits/spaces. */
    private val GENERIC_FILENAME = Regex(
        "(?i)(vid|img|dsc|mov|pxl|photo|image|video|screenshot|screenrecording)[\\s_\\-]*\\d*",
    )

    fun suggest(sourceName: String, captionText: String, vertical: Boolean): Suggestion {
        val fromName = sourceName.substringBeforeLast('.')
            .replace(Regex("[_\\-]+"), " ")
            .replace(Regex("\\s+"), " ").trim()
        // A generic camera filename ("VID 2026", "IMG 0042") carries no
        // subject — neither its title nor its words may be suggested.
        val genericName = GENERIC_FILENAME.matches(fromName)
        val nameWords = if (genericName) emptyList()
            else fromName.lowercase().split(Regex("[^a-z0-9]+"))
        val words = (captionText.lowercase().split(Regex("[^a-z0-9]+")) + nameWords)
            .filter { it.length >= 3 && it !in STOP && it.any { c -> c.isLetter() } }
        val keywords = words.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.map { it.key }.distinct().take(6)

        val titles = mutableListOf<String>()
        if (!genericName && fromName.length in 4..70 && fromName.any { it.isLetter() }) {
            titles += fromName.replaceFirstChar { it.uppercase() }
        }
        if (keywords.size >= 2) {
            titles += keywords.take(3).joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        }
        if (titles.isEmpty()) titles += if (vertical) "My Short" else "My Video"

        val tags = keywords.map { "#$it" }.toMutableList()
        if (vertical) tags += listOf("#shorts", "#viral")
        else tags += "#video"
        return Suggestion(titles.distinct().take(3), tags.distinct().take(8))
    }
}

/**
 * Pure PCM helpers for the transcription path: downmix + resample to the
 * 16 kHz mono the on-device speech model expects. Linear interpolation —
 * adequate for speech recognition, and honest about being simple.
 */
object PcmResampler {

    /** Interleaved PCM16 [channels] → mono PCM16. */
    fun toMono(samples: ShortArray, channels: Int): ShortArray {
        if (channels <= 1) return samples
        val frames = samples.size / channels
        val out = ShortArray(frames)
        for (f in 0 until frames) {
            var sum = 0
            for (c in 0 until channels) sum += samples[f * channels + c]
            out[f] = (sum / channels).toShort()
        }
        return out
    }

    /** Mono PCM16 at [fromRate] → mono PCM16 at [toRate]. */
    fun resample(samples: ShortArray, fromRate: Int, toRate: Int): ShortArray {
        if (fromRate == toRate || samples.isEmpty()) return samples
        val outSize = (samples.size.toLong() * toRate / fromRate).toInt()
        val out = ShortArray(outSize)
        val step = fromRate.toDouble() / toRate
        for (i in 0 until outSize) {
            val pos = i * step
            val idx = pos.toInt().coerceAtMost(samples.lastIndex)
            val frac = pos - idx
            val next = samples[min(idx + 1, samples.lastIndex)]
            out[i] = (samples[idx] + (next - samples[idx]) * frac).toInt().toShort()
        }
        return out
    }

    fun toBytes(samples: ShortArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            out[2 * i] = (samples[i].toInt() and 0xff).toByte()
            out[2 * i + 1] = (samples[i].toInt() shr 8 and 0xff).toByte()
        }
        return out
    }
}
