package com.aura.aura_ui.videoedit

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Video Auto-Edit pure logic: silence cuts, 9:16 crop, captions, titles. */
class EditPlanTest {

    private fun windows(vararg dbPerSecond: Double): List<LoudnessWindow> =
        dbPerSecond.flatMapIndexed { sec, db ->
            (0 until 10).map { i ->
                LoudnessWindow((sec * 1000 + i * 100).toLong(), 100, db)
            }
        }

    // ── Silence ───────────────────────────────────────────────────────

    @Test
    fun `long silence is cut, speech is kept with padding`() {
        // 2s speech, 3s silence, 2s speech.
        val w = windows(-12.0, -12.0, -60.0, -60.0, -60.0, -12.0, -12.0)
        val segments = SilencePlanner.keepSegments(w, 7_000, thresholdDb = -40.0)
        assertEquals(2, segments.size)
        assertEquals(0L, segments[0].startMs)
        assertTrue(segments[0].endMs in 2_000..2_300)
        assertTrue(segments[1].startMs in 4_700..5_000)
        assertEquals(7_000L, segments[1].endMs)
    }

    @Test
    fun `short pause is not cut`() {
        // 0.5s dip between speech — a natural pause, kept.
        val w = (0 until 30).map { i ->
            LoudnessWindow(i * 100L, 100, if (i in 10..14) -60.0 else -12.0)
        }
        val segments = SilencePlanner.keepSegments(w, 3_000, thresholdDb = -40.0)
        assertEquals(1, segments.size)
        assertEquals(KeepSegment(0, 3_000), segments[0])
    }

    @Test
    fun `all silent keeps everything instead of cutting to nothing`() {
        val w = windows(-70.0, -70.0, -70.0)
        val segments = SilencePlanner.keepSegments(w, 3_000, thresholdDb = -40.0)
        assertEquals(listOf(KeepSegment(0, 3_000)), segments)
    }

    @Test
    fun `no windows means no audio and keeps everything`() {
        assertEquals(
            listOf(KeepSegment(0, 5_000)),
            SilencePlanner.keepSegments(emptyList(), 5_000),
        )
    }

    @Test
    fun `threshold adapts to noise floor and stays clamped`() {
        val quiet = windows(-70.0, -70.0, -15.0, -15.0)
        val t = SilencePlanner.thresholdDb(quiet)
        assertTrue(t in -52.0..-30.0)
        val loudRoom = windows(-25.0, -25.0, -10.0, -10.0)
        assertTrue(SilencePlanner.thresholdDb(loudRoom) <= -30.0)
    }

    @Test
    fun `rms of silence floors and full scale is near zero db`() {
        assertEquals(-90.0, SilencePlanner.rmsDb(ShortArray(100)), 0.001)
        val loud = ShortArray(100) { 32767 }
        assertTrue(SilencePlanner.rmsDb(loud) > -1.0)
    }

    // ── Timeline mapping ──────────────────────────────────────────────

    @Test
    fun `timeline maps kept time and drops cut time`() {
        val map = TimelineMap(listOf(KeepSegment(0, 2_000), KeepSegment(5_000, 7_000)))
        assertEquals(4_000L, map.outputDurationMs)
        assertEquals(3_000L, map.cutMs)
        assertEquals(1_000L, map.toOutputMs(1_000))
        assertEquals(2_500L, map.toOutputMs(5_500))
        assertNull(map.toOutputMs(3_000))
        assertTrue(map.isKept(6_999))
        assertFalse(map.isKept(2_000))
        // Clamped: inside the cut lands where the next segment begins.
        assertEquals(2_000L, map.toOutputMsClamped(3_500))
        assertEquals(4_000L, map.toOutputMsClamped(99_000))
    }

    // ── Crop ──────────────────────────────────────────────────────────

    @Test
    fun `landscape crops to centered 9-16 with even output`() {
        val plan = CropMath.shortsPlan(1920, 1080)
        assertFalse(plan.alreadyVertical)
        assertEquals(1080, plan.crop.height)
        assertTrue(plan.crop.width in 604..608)
        assertEquals((1920 - plan.crop.width) / 2, plan.crop.left)
        assertEquals(0, plan.outputWidth % 2)
        assertEquals(0, plan.outputHeight % 2)
        val ratio = plan.outputWidth.toDouble() / plan.outputHeight
        assertTrue(kotlin.math.abs(ratio - 9.0 / 16.0) < 0.01)
    }

