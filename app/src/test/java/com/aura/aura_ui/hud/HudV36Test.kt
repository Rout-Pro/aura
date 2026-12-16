package com.aura.aura_ui.hud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
class HudV36Test {

    // ── Stocks ───────────────────────────────────────────────────────────

    @Test
    fun resolveSymbolNamesAndTickers() {
        assertEquals("NVDA", StockQuotes.resolveSymbol("nvidia"))
        assertEquals("NVDA", StockQuotes.resolveSymbol("NVDA"))
        assertEquals("RELIANCE.NS", StockQuotes.resolveSymbol("reliance"))
        assertEquals("^NSEI", StockQuotes.resolveSymbol("nifty"))
        assertEquals("BTC-USD", StockQuotes.resolveSymbol("bitcoin"))
        assertEquals("TCS.NS", StockQuotes.resolveSymbol("tcs"))
        assertNull(StockQuotes.resolveSymbol(""))
        assertNull(StockQuotes.resolveSymbol("   "))
    }

    @Test
    fun parseYahooQuote() {
        val body = """
            {"chart":{"result":[{"meta":{"currency":"USD","symbol":"NVDA",
            "regularMarketPrice":131.5,"regularMarketChangePercent":2.25,
            "regularMarketDayHigh":133.0,"regularMarketDayLow":129.0,
            "chartPreviousClose":128.6}}],"error":null}}
        """.trimIndent()
        val quote = StockQuotes.parseYahoo("NVDA", body)
        assertNotNull(quote)
        assertEquals(131.5, quote!!.price, 0.001)
        assertEquals("USD", quote.currency)
        assertEquals(2.25, quote.changePercent!!, 0.001)
        assertTrue(quote.isUp)
        assertTrue(quote.cardLine().contains("NVDA"))
    }

    @Test
    fun parseYahooRejectsGarbage() {
        assertNull(StockQuotes.parseYahoo("NVDA", "{}"))
        assertNull(StockQuotes.parseYahoo("NVDA", "not json"))
        assertNull(
            StockQuotes.parseYahoo(
                "NVDA",
                """{"chart":{"result":[{"meta":{"symbol":"NVDA"}}]}}""",
            ),
        )
    }

    @Test
    fun parseStooqCsv() {
        val csv = "Symbol,Date,Time,Open,High,Low,Close,Volume\n" +
            "NVDA.US,2026-12-15,22:00:00,130.0,133.0,129.0,132.0,1000"
        val quote = StockQuotes.parseStooq("NVDA", csv)
        assertNotNull(quote)
        assertEquals(132.0, quote!!.price, 0.001)
        assertEquals("Stooq", quote.source)
        assertNull(StockQuotes.parseStooq("NVDA", "Symbol,Date\nN/D"))
    }

    // ── Calendar parsing ─────────────────────────────────────────────────

    @Test
    fun parseAddEventTomorrowEvening() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val parsed = CalendarAwareness.parseAddEvent(
            "kal shaam 5 baje meeting calendar mein add karo", now,
        )
        assertNotNull(parsed)
        val cal = Calendar.getInstance().apply { timeInMillis = parsed!!.beginMs }
        assertEquals(17, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(17, cal.get(Calendar.DAY_OF_MONTH))
        assertTrue(parsed!!.title.contains("Meeting", ignoreCase = true))
    }

    @Test
    fun parseAddEventNeedsTimeAndAddWords() {
        val now = System.currentTimeMillis()
        assertNull(
            CalendarAwareness.parseAddEvent("kal meeting hai", now),
        )
        assertNull(
            CalendarAwareness.parseAddEvent(
                "calendar mein add karo meeting", now,
            ),
        )
    }

    // ── YouTube parsing ──────────────────────────────────────────────────

    @Test
    fun parseChannelStats() {
        val body = """
            {"items":[{"snippet":{"title":"StickFlix"},
            "statistics":{"viewCount":"1234567","subscriberCount":"45600",
            "hiddenSubscriberCount":false,"videoCount":"42"}}]}
        """.trimIndent()
        val stats = YouTubeHub.parseChannelStats(body)
        assertNotNull(stats)
        assertEquals("StickFlix", stats!!.title)
        assertEquals(45600L, stats.subscribers)
        assertEquals(42L, stats.videoCount)
        assertTrue(stats.cardLine().contains("subscribers"))
        assertNull(YouTubeHub.parseChannelStats("""{"items":[]}"""))
    }

