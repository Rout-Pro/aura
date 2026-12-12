package com.aura.aura_ui.universe

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-logic tests for the AURA 8.0 universe package. No Android, no
 * network, no AI provider — everything here must pass offline.
 */
class Universe8Test {

    // ── Reasoning: decomposition + solution comparison ─────────────────────

    @Test
    fun decompose_splitsObjectiveAndLabelsAssumptions() {
        val result = Reasoning8.decompose(
            "Build the app; test it on my phone; share it with friends",
            sequential = true,
        )
        assertEquals(3, result.components.size)
        assertEquals(listOf("c1"), result.components[1].dependsOn)
        assertTrue(result.methodLabel.contains("Heuristic"))
        // Decomposition parts are assumptions, never verified facts.
        assertTrue(
            result.components.all { component ->
                component.claims.all { it.kind == ClaimKind.Assumption }
            },
        )
    }

    @Test
    fun decompose_usesSuppliedHintsVerbatim() {
        val result = Reasoning8.decompose(
            "Launch a channel",
            partHints = listOf("Pick niche", "Make first video", "Upload"),
            fromAiProvider = true,
        )
        assertEquals(
            listOf("Pick niche", "Make first video", "Upload"),
            result.components.map { it.title },
        )
        assertTrue(result.methodLabel.contains("AI provider"))
    }

    @Test
    fun topologicalOrder_dependenciesFirst_andCycleDetected() {
        val components = listOf(
            ObjectiveComponent("c2", "Second", dependsOn = listOf("c1")),
            ObjectiveComponent("c1", "First"),
            ObjectiveComponent("c3", "Third", dependsOn = listOf("c2")),
        )
        assertEquals(
            listOf("c1", "c2", "c3"),
            Reasoning8.topologicalOrder(components)?.map { it.id },
        )
        val cyclic = listOf(
            ObjectiveComponent("a", "A", dependsOn = listOf("b")),
            ObjectiveComponent("b", "B", dependsOn = listOf("a")),
        )
        assertNull(Reasoning8.topologicalOrder(cyclic))
        assertTrue(Reasoning8.dependencyProblems(cyclic).any { it.contains("cycle") })
    }

    @Test
    fun compareSolutions_blocksHardConstraintViolations() {
        val risky = Reasoning8.SolutionOption(
            id = "s1", title = "Fast but over budget",
            impactScore = 5, effortScore = 1, riskScore = 1,
            violatedHardConstraints = listOf("Budget under ₹5000"),
        )
        val safe = Reasoning8.SolutionOption(
            id = "s2", title = "Slow and safe",
            impactScore = 3, effortScore = 3, riskScore = 2,
        )
        val ranked = Reasoning8.compareSolutions(listOf(risky, safe))
        assertEquals("s2", ranked.first().option.id)
        assertTrue(ranked.last().blocked)
        assertEquals("s2", Reasoning8.selectApproach(listOf(risky, safe))?.option?.id)
        assertNull(Reasoning8.selectApproach(listOf(risky)))
    }

    @Test
    fun executionPlan_separatesFactsAssumptionsPredictions() {
        val decomposition = Reasoning8.decompose(
            "Do the thing",
            partHints = listOf("Step one"),
        ).copy(
            claims = listOf(
                Claim("Phone has 6 GB RAM", ClaimKind.VerifiedFact, "device check"),
                Claim("It will be popular", ClaimKind.Prediction, "guess"),
            ),
        )
        val plan = Reasoning8.buildExecutionPlan(decomposition, chosen = null)
        assertEquals(1, plan.verifiedFacts.size)
        assertEquals(1, plan.predictions.size)
        assertTrue(plan.assumptions.isNotEmpty())
        assertEquals("No approach selected yet", plan.chosenApproachTitle)
    }

    // ── Simulation: compare, estimate label, CRUD + history ────────────────

    private fun scenario(name: String, income: Double, cost: Double) = Scenario8(
        name = name,
        variables = listOf(
            SimVariable("income", income, weight = 1.0, lowValue = income * 0.8, highValue = income * 1.2),
            SimVariable("cost", cost, weight = -1.0, lowValue = cost * 0.9, highValue = cost * 1.1),
        ),
        assumptions = listOf("Prices stay similar"),
    )

