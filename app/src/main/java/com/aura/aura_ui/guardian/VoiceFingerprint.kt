package com.aura.aura_ui.guardian

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

// ============================================================================
// VOICE FINGERPRINT (Voice Guardian, v18) — a light, fully on-device speaker
// fingerprint. No network, no external service, no model download.
//
// Method: classic MFCC statistics, small enough to run in milliseconds on a
// phone CPU:
//   PCM (16 kHz mono) → pre-emphasis → 25 ms frames / 10 ms hop → Hamming →
//   512-point FFT → 26-band mel filterbank → log energies → DCT-II →
//   MFCC c1..c12 per voiced frame → mean + standard deviation across frames,
//   plus median pitch (autocorrelation) statistics. The result is a fixed
//   26-dimension, L2-normalised vector. Two voices are compared by cosine
//   similarity.
//
// HONEST LIMITS (also shown in the UI — do not soften these):
//   * This is a convenience lock, NOT bank-grade biometrics. A similar voice,
//     a recording of the owner, or a quiet room vs a noisy street can fool it
//     in either direction.
//   * It is text-independent: it compares voice timbre/pitch statistics, not
//     the words spoken, so any sentence works for enrolment and checking.
//   * Raw audio is never stored or sent anywhere by this code: the caller
//     hands in PCM, gets back 26 floats, and the PCM can be dropped.
// ============================================================================

/** How strict the owner match must be. Thresholds are cosine similarities. */
enum class GuardSensitivity(val ownerThreshold: Float, val label: String) {
    RELAXED(0.82f, "Relaxed"),
    BALANCED(0.88f, "Balanced"),
    STRICT(0.93f, "Strict"),
    ;

