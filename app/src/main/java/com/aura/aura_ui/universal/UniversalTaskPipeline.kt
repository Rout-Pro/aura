package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Universal Task Execution pipeline.
 *
 * For big requests like "Create a complete Android application from my
 * idea": requirements -> missing-info questions -> spec -> architecture ->
 * generate files -> integrate where supported -> build/test ONLY on real
 * success -> error analysis -> fix proposals -> verification -> deliverable.
 *
 * Honesty rules:
 *  - The phone cannot compile Android apps. BUILD/TEST stages are labelled
 *    [StageAvailability.NEEDS_COMPUTER] ("build needs computer/GitHub")
 *    and can never be marked succeeded from the phone alone.
 *  - A stage counts complete only when succeeded AND verified.
 *  - Checkpoints allow pause / resume / cancel / retry / recovery; the
 *    full history is kept, nothing is silently dropped.
 */

enum class TaskStage {
    REQUIREMENTS,
    MISSING_INFO_QUESTIONS,
    SPECIFICATION,
    ARCHITECTURE,
    GENERATE_FILES,
    INTEGRATE,
    BUILD,
    TEST,
    ERROR_ANALYSIS,
    FIX_PROPOSALS,
    VERIFICATION,
    DELIVERABLE,
}

/** Where a stage can really run. */
enum class StageAvailability {
    /** Runs on the phone. */
    ON_DEVICE,

    /** Needs an AI provider key the user supplies. */
    NEEDS_USER_KEY,

    /** Cannot run on the phone — needs a computer / GitHub Actions. */
    NEEDS_COMPUTER,

    /** No real backend yet. */
    NOT_CONFIGURED,
}

enum class StageStatus {
    PENDING, RUNNING, WAITING_USER, PAUSED,
    SUCCEEDED, FAILED, SKIPPED, CANCELLED, BLOCKED_NOT_CONFIGURED,
}

data class PipelineStageState(
    val stage: TaskStage,
    val availability: StageAvailability,
    val status: StageStatus = StageStatus.PENDING,
    val detail: String = "",
    val verified: Boolean = false,
    val attempts: Int = 0,
    val checkpointLabel: String = "",
) {
    val countsAsComplete: Boolean
        get() = status == StageStatus.SUCCEEDED && verified

    /** Honest label shown to the user for this stage. */
    fun honestLabel(): String = when {
        status == StageStatus.BLOCKED_NOT_CONFIGURED ->
            "${stage.name}: NOT CONFIGURED on phone — build needs computer/GitHub"
        availability == StageAvailability.NEEDS_COMPUTER &&
            status != StageStatus.SUCCEEDED ->
            "${stage.name}: needs computer/GitHub (phone cannot compile)"
        availability == StageAvailability.NOT_CONFIGURED ->
            "${stage.name}: NOT CONFIGURED"
        availability == StageAvailability.NEEDS_USER_KEY &&
            status == StageStatus.PENDING ->
            "${stage.name}: needs your API key"
        else -> "${stage.name}: ${status.name}"
    }
}

enum class PipelineStatus {
    DRAFT, RUNNING, WAITING_USER, PAUSED, FAILED,
    CANCELLED, COMPLETED, COMPLETED_WITH_BLOCKERS,
}

data class PipelineEvent(
    val stage: TaskStage?,
    val action: String,
    val detail: String = "",
    val atEpochMs: Long = 0L,
)

/**
 * Immutable pipeline state + pure transitions. Every transition returns a
 * new state (or null when the transition is illegal) and appends history,
 * so pause/resume/cancel/retry/recovery are all auditable.
 */
