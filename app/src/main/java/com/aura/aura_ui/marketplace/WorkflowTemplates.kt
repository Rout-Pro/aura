package com.aura.aura_ui.marketplace

import com.aura.aura_ui.ecosystem.EcoWorkflow
import com.aura.aura_ui.ecosystem.WorkflowStep
import com.aura.aura_ui.ecosystem.WorkflowStepKind
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// ============================================================================
// Workflow templates + JSON export/import (AURA 7.0).
//
// Templates are DATA, not a second engine. Step kinds deliberately reuse the
// ecosystem WorkflowBuilder vocabulary (TRIGGER / CONDITION / ACTION / AI /
// APPROVAL / RESULT) and [toEcoWorkflow] converts a filled template into the
// existing EcoWorkflow model, so the existing WorkflowEngine runs it —
// approval steps and confirmation rules included. Nothing here executes.
//
// Imported JSON is UNTRUSTED DATA: it is validated field by field, unknown
// step kinds and dangling branches are rejected, and an imported template
// still cannot run a consequential step without an approval step in front
// of it (validation enforces that).
// ============================================================================

/** Step kinds — same names as ecosystem WorkflowStepKind, by design. */
@Serializable
enum class TemplateStepKind { TRIGGER, CONDITION, ACTION, AI, APPROVAL, RESULT }

@Serializable
data class TemplateVariable(
    val name: String,
    val label: String,
    val required: Boolean = true,
    val defaultValue: String = "",
    val hint: String = "",
)

/**
 * One template step. [consequential] marks a step that changes things
 * outside AURA (send / post / delete / pay); validation requires an
 * APPROVAL step before it. CONDITION steps branch via [thenStepId] /
 * [elseStepId]; blank means "fall through to the next step".
 */
@Serializable
data class TemplateStep(
    val id: String,
    val kind: TemplateStepKind,
    val title: String,
    /** Command text (ACTION), prompt (AI), condition expression, or note. May use {{variables}}. */
    val detail: String = "",
    val consequential: Boolean = false,
    val thenStepId: String = "",
    val elseStepId: String = "",
)

