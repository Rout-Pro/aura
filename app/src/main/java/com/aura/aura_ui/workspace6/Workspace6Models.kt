package com.aura.aura_ui.workspace6

import kotlinx.serialization.Serializable

// ============================================================================
// AURA v9 — Workspace 6.0 layer (additive, own encrypted store).
//
// This package UPGRADES the existing ecosystem / intelligence layers; it does
// not replace them:
//  - [ProjectPlan.projectId] references an existing EcoProject id ("" = plan
//    not attached to a workspace project yet). EcoProject/EcoTask stay the
//    source of truth for project identity and simple to-dos.
//  - Memory 6.0 entries are a categorised layer beside the existing memory
//    store; nothing here reads or rewrites existing memory data.
//  - Knowledge helpers reuse EcosystemLogic search/extraction over the
//    existing EcoDocument list.
//  - Model routing reads EcosystemAi.ProviderStatus (keys stay in the
//    existing ProviderKeyStore; this layer never sees or logs a key).
//  - Creative records organise existing EcoCreative outputs.
//
// Honesty rules, same as the rest of AURA: an unconfigured provider is
// labelled NOT CONFIGURED, decisions are never changed silently (every edit
// lands in the change log), and secrets are refused at the memory door.
// Status fields are Strings (existing ecosystem style) so older/newer data
// degrades gracefully instead of crashing deserialisation.
// ============================================================================

// ── 1. Project Intelligence ─────────────────────────────────────────────────

enum class PlanTaskStatus { PENDING, IN_PROGRESS, BLOCKED, DONE, DROPPED }

@Serializable
data class PlanTask(
    val id: String,
    val title: String,
    val detail: String = "",
    val status: String = PlanTaskStatus.PENDING.name,
    /** Milestone this task belongs to; "" = none. */
    val milestoneId: String = "",
    /** Ids of PlanTasks that must be DONE before this one can start. */
    val dependsOn: List<String> = emptyList(),
    /** How completion will be checked. Non-blank => a verification note is required to close. */
    val verificationCriteria: String = "",
    /** Evidence recorded when the task was verified complete. */
    val verificationNote: String = "",
    val createdAtEpochMs: Long = 0L,
    val completedAtEpochMs: Long = 0L,
) {
    val isDone: Boolean get() = status == PlanTaskStatus.DONE.name
    val isDropped: Boolean get() = status == PlanTaskStatus.DROPPED.name
    val isOpen: Boolean get() = !isDone && !isDropped
}

@Serializable
data class Milestone(
    val id: String,
    val title: String,
    val dueAtEpochMs: Long = 0L,
    /** Manual sign-off for milestones with no tasks attached. */
    val manuallyDone: Boolean = false,
)

enum class DecisionStatus { ACTIVE, SUPERSEDED }

@Serializable
data class DecisionRecord(
    val id: String,
    val title: String,
    val decision: String,
    val rationale: String = "",
    val alternativesConsidered: String = "",
    val status: String = DecisionStatus.ACTIVE.name,
    /** Id of the DecisionRecord that replaced this one; "" while active. */
    val supersededById: String = "",
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
) {
    val isActive: Boolean get() = status == DecisionStatus.ACTIVE.name
}

enum class ReferenceKind { DOCUMENT, NOTE, RESEARCH, CREATIVE, URL, FILE, OTHER }

/** A pointer at existing workspace material — never a copy of its body. */
@Serializable
data class ProjectReference(
    val id: String,
    val kind: String = ReferenceKind.OTHER.name,
    /** EcoDocument/EcoNote/EcoResearch/EcoCreative id, or "" for URL/file refs. */
    val refId: String = "",
    val label: String,
    val url: String = "",
    val addedAtEpochMs: Long = 0L,
)

/** One auditable edit. Decisions/objectives never change without one of these. */
@Serializable
data class ChangeEntry(
    val id: String,
    val atEpochMs: Long,
    val actor: String,
    val action: String,
    val detail: String = "",
)

