package com.aura.aura_ui.core6

// ============================================================================
// Command Center state model — one honest snapshot of the whole system.
//
// Every number here is counted from a real store/engine by the Android
// collector (Core6Android.commandCenterSnapshot) and passed in; this file
// only shapes and derives. Unknown facts stay null / empty with a label —
// the UI must show "not available", never a fake number.
// ============================================================================

data class AgentActivity(
    val specialist: SpecialistId,
    val title: String,
    val status: SpecialistStatus,
    /** Last real result line for this specialist; blank if it never ran. */
    val lastResult: String = "",
)

data class ProjectProgress(
    val projectId: String,
    val name: String,
    val totalTasks: Int,
    val completedTasks: Int,
    val lastActivityEpochMs: Long = 0L,
) {
    /** Null when the project has no tasks — show "no tasks", not 0%. */
    val fraction: Float?
        get() = if (totalTasks == 0) null
        else completedTasks.toFloat() / totalTasks
}

data class ProviderState(
    val id: String,
    val displayName: String,
    val capability: String,
    val configured: Boolean,
    val detail: String,
    val isSelected: Boolean = false,
)

data class SystemHealth(
    /** -1 / null when the device did not report it. */
    val batteryPercent: Int?,
    val isCharging: Boolean,
    val batteryHealth: String,
    val networkLabel: String,
    val isOnline: Boolean,
    val storageFreeBytes: Long,
    val storageTotalBytes: Long,
    val permissionsGranted: Int,
    val permissionsTotal: Int,
    val corePermissionsHealthy: Boolean,
    val mcpLabel: String,
    /** False only on a ROM with a broken keystore (stores warn the user). */
    val encryptedStoreHealthy: Boolean,
)

data class MemoryActivity(
    val workspaceNotes: Int,
    val documents: Int,
    val researchItems: Int,
    val quickNotes: Int,
    val recentCommands: Int,
    val projectMemories: Int,
    /** Most recent real memory/workspace activity; 0 = none recorded. */
    val lastActivityEpochMs: Long = 0L,
    val lastActivityLabel: String = "",
)

data class CommandCenterState(
    val agents: List<AgentActivity> = emptyList(),
    val runningTasks: List<TaskRecord> = emptyList(),
    val queuedTasks: List<TaskRecord> = emptyList(),
    /** Human-readable approvals waiting for the user right now. */
    val pendingApprovals: List<String> = emptyList(),
    val projectProgress: List<ProjectProgress> = emptyList(),
    /** Newest first: core6 tasks + workflow runs already merged by caller. */
    val recentExecutions: List<TaskRecord> = emptyList(),
    val recentWorkflowRuns: List<String> = emptyList(),
    val providers: List<ProviderState> = emptyList(),
    val systemHealth: SystemHealth? = null,
    val memoryActivity: MemoryActivity? = null,
    /** Failed / interrupted operations that still need attention. */
    val failedOps: List<TaskRecord> = emptyList(),
    val verificationResults: List<VerificationReport> = emptyList(),
    val currentPlan: ExecutionPlan? = null,
    val generatedAtEpochMs: Long = 0L,
) {
    val activeAgents: List<AgentActivity>
        get() = agents.filter { it.status == SpecialistStatus.Working }

    val configuredProviders: Int get() = providers.count { it.configured }
}

/** Plain inputs for [CommandCenterBuilder]; all counted from real stores. */
data class CommandCenterInputs(
    val workingSpecialists: Set<SpecialistId> = emptySet(),
    val configuredRequirements: Set<ModelRequirement> = emptySet(),
    val lastResultBySpecialist: Map<SpecialistId, String> = emptyMap(),
    val taskHistory: List<TaskRecord> = emptyList(),
    val pendingApprovals: List<String> = emptyList(),
    val projectProgress: List<ProjectProgress> = emptyList(),
    val recentWorkflowRuns: List<String> = emptyList(),
    val providers: List<ProviderState> = emptyList(),
    val systemHealth: SystemHealth? = null,
    val memoryActivity: MemoryActivity? = null,
    val verificationResults: List<VerificationReport> = emptyList(),
    val currentPlan: ExecutionPlan? = null,
    val generatedAtEpochMs: Long = 0L,
)

object CommandCenterBuilder {

    fun build(inputs: CommandCenterInputs): CommandCenterState {
        val agents = SpecialistRegistry.specialists.map { specialist ->
            AgentActivity(
                specialist = specialist.id,
                title = specialist.title,
                status = SpecialistRegistry.statusOf(
                    id = specialist.id,
                    configuredRequirements = inputs.configuredRequirements,
                    working = inputs.workingSpecialists,
                ),
                lastResult = inputs.lastResultBySpecialist[specialist.id].orEmpty(),
            )
        }
        val history = inputs.taskHistory
            .sortedByDescending { it.createdAtEpochMs }
        return CommandCenterState(
            agents = agents,
            runningTasks = history.filter { it.state == TaskState.Running },
            queuedTasks = history.filter { it.state == TaskState.Queued },
            pendingApprovals = inputs.pendingApprovals,
            projectProgress = inputs.projectProgress
                .sortedByDescending { it.lastActivityEpochMs },
            recentExecutions = history.take(10),
            recentWorkflowRuns = inputs.recentWorkflowRuns.take(10),
            providers = inputs.providers,
            systemHealth = inputs.systemHealth,
            memoryActivity = inputs.memoryActivity,
            failedOps = history.filter {
                it.state == TaskState.Failed || it.state == TaskState.Interrupted
            }.take(10),
            verificationResults = inputs.verificationResults
                .sortedByDescending { it.checkedAtEpochMs }
                .take(10),
            currentPlan = inputs.currentPlan,
            generatedAtEpochMs = inputs.generatedAtEpochMs,
        )
    }
}
