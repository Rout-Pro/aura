package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// AURA 8.0 (v9) — Autonomous Project Management helpers.
//
// "Autonomous" here means Aura can draft plans, watch deadlines and propose
// alternatives on its own — it does NOT mean Aura may change an important
// decision by itself. Any change flagged [ProjectChange8.requiresApproval]
// (scope, deadline, budget, deleting work, choosing a different approach)
// must wait for the user's explicit approval. Silence is a no.
// ============================================================================

@Serializable
enum class TaskStatus8(val label: String) {
    Todo("To do"),
    InProgress("In progress"),
    Blocked("Blocked"),
    Done("Done"),
    Cancelled("Cancelled"),
}

@Serializable
data class ProjectTask8(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val parentId: String? = null,
    val dependsOn: List<String> = emptyList(),
    val status: TaskStatus8 = TaskStatus8.Todo,
    val dueAtMillis: Long? = null,
    val estimateHours: Double? = null,
    val milestone: Boolean = false,
    val notes: String = "",
)

@Serializable
data class ProjectPlan8(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val goal: String = "",
    val tasks: List<ProjectTask8> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis(),
    /** Where work stopped, so Aura can resume without re-asking everything. */
    val resumeNote: String = "",
    val lastWorkedTaskId: String? = null,
)

/** A proposed change to a plan. Important ones need user approval first. */
data class ProjectChange8(
    val description: String,
    val kind: Kind,
    val requiresApproval: Boolean,
    val reason: String,
) {
    enum class Kind {
        AddTask, ReorderTasks, ChangeDeadline, ChangeScope,
        ChangeBudget, DeleteWork, ChangeApproach, MarkDone,
    }
}

data class DelayReport8(
    val overdueTasks: List<ProjectTask8>,
    val blockedTasks: List<ProjectTask8>,
    val atRiskMilestones: List<ProjectTask8>,
    val summary: String,
)

object ProjectMgmt8 {

    /**
     * Idea → starter project plan. Template phases, honestly labelled in
     * the plan goal note; the user/AI edits tasks afterwards. Nothing here
     * claims the plan is complete for a real project.
     */
    fun planFromIdea(
        title: String,
        goal: String,
        featureHints: List<String> = emptyList(),
        nowMillis: Long = System.currentTimeMillis(),
    ): ProjectPlan8 {
        val cleanTitle = title.trim().ifEmpty { "Untitled project" }
        val phases = mutableListOf<ProjectTask8>()
        fun phase(name: String, milestone: Boolean = false): ProjectTask8 {
            val task = ProjectTask8(
                title = name,
                milestone = milestone,
                dependsOn = phases.lastOrNull()?.let { listOf(it.id) } ?: emptyList(),
            )
            phases += task
            return task
        }
        phase("Define scope and success criteria")
        phase("Design / prototype")
        val buildPhase = phase("Build first version")
        val featureTasks = featureHints.map { it.trim() }.filter { it.isNotEmpty() }
            .map { feature ->
                ProjectTask8(
                    title = "Feature: $feature",
                    parentId = buildPhase.id,
                    dependsOn = listOf(buildPhase.id),
                )
            }
        phase("Test with real use", milestone = true)
        phase("Fix issues and polish")
        phase("Release / share", milestone = true)
        return ProjectPlan8(
            title = cleanTitle,
            goal = goal.trim().ifEmpty { cleanTitle } +
                "\n(Starter plan from Aura templates — edit tasks to match reality.)",
            tasks = phases + featureTasks,
            createdAtMillis = nowMillis,
            updatedAtMillis = nowMillis,
            resumeNote = "Plan created; next step: define scope and success criteria.",
        )
    }

    /** Children of a task (task hierarchy), in plan order. */
    fun childrenOf(plan: ProjectPlan8, parentId: String?): List<ProjectTask8> =
        plan.tasks.filter { it.parentId == parentId }

    fun milestones(plan: ProjectPlan8): List<ProjectTask8> =
        plan.tasks.filter { it.milestone }

    /**
     * Tasks that can start now: not done/cancelled, and every dependency
     * is Done. Blocked tasks are excluded and reported separately.
     */
    fun readyTasks(plan: ProjectPlan8): List<ProjectTask8> {
        val byId = plan.tasks.associateBy { it.id }
        return plan.tasks.filter { task ->
            task.status == TaskStatus8.Todo &&
                task.dependsOn.all { depId -> byId[depId]?.status == TaskStatus8.Done }
        }
    }

    /** Progress counted from real finished tasks only — no fake percentages. */
    fun progress(plan: ProjectPlan8): Pair<Int, Int> {
        val countable = plan.tasks.filter { it.status != TaskStatus8.Cancelled }
        val done = countable.count { it.status == TaskStatus8.Done }
        return done to countable.size
    }