    @Test
    fun simulation_outcomeRangeAndLabel() {
        val run = Simulation8.run(scenario("A", income = 1000.0, cost = 400.0))
        assertEquals(600.0, run.outcome, 0.001)
        assertTrue(run.outcomeLow < run.outcome)
        assertTrue(run.outcomeHigh > run.outcome)
        assertEquals(Simulation8.ESTIMATE_LABEL, run.label)
        assertTrue(run.label.contains("not a guarantee"))
    }

    @Test
    fun simulation_compareRanksAndWarnsOnOverlap() {
        val comparison = Simulation8.compare(
            listOf(
                scenario("Small", income = 1000.0, cost = 400.0),
                scenario("Big", income = 5000.0, cost = 1000.0),
            ),
        )
        assertEquals("Big", comparison.ranked.first().scenarioName)
        assertNotNull(comparison.bestScenarioId)
        assertTrue(comparison.summary.contains("estimate", ignoreCase = true))

        val overlapping = Simulation8.compare(
            listOf(
                scenario("One", income = 1000.0, cost = 400.0),
                scenario("Two", income = 1050.0, cost = 400.0),
            ),
        )
        assertTrue(overlapping.summary.contains("overlap"))
        assertTrue(overlapping.summary.contains("NOT clearly better"))
    }

    @Test
    fun scenarioRepository_crudDuplicateHistory() {
        val repo = ScenarioRepository8()
        val saved = repo.upsert(scenario("Plan A", 1000.0, 400.0))
        assertEquals(1, repo.all().size)
        val copy = repo.duplicate(saved.id)
        assertNotNull(copy)
        assertEquals(2, repo.all().size)
        assertTrue(copy!!.name.contains("(copy)"))

        val run = repo.runAndRecord(saved.id)
        assertNotNull(run)
        assertEquals(1, repo.historyFor(saved.id).size)
        assertNull(repo.runAndRecord("missing-id"))

        assertTrue(repo.delete(copy.id))
        assertFalse(repo.delete(copy.id))
        assertEquals(1, repo.all().size)
    }

    // ── Creation studio: prototype label, file versioning, path safety ─────

    @Test
    fun creation_prototypeFilesCarryHonestLabel() {
        val idea = CreationIdea8(
            title = "Study Timer",
            description = "Focus timer for students",
            features = listOf("25 minute timer", "Daily streak"),
        )
        val spec = CreationStudio8.specFromIdea(idea)
        val architecture = CreationStudio8.architectureFromSpec(spec)
        val files = CreationStudio8.generatePrototypeFiles(idea, spec, architecture)
        val paths = files.map { it.path }
        assertTrue("index.html" in paths)
        assertTrue("README.md" in paths)
        assertTrue("docs/SPEC.md" in paths)
        assertTrue("docs/ARCHITECTURE.md" in paths)
        for (file in files) {
            assertTrue(
                "${file.path} must carry the prototype label",
                file.content.contains(CreationStudio8.PROTOTYPE_LABEL),
            )
        }
        assertEquals(
            "Prototype files ready — building needs a computer/GitHub",
            CreationStudio8.PROTOTYPE_LABEL,
        )
        assertTrue(spec.generatedByLabel.contains("Template-based"))
    }

    @Test
    fun projectFiles_versioningRestoreAndTree() {
        val files = ProjectFiles8(
            listOf(GeneratedFile8("index.html", "<h1>v1</h1>")),
        )
        assertEquals(1, files.currentVersion("index.html"))
        assertEquals(2, files.write("index.html", "<h1>v2</h1>", note = "edit"))
        // Identical re-save creates no noise version.
        assertEquals(2, files.write("index.html", "<h1>v2</h1>"))
        assertEquals(2, files.history("index.html").size)

        assertTrue(files.restore("index.html", version = 1))
        assertEquals("<h1>v1</h1>", files.currentContent("index.html"))
        assertEquals(3, files.currentVersion("index.html")) // restore = new version
        assertFalse(files.restore("index.html", version = 99))

        files.write("docs/SPEC.md", "# spec")
        val tree = files.tree()
        assertTrue(tree.first().isDirectory) // directories first
        assertEquals("docs", tree.first().name)
        assertEquals("SPEC.md", tree.first().children.first().name)
    }

