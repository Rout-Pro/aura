package com.aura.aura_ui.newsroom

import com.aura.aura_ui.agent.commands.GoogleNewsRssParser
import com.aura.aura_ui.agent.commands.LatestNews
import com.aura.aura_ui.agent.commands.NewsHeadline
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Roz ki AI/tech khabar saar (Iris v19, Team I) — "Aaj ki AI khabar batao".
 *
 * Same honest tareeka as the existing news command
 * (`agent/commands/LatestNews.kt`, read-only for this team): the public
 * Google News RSS feed, no key, no account. Every headline in the digest
 * is a headline the feed actually returned in this fetch, with the
 * publisher and publish time the feed carried. Fetch failure is a plain
 * [AiNewsResult.Failure] — stale or remembered AI news is NEVER spoken
 * as today's.
 *
 * Hype vs sach: a headline alone can never prove a claim true, so the
 * label is an honest, explained andaaza, never a verdict:
 *  - [NewsLabel.CORROBORATED] — the same story from 2+ distinct
 *    publishers in this fetch ("kai sources ne yahi kaha").
 *  - [NewsLabel.REPORTED] — one publisher, plain reporting language.
 *  - [NewsLabel.HYPE_WATCH] — hype/rumour language in the headline
 *    itself (leak, reportedly, "game-changer", AGI daave, …). The exact
 *    words that triggered it are kept in [DigestItem.labelReason].
 * The spoken digest always says the label is an andaaza.
 *
 * Command wiring (command files belong to another team): the parser can
 * claim [matchesAiNewsCommand] phrases BEFORE the generic latest-news
 * phrases, and the executor then calls [AiNewsFetcher.fetchDigest] and
 * speaks [AiNewsDigest.formatForVoice] / [AiNewsDigest.UNAVAILABLE_REPLY]
 * exactly like the existing `latestNews()` step.
 */

/** Honest andaaza label for one headline. Never a truth verdict. */
enum class NewsLabel {
    /** Same story from 2+ distinct publishers in this fetch. */
    CORROBORATED,

    /** Single publisher, plain reporting language. */
    REPORTED,

    /** Rumour/hype language in the headline — pakka mat samjho. */
    HYPE_WATCH,
}

data class DigestItem(
    val headline: NewsHeadline,
    val label: NewsLabel,
    /** Why this label — spoken/shown so the andaaza is never a black box. */
    val labelReason: String,
    /** Distinct publishers carrying the same story in this fetch (>= 1). */
    val corroboratingPublishers: Int,
)

data class AiNewsDigestData(
    val items: List<DigestItem>,
    /** When this fetch completed — the "aaj ki" claim is anchored here. */
    val fetchedAtEpochMs: Long,
)

sealed interface AiNewsResult {
    data class Success(val digest: AiNewsDigestData) : AiNewsResult

    /** [reason] is an internal code ("network", "http_503", "empty", "parse"). */
    data class Failure(val reason: String) : AiNewsResult
}

object AiNewsDigest {

    /**
     * Google News RSS search feed for AI/tech, India edition. Public, no
     * key. The query is fixed and carries no user data.
     */
    val FEED_URL: String =
        "https://news.google.com/rss/search?q=" +
            URLEncoder.encode(
                "\"artificial intelligence\" OR \"AI model\" OR OpenAI OR " +
                    "Anthropic OR \"Google Gemini\" OR ChatGPT",
                "UTF-8",
            ) +
            "&hl=en-IN&gl=IN&ceid=IN:en"

    /** Google News RSS world topic feed, for the World Monitor map. */
    const val WORLD_FEED_URL =
        "https://news.google.com/rss/headlines/section/topic/WORLD?hl=en-IN&gl=IN&ceid=IN:en"

    const val DEFAULT_LIMIT = 8

    /** Older than this, a headline is not "roz ki taaza" and is dropped. */
    const val MAX_AGE_MS = 72L * 60 * 60 * 1000