@Serializable
data class WorkflowTemplate(
    val id: String,
    val name: String,
    val description: String = "",
    val category: String = "",
    val variables: List<TemplateVariable> = emptyList(),
    val steps: List<TemplateStep> = emptyList(),
    val builtIn: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

/** Export envelope: versioned so future formats can be told apart honestly. */
@Serializable
data class WorkflowTemplateExport(
    val kind: String = EXPORT_KIND,
    val schemaVersion: Int = SCHEMA_VERSION,
    val exportedAtEpochMs: Long = 0L,
    val template: WorkflowTemplate,
) {
    companion object {
        const val EXPORT_KIND = "aura.workflow-template"
        const val SCHEMA_VERSION = 1
    }
}

object WorkflowTemplates {

    const val MAX_STEPS = 50
    const val MAX_VARIABLES = 20
    const val MAX_IMPORT_CHARS = 200_000

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val variablePattern = Regex("\\{\\{\\s*([A-Za-z0-9_]+)\\s*}}")
    private val variableNamePattern = Regex("[A-Za-z][A-Za-z0-9_]*")

    // ── Built-in templates ───────────────────────────────────────────────────

    val builtIns: List<WorkflowTemplate> = listOf(
        WorkflowTemplate(
            id = "tpl-research",
            name = "Research a topic",
            description = "Search, read the sources, and save a cited summary.",
            category = "Research",
            variables = listOf(
                TemplateVariable("topic", "Topic", hint = "What should AURA research?"),
                TemplateVariable("depth", "Depth", required = false, defaultValue = "standard"),
            ),
            steps = listOf(
                TemplateStep("s1", TemplateStepKind.TRIGGER, "Start manually", "Run when you tap Run."),
                TemplateStep(
                    "s2", TemplateStepKind.AI, "Search and summarise",
                    "Research {{topic}} at {{depth}} depth. Keep sources attached; " +
                        "say clearly what could not be verified.",
                ),
                TemplateStep(
                    "s3", TemplateStepKind.CONDITION, "Sources found?",
                    "At least one real source was returned.",
                    thenStepId = "s4", elseStepId = "s5",
                ),
                TemplateStep("s4", TemplateStepKind.RESULT, "Save cited summary", "Save to workspace research."),
                TemplateStep(
                    "s5", TemplateStepKind.RESULT, "Report honestly",
                    "No sources found — report that instead of guessing.",
                ),
            ),
            builtIn = true,
        ),
        WorkflowTemplate(
            id = "tpl-content-plan",
            name = "Content plan",
            description = "A week of content ideas, drafted for your approval.",
            category = "Creative",
            variables = listOf(
                TemplateVariable("niche", "Niche / topic"),
                TemplateVariable("days", "Days", required = false, defaultValue = "7"),
            ),
            steps = listOf(
                TemplateStep("s1", TemplateStepKind.TRIGGER, "Start manually", "Run when you tap Run."),
                TemplateStep(
                    "s2", TemplateStepKind.AI, "Draft the plan",
                    "Create a {{days}}-day content plan for {{niche}}: hook, format, caption draft.",
                ),
                TemplateStep(
                    "s3", TemplateStepKind.APPROVAL, "You approve the plan",
                    "Nothing is posted or scheduled until you approve.",
                ),
                TemplateStep("s4", TemplateStepKind.RESULT, "Save approved plan", "Save as a workspace note."),
            ),
            builtIn = true,
        ),
        WorkflowTemplate(
            id = "tpl-document-summary",
            name = "Document summary",
            description = "Summarise one imported document, faithfully.",
            category = "Documents",
            variables = listOf(
                TemplateVariable("document", "Document name"),
                TemplateVariable("focus", "Focus", required = false, defaultValue = "key points"),
            ),
            steps = listOf(
                TemplateStep("s1", TemplateStepKind.TRIGGER, "Start manually", "Run when you tap Run."),
                TemplateStep(
                    "s2", TemplateStepKind.AI, "Summarise",
                    "Summarise {{document}} focusing on {{focus}}. " +
                        "If something is not in the document, say so — do not invent it.",
                ),
                TemplateStep("s3", TemplateStepKind.RESULT, "Save summary", "Save beside the document."),
            ),
            builtIn = true,
        ),
        WorkflowTemplate(
            id = "tpl-project-report",
            name = "Project report",
            description = "Status report from real project and task state.",
            category = "Project Management",
            variables = listOf(
                TemplateVariable("project", "Project name"),
            ),
            steps = listOf(
                TemplateStep("s1", TemplateStepKind.TRIGGER, "Start manually", "Run when you tap Run."),
                TemplateStep(
                    "s2", TemplateStepKind.AI, "Build report",
                    "Report on {{project}} from its real tasks and milestones. " +
                        "Progress comes from finished work only — no invented percentages.",
                ),
                TemplateStep(
                    "s3", TemplateStepKind.APPROVAL, "You review before sharing",
                    "The report is a draft until you approve it.",
                ),
                TemplateStep("s4", TemplateStepKind.RESULT, "Save report", "Save to the project."),
            ),
            builtIn = true,
        ),
    )

    fun builtInById(id: String): WorkflowTemplate? = builtIns.firstOrNull { it.id == id }

    // ── Validation (pure) ────────────────────────────────────────────────────

    fun validate(template: WorkflowTemplate): ValidationResult {
        val errors = mutableListOf<String>()
        if (template.id.isBlank()) errors += "Template id is missing."
        if (template.name.isBlank()) errors += "Template name is missing."
        if (template.steps.isEmpty()) errors += "Template has no steps."
        if (template.steps.size > MAX_STEPS) errors += "Template has more than $MAX_STEPS steps."
        if (template.variables.size > MAX_VARIABLES) {
            errors += "Template has more than $MAX_VARIABLES variables."
        }

        val stepIds = template.steps.map { it.id }
        if (stepIds.any { it.isBlank() }) errors += "Every step needs an id."
        if (stepIds.size != stepIds.toSet().size) errors += "Step ids must be unique."
        val idSet = stepIds.toSet()

        val variableNames = template.variables.map { it.name }
        if (variableNames.size != variableNames.toSet().size) {
            errors += "Variable names must be unique."
        }
        template.variables.forEach { variable ->
            if (!variableNamePattern.matches(variable.name)) {
                errors += "Variable name '${variable.name}' is not a valid name."
            }
        }

        var approvalSeen = false
        template.steps.forEach { step ->
            if (step.title.isBlank()) errors += "Step '${step.id}' has no title."
            if (step.kind == TemplateStepKind.APPROVAL) approvalSeen = true
            if (step.consequential && !approvalSeen) {
                errors += "Step '${step.title}' is consequential but has no approval step before it."
            }
            listOf(step.thenStepId, step.elseStepId).forEach { target ->
                if (target.isNotBlank() && target !in idSet) {
                    errors += "Step '${step.title}' branches to unknown step '$target'."
                }
                if (target == step.id) {
                    errors += "Step '${step.title}' branches to itself."
                }
            }
            if (step.kind != TemplateStepKind.CONDITION &&
                (step.thenStepId.isNotBlank() || step.elseStepId.isNotBlank())
            ) {
                errors += "Only CONDITION steps can branch ('${step.title}')."
            }
            // Every {{variable}} used must be declared.
            variablePattern.findAll(step.detail).forEach { match ->
                val used = match.groupValues[1]
                if (used !in variableNames) {
                    errors += "Step '${step.title}' uses undeclared variable '{{$used}}'."
                }
            }
        }
        return ValidationResult(errors)
    }

    /** Fill {{variables}} with values (defaults for optional ones). */
    fun fillVariables(
        template: WorkflowTemplate,
        values: Map<String, String>,
    ): Pair<WorkflowTemplate, ValidationResult> {
        val errors = mutableListOf<String>()
        val resolved = mutableMapOf<String, String>()
        template.variables.forEach { variable ->
            val value = values[variable.name]?.trim().orEmpty()
                .ifBlank { variable.defaultValue }
            if (variable.required && value.isBlank()) {
                errors += "Variable '${variable.label}' is required."
            }
            resolved[variable.name] = value
        }
        if (errors.isNotEmpty()) return template to ValidationResult(errors)
        val filled = template.copy(
            steps = template.steps.map { step ->
                step.copy(
                    detail = variablePattern.replace(step.detail) { match ->
                        resolved[match.groupValues[1]] ?: match.value
                    },
                )
            },
        )
        return filled to ValidationResult.Ok
    }

    // ── Export / import (pure) ───────────────────────────────────────────────

    fun exportJson(template: WorkflowTemplate, nowEpochMs: Long): String =
        json.encodeToString(
            WorkflowTemplateExport.serializer(),
            WorkflowTemplateExport(exportedAtEpochMs = nowEpochMs, template = template),
        )

    /**
     * Parse and validate an imported template. Returns the template only
     * when the envelope kind/schema match and [validate] passes; otherwise
     * null plus the reasons. Imported templates are never marked built-in.
     */
    fun importJson(text: String): Pair<WorkflowTemplate?, ValidationResult> {
        if (text.length > MAX_IMPORT_CHARS) {
            return null to ValidationResult.of("Import is too large.")
        }
        val envelope = runCatching {
            json.decodeFromString(WorkflowTemplateExport.serializer(), text)
        }.getOrNull() ?: return null to ValidationResult.of(
            "That is not a valid AURA workflow-template JSON. Nothing was imported.",
        )
        if (envelope.kind != WorkflowTemplateExport.EXPORT_KIND) {
            return null to ValidationResult.of(
                "That file is not an AURA workflow template (kind '${envelope.kind}').",
            )
        }
        if (envelope.schemaVersion != WorkflowTemplateExport.SCHEMA_VERSION) {
            return null to ValidationResult.of(
                "Unsupported template schema version ${envelope.schemaVersion}.",
            )
        }
        val template = envelope.template.copy(builtIn = false)
        val validation = validate(template)
        return if (validation.isValid) template to validation else null to validation
    }

    // ── Compatibility with the existing ecosystem workflow model ────────────

    /**
     * Convert a (filled) template into the existing [EcoWorkflow] so the
     * existing WorkflowEngine / WorkflowBuilder can run and edit it.
     * Branch targets are preserved in the step detail note because the
     * ecosystem model is a linear step list; the engine's approval and
     * confirmation behaviour is unchanged.
     */
    fun toEcoWorkflow(
        template: WorkflowTemplate,
        workflowId: String,
        nowEpochMs: Long,
    ): EcoWorkflow = EcoWorkflow(
        id = workflowId,
        name = template.name,
        description = template.description,
        steps = template.steps.map { step ->
            val branchNote = when {
                step.thenStepId.isNotBlank() || step.elseStepId.isNotBlank() ->
                    " [branch: yes → ${step.thenStepId.ifBlank { "next" }}, " +
                        "no → ${step.elseStepId.ifBlank { "next" }}]"
                else -> ""
            }
            WorkflowStep(
                id = step.id,
                kind = WorkflowStepKind.valueOf(step.kind.name).name,
                title = step.title,
                detail = step.detail + branchNote,
            )
        },
        enabled = true,
        createdAtEpochMs = nowEpochMs,
        updatedAtEpochMs = nowEpochMs,
    )
}