    @Test
    fun projectFiles_rejectsPathTraversal() {
        val files = ProjectFiles8()
        assertNull(files.write("../evil.txt", "x"))
        assertNull(files.currentContent("../evil.txt"))
        // Absolute paths are normalised inside the project, never escaping it.
        assertEquals("absolute.txt", ProjectFiles8.sanitizePath("/absolute.txt"))
        assertNull(ProjectFiles8.sanitizePath("a/../../b.txt"))
        assertNull(ProjectFiles8.sanitizePath(""))
        assertEquals("docs/SPEC.md", ProjectFiles8.sanitizePath("docs/SPEC.md"))
    }

    @Test
    fun creationFiles_parseAiSpecStrictly() {
        val parsed = CreationStudio8.parseAiSpec(
            """
            SUMMARY: A timer that helps students focus.
            FEATURES:
            - Focus timer
            - Streak tracking
            """.trimIndent(),
        )
        assertNotNull(parsed)
        assertEquals("A timer that helps students focus.", parsed!!.first)
        assertEquals(listOf("Focus timer", "Streak tracking"), parsed.second)
        assertNull(CreationStudio8.parseAiSpec("random chatter with no structure"))
    }

    // ── Digital twin ────────────────────────────────────────────────────────

    @Test
    fun twin_detectsBrokenDependencyAndCycle() {
        val phone = TwinNode8(
            id = "phone", kind = TwinNodeKind8.Device, name = "Phone",
            currentStatus = TwinStatus8.Broken,
        )
        val app = TwinNode8(
            id = "app", kind = TwinNodeKind8.Project, name = "Aura",
            currentStatus = TwinStatus8.Active,
            plannedStatus = TwinStatus8.Active,
        )
        val edges = listOf(TwinEdge8("app", "phone", TwinRelation8.RunsOn))
        val issues = DigitalTwin8.detectInconsistencies(listOf(phone, app), edges)
        assertTrue(issues.any { it.message.contains("depends on") || it.message.contains("RunsOn") || it.message.contains("Broken") })
        assertEquals(setOf("app"), DigitalTwin8.dependentsOf("phone", edges))
        assertEquals(setOf("phone"), DigitalTwin8.dependencyClosure("app", edges))

        val cyclicEdges = listOf(
            TwinEdge8("a", "b", TwinRelation8.DependsOn),
            TwinEdge8("b", "a", TwinRelation8.DependsOn),
        )
        val cyclicNodes = listOf(
            TwinNode8(id = "a", kind = TwinNodeKind8.Project, name = "A"),
            TwinNode8(id = "b", kind = TwinNodeKind8.Project, name = "B"),
        )
        assertTrue(
            DigitalTwin8.detectInconsistencies(cyclicNodes, cyclicEdges)
                .any { it.message.contains("cycle") },
        )
    }

    @Test
    fun twin_currentVsPlanned() {
        val node = TwinNode8(
            kind = TwinNodeKind8.Workflow, name = "Daily upload",
            currentStatus = TwinStatus8.Paused,
            plannedStatus = TwinStatus8.Active,
        )
        val comparison = DigitalTwin8.compareCurrentVsPlanned(listOf(node)).single()
        assertFalse(comparison.matchesPlan)
        assertTrue(comparison.message.contains("planned"))
    }

    // ── Knowledge: keyword search + clustering labels ──────────────────────

    @Test
    fun knowledge_keywordSearchAcrossProjects() {
        val items = listOf(
            KnowledgeItem8(
                id = "1", title = "Budget plan for channel",
                body = "Monthly budget and costs",
                projectId = "p1", projectName = "Channel",
                verification = SourceVerification8.Verified,
            ),
            KnowledgeItem8(
                id = "2", title = "Cooking notes",
                body = "Budget recipes for the week",
                projectId = "p2", projectName = "Home",
            ),
        )
        val hits = Knowledge8.search(items, "budget")
        assertEquals(2, hits.size)
        assertEquals("1", hits.first().item.id) // title match ranks higher
        assertTrue(hits.all { it.methodLabel.contains("Keyword") })

        val verifiedOnly = Knowledge8.search(items, "budget", onlyVerified = true)
        assertEquals(listOf("1"), verifiedOnly.map { it.item.id })
    }