    const val UNAVAILABLE_REPLY =
        "Maaf karo, abhi AI ki taaza khabar nahi mil payi — internet ya news " +
            "feed se jawab nahi aaya. Thodi der baad phir poochhna; purani " +
            "khabar ko aaj ki kehkar main nahi sunaungi."

    // Words that mark a headline as rumour/hype until proven otherwise.
    // Matched on word boundaries, case-insensitive, against the headline
    // exactly as published.
    internal val HYPE_PHRASES = listOf(
        "reportedly", "rumour", "rumor", "leak", "leaked", "leaks",
        "may launch", "could launch", "expected to", "tipped to",
        "game-changer", "game changer", "revolutionary", "mind-blowing",
        "mind blowing", "shocking", "insane", "you won't believe",
        "agi is here", "agi achieved", "conscious ai", "sentient",
        "secretly", "insider", "sources say", "allegedly",
    )

    private val HYPE_REGEXES = HYPE_PHRASES.map {
        Regex("""(?<![a-z0-9])${Regex.escape(it)}(?![a-z0-9])""")
    }

    /** The hype/rumour phrases actually present in [title] (possibly none). */
    fun hypeSignalsIn(title: String): List<String> {
        val lower = title.lowercase()
        return HYPE_PHRASES.filterIndexed { index, _ -> HYPE_REGEXES[index].containsMatchIn(lower) }
    }

    private val STOP_WORDS = setOf(
        "the", "a", "an", "to", "of", "in", "on", "for", "and", "or",
        "is", "are", "with", "as", "at", "by", "its", "it", "new",
        "ai", "says", "say", "will", "has", "have",
    )

