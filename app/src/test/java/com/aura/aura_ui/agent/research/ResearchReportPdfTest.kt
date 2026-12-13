package com.aura.aura_ui.agent.research

import com.aura.aura_ui.collective.ClaimLabel
import com.aura.aura_ui.collective.ResearchClaim
import com.aura.aura_ui.collective.ResearchEvidence
import com.aura.aura_ui.collective.ResearchProject
import com.aura.aura_ui.collective.ResearchSource
import com.aura.aura_ui.collective.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PDF export honesty rules, tested on the pure line-builder: citations
 * only for really-read sources, VERIFIED never printed without one,
 * labels always beside claims, nothing invented for empty reports.
 */
class ResearchReportPdfTest {

    private val now = 1_765_000_000_000L

    private fun citable(title: String = "Official docs") = ExportSource(
        title = title,
        url = "https://example.com/docs",
        kindLabel = "official docs",
        publishedAtMs = now - 86_400_000L,
        retrievedAtMs = now - 3_600_000L,
    )

    private fun linesText(report: ResearchReportExport): String =
        ResearchReportPdf.buildLines(report).joinToString("\n") { it.text }

    @Test
    fun `verified claim with retrieved source prints verified and citation`() {
        val report = ResearchReportExport(
            title = "Battery research",
            summary = "Saar yahan hai.",
            claims = listOf(
                ExportClaim("Claim pakka hai", ClaimLabel.VERIFIED, listOf(citable())),
            ),
            generatedAtMs = now,
        )
        val text = linesText(report)
        assertTrue(text.contains("Battery research"))
        assertTrue(text.contains("Saar yahan hai."))
        assertTrue(text.contains("[VERIFIED]"))
        assertTrue(text.contains("https://example.com/docs"))
        assertTrue(text.contains("retrieved"))
    }

    @Test
    fun `verified claim without retrieved source is downgraded in the pdf`() {
        val report = ResearchReportExport(
            title = "Shaky",
            summary = "",
            claims = listOf(
                ExportClaim("Bina saboot daava", ClaimLabel.VERIFIED),
                ExportClaim(
                    "Padha nahi gaya source",
                    ClaimLabel.VERIFIED,
                    listOf(
                        ExportSource(
                            title = "Some blog",
                            url = "https://example.com/blog",
                            kindLabel = "blog",
                            retrievedAtMs = null,
                        ),
                    ),
                ),
            ),
            generatedAtMs = now,
        )
        val text = linesText(report)
        assertTrue(!text.contains("[VERIFIED]"))
        assertTrue(text.contains("UNVERIFIED"))
        assertTrue(text.contains("isliye UNVERIFIED chhapa hai"))
        // The unread source is named as unread, never cited with its URL.
        assertTrue(text.contains("padha nahi gaya, citation nahi"))
        assertTrue(!text.contains("https://example.com/blog"))
        assertTrue(text.contains("koi citation nahi chhapi"))
    }

    @Test
    fun `hypothesis and missing evidence keep their honest labels`() {
        val report = ResearchReportExport(
            title = "Labels",
            summary = "",
            claims = listOf(
                ExportClaim("Shayad aisa ho", ClaimLabel.HYPOTHESIS),
                ExportClaim("Saboot nahi", ClaimLabel.MISSING_EVIDENCE),
                ExportClaim("Sujhaav hai", ClaimLabel.AI_SUGGESTION),
            ),
            generatedAtMs = now,
        )
        val text = linesText(report)
        assertTrue(text.contains("HYPOTHESIS"))
        assertTrue(text.contains("MISSING EVIDENCE"))
        assertTrue(text.contains("AI SUGGESTION"))
        assertTrue(text.contains("koi source darj nahi"))
    }

    @Test
    fun `empty report invents nothing`() {
        val text = linesText(
            ResearchReportExport(title = "", summary = "", claims = emptyList(), generatedAtMs = now),
        )
        assertTrue(text.contains("Research report"))
        assertTrue(text.contains("koi daava darj nahi"))
        assertTrue(text.contains("Kuch bhi banakar nahi likha gaya"))
    }

    @Test
    fun `fromProject follows claim evidence source links exactly`() {
        val project = ResearchProject(id = "p1", question = "Sawaal?")
        project.sources += ResearchSource(
            id = "s1",
            title = "Paper",
            url = "https://example.com/paper",
            kind = SourceKind.PEER_REVIEWED,
            retrievedAtMs = now,
        )
        project.sources += ResearchSource(
            id = "s2",
            title = "Unlinked source",
            url = "https://example.com/other",
            kind = SourceKind.NEWS,
            retrievedAtMs = now,
        )
        project.evidence += ResearchEvidence(id = "e1", sourceId = "s1", excerptSummary = "x")
        project.claims += ResearchClaim(
            id = "c1",
            text = "Linked claim",
            label = ClaimLabel.VERIFIED,
            evidenceIds = setOf("e1"),
        )
        project.claims += ResearchClaim(
            id = "c2",
            text = "Unlinked claim",
            label = ClaimLabel.VERIFIED,
        )

        val export = ResearchReportPdf.fromProject(project, generatedAtMs = now)
        assertEquals(2, export.claims.size)
        assertEquals(ClaimLabel.VERIFIED, export.claims[0].effectiveLabel)
        assertEquals(listOf("Paper"), export.claims[0].sources.map { it.title })
        // Unlinked VERIFIED cannot stay verified, and the unlinked source
        // is not borrowed to prop it up.
        assertEquals(ClaimLabel.UNVERIFIED, export.claims[1].effectiveLabel)
        assertTrue(export.claims[1].sources.isEmpty())
        assertTrue(!linesText(export).contains("https://example.com/other"))
    }

    @Test
    fun `file name is a safe slug with stamp`() {
        val name = ResearchReportPdf.fileNameFor(
            ResearchReportExport(
                title = "AI / Battery: kya hoga?!",
                summary = "",
                claims = emptyList(),
                generatedAtMs = now,
            ),
        )
        assertTrue(name.startsWith("iris-ai-battery-kya-hoga-"))
        assertTrue(name.endsWith(".pdf"))
        assertTrue(!name.contains("/"))
        val blank = ResearchReportPdf.fileNameFor(
            ResearchReportExport("", "", emptyList(), now),
        )
        assertTrue(blank.startsWith("iris-research-report-"))
    }
}
