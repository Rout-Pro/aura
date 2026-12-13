package com.aura.aura_ui.guardian

import org.junit.Assert.assertEquals
import org.junit.Test

/** v19 Team C: corrupt/NaN voice data fails closed, never OWNER. */
class TeamCAuditGuardianTest {

    @Test
    fun nanScoreIsNotOwner() {
        assertEquals(
            VoiceVerdict.NOT_OWNER,
            VoiceFingerprint.verdict(Float.NaN, GuardSensitivity.BALANCED),
        )
        assertEquals(
            VoiceVerdict.NOT_OWNER,
            VoiceFingerprint.verdict(
                Float.POSITIVE_INFINITY,
                GuardSensitivity.RELAXED,
            ),
        )
    }

    @Test
    fun nanTemplateSimilarityIsZero() {
        val bad = FloatArray(VoiceFingerprint.DIMENSIONS) { Float.NaN }
        val good = FloatArray(VoiceFingerprint.DIMENSIONS) { 0.1f }
        assertEquals(0f, VoiceFingerprint.similarity(bad, good), 0f)
        assertEquals(null, VoiceFingerprint.templateFrom(listOf(bad)))
    }
}
