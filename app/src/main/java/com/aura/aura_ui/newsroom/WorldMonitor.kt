package com.aura.aura_ui.newsroom

import com.aura.aura_ui.agent.commands.GoogleNewsRssParser
import com.aura.aura_ui.agent.commands.NewsHeadline
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * World Monitor — khabar naksha logic (Iris v19, Team I).
 *
 * No map library, no tiles, no API key: a light canvas naksha drawn from
 * plain lat/lon points. The honesty rule is the whole design:
 *
 *  - A bindu (point) exists ONLY when the headline text itself names a
 *    place from the gazetteer below. Coordinates are that named place's
 *    real coordinates — reference data, like a dictionary.
 *  - A headline naming no known place gets NO point. It is listed
 *    separately as "jagah khabar mein nahi mili" — never placed at a
 *    guessed location, never dropped silently.
 *  - The publisher's location is never used as the story's location.
 *
 * Feed: Google News world-topic RSS (public, no key), same tareeka as
 * the news command. Fetch failure is honest failure; old headlines are
 * dropped by the same 72-hour rule as the AI digest.
 */

/** A real place that headlines may name. Coordinates are the place's own. */
data class GazetteerPlace(
    val name: String,
    val latitude: Double,
    val longitude: Double,
    /** Extra headline spellings, lowercase (e.g. "u.s.", "america"). */
    val aliases: List<String> = emptyList(),
)

/** One bindu on the naksha: a named place + the headlines that named it. */
data class WorldPoint(
    val place: GazetteerPlace,
    val headlines: List<NewsHeadline>,
) {
    /** Equirectangular projection, 0..1 across the canvas. */
    val xFraction: Double get() = (place.longitude + 180.0) / 360.0
    val yFraction: Double get() = (90.0 - place.latitude) / 180.0
}

data class WorldMonitorData(
    val points: List<WorldPoint>,
    /** Headlines naming no known place — list roop, nakli bindu nahi. */
    val unlocated: List<NewsHeadline>,
    val fetchedAtEpochMs: Long,
)

sealed interface WorldMonitorResult {
    data class Success(val data: WorldMonitorData) : WorldMonitorResult
    data class Failure(val reason: String) : WorldMonitorResult
}

object WorldMonitor {

    const val DEFAULT_LIMIT = 30

    /**
     * Places headlines commonly name: India first (Gyan's khabar), then
     * world capitals / tech hubs / frequent datelines. Deliberately a
     * short, checkable list — an unlisted place means "unlocated", never
     * a guessed point.
     */
    val GAZETTEER: List<GazetteerPlace> = listOf(
        // India
        GazetteerPlace("Delhi", 28.61, 77.21, listOf("new delhi")),
        GazetteerPlace("Mumbai", 19.08, 72.88),
        GazetteerPlace("Bengaluru", 12.97, 77.59, listOf("bangalore")),
        GazetteerPlace("Hyderabad", 17.39, 78.49),
        GazetteerPlace("Chennai", 13.08, 80.27),
        GazetteerPlace("Kolkata", 22.57, 88.36),
        GazetteerPlace("Pune", 18.52, 73.86),
        GazetteerPlace("Ahmedabad", 23.03, 72.59),
        GazetteerPlace("Jaipur", 26.91, 75.79),
        GazetteerPlace("Lucknow", 26.85, 80.95),
        GazetteerPlace("India", 21.15, 79.09, listOf("bharat")),
        // Asia-Pacific
        GazetteerPlace("Beijing", 39.90, 116.40),
        GazetteerPlace("Shanghai", 31.23, 121.47),
        GazetteerPlace("Shenzhen", 22.55, 114.06),
        GazetteerPlace("Hong Kong", 22.32, 114.17),
        GazetteerPlace("Taipei", 25.03, 121.57),
        GazetteerPlace("Tokyo", 35.68, 139.69),
        GazetteerPlace("Seoul", 37.57, 126.98),
        GazetteerPlace("Singapore", 1.35, 103.82),
        GazetteerPlace("Jakarta", -6.21, 106.85),
        GazetteerPlace("Bangkok", 13.76, 100.50),
        GazetteerPlace("Kuala Lumpur", 3.14, 101.69),
        GazetteerPlace("Hanoi", 21.03, 105.85),
        GazetteerPlace("Manila", 14.60, 120.98),
        GazetteerPlace("Dhaka", 23.81, 90.41),
        GazetteerPlace("Kathmandu", 27.71, 85.32),
        GazetteerPlace("Colombo", 6.93, 79.86),
        GazetteerPlace("Karachi", 24.86, 67.00),
        GazetteerPlace("Islamabad", 33.73, 73.09),
        GazetteerPlace("Sydney", -33.87, 151.21),
        GazetteerPlace("China", 35.86, 104.20),
        GazetteerPlace("Japan", 36.20, 138.25),
        // Middle East / Africa
        GazetteerPlace("Dubai", 25.20, 55.27),
        GazetteerPlace("Riyadh", 24.71, 46.68),
        GazetteerPlace("Doha", 25.29, 51.53),
        GazetteerPlace("Tehran", 35.69, 51.39),
        GazetteerPlace("Baghdad", 33.31, 44.36),
        GazetteerPlace("Jerusalem", 31.77, 35.21),
        GazetteerPlace("Tel Aviv", 32.09, 34.78),
        GazetteerPlace("Gaza", 31.50, 34.47),
        GazetteerPlace("Cairo", 30.04, 31.24),
        GazetteerPlace("Lagos", 6.52, 3.37),
        GazetteerPlace("Nairobi", -1.29, 36.82),
        GazetteerPlace("Johannesburg", -26.20, 28.05),
        GazetteerPlace("Istanbul", 41.01, 28.98),
        // Europe
        GazetteerPlace("London", 51.51, -0.13),
        GazetteerPlace("Paris", 48.86, 2.35),
        GazetteerPlace("Berlin", 52.52, 13.41),
        GazetteerPlace("Munich", 48.14, 11.58),
        GazetteerPlace("Amsterdam", 52.37, 4.90),
        GazetteerPlace("Brussels", 50.85, 4.35),
        GazetteerPlace("Madrid", 40.42, -3.70),
        GazetteerPlace("Rome", 41.90, 12.50),
        GazetteerPlace("Zurich", 47.38, 8.54),
        GazetteerPlace("Stockholm", 59.33, 18.07),
        GazetteerPlace("Dublin", 53.35, -6.26),
        GazetteerPlace("Kyiv", 50.45, 30.52, listOf("kiev")),
        GazetteerPlace("Moscow", 55.76, 37.62),
        GazetteerPlace("Ukraine", 48.38, 31.17),
        GazetteerPlace("Russia", 61.52, 105.32),
        // Americas
        GazetteerPlace("Washington", 38.91, -77.04, listOf("washington dc", "washington d.c.")),
        GazetteerPlace("New York", 40.71, -74.01),
        GazetteerPlace("San Francisco", 37.77, -122.42),
        GazetteerPlace("Silicon Valley", 37.39, -122.08),
        GazetteerPlace("Los Angeles", 34.05, -118.24),
        GazetteerPlace("Seattle", 47.61, -122.33),
        GazetteerPlace("Austin", 30.27, -97.74),
        GazetteerPlace("Toronto", 43.65, -79.38),
        GazetteerPlace("Mexico City", 19.43, -99.13),
        GazetteerPlace("São Paulo", -23.55, -46.63, listOf("sao paulo")),
        GazetteerPlace("United States", 39.83, -98.58, listOf("u.s.", "usa", "america")),
    )