    @Test
    fun `already vertical is flagged and height capped at 1920`() {
        val plan = CropMath.shortsPlan(1080, 1920)
        assertTrue(plan.alreadyVertical)
        assertEquals(1920, plan.outputHeight)
        val tall = CropMath.shortsPlan(1440, 2560)
        assertEquals(1920, tall.outputHeight)
        assertTrue(tall.outputWidth <= 1080)
    }

    @Test
    fun `original plan keeps framing and caps the long side`() {
        val plan = CropMath.originalPlan(3840, 2160)
        assertEquals(1920, plan.outputWidth)
        assertEquals(1080, plan.outputHeight)
    }

    // ── Captions ──────────────────────────────────────────────────────

    @Test
    fun `manual cues spread across output and cover it fully`() {
        val cues = CaptionPlanner.manualCues(
            "Pehli line yahan hai. Doosri line thodi lambi hai bhai. Teesri chhoti.",
            outputDurationMs = 9_000,
        )
        assertTrue(cues.isNotEmpty())
        assertEquals(0L, cues.first().startMs)
        assertEquals(9_000L, cues.last().endMs)
        cues.zipWithNext().forEach { (a, b) -> assertTrue(b.startMs >= a.endMs - 1) }
    }

    @Test
    fun `manual cues of blank text are empty`() {
        assertTrue(CaptionPlanner.manualCues("   ", 5_000).isEmpty())
        assertTrue(CaptionPlanner.manualCues("hello", 0).isEmpty())
    }

    @Test
    fun `chunking never splits words and respects the cap`() {
        val text = (1..40).joinToString(" ") { "shabd$it" }
        val chunks = CaptionPlanner.chunkText(text)
        assertTrue(chunks.all { it.length <= CaptionPlanner.MAX_CUE_CHARS })
        assertEquals(text, chunks.joinToString(" "))
    }

    @Test
    fun `transcript cues remap through cuts and cut cues drop`() {
        val map = TimelineMap(listOf(KeepSegment(0, 2_000), KeepSegment(5_000, 7_000)))
        val cues = CaptionPlanner.remapCues(
            listOf(
                CaptionCue(0, 1_500, "pehla"),
                CaptionCue(2_500, 4_500, "kata hua"),
                CaptionCue(5_000, 6_500, "doosra"),
            ),
            map,
        )
        assertEquals(2, cues.size)
        assertEquals(CaptionCue(0, 1_500, "pehla"), cues[0])
        assertEquals(CaptionCue(2_000, 3_500, "doosra"), cues[1])
    }

    // ── Titles ────────────────────────────────────────────────────────

    @Test
    fun `suggestions come from provided words and label shorts`() {
        val s = TitleSuggester.suggest(
            "gameplay_clip.mp4",
            "boss fight gameplay boss fight jeet gaye",
            vertical = true,
        )
        assertTrue(s.titles.isNotEmpty())
        assertTrue(s.hashtags.contains("#shorts"))
        assertTrue(s.hashtags.any { it.contains("boss") || it.contains("fight") })
    }

    @Test
    fun `suggestions never invent when nothing is provided`() {
        val s = TitleSuggester.suggest("VID_2026.mp4", "", vertical = false)
        assertEquals(listOf("My Video"), s.titles)
    }

    // ── PCM ───────────────────────────────────────────────────────────

    @Test
    fun `downmix and resample produce 16k mono of right length`() {
        val stereo = ShortArray(48_000 * 2) { 1000 } // 1s at 48k stereo
        val mono = PcmResampler.toMono(stereo, 2)
        assertEquals(48_000, mono.size)
        val resampled = PcmResampler.resample(mono, 48_000, 16_000)
        assertEquals(16_000, resampled.size)
        assertEquals(32_000, PcmResampler.toBytes(resampled).size)
    }
}
