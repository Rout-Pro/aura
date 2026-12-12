package com.aura.aura_ui.collective

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** AURA 11.0 collective package — pure-logic unit tests (JUnit4). */
class CollectiveLogicTest {

    // ---- Collective Intelligence Network ----

    @Test
    fun duplicateActionIsPreventedByControllerGuard() {
        val controller = Collective11.newMasterController()
        controller.addTask(CollectiveTask("t1", "Send report", AgentRole.AUTOMATION, actionKey = "send-report"))
        controller.addTask(CollectiveTask("t2", "Send report again", AgentRole.AUTOMATION, actionKey = "send-report"))
        assertTrue(controller.assign("t1").allowed)
        val second = controller.assign("t2")
        assertFalse(second.allowed)
        assertTrue(second.reason.contains("duplicate", ignoreCase = true))
    }

    @Test
    fun conflictingResultsAreDetected() {
        val controller = Collective11.newMasterController()
        controller.addTask(CollectiveTask("t1", "Check price", AgentRole.DATA, actionKey = "price"))
        controller.addTask(CollectiveTask("t2", "Check price 2", AgentRole.DATA, actionKey = "price"))
        controller.recordResult("t1", "Price is 100", 0.9, success = true)
        controller.recordResult("t2", "Price is 120", 0.8, success = true)
        val conflicts = controller.detectConflicts()
        assertEquals(1, conflicts.size)
        assertEquals("price", conflicts[0].actionKey)
        assertEquals(setOf("t1", "t2"), conflicts[0].taskIds.toSet())
    }

    @Test
    fun selfVerificationIsRefusedIndependentVerificationWorks() {
        val controller = Collective11.newMasterController()
        controller.addTask(CollectiveTask("t1", "Build", AgentRole.DEVELOPMENT, actionKey = "build"))
        assertTrue(controller.assign("t1").allowed)
        val producer = controller.task("t1")!!.assignedAgentId!!
        controller.recordResult("t1", "Built", 0.9, success = true)
        assertFalse(controller.verify("t1", producer, approved = true, notes = "looks fine").allowed)
        assertTrue(controller.verify("t1", "agent-verification", approved = true, notes = "checked").allowed)
        assertTrue(controller.verdicts().single().independent)
    }

    @Test
    fun parallelGroupsRespectDependenciesAndReassignmentWorks() {
        val controller = Collective11.newMasterController()
        controller.addTask(CollectiveTask("a", "A", AgentRole.PLANNING, actionKey = "a"))
        controller.addTask(CollectiveTask("b", "B", AgentRole.RESEARCH, actionKey = "b"))
        controller.addTask(
            CollectiveTask("c", "C", AgentRole.DEVELOPMENT, dependencies = setOf("a", "b"), actionKey = "c")
        )
        val plan = controller.planCollaboratively("objective")
        assertFalse(plan.hasCycle)
        assertEquals(listOf("a", "b"), plan.parallelGroups[0])
        assertEquals(listOf("c"), plan.parallelGroups[1])
        assertFalse(controller.assign("c").allowed) // deps not done
        assertTrue(controller.assign("a").allowed)
        assertTrue(controller.reassign("a", "agent busy").allowed)
        assertEquals(CollectiveTaskStatus.QUEUED, controller.task("a")!!.status)
        assertEquals(1, controller.task("a")!!.reassignments)
    }

    @Test
    fun resourceBudgetBlocksAssignment() {
        val controller = Collective11.newMasterController()
        controller.addTask(
            CollectiveTask("big", "Big", AgentRole.DATA, actionKey = "big", resourceCost = 10)
        )
        assertFalse(controller.assign("big", resourceBudget = 5).allowed)
        assertTrue(controller.assign("big", resourceBudget = 10).allowed)
    }

    // ---- Long-Horizon Execution ----

    private fun sampleObjective(): HorizonObjective = HorizonObjective(
        id = "o1",
        title = "Ship feature",
        milestones = listOf(Milestone("m1", "MVP", listOf("t1", "t2"), "both tasks done")),
        tasks = listOf(
            HorizonTask("t1", "Design"),
            HorizonTask("t2", "Build", dependencies = setOf("t1"), requiredResources = setOf("api-key"))
        )
    )