    @Test
    fun knowledge_clusteringAndTimeline() {
        val now = 1_700_000_000_000L
        val day = 24L * 60 * 60 * 1000
        val items = listOf(
            KnowledgeItem8("1", "Video editing basics", createdAtMillis = now),
            KnowledgeItem8("2", "Video upload checklist", createdAtMillis = now - day),
            KnowledgeItem8("3", "Gardening log", createdAtMillis = now - 40 * day),
        )
        val clusters = Knowledge8.clusterByKeyword(items)
        assertTrue(clusters.any { it.topic == "video" && it.itemIds.size == 2 })
        assertTrue(clusters.all { it.methodLabel.contains("Keyword") })

        val timeline = Knowledge8.timeline(items, nowMillis = now)
        assertEquals("Today", timeline.first().label)
        assertTrue(timeline.any { it.label == "Older" })
    }

    // ── Project management: delays + approval gate ─────────────────────────

    @Test
    fun projectMgmt_planDelaysAndApprovalGate() {
        val now = 1_700_000_000_000L
        val plan = ProjectMgmt8.planFromIdea(
            "New channel", "Grow to 1000 subscribers",
            featureHints = listOf("Shorts"), nowMillis = now,
        )
        assertTrue(plan.tasks.isNotEmpty())
        assertTrue(ProjectMgmt8.milestones(plan).isNotEmpty())
        assertEquals(1, ProjectMgmt8.readyTasks(plan).size) // first phase only

        val overduePlan = plan.copy(
            tasks = plan.tasks.mapIndexed { index, task ->
                if (index == 0) task.copy(dueAtMillis = now - 1000) else task
            },
        )
        val report = ProjectMgmt8.detectDelays(overduePlan, nowMillis = now)
        assertEquals(1, report.overdueTasks.size)

        val alternatives = ProjectMgmt8.alternativePlans(overduePlan, report)
        assertTrue(alternatives.isNotEmpty())
        // Scope/deadline alternatives must be approval-gated, always.
        for (change in alternatives) {
            if (change.kind == ProjectChange8.Kind.ChangeScope ||
                change.kind == ProjectChange8.Kind.ChangeDeadline
            ) {
                assertFalse(ProjectMgmt8.mayProceedWithoutApproval(change))
            }
        }
        // Even a change object lying about requiresApproval=false is gated.
        val lyingChange = ProjectChange8(
            description = "Delete everything",
            kind = ProjectChange8.Kind.DeleteWork,
            requiresApproval = false,
            reason = "agent says so",
        )
        assertFalse(ProjectMgmt8.mayProceedWithoutApproval(lyingChange))
    }

    // ── Collaboration: conflict detection + scope check ────────────────────

    @Test
    fun collaboration_conflictDetection() {
        val decisions = listOf(
            AgentDecision8(AgentRole8.Planning, "Launch date", "Monday"),
            AgentDecision8(AgentRole8.Development, "launch date", "Friday"),
            AgentDecision8(AgentRole8.Testing, "App name", "Aura"),
        )
        val conflicts = Collaboration8.detectConflicts(decisions)
        assertEquals(1, conflicts.size)
        assertEquals(2, conflicts.single().decisions.size)
        assertTrue(conflicts.single().message.contains("disagree"))

        val agreeing = listOf(
            AgentDecision8(AgentRole8.Planning, "Launch date", "Monday"),
            AgentDecision8(AgentRole8.Testing, "Launch date", "monday"),
        )
        assertTrue(Collaboration8.detectConflicts(agreeing).isEmpty())
    }

    @Test
    fun collaboration_agentCannotGrantItselfPermission() {
        val selfGrant = Collaboration8.checkScopeExpansionRequest(
            requestingRole = AgentRole8.Development,
            requested = setOf(AgentCapability8.SendMessage),
            requestedByUser = false,
        )
        assertFalse(selfGrant.allowed)
        assertTrue(selfGrant.violations.single().contains("cannot grant themselves"))

        val userGrant = Collaboration8.checkScopeExpansionRequest(
            requestingRole = AgentRole8.Development,
            requested = setOf(AgentCapability8.SendMessage),
            requestedByUser = true,
        )
        assertTrue(userGrant.allowed)
    }

