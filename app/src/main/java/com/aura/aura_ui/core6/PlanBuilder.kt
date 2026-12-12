package com.aura.aura_ui.core6

import com.aura.aura_ui.ecosystem.EcosystemLogic
import java.util.UUID

// ============================================================================
// PlanBuilder — complex natural-language request → structured execution plan.
//
// Deterministic and on-device (keyword classification, English + Hinglish),
// same philosophy as EcosystemLogic.proposeWorkflow and AgentNetwork.route:
// no model call is spent on planning, and the plan is shown to the user
// before anything consequential runs. The builder only PROPOSES structure —
// execution, confirmation and verification live in the engines.
//
// Honesty: a step whose essential provider is not configured is marked
// blocked (NOT CONFIGURED) in the plan itself, before any run starts.
// ============================================================================

/** Real provider facts at plan time, supplied by Core6Android. */
data class ProviderAvailability(
    /** Model requirements the user has actually configured. */
    val configured: Set<ModelRequirement> = emptySet(),
    /** Human label per requirement, e.g. AiText → "Gemini · gemini-2.5-flash". */
    val labels: Map<ModelRequirement, String> = emptyMap(),
)

data class PlanValidation(
    /** Must be fixed before the plan may run. */
    val problems: List<String> = emptyList(),
    /** May run, but the user should know (e.g. a NOT CONFIGURED step). */
    val warnings: List<String> = emptyList(),
) {
    val isRunnable: Boolean get() = problems.isEmpty()
}

object PlanBuilder {

    /** Sequence connectors that split one request into ordered clauses. */
    private val sequenceConnectors = listOf(
        " uske baad ", " uske bad ", " aur phir ", " phir ", " fir ",
        " and then ", " then ", " after that ", ";", "\n",
    )

    /** Clause prefixes meaning "this can run alongside the previous step". */
    private val parallelPrefixes = listOf(
        "saath mein", "sath mein", "also ", "simultaneously", "parallel",
    )

    private val consequentialVerbs = listOf(
        "send", "bhej", "bhejo", "post kar", "post karo", "publish",
        "delete", "hata do", "pay", "payment", "transfer kar",
        "whatsapp par", "whatsapp pe", "message bhej",
    )

    private val draftVerbs = listOf("draft", "likho", "likh do", "likhna", "write")

    /**
     * Keyword table per specialist (English + Hinglish). Scoring counts
     * distinct keyword hits; ties break by [tieBreakOrder] so routing is
     * deterministic and testable.
     */
    private val keywords: Map<SpecialistId, List<String>> = mapOf(
        SpecialistId.Research to listOf(
            "research", "search", "find out", "look up", "pata karo", "dhundo",
            "latest", "news", "kya hai", "information", "jankari",
        ),
        SpecialistId.Automation to listOf(
            "open ", "kholo", "chalao", "play ", "lock", "torch", "flashlight",
            "volume", "brightness", "alarm", "timer lagao", "app kholo",
        ),
        SpecialistId.Coding to listOf(
            "code", "bug", "function", "kotlin", "python", "error fix",
            "program", "script likho code", "debug",
        ),
        SpecialistId.Creative to listOf(
            "caption", "hashtag", "image", "photo", "poster", "picture",
            "title likho", "video script", "thumbnail", "drawing",
        ),
        SpecialistId.Memory to listOf(
            "yaad", "remember", "memory", "maine kya kaha", "note kiya tha",
            "recall",
        ),
        SpecialistId.Document to listOf(
            "document", "pdf", "file mein", "notes mein kya", "mere documents",
            "doc mein",
        ),
        SpecialistId.Communication to listOf(
            "message", "whatsapp", "email", "mail bhej", "reply", "sms",
            "bhej do", "send kar",
        ),
        SpecialistId.DataAnalysis to listOf(
            "analyse", "analyze", "analysis", "count", "kitne", "compare",
            "statistics", "report banao data", "average",
        ),
        SpecialistId.Security to listOf(
            "security", "safe hai", "duplicate check", "permission check",
            "privacy check", "scan karo",
        ),
        SpecialistId.QA to listOf(
            "verify", "check karo sab", "qa", "test karo", "sahi hai ya nahi",
        ),
        SpecialistId.ProjectManagement to listOf(
            "project", "task add", "workflow", "routine chalao", "plan banao project",
            "organise", "organize",
        ),
    )

    private val tieBreakOrder = listOf(
        // Automation first so "open WhatsApp" opens the app instead of
        // being treated as a message; sending still wins on keyword count.
        SpecialistId.Automation,
        SpecialistId.Communication,
        SpecialistId.Document,
        SpecialistId.Creative,
        SpecialistId.Coding,
        SpecialistId.Memory,
        SpecialistId.DataAnalysis,
        SpecialistId.Security,
        SpecialistId.ProjectManagement,
        SpecialistId.QA,
        SpecialistId.Research,
    )