    // Longest spelling first, so "New Delhi" beats "Delhi" and
    // "United States" beats a stray shorter alias inside it.
    private val MATCHERS: List<Pair<GazetteerPlace, Regex>> = GAZETTEER
        .flatMap { place ->
            (listOf(place.name) + place.aliases).map { spelling -> place to spelling.lowercase() }
        }
        .sortedByDescending { it.second.length }
        .map { (place, spelling) ->
            place to Regex("""(?<![a-z0-9])${Regex.escape(spelling)}(?![a-z0-9])""")
        }

    /**
     * The place a headline names, or null. Word-boundary match on the
     * headline text only — "Indian" does not match India, a publisher
     * named "Delhi Times" in <source> is never consulted.
     */
    fun placeNamedIn(title: String): GazetteerPlace? {
        val lower = title.lowercase()
        return MATCHERS.firstOrNull { (_, regex) -> regex.containsMatchIn(lower) }?.first
    }

    /**
     * Group fresh headlines into naksha points + unlocated list. Stale
     * (>72h) and future-dated headlines are dropped, same rule as the
     * AI digest; undated ones are kept (age never guessed).
     */
    fun buildData(
        headlines: List<NewsHeadline>,
        fetchedAtEpochMs: Long,
    ): WorldMonitorData {
        val fresh = headlines.filter { headline ->
            val published = headline.publishedAtEpochMs ?: return@filter true
            (fetchedAtEpochMs - published) in 0..AiNewsDigest.MAX_AGE_MS
        }.sortedWith(
            compareByDescending<NewsHeadline> { it.publishedAtEpochMs ?: Long.MIN_VALUE },
        )
        val byPlace = linkedMapOf<String, MutableList<NewsHeadline>>()
        val placeByName = mutableMapOf<String, GazetteerPlace>()
        val unlocated = mutableListOf<NewsHeadline>()
        for (headline in fresh) {
            val place = placeNamedIn(headline.title)
            if (place == null) {
                unlocated += headline
            } else {
                placeByName[place.name] = place
                byPlace.getOrPut(place.name) { mutableListOf() } += headline
            }
        }
        val points = byPlace.entries.map { (name, items) ->
            WorldPoint(placeByName.getValue(name), items)
        }
        return WorldMonitorData(points, unlocated, fetchedAtEpochMs)
    }
}

/** Fetches the world feed for the naksha. Injectable XML source for tests. */
class WorldMonitorFetcher(
    private val fetchXml: suspend () -> String = {
        AiNewsFetcher.fetchRss(AiNewsDigest.WORLD_FEED_URL)
    },
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    suspend fun fetch(limit: Int = WorldMonitor.DEFAULT_LIMIT): WorldMonitorResult =
        withContext(Dispatchers.IO) {
            val xml = try {
                fetchXml()
            } catch (e: CancellationException) {
                throw e
            } catch (e: AiNewsFetcher.NewsHttpException) {
                return@withContext WorldMonitorResult.Failure("http_${e.code}")
            } catch (e: IOException) {
                return@withContext WorldMonitorResult.Failure("network")
            } catch (e: Exception) {
                return@withContext WorldMonitorResult.Failure("network")
            }
            val headlines = GoogleNewsRssParser.parse(xml, limit)
            if (headlines.isEmpty()) {
                return@withContext WorldMonitorResult.Failure(
                    if (xml.isBlank()) "empty" else "parse",
                )
            }
            val data = WorldMonitor.buildData(headlines, nowMs())
            if (data.points.isEmpty() && data.unlocated.isEmpty()) {
                WorldMonitorResult.Failure("stale")
            } else {
                WorldMonitorResult.Success(data)
            }
        }
}
