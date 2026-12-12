package com.aura.aura_ui.workspace6

import com.aura.aura_ui.ecosystem.EcoProject
import com.aura.aura_ui.ecosystem.EcoTask
import java.util.UUID

/**
 * Project Intelligence: objectives, breakdown, milestones, dependencies,
 * decisions and completion verification over a [ProjectPlan].
 *
 * Pure logic, no Android. Every mutating helper returns a NEW plan plus a
 * [ChangeEntry] in its log — objectives and decisions are never changed
 * silently. A decision change supersedes the old record (kept, readable)
 * instead of overwriting it, and requires a stated reason.
 */
object ProjectIntelligence {

    sealed interface PlanEdit {
        data class Ok(val plan: ProjectPlan) : PlanEdit
        data class Err(val message: String) : PlanEdit
    }

    private fun newId(): String = UUID.randomUUID().toString()

    private fun ProjectPlan.logged(
        nowEpochMs: Long,
        actor: String,
        action: String,
        detail: String,
    ): ProjectPlan = copy(
        changeLog = (changeLog + ChangeEntry(newId(), nowEpochMs, actor, action, detail))
            .takeLast(MAX_CHANGE_LOG),
        updatedAtEpochMs = nowEpochMs,
    )

    const val MAX_CHANGE_LOG = 300

    // ── Validation ──────────────────────────────────────────────────────────

    /** Structural problems that would make progress/verification meaningless. */
    fun validate(plan: ProjectPlan): List<String> {
        val problems = mutableListOf<String>()
        if (plan.objective.isBlank()) problems += "Objective is empty."
        val taskIds = plan.tasks.map { it.id }
        if (taskIds.size != taskIds.toSet().size) problems += "Duplicate task ids."
        val milestoneIds = plan.milestones.map { it.id }.toSet()
        plan.tasks.forEach { task ->
            if (task.title.isBlank()) problems += "A task has no title."
            task.dependsOn.forEach { dep ->
                if (dep == task.id) problems += "\"${task.title}\" depends on itself."
                else if (dep !in taskIds) problems += "\"${task.title}\" depends on a missing task."
            }
            if (task.milestoneId.isNotEmpty() && task.milestoneId !in milestoneIds) {
                problems += "\"${task.title}\" points at a missing milestone."
            }
            if (task.isDone && task.verificationCriteria.isNotBlank() &&
                task.verificationNote.isBlank()
            ) {
                problems += "\"${task.title}\" is done but has no verification note."
            }
        }
        findCycle(plan.tasks)?.let { cycle ->
            problems += "Dependency cycle: ${cycle.joinToString(" → ")}."
        }
        return problems
    }

    /** One dependency cycle as task titles, or null when the graph is acyclic. */
    fun findCycle(tasks: List<PlanTask>): List<String>? {
        val byId = tasks.associateBy { it.id }
        val state = HashMap<String, Int>() // 0 unvisited, 1 in stack, 2 done
        val stack = mutableListOf<String>()

        fun visit(id: String): List<String>? {
            state[id] = 1
            stack += id
            for (dep in byId[id]?.dependsOn.orEmpty()) {
                if (dep !in byId) continue
                when (state[dep] ?: 0) {
                    1 -> {
                        val start = stack.indexOf(dep)
                        return (stack.drop(start) + dep).map { byId[it]?.title ?: it }
                    }
                    0 -> visit(dep)?.let { return it }
                }
            }
            stack.removeAt(stack.lastIndex)
            state[id] = 2
            return null
        }
        for (task in tasks) {
            if ((state[task.id] ?: 0) == 0) visit(task.id)?.let { return it }
        }
        return null
    }

    // ── Progress / pending / blocked ────────────────────────────────────────

    /** 0f–1f over non-dropped tasks; null when there is nothing to measure. */
    fun progress(plan: ProjectPlan): Float? {
        val counted = plan.tasks.filterNot { it.isDropped }
        if (counted.isEmpty()) return null
        return counted.count { it.isDone }.toFloat() / counted.size
    }

    fun pendingTasks(plan: ProjectPlan): List<PlanTask> = plan.tasks.filter { it.isOpen }

    /** Open tasks whose dependencies are all DONE (or dropped) — safe to start now. */
    fun readyTasks(plan: ProjectPlan): List<PlanTask> {
        val byId = plan.tasks.associateBy { it.id }
        return plan.tasks.filter { task ->
            task.isOpen && task.dependsOn.all { dep ->
                val d = byId[dep]
                d == null || d.isDone || d.isDropped
            }
        }
    }

