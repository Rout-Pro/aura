package com.aura.aura_ui.livevision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Screen Commentary: when to look, when to speak, when to stop itself. */
class CommentaryPolicyTest {

    private fun snapshot(
        pkg: String = "com.game",
        label: String? = "Game",
        headline: String? = "Level 3",
        texts: List<String> = listOf("Score 100"),
        signature: String = "sig1",
        password: Boolean = false,
        thin: Boolean = false,
        ocr: List<String> = emptyList(),
    ) = CommentaryPolicy.Snapshot(pkg, label, headline, texts, signature, password, thin, ocr)

    private fun tick(
        now: Long = 100_000L,
        started: Long = 0L,
        lastLook: Long = 0L,
        lastVision: Long = 0L,
        thin: Boolean = false,
        visionEnabled: Boolean = true,
        battery: Int = 80,
        charging: Boolean = false,
        interactive: Boolean = true,
    ) = CommentaryPolicy.decideTick(
        now, started, lastLook, lastVision, thin, visionEnabled, battery, charging, interactive,
    )

    @Test
    fun `tree look is throttled, not every tick`() {
        val d = tick(now = 10_000L, lastLook = 8_000L)
        assertTrue(d is CommentaryPolicy.TickDecision.Skip)
    }

    @Test
    fun `vision look only on thin tree, vision on, and interval passed`() {
        val vision = tick(thin = true, lastVision = 0L)
        assertEquals(
            CommentaryPolicy.LookKind.VISION,
            (vision as CommentaryPolicy.TickDecision.Look).kind,
        )
        val tooSoon = tick(now = 100_000L, thin = true, lastVision = 90_000L)
        assertEquals(
            CommentaryPolicy.LookKind.TREE,
            (tooSoon as CommentaryPolicy.TickDecision.Look).kind,
        )
        val visionOff = tick(thin = true, visionEnabled = false)
        assertEquals(
            CommentaryPolicy.LookKind.TREE,
            (visionOff as CommentaryPolicy.TickDecision.Look).kind,
        )
        val richTree = tick(thin = false)
        assertEquals(
            CommentaryPolicy.LookKind.TREE,
            (richTree as CommentaryPolicy.TickDecision.Look).kind,
        )
    }

    @Test
    fun `low battery stops unless charging, unknown battery does not`() {
        assertTrue(tick(battery = 10) is CommentaryPolicy.TickDecision.Stop)
        assertTrue(tick(battery = 10, charging = true) is CommentaryPolicy.TickDecision.Look)
        assertTrue(tick(battery = -1) is CommentaryPolicy.TickDecision.Look)
    }

    @Test
    fun `screen off and session cap stop commentary`() {
        assertTrue(tick(interactive = false) is CommentaryPolicy.TickDecision.Stop)
        assertTrue(
            tick(now = CommentaryPolicy.MAX_SESSION_MS + 1) is
                CommentaryPolicy.TickDecision.Stop,
        )
    }

    @Test
    fun `speech gap is enforced`() {
        assertTrue(CommentaryPolicy.canSpeak(nowMs = 50_000L, lastSpokenAtMs = 0L))
        assertFalse(CommentaryPolicy.canSpeak(nowMs = 55_000L, lastSpokenAtMs = 50_000L))
        assertTrue(CommentaryPolicy.canSpeak(nowMs = 61_000L, lastSpokenAtMs = 50_000L))
    }

    @Test
    fun `first look introduces the screen`() {
        val line = CommentaryPolicy.lineFor(null, snapshot())
        assertNotNull(line)
        assertTrue(line!!.contains("Game"))
    }

    @Test
    fun `unchanged screen stays silent`() {
        val s = snapshot()
        assertNull(CommentaryPolicy.lineFor(s, s.copy()))
    }

    @Test
    fun `new app and new headline are narrated`() {
        val prev = snapshot()
        val newApp = snapshot(pkg = "com.video", label = "Video", signature = "sig2")
        assertTrue(CommentaryPolicy.lineFor(prev, newApp)!!.contains("Video"))
        val newHeadline = snapshot(headline = "Level 4", signature = "sig3")
        assertTrue(CommentaryPolicy.lineFor(prev, newHeadline)!!.contains("Level 4"))
    }

    @Test
    fun `genuinely new text is narrated, layout-only change is not`() {
        val prev = snapshot()
        val fresh = snapshot(texts = listOf("Score 100", "You won a trophy"), signature = "sig4")
        assertTrue(CommentaryPolicy.lineFor(prev, fresh)!!.contains("trophy"))
        val layoutOnly = snapshot(signature = "sig5")
        assertNull(CommentaryPolicy.lineFor(prev, layoutOnly))
    }

    @Test
    fun `password screen contents are never narrated`() {
        assertNull(CommentaryPolicy.lineFor(null, snapshot(password = true)))
        assertNull(
            CommentaryPolicy.lineFor(
                snapshot(),
                snapshot(password = true, headline = "Enter PIN", signature = "sig6"),
            ),
        )
    }

    @Test
    fun `ocr change on a thin screen is narrated`() {
        val prev = snapshot(thin = true, texts = emptyList(), ocr = listOf("Round 1"))
        val curr = snapshot(
            thin = true, texts = emptyList(), signature = "sig7", ocr = listOf("Round 2"),
        )
        assertTrue(CommentaryPolicy.lineFor(prev, curr)!!.contains("Round 2"))
    }
}
