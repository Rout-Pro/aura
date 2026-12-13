package com.aura.aura_ui.agent.commands

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Aaj ki taaza khabar batao" — fresh headlines fetched in the background.
 *
 * Source: the public Google News RSS feed (Hindi edition). No API key, no
 * account, nothing to configure — and, crucially, nothing invented: every
 * headline spoken is a headline the feed actually returned in this fetch,
 * with the publisher name and publish time the feed carried. When the
 * fetch fails (no network, feed error, empty/garbled XML) the result is a
 * plain [NewsResult.Failure]; stale or remembered news is NEVER presented
 * as fresh.
 *
 * This sits BESIDE the existing web-research paths (Tavily key search, the
 * hidden-browser Google research in `agent/research`), it does not replace
 * or alter them: those answer open questions, this one only reads today's
 * top headlines, and it works with zero keys configured.
 *
 * Pure JVM (no Android APIs) so parsing/formatting are unit-testable; the
 * network call itself always runs on [Dispatchers.IO], never the main
 * thread, whoever the caller is.
 */

/** One headline exactly as the feed published it. */
data class NewsHeadline(
    /** Headline text, verbatim from the feed (publisher suffix removed, see parser). */
    val title: String,
    /** Publisher name from the feed's <source>, or null when the feed omitted it. */
    val source: String?,
    /** Publish time from the feed's <pubDate>, or null when absent/unparseable. */
    val publishedAtEpochMs: Long?,
    /** Article link from the feed, kept for display/debug; never spoken. */
    val link: String?,
)

sealed interface NewsResult {
    data class Success(
        val headlines: List<NewsHeadline>,
        /** When this fetch completed — the "taaza" claim is anchored to this. */
        val fetchedAtEpochMs: Long,
    ) : NewsResult

    /**
     * The news could not be fetched. [reason] is a short internal code for
     * logs/tests ("network", "http_503", "empty", "parse"); the spoken
     * reply is [LatestNews.UNAVAILABLE_REPLY] regardless — the user hears
     * that fresh news did not arrive, never a substitute.
     */
    data class Failure(val reason: String) : NewsResult
}

object LatestNews {

    /** Google News RSS, Hindi edition for India. Public feed, no key. */
    const val FEED_URL = "https://news.google.com/rss?hl=hi&gl=IN&ceid=IN:hi"

    const val DEFAULT_LIMIT = 5

    /** Spoken when fresh news cannot be fetched. Honest, no stale fallback. */
    const val UNAVAILABLE_REPLY =
        "Maaf karo, abhi taaza khabar nahi mil payi — internet ya news feed se " +
            "jawab nahi aaya. Thodi der baad phir poochhna; purani khabar ko " +
            "taaza kehkar main nahi sunaungi."

    private val ORDINALS = listOf("Pehli", "Dusri", "Teesri", "Chauthi", "Paanchvi")

    /**
     * Voice-friendly Hinglish summary: source-labelled intro, then each
     * headline verbatim with its publisher and how long ago it was
     * published (only when the feed actually said). Nothing is paraphrased
     * or filled in — a missing source/time is simply not claimed.
     */
    fun formatForVoice(headlines: List<NewsHeadline>, nowEpochMs: Long): String {
        if (headlines.isEmpty()) return UNAVAILABLE_REPLY
        // Honest intro: only call it today's fresh news when the newest dated
        // headline is actually within the last day; older feed items are
        // labelled as the latest available, never dressed up as fresh.
        val newestAgeMs = headlines.mapNotNull { it.publishedAtEpochMs }
            .maxOrNull()?.let { nowEpochMs - it }
        val intro = if (newestAgeMs != null && newestAgeMs in 0..24 * 60 * 60 * 1000L) {
            "Google News se abhi li gayi aaj ki taaza khabar suno."
        } else {
            "Google News par abhi jo sabse nayi khabrein mili hain, woh suno — har khabar ke saath uska samay bhi bata rahi hoon."
        }
        val parts = mutableListOf(intro)
        headlines.forEachIndexed { index, headline ->
            val ordinal = ORDINALS.getOrElse(index) { "${index + 1}vi" }
            val attribution = listOfNotNull(
                headline.source?.takeIf { it.isNotBlank() },
                headline.publishedAtEpochMs?.let { relativeTime(it, nowEpochMs) },
            ).joinToString(", ")
            parts += if (attribution.isBlank()) {
                "$ordinal khabar: ${headline.title}."
            } else {
                "$ordinal khabar: ${headline.title} — $attribution."
            }
        }
        return parts.joinToString(" ")
    }

