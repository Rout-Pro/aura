package com.aura.aura_ui.agent.commands

import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Taaza khabar fast-path: parser phrases (Roman / Devanagari / English),
 * Google News RSS parsing, voice formatting, and the honest failure
 * paths. No network is touched — the fetcher's XML source is injected.
 */
class LatestNewsCommandTest {

    private fun plan(utterance: String): List<CommandStep> =
        (NaturalCommandParser.parse(utterance) as CommandParse.Plan).steps

    // --- parser ------------------------------------------------------------

    @Test
    fun `taaza khabar phrases claim latest news`() {
        val phrases = listOf(
            "aaj ki taaza khabar batao",
            "aaj ki taaza khabar sunao",
            "aaj ki taza khabar batao",
            "taaza khabar batao",
            "taaza khabar sunao",
            "aaj ki khabar batao",
            "khabar sunao",
            "khabar batao",
            "news batao",
            "news sunao",
            "latest news",
            "latest news batao",
            "aaj ki news batao",
            "samachar sunao",
            // Filler / question framing around the same command.
            "mujhe aaj ki taaza khabar batao",
            "please latest news batao",
            "kya tum aaj ki taaza khabar bata sakti ho",
        )
        for (phrase in phrases) {
            assertEquals(phrase, listOf(CommandStep.LatestNews), plan(phrase))
        }
    }

    @Test
    fun `devanagari taaza khabar claims latest news`() {
        val phrases = listOf(
            "आज की ताज़ा खबर बताओ",
            "आज की ताजा खबर बताओ",
            "आज की ताज़ा खबर सुनाओ",
            "ताज़ा खबर बताओ",
            "खबर सुनाओ",
            "आज की खबर बताओ",
            "समाचार सुनाओ",
            "आज का समाचार बताओ",
        )
        for (phrase in phrases) {
            assertEquals(phrase, listOf(CommandStep.LatestNews), plan(phrase))
        }
    }

