package com.aura.aura_ui.newsroom

import com.aura.aura_ui.agent.commands.NewsHeadline
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * World Monitor honesty: a bindu only where the headline itself names a
 * place, everything else stays in the unlocated list, stale headlines
 * dropped, projection sane.
 */
class WorldMonitorTest {

    private val now = 1_765_000_000_000L
    private val hour = 3_600_000L

    private fun headline(title: String, ageMs: Long? = hour) = NewsHeadline(
        title = title,
        source = "Wire",
        publishedAtEpochMs = ageMs?.let { now - it },
        link = "https://example.com/story",
    )

    @Test
    fun `place named in headline gets a point, others stay unlocated`() {
        val data = WorldMonitor.buildData(
            listOf(
                headline("Delhi metro announces new line opening"),
                headline("Markets rally as tech stocks climb"),
                headline("Tokyo summit reaches trade agreement"),
            ),
            fetchedAtEpochMs = now,
        )
        assertEquals(setOf("Delhi", "Tokyo"), data.points.map { it.place.name }.toSet())
        assertEquals(
            listOf("Markets rally as tech stocks climb"),
            data.unlocated.map { it.title },
        )
    }

    @Test
    fun `longest spelling wins and word boundaries are respected`() {
        assertEquals("Delhi", WorldMonitor.placeNamedIn("New Delhi hosts the summit")?.name)
        assertEquals(
            "United States",
            WorldMonitor.placeNamedIn("United States announces new tariffs")?.name,
        )
        // "Indian" is not the place name "India"; no point is invented.
        assertNull(WorldMonitor.placeNamedIn("Indian markets hit record high"))
        assertEquals("India", WorldMonitor.placeNamedIn("India wins the series")?.name)
        assertNull(WorldMonitor.placeNamedIn("Local team wins the match"))
    }

    @Test
    fun `same place headlines group under one bindu, newest first`() {
        val data = WorldMonitor.buildData(
            listOf(
                headline("Mumbai rains disrupt local trains", ageMs = 3 * hour),
                headline("Mumbai airport opens new terminal", ageMs = hour),
            ),
            fetchedAtEpochMs = now,
        )
        assertEquals(1, data.points.size)
        assertEquals(
            listOf(
                "Mumbai airport opens new terminal",
                "Mumbai rains disrupt local trains",
            ),
            data.points.single().headlines.map { it.title },
        )
    }

    @Test
    fun `stale headlines are dropped from map and list alike`() {
        val data = WorldMonitor.buildData(
            listOf(
                headline("London event four days ago", ageMs = 4 * 24 * hour),
                headline("London event today", ageMs = hour),
            ),
            fetchedAtEpochMs = now,
        )
        assertEquals(1, data.points.size)
        assertEquals("London event today", data.points.single().headlines.single().title)
        assertTrue(data.unlocated.isEmpty())
    }

    @Test
    fun `projection places delhi east and north of centre`() {
        val delhi = WorldPoint(
            WorldMonitor.GAZETTEER.first { it.name == "Delhi" },
            emptyList(),
        )
        assertTrue(delhi.xFraction > 0.5)
        assertTrue(delhi.yFraction < 0.5)
        val sydney = WorldPoint(
            WorldMonitor.GAZETTEER.first { it.name == "Sydney" },
            emptyList(),
        )
        assertTrue(sydney.yFraction > 0.5)
        for (place in WorldMonitor.GAZETTEER) {
            assertTrue(place.name, place.latitude in -90.0..90.0)
            assertTrue(place.name, place.longitude in -180.0..180.0)
        }
    }

    @Test
    fun `fetcher parses world feed and fails honestly`() = runBlocking {
        val clock = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", java.util.Locale.US)
            .parse("Sat, 06 Dec 2025 10:00:00 GMT")!!.time
        val ok = WorldMonitorFetcher(
            fetchXml = {
                "<rss><channel>" +
                    "<item><title>Paris climate talks resume - Wire</title>" +
                    "<link>https://example.com/x</link>" +
                    "<pubDate>Sat, 06 Dec 2025 09:00:00 GMT</pubDate>" +
                    "<source url=\"https://example.com\">Wire</source></item>" +
                    "</channel></rss>"
            },
            nowMs = { clock },
        )
        val result = ok.fetch()
        assertTrue(result is WorldMonitorResult.Success)
        assertEquals(
            listOf("Paris"),
            (result as WorldMonitorResult.Success).data.points.map { it.place.name },
        )

        val down = WorldMonitorFetcher(fetchXml = { throw IOException("down") })
        assertEquals(WorldMonitorResult.Failure("network"), down.fetch())
        val empty = WorldMonitorFetcher(fetchXml = { "" })
        assertEquals(WorldMonitorResult.Failure("empty"), empty.fetch())
    }
}