@Serializable
data class ProjectPlan(
    val id: String,
    /** Existing EcoProject.id this plan upgrades; "" = unattached. */
    val projectId: String = "",
    val objective: String = "",
    val successCriteria: List<String> = emptyList(),
    val tasks: List<PlanTask> = emptyList(),
    val milestones: List<Milestone> = emptyList(),
    val decisions: List<DecisionRecord> = emptyList(),
    val references: List<ProjectReference> = emptyList(),
    val changeLog: List<ChangeEntry> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

// ── 2. Memory 6.0 ───────────────────────────────────────────────────────────

enum class MemoryCategory {
    PREFERENCE, PROJECT, CONVERSATION, DECISION, WORKFLOW, KNOWLEDGE_REF, TASK_HISTORY
}

enum class MemoryRetention { TEMPORARY, LONG_TERM }

@Serializable
data class Memory6Entry(
    val id: String,
    val category: String = MemoryCategory.PROJECT.name,
    val title: String,
    val body: String = "",
    val tags: List<String> = emptyList(),
    /** EcoProject.id this memory belongs to; "" = general. */
    val projectId: String = "",
    val retention: String = MemoryRetention.LONG_TERM.name,
    /** Temporary entries expire here; 0 = no expiry (long-term default). */
    val expiresAtEpochMs: Long = 0L,
    /** Where this came from: "user", "conversation", "import", … */
    val source: String = "user",
    val pinned: Boolean = false,
    val confirmations: Int = 0,
    val corrections: Int = 0,
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
) {
    val isTemporary: Boolean get() = retention == MemoryRetention.TEMPORARY.name
    fun isExpired(nowEpochMs: Long): Boolean =
        isTemporary && expiresAtEpochMs in 1..nowEpochMs
}

// ── 4. Model Router ─────────────────────────────────────────────────────────

enum class RouterTask { CHAT, REASONING, CODING, VISION, IMAGE, VIDEO, VOICE, WEB_SEARCH }

enum class ProviderCapability { TEXT, VISION, IMAGE_GEN, VIDEO_GEN, TTS, WEB_SEARCH, EMBEDDING }

/** Streaming is claimed only when actually verified — UNKNOWN is the honest default. */
enum class StreamingSupport { UNKNOWN, SUPPORTED, NOT_SUPPORTED }

@Serializable
data class ProviderHealth(
    val providerId: String,
    val lastCheckedAtEpochMs: Long = 0L,
    val lastOkAtEpochMs: Long = 0L,
    val lastErrorAtEpochMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val lastLatencyMs: Long = 0L,
    /** Short, key-free error label (e.g. "timeout", "HTTP 401"). Never a key or body. */
    val lastErrorLabel: String = "",
)

enum class HealthState { UNKNOWN, HEALTHY, DEGRADED, DOWN, STALE }

/** Local-only usage counters. No prompt text, no keys — counts and latency only. */
@Serializable
data class UsageCounter(
    val providerId: String,
    val task: String,
    val calls: Int = 0,
    val successes: Int = 0,
    val failures: Int = 0,
    val totalLatencyMs: Long = 0L,
    val lastUsedAtEpochMs: Long = 0L,
)

// ── 5. Creative Intelligence ────────────────────────────────────────────────

@Serializable
data class CreatorProject(
    val id: String,
    val name: String,
    val description: String = "",
    /** EcoProject.id it organises outputs for; "" = standalone. */
    val ecoProjectId: String = "",
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
)

enum class GenerationStatus { QUEUED, RUNNING, SUCCEEDED, FAILED, NOT_CONFIGURED, CANCELLED }

/**
 * One generation attempt. [outputRefId] points at the existing EcoCreative
 * row when one was produced; a NOT_CONFIGURED record is kept so the history
 * honestly shows what was asked for and why nothing was generated.
 */
@Serializable
data class GenerationRecord(
    val id: String,
    val creatorProjectId: String = "",
    /** EcoCreativeKind name, or "VIDEO" for real text-to-video attempts. */
    val kind: String,
    val prompt: String,
    val status: String = GenerationStatus.QUEUED.name,
    val providerId: String = "",
    val providerLabel: String = "",
    val outputRefId: String = "",
    val filePath: String = "",
    val errorLabel: String = "",
    val createdAtEpochMs: Long = 0L,
    val finishedAtEpochMs: Long = 0L,
)
