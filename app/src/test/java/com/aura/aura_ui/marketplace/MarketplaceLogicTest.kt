package com.aura.aura_ui.marketplace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-logic tests for the AURA 7.0 marketplace layer: catalog
 * enable/disable, scope validation, custom-agent limits, integration
 * status rules, workflow template export/import round-trip, and routine
 * pause/resume/cancel. No Android framework involved.
 */
class MarketplaceLogicTest {

    // ── Catalog ──────────────────────────────────────────────────────────────

    @Test
    fun `every spec category has at least one built-in agent`() {
        assertEquals(
            AgentCategory.entries.toSet(),
            AgentCatalog.populatedCategories().toSet(),
        )
    }

    @Test
    fun `built-in ids are unique and defaults are inside allowed scopes`() {
        val ids = AgentCatalog.builtIns.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        AgentCatalog.builtIns.forEach { agent ->
            assertTrue(
                "${agent.id} default scopes must be allowed",
                agent.defaultScopes.all { it in agent.allowedScopes },
            )
            assertTrue(
                "${agent.id} must not allow duplicate scopes",
                agent.allowedScopes.size == agent.allowedScopes.toSet().size,
            )
        }
    }

    @Test
    fun `enable then disable keeps scopes saved but inactive`() {
        val agent = AgentCatalog.builtInById("researcher")!!
        val initial = AgentCatalog.effectiveState(agent, null)
        assertFalse(initial.enabled)

        val enabled = AgentCatalog.setEnabled(agent, initial, true, nowEpochMs = 100)
        assertTrue(enabled.enabled)
        assertEquals(agent.defaultScopes.toSet(), AgentCatalog.effectiveScopes(enabled))

        val disabled = AgentCatalog.setEnabled(agent, enabled, false, nowEpochMs = 200)
        assertFalse(disabled.enabled)
        assertEquals(agent.defaultScopes, disabled.grantedScopes)
        assertTrue(AgentCatalog.effectiveScopes(disabled).isEmpty())
    }

    @Test
    fun `saved state wins over catalog defaults`() {
        val agent = AgentCatalog.builtInById("planner")!!
        assertTrue(agent.enabledByDefault)
        val saved = AgentUserState(agent.id, enabled = false, grantedScopes = emptyList())
        val effective = AgentCatalog.effectiveState(agent, saved)
        assertFalse(effective.enabled)
        assertTrue(effective.grantedScopes.isEmpty())
    }

    // ── Scope validation ─────────────────────────────────────────────────────