    /** Significant title words, for same-story matching across publishers. */
    internal fun titleWords(title: String): Set<String> =
        title.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in STOP_WORDS }
            .toSet()

    /**
     * Same story? Two headlines count as one story when they share at
     * least half of the smaller headline's significant words (min 3).
     * Conservative on purpose: a false "corroborated" is worse than a
     * missed one.
     */
    internal fun sameStory(a: String, b: String): Boolean {
        val wa = titleWords(a)
        val wb = titleWords(b)
        if (wa.isEmpty() || wb.isEmpty()) return false
        val shared = wa.intersect(wb).size
        return shared >= 3 && shared * 2 >= minOf(wa.size, wb.size)
    }

    /**
     * Build the digest from raw feed headlines: drop stale (> [MAX_AGE_MS])
     * and future-dated items, collapse the same story into one item (the
     * newest copy wins, publishers are counted), label each item, newest
     * first. Headlines with no publish time are kept but labelled as
     * undated and sorted last — their age is never guessed.
     */
    fun buildDigest(
        headlines: List<NewsHeadline>,
        fetchedAtEpochMs: Long,
        limit: Int = DEFAULT_LIMIT,
    ): AiNewsDigestData {
        val fresh = headlines.filter { headline ->
            val published = headline.publishedAtEpochMs ?: return@filter true
            val age = fetchedAtEpochMs - published
            age in 0..MAX_AGE_MS
        }
        // Newest first so the surviving copy of a story is the latest one;
        // undated items go last.
        val sorted = fresh.sortedWith(
            compareByDescending<NewsHeadline> { it.publishedAtEpochMs ?: Long.MIN_VALUE },
        )
        val items = mutableListOf<DigestItem>()
        val claimed = BooleanArray(sorted.size)
        for (i in sorted.indices) {
            if (claimed[i]) continue
            claimed[i] = true
            val publishers = mutableSetOf<String>()
            sorted[i].source?.takeIf { it.isNotBlank() }?.let { publishers += it.lowercase() }
            for (j in i + 1 until sorted.size) {
                if (!claimed[j] && sameStory(sorted[i].title, sorted[j].title)) {
                    claimed[j] = true
                    sorted[j].source?.takeIf { it.isNotBlank() }
                        ?.let { publishers += it.lowercase() }
                }
            }
            items += labelItem(sorted[i], publishers.size.coerceAtLeast(1))
            if (items.size >= limit) break
        }
        return AiNewsDigestData(items, fetchedAtEpochMs)
    }

    private fun labelItem(headline: NewsHeadline, publishers: Int): DigestItem {
        val hype = hypeSignalsIn(headline.title)
        return when {
            hype.isNotEmpty() -> DigestItem(
                headline = headline,
                label = NewsLabel.HYPE_WATCH,
                labelReason = "headline mein '${hype.first()}' jaisa shabd hai — " +
                    "afwah/hype ho sakta hai, pakka mat samjho",
                corroboratingPublishers = publishers,
            )
            publishers >= 2 -> DigestItem(
                headline = headline,
                label = NewsLabel.CORROBORATED,
                labelReason = "$publishers alag sources ne yahi khabar di hai",
                corroboratingPublishers = publishers,
            )
            else -> DigestItem(
                headline = headline,
                label = NewsLabel.REPORTED,
                labelReason = "ek hi source ki khabar hai, abhi doosri pushti nahi",
                corroboratingPublishers = publishers,
            )
        }
    }

    fun labelText(label: NewsLabel): String = when (label) {
        NewsLabel.CORROBORATED -> "PAKKI KHABAR (kai sources)"
        NewsLabel.REPORTED -> "REPORTED (ek source)"
        NewsLabel.HYPE_WATCH -> "HYPE/AFWAH WATCH"
    }

    /**
     * Voice-friendly Hinglish saar. Pakki/reported khabar pehle, hype
     * alag se aakhir mein, har item ke saath source + samay + label ki
     * wajah. Nothing is paraphrased beyond the headline itself.
     */
    fun formatForVoice(digest: AiNewsDigestData, nowEpochMs: Long): String {
        if (digest.items.isEmpty()) return UNAVAILABLE_REPLY
        val solid = digest.items.filter { it.label != NewsLabel.HYPE_WATCH }
        val hype = digest.items.filter { it.label == NewsLabel.HYPE_WATCH }
        val parts = mutableListOf(
            "Google News se abhi li gayi AI khabron ka saar suno. " +
                "Label mera imaandaar andaaza hai — pakki khabar aur hype alag bata rahi hoon.",
        )
        solid.forEachIndexed { index, item ->
            parts += "${index + 1}. ${item.headline.title} — ${attribution(item, nowEpochMs)}. " +
                "Label: ${labelText(item.label)}, kyunki ${item.labelReason}."
        }
        if (hype.isNotEmpty()) {
            parts += "Ab hype/afwah watch — inhe pakka mat samajhna:"
            hype.forEachIndexed { index, item ->
                parts += "${index + 1}. ${item.headline.title} — ${attribution(item, nowEpochMs)}. " +
                    "Wajah: ${item.labelReason}."
            }
        }
        return parts.joinToString(" ")
    }

    private fun attribution(item: DigestItem, nowEpochMs: Long): String {
        val source = item.headline.source?.takeIf { it.isNotBlank() } ?: "source feed mein nahi diya"
        val time = item.headline.publishedAtEpochMs
            ?.let { LatestNews.relativeTime(it, nowEpochMs) }
            ?: "samay feed mein nahi diya"
        return "$source, $time"
    }

    // ── Command hook ─────────────────────────────────────────────────────
    // Exact-ish phrases for "Aaj ki AI khabar batao". The command parser
    // (another team's file) should check this BEFORE the generic
    // latest-news phrases so "AI khabar" never falls into general news,
    // and must not claim app-opening phrases like "AI news app kholo".

    private val COMMAND_PHRASES = setOf(
        "aaj ki ai khabar batao", "aaj ki ai khabar sunao", "aaj ki ai khabar",
        "ai khabar batao", "ai khabar sunao", "ai khabar dikhao", "ai khabar",
        "ai ki khabar batao", "ai ki khabar sunao", "ai ki taaza khabar batao",
        "ai news batao", "ai news sunao", "ai news dikhao", "ai news",
        "aaj ki ai news batao", "aaj ki ai news", "latest ai news",
        "ai updates batao", "ai update batao", "tech khabar batao",
        "aaj ki tech khabar batao", "tech news batao",
        "आज की एआई खबर बताओ", "एआई खबर बताओ", "एआई खबर सुनाओ",
        "आज की ai खबर बताओ", "ai खबर बताओ",
    )

    /** Devanagari words appearing in [COMMAND_PHRASES], folded to Roman. */
    private val DEVANAGARI_FOLD = mapOf(
        "आज" to "aaj", "की" to "ki", "एआई" to "ai", "खबर" to "khabar",
        "खबरें" to "khabrein", "ताज़ा" to "taaza", "ताजा" to "taaza",
        "बताओ" to "batao", "सुनाओ" to "sunao", "दिखाओ" to "dikhao",
        "मुझे" to "mujhe",
    )

    /**
     * True when [rawUtterance] is an AI-news request. Normalisation is
     * deliberately small (case, punctuation, common fillers) so the
     * parser team can also call it on already-normalised text.
     */
    fun matchesAiNewsCommand(rawUtterance: String): Boolean {
        // Fold the Devanagari words of these phrases to Roman first: the
        // command parser half-folds before calling here ("आज की एआई खबर
        // बताओ" arrives as "aaj ki ai खबर batao"), and a direct call may
        // carry full Devanagari. Both must land on the Roman phrases.
        val folded = rawUtterance.split(' ').joinToString(" ") { token ->
            DEVANAGARI_FOLD[token] ?: token
        }
        var text = folded.lowercase()
            .replace(Regex("[.,!?।]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        for (filler in listOf("please ", "mujhe ", "zara ", "iris ", "aura ")) {
            if (text.startsWith(filler)) text = text.removePrefix(filler).trim()
        }
        if (text.endsWith(" please")) text = text.removeSuffix(" please").trim()
        // Opening an app is not a digest request.
        if ("kholo" in text || "open" in text) return false
        return text in COMMAND_PHRASES
    }
}