    /** Open tasks waiting on at least one unfinished dependency, with the blockers. */
    fun blockedTasks(plan: ProjectPlan): List<Pair<PlanTask, List<PlanTask>>> {
        val byId = plan.tasks.associateBy { it.id }
        return plan.tasks.filter { it.isOpen }.mapNotNull { task ->
            val blockers = task.dependsOn.mapNotNull { byId[it] }
                .filter { it.isOpen }
            if (blockers.isEmpty()) null else task to blockers
        }
    }

    /** 0f–1f for one milestone; manual sign-off counts when it has no tasks. */
    fun milestoneProgress(plan: ProjectPlan, milestone: Milestone): Float? {
        val tasks = plan.tasks.filter { it.milestoneId == milestone.id && !it.isDropped }
        if (tasks.isEmpty()) return if (milestone.manuallyDone) 1f else null
        return tasks.count { it.isDone }.toFloat() / tasks.size
    }

    fun overdueMilestones(plan: ProjectPlan, nowEpochMs: Long): List<Milestone> =
        plan.milestones.filter { milestone ->
            milestone.dueAtEpochMs in 1 until nowEpochMs &&
                (milestoneProgress(plan, milestone) ?: 0f) < 1f
        }

    // ── Edits (all change-logged) ───────────────────────────────────────────

    fun setObjective(
        plan: ProjectPlan,
        objective: String,
        reason: String,
        nowEpochMs: Long,
        actor: String = "user",
    ): PlanEdit {
        val clean = objective.trim()
        if (clean.isEmpty()) return PlanEdit.Err("Objective cannot be empty.")
        if (plan.objective.isNotBlank() && reason.isBlank()) {
            return PlanEdit.Err("Changing an existing objective needs a reason for the change log.")
        }
        val detail = if (plan.objective.isBlank()) {
            "Objective set: $clean"
        } else {
            "Objective changed from \"${plan.objective}\" to \"$clean\". Reason: ${reason.trim()}"
        }
        return PlanEdit.Ok(plan.copy(objective = clean).logged(nowEpochMs, actor, "objective", detail))
    }

    fun addTask(
        plan: ProjectPlan,
        title: String,
        detail: String = "",
        milestoneId: String = "",
        dependsOn: List<String> = emptyList(),
        verificationCriteria: String = "",
        nowEpochMs: Long,
        actor: String = "user",
    ): PlanEdit {
        val clean = title.trim()
        if (clean.isEmpty()) return PlanEdit.Err("Task title cannot be empty.")
        val taskIds = plan.tasks.map { it.id }.toSet()
        val missing = dependsOn.filter { it !in taskIds }
        if (missing.isNotEmpty()) return PlanEdit.Err("Unknown dependency task id(s): ${missing.joinToString()}.")
        if (milestoneId.isNotEmpty() && plan.milestones.none { it.id == milestoneId }) {
            return PlanEdit.Err("Unknown milestone id.")
        }
        val task = PlanTask(
            id = newId(),
            title = clean,
            detail = detail.trim(),
            milestoneId = milestoneId,
            dependsOn = dependsOn.distinct(),
            verificationCriteria = verificationCriteria.trim(),
            createdAtEpochMs = nowEpochMs,
        )
        return PlanEdit.Ok(
            plan.copy(tasks = plan.tasks + task)
                .logged(nowEpochMs, actor, "task-added", "Task added: $clean"),
        )
    }

    fun addMilestone(
        plan: ProjectPlan,
        title: String,
        dueAtEpochMs: Long = 0L,
        nowEpochMs: Long,
        actor: String = "user",
    ): PlanEdit {
        val clean = title.trim()
        if (clean.isEmpty()) return PlanEdit.Err("Milestone title cannot be empty.")
        val milestone = Milestone(newId(), clean, dueAtEpochMs)
        return PlanEdit.Ok(
            plan.copy(milestones = plan.milestones + milestone)
                .logged(nowEpochMs, actor, "milestone-added", "Milestone added: $clean"),
        )
    }