    @Test
    fun longHorizonBlockedMissingResourceAndResume() {
        val objective = sampleObjective()
        objective.status = HorizonStatus.ACTIVE
        objective.tasks[0].status = CollectiveTaskStatus.DONE
        objective.tasks[1].status = CollectiveTaskStatus.RUNNING

        val report = LongHorizonEngine.inspect(objective, availableResources = emptySet())
        assertEquals(listOf("api-key"), report.missingResources)
        assertTrue("t2" in report.blockedTaskIds)
        assertTrue(report.backgroundLimitLabel.contains("NOT guaranteed"))

        val checkpoint = LongHorizonEngine.checkpoint(objective, "halfway", nowMs = 1000)
        // Simulate process death + resume: running task must re-queue.
        assertTrue(LongHorizonEngine.resume(objective, checkpoint, nowMs = 2000).allowed)
        assertEquals(CollectiveTaskStatus.DONE, objective.tasks[0].status)
        assertEquals(CollectiveTaskStatus.QUEUED, objective.tasks[1].status)
        assertEquals(HorizonStatus.ACTIVE, objective.status)
    }

    @Test
    fun milestoneVerifiesOnlyWhenTasksDoneAndPauseCancelWork() {
        val objective = sampleObjective()
        objective.status = HorizonStatus.ACTIVE
        assertFalse(LongHorizonEngine.verifyMilestone(objective, "m1").allowed)
        objective.tasks.forEach { it.status = CollectiveTaskStatus.DONE }
        assertTrue(LongHorizonEngine.verifyMilestone(objective, "m1").allowed)
        assertEquals(HorizonStatus.COMPLETED, objective.status)
        assertFalse(LongHorizonEngine.cancel(objective, nowMs = 1).allowed)

        val second = sampleObjective()
        second.status = HorizonStatus.ACTIVE
        assertTrue(LongHorizonEngine.pause(second, nowMs = 1).allowed)
        assertEquals(HorizonStatus.PAUSED, second.status)
        assertTrue(LongHorizonEngine.alternativePlans(second, "t2").isNotEmpty())
    }

    // ---- Research Lab ----

    @Test
    fun credibilityScoringOrdersSourceKinds() {
        val now = 1_700_000_000_000L
        val peer = ResearchSource("s1", "Paper", "https://example.org/p", SourceKind.PEER_REVIEWED,
            publishedAtMs = now, hasAuthor = true, retrievedAtMs = now)
        val forum = ResearchSource("s2", "Post", null, SourceKind.FORUM)
        assertTrue(CredibilityScorer.score(peer, now) > CredibilityScorer.score(forum, now))
        assertEquals("HIGH", CredibilityScorer.band(CredibilityScorer.score(peer, now)))
        assertEquals("LOW", CredibilityScorer.band(CredibilityScorer.score(forum, now)))
    }

    @Test
    fun researchPipelineGatesAndCitationHonesty() {
        val project = ResearchProject("r1", "Does X work?")
        assertTrue(ResearchLabEngine.advance(project).advanced) // -> PLAN
        assertFalse(ResearchLabEngine.advance(project).advanced) // no plan yet
        project.planSummary = "Search primary sources"
        assertTrue(ResearchLabEngine.advance(project).advanced) // -> SOURCES
        assertFalse(ResearchLabEngine.advance(project).advanced) // no sources

        val unretrieved = ResearchSource("s1", "Blog", "https://example.org/b", SourceKind.BLOG)
        assertNull(ResearchLabEngine.citationFor(unretrieved)) // never fabricated
        val retrieved = unretrieved.copy(retrievedAtMs = 123L)
        assertNotNull(ResearchLabEngine.citationFor(retrieved))

        project.sources.add(retrieved)
        assertTrue(ResearchLabEngine.advance(project).advanced) // -> EVIDENCE
        project.evidence.add(ResearchEvidence("e1", "s1", "excerpt", supportsClaimIds = setOf("c1")))
        assertTrue(ResearchLabEngine.advance(project).advanced) // -> FINDINGS
        project.claims.add(ResearchClaim("c1", "X works", ClaimLabel.VERIFIED, evidenceIds = setOf("e1")))
        project.claims.add(ResearchClaim("c2", "Y maybe", ClaimLabel.HYPOTHESIS))
        assertTrue(ResearchLabEngine.advance(project).advanced) // -> VERIFICATION
        assertTrue(ResearchLabEngine.advance(project).advanced) // -> REPORT
        assertFalse(ResearchLabEngine.advance(project).advanced) // report not generated
        project.reportGenerated = true
        assertTrue(ResearchLabEngine.advance(project).advanced) // -> DONE

        val comparison = ResearchLabEngine.compareEvidence(project, "c2", nowMs = 1000)
        assertEquals(ClaimLabel.MISSING_EVIDENCE, comparison.suggestedLabel)
    }

