package com.aura.aura_ui.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class IntelligenceEngineTest {
    private val utc = ZoneId.of("UTC")
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour

    /** Sat 12 Dec 2026, 15:00 UTC (outside the morning daily window). */
    private val now = ZonedDateTime.of(2026, 12, 12, 15, 0, 0, 0, utc)
        .toInstant().toEpochMilli()

    // ── Suggestion generation ─────────────────────────────────────────────

    @Test fun `no data means no suggestions, never fake predictions`() {
        val result = SuggestionEngine.generate(
            SuggestionEngine.Inputs(),
            ProactiveSettings(),
            emptyList(),
            now,
            utc,
        )
        assertTrue(result.isEmpty())
    }

    @Test fun `overdue reminder and unfinished task become explained suggestions`() {
        val inputs = SuggestionEngine.Inputs(
            commitments = listOf(
                SuggestionEngine.CommitmentInput("c1", "Call the bank", now - hour, false, false),
            ),
            incompleteTasks = listOf(
                SuggestionEngine.IncompleteInput("Book train tickets", "paused before finishing", now - day),
            ),
        )
        val result = SuggestionEngine.generate(inputs, ProactiveSettings(), emptyList(), now, utc)
        assertEquals(2, result.size)
        assertTrue(result.all { it.why.isNotBlank() })
        assertEquals(SuggestionCategory.REMINDER, result.first().category)
        assertTrue(result.any { it.action == SuggestionAction.RUN_COMMAND })
    }

    @Test fun `category toggle hides its suggestions`() {
        val inputs = SuggestionEngine.Inputs(
            commitments = listOf(
                SuggestionEngine.CommitmentInput("c1", "Call the bank", now - hour, false, false),
            ),
        )
        val result = SuggestionEngine.generate(
            inputs,
            ProactiveSettings(remindersEnabled = false),
            emptyList(),
            now,
            utc,
        )
        assertTrue(result.isEmpty())
    }

    @Test fun `never feedback hides the suggestion for good`() {
        val inputs = SuggestionEngine.Inputs(
            incompleteTasks = listOf(
                SuggestionEngine.IncompleteInput("Book train tickets", "cancelled", now - day),
            ),
        )
        val first = SuggestionEngine.generate(inputs, ProactiveSettings(), emptyList(), now, utc)
        assertEquals(1, first.size)
        val feedback = listOf(
            SuggestionFeedback(
                first.first().id,
                SuggestionCategory.TASK.name,
                FeedbackKind.NEVER.name,
                now,
            ),
        )
        val second = SuggestionEngine.generate(inputs, ProactiveSettings(), feedback, now, utc)
        assertTrue(second.isEmpty())
    }

    @Test fun `dismissed type cools down and remind later snoozes`() {
        val factors = SuggestionEngine.categoryFactors(
            listOf(
                SuggestionFeedback("a", "TASK", FeedbackKind.DISMISSED.name, now),
                SuggestionFeedback("b", "TASK", FeedbackKind.DISMISSED.name, now),
                SuggestionFeedback("c", "REMINDER", FeedbackKind.ACCEPTED.name, now),
            ),
        )
        assertTrue((factors[SuggestionCategory.TASK] ?: 1.0) < 0.6)
        assertTrue((factors[SuggestionCategory.REMINDER] ?: 1.0) > 1.0)

        val inputs = SuggestionEngine.Inputs(
            commitments = listOf(
                SuggestionEngine.CommitmentInput("c1", "Call the bank", now - hour, false, false),
            ),
        )
        val snoozed = listOf(
            SuggestionFeedback(
                "reminder:c1", "REMINDER", FeedbackKind.REMIND_LATER.name, now,
                snoozeUntilEpochMs = now + 3 * hour,
            ),
        )
        assertTrue(
            SuggestionEngine.generate(inputs, ProactiveSettings(), snoozed, now, utc).isEmpty(),
        )
        // After the snooze expires it may return.
        assertEquals(
            1,
            SuggestionEngine.generate(inputs, ProactiveSettings(), snoozed, now + 4 * hour, utc).size,
        )
    }

    // ── Quiet hours / proactive policy ────────────────────────────────────

    @Test fun `quiet hours wrap midnight`() {
        // 22:00 → 07:00
        assertTrue(ProactivePolicy.inQuietHours(23 * 60, 22 * 60, 7 * 60))
        assertTrue(ProactivePolicy.inQuietHours(3 * 60, 22 * 60, 7 * 60))
        assertTrue(ProactivePolicy.inQuietHours(22 * 60, 22 * 60, 7 * 60))
        assertFalse(ProactivePolicy.inQuietHours(7 * 60, 22 * 60, 7 * 60))
        assertFalse(ProactivePolicy.inQuietHours(12 * 60, 22 * 60, 7 * 60))
        // Non-wrapping window and zero-length window.
        assertTrue(ProactivePolicy.inQuietHours(13 * 60, 13 * 60, 14 * 60))
        assertFalse(ProactivePolicy.inQuietHours(13 * 60, 13 * 60, 13 * 60))
    }

    @Test fun `proactive notification needs master on, outside quiet, inside budget`() {
        val off = ProactiveSettings(masterEnabled = false)
        assertFalse(ProactivePolicy.canNotify(off, now, 0, 0L, utc))

        val on = ProactiveSettings(masterEnabled = true)
        assertTrue(ProactivePolicy.canNotify(on, now, 0, 0L, utc))
        // LOW frequency: one a day.
        assertFalse(ProactivePolicy.canNotify(on, now, 1, 0L, utc))
        // Minimum gap after the last notification.
        assertFalse(ProactivePolicy.canNotify(on, now, 0, now - hour, utc))
        // 23:00 UTC is inside default quiet hours.
        val lateNight = ZonedDateTime.of(2026, 12, 12, 23, 0, 0, 0, utc)
            .toInstant().toEpochMilli()
        assertFalse(ProactivePolicy.canNotify(on, lateNight, 0, 0L, utc))
    }

    // ── Routine parsing ───────────────────────────────────────────────────

    @Test fun `hindi morning routine parses time and steps`() {
        val parsed = RoutineParser.parse("Subah 7 baje weather batao aur playlist chalao")
        assertNotNull(parsed)
        parsed!!
        assertEquals(7, parsed.hour)
        assertEquals(0, parsed.minute)
        assertEquals(2, parsed.steps.size)
        assertEquals(RoutineStepKind.WEATHER, parsed.steps[0].stepKind)
        assertEquals(RoutineStepKind.MUSIC, parsed.steps[1].stepKind)
        assertTrue(parsed.steps.none { it.consequential })
    }

    @Test fun `evening time and consequential step are flagged`() {
        val parsed = RoutineParser.parse("Raat 10:30 baje Rahul ko message bhejo aur screen lock karo")
        assertNotNull(parsed)
        parsed!!
        assertEquals(22, parsed.hour)
        assertEquals(30, parsed.minute)
        assertTrue(parsed.steps.first().consequential)
    }

    @Test fun `routine without time is manual only and blank is null`() {
        val parsed = RoutineParser.parse("Playlist chalao")
        assertNotNull(parsed)
        assertEquals(-1, parsed!!.hour)
        assertNull(RoutineParser.parse("   "))
    }

    @Test fun `templates cover morning study work night`() {
        val names = RoutineParser.templates().map { it.name }
        assertEquals(listOf("Morning", "Study", "Work", "Night"), names)
        assertTrue(RoutineParser.templates().all { it.steps.isNotEmpty() && it.scheduled })
    }

    // ── Personal context ──────────────────────────────────────────────────

    @Test fun `context retrieval returns only relevant items, ranked`() {
        val items = listOf(
            ContextItem("1", "project", "Aura app", "Voice assistant build", now - day, 1.4),
            ContextItem("2", "note", "Groceries", "Milk and eggs", now, 0.9),
            ContextItem("3", "memory", "Aura voice", "Aura voice should stay calm", now - 2 * day),
        )
        val result = PersonalContextEngine.retrieve("aura voice", items, now)
        assertEquals(2, result.size)
        assertTrue(result.none { it.item.id == "2" })
        assertTrue(PersonalContextEngine.retrieve("quantum physics", items, now).isEmpty())
    }

    @Test fun `continue project clarifies when several match`() {
        val projects = listOf(
            ProjectMemory("p1", "Aura app", "v8 build", now - day, now - 10 * day),
            ProjectMemory("p2", "Rout AI", "image models", now - 2 * day, now - 20 * day),
        )
        val generic = PersonalContextEngine.resolveProject("continue my project", projects, now)
        assertTrue(generic is PersonalContextEngine.ProjectResolution.Clarify)
        val named = PersonalContextEngine.resolveProject("Rout project continue karo", projects, now)
        assertTrue(named is PersonalContextEngine.ProjectResolution.Single)
        assertEquals(
            "Rout AI",
            (named as PersonalContextEngine.ProjectResolution.Single).project.name,
        )
        assertTrue(PersonalContextEngine.isContinueProjectRequest("project continue karo"))
        assertFalse(PersonalContextEngine.isContinueProjectRequest("youtube kholo"))
    }

    // ── Follow-up resolution ──────────────────────────────────────────────

    @Test fun `follow ups resolve against session context`() {
        val state = SessionState(
            lastApp = "youtube",
            lastSearchQuery = "AI editing",
            lastCommand = "youtube kholo",
            updatedAtEpochMs = now,
        )
        val ordinal = FollowUpResolver.resolve("first wala kholo", state, now)
        assertTrue(ordinal is FollowUpResolution.RewriteGoal)
        assertTrue((ordinal as FollowUpResolution.RewriteGoal).goal.contains("AI editing"))

        val search = FollowUpResolver.resolve("usme lofi music search karo", state, now)
        assertTrue(search is FollowUpResolution.RewriteCommand)
        assertEquals(
            "youtube mein lofi music search karo",
            (search as FollowUpResolution.RewriteCommand).command,
        )

        assertEquals(
            FollowUpResolution.SummarizeScreen,
            FollowUpResolver.resolve("iska summary batao", state, now),
        )
        val repeat = FollowUpResolver.resolve("phir se karo", state, now)
        assertEquals(
            "youtube kholo",
            (repeat as FollowUpResolution.RewriteCommand).command,
        )
        assertEquals(
            FollowUpResolution.None,
            FollowUpResolver.resolve("instagram kholo", state, now),
        )
    }

    @Test fun `stale or missing context clarifies instead of guessing`() {
        val stale = SessionState(lastApp = "youtube", updatedAtEpochMs = now - 2 * hour)
        assertTrue(
            FollowUpResolver.resolve("first wala kholo", stale, now)
                is FollowUpResolution.Clarify,
        )
        assertTrue(
            FollowUpResolver.resolve("phir se karo", SessionState(), now)
                is FollowUpResolution.Clarify,
        )
    }

    // ── Predictive workflow ───────────────────────────────────────────────

    @Test fun `approval is default, low risk auto needs explicit opt in`() {
        val suggestion = PredictiveSuggestion(
            id = "x",
            category = SuggestionCategory.REMINDER,
            title = "Coming up: Call",
            why = "Due soon.",
            action = SuggestionAction.ACKNOWLEDGE,
            actionLabel = "Got it",
        )
        assertTrue(PredictiveWorkflow.planFor(suggestion, ProactiveSettings()).requiresApproval)
        val optedIn = ProactiveSettings(masterEnabled = true, lowRiskAutoEnabled = true)
        assertTrue(PredictiveWorkflow.planFor(suggestion, optedIn).autoAllowed)
        val consequential = suggestion.copy(
            action = SuggestionAction.RUN_COMMAND,
            risk = SuggestionRisk.NEEDS_CONFIRMATION,
        )
        assertTrue(PredictiveWorkflow.planFor(consequential, optedIn).requiresApproval)
        assertFalse(PredictiveWorkflow.verified("Permission required — accessibility off hai"))
        assertTrue(PredictiveWorkflow.verified("YouTube khol diya."))
    }

    // ── Adaptive memory metadata ──────────────────────────────────────────

    @Test fun `relevance decays and pinned stays`() {
        val fresh = AdaptiveMemory.relevance(now, now, 1, pinned = false, nowEpochMs = now)
        val old = AdaptiveMemory.relevance(
            now - 90 * day, 0L, 1, pinned = false, nowEpochMs = now,
        )
        assertTrue(fresh > old)
        assertEquals(
            1.0,
            AdaptiveMemory.relevance(now - 365 * day, 0L, 1, pinned = true, nowEpochMs = now),
            0.001,
        )
        assertTrue(AdaptiveMemory.isExpired(now - 1, now))
        assertFalse(AdaptiveMemory.isExpired(0L, now))
    }


    @Test fun `verified rejects refusals and waiting-on-user replies`() {
        // Real executor phrasings that are NOT completed work.
        assertFalse(PredictiveWorkflow.verified(
            "Ye main nahi kar sakti — camera capture mana hai."))
        assertFalse(PredictiveWorkflow.verified(
            "WhatsApp is phone mein installed nahi hai."))
        assertFalse(PredictiveWorkflow.verified(
            "Message bhej doon? Confirm karo — bhejne ke baad wapas nahi hoga."))
        assertFalse(PredictiveWorkflow.verified(
            "Ye abhi NOT CONFIGURED hai — setup ke bina ye chalega nahi."))
        assertFalse(PredictiveWorkflow.verified(
            "Call lagane ke liye call button tumhe dabana hoga."))
        assertFalse(PredictiveWorkflow.verified(
            "YouTube khol nahi payi — app launch nahi hua."))
        assertFalse(PredictiveWorkflow.verified(null))
        assertFalse(PredictiveWorkflow.verified(""))
        // Genuine completions still verify.
        assertTrue(PredictiveWorkflow.verified("YouTube khol diya."))
        assertTrue(PredictiveWorkflow.verified("Torch on kar diya."))
    }
}