    companion object {
        fun fromName(name: String?): GuardSensitivity =
            entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

/** What a fresh voice sample looks like against the enrolled template. */
enum class VoiceVerdict { OWNER, UNCERTAIN, NOT_OWNER }

/** Result of extracting a fingerprint from one spoken sample. */
sealed interface FingerprintResult {
    data class Ok(val vector: FloatArray, val voicedFrames: Int) : FingerprintResult {
        // FloatArray in a data class: identity equality is fine here (never
        // compared), but keep equals/hashCode honest anyway.
        override fun equals(other: Any?): Boolean =
            other is Ok && voicedFrames == other.voicedFrames && vector.contentEquals(other.vector)

        override fun hashCode(): Int = 31 * voicedFrames + vector.contentHashCode()
    }

    /** Too little voiced speech (silence, whisper, mic blocked). */
    data object TooQuiet : FingerprintResult

    /** Sample shorter than the minimum usable speech. */
    data object TooShort : FingerprintResult
}

object VoiceFingerprint {

    const val SAMPLE_RATE = 16_000
    const val DIMENSIONS = 26

    /** Width of the "not sure" band below the owner threshold. */
    const val UNCERTAIN_BAND = 0.06f

    private const val FRAME = 400 // 25 ms at 16 kHz
    private const val HOP = 160 // 10 ms
    private const val FFT_SIZE = 512
    private const val MEL_FILTERS = 26
    private const val MFCC_COUNT = 12 // c1..c12 (c0 = loudness, dropped)
    private const val MIN_VOICED_FRAMES = 30 // ≈0.3 s of voiced speech
    private const val MIN_SAMPLES = SAMPLE_RATE // 1 s absolute floor

    /**
     * Extract a fingerprint from mono PCM in [-1, 1] at [SAMPLE_RATE].
     * Pure and deterministic — unit-tested with synthetic voices.
     */
    fun extract(pcm: FloatArray): FingerprintResult {
        if (pcm.size < MIN_SAMPLES) return FingerprintResult.TooShort

        // Pre-emphasis: lifts high frequencies the voice tract suppresses.
        val emphasized = FloatArray(pcm.size)
        emphasized[0] = pcm[0]
        for (i in 1 until pcm.size) emphasized[i] = pcm[i] - 0.97f * pcm[i - 1]

        val frameCount = 1 + (emphasized.size - FRAME) / HOP
        if (frameCount <= 0) return FingerprintResult.TooShort

        // Per-frame RMS on the ORIGINAL signal decides "voiced" — silence and
        // room noise between words must not dilute the template.
        val rms = FloatArray(frameCount)
        var maxRms = 0f
        for (f in 0 until frameCount) {
            var sum = 0.0
            val start = f * HOP
            for (i in 0 until FRAME) {
                val s = pcm[start + i].toDouble()
                sum += s * s
            }
            rms[f] = sqrt(sum / FRAME).toFloat()
            if (rms[f] > maxRms) maxRms = rms[f]
        }
        if (maxRms < 0.01f) return FingerprintResult.TooQuiet
        val voicedThreshold = max(0.008f, maxRms * 0.18f)

        val mfccSum = DoubleArray(MFCC_COUNT)
        val mfccSqSum = DoubleArray(MFCC_COUNT)
        val logPitches = mutableListOf<Double>()
        var voiced = 0

        val window = hamming(FRAME)
        val re = DoubleArray(FFT_SIZE)
        val im = DoubleArray(FFT_SIZE)
        val filters = melFilterbank()

        for (f in 0 until frameCount) {
            if (rms[f] < voicedThreshold) continue
            val start = f * HOP
            for (i in 0 until FFT_SIZE) {
                re[i] = if (i < FRAME) emphasized[start + i] * window[i].toDouble() else 0.0
                im[i] = 0.0
            }
            fft(re, im)
            val power = DoubleArray(FFT_SIZE / 2 + 1) { k -> re[k] * re[k] + im[k] * im[k] }
            val logEnergies = DoubleArray(MEL_FILTERS) { m ->
                var e = 0.0
                val filter = filters[m]
                for (k in power.indices) e += power[k] * filter[k]
                ln(max(e, 1e-10))
            }
            // DCT-II, keep c1..c12.
            for (c in 1..MFCC_COUNT) {
                var v = 0.0
                for (m in 0 until MEL_FILTERS) {
                    v += logEnergies[m] * cos(PI * c * (m + 0.5) / MEL_FILTERS)
                }
                mfccSum[c - 1] += v
                mfccSqSum[c - 1] += v * v
            }
            pitchLog(pcm, start)?.let { logPitches += it }
            voiced++
        }
        if (voiced < MIN_VOICED_FRAMES) return FingerprintResult.TooQuiet

        val vector = FloatArray(DIMENSIONS)
        for (c in 0 until MFCC_COUNT) {
            val mean = mfccSum[c] / voiced
            val variance = max(0.0, mfccSqSum[c] / voiced - mean * mean)
            // Fixed scales so no single statistic dominates the cosine.
            vector[c] = (mean / 10.0).toFloat()
            vector[MFCC_COUNT + c] = (sqrt(variance) / 1.5).toFloat()
        }
        // Pitch: centred log-F0 (ln 150 Hz ≈ 5.0) and its spread. Missing
        // pitch (unvoiced-heavy sample) contributes neutral zeros.
        if (logPitches.size >= 8) {
            val sorted = logPitches.sorted()
            val median = sorted[sorted.size / 2]
            val mean = logPitches.average()
            val spread = sqrt(logPitches.sumOf { (it - mean) * (it - mean) } / logPitches.size)
            vector[24] = ((median - 5.0) * 3.0).toFloat()
            vector[25] = (spread * 2.0).toFloat()
        }
        return FingerprintResult.Ok(normalize(vector), voiced)
    }

    /**
     * Build an enrolment template from several sample fingerprints: the
     * mean direction, re-normalised. Null when there is nothing to average.
     */
    fun templateFrom(samples: List<FloatArray>): FloatArray? {
        val usable = samples.filter {
            it.size == DIMENSIONS && it.all { v -> v.isFinite() }
        }
        if (usable.isEmpty()) return null
        val mean = FloatArray(DIMENSIONS)
        for (sample in usable) for (i in 0 until DIMENSIONS) mean[i] += sample[i]
        for (i in 0 until DIMENSIONS) mean[i] /= usable.size
        val norm = sqrt(mean.sumOf { (it * it).toDouble() })
        if (norm < 1e-6) return null
        return normalize(mean)
    }

    /** Cosine similarity in [-1, 1]; 0 when either side is unusable. */
    fun similarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        if (a.any { !it.isFinite() } || b.any { !it.isFinite() }) return 0f
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na < 1e-12 || nb < 1e-12) return 0f
        return (dot / (sqrt(na) * sqrt(nb))).toFloat().coerceIn(-1f, 1f)
    }

