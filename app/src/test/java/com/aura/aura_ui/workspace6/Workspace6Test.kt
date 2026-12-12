package com.aura.aura_ui.workspace6

import com.aura.aura_ui.ecosystem.EcoCreative
import com.aura.aura_ui.ecosystem.EcoDocument
import com.aura.aura_ui.ecosystem.EcoProject
import com.aura.aura_ui.ecosystem.EcoTask
import com.aura.aura_ui.ecosystem.EcosystemAi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Workspace6Test {

    private val now = 1_700_000_000_000L

    // ── Project Intelligence ────────────────────────────────────────────────

    private fun planWithTasks(): ProjectPlan {
        var plan = ProjectPlan(id = "p1", projectId = "eco1", createdAtEpochMs = now)
        plan = (ProjectIntelligence.setObjective(plan, "Ship v9", "", now)
            as ProjectIntelligence.PlanEdit.Ok).plan
        plan = (ProjectIntelligence.addTask(plan, "Design", nowEpochMs = now)
            as ProjectIntelligence.PlanEdit.Ok).plan
        val designId = plan.tasks.first().id
        plan = (ProjectIntelligence.addTask(
            plan, "Build", dependsOn = listOf(designId),
            verificationCriteria = "CI green", nowEpochMs = now,
        ) as ProjectIntelligence.PlanEdit.Ok).plan
        return plan
    }

    @Test
    fun `blocked task cannot complete before its dependency`() {
        val plan = planWithTasks()
        val build = plan.tasks.first { it.title == "Build" }
        val result = ProjectIntelligence.completeTask(plan, build.id, "CI green run 12", now)
        assertTrue(result is ProjectIntelligence.PlanEdit.Err)
        assertEquals(listOf("Design"), ProjectIntelligence.readyTasks(plan).map { it.title })
        assertEquals(listOf("Build"), ProjectIntelligence.blockedTasks(plan).map { it.first.title })
    }

    @Test
    fun `task with verification criteria needs a verification note`() {
        var plan = planWithTasks()
        val design = plan.tasks.first { it.title == "Design" }
        plan = (ProjectIntelligence.completeTask(plan, design.id, "", now)
            as ProjectIntelligence.PlanEdit.Ok).plan
        val build = plan.tasks.first { it.title == "Build" }
        assertTrue(
            ProjectIntelligence.completeTask(plan, build.id, "  ", now)
                is ProjectIntelligence.PlanEdit.Err,
        )
        val done = (ProjectIntelligence.completeTask(plan, build.id, "CI green run 12", now)
            as ProjectIntelligence.PlanEdit.Ok).plan
        assertEquals(1f, ProjectIntelligence.progress(done))
        assertTrue(ProjectIntelligence.verificationReport(done).readyToClose)
        assertTrue(done.changeLog.any { it.action == "task-completed" })
    }

    @Test
    fun `objective and decision changes require a reason and keep history`() {
        var plan = planWithTasks()
        assertTrue(
            ProjectIntelligence.setObjective(plan, "Ship v10", "", now)
                is ProjectIntelligence.PlanEdit.Err,
        )
        plan = (ProjectIntelligence.addDecision(
            plan, "Store", "Encrypted prefs", nowEpochMs = now,
        ) as ProjectIntelligence.PlanEdit.Ok).plan
        val decisionId = plan.decisions.first().id
        assertTrue(
            ProjectIntelligence.supersedeDecision(plan, decisionId, "Room DB", "", now)
                is ProjectIntelligence.PlanEdit.Err,
        )
        val changed = (ProjectIntelligence.supersedeDecision(
            plan, decisionId, "Room DB", "Queries got complex", now,
        ) as ProjectIntelligence.PlanEdit.Ok).plan
        assertEquals(2, changed.decisions.size)
        assertEquals(1, changed.decisions.count { it.isActive })
        assertEquals("Room DB", changed.decisions.first { it.isActive }.decision)
        assertTrue(changed.changeLog.any { it.action == "decision-superseded" })
    }

    @Test
    fun `dependency cycle is detected`() {
        val a = PlanTask(id = "a", title = "A", dependsOn = listOf("b"))
        val b = PlanTask(id = "b", title = "B", dependsOn = listOf("a"))
        val plan = ProjectPlan(id = "p", objective = "x", tasks = listOf(a, b))
        assertNotNull(ProjectIntelligence.findCycle(plan.tasks))
        assertTrue(ProjectIntelligence.validate(plan).any { "cycle" in it })
    }

    @Test
    fun `continue context is built from saved state only`() {
        val plan = planWithTasks()
        val project = EcoProject("eco1", "Aura", "", now, now)
        val ecoTasks = listOf(EcoTask("t1", "eco1", "Fix lag", createdAtEpochMs = now))
        val context = ProjectIntelligence.continueContext(plan, project, ecoTasks)
        assertTrue("Ship v9" in context)
        assertTrue("Ready to start: Design" in context)
        assertTrue("Fix lag" in context)
    }

    // ── Memory 6.0 / SecretGuard ────────────────────────────────────────────

    @Test
    fun `secrets are refused, topic mentions only warn`() {
        assertEquals(
            SecretGuard.Verdict.REFUSE,
            SecretGuard.assess("my api key is sk-1234567890abcdefghij").verdict,
        )
        assertEquals(
            SecretGuard.Verdict.REFUSE,
            SecretGuard.assess("password: hunter2secret").verdict,
        )
        assertEquals(
            SecretGuard.Verdict.REFUSE,
            SecretGuard.assess("card 4242 4242 4242 4242").verdict,
        )
        assertEquals(
            SecretGuard.Verdict.WARN,
            SecretGuard.assess("remind me to change my password tomorrow").verdict,
        )
        assertEquals(
            SecretGuard.Verdict.ALLOW,
            SecretGuard.assess("prefers dark mode and Hinglish replies").verdict,
        )
    }

    @Test
    fun `memory add gate refuses secrets and flags duplicates`() {
        val entry = Memory6.newEntry(
            MemoryCategory.PREFERENCE, "Reply style", "Hinglish, short", nowEpochMs = now,
        )
        assertTrue(Memory6.checkAdd(entry, emptyList()) is Memory6.AddResult.Added)
        val secret = Memory6.newEntry(
            MemoryCategory.PREFERENCE, "Key", "otp is 482910", nowEpochMs = now,
        )
        assertTrue(Memory6.checkAdd(secret, emptyList()) is Memory6.AddResult.Refused)
        val dupe = Memory6.newEntry(
            MemoryCategory.PREFERENCE, "Reply style", "Hinglish, short", nowEpochMs = now,
        )
        assertTrue(Memory6.checkAdd(dupe, listOf(entry)) is Memory6.AddResult.Duplicate)
    }

    @Test
    fun `temporary memories expire out of search, long-term stay`() {
        val temp = Memory6.newEntry(
            MemoryCategory.CONVERSATION, "Train timing", "Train at 6 pm",
            retention = MemoryRetention.TEMPORARY, temporaryForMs = 3_600_000,
            nowEpochMs = now,
        )
        val permanent = Memory6.newEntry(
            MemoryCategory.PREFERENCE, "Train preference", "Window seat in train",
            nowEpochMs = now,
        )
        val later = now + 7_200_000
        val hits = Memory6.search("train", listOf(temp, permanent), later)
        assertEquals(listOf(permanent.id), hits.map { it.entry.id })
        val (kept, expired) = Memory6.purgeExpired(listOf(temp, permanent), later)
        assertEquals(1, kept.size)
        assertEquals(1, expired.size)
    }

    @Test
    fun `correction counts and re-checks secrets`() {
        val entry = Memory6.newEntry(
            MemoryCategory.PROJECT, "Launch date", "March", nowEpochMs = now,
        )
        val corrected = Memory6.correct(entry, newBody = "April", nowEpochMs = now)
        assertTrue(corrected is Memory6.CorrectResult.Corrected)
        assertEquals(1, (corrected as Memory6.CorrectResult.Corrected).entry.corrections)
        assertTrue(
            Memory6.correct(entry, newBody = "password: abc12345", nowEpochMs = now)
                is Memory6.CorrectResult.Refused,
        )
    }

    @Test
    fun `export withholds secrets and import skips duplicates and secrets`() {
        val good = Memory6.newEntry(
            MemoryCategory.WORKFLOW, "Build flow", "Preview first, then APK", nowEpochMs = now,
        )
        // Bypass the gate to simulate pre-guard data.
        val bad = good.copy(id = "bad", title = "Key", body = "sk-1234567890abcdefghij")
        val export = Memory6.exportJson(listOf(good, bad))
        assertEquals(1, export.exported)
        assertEquals(1, export.withheldSecrets)
        assertFalse("sk-" in export.json)

        val imported = Memory6.importJson(export.json, listOf(good), now)
        assertEquals(0, imported.imported.size)
        assertEquals(1, imported.skippedDuplicates)

        val fresh = Memory6.importJson(export.json, emptyList(), now)
        assertEquals(1, fresh.imported.size)

        val malformed = Memory6.importJson("not json", emptyList(), now)
        assertEquals(0, malformed.imported.size)
        assertTrue(malformed.error.isNotEmpty())
    }

    @Test
    fun `summary counts categories and retention`() {
        val entries = listOf(
            Memory6.newEntry(MemoryCategory.PREFERENCE, "A", nowEpochMs = now),
            Memory6.newEntry(
                MemoryCategory.TASK_HISTORY, "B",
                retention = MemoryRetention.TEMPORARY, temporaryForMs = 86_400_000,
                nowEpochMs = now,
            ),
        )
        val summary = Memory6.summarise(entries, now)
        assertEquals(2, summary.total)
        assertEquals(1, summary.temporary)
        assertEquals(1, summary.longTerm)
    }

    // ── Knowledge / Research ────────────────────────────────────────────────

    private fun doc(id: String, name: String, text: String) =
        EcoDocument(id, "", name, "text/plain", text.length.toLong(), text, "", "", now)

    @Test
    fun `cited answer carries citations, no match means no invention`() {
        val docs = listOf(
            doc("d1", "plan.txt", "The launch is planned for April with a beta in March."),
            doc("d2", "food.txt", "Recipes for dal and rice."),
        )
        val answer = KnowledgeResearch6.citedAnswer("when is the launch", docs)
        assertTrue(answer.hasSources)
        assertEquals("plan.txt", answer.citations.first().documentName)
        assertTrue("[1]" in answer.citationBlock())

        val none = KnowledgeResearch6.citedAnswer("quantum chromodynamics lattice", docs)
        assertFalse(none.hasSources)
        assertTrue("Do not invent" in none.instruction)
    }

    @Test
    fun `claim without a real citation is demoted to assumption`() {
        val docs = listOf(doc("d1", "plan.txt", "Launch in April."))
        val answer = KnowledgeResearch6.citedAnswer("launch", docs)
        val sourced = KnowledgeResearch6.labelClaim("Launch is in April", 1, answer.citations)
        assertEquals(KnowledgeResearch6.ClaimLabel.SOURCE, sourced.label)
        val dangling = KnowledgeResearch6.labelClaim("Launch is in May", 9, answer.citations)
        assertEquals(KnowledgeResearch6.ClaimLabel.ASSUMPTION, dangling.label)
        assertNull(dangling.citationIndex)
    }

    @Test
    fun `cross-document comparison reports shared and unique terms`() {
        val a = doc("a", "a.txt", "battery camera display battery phone review")
        val b = doc("b", "b.txt", "battery charging cable phone accessory")
        val comparison = KnowledgeResearch6.compareDocuments(a, b)
        assertTrue("battery" in comparison.sharedTerms)
        assertTrue("camera" in comparison.onlyInA)
        assertTrue("charging" in comparison.onlyInB)
    }

    @Test
    fun `url validation blocks private and credentialed urls`() {
        assertTrue(
            KnowledgeResearch6.validateUrl("https://example.com/page")
                is KnowledgeResearch6.UrlCheck.Ok,
        )
        assertTrue(
            KnowledgeResearch6.validateUrl("http://192.168.1.1/admin")
                is KnowledgeResearch6.UrlCheck.Rejected,
        )
        assertTrue(
            KnowledgeResearch6.validateUrl("https://user:pass@example.com/")
                is KnowledgeResearch6.UrlCheck.Rejected,
        )
        assertTrue(
            KnowledgeResearch6.validateUrl("file:///etc/passwd")
                is KnowledgeResearch6.UrlCheck.Rejected,
        )
        val http = KnowledgeResearch6.validateUrl("http://example.com")
        assertTrue(http is KnowledgeResearch6.UrlCheck.Ok && http.warnings.isNotEmpty())
    }

    // ── Model Router ────────────────────────────────────────────────────────

    private fun status(
        id: String,
        configured: Boolean,
        selected: Boolean = false,
        capability: String = "AI text · reasoning · coding · captions",
    ) = EcosystemAi.ProviderStatus(id, id, capability, configured, "", selected)

    @Test
    fun `router picks selected first and never routes to unconfigured`() {
        val providers = ModelRouter6.fromProviderStatuses(
            listOf(
                status("groq", configured = true),
                status("gemini", configured = true, selected = true),
                status("openai", configured = false),
            ),
        )
        val decision = ModelRouter6.route(
            providers, emptyMap(), ModelRouter6.RouteRequest(RouterTask.CHAT), now,
        )
        assertTrue(decision is ModelRouter6.RouteDecision.Routed)
        val chain = (decision as ModelRouter6.RouteDecision.Routed).chain
        assertEquals(listOf("gemini", "groq"), chain.map { it.id })
    }

    @Test
    fun `video and vision are honestly not configured`() {
        val providers = ModelRouter6.fromProviderStatuses(
            listOf(
                status("gemini", configured = true, selected = true),
                status("video-generation", configured = false, capability = "Text-to-video"),
            ),
        )
        val video = ModelRouter6.route(
            providers, emptyMap(), ModelRouter6.RouteRequest(RouterTask.VIDEO), now,
        )
        assertTrue(video is ModelRouter6.RouteDecision.NotConfigured)
        assertTrue("NOT CONFIGURED" in (video as ModelRouter6.RouteDecision.NotConfigured).message)

        val vision = ModelRouter6.route(
            providers, emptyMap(), ModelRouter6.RouteRequest(RouterTask.VISION), now,
        )
        assertTrue(vision is ModelRouter6.RouteDecision.NotConfigured)
    }

    @Test
    fun `down providers leave the chain, degraded sink below healthy`() {
        val providers = ModelRouter6.fromProviderStatuses(
            listOf(
                status("gemini", configured = true, selected = true),
                status("groq", configured = true),
                status("mistral", configured = true),
            ),
        )
        var groqHealth: ProviderHealth? = null
        repeat(3) { groqHealth = ModelRouter6.recordFailure(groqHealth, "groq", "timeout", now) }
        val mistralHealth = ModelRouter6.recordFailure(null, "mistral", "HTTP 500", now)
        assertEquals(HealthState.DOWN, ModelRouter6.healthState(groqHealth, now))
        assertEquals(HealthState.DEGRADED, ModelRouter6.healthState(mistralHealth, now))

        val decision = ModelRouter6.route(
            providers,
            mapOf("groq" to groqHealth!!, "mistral" to mistralHealth),
            ModelRouter6.RouteRequest(RouterTask.CODING),
            now,
        ) as ModelRouter6.RouteDecision.Routed
        assertEquals(listOf("gemini", "mistral"), decision.chain.map { it.id })
    }

    @Test
    fun `streaming is not claimed without verification`() {
        val providers = ModelRouter6.fromProviderStatuses(
            listOf(status("gemini", configured = true, selected = true)),
        )
        assertEquals(StreamingSupport.UNKNOWN, providers.first().streaming)
        val decision = ModelRouter6.route(
            providers, emptyMap(),
            ModelRouter6.RouteRequest(RouterTask.CHAT, requireStreaming = true), now,
        )
        assertTrue(decision is ModelRouter6.RouteDecision.NotConfigured)
    }

    @Test
    fun `usage counters accumulate locally`() {
        var counters = emptyList<UsageCounter>()
        counters = ModelRouter6.recordUsage(counters, "gemini", RouterTask.CHAT, true, 100, now)
        counters = ModelRouter6.recordUsage(counters, "gemini", RouterTask.CHAT, false, 300, now)
        counters = ModelRouter6.recordUsage(counters, "gemini", RouterTask.CODING, true, 200, now)
        val summary = ModelRouter6.usageSummaries(counters).first()
        assertEquals(3, summary.calls)
        assertEquals(200L, summary.averageLatencyMs)
        assertTrue(summary.successRate!! in 0.66f..0.67f)
    }

    // ── Creative Intelligence ───────────────────────────────────────────────

    @Test
    fun `video is not configured while video plan works as text`() {
        val statuses = listOf(
            status("gemini", configured = true, selected = true),
            status("pollinations-image", configured = true, capability = "Image generation"),
            status("video-generation", configured = false, capability = "Text-to-video"),
        )
        assertFalse(
            CreativeIntelligence6.availability(CreativeIntelligence6.KIND_VIDEO, statuses)
                .configured,
        )
        assertTrue(
            "NOT CONFIGURED" in CreativeIntelligence6
                .availability(CreativeIntelligence6.KIND_VIDEO, statuses).label,
        )
        assertTrue(CreativeIntelligence6.availability("VIDEO_PLAN", statuses).configured)
        assertTrue(CreativeIntelligence6.availability("IMAGE", statuses).configured)

        val record = CreativeIntelligence6.beginGeneration(
            CreativeIntelligence6.KIND_VIDEO, "a cat flying", "", statuses, now,
        )
        assertEquals(GenerationStatus.NOT_CONFIGURED.name, record.status)
    }

    @Test
    fun `creatives organise into shelves and generation transitions guard terminal states`() {
        val items = listOf(
            EcoCreative("c1", "proj1", "IMAGE", "cat", "", "/tmp/cat.jpg", "Pollinations", now),
            EcoCreative("c2", "proj1", "CAPTION", "cat pic", "cute!", "", "Gemini", now + 1),
            EcoCreative("c3", "", "SCRIPT", "intro", "hello", "", "Gemini", now + 2),
        )
        val shelves = CreativeIntelligence6.organise(items)
        assertEquals(2, shelves.size)
        assertEquals("", shelves.first().ecoProjectId) // newest first
        assertEquals(2, shelves.first { it.ecoProjectId == "proj1" }.items.size)

        val record = GenerationRecord(
            id = "g1", kind = "IMAGE", prompt = "cat",
            status = GenerationStatus.RUNNING.name, createdAtEpochMs = now,
        )
        val done = CreativeIntelligence6.transition(
            record, GenerationStatus.SUCCEEDED, outputRefId = "c1", nowEpochMs = now + 5,
        )
        assertNotNull(done)
        assertEquals(now + 5, done!!.finishedAtEpochMs)
        assertNull(
            CreativeIntelligence6.transition(done, GenerationStatus.RUNNING, nowEpochMs = now + 6),
        )
    }
}
