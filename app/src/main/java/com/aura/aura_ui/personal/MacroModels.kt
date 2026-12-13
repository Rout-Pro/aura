package com.aura.aura_ui.personal

import com.aura.aura_ui.agent.commands.CommandParse
import com.aura.aura_ui.agent.commands.NaturalCommandParser
import com.aura.aura_ui.intelligence.RoutineParser
import com.aura.aura_ui.intelligence.RoutineStep
import com.aura.aura_ui.intelligence.RoutineStepKind
import com.aura.aura_ui.intelligence.SmartRoutine
import kotlinx.serialization.Serializable

// ============================================================================
// TOOL PROPOSALS (v18) — Iris "writing its own tool", safely.
//
// When a job has no ready-made command, Iris may DRAFT a small tool: a plan
// composed only from the existing safe actions (the same deterministic
// commands routines already run). The draft is a [ToolProposal] — data, not
// code. Nothing in it runs, installs, or downloads anything. It becomes a
// real routine ONLY after the user reads it (what it will do, which
// permissions it needs, what the risk is) and explicitly approves; the
// approval gate below is the single path from proposal to routine, and it
// is unit-tested. Outside code is never accepted, generated, or executed.
// ============================================================================

enum class ProposalStatus { PENDING, APPROVED, REJECTED }

@Serializable
data class ToolProposal(
    val id: String,
    /** Short name the routine will carry once approved. */
    val title: String,
    /** The user's own words for the job, kept verbatim for the review screen. */
    val goal: String,
    /** Safe-action steps, in run order. Same model routines already use. */
    val steps: List<RoutineStep>,
    /** Plain-language permissions the steps need (PermissionRegistry titles). */
    val permissions: List<String>,
    /** Plain-language risks/limits, shown before approval. Never empty. */
    val risks: List<String>,
    /** Parts of the goal Iris could NOT map to a safe action. Honest, shown. */
    val unmapped: List<String> = emptyList(),
    /** Optional daily schedule (hour -1 = manual only), from the goal text. */
    val hour: Int = -1,
    val minute: Int = 0,
    val status: String = ProposalStatus.PENDING.name,
    val createdAtEpochMs: Long = 0L,
    /** Routine id created on approval; blank until then. */
    val routineId: String = "",
) {
    val proposalStatus: ProposalStatus
        get() = runCatching { ProposalStatus.valueOf(status) }
            .getOrDefault(ProposalStatus.PENDING)

    val scheduled: Boolean get() = hour in 0..23
}

/**
 * The approval gate. Pure and total: a proposal can become a routine only
 * from PENDING, only with at least one step, and the routine it becomes is
 * exactly the steps the user reviewed — approval never adds, removes, or
 * reorders steps.
 */
object ProposalGate {

    fun canApprove(proposal: ToolProposal): Boolean =
        proposal.proposalStatus == ProposalStatus.PENDING && proposal.steps.isNotEmpty()

    fun canReject(proposal: ToolProposal): Boolean =
        proposal.proposalStatus == ProposalStatus.PENDING

    /** The routine an approved proposal becomes. Null when not approvable. */
    fun routineFor(proposal: ToolProposal, routineId: String, nowEpochMs: Long): SmartRoutine? {
        if (!canApprove(proposal)) return null
        return SmartRoutine(
            id = routineId,
            name = proposal.title,
            steps = proposal.steps,
            hour = proposal.hour,
            minute = proposal.minute,
            repeatDaily = proposal.scheduled,
            enabled = true,
            createdAtEpochMs = nowEpochMs,
            template = "tool-proposal",
        )
    }
}

/**
 * Deterministic composer: goal text → proposal draft, or null when nothing
 * in the goal maps to a safe action (Iris then says so instead of drafting
 * a fake tool). Steps come from [RoutineParser] classification and are
 * cross-checked against [NaturalCommandParser]: a step the deterministic
 * executor cannot claim is kept only when its kind has a real runner path
 * (briefing/weather/music/open-app/search/reminder), and is flagged in
 * [ToolProposal.unmapped] otherwise — never silently upgraded.
 */