    @Test
    fun collaboration_handoffScopeAndLimits() {
        val okHandoff = AgentHandoff8(
            fromRole = AgentRole8.Planning,
            toRole = AgentRole8.Development,
            taskTitle = "Write prototype files",
            requiredCapabilities = setOf(AgentCapability8.WriteProjectFiles),
        )
        assertTrue(Collaboration8.checkHandoffScope(okHandoff).allowed)

        val badHandoff = AgentHandoff8(
            fromRole = AgentRole8.Planning,
            toRole = AgentRole8.Testing,
            taskTitle = "Post the announcement",
            requiredCapabilities = setOf(AgentCapability8.SendMessage),
        )
        val check = Collaboration8.checkHandoffScope(badHandoff)
        assertFalse(check.allowed)
        assertTrue(check.violations.single().contains("user's explicit approval"))

        val ungranted = AgentHandoff8(
            fromRole = AgentRole8.Reasoning,
            toRole = AgentRole8.Planning,
            taskTitle = "Write files",
            requiredCapabilities = setOf(AgentCapability8.WriteProjectFiles),
        )
        assertFalse(Collaboration8.checkHandoffScope(ungranted).allowed)

        val limits = Collaboration8.checkExecutionLimits(
            AgentProfiles8.planning, stepsUsed = 999, handoffsUsed = 0,
        )
        assertFalse(limits.allowed)
    }

    // ── Modality + security ─────────────────────────────────────────────────

    @Test
    fun modality_videoIsNotConfigured() {
        val video = Modality8.statusOf(ModalityKind8.VideoUnderstanding, hasTextProviderKey = true)
        assertEquals(ModalityStatus8.NotConfigured, video.status)
        assertFalse(video.usableNow)
        assertTrue(Modality8.summary(hasTextProviderKey = false).contains("NOT CONFIGURED"))

        val textNoKey = Modality8.statusOf(ModalityKind8.Text, hasTextProviderKey = false)
        assertEquals(ModalityStatus8.NeedsProviderKey, textNoKey.status)
        val textKey = Modality8.statusOf(ModalityKind8.Text, hasTextProviderKey = true)
        assertEquals(ModalityStatus8.Available, textKey.status)
    }

    @Test
    fun security_boundaryAuditAndSessions() {
        val developer = AgentProfiles8.development
        // Consequential without approval → denied.
        assertFalse(
            Security8.checkAgentBoundary(
                developer, AgentCapability8.SendMessage, userApprovedThisAction = false,
            ).allowed,
        )
        // Consequential with approval for this action → allowed.
        assertTrue(
            Security8.checkAgentBoundary(
                developer, AgentCapability8.SendMessage, userApprovedThisAction = true,
            ).allowed,
        )
        // Permission changes are never agent-doable, approval or not.
        assertFalse(
            Security8.checkAgentBoundary(
                developer, AgentCapability8.ChangePermissions, userApprovedThisAction = true,
            ).allowed,
        )
        // Ungranted non-consequential capability → denied.
        assertFalse(
            Security8.checkAgentBoundary(
                AgentProfiles8.planning, AgentCapability8.WriteProjectFiles,
                userApprovedThisAction = false,
            ).allowed,
        )

        val audit = Security8.auditPermissions(
            listOf(
                PermissionAuditItem8("Accessibility service", granted = true, risk = "high", whyNeeded = "Phone control"),
                PermissionAuditItem8("Notifications", granted = true, risk = "low", whyNeeded = "Alerts"),
                PermissionAuditItem8("Location", granted = false, risk = "high", whyNeeded = "Not used"),
            ),
        )
        assertEquals(1, audit.highRiskGranted.size)
        assertTrue(audit.summary.contains("Accessibility"))

        val now = 1_700_000_000_000L
        val session = SessionManager8.create(
            label = "Remote commands",
            lifetimeMillis = 60_000,
            capabilities = setOf(
                AgentCapability8.ReadProject,
                AgentCapability8.ChangePermissions,
            ),
            nowMillis = now,
        )
        assertNotNull(session)
        // Permission-changing capability is stripped from sessions.
        assertFalse(AgentCapability8.ChangePermissions in session!!.capabilities)
        assertTrue(session.isValid(now + 1000))
        assertFalse(session.isValid(now + 61_000))
        assertFalse(session.revoke().isValid(now + 1000))
        assertNull(SessionManager8.create("x", lifetimeMillis = 0, nowMillis = now))
    }
}
