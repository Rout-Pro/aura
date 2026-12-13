package com.aura.aura_ui.ecosystem

import com.aura.aura_ui.collective.ClaimLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebResearchPdfMappingTest {

    private fun item(
        answer: String = "The answer.",
        sources: List<String> = listOf("Example News — https://example.com/story"),
    ) = EcoResearch(
        id = "r1",
        query = "What happened?",
        answer = answer,
        sources = sources,
        providerLabel = "Tavily web search",
        createdAtEpochMs = 1_700_000_000_000L,
    )

    @Test
    fun `answer stays one unverified claim linked to its sources`() {
        val project = ecoResearchProject(item())
        assertEquals("What happened?", project.question)
        assertEquals(1, project.claims.size)
        assertEquals(ClaimLabel.UNVERIFIED, project.claims.single().label)
        assertEquals("The answer.", project.claims.single().text)
        assertEquals(
            project.evidence.map { it.id }.toSet(),
            project.claims.single().evidenceIds,
        )
        assertEquals(
            project.sources.map { it.id },
            project.evidence.map { it.sourceId },
        )
    }

    @Test
    fun `real url source keeps retrieval time, url-less line never does`() {
        val project = ecoResearchProject(
            item(
                sources = listOf(
                    "Example News — https://example.com/story",
                    "A note with no link",
                ),
            ),
        )
        val linked = project.sources[0]
        assertEquals("Example News", linked.title)
        assertEquals("https://example.com/story", linked.url)
        assertEquals(1_700_000_000_000L, linked.retrievedAtMs)

        val unlinked = project.sources[1]
        assertEquals("A note with no link", unlinked.title)
        assertNull(unlinked.url)
        assertNull(unlinked.retrievedAtMs)
    }

    @Test
    fun `title containing a dash keeps the last separator as the url split`() {
        val source = parseResearchSourceLine(
            "Big story — update — https://example.com/a",
            retrievedAtMs = 42L,
            id = "s1",
        )
        assertEquals("Big story — update", source.title)
        assertEquals("https://example.com/a", source.url)
        assertEquals(42L, source.retrievedAtMs)
    }

    @Test
    fun `blank answer exports no claim and no plan is invented`() {
        val project = ecoResearchProject(item(answer = "  "))
        assertTrue(project.claims.isEmpty())
        assertNull(project.planSummary)
    }
}
