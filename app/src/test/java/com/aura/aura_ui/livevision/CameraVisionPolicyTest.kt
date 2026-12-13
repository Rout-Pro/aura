package com.aura.aura_ui.livevision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Camera Vision: permission flow + honest answer composition. */
class CameraVisionPolicyTest {

    @Test
    fun `permission stages map to the right next step`() {
        assertEquals(
            CameraVisionPolicy.NextStep.OPEN_CAMERA,
            CameraVisionPolicy.nextStep(CameraVisionPolicy.PermissionStage.GRANTED),
        )
        assertEquals(
            CameraVisionPolicy.NextStep.EXPLAIN_AND_ASK,
            CameraVisionPolicy.nextStep(CameraVisionPolicy.PermissionStage.NOT_ASKED),
        )
        assertEquals(
            CameraVisionPolicy.NextStep.EXPLAIN_AND_ASK,
            CameraVisionPolicy.nextStep(CameraVisionPolicy.PermissionStage.DENIED_CAN_ASK),
        )
        assertEquals(
            CameraVisionPolicy.NextStep.EXPLAIN_AND_SETTINGS,
            CameraVisionPolicy.nextStep(CameraVisionPolicy.PermissionStage.DENIED_PERMANENT),
        )
    }

    @Test
    fun `denial classification distinguishes permanent denial`() {
        assertEquals(
            CameraVisionPolicy.PermissionStage.DENIED_CAN_ASK,
            CameraVisionPolicy.stageAfterDenial(askedBefore = false, shouldShowRationale = false),
        )
        assertEquals(
            CameraVisionPolicy.PermissionStage.DENIED_CAN_ASK,
            CameraVisionPolicy.stageAfterDenial(askedBefore = true, shouldShowRationale = true),
        )
        assertEquals(
            CameraVisionPolicy.PermissionStage.DENIED_PERMANENT,
            CameraVisionPolicy.stageAfterDenial(askedBefore = true, shouldShowRationale = false),
        )
    }

    @Test
    fun `question kinds classify read vs identify`() {
        assertEquals(
            CameraVisionPolicy.QuestionKind.READ_TEXT,
            CameraVisionPolicy.questionKind("Ispar kya likha hai?"),
        )
        assertEquals(
            CameraVisionPolicy.QuestionKind.WHAT_IS_THIS,
            CameraVisionPolicy.questionKind("Ye kya hai?"),
        )
        assertEquals(
            CameraVisionPolicy.QuestionKind.GENERAL,
            CameraVisionPolicy.questionKind("Iska rang kaisa hai"),
        )
    }

    @Test
    fun `read-text answer prefers on-device OCR`() {
        val a = CameraVisionPolicy.composeAnswer(
            kind = CameraVisionPolicy.QuestionKind.READ_TEXT,
            ocrLines = listOf("Expiry 12/2027"),
            visionAnswer = "something else",
            visionProviderLabel = "Gemini",
            visionConfigured = true,
        )
        assertTrue(a.answered)
        assertEquals("On-device OCR", a.sourceLabel)
        assertTrue(a.text.contains("Expiry 12/2027"))
    }

    @Test
    fun `what-is-this without vision model says NOT CONFIGURED and uses OCR`() {
        val a = CameraVisionPolicy.composeAnswer(
            kind = CameraVisionPolicy.QuestionKind.WHAT_IS_THIS,
            ocrLines = listOf("Paracetamol 500mg"),
            visionAnswer = null,
            visionProviderLabel = null,
            visionConfigured = false,
        )
        assertTrue(a.answered)
        assertTrue(a.text.contains("NOT CONFIGURED"))
        assertTrue(a.text.contains("Paracetamol"))
    }

    @Test
    fun `no OCR and no vision answer is an honest no-answer, never a guess`() {
        val a = CameraVisionPolicy.composeAnswer(
            kind = CameraVisionPolicy.QuestionKind.WHAT_IS_THIS,
            ocrLines = emptyList(),
            visionAnswer = null,
            visionProviderLabel = null,
            visionConfigured = true,
        )
        assertFalse(a.answered)
        assertEquals("No answer", a.sourceLabel)
    }

    @Test
    fun `vision answer is labelled with its provider`() {
        val a = CameraVisionPolicy.composeAnswer(
            kind = CameraVisionPolicy.QuestionKind.WHAT_IS_THIS,
            ocrLines = emptyList(),
            visionAnswer = "Ye ek laal seb hai.",
            visionProviderLabel = "Gemini · gemini-2.5-flash",
            visionConfigured = true,
        )
        assertTrue(a.answered)
        assertTrue(a.sourceLabel.contains("Gemini"))
    }

    @Test
    fun `photo is kept only on explicit save`() {
        assertFalse(CameraVisionPolicy.mayKeepPhoto(userTappedSave = false))
        assertTrue(CameraVisionPolicy.mayKeepPhoto(userTappedSave = true))
    }
}
