package com.aura.aura_ui.newsroom

import com.aura.aura_ui.agent.commands.NewsHeadline
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AI khabar saar: hype/corroborated labelling with reasons, stale news
 * dropped (never spoken as today's), same-story collapse across
 * publishers, command phrases, and honest fetch failures. No network —
 * the XML source is injected.
 */
class AiNewsDigestTest {

    private val now = 1_765_000_000_000L
    private val hour = 3_600_000L

    private fun headline(
        title: String,
        source: String? = "TechDaily",
        ageMs: Long? = hour,
    ) = NewsHeadline(
        title = title,
        source = source,
        publishedAtEpochMs = ageMs?.let { now - it },
        link = "https://example.com/story",
    )

    @Test
    fun `same story from two publishers is corroborated and collapsed`() {
        val digest = AiNewsDigest.buildDigest(
            listOf(
                headline("OpenAI launches GPT model for developers", "TechDaily", hour),
                headline("OpenAI launches new GPT model for developers", "AIWire", 2 * hour),
                headline("Google updates Gemini app interface", "TechDaily", hour),
            ),
            fetchedAtEpochMs = now,
        )
        assertEquals(2, digest.items.size)
        val corroborated = digest.items.first { it.label == NewsLabel.CORROBORATED }
        assertEquals(2, corroborated.corroboratingPublishers)
        assertTrue(corroborated.labelReason.contains("2 alag sources"))
    }

    @Test
    fun `hype language is labelled hype watch with the trigger word`() {
        val digest = AiNewsDigest.buildDigest(
            listOf(
                headline("Leaked: secret AGI is here, insiders say", "RumorBlog"),
                headline("Anthropic releases Claude update with longer context", "TechDaily"),
            ),
            fetchedAtEpochMs = now,
        )
        val hype = digest.items.first { it.headline.title.startsWith("Leaked") }
        assertEquals(NewsLabel.HYPE_WATCH, hype.label)
        assertTrue(hype.labelReason.contains("pakka mat samjho"))
        val plain = digest.items.first { it.headline.title.startsWith("Anthropic") }
        assertEquals(NewsLabel.REPORTED, plain.label)
    }

    @Test
    fun `stale and future headlines are dropped, undated kept last`() {
        val digest = AiNewsDigest.buildDigest(
            listOf(
                headline("Purani AI khabar chaar din pehle ki", ageMs = 4 * 24 * hour),
                headline("Future dated AI khabar", ageMs = -hour),
                headline("Taaza AI khabar aaj ki", ageMs = hour),
                headline("Bina tareekh wali AI khabar", ageMs = null),
            ),
            fetchedAtEpochMs = now,
        )
        assertEquals(
            listOf("Taaza AI khabar aaj ki", "Bina tareekh wali AI khabar"),
            digest.items.map { it.headline.title },
        )
    }

    @Test
    fun `voice saar separates hype and carries source time and reason`() {
        val digest = AiNewsDigest.buildDigest(
            listOf(
                headline("OpenAI launches GPT model for developers", "TechDaily", hour),
                headline("Reportedly a revolutionary model is coming", "RumorBlog", hour),
            ),
            fetchedAtEpochMs = now,
        )
        val spoken = AiNewsDigest.formatForVoice(digest, now)
        assertTrue(spoken.contains("andaaza"))
        assertTrue(spoken.contains("TechDaily"))
        assertTrue(spoken.contains("1 ghanta pehle"))
        assertTrue(spoken.contains("hype/afwah watch"))
        assertTrue(spoken.indexOf("OpenAI launches") < spoken.indexOf("Reportedly"))
    }

    @Test
    fun `empty digest speaks the honest unavailable reply`() {
        val spoken = AiNewsDigest.formatForVoice(
            AiNewsDigestData(emptyList(), now),
            now,
        )
        assertEquals(AiNewsDigest.UNAVAILABLE_REPLY, spoken)
    }

    @Test
    fun `ai news command phrases match, app opening does not`() {
        for (phrase in listOf(
            "aaj ki ai khabar batao",
            "AI khabar sunao",
            "mujhe aaj ki ai khabar batao",
            "latest ai news",
            "tech khabar batao",
            "एआई खबर बताओ",
        )) {
            assertTrue(phrase, AiNewsDigest.matchesAiNewsCommand(phrase))
        }
        for (phrase in listOf(
            "ai news app kholo",
            "aaj ki taaza khabar batao",
            "cricket ki khabar batao",
            "whatsapp kholo",
        )) {
            assertFalse(phrase, AiNewsDigest.matchesAiNewsCommand(phrase))
        }
    }

    private fun rss(vararg items: String): String =
        "<rss><channel>${items.joinToString("")}</channel></rss>"

    private fun rssItem(title: String, source: String, pubDate: String) =
        "<item><title>$title - $source</title><link>https://example.com/x</link>" +
            "<pubDate>$pubDate</pubDate><source url=\"https://example.com\">$source</source></item>"

    @Test
    fun `fetcher builds digest from real feed shape`() = runBlocking {
        // now = 2025-12-06 approx; pubDate one hour before in GMT terms is
        // unnecessary precision — use a date safely inside the 72h window
        // relative to the injected clock below.
        val clock = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
            .parse("Sat, 06 Dec 2025 10:00:00 GMT")!!.time
        val fetcher = AiNewsFetcher(
            fetchXml = {
                rss(
                    rssItem(
                        "OpenAI launches GPT model for developers",
                        "TechDaily",
                        "Sat, 06 Dec 2025 09:00:00 GMT",
                    ),
                )
            },
            nowMs = { clock },
        )
        val result = fetcher.fetchDigest()
        assertTrue(result is AiNewsResult.Success)
        val item = (result as AiNewsResult.Success).digest.items.single()
        assertEquals("OpenAI launches GPT model for developers", item.headline.title)
        assertEquals("TechDaily", item.headline.source)
    }

    @Test
    fun `fetcher failures are honest, never substitute news`() = runBlocking {
        val network = AiNewsFetcher(fetchXml = { throw IOException("down") })
        assertEquals(
            AiNewsResult.Failure("network"),
            network.fetchDigest(),
        )
        val empty = AiNewsFetcher(fetchXml = { "" })
        assertEquals(AiNewsResult.Failure("empty"), empty.fetchDigest())
        val garbled = AiNewsFetcher(fetchXml = { "<html>nope</html>" })
        assertEquals(AiNewsResult.Failure("parse"), garbled.fetchDigest())
    }
}