    @Test
    fun `news app and topic news are not claimed by the fast path`() {
        // Opening a news app stays an app launch.
        assertEquals(listOf(CommandStep.OpenApp("news")), plan("news app kholo"))
        // A topic is research for the agent, not top-headlines.
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("cricket ki khabar batao"),
        )
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("khabar"),
        )
    }

    @Test
    fun `latest news composes in a multi step plan`() {
        val steps = plan("aaj ki taaza khabar batao aur instagram kholo")
        assertEquals(
            listOf(CommandStep.LatestNews, CommandStep.OpenApp("instagram")),
            steps,
        )
    }

    // --- RSS parsing --------------------------------------------------------

    @Test
    fun `rss items parse with source time and verbatim headline`() {
        val headlines = GoogleNewsRssParser.parse(SAMPLE_FEED, limit = 5)
        assertEquals(3, headlines.size)

        // " - Publisher" suffix removed (spoken separately), rest verbatim.
        assertEquals(
            "भारत ने अंतरिक्ष मिशन में नया रिकॉर्ड बनाया",
            headlines[0].title,
        )
        assertEquals("Dainik Bhaskar", headlines[0].source)
        // Sun, 13 Dec 2026 10:00:00 GMT
        assertEquals(1_797_156_000_000L, headlines[0].publishedAtEpochMs)
        assertEquals("https://news.google.com/rss/articles/AAA", headlines[0].link)

        // Entities decoded once; no source element -> source stays null.
        assertEquals("Sensex & Nifty dono upar band hue", headlines[1].title)
        assertEquals(null, headlines[1].source)

        // CDATA unwrapped; unparseable date -> null, never invented.
        assertEquals("मौसम विभाग की चेतावनी: भारी बारिश संभव", headlines[2].title)
        assertEquals("Aaj Tak", headlines[2].source)
        assertEquals(null, headlines[2].publishedAtEpochMs)
    }

    @Test
    fun `rss parse respects limit and skips titleless items`() {
        assertEquals(2, GoogleNewsRssParser.parse(SAMPLE_FEED, limit = 2).size)
        assertTrue(GoogleNewsRssParser.parse("", limit = 5).isEmpty())
        assertTrue(GoogleNewsRssParser.parse("not xml at all", limit = 5).isEmpty())
        assertTrue(
            GoogleNewsRssParser.parse(
                "<rss><channel><item><link>https://x</link></item></channel></rss>",
                limit = 5,
            ).isEmpty(),
        )
    }

    // --- voice formatting ----------------------------------------------------

    @Test
    fun `voice reply names source publisher and age`() {
        val now = 1_797_165_000_000L // 13 Dec 2026 12:30 GMT, 2.5h after item 1
        val reply = LatestNews.formatForVoice(
            GoogleNewsRssParser.parse(SAMPLE_FEED, limit = 5),
            nowEpochMs = now,
        )
        assertTrue(reply.startsWith("Google News se abhi li gayi aaj ki taaza khabar"))
        assertTrue(
            reply.contains(
                "Pehli khabar: भारत ने अंतरिक्ष मिशन में नया रिकॉर्ड बनाया " +
                    "— Dainik Bhaskar, 2 ghante pehle.",
            ),
        )
        // No publisher in the feed -> none claimed in the reply.
        assertTrue(reply.contains("Dusri khabar: Sensex & Nifty dono upar band hue"))
        assertTrue(reply.contains("Teesri khabar: मौसम विभाग की चेतावनी"))
    }

    @Test
    fun `empty headlines format as the honest unavailable reply`() {
        assertEquals(
            LatestNews.UNAVAILABLE_REPLY,
            LatestNews.formatForVoice(emptyList(), nowEpochMs = 0L),
        )
    }

    // --- fetcher --------------------------------------------------------------

    @Test
    fun `fetcher returns success with fetched timestamp`() = runBlocking {
        val fetcher = LatestNewsFetcher(
            fetchXml = { SAMPLE_FEED },
            nowMs = { 1_797_165_000_000L },
        )
        val result = fetcher.fetchTop(limit = 5)
        assertTrue(result is NewsResult.Success)
        result as NewsResult.Success
        assertEquals(3, result.headlines.size)
        assertEquals(1_797_165_000_000L, result.fetchedAtEpochMs)
    }

    @Test
    fun `network failure is a failure never stale news`() = runBlocking {
        val fetcher = LatestNewsFetcher(
            fetchXml = { throw IOException("no route to host") },
        )
        assertEquals(NewsResult.Failure("network"), fetcher.fetchTop())
    }

    @Test
    fun `http error empty and garbled feeds are failures`() = runBlocking {
        assertEquals(
            NewsResult.Failure("http_503"),
            LatestNewsFetcher(
                fetchXml = { throw LatestNewsFetcher.NewsHttpException(503) },
            ).fetchTop(),
        )
        assertEquals(
            NewsResult.Failure("empty"),
            LatestNewsFetcher(fetchXml = { "" }).fetchTop(),
        )
        assertEquals(
            NewsResult.Failure("parse"),
            LatestNewsFetcher(fetchXml = { "<html>consent page</html>" }).fetchTop(),
        )
    }

    private companion object {
        /** Shape of the real Google News RSS (Hindi) feed, trimmed. */
        val SAMPLE_FEED = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0"><channel>
            <title>मुख्य समाचार - Google News</title>
            <link>https://news.google.com/</link>
            <item>
              <title>भारत ने अंतरिक्ष मिशन में नया रिकॉर्ड बनाया - Dainik Bhaskar</title>
              <link>https://news.google.com/rss/articles/AAA</link>
              <pubDate>Sun, 13 Dec 2026 10:00:00 GMT</pubDate>
              <source url="https://www.bhaskar.com">Dainik Bhaskar</source>
            </item>
            <item>
              <title>Sensex &amp; Nifty dono upar band hue</title>
              <link>https://news.google.com/rss/articles/BBB</link>
              <pubDate>Sun, 13 Dec 2026 11:45:00 GMT</pubDate>
            </item>
            <item>
              <title><![CDATA[मौसम विभाग की चेतावनी: भारी बारिश संभव - Aaj Tak]]></title>
              <link>https://news.google.com/rss/articles/CCC</link>
              <pubDate>kal shaam</pubDate>
              <source url="https://www.aajtak.in">Aaj Tak</source>
            </item>
            </channel></rss>
        """.trimIndent()
    }
}
