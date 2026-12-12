package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Long-Horizon Execution model (pure logic).
 *
 * Objective -> milestones -> tasks, with dependencies, checkpoints, resume,
 * blocked detection and alternative plans.
 *
 * Honest limit: Android does NOT guarantee background continuity. Doze mode,
 * battery savers and OEM task killers can stop the app at any time. Work
 * resumes from the last checkpoint when the app runs again — nothing here
 * promises uninterrupted background execution.
 */

const val ANDROID_BACKGROUND_LIMIT_LABEL: String =
    "Background continuity is NOT guaranteed: Android (Doze, battery saver, " +
        "OEM killers) may stop Aura at any time. Long-horizon work resumes " +
        "from its last checkpoint when the app runs again."

enum class HorizonStatus { DRAFT, ACTIVE, PAUSED, BLOCKED, COMPLETED, CANCELLED }

data class HorizonTask(
    val id: String,
    val title: String,
    val dependencies: Set<String> = emptySet(),
    val requiredResources: Set<String> = emptySet(),
    var status: CollectiveTaskStatus = CollectiveTaskStatus.QUEUED,
    var checkpointNote: String? = null
)

data class Milestone(
    val id: String,
    val title: String,
    val taskIds: List<String>,
    val verificationCriteria: String,
    var verified: Boolean = false
)

data class HorizonObjective(
    val id: String,
    val title: String,
    val milestones: List<Milestone>,
    val tasks: List<HorizonTask>,
    var status: HorizonStatus = HorizonStatus.DRAFT,
    val createdAtMs: Long = 0L,
    var updatedAtMs: Long = 0L
)

data class HorizonCheckpoint(
    val objectiveId: String,
    val doneTaskIds: Set<String>,
    val note: String,
    val atMs: Long
)

data class AlternativePlan(
    val description: String,
    val droppedTaskIds: List<String>,
    val addedTaskTitles: List<String>
)

data class HorizonInspectReport(
    val objectiveId: String,
    val status: HorizonStatus,
    val progressFraction: Double,
    val doneCount: Int,
    val totalCount: Int,
    val readyTaskIds: List<String>,
    val blockedTaskIds: List<String>,
    val missingResources: List<String>,
    val verifiedMilestones: Int,
    val totalMilestones: Int,
    val backgroundLimitLabel: String = ANDROID_BACKGROUND_LIMIT_LABEL
)

object LongHorizonEngine {

    fun progress(objective: HorizonObjective): Double {
        if (objective.tasks.isEmpty()) return 0.0
        val done = objective.tasks.count { it.status == CollectiveTaskStatus.DONE }
        return done.toDouble() / objective.tasks.size
    }

    fun readyTasks(objective: HorizonObjective): List<HorizonTask> {
        val byId = objective.tasks.associateBy { it.id }
        return objective.tasks.filter { task ->
            task.status == CollectiveTaskStatus.QUEUED &&
                task.dependencies.all { byId[it]?.status == CollectiveTaskStatus.DONE }
        }
    }

    /** Blocked = a dependency failed/was cancelled, or a resource is missing. */
    fun blockedTasks(objective: HorizonObjective, availableResources: Set<String>): List<HorizonTask> {
        val byId = objective.tasks.associateBy { it.id }
        return objective.tasks.filter { task ->
            if (task.status == CollectiveTaskStatus.DONE ||
                task.status == CollectiveTaskStatus.CANCELLED
            ) return@filter false
            val depBlocked = task.dependencies.any {
                val dep = byId[it]
                dep == null || dep.status == CollectiveTaskStatus.FAILED ||
                    dep.status == CollectiveTaskStatus.CANCELLED ||
                    dep.status == CollectiveTaskStatus.BLOCKED
            }
            val resourceMissing = !availableResources.containsAll(task.requiredResources)
            task.status == CollectiveTaskStatus.BLOCKED || depBlocked || resourceMissing
        }
    }

    fun missingResources(objective: HorizonObjective, availableResources: Set<String>): List<String> {
        return objective.tasks
            .filter { it.status != CollectiveTaskStatus.DONE }
            .flatMap { it.requiredResources }
            .filter { it !in availableResources }
            .distinct().sorted()
    }

    fun checkpoint(objective: HorizonObjective, note: String, nowMs: Long): HorizonCheckpoint {
        objective.updatedAtMs = nowMs
        return HorizonCheckpoint(
            objectiveId = objective.id,
            doneTaskIds = objective.tasks
                .filter { it.status == CollectiveTaskStatus.DONE }.map { it.id }.toSet(),
            note = note,
            atMs = nowMs
        )
    }