object ToolProposalComposer {

    /** Kinds RoutineRunner can really execute without a model session. */
    private val RUNNABLE_KINDS = setOf(
        RoutineStepKind.WEATHER,
        RoutineStepKind.MUSIC,
        RoutineStepKind.OPEN_APP,
        RoutineStepKind.SEARCH,
        RoutineStepKind.BRIEFING,
        RoutineStepKind.REMINDER,
    )

    fun compose(goal: String, id: String, nowEpochMs: Long): ToolProposal? {
        val cleanGoal = goal.trim().replace(Regex("\\s+"), " ")
        if (cleanGoal.length < 4) return null
        val parsed = RoutineParser.parse(cleanGoal) ?: return null

        val steps = mutableListOf<RoutineStep>()
        val unmapped = mutableListOf<String>()
        for (step in parsed.steps) {
            when {
                step.consequential -> {
                    // Kept, but flagged: the runner stops for confirmation.
                    steps += step
                }
                step.stepKind in RUNNABLE_KINDS -> steps += step
                NaturalCommandParser.parse(step.text) is CommandParse.Plan -> steps += step
                else -> unmapped += step.text
            }
        }
        if (steps.isEmpty()) return null

        return ToolProposal(
            id = id,
            title = titleFor(cleanGoal, parsed.name),
            goal = cleanGoal,
            steps = steps,
            permissions = permissionsFor(steps),
            risks = risksFor(steps, unmapped),
            unmapped = unmapped,
            hour = parsed.hour,
            minute = parsed.minute,
            status = ProposalStatus.PENDING.name,
            createdAtEpochMs = nowEpochMs,
        )
    }

    private fun titleFor(goal: String, fallback: String): String {
        val words = goal.split(' ').filter { it.isNotBlank() }
        val title = words.take(4).joinToString(" ")
            .replaceFirstChar { it.uppercase() }
        return title.ifBlank { fallback }.take(40)
    }

    /** PermissionRegistry titles the steps need, in plain language. */
    fun permissionsFor(steps: List<RoutineStep>): List<String> {
        val out = linkedSetOf<String>()
        for (step in steps) {
            when (step.stepKind) {
                RoutineStepKind.OPEN_APP, RoutineStepKind.MUSIC -> Unit
                RoutineStepKind.WEATHER, RoutineStepKind.SEARCH ->
                    out += "Internet (live lookup)"
                RoutineStepKind.BRIEFING -> Unit
                RoutineStepKind.REMINDER -> out += "Notifications (to remind you)"
                RoutineStepKind.MESSAGE -> {
                    out += "Screen Control (Accessibility)"
                    out += "Your confirmation before anything is sent"
                }
                RoutineStepKind.COMMAND -> out += "Screen Control (Accessibility)"
            }
            if (step.consequential) {
                out += "Your confirmation before anything is sent"
            }
        }
        if (out.isEmpty()) out += "No extra permission"
        return out.toList()
    }

    /** Honest risk/limit lines for the review screen. Never empty. */
    fun risksFor(steps: List<RoutineStep>, unmapped: List<String>): List<String> {
        val out = mutableListOf<String>()
        if (steps.any { it.consequential }) {
            out += "A step sends/posts something: it will stop and ask you first, every time. " +
                "It never runs unattended."
        }
        if (steps.any { it.stepKind == RoutineStepKind.OPEN_APP }) {
            out += "Apps will open in front of whatever you are doing when it runs."
        }
        if (steps.any { "lock" in it.text.lowercase() }) {
            out += "A step locks the screen. Unlocking stays yours — no PIN is stored or entered."
        }
        if (unmapped.isNotEmpty()) {
            out += "Some parts could not be turned into a safe action and are NOT included: " +
                unmapped.joinToString("; ") + "."
        }
        out += "This is a plan made of Iris's existing safe actions — no new code is " +
            "written, downloaded, or run. You can delete the routine any time."
        return out
    }
}