    @Test
    fun `scope grant outside the allowed set is rejected`() {
        val agent = AgentCatalog.builtInById("researcher")!!
        val result = AgentCatalog.validateScopes(
            agent,
            listOf(PermissionScope.WebSearch, PermissionScope.SendMessages),
        )
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("Send messages") })

        val current = AgentCatalog.effectiveState(agent, null)
        assertNull(
            AgentCatalog.setScopes(
                agent, current, listOf(PermissionScope.DeleteData), nowEpochMs = 1,
            ),
        )
    }

    @Test
    fun `duplicate scopes are rejected and legal grants apply`() {
        val agent = AgentCatalog.builtInById("researcher")!!
        assertFalse(
            AgentCatalog.validateScopes(
                agent,
                listOf(PermissionScope.WebSearch, PermissionScope.WebSearch),
            ).isValid,
        )
        val current = AgentCatalog.effectiveState(agent, null)
        val updated = AgentCatalog.setScopes(
            agent, current,
            listOf(PermissionScope.WebSearch, PermissionScope.WriteWorkspace),
            nowEpochMs = 5,
        )
        assertNotNull(updated)
        assertEquals(
            listOf(PermissionScope.WebSearch, PermissionScope.WriteWorkspace),
            updated!!.grantedScopes,
        )
        assertEquals(5L, updated.updatedAtEpochMs)
    }

    @Test
    fun `custom agent cannot hold consequential scopes`() {
        val result = AgentCatalog.validateCustomAgent(
            name = "Helper", role = "Helps", prompt = "Be helpful.",
            scopes = listOf(PermissionScope.ReadWorkspace, PermissionScope.SendMessages),
            existingCount = 0, isNew = true,
        )
        assertFalse(result.isValid)
        assertTrue(result.errors.any { it.contains("Send messages") })
    }

    @Test
    fun `custom agent profile validation bounds`() {
        assertTrue(
            AgentCatalog.validateCustomAgent(
                "Helper", "Helps", "Be helpful.",
                listOf(PermissionScope.ReadWorkspace),
                existingCount = 0, isNew = true,
            ).isValid,
        )
        assertFalse(
            AgentCatalog.validateCustomAgent(
                "", "Helps", "Be helpful.", emptyList(),
                existingCount = 0, isNew = true,
            ).isValid,
        )
        assertFalse(
            AgentCatalog.validateCustomAgent(
                "Helper", "Helps", "x".repeat(AgentCatalog.MAX_PROMPT_CHARS + 1),
                emptyList(), existingCount = 0, isNew = true,
            ).isValid,
        )
        assertFalse(
            AgentCatalog.validateCustomAgent(
                "Helper", "Helps", "Be helpful.", emptyList(),
                existingCount = AgentCatalog.MAX_CUSTOM_AGENTS, isNew = true,
            ).isValid,
        )
        // Editing an existing agent at the cap is still allowed.
        assertTrue(
            AgentCatalog.validateCustomAgent(
                "Helper", "Helps", "Be helpful.", emptyList(),
                existingCount = AgentCatalog.MAX_CUSTOM_AGENTS, isNew = false,
            ).isValid,
        )
    }

    @Test
    fun `activity log is newest first and capped`() {
        var log = emptyList<AgentActivityEntry>()
        repeat(AgentCatalog.MAX_ACTIVITY_ENTRIES + 10) { i ->
            log = AgentCatalog.appendActivity(
                log,
                AgentActivityEntry("id$i", i.toLong(), "a", "Agent", "Enabled"),
            )
        }
        assertEquals(AgentCatalog.MAX_ACTIVITY_ENTRIES, log.size)
        assertEquals("id${AgentCatalog.MAX_ACTIVITY_ENTRIES + 9}", log.first().id)
    }

    // ── Integration status rules ─────────────────────────────────────────────

    @Test
    fun `saving configuration never produces Working`() {
        var state = IntegrationHub.initialState("gemini")
        assertEquals(IntegrationStatus.NotConfigured, state.status)

        state = IntegrationHub.markConfigured(state, nowEpochMs = 10)
        assertEquals(IntegrationStatus.Configured, state.status)

        state = IntegrationHub.markUntested(state)
        assertEquals(IntegrationStatus.Untested, state.status)
        assertFalse(IntegrationHub.isHonestlyWorking(state))
    }

    @Test
    fun `only a successful recorded test produces Working`() {
        var state = IntegrationHub.markUntested(
            IntegrationHub.markConfigured(IntegrationHub.initialState("tavily"), 10),
        )
        val passed = IntegrationHub.recordTest(
            state, ConnectionTestResult(20, success = true, detail = "3 sources."),
        )
        assertNotNull(passed)
        state = passed!!
        assertEquals(IntegrationStatus.Working, state.status)
        assertEquals(20L, state.lastConnectionEpochMs)
        assertTrue(IntegrationHub.isHonestlyWorking(state))

        // A later config change invalidates the test.
        val changed = IntegrationHub.markConfigured(state, nowEpochMs = 30)
        assertEquals(IntegrationStatus.Untested, changed.status)
        assertFalse(IntegrationHub.isHonestlyWorking(changed))
    }

    @Test
    fun `failed test produces Error with the reason kept`() {
        val state = IntegrationHub.markUntested(
            IntegrationHub.markConfigured(IntegrationHub.initialState("groq"), 10),
        )
        val failed = IntegrationHub.recordTest(
            state, ConnectionTestResult(20, success = false, detail = "HTTP 401"),
        )!!
        assertEquals(IntegrationStatus.Error, failed.status)
        assertEquals("HTTP 401", failed.lastError)
        assertEquals(0L, failed.lastConnectionEpochMs)
    }

    @Test
    fun `test cannot be recorded when not configured or disconnected`() {
        val fresh = IntegrationHub.initialState("openai")
        assertNull(
            IntegrationHub.recordTest(
                fresh, ConnectionTestResult(1, success = true, detail = "ok"),
            ),
        )
        val disconnected = IntegrationHub.disconnect(
            IntegrationHub.markConfigured(fresh, 10), nowEpochMs = 20,
        )
        assertEquals(IntegrationStatus.Disconnected, disconnected.status)
        assertNull(
            IntegrationHub.recordTest(
                disconnected, ConnectionTestResult(30, success = true, detail = "ok"),
            ),
        )
        // Reconfiguring after disconnect starts again at Configured.
        val again = IntegrationHub.markConfigured(disconnected, nowEpochMs = 40)
        assertEquals(IntegrationStatus.Configured, again.status)
    }

    @Test
    fun `sanitise repairs a fabricated Working state`() {
        val fabricated = IntegrationState(
            integrationId = "gemini",
            status = IntegrationStatus.Working,
            lastTest = null,
        )
        assertEquals(
            IntegrationStatus.Untested,
            IntegrationHub.sanitise(fabricated).status,
        )
        val fabricatedError = IntegrationState(
            integrationId = "gemini",
            status = IntegrationStatus.Error,
        )
        assertEquals(
            IntegrationStatus.Untested,
            IntegrationHub.sanitise(fabricatedError).status,
        )
        val honest = IntegrationState(
            integrationId = "gemini",
            status = IntegrationStatus.Working,
            lastTest = ConnectionTestResult(1, success = true, detail = "ok"),
        )
        assertEquals(IntegrationStatus.Working, IntegrationHub.sanitise(honest).status)
    }

    // ── Workflow templates ───────────────────────────────────────────────────

    @Test
    fun `built-in templates are all valid`() {
        assertEquals(4, WorkflowTemplates.builtIns.size)
        WorkflowTemplates.builtIns.forEach { template ->
            val result = WorkflowTemplates.validate(template)
            assertTrue("${template.id}: ${result.errors}", result.isValid)
        }
    }

    @Test
    fun `export then import round-trips a template`() {
        val original = WorkflowTemplates.builtInById("tpl-research")!!
        val json = WorkflowTemplates.exportJson(original, nowEpochMs = 123)
        val (imported, validation) = WorkflowTemplates.importJson(json)
        assertTrue(validation.errors.toString(), validation.isValid)
        assertNotNull(imported)
        assertEquals(original.id, imported!!.id)
        assertEquals(original.name, imported.name)
        assertEquals(original.variables, imported.variables)
        assertEquals(original.steps, imported.steps)
        // An imported copy is never marked built-in.
        assertFalse(imported.builtIn)
    }

    @Test
    fun `import rejects garbage, wrong kind and wrong schema`() {
        assertNull(WorkflowTemplates.importJson("not json").first)
        assertNull(WorkflowTemplates.importJson("{}").first)
        val wrongKind = WorkflowTemplates.exportJson(
            WorkflowTemplates.builtIns.first(), 1,
        ).replace("aura.workflow-template", "something.else")
        assertNull(WorkflowTemplates.importJson(wrongKind).first)
        val wrongSchema = WorkflowTemplates.exportJson(
            WorkflowTemplates.builtIns.first(), 1,
        ).replace("\"schemaVersion\": 1", "\"schemaVersion\": 99")
        assertNull(WorkflowTemplates.importJson(wrongSchema).first)
    }

    @Test
    fun `validation rejects dangling branches and unguarded consequential steps`() {
        val dangling = WorkflowTemplate(
            id = "t1", name = "Bad branch",
            steps = listOf(
                TemplateStep(
                    "s1", TemplateStepKind.CONDITION, "Check", "x",
                    thenStepId = "missing",
                ),
            ),
        )
        assertFalse(WorkflowTemplates.validate(dangling).isValid)

        val unguarded = WorkflowTemplate(
            id = "t2", name = "Unguarded",
            steps = listOf(
                TemplateStep(
                    "s1", TemplateStepKind.ACTION, "Send it", "send",
                    consequential = true,
                ),
            ),
        )
        assertFalse(WorkflowTemplates.validate(unguarded).isValid)

        val guarded = WorkflowTemplate(
            id = "t3", name = "Guarded",
            steps = listOf(
                TemplateStep("s1", TemplateStepKind.APPROVAL, "Ask first", "confirm"),
                TemplateStep(
                    "s2", TemplateStepKind.ACTION, "Send it", "send",
                    consequential = true,
                ),
            ),
        )
        assertTrue(WorkflowTemplates.validate(guarded).isValid)
    }

    @Test
    fun `validation rejects undeclared variables`() {
        val template = WorkflowTemplate(
            id = "t4", name = "Vars",
            steps = listOf(
                TemplateStep("s1", TemplateStepKind.AI, "Do", "About {{topic}}"),
            ),
        )
        assertFalse(WorkflowTemplates.validate(template).isValid)
    }

    @Test
    fun `fillVariables applies values and defaults, requires required ones`() {
        val template = WorkflowTemplates.builtInById("tpl-research")!!
        val (filled, ok) = WorkflowTemplates.fillVariables(
            template, mapOf("topic" to "monsoon farming"),
        )
        assertTrue(ok.errors.toString(), ok.isValid)
        val aiStep = filled.steps.first { it.kind == TemplateStepKind.AI }
        assertTrue(aiStep.detail.contains("monsoon farming"))
        assertTrue(aiStep.detail.contains("standard")) // default depth

        val (_, missing) = WorkflowTemplates.fillVariables(template, emptyMap())
        assertFalse(missing.isValid)
    }

    @Test
    fun `template converts to ecosystem workflow with matching step kinds`() {
        val template = WorkflowTemplates.builtInById("tpl-content-plan")!!
        val workflow = WorkflowTemplates.toEcoWorkflow(template, "wf-1", nowEpochMs = 7)
        assertEquals("wf-1", workflow.id)
        assertEquals(template.steps.size, workflow.steps.size)
        assertEquals(
            template.steps.map { it.kind.name },
            workflow.steps.map { it.kind },
        )
        assertTrue(workflow.steps.any { it.kind == "APPROVAL" })
    }

    // ── Automation routines ──────────────────────────────────────────────────

    @Test
    fun `routine catalog covers the spec routines with honest triggers`() {
        val ids = AutomationRoutines.catalog.map { it.id }.toSet()
        assertEquals(
            setOf(
                "file-organize", "content-plan", "document-summary",
                "project-report", "message-draft", "research-workflow",
                "milestone-tracking",
            ),
            ids,
        )
        val fileOrganize = AutomationRoutines.defById("file-organize")!!
        assertTrue(fileOrganize.userSelectedFolderOnly)
        assertEquals(
            listOf(RoutineTriggerType.Manual), fileOrganize.supportedTriggers,
        )
        val draft = AutomationRoutines.defById("message-draft")!!
        assertTrue(draft.draftOnly)
        assertTrue(draft.confirmationRequired)
    }

    @Test
    fun `enable rejects unsupported triggers and schedule without time`() {
        val def = AutomationRoutines.defById("file-organize")!!
        val state = AutomationRoutines.initialState(def.id)
        assertNull(
            AutomationRoutines.enable(
                def, state, RoutineTriggerType.Scheduled, "09:00", nowEpochMs = 1,
            ),
        )
        val scheduled = AutomationRoutines.defById("research-workflow")!!
        assertNull(
            AutomationRoutines.enable(
                scheduled, AutomationRoutines.initialState(scheduled.id),
                RoutineTriggerType.Scheduled, "", nowEpochMs = 1,
            ),
        )
        assertNotNull(
            AutomationRoutines.enable(
                scheduled, AutomationRoutines.initialState(scheduled.id),
                RoutineTriggerType.Scheduled, "09:00", nowEpochMs = 1,
            ),
        )
    }

    @Test
    fun `pause resume and cancel transitions`() {
        val def = AutomationRoutines.defById("milestone-tracking")!!
        var state = AutomationRoutines.enable(
            def, AutomationRoutines.initialState(def.id),
            RoutineTriggerType.Manual, "", nowEpochMs = 1,
        )!!
        // Nothing running yet: cancel is illegal, pause is fine.
        assertNull(AutomationRoutines.cancelRun(state, nowEpochMs = 2))
        state = AutomationRoutines.pause(state, nowEpochMs = 2)!!
        assertEquals(RoutineRunStatus.Paused, state.status)
        // A paused routine cannot start.
        assertNull(AutomationRoutines.startRun(state, nowEpochMs = 3))
        state = AutomationRoutines.resume(state, nowEpochMs = 3)!!
        assertEquals(RoutineRunStatus.Idle, state.status)

        state = AutomationRoutines.startRun(state, nowEpochMs = 4)!!
        assertEquals(RoutineRunStatus.Running, state.status)
        state = AutomationRoutines.cancelRun(state, nowEpochMs = 5)!!
        assertEquals(RoutineRunStatus.Cancelled, state.status)
        assertTrue(state.enabled) // cancelling a run keeps the routine enabled
        assertTrue(state.log.isNotEmpty())
    }

    @Test
    fun `unverified finish is never Completed and unconfirmed waits`() {
        val def = AutomationRoutines.defById("project-report")!!
        var state = AutomationRoutines.enable(
            def, AutomationRoutines.initialState(def.id),
            RoutineTriggerType.Manual, "", nowEpochMs = 1,
        )!!
        state = AutomationRoutines.startRun(state, nowEpochMs = 2)!!

        // Confirmation required but not given: waits, does not complete.
        val waiting = AutomationRoutines.finishRun(
            def, state, success = true, verified = true, confirmed = false,
            result = "draft ready", nowEpochMs = 3,
        )
        assertEquals(RoutineRunStatus.AwaitingConfirmation, waiting.status)

        // Confirmed but unverified: failed, not completed.
        val unverified = AutomationRoutines.finishRun(
            def, waiting, success = true, verified = false, confirmed = true,
            result = "draft ready", nowEpochMs = 4,
        )
        assertEquals(RoutineRunStatus.Failed, unverified.status)

        // Verified + confirmed from a running state: completed.
        var again = AutomationRoutines.startRun(unverified, nowEpochMs = 5)!!
        again = AutomationRoutines.finishRun(
            def, again, success = true, verified = true, confirmed = true,
            result = "report saved", nowEpochMs = 6,
        )
        assertEquals(RoutineRunStatus.Completed, again.status)
    }
}