    /**
     * Resume after interruption: checkpointed tasks stay DONE, anything that
     * was mid-flight goes back to QUEUED (its result was never confirmed).
     */
    fun resume(objective: HorizonObjective, checkpoint: HorizonCheckpoint, nowMs: Long): GuardDecision {
        if (checkpoint.objectiveId != objective.id) {
            return GuardDecision(false, "Checkpoint belongs to a different objective")
        }
        if (objective.status == HorizonStatus.CANCELLED) {
            return GuardDecision(false, "Cancelled objective cannot be resumed")
        }
        for (task in objective.tasks) {
            task.status = when {
                task.id in checkpoint.doneTaskIds -> CollectiveTaskStatus.DONE
                task.status == CollectiveTaskStatus.RUNNING ||
                    task.status == CollectiveTaskStatus.ASSIGNED -> CollectiveTaskStatus.QUEUED
                else -> task.status
            }
        }
        objective.status = HorizonStatus.ACTIVE
        objective.updatedAtMs = nowMs
        return GuardDecision(true, "Resumed from checkpoint; interrupted tasks re-queued")
    }

    fun pause(objective: HorizonObjective, nowMs: Long): GuardDecision {
        if (objective.status != HorizonStatus.ACTIVE && objective.status != HorizonStatus.BLOCKED) {
            return GuardDecision(false, "Only an active/blocked objective can pause (now ${objective.status})")
        }
        objective.status = HorizonStatus.PAUSED
        objective.updatedAtMs = nowMs
        return GuardDecision(true, "Paused; state kept for resume")
    }

    fun cancel(objective: HorizonObjective, nowMs: Long): GuardDecision {
        if (objective.status == HorizonStatus.COMPLETED) {
            return GuardDecision(false, "Completed objective cannot be cancelled")
        }
        objective.status = HorizonStatus.CANCELLED
        objective.updatedAtMs = nowMs
        for (task in objective.tasks) {
            if (task.status != CollectiveTaskStatus.DONE) task.status = CollectiveTaskStatus.CANCELLED
        }
        return GuardDecision(true, "Cancelled")
    }

    /** A milestone verifies only when every one of its tasks is DONE. */
    fun verifyMilestone(objective: HorizonObjective, milestoneId: String): GuardDecision {
        val milestone = objective.milestones.firstOrNull { it.id == milestoneId }
            ?: return GuardDecision(false, "Unknown milestone: $milestoneId")
        val byId = objective.tasks.associateBy { it.id }
        val unfinished = milestone.taskIds.filter { byId[it]?.status != CollectiveTaskStatus.DONE }
        if (unfinished.isNotEmpty()) {
            return GuardDecision(false, "Milestone not verifiable; unfinished tasks: $unfinished")
        }
        milestone.verified = true
        if (objective.milestones.all { it.verified } &&
            objective.tasks.all { it.status == CollectiveTaskStatus.DONE }
        ) {
            objective.status = HorizonStatus.COMPLETED
        }
        return GuardDecision(true, "Milestone verified against: ${milestone.verificationCriteria}")
    }

    /** Honest alternative plans when a task is blocked. Suggestions only. */
    fun alternativePlans(objective: HorizonObjective, blockedTaskId: String): List<AlternativePlan> {
        val blocked = objective.tasks.firstOrNull { it.id == blockedTaskId } ?: return emptyList()
        val dependents = objective.tasks.filter { blockedTaskId in it.dependencies }.map { it.id }
        return listOf(
            AlternativePlan(
                description = "Retry '${blocked.title}' after fixing the blocker; dependents wait.",
                droppedTaskIds = emptyList(),
                addedTaskTitles = listOf("Diagnose blocker for: ${blocked.title}")
            ),
            AlternativePlan(
                description = "Split '${blocked.title}' into smaller steps that avoid the missing resource.",
                droppedTaskIds = listOf(blockedTaskId),
                addedTaskTitles = listOf(
                    "${blocked.title} (part 1: what is possible now)",
                    "${blocked.title} (part 2: remainder when unblocked)"
                )
            ),
            AlternativePlan(
                description = "Drop '${blocked.title}'" +
                    if (dependents.isEmpty()) " — nothing depends on it."
                    else " and re-plan dependents $dependents without it.",
                droppedTaskIds = listOf(blockedTaskId),
                addedTaskTitles = emptyList()
            )
        )
    }

    fun inspect(objective: HorizonObjective, availableResources: Set<String>): HorizonInspectReport {
        return HorizonInspectReport(
            objectiveId = objective.id,
            status = objective.status,
            progressFraction = progress(objective),
            doneCount = objective.tasks.count { it.status == CollectiveTaskStatus.DONE },
            totalCount = objective.tasks.size,
            readyTaskIds = readyTasks(objective).map { it.id },
            blockedTaskIds = blockedTasks(objective, availableResources).map { it.id },
            missingResources = missingResources(objective, availableResources),
            verifiedMilestones = objective.milestones.count { it.verified },
            totalMilestones = objective.milestones.size
        )
    }
}
