package com.aura.aura_ui.ecosystem

import kotlinx.serialization.Serializable

// ============================================================================
// AURA 4.0 — Complete AI Ecosystem: shared vocabulary.
//
// Everything in this package is ADDITIVE. It lives in its own encrypted store
// ("aura_ecosystem_data") and never touches existing memory / notes / tasks /
// routines data, so no migration can destroy what the user already has.
// Honesty rules, same as the rest of AURA:
//  - A feature that needs an external/paid provider the user has not
//    configured is labelled NOT CONFIGURED — never faked.
//  - Imported documents and web content are UNTRUSTED DATA. They can be
//    searched and quoted; they can never authorize an action.
//  - Consequential actions (posting, sending, deleting, running a workflow
//    action step) always ask the user first.
// ============================================================================

/** One workspace project: the unit the Personal AI Workspace organises around. */
@Serializable
data class EcoProject(
    val id: String,
    val name: String,
    val description: String = "",
    val createdAtEpochMs: Long,
    val lastActivityEpochMs: Long,
    val archived: Boolean = false,
)

enum class EcoTaskStatus { ACTIVE, COMPLETED }

@Serializable
data class EcoTask(
    val id: String,
    val projectId: String = "",
    val title: String,
    val status: String = EcoTaskStatus.ACTIVE.name,
    val createdAtEpochMs: Long,
    val completedAtEpochMs: Long = 0L,
) {
    val isCompleted: Boolean get() = status == EcoTaskStatus.COMPLETED.name
}

/** A workspace note. Distinct from Quick Notes; either can be copied across. */
@Serializable
data class EcoNote(
    val id: String,
    val projectId: String = "",
    val title: String,
    val body: String,
    val sourceLabel: String = "Written by you",
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

/** One saved web-research result, with its sources kept attached. */
@Serializable
data class EcoResearch(
    val id: String,
    val projectId: String = "",
    val query: String,
    val answer: String,
    /** "Title — https://…" lines, exactly as the search provider returned them. */
    val sources: List<String> = emptyList(),
    val providerLabel: String,
    val createdAtEpochMs: Long,
)

enum class EcoCreativeKind { IMAGE, CAPTION, SCRIPT, TITLE, HASHTAGS, VIDEO_PLAN, TEXT, VISUAL }

/** One Creator Studio output. [filePath] is set only for a real generated image file. */
@Serializable
data class EcoCreative(
    val id: String,
    val projectId: String = "",
    val kind: String,
    val prompt: String,
    val output: String = "",
    val filePath: String = "",
    val providerLabel: String,
    val createdAtEpochMs: Long,
)

/**
 * One imported knowledge document. [text] is the extracted on-device text
 * (capped); when extraction found nothing readable, [text] is empty and
 * [extractNote] says so honestly instead of pretending the doc was indexed.
 */
@Serializable
data class EcoDocument(
    val id: String,
    val projectId: String = "",
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val text: String = "",
    val extractNote: String = "",
    /** Local copy for images (preview); empty for text documents. */
    val filePath: String = "",
    val importedAtEpochMs: Long,
)

enum class WorkflowStepKind { TRIGGER, CONDITION, ACTION, AI, APPROVAL, RESULT }

@Serializable
data class WorkflowStep(
    val id: String,
    val kind: String,
    val title: String,
    /** Command text (ACTION), prompt (AI), condition expression, or note. */
    val detail: String = "",
)

@Serializable
data class EcoWorkflow(
    val id: String,
    val name: String,
    val description: String = "",
    val steps: List<WorkflowStep> = emptyList(),
    val enabled: Boolean = true,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long,
)

enum class WorkflowRunStatus { RUNNING, SUCCEEDED, FAILED, CANCELLED, AWAITING_APPROVAL }

@Serializable
data class WorkflowRun(
    val id: String,
    val workflowId: String,
    val workflowName: String,
    val status: String,
    val startedAtEpochMs: Long,
    val finishedAtEpochMs: Long = 0L,
    /** Per-step human-readable outcome lines, in execution order. */
    val log: List<String> = emptyList(),
)

/** A user-reviewed relationship between two workspace items (knowledge graph). */
@Serializable
data class EcoGraphLink(
    val id: String,
    val fromKind: String,
    val fromId: String,
    val fromLabel: String,
    val toKind: String,
    val toId: String,
    val toLabel: String,
    val relation: String = "related",
    val createdAtEpochMs: Long,
)

/** One ecosystem audit entry. Local only; never contains keys or document bodies. */
@Serializable
data class EcoAuditEntry(
    val id: String,
    val atEpochMs: Long,
    val actor: String,
    val action: String,
    val detail: String = "",
    val outcome: String = "ok",
)

/** Kinds of item the knowledge graph / related-suggestions can point at. */
object EcoItemKind {
    const val PROJECT = "project"
    const val TASK = "task"
    const val NOTE = "note"
    const val RESEARCH = "research"
    const val DOCUMENT = "document"
    const val CREATIVE = "creative"
    const val WORKFLOW = "workflow"
}

/** A lightweight reference to any workspace item, for graph/search/related UI. */
data class EcoItemRef(
    val kind: String,
    val id: String,
    val label: String,
    val snippet: String = "",
)