    /** "abhi abhi" / "25 minute pehle" / "3 ghante pehle" / "kal" / "12 December ko". */
    internal fun relativeTime(publishedAtEpochMs: Long, nowEpochMs: Long): String? {
        val ageMs = nowEpochMs - publishedAtEpochMs
        // A publish time in the future is a feed/clock quirk; do not claim
        // a nonsense age — omit the time rather than invent one.
        if (ageMs < 0) return null
        val minutes = ageMs / 60_000L
        val hours = minutes / 60L
        return when {
            minutes < 5 -> "abhi abhi"
            minutes < 60 -> "$minutes minute pehle"
            hours < 24 -> if (hours == 1L) "1 ghanta pehle" else "$hours ghante pehle"
            hours < 48 -> "kal"
            else -> SimpleDateFormat("d MMMM", Locale.US)
                .format(publishedAtEpochMs) + " ko"
        }
    }
}

/**
 * Fetches and parses the feed. [fetchXml] is injectable so tests drive the
 * success/empty/garbled/network-failure paths without touching the network;
 * production uses [fetchGoogleNewsRss]. Either way the work runs on
 * [Dispatchers.IO] — the main thread never waits on the network.
 */
class LatestNewsFetcher(
    private val fetchXml: suspend () -> String = { fetchGoogleNewsRss() },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {

    suspend fun fetchTop(limit: Int = LatestNews.DEFAULT_LIMIT): NewsResult =
        withContext(Dispatchers.IO) {
            val xml = try {
                fetchXml()
            } catch (e: CancellationException) {
                throw e
            } catch (e: NewsHttpException) {
                return@withContext NewsResult.Failure("http_${e.code}")
            } catch (e: IOException) {
                return@withContext NewsResult.Failure("network")
            } catch (e: Exception) {
                return@withContext NewsResult.Failure("network")
            }
            val headlines = GoogleNewsRssParser.parse(xml, limit)
            if (headlines.isEmpty()) {
                // An empty/garbled feed is a failure, not "koi khabar nahi
                // hai" — and certainly not a cue to make headlines up.
                NewsResult.Failure(if (xml.isBlank()) "empty" else "parse")
            } else {
                NewsResult.Success(headlines, fetchedAtEpochMs = nowMs())
            }
        }

    class NewsHttpException(val code: Int) : IOException("HTTP $code")

    companion object {
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 8_000

        /** Bound the read: a top-stories feed is tens of KB, never megabytes. */
        private const val MAX_FEED_BYTES = 1_048_576

        /**
         * Plain HTTPS GET of the public feed. Blocking — callers must be
         * off the main thread ([fetchTop] guarantees IO). No key, no
         * cookies, no user data in the request: just the edition params.
         */
        internal fun fetchGoogleNewsRss(): String {
            val connection = URL(LatestNews.FEED_URL).openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.instanceFollowRedirects = true
                connection.setRequestProperty(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android) IrisNewsReader/1.0",
                )
                connection.setRequestProperty(
                    "Accept",
                    "application/rss+xml, application/xml, text/xml",
                )
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) throw NewsHttpException(code)
                return connection.inputStream.use { input ->
                    val buffer = ByteArray(16_384)
                    val out = java.io.ByteArrayOutputStream()
                    while (out.size() < MAX_FEED_BYTES) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            } finally {
                connection.disconnect()
            }
        }
    }
}

/**
 * Minimal RSS 2.0 reader for the Google News feed shape:
 * `<item><title>Headline - Publisher</title><link>…</link>
 * <pubDate>Sun, 13 Dec 2026 10:00:00 GMT</pubDate>
 * <source url="…">Publisher</source></item>`.
 *
 * Hand-rolled on purpose: pure JVM (unit-testable without Robolectric),
 * no XML-parser XXE surface, and it only ever extracts the four fields
 * above — everything else in the feed is ignored. Malformed items are
 * skipped, never repaired into invented headlines.
 */