    @Test
    fun verifiedClaimWithoutEvidenceFailsValidation() {
        val project = ResearchProject("r2", "Q?")
        project.claims.add(ResearchClaim("c1", "Claim", ClaimLabel.VERIFIED))
        assertTrue(ResearchLabEngine.validateClaims(project).isNotEmpty())
    }

    // ---- Controlled Self-Evolution ----

    private fun evolutionItem(disablesSecurity: Boolean = false): EvolutionItem = EvolutionItem(
        id = "ev1",
        finding = AnalysisFinding(AnalysisKind.REPEATED_FAILURE, "Sync failed 5 times", 3),
        proposal = PatchProposal(
            id = "p1", title = "Retry with backoff", rationale = "Transient failures",
            diffText = "- retry()\n+ retryWithBackoff()",
            filesTouched = listOf("Sync.kt"),
            beforeSummary = "Immediate retry", afterSummary = "Exponential backoff",
            disablesSecurityControl = disablesSecurity
        ),
        versionBefore = "9.0",
        versionAfter = "9.1"
    )

    @Test
    fun evolutionApprovalGateBlocksWithoutUserApproval() {
        val item = evolutionItem()
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // ISSUE
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // PROPOSAL
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // REVIEW
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // USER_APPROVAL
        val blocked = SelfEvolutionPipeline.advance(item)
        assertFalse(blocked.allowed)
        assertTrue(blocked.reason.contains("Approval gate"))
        assertTrue(SelfEvolutionPipeline.approveByUser(item).allowed)
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // TEST
        assertFalse(SelfEvolutionPipeline.advance(item).allowed) // tests not passed
        item.testsPassed = true
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // REGRESSION
        assertFalse(SelfEvolutionPipeline.advance(item).allowed) // regression not passed
        item.regressionPassed = true
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // CONTROLLED_RELEASE
        assertTrue(SelfEvolutionPipeline.advance(item).allowed) // RELEASED
        assertFalse(SelfEvolutionPipeline.requestAutoApply(item).allowed)
        assertFalse(SelfEvolutionPipeline.AUTO_APPLY_ALLOWED)
    }

    @Test
    fun securityDisablingProposalIsBlockedAndRollbackWorks() {
        val bad = evolutionItem(disablesSecurity = true)
        repeat(3) { SelfEvolutionPipeline.advance(bad) } // -> REVIEW
        val blocked = SelfEvolutionPipeline.advance(bad)
        assertFalse(blocked.allowed)
        assertTrue(blocked.reason.contains("security", ignoreCase = true))

        val item = evolutionItem()
        val history = VersionHistory()
        history.record("9.0", "stable", atMs = 1)
        history.record("9.1", "backoff fix", atMs = 2)
        assertFalse(SelfEvolutionPipeline.rollback(item, history).allowed) // not released yet
        item.stage = EvolutionStage.RELEASED
        val rolled = SelfEvolutionPipeline.rollback(item, history)
        assertTrue(rolled.allowed)
        assertTrue(rolled.reason.contains("9.0"))
        assertEquals(EvolutionStage.ROLLED_BACK, item.stage)
    }

    // ---- Universal Memory ----

    @Test
    fun memoryRefusesCredentialsAndVersionsUpdates() {
        val store = UniversalMemoryStore()
        val secret = UniversalMemoryEntry(
            "m1", MemoryCategory.PROJECT, "Keys", "api_key = abc123secret",
            sourceAttribution = "user said", createdAtMs = 1, updatedAtMs = 1
        )
        assertFalse(store.add(secret).accepted)

        val ok = UniversalMemoryEntry(
            "m2", MemoryCategory.PERSONAL_PREFERENCE, "Language", "Prefers Hinglish",
            sourceAttribution = "user said", createdAtMs = 1, updatedAtMs = 1,
            confirmedByUser = true
        )
        assertTrue(store.add(ok).accepted)
        assertTrue(store.update("m2", "Prefers Hinglish + voice notes", nowMs = 2).accepted)
        assertEquals(2, store.get("m2")!!.version)
        assertEquals(2, store.versionHistory("m2").size)
        assertFalse(store.update("m2", "password: hunter2", nowMs = 3).accepted)
    }

