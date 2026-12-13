package com.aura.aura_ui.ambient

import android.content.Context
import com.aura.aura_ui.agent.memory.memoryService
import com.aura.aura_ui.ecosystem.EcosystemStore
import com.aura.aura_ui.intelligence.IntelligenceCoordinator
import com.aura.aura_ui.intelligence.IntelligenceStore
import java.time.ZoneId

/**
 * Facade the rest of AURA calls into. One entry point per ambient feature,
 * each delegating to the pure engines and existing stores — wiring a
 * screen or voice lane to ambient is a call here, not new logic there.
 *
 * Suggested wiring (coordinator's call, nothing here auto-runs):
 *  - voice/chat: [contextBlockFor] before answering a context-y question,
 *    [resolveContinueProject] for "project continue karo" (clarify list =
 *    ask, none = say so honestly);
 *  - dashboard: [suggestions] (pull), [presenceNow], [identity];
 *  - proactive worker: [suggestions] with proactiveOnly = true, which
 *    presence-gates itself;
 *  - scenes screen: [AmbientStore.scenes] + [runScene] after confirmation.
 */
object AmbientCoordinator {

    /** Relevance-scored ambient context for [query], best first. */
    fun contextFor(
        context: Context,
        query: String,
        nowEpochMs: Long = System.currentTimeMillis(),
        limit: Int = 6,
        includePredictions: Boolean = false,
    ): List<UniversalContextEngine.ScoredItem> {
        val app = context.applicationContext
        val predictions = if (includePredictions) {
            IntelligenceCoordinator.suggestions(app, nowEpochMs)
        } else {
            emptyList()
        }
        return UniversalContextEngine.retrieve(
            query = query,
            items = AmbientContextSources.gather(app, nowEpochMs, predictions),
            nowEpochMs = nowEpochMs,
            limit = limit,
        )
    }

    /** Labelled context block ready to append to a prompt. */
    fun contextBlockFor(
        context: Context,
        query: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): String = UniversalContextEngine.renderContextBlock(
        contextFor(context, query, nowEpochMs),
    )

    /** "Continue the same project" — single / clarify / honest none. */
    fun resolveContinueProject(
        context: Context,
        query: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): UniversalContextEngine.ProjectResolution =
        UniversalContextEngine.resolveContinueProject(
            query = query,
            projects = AmbientContextSources.projects(context.applicationContext),
            nowEpochMs = nowEpochMs,
        )

    /** Effective presence right now (user-selected; never inferred). */
    fun presenceNow(
        context: Context,
        nowEpochMs: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): PresenceResolution {
        val app = context.applicationContext
        AmbientStore.hydrate(app)
        return SmartPresence.resolve(AmbientStore.presence.value, nowEpochMs, zone)
    }

    /** The unified Personal AI Identity settings. */
    fun identity(context: Context): IdentitySettings =
        PersonalAiIdentityStore.load(context.applicationContext)

    /**
     * Ambient contextual suggestions from ecosystem tasks/workflows/research
     * plus upcoming reminders, feedback-filtered and (for push surfaces)
     * presence-gated.
     */
    fun suggestions(
        context: Context,
        nowEpochMs: Long = System.currentTimeMillis(),
        proactiveOnly: Boolean = false,
    ): List<AmbientSuggestion> {
        val app = context.applicationContext
        EcosystemStore.hydrate(app)
        IntelligenceStore.hydrate(app)
        AmbientStore.hydrate(app)
        val projectNames = EcosystemStore.projects.value.associate { it.id to it.name }
        val reminders = if (IntelligenceStore.settings.value.memoryPermission) {
            memoryService(app).allCommitments().map {
                ContextualSuggestions.ReminderInput(it.id, it.text, it.dueAtEpochMs, it.done)
            }
        } else {
            emptyList()
        }
        return ContextualSuggestions.generate(
            inputs = ContextualSuggestions.Inputs(
                tasks = EcosystemStore.tasks.value.map { task ->
                    ContextualSuggestions.TaskInput(
                        id = task.id,
                        title = task.title,
                        projectName = projectNames[task.projectId] ?: "",
                        createdAtEpochMs = task.createdAtEpochMs,
                        completed = task.isCompleted,
                    )
                },
                reminders = reminders,
                workflows = EcosystemStore.runs.value.map { run ->
                    ContextualSuggestions.WorkflowInput(
                        runId = run.id,
                        workflowId = run.workflowId,
                        workflowName = run.workflowName,
                        status = run.status,
                        finishedAtEpochMs = run.finishedAtEpochMs,
                        lastLogLine = run.log.lastOrNull() ?: "",
                    )
                },
                research = EcosystemStore.research.value.map { research ->
                    ContextualSuggestions.ResearchInput(
                        id = research.id,
                        query = research.query,
                        hasAnswer = research.answer.isNotBlank(),
                        createdAtEpochMs = research.createdAtEpochMs,
                    )
                },
            ),
            feedback = AmbientStore.feedback.value,
            nowEpochMs = nowEpochMs,
            presence = presenceNow(app, nowEpochMs).state,
            proactiveOnly = proactiveOnly,
        )
    }

    /** Persist one Accept / Dismiss / Remind Later / Disable Similar tap. */
    fun applySuggestionFeedback(
        context: Context,
        suggestion: AmbientSuggestion,
        action: AmbientFeedbackAction,
        nowEpochMs: Long = System.currentTimeMillis(),
    ) {
        AmbientStore.recordFeedback(
            context.applicationContext,
            ContextualSuggestions.feedbackFor(suggestion, action, nowEpochMs),
        )
    }

    /**
     * Run a scene. [userConfirmed] unlocks physical/consequential steps;
     * smart-home steps stay blocked NOT CONFIGURED either way.
     */
    suspend fun runScene(
        context: Context,
        scene: SmartScene,
        userConfirmed: Boolean,
        onRunWithAgent: ((String) -> Unit)? = null,
    ): SceneRunner.SceneRunReport =
        SceneRunner.run(context.applicationContext, scene, userConfirmed, onRunWithAgent)
}
