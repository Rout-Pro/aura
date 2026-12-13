package com.aura.aura_ui.guardian

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Voice Guardian fingerprint: synthetic harmonic "voices" with distinct
 * pitch/formants. Same voice (different take) must match far better than a
 * different voice; silence/short audio must be rejected, never enrolled.
 */
class VoiceFingerprintTest {

    /** Harmonic stack with formant boosts + syllable-like amplitude. */
    private fun synthVoice(
        f0: Double,
        formants: List<Pair<Double, Double>>,
        seed: Int,
        tilt: Double = 0.85,
        amRate: Double = 4.0,
        seconds: Double = 2.5,
    ): FloatArray {
        val sr = VoiceFingerprint.SAMPLE_RATE
        val n = (sr * seconds).toInt()
        val random = Random(seed)
        val phases = DoubleArray(30) { random.nextDouble(0.0, 0.3) }
        val out = FloatArray(n)
        var phase = 0.0
        var peak = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / sr
            val f0Now = f0 * (1.0 + 0.04 * sin(2 * PI * 1.3 * t + seed))
            phase += 2 * PI * f0Now / sr
            val am = 0.55 + 0.45 * sin(2 * PI * amRate * t + seed).let { it * it }
            var sample = 0.0
            for (k in 1 until 30) {
                val fk = k * f0
                if (fk > 7600) break
                var amp = Math.pow(tilt, k.toDouble()) / k
                for ((formant, bandwidth) in formants) {
                    val d = fk - formant
                    amp *= 1.0 + 2.5 * exp(-(d * d) / (2 * bandwidth * bandwidth))
                }
                sample += amp * sin(k * phase + phases[k])
            }
            val value = sample * am + random.nextDouble(-0.004, 0.004)
            out[i] = value.toFloat()
            if (kotlin.math.abs(value) > peak) peak = kotlin.math.abs(value)
        }
        val scale = (0.5 / peak).toFloat()
        for (i in out.indices) out[i] *= scale
        return out
    }

    private fun fingerprint(pcm: FloatArray): FloatArray {
        val result = VoiceFingerprint.extract(pcm)
        assertTrue("expected Ok, got $result", result is FingerprintResult.Ok)
        return (result as FingerprintResult.Ok).vector
    }

    private val ownerFormants = listOf(730.0 to 90.0, 1090.0 to 110.0)
    private val otherFormants = listOf(850.0 to 100.0, 1220.0 to 120.0)

    @Test
    fun sameVoiceMatchesBetterThanDifferentVoice() {
        val enroll1 = fingerprint(synthVoice(110.0, ownerFormants, seed = 1))
        val enroll2 = fingerprint(synthVoice(115.0, ownerFormants, seed = 7, amRate = 5.0))
        val template = VoiceFingerprint.templateFrom(listOf(enroll1, enroll2))
        assertNotNull(template)

        val ownerAgain = fingerprint(synthVoice(108.0, ownerFormants, seed = 3, amRate = 3.2))
        val stranger = fingerprint(synthVoice(220.0, otherFormants, seed = 2, tilt = 0.8))

        val ownerScore = VoiceFingerprint.similarity(ownerAgain, template!!)
        val strangerScore = VoiceFingerprint.similarity(stranger, template)
        assertTrue("owner score $ownerScore should be high", ownerScore > 0.9f)
        assertTrue(
            "stranger $strangerScore must score below owner $ownerScore",
            strangerScore < ownerScore - 0.05f,
        )
        assertEquals(
            VoiceVerdict.OWNER,
            VoiceFingerprint.verdict(ownerScore, GuardSensitivity.BALANCED),
        )
    }

    @Test
    fun silenceAndShortAudioAreRejected() {
        assertEquals(
            FingerprintResult.TooQuiet,
            VoiceFingerprint.extract(FloatArray(VoiceFingerprint.SAMPLE_RATE * 3)),
        )
        assertEquals(
            FingerprintResult.TooShort,
            VoiceFingerprint.extract(FloatArray(1000) { 0.5f }),
        )
    }

    @Test
    fun templateFromNothingIsNull() {
        assertNull(VoiceFingerprint.templateFrom(emptyList()))
        assertNull(VoiceFingerprint.templateFrom(listOf(FloatArray(3))))
    }

    @Test
    fun similarityIsBoundedAndSymmetric() {
        val a = fingerprint(synthVoice(110.0, ownerFormants, seed = 1))
        val b = fingerprint(synthVoice(220.0, otherFormants, seed = 2, tilt = 0.8))
        assertEquals(1f, VoiceFingerprint.similarity(a, a), 0.001f)
        assertEquals(
            VoiceFingerprint.similarity(a, b),
            VoiceFingerprint.similarity(b, a),
            0.0001f,
        )
        assertEquals(0f, VoiceFingerprint.similarity(a, FloatArray(3)), 0f)
    }

    @Test
    fun verdictThresholdsPerSensitivity() {
        assertEquals(
            VoiceVerdict.OWNER,
            VoiceFingerprint.verdict(0.95f, GuardSensitivity.STRICT),
        )
        assertEquals(
            VoiceVerdict.UNCERTAIN,
            VoiceFingerprint.verdict(0.90f, GuardSensitivity.STRICT),
        )
        assertEquals(
            VoiceVerdict.NOT_OWNER,
            VoiceFingerprint.verdict(0.70f, GuardSensitivity.RELAXED),
        )
        // Same score, different sensitivity → different verdict.
        assertEquals(
            VoiceVerdict.OWNER,
            VoiceFingerprint.verdict(0.90f, GuardSensitivity.BALANCED),
        )
        assertEquals(
            VoiceVerdict.UNCERTAIN,
            VoiceFingerprint.verdict(0.84f, GuardSensitivity.BALANCED),
        )
    }
}