    fun addReference(
        plan: ProjectPlan,
        reference: ProjectReference,
        nowEpochMs: Long,
        actor: String = "user",
    ): PlanEdit {
        if (reference.label.isBlank()) return PlanEdit.Err("Reference needs a label.")
        if (plan.references.any {
                it.kind == reference.kind && it.refId.isNotEmpty() && it.refId == reference.refId
            }
        ) {
            return PlanEdit.Err("That reference is already attached.")
        }
        val ref = reference.copy(
            id = reference.id.ifBlank { newId() },
            addedAtEpochMs = if (reference.addedAtEpochMs == 0L) nowEpochMs else reference.addedAtEpochMs,
        )
        return PlanEdit.Ok(
            plan.copy(references = plan.references + ref)
                .logged(nowEpochMs, actor, "reference-added", "Reference added: ${ref.label}"),
        )
    }

    fun addDecision(
        plan: ProjectPlan,
        title: String,
        decision: String,
        rationale: String = "",
        alternativesConsidered: String = "",
        nowEpochMs: Long,
        actor: String = "user",
    ): PlanEdit {
        if (title.isBlank() || decision.isBlank()) {
            return PlanEdit.Err("A decision needs both a title and the decision itself.")
        }
        val record = DecisionRecord(
            id = newId(),
            title = title.trim(),
            decision = decision.trim(),
            rationale = rationale.trim(),
            alternativesConsidered = alternativesConsidered.trim(),
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
        )
        return PlanEdit.Ok(
            plan.copy(decisions = plan.decisions + record)
                .logged(nowEpochMs, actor, "decision-added", "Decision: ${record.title} — ${record.decision}"),
        )
    }

    /**
     * Change a decision WITHOUT erasing history: the old record is marked
     * SUPERSEDED and kept, the new one links back, and the reason is logged.
     * Refuses without a reason — no silent decision changes.
     */
    fun supersedeDecision(
        plan: ProjectPlan,
        decisionId: String,
        newDecision: String,
        reason: String,
        nowEpochMs: Long,
        actor: String = "user",
    ): PlanEdit {
        val old = plan.decisions.firstOrNull { it.id == decisionId }
            ?: return PlanEdit.Err("Decision not found.")
        if (!old.isActive) return PlanEdit.Err("That decision was already superseded.")
        if (newDecision.isBlank()) return PlanEdit.Err("New decision cannot be empty.")
        if (reason.isBlank()) {
            return PlanEdit.Err("Changing a decision needs a reason — it goes in the change log.")
        }
        val replacement = old.copy(
            id = newId(),
            decision = newDecision.trim(),
            rationale = reason.trim(),
            status = DecisionStatus.ACTIVE.name,
            supersededById = "",
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
        )
        val updated = plan.decisions.map { record ->
            if (record.id == decisionId) {
                record.copy(
                    status = DecisionStatus.SUPERSEDED.name,
                    supersededById = replacement.id,
                    updatedAtEpochMs = nowEpochMs,
                )
            } else {
                record
            }
        } + replacement
        return PlanEdit.Ok(
            plan.copy(decisions = updated).logged(
                nowEpochMs, actor, "decision-superseded",
                "Decision \"${old.title}\" changed from \"${old.decision}\" to " +
                    "\"${replacement.decision}\". Reason: ${reason.trim()}",
            ),
        )
    }

    // ── Completion verification ─────────────────────────────────────────────

    /**
     * Close a task. When the task declared verification criteria, a note
     * describing the evidence is mandatory — "done" is never just asserted.
     * Blocked tasks (unfinished dependencies) cannot be closed either.
     */
    fun completeTask(
        plan: ProjectPlan,
        taskId: String,
        verificationNote: String,
        nowEpochMs: Long,
        actor: String = "user",
    ): PlanEdit {
        val task = plan.tasks.firstOrNull { it.id == taskId }
            ?: return PlanEdit.Err("Task not found.")
        if (task.isDone) return PlanEdit.Err("Task is already done.")
        if (task.isDropped) return PlanEdit.Err("Task was dropped; reopen it before completing.")
        val byId = plan.tasks.associateBy { it.id }
        val blockers = task.dependsOn.mapNotNull { byId[it] }.filter { it.isOpen }
        if (blockers.isNotEmpty()) {
            return PlanEdit.Err(
                "Blocked by unfinished dependencies: ${blockers.joinToString { it.title }}.",
            )
        }
        if (task.verificationCriteria.isNotBlank() && verificationNote.isBlank()) {
            return PlanEdit.Err(
                "This task needs a verification note (criteria: ${task.verificationCriteria}).",
            )
        }
        val done = task.copy(
            status = PlanTaskStatus.DONE.name,
            verificationNote = verificationNote.trim(),
            completedAtEpochMs = nowEpochMs,
        )
        val detail = buildString {
            append("Task completed: ${task.title}")
            if (verificationNote.isNotBlank()) append(". Verified: ${verificationNote.trim()}")
        }
        return PlanEdit.Ok(
            plan.copy(tasks = plan.tasks.map { if (it.id == taskId) done else it })
                .logged(nowEpochMs, actor, "task-completed", detail),
        )
    }