internal object GoogleNewsRssParser {

    private val ITEM_REGEX = Regex("""<item[\s>](.*?)</item>""", RegexOption.DOT_MATCHES_ALL)
    private val TITLE_REGEX = Regex("""<title>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL)
    private val LINK_REGEX = Regex("""<link>(.*?)</link>""", RegexOption.DOT_MATCHES_ALL)
    private val PUB_DATE_REGEX = Regex("""<pubDate>(.*?)</pubDate>""", RegexOption.DOT_MATCHES_ALL)
    private val SOURCE_REGEX = Regex(
        """<source(?:\s[^>]*)?>(.*?)</source>""",
        RegexOption.DOT_MATCHES_ALL,
    )
    private val CDATA_REGEX = Regex("""<!\[CDATA\[(.*?)]]>""", RegexOption.DOT_MATCHES_ALL)
    private val TAG_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")

    fun parse(xml: String, limit: Int): List<NewsHeadline> {
        if (xml.isBlank() || limit <= 0) return emptyList()
        val headlines = mutableListOf<NewsHeadline>()
        for (item in ITEM_REGEX.findAll(xml)) {
            if (headlines.size >= limit) break
            val body = item.groupValues[1]
            val source = SOURCE_REGEX.find(body)?.groupValues?.get(1)
                ?.let { cleanText(it) }?.takeIf { it.isNotBlank() }
            var title = TITLE_REGEX.find(body)?.groupValues?.get(1)
                ?.let { cleanText(it) }?.takeIf { it.isNotBlank() }
                ?: continue
            // Google News appends " - Publisher" to every title. The
            // publisher is spoken separately from <source>, so drop the
            // duplicated suffix — the headline itself stays verbatim.
            if (source != null && title.endsWith(" - $source")) {
                title = title.removeSuffix(" - $source").trim()
            }
            if (title.isBlank()) continue
            headlines += NewsHeadline(
                title = title,
                source = source,
                publishedAtEpochMs = PUB_DATE_REGEX.find(body)?.groupValues?.get(1)
                    ?.let { parsePubDate(cleanText(it)) },
                link = LINK_REGEX.find(body)?.groupValues?.get(1)
                    ?.let { cleanText(it) }?.takeIf { it.isNotBlank() },
            )
        }
        return headlines
    }

    /** Unwrap CDATA, drop any inner tags, decode entities, collapse space. */
    private fun cleanText(raw: String): String {
        val unwrapped = CDATA_REGEX.replace(raw) { it.groupValues[1] }
        val untagged = TAG_REGEX.replace(unwrapped, " ")
        return decodeEntities(untagged).replace(WHITESPACE_REGEX, " ").trim()
    }

    private fun decodeEntities(text: String): String {
        if ('&' !in text) return text
        var out = text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
        out = NUMERIC_ENTITY_REGEX.replace(out) { match ->
            val code = match.groupValues[1].let {
                if (it.startsWith("x", ignoreCase = true)) {
                    it.drop(1).toIntOrNull(16)
                } else {
                    it.toIntOrNull()
                }
            }
            // Only sane printable code points; anything else stays literal
            // rather than becoming a control character in a spoken reply.
            if (code != null && code in 32..0x10FFFF) {
                String(Character.toChars(code))
            } else {
                match.value
            }
        }
        // &amp; last, so "&amp;lt;" decodes once to "&lt;", not to "<".
        return out.replace("&amp;", "&")
    }

    private val NUMERIC_ENTITY_REGEX = Regex("""&#(x[0-9a-fA-F]+|\d+);""")

    /** RFC-822 dates, as RSS pubDate carries them. Null when unparseable. */
    private fun parsePubDate(value: String): Long? {
        if (value.isBlank()) return null
        for (pattern in PUB_DATE_PATTERNS) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.US).apply { isLenient = false }
                    .parse(value)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private val PUB_DATE_PATTERNS = listOf(
        "EEE, dd MMM yyyy HH:mm:ss zzz",
        "EEE, dd MMM yyyy HH:mm:ss Z",
        "EEE, dd MMM yyyy HH:mm zzz",
        "dd MMM yyyy HH:mm:ss zzz",
    )
}
