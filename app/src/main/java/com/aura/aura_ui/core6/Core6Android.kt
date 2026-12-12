package com.aura.aura_ui.core6

import android.content.Context
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.data.preferences.RecentCommandsStore
import com.aura.aura_ui.ecosystem.AgentNetwork
import com.aura.aura_ui.ecosystem.DeviceIntelligence
import com.aura.aura_ui.ecosystem.EcosystemAi
import com.aura.aura_ui.ecosystem.EcosystemLogic
import com.aura.aura_ui.ecosystem.EcosystemStore
import com.aura.aura_ui.ecosystem.WorkflowRunStatus
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.mcp.McpHealthRegistry
import com.aura.mcp.McpServerHealth
import java.io.File

// ============================================================================
// Android glue for core6 — the ONLY file that knows about Context and the
// existing engines. It delegates; it does not duplicate:
//   specialist step  → ecosystem/AgentNetwork.run (existing 10 roles)
//   provider facts   → ecosystem/EcosystemAi (existing brain routing)
//   workspace data   → ecosystem/EcosystemStore
//   phone actions    → AgentNetwork AUTOMATION → NaturalCommandExecutor
//                      (its own confirmation rules still apply)
//   device health    → ecosystem/DeviceIntelligence + McpHealthRegistry
//
// Wiring for the coordinator: create ONE Core6Facade (e.g. in the
// Application or a ViewModel), call hydrate() once, then plan()/execute()/
// commandCenter() from UI. The ApprovalGate must show a real dialog and
// return false on dismissal — see CentralIntelligenceCore.
// ============================================================================

object Core6Android {

    /** Specialist → existing AgentNetwork role that executes it. */
    fun ecosystemRole(specialist: SpecialistId): AgentNetwork.RoleId? {
        val name = SpecialistRegistry.specialist(specialist).ecosystemRoleName
            ?: return null
        return runCatching { AgentNetwork.RoleId.valueOf(name) }.getOrNull()
    }

    /** Specialist → role, reverse of [ecosystemRole] (for live status). */
    fun specialistForRole(role: AgentNetwork.RoleId): SpecialistId? =
        SpecialistRegistry.specialists
            .firstOrNull { it.ecosystemRoleName == role.name }?.id

    /** Real provider availability + labels, from EcosystemAi. */
    fun providerAvailability(context: Context): ProviderAvailability {
        val app = context.applicationContext
        val brains = EcosystemAi.textBrains(app)
        val statuses = EcosystemAi.providerStatuses(app)
        val configured = mutableSetOf<ModelRequirement>()
        val labels = mutableMapOf<ModelRequirement, String>()

        if (brains.isNotEmpty()) {
            configured += ModelRequirement.AiText
            val first = brains.first()
            labels[ModelRequirement.AiText] =
                "${first.endpoint.displayName} · ${first.modelId}"
        }
        if (statuses.any { it.id == "tavily" && it.configured }) {
            configured += ModelRequirement.WebSearch
            labels[ModelRequirement.WebSearch] = "Tavily web search"
        }
        // Pollinations image endpoint needs no key (see EcosystemAi).
        configured += ModelRequirement.ImageGeneration
        labels[ModelRequirement.ImageGeneration] = "Pollinations (free)"
        configured += ModelRequirement.OnDevice
        labels[ModelRequirement.OnDevice] = "On-device"

        return ProviderAvailability(configured = configured, labels = labels)
    }

    /**
     * StepRunner delegating to the existing specialists. Context outputs
     * from dependency steps are appended as clearly-labelled prior results
     * (truncated) — a specialist never sees data outside its dependencies.
     */
    fun stepRunner(context: Context): StepRunner {
        val app = context.applicationContext
        return StepRunner { request ->
            runStep(app, request)
        }
    }