    @Test
    fun memoryConsolidationMergesDuplicatesWithinCategory() {
        val store = UniversalMemoryStore()
        store.add(UniversalMemoryEntry("a", MemoryCategory.WORKFLOW, "Morning routine", "v1", "user", 1, 1))
        store.add(UniversalMemoryEntry("b", MemoryCategory.WORKFLOW, "morning routine", "v2", "user", 2, 5))
        store.add(UniversalMemoryEntry("c", MemoryCategory.PROJECT, "Morning routine", "other", "user", 3, 3))
        val report = store.consolidate()
        assertEquals(1, report.mergedCount)
        assertNotNull(store.get("b")) // newest kept
        assertNotNull(store.get("c")) // different category untouched
        assertTrue(store.link("b", "c").accepted)
        assertEquals(listOf("c"), store.relationships("b").map { it.id })
    }

    // ---- Decision Support ----

    @Test
    fun decisionGateAndScenarioRanking() {
        val risky = DecisionRecord(
            id = "d1", proposedDecision = "Launch now",
            evidence = listOf("Beta feedback"), risks = listOf("Crash on old phones"),
            confidence = 0.55
        )
        assertFalse(DecisionEngine.canAct(risky).allowed) // needs approval
        risky.approvedByUser = true
        assertTrue(DecisionEngine.canAct(risky).allowed)
        assertTrue(risky.uncertaintyLabel().contains("HIGH UNCERTAINTY"))

        val ranking = DecisionEngine.compareScenarios(
            listOf(
                Scenario("s1", "Safe", expectedOutcome = "Slow growth", upside = 3, riskLevel = 1),
                Scenario("s2", "Bold", expectedOutcome = "Fast or flop", upside = 5, riskLevel = 5)
            )
        )
        assertEquals("s1", ranking.rankedScenarioIds.first())
        assertTrue(ranking.label.contains("not a fact"))

        assertTrue(DecisionEngine.verifyOutcome(risky, "Launched, minor crashes", false).allowed)
        assertTrue(risky.outcomeVerified)
        assertEquals(false, risky.predictionMatched)
    }

    // ---- Model Orchestration ----

    @Test
    fun routingRespectsConfigurationQualityAndSpendingLimits() {
        val cheap = ModelOption("m-cheap", "Cheap", "P1", qualityScore = 0.6,
            latencyMsEstimate = 300, costPer1kTokens = 0.1, configured = true)
        val best = ModelOption("m-best", "Best", "P2", qualityScore = 0.95, configured = true)
        val unconfigured = ModelOption("m-x", "X", "P3", qualityScore = 1.0, configured = false)

        val decision = ModelRouter11.route(ModelTaskKind.CODE, listOf(cheap, best, unconfigured))
        assertEquals("m-best", decision.chosenModelId)
        assertTrue(decision.estimateLabel.contains(ModelRouter11.NOT_CONFIGURED)) // latency/cost unknown

        val none = ModelRouter11.route(ModelTaskKind.CHAT, listOf(unconfigured))
        assertNull(none.chosenModelId)

        val limited = ModelRouter11.route(
            ModelTaskKind.CHAT, listOf(cheap),
            limits = SpendingLimits(dailyLimit = 5.0, spentToday = 5.0)
        )
        assertNull(limited.chosenModelId)
        assertTrue(limited.reason.contains("limit", ignoreCase = true))
    }

    // ---- Knowledge Graph ----

    @Test
    fun graphKeepsInferredSeparateFromConfirmed() {
        val graph = KnowledgeGraph11Store()
        graph.addNode(GraphNode11("n1", "Aura", "project", createdAtMs = 0, keywords = setOf("ai", "android")))
        graph.addNode(GraphNode11("n2", "Rout", "project", createdAtMs = 86_400_000, keywords = setOf("ai")))
        graph.addEdge(GraphEdge11("n1", "n2", RelationType.SAME_PROJECT, RelationOrigin.AI_INFERRED, 1.0))
        // Inferred confidence is capped below 1.0.
        assertTrue(graph.allEdges().single().confidence < 1.0)
        assertTrue(graph.neighbors("n1", onlyConfirmed = true).isEmpty())
        assertTrue(graph.confirmEdge("n1", "n2", RelationType.SAME_PROJECT).allowed)
        assertEquals(1, graph.neighbors("n1", onlyConfirmed = true).size)
        assertEquals(listOf("n1", "n2"), graph.clusterByKeyword()["ai"])
        assertEquals(2, graph.timeline().size)
        assertTrue(KEYWORD_CLUSTER_LABEL.contains("Keyword-based"))
    }
}
