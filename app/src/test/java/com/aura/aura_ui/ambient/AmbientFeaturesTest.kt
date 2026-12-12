package com.aura.aura_ui.ambient

import com.aura.aura_ui.agent.conversation.PersonaMode
import com.aura.aura_ui.data.preferences.VoiceLanguage
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.intelligence.ProactiveFrequency
import com.aura.aura_ui.intelligence.ProactiveSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AmbientFeaturesTest {
    private val hour = 60L * 60 * 1000
    private val day = 24 * hour
    private val now = 1_800_000_000_000L

    // ── Personal AI Identity ──────────────────────────────────────────────

    @Test fun `identity maps from and back to existing voice and proactive settings`() {
        val identity = IdentitySettings.fromExisting(
            profile = VoiceProfile.FEMALE,
            language = VoiceLanguage.HINGLISH_AUTO,
            intensity = 0.8f,
            proactive = ProactiveSettings(
                masterEnabled = true,
                frequency = ProactiveFrequency.LOW,
            ),
        )
        assertEquals(PersonalityStyle.WARM_CARING_FEMALE, identity.style)
        assertEquals(VoiceProfile.FEMALE, identity.voiceProfile())
        assertEquals(PersonaMode.FEMALE, identity.personaMode())
        assertEquals(ProactiveLevel.LOW, identity.proactiveLevel)

        val off = identity.copy(proactiveLevel = ProactiveLevel.OFF)
            .applyToProactive(ProactiveSettings(masterEnabled = true))
        assertFalse(off.masterEnabled)
        val normal = identity.copy(proactiveLevel = ProactiveLevel.NORMAL)
            .applyToProactive(ProactiveSettings())
        assertTrue(normal.masterEnabled)
        assertEquals(ProactiveFrequency.NORMAL, normal.frequency)
    }

    @Test fun `prompt delta states AI identity, non-romantic fence and user choices`() {
        val delta = IdentitySettings(
            formality = Formality.FORMAL,
            verbosity = Verbosity.BRIEF,
            proactiveLevel = ProactiveLevel.OFF,
            styleNote = "use simple\nwords",
        ).promptDelta()
        assertTrue(delta.contains("an AI companion"))
        assertTrue(delta.contains("never romantic"))
        assertTrue(delta.contains("aap"))
        assertTrue(delta.contains("brief"))
        assertTrue(delta.contains("OFF"))
        assertTrue(delta.contains("use simple words"))
    }

    // ── Contextual suggestions ────────────────────────────────────────────

    private fun sampleInputs() = ContextualSuggestions.Inputs(
        tasks = listOf(
            ContextualSuggestions.TaskInput("t1", "Finish report", "Aura", now - 3 * day, false),
            ContextualSuggestions.TaskInput("t2", "Done thing", "", now - 3 * day, true),
        ),
        reminders = listOf(
            ContextualSuggestions.ReminderInput("r1", "Call bank", now + hour, false),
        ),
        workflows = listOf(
            ContextualSuggestions.WorkflowInput(
                "run1", "w1", "Morning post", "FAILED", now - 2 * hour, "step 2 failed",
            ),
        ),
        research = listOf(
            ContextualSuggestions.ResearchInput("q1", "best budget phone", false, now - day),
            ContextualSuggestions.ResearchInput("q2", "answered", true, now - day),
        ),
    )

    @Test fun `all four kinds generate with reasons, completed work excluded`() {
        val result = ContextualSuggestions.generate(sampleInputs(), emptyList(), now)
        assertEquals(4, result.size)
        assertTrue(result.all { it.why.isNotBlank() })
        assertTrue(result.all { it.evidence == EvidenceClass.INFERRED })
        assertEquals(
            AmbientSuggestionKind.UPCOMING_REMINDER, result.first().kind,
        )
        val workflow = result.first { it.kind == AmbientSuggestionKind.FAILED_WORKFLOW }
        assertTrue(workflow.needsConfirmation)
        assertTrue(workflow.why.contains("step 2 failed"))
    }

    @Test fun `no data means no suggestions`() {
        assertTrue(
            ContextualSuggestions.generate(
                ContextualSuggestions.Inputs(), emptyList(), now,
            ).isEmpty(),
        )
    }

    @Test fun `dismiss remind-later and disable-similar suppress as promised`() {
        val first = ContextualSuggestions.generate(sampleInputs(), emptyList(), now)
        val task = first.first { it.kind == AmbientSuggestionKind.UNFINISHED_TASK }
        val dismissed = ContextualSuggestions.feedbackFor(
            task, AmbientFeedbackAction.DISMISSED, now,
        )
        val afterDismiss = ContextualSuggestions.generate(
            sampleInputs(), listOf(dismissed), now + hour,
        )
        assertTrue(afterDismiss.none { it.id == task.id })
        // A week later it may return.
        val later = ContextualSuggestions.generate(
            sampleInputs(), listOf(dismissed), now + 8 * day,
        )
        assertTrue(later.any { it.id == task.id })

        val snoozed = ContextualSuggestions.feedbackFor(
            task, AmbientFeedbackAction.REMIND_LATER, now,
        )
        assertTrue(
            ContextualSuggestions.generate(sampleInputs(), listOf(snoozed), now + hour)
                .none { it.id == task.id },
        )
        assertTrue(
            ContextualSuggestions.generate(sampleInputs(), listOf(snoozed), now + 4 * hour)
                .any { it.id == task.id },
        )

        val disabled = ContextualSuggestions.feedbackFor(
            task, AmbientFeedbackAction.DISABLE_SIMILAR, now,
        )
        val afterDisable = ContextualSuggestions.generate(
            sampleInputs(), listOf(disabled), now + hour,
        )
        assertTrue(afterDisable.none { it.kind == AmbientSuggestionKind.UNFINISHED_TASK })
        assertTrue(afterDisable.isNotEmpty()) // other kinds unaffected
    }

    @Test fun `presence gates proactive suggestions but not the pull list`() {
        val dndPush = ContextualSuggestions.generate(
            sampleInputs(), emptyList(), now,
            presence = PresenceState.DND, proactiveOnly = true,
        )
        assertTrue(dndPush.isEmpty())
        val dndPull = ContextualSuggestions.generate(
            sampleInputs(), emptyList(), now,
            presence = PresenceState.DND, proactiveOnly = false,
        )
        assertTrue(dndPull.isNotEmpty())
        val busyPush = ContextualSuggestions.generate(
            sampleInputs(), emptyList(), now,
            presence = PresenceState.BUSY, proactiveOnly = true,
        )
        assertTrue(busyPush.all { it.kind == AmbientSuggestionKind.UPCOMING_REMINDER })
        assertTrue(busyPush.isNotEmpty())
    }

    // ── Environment scenes ────────────────────────────────────────────────

    private fun movieScene(requireConfirmation: Boolean = true) = SmartScene(
        id = "s1",
        name = "Movie time",
        steps = listOf(
            SceneStep(SceneStepKind.DND_ON.name),
            SceneStep(SceneStepKind.OPEN_APP.name, value = "YouTube"),
            SceneStep(SceneStepKind.SMART_HOME.name, value = "living room lights off"),
        ),
        requireConfirmation = requireConfirmation,
    )

    @Test fun `physical steps wait for confirmation, smart home always NOT CONFIGURED`() {
        val unconfirmed = EnvironmentScenes.plan(movieScene(), userConfirmed = false)
        assertEquals(
            listOf(SceneStepKind.OPEN_APP),
            unconfirmed.executable.map { it.stepKind },
        )
        assertTrue(unconfirmed.awaitingConfirmation)
        assertTrue(
            unconfirmed.blocked.any {
                it.reason == EnvironmentScenes.REASON_NOT_CONFIGURED
            },
        )

        val confirmed = EnvironmentScenes.plan(movieScene(), userConfirmed = true)
        assertEquals(2, confirmed.executable.size)
        // Even confirmed, smart home never executes.
        assertTrue(confirmed.executable.none { it.stepKind == SceneStepKind.SMART_HOME })
        assertEquals(1, confirmed.blocked.size)
    }

    @Test fun `scene without confirmation flag runs physical steps, consequential still asks`() {
        val scene = SmartScene(
            id = "s2",
            name = "Quick",
            steps = listOf(
                SceneStep(SceneStepKind.TORCH_ON.name),
                SceneStep(SceneStepKind.RUN_COMMAND.name, value = "Rahul ko message bhejo"),
            ),
            requireConfirmation = false,
        )
        val plan = EnvironmentScenes.plan(scene, userConfirmed = false)
        assertEquals(
            listOf(SceneStepKind.TORCH_ON),
            plan.executable.map { it.stepKind },
        )
        assertEquals(
            EnvironmentScenes.REASON_CONSEQUENTIAL,
            plan.blocked.single().reason,
        )
    }

    @Test fun `disabled scene runs nothing and validation catches empty scenes`() {
        val disabled = movieScene().copy(enabled = false)
        val plan = EnvironmentScenes.plan(disabled, userConfirmed = true)
        assertTrue(plan.executable.isEmpty())
        assertEquals(3, plan.blocked.size)
        assertTrue(EnvironmentScenes.validate(SmartScene("x", "")).isNotEmpty())
        assertTrue(EnvironmentScenes.validate(movieScene()).isEmpty())
        assertTrue(
            EnvironmentScenes.templates(now).all {
                EnvironmentScenes.validate(it).isEmpty() && !it.hasSmartHomeSteps
            },
        )
    }

    // ── Live information labels ───────────────────────────────────────────

    @Test fun `fresh sourced value is verified, old is stale, sourceless is unverified`() {
        val fresh = LiveInfoLabels.classify(
            LiveInfoKind.WEATHER, "Open-Meteo", now - 10 * 60 * 1000, now,
        )
        assertEquals(LiveInfoStatus.VERIFIED, fresh.status)
        assertTrue(fresh.mayAssertAsCurrent)

        val stale = LiveInfoLabels.classify(
            LiveInfoKind.WEATHER, "Open-Meteo", now - 2 * hour, now,
        )
        assertEquals(LiveInfoStatus.STALE, stale.status)
        assertFalse(stale.mayAssertAsCurrent)
        assertTrue(stale.displayText.contains("may have changed"))

        val anonymous = LiveInfoLabels.classify(
            LiveInfoKind.WEATHER, "", now, now,
        )
        assertEquals(LiveInfoStatus.UNVERIFIED, anonymous.status)

        val unknownTime = LiveInfoLabels.classify(
            LiveInfoKind.NEWS, "Some Wire", 0L, now,
        )
        assertEquals(LiveInfoStatus.UNVERIFIED, unknownTime.status)
        assertEquals(-1L, unknownTime.ageMs)
    }

    @Test fun `missing value renders unavailable, never fabricated`() {
        val text = LiveInfoLabels.describe(null, LiveInfoLabels.unavailable())
        assertTrue(text.contains("Not available"))
        val labelled = LiveInfoLabels.describe(
            "31°C",
            LiveInfoLabels.classify(LiveInfoKind.WEATHER, "Open-Meteo", now, now),
        )
        assertTrue(labelled.contains("31°C"))
        assertTrue(labelled.contains("Verified"))
    }
}