    fun detectDelays(
        plan: ProjectPlan8,
        nowMillis: Long = System.currentTimeMillis(),
    ): DelayReport8 {
        val open = plan.tasks.filter {
            it.status != TaskStatus8.Done && it.status != TaskStatus8.Cancelled
        }
        val overdue = open.filter { (it.dueAtMillis ?: Long.MAX_VALUE) < nowMillis }
        val blocked = open.filter { it.status == TaskStatus8.Blocked }
        val byId = plan.tasks.associateBy { it.id }
        val atRiskMilestones = milestones(plan).filter { milestone ->
            milestone.status != TaskStatus8.Done &&
                (milestone in overdue ||
                    milestone.dependsOn.any { depId ->
                        val dep = byId[depId]
                        dep != null && dep.status != TaskStatus8.Done &&
                            (dep in overdue || dep.status == TaskStatus8.Blocked)
                    })
        }
        val summary = when {
            overdue.isEmpty() && blocked.isEmpty() ->
                "No overdue or blocked tasks right now."
            else -> buildString {
                if (overdue.isNotEmpty()) {
                    append("${overdue.size} task(s) overdue: ")
                    append(overdue.joinToString(", ") { it.title })
                    append(". ")
                }
                if (blocked.isNotEmpty()) {
                    append("${blocked.size} task(s) blocked: ")
                    append(blocked.joinToString(", ") { it.title })
                    append(". ")
                }
                if (atRiskMilestones.isNotEmpty()) {
                    append("Milestone(s) at risk: ")
                    append(atRiskMilestones.joinToString(", ") { it.title })
                    append(".")
                }
            }
        }
        return DelayReport8(overdue, blocked, atRiskMilestones, summary)
    }

    /**
     * Alternative recovery plans when work is delayed. These are options
     * for the user to choose — Aura does not apply them silently; each one
     * that changes scope/deadline/approach is approval-gated.
     */
    fun alternativePlans(plan: ProjectPlan8, report: DelayReport8): List<ProjectChange8> {
        if (report.overdueTasks.isEmpty() && report.blockedTasks.isEmpty()) {
            return emptyList()
        }
        return listOf(
            ProjectChange8(
                description = "Move the deadline for overdue task(s) and keep scope unchanged",
                kind = ProjectChange8.Kind.ChangeDeadline,
                requiresApproval = true,
                reason = "Deadline changes are important decisions — user approval needed.",
            ),
            ProjectChange8(
                description = "Reduce scope: postpone non-milestone overdue task(s) to a later version",
                kind = ProjectChange8.Kind.ChangeScope,
                requiresApproval = true,
                reason = "Scope changes are important decisions — user approval needed.",
            ),
            ProjectChange8(
                description = "Reorder remaining work so unblocked tasks go first",
                kind = ProjectChange8.Kind.ReorderTasks,
                requiresApproval = false,
                reason = "Reordering does not change scope, deadline or budget.",
            ),
            ProjectChange8(
                description = "Split blocked task(s) into smaller pieces to find an unblocked part",
                kind = ProjectChange8.Kind.AddTask,
                requiresApproval = false,
                reason = "Adding breakdown tasks is reversible and changes no commitments.",
            ),
        )
    }

    /**
     * The approval gate. Returns true when [change] may proceed without
     * asking. Important-decision kinds ALWAYS require approval, whatever
     * the caller set in [ProjectChange8.requiresApproval] — an agent cannot
     * talk its way past this by constructing the object differently.
     */
    fun mayProceedWithoutApproval(change: ProjectChange8): Boolean {
        val alwaysApproval = setOf(
            ProjectChange8.Kind.ChangeDeadline,
            ProjectChange8.Kind.ChangeScope,
            ProjectChange8.Kind.ChangeBudget,
            ProjectChange8.Kind.DeleteWork,
            ProjectChange8.Kind.ChangeApproach,
        )
        if (change.kind in alwaysApproval) return false
        return !change.requiresApproval
    }

    /** Plain-text status report the user can read or Aura can speak. */
    fun report(plan: ProjectPlan8, nowMillis: Long = System.currentTimeMillis()): String {
        val (done, total) = progress(plan)
        val delays = detectDelays(plan, nowMillis)
        val ready = readyTasks(plan)
        return buildString {
            appendLine("Project: ${plan.title}")
            appendLine("Progress: $done of $total tasks done (counted from finished tasks only).")
            appendLine(delays.summary)
            if (ready.isNotEmpty()) {
                appendLine("Ready to start: " + ready.joinToString(", ") { it.title })
            }
            val nextMilestone = milestones(plan).firstOrNull { it.status != TaskStatus8.Done }
            if (nextMilestone != null) {
                appendLine("Next milestone: ${nextMilestone.title}")
            }
            if (plan.resumeNote.isNotBlank()) {
                appendLine("Resume note: ${plan.resumeNote}")
            }
        }.trim()
    }

    /** Update resume state after a work session. */
    fun withResumeState(
        plan: ProjectPlan8,
        note: String,
        lastWorkedTaskId: String?,
        nowMillis: Long = System.currentTimeMillis(),
    ): ProjectPlan8 = plan.copy(
        resumeNote = note.trim(),
        lastWorkedTaskId = lastWorkedTaskId,
        updatedAtMillis = nowMillis,
    )
}