data class UniversalTaskPipeline(
    val id: String,
    val request: String,
    val stages: List<PipelineStageState>,
    val status: PipelineStatus = PipelineStatus.DRAFT,
    val history: List<PipelineEvent> = emptyList(),
    /** Questions waiting for the user (MISSING_INFO_QUESTIONS stage). */
    val openQuestions: List<String> = emptyList(),
    val deliverableSummary: String = "",
) {
    fun stageState(stage: TaskStage): PipelineStageState? =
        stages.firstOrNull { it.stage == stage }

    /** First stage not yet complete/skipped — where work resumes. */
    fun currentStage(): TaskStage? = stages.firstOrNull {
        !it.countsAsComplete && it.status != StageStatus.SKIPPED
    }?.stage

    val progressFraction: Double
        get() = if (stages.isEmpty()) 0.0
        else stages.count { it.countsAsComplete || it.status == StageStatus.SKIPPED }
            .toDouble() / stages.size

    private fun withStage(
        stage: TaskStage,
        transform: (PipelineStageState) -> PipelineStageState,
        event: PipelineEvent,
        newStatus: PipelineStatus = status,
    ): UniversalTaskPipeline = copy(
        stages = stages.map { if (it.stage == stage) transform(it) else it },
        status = newStatus,
        history = history + event,
    )

    private fun isTerminal(): Boolean = status in setOf(
        PipelineStatus.CANCELLED, PipelineStatus.COMPLETED,
        PipelineStatus.COMPLETED_WITH_BLOCKERS,
    )

    /** DRAFT/PAUSED/FAILED -> RUNNING. Recovery entry point. */
    fun startOrResume(atEpochMs: Long = 0L): UniversalTaskPipeline? {
        if (isTerminal() || status == PipelineStatus.RUNNING) return null
        return copy(
            status = PipelineStatus.RUNNING,
            history = history + PipelineEvent(
                currentStage(), "RESUME",
                "resuming at ${currentStage()?.name ?: "end"}", atEpochMs,
            ),
        )
    }

    fun pause(atEpochMs: Long = 0L): UniversalTaskPipeline? {
        if (status != PipelineStatus.RUNNING &&
            status != PipelineStatus.WAITING_USER
        ) return null
        return copy(
            status = PipelineStatus.PAUSED,
            stages = stages.map {
                if (it.status == StageStatus.RUNNING) {
                    it.copy(status = StageStatus.PAUSED,
                        checkpointLabel = "paused at ${it.stage.name}")
                } else it
            },
            history = history + PipelineEvent(currentStage(), "PAUSE", "", atEpochMs),
        )
    }

    fun cancel(atEpochMs: Long = 0L): UniversalTaskPipeline? {
        if (isTerminal()) return null
        return copy(
            status = PipelineStatus.CANCELLED,
            stages = stages.map {
                if (it.countsAsComplete || it.status == StageStatus.SKIPPED) it
                else it.copy(status = StageStatus.CANCELLED)
            },
            history = history + PipelineEvent(null, "CANCEL", "", atEpochMs),
        )
    }

    /** Mark a stage running. Earlier incomplete stages block later ones. */
    fun beginStage(stage: TaskStage, atEpochMs: Long = 0L): UniversalTaskPipeline? {
        if (status != PipelineStatus.RUNNING) return null
        if (currentStage() != stage) return null
        val state = stageState(stage) ?: return null
        if (state.availability == StageAvailability.NEEDS_COMPUTER ||
            state.availability == StageAvailability.NOT_CONFIGURED
        ) {
            // Honest block: never pretend the phone compiled/tested it.
            return withStage(
                stage,
                { it.copy(status = StageStatus.BLOCKED_NOT_CONFIGURED,
                    detail = "build needs computer/GitHub — not run on phone") },
                PipelineEvent(stage, "BLOCKED_NOT_CONFIGURED",
                    "needs computer/GitHub", atEpochMs),
            )
        }
        return withStage(
            stage,
            { it.copy(status = StageStatus.RUNNING, attempts = it.attempts + 1) },
            PipelineEvent(stage, "BEGIN", "", atEpochMs),
        )
    }

    /**
     * Complete a stage. [verified] must come from a real check; an
     * unverified success is recorded as such and does NOT advance the
     * pipeline past verification requirements.
     */
    fun completeStage(
        stage: TaskStage,
        verified: Boolean,
        detail: String = "",
        atEpochMs: Long = 0L,
    ): UniversalTaskPipeline? {
        val state = stageState(stage) ?: return null
        if (state.status != StageStatus.RUNNING) return null
        val updated = withStage(
            stage,
            { it.copy(status = StageStatus.SUCCEEDED, verified = verified,
                detail = detail, checkpointLabel = "${stage.name} done") },
            PipelineEvent(stage, if (verified) "SUCCEEDED_VERIFIED" else "SUCCEEDED_UNVERIFIED",
                detail, atEpochMs),
        )
        return updated.maybeFinish(atEpochMs)
    }

    fun failStage(
        stage: TaskStage,
        error: String,
        atEpochMs: Long = 0L,
    ): UniversalTaskPipeline? {
        val state = stageState(stage) ?: return null
        if (state.status != StageStatus.RUNNING) return null
        return withStage(
            stage,
            { it.copy(status = StageStatus.FAILED, detail = error, verified = false) },
            PipelineEvent(stage, "FAILED", error, atEpochMs),
            newStatus = PipelineStatus.FAILED,
        )
    }

    /** FAILED stage -> PENDING for another attempt (retry / recovery). */
    fun retryStage(stage: TaskStage, atEpochMs: Long = 0L): UniversalTaskPipeline? {
        val state = stageState(stage) ?: return null
        if (state.status != StageStatus.FAILED &&
            state.status != StageStatus.BLOCKED_NOT_CONFIGURED
        ) return null
        return withStage(
            stage,
            { it.copy(status = StageStatus.PENDING, detail = "", verified = false) },
            PipelineEvent(stage, "RETRY", "attempt ${state.attempts + 1}", atEpochMs),
            newStatus = PipelineStatus.PAUSED,
        )
    }

    /** User explicitly skips a stage (recorded, never silent). */
    fun skipStage(
        stage: TaskStage,
        reason: String,
        atEpochMs: Long = 0L,
    ): UniversalTaskPipeline? {
        if (isTerminal()) return null
        val state = stageState(stage) ?: return null
        if (state.countsAsComplete) return null
        val updated = withStage(
            stage,
            { it.copy(status = StageStatus.SKIPPED, detail = reason) },
            PipelineEvent(stage, "SKIPPED_BY_USER", reason, atEpochMs),
        )
        return updated.maybeFinish(atEpochMs)
    }

    /** Record missing-info questions and wait for the user. */
    fun askQuestions(
        questions: List<String>,
        atEpochMs: Long = 0L,
    ): UniversalTaskPipeline? {
        if (status != PipelineStatus.RUNNING) return null
        return copy(
            status = PipelineStatus.WAITING_USER,
            openQuestions = questions,
            history = history + PipelineEvent(
                TaskStage.MISSING_INFO_QUESTIONS, "QUESTIONS_ASKED",
                questions.joinToString(" | "), atEpochMs,
            ),
        )
    }

    fun answerQuestions(atEpochMs: Long = 0L): UniversalTaskPipeline? {
        if (status != PipelineStatus.WAITING_USER) return null
        return copy(
            status = PipelineStatus.RUNNING,
            openQuestions = emptyList(),
            history = history + PipelineEvent(
                TaskStage.MISSING_INFO_QUESTIONS, "QUESTIONS_ANSWERED", "", atEpochMs,
            ),
        )
    }

    private fun maybeFinish(atEpochMs: Long): UniversalTaskPipeline {
        val allDone = stages.all {
            it.countsAsComplete || it.status == StageStatus.SKIPPED
        }
        if (allDone) {
            return copy(
                status = PipelineStatus.COMPLETED,
                history = history + PipelineEvent(null, "COMPLETED", "", atEpochMs),
            )
        }
        val onlyBlockedLeft = stages.all {
            it.countsAsComplete || it.status == StageStatus.SKIPPED ||
                it.status == StageStatus.BLOCKED_NOT_CONFIGURED
        } && stages.any { it.status == StageStatus.BLOCKED_NOT_CONFIGURED }
        if (onlyBlockedLeft) {
            return copy(
                status = PipelineStatus.COMPLETED_WITH_BLOCKERS,
                history = history + PipelineEvent(
                    null, "COMPLETED_WITH_BLOCKERS",
                    "remaining stages need computer/GitHub", atEpochMs,
                ),
            )
        }
        return this
    }

    /** Honest multi-line status for UI/voice. */
    fun statusReport(): String = buildString {
        appendLine("Pipeline: $request")
        appendLine("Status: ${status.name} (${(progressFraction * 100).toInt()}%)")
        stages.forEach { appendLine("- " + it.honestLabel()) }
        if (openQuestions.isNotEmpty()) {
            appendLine("Waiting for your answers:")
            openQuestions.forEach { appendLine("? $it") }
        }
    }.trimEnd()

    companion object {
        /**
         * Default stage plan for a big build-style request. BUILD and TEST
         * are NEEDS_COMPUTER by default — the phone does not compile.
         * INTEGRATE is on-device only where a supported integration
         * exists; callers may pass NOT_CONFIGURED when it does not.
         */
        fun forBigRequest(
            id: String,
            request: String,
            integrateAvailability: StageAvailability = StageAvailability.ON_DEVICE,
            generateAvailability: StageAvailability = StageAvailability.NEEDS_USER_KEY,
        ): UniversalTaskPipeline {
            fun stage(s: TaskStage, a: StageAvailability) = PipelineStageState(s, a)
            return UniversalTaskPipeline(
                id = id,
                request = request,
                stages = listOf(
                    stage(TaskStage.REQUIREMENTS, StageAvailability.ON_DEVICE),
                    stage(TaskStage.MISSING_INFO_QUESTIONS, StageAvailability.ON_DEVICE),
                    stage(TaskStage.SPECIFICATION, StageAvailability.ON_DEVICE),
                    stage(TaskStage.ARCHITECTURE, StageAvailability.ON_DEVICE),
                    stage(TaskStage.GENERATE_FILES, generateAvailability),
                    stage(TaskStage.INTEGRATE, integrateAvailability),
                    stage(TaskStage.BUILD, StageAvailability.NEEDS_COMPUTER),
                    stage(TaskStage.TEST, StageAvailability.NEEDS_COMPUTER),
                    stage(TaskStage.ERROR_ANALYSIS, StageAvailability.ON_DEVICE),
                    stage(TaskStage.FIX_PROPOSALS, StageAvailability.ON_DEVICE),
                    stage(TaskStage.VERIFICATION, StageAvailability.ON_DEVICE),
                    stage(TaskStage.DELIVERABLE, StageAvailability.ON_DEVICE),
                ),
            )
        }
    }
}