    @Test
    fun extractYouTubeQuery() {
        assertEquals(
            "free fire short",
            HudCommands.extractYouTubeQuery(
                "youtube par free fire short chalao",
            ),
        )
        assertEquals(
            "lofi music",
            HudCommands.extractYouTubeQuery("lofi music youtube par play karo"),
        )
    }

    // ── Command matchers ─────────────────────────────────────────────────

    @Test
    fun commandMatchersAreTight() {
        assertTrue(HudCommands.isBriefingCommand("daily briefing sunao"))
        assertFalse(HudCommands.isBriefingCommand("briefing kya hoti hai"))
        assertTrue(HudCommands.isCalendarTodayCommand("aaj kya hai"))
        assertTrue(HudCommands.isGmailCommand("gmail summary batao"))
        assertFalse(HudCommands.isGmailCommand("email likhna sikhao"))
        assertTrue(HudCommands.isMeetingCommand("meeting notes kholo"))
        assertTrue(HudCommands.isCommandCenterCommand("hud kholo"))
    }

    // ── Weather / briefing helpers ───────────────────────────────────────

    @Test
    fun parseWeatherLine() {
        val body = """
            {"weather":[{"description":"clear sky"}],
            "main":{"temp":24.6,"feels_like":25.1,"humidity":40},
            "name":"Delhi"}
        """.trimIndent()
        val line = DailyBriefing.parseWeather("Delhi", body)
        assertNotNull(line)
        assertTrue(line!!.contains("Delhi"))
        assertTrue(line.contains("clear sky"))
        assertNull(DailyBriefing.parseWeather("Delhi", "{}"))
    }

    @Test
    fun browserNormalizeUrl() {
        assertEquals(
            "https://example.com",
            com.aura.aura_ui.browser.normalizeUrl("example.com"),
        )
        assertEquals(
            "https://duckduckgo.com/?q=free+fire",
            com.aura.aura_ui.browser.normalizeUrl("free fire"),
        )
        assertEquals(
            "https://www.google.com/search?q=free+fire",
            com.aura.aura_ui.browser.normalizeUrl("free fire", "Google"),
        )
        assertEquals(
            "https://youtube.com",
            com.aura.aura_ui.browser.normalizeUrl("https://youtube.com"),
        )
        assertEquals("", com.aura.aura_ui.browser.normalizeUrl("  "))
    }

    @Test
    fun orbPhotoFitMathKeepsSubjectInside() {
        val subject = android.graphics.RectF(200f, 100f, 600f, 900f)
        val (scale, tx, ty) =
            com.aura.aura_ui.presentation.components.OrbPhotoFit
                .fitTransform(subject, 1024)
        assertEquals(1024f * 0.88f, subject.height() * scale, 1f)
        assertEquals(512f, subject.centerX() * scale + tx, 1f)
        val headY = subject.top * scale + ty
        assertTrue(headY > 40f)
        assertTrue(subject.bottom * scale + ty < 1024f)
        assertTrue(subject.left * scale + tx > 0f)
        assertTrue(subject.right * scale + tx < 1024f)
    }

    @Test
    fun expandFaceCoversHeadAndShoulders() {
        val face = android.graphics.RectF(400f, 200f, 600f, 450f)
        val expanded =
            com.aura.aura_ui.presentation.components.OrbPhotoFit
                .expandFace(face, 1000f, 1600f)
        assertTrue(expanded.top < face.top)
        assertTrue(expanded.left < face.left)
        assertTrue(expanded.right > face.right)
        assertTrue(expanded.bottom > face.bottom + 400f)
    }

    @Test
    fun greetingUsesName() {
        val evening = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 19)
        }.timeInMillis
        assertEquals(
            "Good evening, Gyan",
            DailyBriefing.greeting(evening, "Gyan"),
        )
        assertEquals(
            "Good evening, Boss",
            DailyBriefing.greeting(evening, null),
        )
    }
}