    private suspend fun runStep(
        context: Context,
        request: DelegationRequest,
    ): StepRunResult {
        val step = request.step
        val instruction = buildString {
            append(step.instruction)
            if (request.contextOutputs.isNotEmpty()) {
                append("\n\nPrevious step result(s) you may use:\n")
                request.contextOutputs.forEach { output ->
                    append("- ").append(output.text.take(1_500)).append('\n')
                }
            }
        }

        // DataAnalysis: deterministic counts from real workspace data first;
        // no model is allowed to invent the numbers.
        if (step.specialist == SpecialistId.DataAnalysis) {
            return StepRunResult.Ok(dataAnalysisOutput(context, step))
        }
        // Communication drafting (no send): AI text only, nothing leaves
        // the phone. Sending goes through AUTOMATION + confirmation below.
        if (step.specialist == SpecialistId.Communication &&
            step.permissionNeed != PermissionNeed.UserConfirmation
        ) {
            return when (
                val result = EcosystemAi.completeText(
                    context,
                    "Draft this message for the user. Give only the draft, " +
                        "ready to copy. Do not send anything.\n\n$instruction",
                )
            ) {
                is EcosystemAi.TextResult.Ok -> StepRunResult.Ok(
                    StepOutput(
                        stepId = step.id,
                        specialist = step.specialist,
                        text = result.text,
                        providerLabel = result.providerLabel,
                        producedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
                is EcosystemAi.TextResult.NotConfigured ->
                    StepRunResult.NotConfigured(result.message)
                is EcosystemAi.TextResult.Failed ->
                    StepRunResult.Failed(result.message, retryable = true)
            }
        }
        // ProjectManagement creation commands write to the real workspace;
        // anything else delegates to the WORKFLOW role's honest status.
        if (step.specialist == SpecialistId.ProjectManagement) {
            projectCreation(context, step)?.let { return it }
        }

        val role = ecosystemRole(step.specialist)
            ?: return StepRunResult.NotConfigured(
                "${SpecialistRegistry.specialist(step.specialist).title} has no " +
                    "executor wired yet — NOT CONFIGURED.",
            )

        // Remember the newest creative so an image step can attach its file.
        EcosystemStore.hydrate(context)
        val creativeBefore = EcosystemStore.creative.value.firstOrNull()?.id

        return when (val result = AgentNetwork.run(context, role, instruction)) {
            is AgentNetwork.RoleResult.Ok -> {
                val newCreative = EcosystemStore.creative.value
                    .firstOrNull { it.id != creativeBefore && it.filePath.isNotBlank() }
                val filePath = newCreative?.filePath.orEmpty()
                StepRunResult.Ok(
                    StepOutput(
                        stepId = step.id,
                        specialist = step.specialist,
                        text = result.text,
                        sources = result.sources,
                        filePath = filePath,
                        fileSha256 = if (filePath.isNotBlank()) {
                            VerificationEngine.sha256Hex(File(filePath)).orEmpty()
                        } else {
                            ""
                        },
                        providerLabel = step.assignedProvider.ifBlank {
                            AgentNetwork.roles.firstOrNull { it.id == role }
                                ?.needsProvider.orEmpty()
                        },
                        producedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
            }
            is AgentNetwork.RoleResult.NotConfigured ->
                StepRunResult.NotConfigured(result.message)
            is AgentNetwork.RoleResult.Failed ->
                StepRunResult.Failed(result.message, retryable = true)
        }
    }

    private fun dataAnalysisOutput(context: Context, step: PlanStep): StepOutput {
        EcosystemStore.hydrate(context)
        IntelligenceStore.hydrate(context)
        val projects = EcosystemStore.projects.value
        val tasks = EcosystemStore.tasks.value
        val outcomes = IntelligenceStore.outcomes.value
        val text = buildString {
            appendLine("Workspace data (counted on-device, nothing invented):")
            appendLine("• Projects: ${projects.size} (${projects.count { !it.archived }} active)")
            appendLine(
                "• Tasks: ${tasks.size} " +
                    "(${tasks.count { it.isCompleted }} completed, " +
                    "${tasks.count { !it.isCompleted }} active)",
            )
            appendLine("• Notes: ${EcosystemStore.notes.value.size}")
            appendLine("• Documents: ${EcosystemStore.documents.value.size}")
            appendLine("• Research items: ${EcosystemStore.research.value.size}")
            appendLine("• Creative outputs: ${EcosystemStore.creative.value.size}")
            appendLine("• Workflows: ${EcosystemStore.workflows.value.size}")
            appendLine(
                "• Recorded task outcomes: ${outcomes.size} " +
                    "(${outcomes.count { it.success }} successful)",
            )
            append("Question asked: ${step.instruction}")
        }
        return StepOutput(
            stepId = step.id,
            specialist = step.specialist,
            text = text,
            providerLabel = "On-device counts (EcosystemStore)",
            producedAtEpochMs = System.currentTimeMillis(),
        )
    }

    /** "project banao X" / "task add X" → real workspace write, else null. */
    private fun projectCreation(context: Context, step: PlanStep): StepRunResult? {
        val lower = step.instruction.lowercase()
        EcosystemStore.hydrate(context)
        val projectName = listOf("project banao ", "project create ", "new project ")
            .firstOrNull { it in lower }
            ?.let { marker ->
                step.instruction.substringAfter(marker, "").trim()
                    .takeIf { it.isNotBlank() }
            }
        if (projectName != null) {
            val project = EcosystemStore.addProject(context, projectName, "")
                ?: return StepRunResult.Failed(
                    "Project name was empty; nothing was created.",
                    retryable = false,
                )
            return StepRunResult.Ok(
                StepOutput(
                    stepId = step.id,
                    specialist = step.specialist,
                    text = "Project created in your workspace: ${project.name}",
                    providerLabel = "On-device (EcosystemStore)",
                    producedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
        val taskTitle = listOf("task add ", "task banao ", "add task ")
            .firstOrNull { it in lower }
            ?.let { marker ->
                step.instruction.substringAfter(marker, "").trim()
                    .takeIf { it.isNotBlank() }
            }
        if (taskTitle != null) {
            val task = EcosystemStore.addTask(context, "", taskTitle)
                ?: return StepRunResult.Failed(
                    "Task title was empty; nothing was created.",
                    retryable = false,
                )
            return StepRunResult.Ok(
                StepOutput(
                    stepId = step.id,
                    specialist = step.specialist,
                    text = "Task added to your workspace: ${task.title}",
                    providerLabel = "On-device (EcosystemStore)",
                    producedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }
        return null
    }

    /**
     * One honest Command Center snapshot from the real stores/engines.
     * [engine]/[core] supply live task + plan state; everything else is
     * read from existing stores at call time.
     */
    fun commandCenterSnapshot(
        context: Context,
        engine: TaskExecutionEngine,
        core: CentralIntelligenceCore,
    ): CommandCenterState {
        val app = context.applicationContext
        EcosystemStore.hydrate(app)
        IntelligenceStore.hydrate(app)
        QuickNotesStore.hydrate(app)
        RecentCommandsStore.hydrate(app)
        Core6Store.hydrate(app)

        val availability = providerAvailability(app)
        val workingRoles = AgentNetwork.working.value
        val workingSpecialists = workingRoles
            .mapNotNull { specialistForRole(it) }
            .toSet() +
            // The orchestrator is working exactly while a plan is running.
            if (core.currentPlan.value?.state == PlanState.Running ||
                core.currentPlan.value?.state == PlanState.WaitingPermission
            ) {
                setOf(SpecialistId.Orchestrator)
            } else {
                emptySet()
            }
        val lastResults = AgentNetwork.lastResult.value.entries
            .mapNotNull { (role, text) ->
                specialistForRole(role)?.let { it to text }
            }
            .toMap()

        val tasks = EcosystemStore.tasks.value
        val projectProgress = EcosystemStore.projects.value
            .filter { !it.archived }
            .map { project ->
                val projectTasks = tasks.filter { it.projectId == project.id }
                ProjectProgress(
                    projectId = project.id,
                    name = project.name,
                    totalTasks = projectTasks.size,
                    completedTasks = projectTasks.count { it.isCompleted },
                    lastActivityEpochMs = project.lastActivityEpochMs,
                )
            }

        val pendingApprovals = buildList {
            core.pendingApproval.value?.let { step ->
                add("Plan step waiting for your permission: ${step.title}")
            }
            EcosystemStore.runs.value
                .filter { it.status == WorkflowRunStatus.AWAITING_APPROVAL.name }
                .forEach { run ->
                    add("Workflow \"${run.workflowName}\" waiting for approval")
                }
        }

        val device = DeviceIntelligence.snapshot(app)
        val mcpLabel = when (McpHealthRegistry.health.value) {
            is McpServerHealth.Listening -> "MCP server listening"
            is McpServerHealth.Starting -> "MCP server starting"
            is McpServerHealth.Crashed -> "MCP server crashed"
            is McpServerHealth.Stopped -> "MCP server stopped"
        }
        val health = SystemHealth(
            batteryPercent = device.batteryPercent.takeIf { it >= 0 },
            isCharging = device.isCharging,
            batteryHealth = device.batteryHealth,
            networkLabel = device.networkLabel,
            isOnline = device.isOnline,
            storageFreeBytes = device.storageFreeBytes,
            storageTotalBytes = device.storageTotalBytes,
            permissionsGranted = device.permissionsGranted,
            permissionsTotal = device.permissionsTotal,
            corePermissionsHealthy = device.corePermissionsHealthy,
            mcpLabel = mcpLabel,
            encryptedStoreHealthy = EcosystemStore.isEncrypted &&
                Core6Store.isEncrypted,
        )

        val audit = EcosystemStore.audit.value
        val memory = MemoryActivity(
            workspaceNotes = EcosystemStore.notes.value.size,
            documents = EcosystemStore.documents.value.size,
            researchItems = EcosystemStore.research.value.size,
            quickNotes = QuickNotesStore.notes.value.size,
            recentCommands = RecentCommandsStore.commands.value.size,
            projectMemories = IntelligenceStore.projects.value.size,
            lastActivityEpochMs = audit.firstOrNull()?.atEpochMs ?: 0L,
            lastActivityLabel = audit.firstOrNull()
                ?.let { "${it.actor}: ${it.action}" }.orEmpty(),
        )

        return CommandCenterBuilder.build(
            CommandCenterInputs(
                workingSpecialists = workingSpecialists,
                configuredRequirements = availability.configured,
                lastResultBySpecialist = lastResults,
                taskHistory = engine.history.value,
                pendingApprovals = pendingApprovals,
                projectProgress = projectProgress,
                recentWorkflowRuns = EcosystemStore.runs.value.take(10).map { run ->
                    "\"${run.workflowName}\" — ${run.status.lowercase()} · " +
                        EcosystemLogic.relativeTime(
                            run.startedAtEpochMs,
                            System.currentTimeMillis(),
                        )
                },
                providers = EcosystemAi.providerStatuses(app).map { status ->
                    ProviderState(
                        id = status.id,
                        displayName = status.displayName,
                        capability = status.capability,
                        configured = status.configured,
                        detail = status.detail,
                        isSelected = status.isSelected,
                    )
                },
                systemHealth = health,
                memoryActivity = memory,
                verificationResults = Core6Store.verifications.value,
                currentPlan = core.currentPlan.value,
                generatedAtEpochMs = System.currentTimeMillis(),
            ),
        )
    }
}

/**
 * Facade the coordinator wires into UI: one engine + one core, persistence
 * and audit hooked up. Create once per process; [approvalGate] shows the
 * real confirmation dialog.
 */
class Core6Facade(
    context: Context,
    approvalGate: ApprovalGate,
) {
    private val app: Context = context.applicationContext

    val engine: TaskExecutionEngine =
        TaskExecutionEngine(store = Core6Store.taskRecordStore(app))

    val core: CentralIntelligenceCore = CentralIntelligenceCore(
        engine = engine,
        runner = Core6Android.stepRunner(app),
        approvalGate = approvalGate,
        onPlanChanged = { plan, outputs ->
            Core6Store.savePlan(app, plan, outputs)
        },
    )

    /** Hydrate stores + recover anything a dead process left behind. */
    suspend fun hydrate() {
        EcosystemStore.hydrate(app)
        Core6Store.hydrate(app)
        engine.recoverInterrupted()
    }

    /** Build (but do not run) a plan — show it to the user first. */
    fun plan(request: String): ExecutionPlan =
        PlanBuilder.build(
            request = request,
            nowEpochMs = System.currentTimeMillis(),
            providers = Core6Android.providerAvailability(app),
        )

    /** Run a plan; persists the verification report + audit entry. */
    suspend fun execute(plan: ExecutionPlan, force: Boolean = false): FinalReport {
        val previousOutputs = Core6Store.outputsFor(app, plan.id)
        val report = core.execute(plan, previousOutputs, force)
        finishBookkeeping(plan.id, report)
        return report
    }

    /** Resume/retry a failed or interrupted plan from stored outputs. */
    suspend fun retry(plan: ExecutionPlan): FinalReport {
        val previousOutputs = Core6Store.outputsFor(app, plan.id)
        val report = core.retryFailed(plan, previousOutputs)
        finishBookkeeping(plan.id, report)
        return report
    }

    suspend fun cancel(planId: String): Boolean = core.cancel(planId)

    fun commandCenter(): CommandCenterState =
        Core6Android.commandCenterSnapshot(app, engine, core)

    private fun finishBookkeeping(planId: String, report: FinalReport) {
        val storedPlan = Core6Store.plans.value.firstOrNull { it.id == planId }
        if (storedPlan != null) {
            val outputs = Core6Store.outputsFor(app, planId)
            Core6Store.saveVerification(
                app,
                VerificationEngine.verifyPlan(
                    storedPlan,
                    outputs,
                    System.currentTimeMillis(),
                ),
            )
        }
        EcosystemStore.audit(
            app,
            "Central Core",
            "Plan ${report.state.name.lowercase()}",
            report.request.take(80),
            outcome = if (report.fullyCompleted) "ok" else "not completed",
        )
    }
}