    data class VerificationReport(
        val objectiveSet: Boolean,
        val totalTasks: Int,
        val doneTasks: Int,
        val pendingTitles: List<String>,
        val blockedTitles: List<String>,
        val unverifiedDoneTitles: List<String>,
        val incompleteMilestones: List<String>,
        val activeDecisions: Int,
        val problems: List<String>,
        /** True only when everything measurable is actually finished and verified. */
        val readyToClose: Boolean,
    )

    fun verificationReport(plan: ProjectPlan): VerificationReport {
        val counted = plan.tasks.filterNot { it.isDropped }
        val pending = pendingTasks(plan)
        val unverified = counted.filter {
            it.isDone && it.verificationCriteria.isNotBlank() && it.verificationNote.isBlank()
        }
        val incompleteMilestones = plan.milestones.filter { milestone ->
            val p = milestoneProgress(plan, milestone)
            p != null && p < 1f
        }
        val problems = validate(plan)
        return VerificationReport(
            objectiveSet = plan.objective.isNotBlank(),
            totalTasks = counted.size,
            doneTasks = counted.count { it.isDone },
            pendingTitles = pending.map { it.title },
            blockedTitles = blockedTasks(plan).map { it.first.title },
            unverifiedDoneTitles = unverified.map { it.title },
            incompleteMilestones = incompleteMilestones.map { it.title },
            activeDecisions = plan.decisions.count { it.isActive },
            problems = problems,
            readyToClose = plan.objective.isNotBlank() && counted.isNotEmpty() &&
                pending.isEmpty() && unverified.isEmpty() &&
                incompleteMilestones.isEmpty() && problems.isEmpty(),
        )
    }

    // ── Continue from saved context ─────────────────────────────────────────

    /**
     * A compact, factual resume brief built only from saved state (plan +
     * existing EcoProject/EcoTask rows). Safe to show the user or hand to a
     * model as context: it contains no invented progress.
     */
    fun continueContext(
        plan: ProjectPlan,
        project: EcoProject? = null,
        ecoTasks: List<EcoTask> = emptyList(),
    ): String {
        val report = verificationReport(plan)
        val pct = progress(plan)?.let { "${(it * 100).toInt()}%" } ?: "no tasks yet"
        return buildString {
            appendLine("Project: ${project?.name ?: "(unattached plan)"}")
            appendLine("Objective: ${plan.objective.ifBlank { "(not set)" }}")
            if (plan.successCriteria.isNotEmpty()) {
                appendLine("Success criteria: ${plan.successCriteria.joinToString("; ")}")
            }
            appendLine("Progress: ${report.doneTasks}/${report.totalTasks} plan tasks done ($pct)")
            val ready = readyTasks(plan)
            if (ready.isNotEmpty()) {
                appendLine("Ready to start: ${ready.joinToString { it.title }}")
            }
            val blocked = blockedTasks(plan)
            if (blocked.isNotEmpty()) {
                appendLine(
                    "Blocked: " + blocked.joinToString("; ") { (task, blockers) ->
                        "${task.title} (waiting on ${blockers.joinToString { it.title }})"
                    },
                )
            }
            val openEco = ecoTasks.filter { !it.isCompleted }
            if (openEco.isNotEmpty()) {
                appendLine("Open workspace tasks: ${openEco.joinToString { it.title }}")
            }
            val active = plan.decisions.filter { it.isActive }
            if (active.isNotEmpty()) {
                appendLine("Active decisions (do not change silently):")
                active.forEach { appendLine("- ${it.title}: ${it.decision}") }
            }
            if (plan.references.isNotEmpty()) {
                appendLine("References: ${plan.references.joinToString { it.label }}")
            }
            append(
                if (report.readyToClose) {
                    "Status: verified complete — ready to close."
                } else {
                    "Status: in progress."
                },
            )
        }.trim()
    }
}
