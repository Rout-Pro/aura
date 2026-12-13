package com.aura.aura_ui.creatorpost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Photo post gate: nothing goes out without explicit confirmation. */
class PostGateTest {

    private fun draft(
        imagePath: String = "/data/ecosystem/creative-1.jpg",
        caption: String = "Meri nayi photo #iris",
        target: PostGate.Target = PostGate.Target.INSTAGRAM,
        installed: Boolean = true,
        fileReady: Boolean = true,
    ) = PostGate.Draft(imagePath, caption, target, installed, fileReady)

    @Test
    fun `unconfirmed draft always needs confirmation naming the target`() {
        val verdict = PostGate.evaluate(draft(), userConfirmed = false)
        assertTrue(verdict is PostGate.Verdict.NeedsConfirmation)
        val question = (verdict as PostGate.Verdict.NeedsConfirmation).question
        assertTrue(question.contains("Instagram"))
        assertTrue(question.contains("Meri nayi photo"))
        // The final tap stays the user's — said out loud in the question.
        assertTrue(question.contains("tumhe khud dabana hoga"))
    }

    @Test
    fun `confirmed installed draft is ready`() {
        assertEquals(
            PostGate.Verdict.Ready,
            PostGate.evaluate(draft(), userConfirmed = true),
        )
        assertEquals(
            PostGate.Verdict.Ready,
            PostGate.evaluate(
                draft(target = PostGate.Target.SAVE_GALLERY),
                userConfirmed = true,
            ),
        )
    }

    @Test
    fun `missing target app is blocked with a working fallback`() {
        val verdict = PostGate.evaluate(
            draft(target = PostGate.Target.WHATSAPP, installed = false),
            userConfirmed = true,
        )
        assertTrue(verdict is PostGate.Verdict.Blocked)
        verdict as PostGate.Verdict.Blocked
        assertTrue(verdict.reason.contains("WhatsApp"))
        assertTrue(verdict.reason.contains("installed nahi"))
        assertEquals(PostGate.Target.SYSTEM_SHARE, verdict.fallback)
    }

    @Test
    fun `missing image file is blocked, never an empty post`() {
        val verdict = PostGate.evaluate(draft(fileReady = false), userConfirmed = true)
        assertTrue(verdict is PostGate.Verdict.Blocked)
    }

    @Test
    fun `empty creation and caption-only gallery save are blocked`() {
        assertTrue(
            PostGate.evaluate(
                draft(imagePath = "", caption = ""),
                userConfirmed = true,
            ) is PostGate.Verdict.Blocked,
        )
        val verdict = PostGate.evaluate(
            draft(imagePath = "", target = PostGate.Target.SAVE_GALLERY),
            userConfirmed = true,
        )
        assertTrue(verdict is PostGate.Verdict.Blocked)
        assertEquals(
            PostGate.Target.SYSTEM_SHARE,
            (verdict as PostGate.Verdict.Blocked).fallback,
        )
    }

    @Test
    fun `text-only share still needs confirmation`() {
        val verdict = PostGate.evaluate(
            draft(imagePath = "", target = PostGate.Target.SYSTEM_SHARE),
            userConfirmed = false,
        )
        assertTrue(verdict is PostGate.Verdict.NeedsConfirmation)
    }
}
