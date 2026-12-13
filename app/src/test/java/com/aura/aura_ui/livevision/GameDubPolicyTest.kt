package com.aura.aura_ui.livevision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Game Hindi Dub: Hindi andaaz, same honesty rules as commentary. */
class GameDubPolicyTest {

    private fun snapshot(
        pkg: String = "com.game",
        label: String? = "Game",
        headline: String? = "Level 3",
        texts: List<String> = listOf("Score 100"),
        signature: String = "sig1",
        password: Boolean = false,
        thin: Boolean = true,
        ocr: List<String> = emptyList(),
    ) = CommentaryPolicy.Snapshot(pkg, label, headline, texts, signature, password, thin, ocr)

    @Test
    fun `first line opens the dub and names the game`() {
        val line = GameDubPolicy.lineFor(null, snapshot(), lineCount = 0)
        assertNotNull(line)
        assertTrue(line!!.contains("Game"))
        assertTrue(line.contains("Score 100"))
    }

    @Test
    fun `password screen is never narrated`() {
        assertNull(GameDubPolicy.lineFor(null, snapshot(password = true), 0))
        assertNull(
            GameDubPolicy.lineFor(
                snapshot(), snapshot(password = true, signature = "sig2"), 1,
            ),
        )
    }

    @Test
    fun `unchanged screen stays quiet`() {
        val s = snapshot()
        assertNull(GameDubPolicy.lineFor(s, s.copy(), 3))
    }

    @Test
    fun `score change is called out with the real number`() {
        val prev = snapshot(texts = listOf("Score 100"), signature = "a")
        val curr = snapshot(texts = listOf("Score 250"), signature = "b")
        val line = GameDubPolicy.lineFor(prev, curr, lineCount = 1)
        assertNotNull(line)
        assertTrue(line!!.contains("250"))
    }

    @Test
    fun `no invented events when nothing readable changed`() {
        val prev = snapshot(signature = "a")
        val curr = snapshot(signature = "b") // scroll/layout only
        assertNull(GameDubPolicy.lineFor(prev, curr, 2))
    }

    @Test
    fun `new headline gets a reaction with the real headline`() {
        val prev = snapshot(headline = "Level 3", signature = "a")
        val curr = snapshot(headline = "Victory", signature = "b")
        val line = GameDubPolicy.lineFor(prev, curr, lineCount = 0)
        assertNotNull(line)
        assertTrue(line!!.contains("Victory"))
    }

    @Test
    fun `filler is rate limited and claims nothing`() {
        assertNull(GameDubPolicy.fillerLine(nowMs = 10_000, lastSpokenAtMs = 0, 0))
        assertNull(
            GameDubPolicy.fillerLine(nowMs = 20_000, lastSpokenAtMs = 10_000, 0),
        )
        val filler = GameDubPolicy.fillerLine(
            nowMs = 10_000 + GameDubPolicy.FILLER_AFTER_MS,
            lastSpokenAtMs = 10_000,
            lineCount = 0,
        )
        assertNotNull(filler)
        // Generic only: no score/win/kill claims.
        assertTrue(!filler!!.contains("jeet", ignoreCase = true))
        assertTrue(!filler.contains("score", ignoreCase = true))
    }

    @Test
    fun `dub limits are tighter than standard commentary`() {
        assertTrue(GameDubPolicy.MAX_SESSION_MS < CommentaryPolicy.MAX_SESSION_MS)
        assertTrue(GameDubPolicy.LOW_BATTERY_PCT > CommentaryPolicy.LOW_BATTERY_PCT)
        assertTrue(GameDubPolicy.MIN_SPEAK_GAP_MS < CommentaryPolicy.MIN_SPEAK_GAP_MS)
    }

    @Test
    fun `numbers are read only when really on screen`() {
        val none = GameDubPolicy.numbersOnScreen(
            snapshot(texts = listOf("Pause", "Settings"), headline = null),
        )
        assertEquals(emptyMap<String, String>(), none)
        val some = GameDubPolicy.numbersOnScreen(
            snapshot(texts = listOf("Health: 80", "Coins 1,200")),
        )
        assertEquals("80", some["health"])
        assertEquals("1,200", some["coins"])
    }
}