/**
 * Fetches the AI (or world) feed and builds the digest. [fetchXml] is
 * injectable for tests; production reads [AiNewsDigest.FEED_URL]. All
 * work runs on [Dispatchers.IO].
 */
class AiNewsFetcher(
    private val fetchXml: suspend () -> String = { fetchRss(AiNewsDigest.FEED_URL) },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    suspend fun fetchDigest(limit: Int = AiNewsDigest.DEFAULT_LIMIT): AiNewsResult =
        withContext(Dispatchers.IO) {
            val xml = try {
                fetchXml()
            } catch (e: CancellationException) {
                throw e
            } catch (e: NewsHttpException) {
                return@withContext AiNewsResult.Failure("http_${e.code}")
            } catch (e: IOException) {
                return@withContext AiNewsResult.Failure("network")
            } catch (e: Exception) {
                return@withContext AiNewsResult.Failure("network")
            }
            // Parse generously, then let buildDigest drop stale/dupes.
            val headlines = GoogleNewsRssParser.parse(xml, limit * 4)
            if (headlines.isEmpty()) {
                return@withContext AiNewsResult.Failure(
                    if (xml.isBlank()) "empty" else "parse",
                )
            }
            val digest = AiNewsDigest.buildDigest(headlines, nowMs(), limit)
            if (digest.items.isEmpty()) {
                // Feed answered but everything was stale: say so honestly
                // instead of dressing old news up as today's.
                AiNewsResult.Failure("stale")
            } else {
                AiNewsResult.Success(digest)
            }
        }

    class NewsHttpException(val code: Int) : IOException("HTTP $code")

    companion object {
        private const val CONNECT_TIMEOUT_MS = 8_000
        private const val READ_TIMEOUT_MS = 8_000
        private const val MAX_FEED_BYTES = 1_048_576

        /** Plain HTTPS GET of a public RSS feed. Blocking — IO thread only. */
        internal fun fetchRss(url: String): String {
            val connection = URL(url).openConnection() as HttpURLConnection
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
                    val out = ByteArrayOutputStream()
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