    /** Specialists that cannot do anything useful without their provider. */
    private fun providerEssential(specialist: SpecialistId, requirement: ModelRequirement): Boolean =
        when (specialist) {
            SpecialistId.Research -> requirement == ModelRequirement.WebSearch
            SpecialistId.Coding -> requirement == ModelRequirement.AiText
            SpecialistId.Creative -> requirement == ModelRequirement.AiText
            else -> false // others degrade honestly (keyword search, counts…)
        }

    /**
     * Build a plan from [request]. [providers] must reflect real
     * configuration; with the default (nothing configured) AI/web steps are
     * honestly marked NOT CONFIGURED instead of pretending they will run.
     */
    fun build(
        request: String,
        nowEpochMs: Long,
        providers: ProviderAvailability = ProviderAvailability(),
        newId: () -> String = { UUID.randomUUID().toString() },
    ): ExecutionPlan {
        val clean = request.trim()
        val clauses = splitClauses(clean)
        val steps = mutableListOf<PlanStep>()
        var previous: PlanStep? = null

        for (clause in clauses) {
            val lower = clause.lowercase()
            val parallel = parallelPrefixes.any { lower.startsWith(it) }
            val specialist = classify(lower)
            val requirement = requirementFor(specialist, lower)
            val permission = permissionFor(specialist, lower)
            val blocked = blockedReason(specialist, requirement, providers)
            val step = PlanStep(
                id = newId(),
                title = titleFor(specialist, clause),
                instruction = clause,
                specialist = specialist,
                dependsOn = when {
                    previous == null -> emptyList()
                    // Parallel clause shares the previous step's dependencies
                    // instead of waiting for the previous step itself.
                    parallel -> previous.dependsOn
                    else -> listOf(previous.id)
                },
                permissionNeed = permission,
                modelRequirement = requirement,
                verification = verificationFor(specialist, requirement),
                assignedProvider = providers.labels[requirement].orEmpty(),
                blockedReason = blocked,
            )
            steps += step
            previous = step
        }

        if (steps.isNotEmpty()) {
            // Final QA gate: verifies every earlier step before the plan may
            // be called Completed. Depends on all of them.
            steps += PlanStep(
                id = newId(),
                title = "Verify results (QA)",
                instruction = "Verify every step output exists and is complete; " +
                    "report anything unverified honestly.",
                specialist = SpecialistId.QA,
                dependsOn = steps.map { it.id },
                permissionNeed = PermissionNeed.None,
                modelRequirement = ModelRequirement.OnDevice,
                verification = VerificationRequirement.FinalQaReview,
            )
        }

        return ExecutionPlan(
            id = newId(),
            request = clean,
            steps = steps,
            state = PlanState.Planned,
            createdAtEpochMs = nowEpochMs,
            dedupeKey = dedupeKey(clean),
        )
    }

    /** Idempotency key for duplicate-request prevention. */
    fun dedupeKey(request: String): String =
        "plan:" + EcosystemLogic.normalize(request).hashCode().toString(16)

    /** Split into ordered clauses on sequence connectors / numbering. */
    fun splitClauses(request: String): List<String> {
        var text = " " + request.trim() + " "
        // Numbered lists: "1. … 2. …" → clause boundaries.
        text = text.replace(Regex("\\s\\d{1,2}[.)]\\s"), "\n")
        for (connector in sequenceConnectors) {
            text = text.replace(connector, "\n", ignoreCase = true)
        }
        return text.split("\n")
            .map { it.trim().trim(',', '.', ' ') }
            .filter { it.length >= 3 }
    }

    /** Deterministic specialist classification for one clause. */
    fun classify(lowerClause: String): SpecialistId {
        // Video generation has no provider: keep it Creative + Unavailable
        // so the plan says NOT CONFIGURED instead of faking a render.
        val scores = keywords.mapValues { (_, words) ->
            words.count { it in lowerClause }
        }.filterValues { it > 0 }
        if (scores.isEmpty()) {
            // Unknown clause defaults to Research, same fallback as
            // AgentNetwork.route — and it is honestly NOT CONFIGURED
            // without a search key instead of improvising an answer.
            return SpecialistId.Research
        }
        val best = scores.values.max()
        return tieBreakOrder.firstOrNull { scores[it] == best }
            ?: scores.entries.first { it.value == best }.key
    }