    /** Verdict for [score] under [sensitivity]. Pure — unit-tested. */
    fun verdict(score: Float, sensitivity: GuardSensitivity): VoiceVerdict = when {
        !score.isFinite() -> VoiceVerdict.NOT_OWNER
        score >= sensitivity.ownerThreshold -> VoiceVerdict.OWNER
        score >= sensitivity.ownerThreshold - UNCERTAIN_BAND -> VoiceVerdict.UNCERTAIN
        else -> VoiceVerdict.NOT_OWNER
    }

    private fun normalize(v: FloatArray): FloatArray {
        val norm = sqrt(v.sumOf { (it * it).toDouble() })
        if (norm < 1e-9) return v
        return FloatArray(v.size) { (v[it] / norm).toFloat() }
    }

    private fun hamming(n: Int): FloatArray =
        FloatArray(n) { (0.54 - 0.46 * cos(2.0 * PI * it / (n - 1))).toFloat() }

    /** Iterative radix-2 FFT, in place. [re]/[im] length must be a power of 2. */
    private fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j or bit
            if (i < j) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang)
            val wi = kotlin.math.sin(ang)
            var i = 0
            while (i < n) {
                var cwr = 1.0
                var cwi = 0.0
                for (k in 0 until len / 2) {
                    val ur = re[i + k]
                    val ui = im[i + k]
                    val vr = re[i + k + len / 2] * cwr - im[i + k + len / 2] * cwi
                    val vi = re[i + k + len / 2] * cwi + im[i + k + len / 2] * cwr
                    re[i + k] = ur + vr
                    im[i + k] = ui + vi
                    re[i + k + len / 2] = ur - vr
                    im[i + k + len / 2] = ui - vi
                    val nextWr = cwr * wr - cwi * wi
                    cwi = cwr * wi + cwi * wr
                    cwr = nextWr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** 26 triangular mel filters over FFT power bins, 80 Hz – 7.6 kHz. */
    private fun melFilterbank(): Array<DoubleArray> {
        fun hzToMel(hz: Double) = 2595.0 * log10(1.0 + hz / 700.0)
        fun melToHz(mel: Double) = 700.0 * (10.0.pow(mel / 2595.0) - 1.0)
        val lowMel = hzToMel(80.0)
        val highMel = hzToMel(7600.0)
        val points = IntArray(MEL_FILTERS + 2) { i ->
            val hz = melToHz(lowMel + (highMel - lowMel) * i / (MEL_FILTERS + 1))
            ((FFT_SIZE + 1) * hz / SAMPLE_RATE).toInt().coerceIn(0, FFT_SIZE / 2)
        }
        return Array(MEL_FILTERS) { m ->
            val filter = DoubleArray(FFT_SIZE / 2 + 1)
            val left = points[m]
            val centre = points[m + 1]
            val right = points[m + 2]
            for (k in left until centre) {
                if (centre > left) filter[k] = (k - left).toDouble() / (centre - left)
            }
            for (k in centre until right) {
                if (right > centre) filter[k] = (right - k).toDouble() / (right - centre)
            }
            filter
        }
    }

    /**
     * ln(F0) for one frame via normalised autocorrelation, or null when the
     * frame does not look periodic (fricatives, noise). Lag range covers
     * 50–400 Hz at 16 kHz.
     */
    private fun pitchLog(pcm: FloatArray, start: Int): Double? {
        val minLag = SAMPLE_RATE / 400 // 40
        val maxLag = min(SAMPLE_RATE / 50, FRAME - 1) // 320
        var energy = 0.0
        for (i in 0 until FRAME) energy += pcm[start + i].toDouble().pow(2)
        if (energy < 1e-6) return null
        var bestLag = -1
        var bestCorr = 0.35 // periodicity floor
        for (lag in minLag..maxLag) {
            var corr = 0.0
            val count = FRAME - lag
            for (i in 0 until count) {
                corr += pcm[start + i].toDouble() * pcm[start + i + lag]
            }
            corr /= energy
            if (corr > bestCorr) {
                bestCorr = corr
                bestLag = lag
            }
        }
        if (bestLag <= 0) return null
        return ln(SAMPLE_RATE.toDouble() / bestLag)
    }
}
