package com.aura.aura_ui.guardian

import android.content.Context
import android.util.Log

// ============================================================================
// VOICE GUARDIAN MANAGER (v18) — enrolment, verification, the short-lived
// "owner session", and the gate other code calls before a consequential
// action.
//
// How identity flows:
//   * Enrol: 2–3 spoken samples → fingerprints → one encrypted template.
//   * Verify: a fresh sample is compared to the template. OWNER opens a
//     3-minute session during which consequential commands (which arrive
//     as text, without audio) are allowed. NOT_OWNER closes any session.
//   * Gate: [check] is the one call executors make. Guard off / not
//     enrolled → Allow (pre-v18 behaviour). Guard on + no fresh session →
//     Deny with the reason spoken back.
//   * [verifyPcm] is the integration point for the voice pipeline: when a
//     future utterance arrives with its audio, check the actual voice and
//     decide from the verdict directly.
//
// Remote SMS note (honest): SMS commands carry no voice, so they cannot be
// voice-checked. They stay protected by the existing owner-number rule;
// Voice Guardian gates voice/text-originated actions on this phone.
// ============================================================================

/** Outcome of one verification attempt, for UI + logs. */
data class VerifyOutcome(
    val verdict: VoiceVerdict?,
    val score: Float,
    val message: String,
)

object VoiceGuardianManager {

    private const val TAG = "VoiceGuardian"

    /** How long one successful verification covers consequential actions. */
    const val SESSION_MS = 3 * 60 * 1000L

    @Volatile
    private var verifiedUntilMs: Long = 0L

    fun sessionVerified(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs < verifiedUntilMs

    fun sessionRemainingMs(nowMs: Long = System.currentTimeMillis()): Long =
        (verifiedUntilMs - nowMs).coerceAtLeast(0L)

    fun markVerified(nowMs: Long = System.currentTimeMillis()) {
        verifiedUntilMs = nowMs + SESSION_MS
    }

    fun clearSession() {
        verifiedUntilMs = 0L
    }

    /**
     * Enrol from recorded PCM samples. Needs at least 2 usable samples so
     * one bad take cannot become the template. Raw PCM is used in memory
     * only and never stored.
     */
    fun enroll(context: Context, samplesPcm: List<FloatArray>): String {
        val store = VoiceGuardianStore.create(context)
        if (!store.isEncrypted) {
            return "Is phone par encrypted storage available nahi hai, isliye " +
                "awaaz save nahi ki — bina encryption ke voiceprint rakhna safe nahi."
        }
        val fingerprints = samplesPcm.mapNotNull { pcm ->
            (VoiceFingerprint.extract(pcm) as? FingerprintResult.Ok)?.vector
        }
        if (fingerprints.size < 2) {
            return "Awaaz saaf nahi mili — shaant jagah par, phone paas rakhkar " +
                "kam se kam 2 sample dobara bolo."
        }
        val template = VoiceFingerprint.templateFrom(fingerprints)
            ?: return "Voiceprint ban nahi paya — dobara try karo."
        if (!store.saveTemplate(template, fingerprints.size)) {
            return "Voiceprint save nahi hua — dobara try karo."
        }
        markVerified()
        Log.i(TAG, "enrolled from ${fingerprints.size} samples")
        return "Ho gaya, Boss — tumhari awaaz enroll ho gayi. Ab Voice " +
            "Guardian on kar sakte ho."
    }

    /** Compare one fresh PCM sample with the enrolled template. */
    fun verify(context: Context, pcm: FloatArray): VerifyOutcome {
        val store = VoiceGuardianStore.create(context)
        val template = store.template()
            ?: return VerifyOutcome(null, 0f, "Abhi koi awaaz enroll nahi hai.")
        return when (val result = VoiceFingerprint.extract(pcm)) {
            is FingerprintResult.Ok -> {
                val score = VoiceFingerprint.similarity(result.vector, template)
                val verdict = VoiceFingerprint.verdict(score, store.sensitivity)
                when (verdict) {
                    VoiceVerdict.OWNER -> {
                        markVerified()
                        VerifyOutcome(
                            verdict, score,
                            "Pehchan liya, Boss — ye tumhari awaaz hai. " +
                                "Agle 3 minute bade kaam chalenge.",
                        )
                    }
                    VoiceVerdict.UNCERTAIN -> VerifyOutcome(
                        verdict, score,
                        "Awaaz milti-julti hai par pakki nahi — thoda saaf " +
                            "dobara bolo.",
                    )
                    VoiceVerdict.NOT_OWNER -> {
                        clearSession()
                        VerifyOutcome(
                            verdict, score,
                            "Ye awaaz enroll ki gayi awaaz se nahi mili.",
                        )
                    }
                }
            }
            FingerprintResult.TooQuiet -> VerifyOutcome(
                null, 0f,
                "Awaaz bahut dheemi ya saaf nahi mili — paas se, normal " +
                    "awaaz mein bolo.",
            )
            FingerprintResult.TooShort -> VerifyOutcome(
                null, 0f, "Sample bahut chhota tha — poora vaakya bolo.",
            )
        }
    }

    /**
     * The gate: call before running a consequential action that arrived
     * without audio (typed/deterministic command). See GuardPolicy.
     */
    fun check(context: Context, action: GuardAction): GuardDecision {
        val store = VoiceGuardianStore.create(context)
        return GuardPolicy.decide(
            action = action,
            guardEnabled = store.enabled,
            enrolled = store.enrolled,
            sessionVerified = sessionVerified(),
        )
    }

    /**
     * Voice-pipeline integration: decide from the utterance's own audio.
     * OWNER also refreshes the session; NOT_OWNER clears it.
     */
    fun verifyPcm(context: Context, action: GuardAction, pcm: FloatArray): GuardDecision {
        val store = VoiceGuardianStore.create(context)
        if (!store.enabled || !store.enrolled || !action.consequential) {
            return GuardPolicy.decide(action, store.enabled, store.enrolled, sessionVerified())
        }
        val outcome = verify(context, pcm)
        return GuardPolicy.decideFromVerdict(action, true, true, outcome.verdict)
    }
}