    private fun requirementFor(specialist: SpecialistId, lower: String): ModelRequirement {
        if (("video banao" in lower || "generate video" in lower || "video generate" in lower) &&
            "script" !in lower
        ) {
            return ModelRequirement.Unavailable
        }
        return when (specialist) {
            SpecialistId.Creative ->
                if (listOf("image", "photo", "poster", "picture", "thumbnail", "drawing")
                        .any { it in lower }
                ) {
                    ModelRequirement.ImageGeneration
                } else {
                    ModelRequirement.AiText
                }
            else -> SpecialistRegistry.specialist(specialist).modelRequirement
        }
    }

    private fun verificationFor(
        specialist: SpecialistId,
        requirement: ModelRequirement,
    ): VerificationRequirement =
        // Creative text (caption/script) has no file to check; only image
        // steps must prove a real file exists.
        if (specialist == SpecialistId.Creative &&
            requirement != ModelRequirement.ImageGeneration
        ) {
            VerificationRequirement.OutputExists
        } else {
            SpecialistRegistry.specialist(specialist).verification
        }

    private fun permissionFor(specialist: SpecialistId, lower: String): PermissionNeed {
        val drafting = draftVerbs.any { it in lower } &&
            listOf("bhej", "send", "post kar", "publish").none { it in lower }
        if (drafting) return PermissionNeed.None
        val consequential = consequentialVerbs.any { it in lower }
        return if (consequential) PermissionNeed.UserConfirmation else PermissionNeed.None
    }

    private fun blockedReason(
        specialist: SpecialistId,
        requirement: ModelRequirement,
        providers: ProviderAvailability,
    ): String = when {
        requirement == ModelRequirement.Unavailable ->
            "NOT CONFIGURED — no working video-generation provider. " +
                "Script and scene planning work as text instead."
        providerEssential(specialist, requirement) &&
            requirement !in providers.configured ->
            when (requirement) {
                ModelRequirement.WebSearch ->
                    "NOT CONFIGURED — web research needs your Tavily key " +
                        "(Settings → Search key)."
                else ->
                    "NOT CONFIGURED — no AI provider key is saved yet. " +
                        "Add a free Gemini key in Agent → Brain."
            }
        else -> ""
    }

    private fun titleFor(specialist: SpecialistId, clause: String): String {
        val label = SpecialistRegistry.specialist(specialist).title
        val short = clause.replace(Regex("\\s+"), " ").take(48)
        return "$label: $short"
    }

    // ── Validation / ordering ─────────────────────────────────────────────

    fun validate(plan: ExecutionPlan): PlanValidation {
        val problems = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        if (plan.request.isBlank()) problems += "The request is empty."
        if (plan.steps.isEmpty()) problems += "The plan has no steps."

        val ids = plan.steps.map { it.id }
        if (ids.size != ids.toSet().size) problems += "Duplicate step ids in plan."
        val known = ids.toSet()
        for (step in plan.steps) {
            val unknown = step.dependsOn.filter { it !in known }
            if (unknown.isNotEmpty()) {
                problems += "Step \"${step.title}\" depends on unknown step(s): " +
                    unknown.joinToString()
            }
            if (step.id in step.dependsOn) {
                problems += "Step \"${step.title}\" depends on itself."
            }
            if (step.isConsequential &&
                !SpecialistRegistry.specialist(step.specialist).mayActConsequentially
            ) {
                problems += "Step \"${step.title}\" is consequential but " +
                    "${step.specialist} may not act consequentially."
            }
            if (step.isBlocked) {
                warnings += "Step \"${step.title}\": ${step.blockedReason}"
            }
        }
        if (topologicalOrder(plan) == null && plan.steps.isNotEmpty()) {
            problems += "The plan has a dependency cycle and cannot run in order."
        }
        return PlanValidation(problems, warnings)
    }

    /**
     * Steps in a runnable order (dependencies first, stable for ties), or
     * null when the dependency graph has a cycle.
     */
    fun topologicalOrder(plan: ExecutionPlan): List<PlanStep>? {
        val byId = plan.steps.associateBy { it.id }
        val done = mutableSetOf<String>()
        val order = mutableListOf<PlanStep>()
        var progressed = true
        while (order.size < plan.steps.size && progressed) {
            progressed = false
            for (step in plan.steps) {
                if (step.id in done) continue
                if (step.dependsOn.all { it in done || it !in byId }) {
                    order += step
                    done += step.id
                    progressed = true
                }
            }
        }
        return if (order.size == plan.steps.size) order else null
    }

    /** Steps whose dependencies all Completed and that have not run yet. */
    fun readySteps(plan: ExecutionPlan): List<PlanStep> {
        val completed = plan.steps
            .filter { it.state == StepState.Completed }
            .map { it.id }
            .toSet()
        return plan.steps.filter { step ->
            step.state == StepState.Planned &&
                step.dependsOn.all { it in completed }
        }
    }
}
