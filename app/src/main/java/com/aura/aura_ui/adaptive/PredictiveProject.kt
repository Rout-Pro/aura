package com.aura.aura_ui.adaptive

/**
 * Predictive Project Intelligence: progress / delay / dependency /
 * resource / missing-info / bottleneck analysis with alternative plans
 * and next actions.
 *
 * Every estimate carries its assumptions and uncertainty and is labelled
 * [ClaimLabel.AI_CONCLUSION] or [ClaimLabel.ASSUMPTION] — never presented
 * as a guarantee.
 */
data class ProjectTaskInput(
    val id: String,
    val title: String,
    val doneVerified: Boolean,
    val dependsOn: List<String> = emptyList(),
    val estimatedHours: Double = 0.0,
    val actualHours: Double? = null,
    val assignee: String = "",
    val missingInfo: List<String> = emptyList(),
)

data class ProjectEstimate(
    val summary: String,
    val label: ClaimLabel,
    val assumptions: List<String>,
    val uncertainty: String,
    val estimatedRemainingHours: Double?,
) {
    fun render(): String = buildString {
        append("[${label.name}] $summary")
        estimatedRemainingHours?.let { append(" (~$it h remaining, estimate only)") }
        append("\nAssumptions: ${assumptions.joinToString("; ").ifBlank { "none stated" }}")
        append("\nUncertainty: $uncertainty")
        append("\nThis is an estimate, not a guarantee.")
    }
}

data class ProjectAnalysis(
    val totalTasks: Int,
    val verifiedDone: Int,
    val progressPercent: Int,
    val blockedTaskIds: List<String>,
    val bottleneckTaskIds: List<String>,
    val missingInfo: List<String>,
    val overloadedAssignees: List<String>,
    val delayRisk: ProjectEstimate,
    val alternativePlans: List<String>,
    val nextActions: List<String>,
)

object PredictiveProjectIntelligence {

    fun analyze(tasks: List<ProjectTaskInput>, hoursPerDay: Double = 4.0): ProjectAnalysis {
        val doneIds = tasks.filter { it.doneVerified }.map { it.id }.toSet()
        val open = tasks.filter { !it.doneVerified }
        val blocked = open.filter { t -> t.dependsOn.any { it !in doneIds } }

        // Bottleneck: open task that the most other open tasks depend on.
        val dependents = open.flatMap { it.dependsOn }.groupingBy { it }.eachCount()
        val bottlenecks = dependents.entries
            .filter { (id, count) -> count >= 2 && id !in doneIds }
            .sortedByDescending { it.value }
            .map { it.key }

        val missing = tasks.flatMap { t -> t.missingInfo.map { "${t.title}: $it" } }

        val loadByAssignee = open.filter { it.assignee.isNotBlank() }
            .groupBy { it.assignee }
            .mapValues { (_, v) -> v.sumOf { it.estimatedHours } }
        val overloaded = loadByAssignee.filterValues { it > hoursPerDay * 5 }.keys.toList()

        // Delay estimate from observed estimate-vs-actual drift, if any.
        val measured = tasks.filter { it.actualHours != null && it.estimatedHours > 0 }
        val drift = if (measured.isEmpty()) null
            else measured.sumOf { it.actualHours!! } / measured.sumOf { it.estimatedHours }
        val remaining = open.sumOf { it.estimatedHours }
        val adjusted = if (drift != null) remaining * drift else remaining
        val delayRisk = ProjectEstimate(
            summary = when {
                open.isEmpty() -> "All tasks verified done"
                blocked.isNotEmpty() -> "${blocked.size} task(s) blocked on dependencies; delay likely if unblocked late"
                drift != null && drift > 1.25 -> "Past tasks took ${(drift * 100).toInt()}% of estimates; delay risk is real"
                else -> "No strong delay signal in current data"
            },
            label = ClaimLabel.AI_CONCLUSION,
            assumptions = buildList {
                add("estimates on open tasks are roughly right")
                add("$hoursPerDay focused hours/day")
                if (drift != null) add("past drift (${(drift * 100).toInt()}%) continues")
                else add("no measured drift yet — using raw estimates")
            },
            uncertainty = if (measured.isEmpty())
                "HIGH: no completed-task measurements to calibrate against"
            else "MEDIUM: calibrated on ${measured.size} measured task(s)",
            estimatedRemainingHours = if (open.isEmpty()) 0.0 else adjusted,
        )

        val alternatives = buildList {
            if (bottlenecks.isNotEmpty()) add("Plan B: finish bottleneck task(s) ${bottlenecks.joinToString()} first, or split them")
            if (blocked.isNotEmpty()) add("Plan C: start unblocked tasks in parallel while dependencies finish")
            if (overloaded.isNotEmpty()) add("Plan D: rebalance work away from ${overloaded.joinToString()}")
            if (missing.isNotEmpty()) add("Plan E: collect missing information before committing to dates")
            if (isEmpty()) add("Current plan looks workable; keep verifying each task as it completes")
        }

        val nextActions = buildList {
            bottlenecks.firstOrNull()?.let { add("Unblock bottleneck task $it") }
            missing.firstOrNull()?.let { add("Get missing info — $it") }
            open.firstOrNull { it.dependsOn.all { d -> d in doneIds } }
                ?.let { add("Start next unblocked task: ${it.title}") }
            if (isEmpty() && open.isNotEmpty()) add("Review blocked tasks and their dependencies")
            if (open.isEmpty()) add("Verify final deliverable, then close the project")
        }

        return ProjectAnalysis(
            totalTasks = tasks.size,
            verifiedDone = doneIds.size,
            progressPercent = if (tasks.isEmpty()) 0 else doneIds.size * 100 / tasks.size,
            blockedTaskIds = blocked.map { it.id },
            bottleneckTaskIds = bottlenecks,
            missingInfo = missing,
            overloadedAssignees = overloaded,
            delayRisk = delayRisk,
            alternativePlans = alternatives,
            nextActions = nextActions,
        )
    }
}
