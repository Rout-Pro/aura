package com.aura.aura_ui.ambient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalContextEngineTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    private fun item(
        id: String,
        title: String,
        text: String = title,
        evidence: EvidenceClass = EvidenceClass.VERIFIED,
        projectId: String = "",
        projectName: String = "",
        at: Long = now,
    ) = AmbientContextItem(
        id = id,
        kind = ContextSourceKind.MEMORY,
        title = title,
        text = text,
        atEpochMs = at,
        evidence = evidence,
        sourceLabel = "Test",
        projectId = projectId,
        projectName = projectName,
    )

    private fun project(
        id: String,
        name: String,
        touched: Long = now,
        archived: Boolean = false,
        source: String = "workspace",
    ) = AmbientProjectRef(
        id = id,
        name = name,
        lastTouchedAtEpochMs = touched,
        archived = archived,
        source = source,
    )

    // ── Retrieval ─────────────────────────────────────────────────────────

    @Test fun `no overlap means no context, never invented`() {
        val items = listOf(item("1", "Train tickets to Delhi"))
        assertTrue(UniversalContextEngine.retrieve("quantum physics", items, now).isEmpty())
        assertTrue(UniversalContextEngine.retrieve("", items, now).isEmpty())
    }

    @Test fun `verified outranks inferred and prediction at equal relevance`() {
        val items = listOf(
            item("p", "Delhi trip plan", evidence = EvidenceClass.PREDICTION),
            item("i", "Delhi trip plan", evidence = EvidenceClass.INFERRED),
            item("v", "Delhi trip plan", evidence = EvidenceClass.VERIFIED),
        )
        val result = UniversalContextEngine.retrieve("Delhi trip", items, now)
        assertEquals(listOf("v", "i", "p"), result.map { it.item.id })
    }

    @Test fun `naming one project excludes unrelated projects but keeps unscoped items`() {
        val items = listOf(
            item("a", "Aura release checklist", projectId = "eco:1", projectName = "Aura"),
            item("b", "Aura logo draft", projectId = "eco:2", projectName = "StickFlix"),
            item("c", "Aura voice preference"),
        )
        val result = UniversalContextEngine.retrieve("Aura project status", items, now)
        val ids = result.map { it.item.id }
        assertTrue("a" in ids)
        assertTrue("c" in ids)
        assertTrue("b" !in ids)
    }

    @Test fun `focus project restricts retrieval the same way`() {
        val items = listOf(
            item("a", "Release checklist", projectId = "eco:1", projectName = "Aura"),
            item("b", "Release checklist", projectId = "eco:2", projectName = "StickFlix"),
        )
        val result = UniversalContextEngine.retrieve(
            "release checklist", items, now, focusProjectId = "eco:2",
        )
        assertEquals(listOf("b"), result.map { it.item.id })
    }

    @Test fun `rendered block labels evidence and empty renders honest none`() {
        val scored = UniversalContextEngine.retrieve(
            "Delhi",
            listOf(
                item("v", "Delhi train booked"),
                item("p", "Delhi weather guess", evidence = EvidenceClass.PREDICTION),
            ),
            now,
        )
        val block = UniversalContextEngine.renderContextBlock(scored)
        assertTrue(block.contains("[Verified"))
        assertTrue(block.contains("[Prediction"))
        assertTrue(block.contains("not a fact"))
        assertTrue(
            UniversalContextEngine.renderContextBlock(emptyList())
                .contains("No relevant saved context"),
        )
    }

    // ── Continue-project resolution ───────────────────────────────────────

    @Test fun `named single match resolves to that project`() {
        val projects = listOf(project("eco:1", "Aura"), project("eco:2", "StickFlix"))
        val result = UniversalContextEngine.resolveContinueProject(
            "Aura wala project continue karo", projects, now,
        )
        assertTrue(result is UniversalContextEngine.ProjectResolution.Single)
        assertEquals(
            "Aura",
            (result as UniversalContextEngine.ProjectResolution.Single).project.name,
        )
    }

    @Test fun `short project names still match exactly`() {
        val projects = listOf(project("eco:1", "R2"), project("eco:2", "Aura"))
        val result = UniversalContextEngine.resolveContinueProject(
            "R2 project continue karo", projects, now,
        )
        assertTrue(result is UniversalContextEngine.ProjectResolution.Single)
        assertEquals(
            "R2",
            (result as UniversalContextEngine.ProjectResolution.Single).project.name,
        )
    }

    @Test fun `multiple matches ask for clarification instead of guessing`() {
        val projects = listOf(
            project("eco:1", "Aura App", touched = now - day),
            project("eco:2", "Aura Website", touched = now),
        )
        val result = UniversalContextEngine.resolveContinueProject(
            "Aura project continue karo", projects, now,
        )
        assertTrue(result is UniversalContextEngine.ProjectResolution.Clarify)
        val options = (result as UniversalContextEngine.ProjectResolution.Clarify).options
        assertEquals(2, options.size)
        assertEquals("Aura Website", options.first().name) // most recent first
    }

    @Test fun `generic request with several projects clarifies, with one continues it`() {
        val two = listOf(project("eco:1", "Aura"), project("eco:2", "StickFlix"))
        assertTrue(
            UniversalContextEngine.resolveContinueProject(
                "mera project continue karo", two, now,
            ) is UniversalContextEngine.ProjectResolution.Clarify,
        )
        assertTrue(
            UniversalContextEngine.resolveContinueProject(
                "project phir se chalu karo", listOf(two.first()), now,
            ) is UniversalContextEngine.ProjectResolution.Single,
        )
    }

    @Test fun `unknown named project is honest none, never an unrelated substitute`() {
        val projects = listOf(project("eco:1", "Aura"), project("eco:2", "StickFlix"))
        assertEquals(
            UniversalContextEngine.ProjectResolution.None,
            UniversalContextEngine.resolveContinueProject(
                "Zebra project continue karo", projects, now,
            ),
        )
        assertEquals(
            UniversalContextEngine.ProjectResolution.None,
            UniversalContextEngine.resolveContinueProject(
                "mera project continue karo", emptyList(), now,
            ),
        )
    }

    @Test fun `archived projects do not resolve`() {
        val projects = listOf(project("eco:1", "Aura", archived = true))
        assertEquals(
            UniversalContextEngine.ProjectResolution.None,
            UniversalContextEngine.resolveContinueProject(
                "Aura project continue karo", projects, now,
            ),
        )
    }

    // ── Project merge ─────────────────────────────────────────────────────

    @Test fun `same project in workspace and memory merges into one ref`() {
        val merged = UniversalContextEngine.mergeProjects(
            listOf(
                project("intel:9", "aura", touched = now, source = "memory"),
                project("eco:1", "Aura", touched = now - day, source = "workspace"),
                project("eco:2", "StickFlix"),
            ),
        )
        assertEquals(2, merged.size)
        val aura = merged.first { it.name.equals("aura", ignoreCase = true) }
        assertEquals("eco:1", aura.id)
        assertEquals(now, aura.lastTouchedAtEpochMs)
        assertEquals("workspace+memory", aura.source)
    }
}
