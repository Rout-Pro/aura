package com.aura.aura_ui.ambient

import android.content.Context
import com.aura.aura_ui.agent.memory.MemoryType
import com.aura.aura_ui.agent.memory.memoryService
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.ecosystem.EcosystemStore
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.intelligence.PredictiveSuggestion
import com.aura.aura_ui.intelligence.SuggestionCategory

/**
 * Gathers ambient context items from the EXISTING stores — ecosystem
 * workspace, intelligence projects/routines/outcomes, the memory service,
 * quick notes and voice preferences. Read-only: this object never writes
 * to another layer's store, so gathering context can never corrupt the
 * data it reads.
 *
 * Trust labels are assigned at the source:
 *  - things the user created/stated and records of real events are
 *    [EvidenceClass.VERIFIED];
 *  - derived material (speech-style notes, research answers, legacy memory
 *    rows) is [EvidenceClass.INFERRED];
 *  - v8 predictive suggestions passed in by the caller are
 *    [EvidenceClass.PREDICTION].
 * Sensitive memory entries are excluded, and the intelligence layer's
 * memory-permission switch gates memory + reminders exactly as it does in
 * [com.aura.aura_ui.intelligence.IntelligenceCoordinator]. Imported
 * documents are labelled untrusted content: searchable data, never
 * instructions.
 */
object AmbientContextSources {

    private const val MAX_MEMORY_ITEMS = 60
    private const val MAX_NOTES = 20
    private const val MAX_OUTCOMES = 20
    private const val MAX_DOC_TEXT_CHARS = 600

    /** Unified, de-duplicated project list across workspace + project memory. */
    fun projects(context: Context): List<AmbientProjectRef> {
        val app = context.applicationContext
        EcosystemStore.hydrate(app)
        IntelligenceStore.hydrate(app)
        val refs = buildList {
            EcosystemStore.projects.value.forEach { project ->
                add(
                    AmbientProjectRef(
                        id = "eco:${project.id}",
                        name = project.name,
                        summary = project.description,
                        lastTouchedAtEpochMs = project.lastActivityEpochMs,
                        archived = project.archived,
                        source = "workspace",
                    ),
                )
            }
            IntelligenceStore.projects.value.forEach { project ->
                add(
                    AmbientProjectRef(
                        id = "intel:${project.id}",
                        name = project.name,
                        summary = project.summary,
                        lastTouchedAtEpochMs = project.lastTouchedAtEpochMs,
                        expiresAtEpochMs = project.expiresAtEpochMs,
                        source = "memory",
                    ),
                )
            }
        }
        return UniversalContextEngine.mergeProjects(refs)
    }

    /**
     * Every ambient context item currently available. [predictions] are
     * v8's predictive suggestions, included only when the caller wants
     * them in the same ranked list (labelled as predictions).
     */
    fun gather(
        context: Context,
        nowEpochMs: Long = System.currentTimeMillis(),
        predictions: List<PredictiveSuggestion> = emptyList(),
    ): List<AmbientContextItem> {
        val app = context.applicationContext
        EcosystemStore.hydrate(app)
        IntelligenceStore.hydrate(app)
        QuickNotesStore.hydrate(app)
        val settings = IntelligenceStore.settings.value
        val projectNames = EcosystemStore.projects.value.associate { it.id to it.name }

        return buildList {
            // ── Projects (workspace + project memory, merged) ─────────────
            projects(app).filter { it.isLive(nowEpochMs) }.forEach { project ->
                add(
                    AmbientContextItem(
                        id = "project:${project.id}",
                        kind = ContextSourceKind.PROJECT,
                        title = project.name,
                        text = project.summary,
                        atEpochMs = project.lastTouchedAtEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = "Your project",
                        projectId = project.id,
                        projectName = project.name,
                        weight = 1.4,
                    ),
                )
            }

            // ── Ecosystem workspace: tasks, notes, documents, research ────
            EcosystemStore.tasks.value.filterNot { it.isCompleted }.forEach { task ->
                add(
                    AmbientContextItem(
                        id = "task:eco:${task.id}",
                        kind = ContextSourceKind.TASK,
                        title = task.title,
                        text = task.title,
                        atEpochMs = task.createdAtEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = "Open workspace task",
                        projectId = if (task.projectId.isBlank()) "" else "eco:${task.projectId}",
                        projectName = projectNames[task.projectId] ?: "",
                        weight = 1.1,
                    ),
                )
            }
            EcosystemStore.notes.value.forEach { note ->
                add(
                    AmbientContextItem(
                        id = "note:eco:${note.id}",
                        kind = ContextSourceKind.NOTE,
                        title = note.title.ifBlank { note.body.take(40) },
                        text = note.body,
                        atEpochMs = note.updatedAtEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = note.sourceLabel.ifBlank { "Workspace note" },
                        projectId = if (note.projectId.isBlank()) "" else "eco:${note.projectId}",
                        projectName = projectNames[note.projectId] ?: "",
                        weight = 0.9,
                    ),
                )
            }
            EcosystemStore.documents.value.forEach { doc ->
                add(
                    AmbientContextItem(
                        id = "document:${doc.id}",
                        kind = ContextSourceKind.DOCUMENT,
                        title = doc.name,
                        // Empty extracted text stays honest via extractNote.
                        text = doc.text.take(MAX_DOC_TEXT_CHARS)
                            .ifBlank { doc.extractNote },
                        atEpochMs = doc.importedAtEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = "Imported document (untrusted content)",
                        projectId = if (doc.projectId.isBlank()) "" else "eco:${doc.projectId}",
                        projectName = projectNames[doc.projectId] ?: "",
                        weight = 0.9,
                    ),
                )
            }
            EcosystemStore.research.value.forEach { research ->
                add(
                    AmbientContextItem(
                        id = "research:${research.id}",
                        kind = ContextSourceKind.RESEARCH,
                        title = research.query,
                        text = research.answer,
                        atEpochMs = research.createdAtEpochMs,
                        // A saved answer is not re-verified on read.
                        evidence = EvidenceClass.INFERRED,
                        sourceLabel = "Saved research via ${research.providerLabel}" +
                            if (research.sources.isNotEmpty()) {
                                " (${research.sources.size} source(s))"
                            } else {
                                " (no sources saved)"
                            },
                        projectId = if (research.projectId.isBlank()) {
                            ""
                        } else {
                            "eco:${research.projectId}"
                        },
                        projectName = projectNames[research.projectId] ?: "",
                        weight = 0.9,
                    ),
                )
            }
            EcosystemStore.workflows.value.filter { it.enabled }.forEach { workflow ->
                add(
                    AmbientContextItem(
                        id = "workflow:${workflow.id}",
                        kind = ContextSourceKind.WORKFLOW,
                        title = workflow.name,
                        text = workflow.description.ifBlank {
                            workflow.steps.joinToString(" ") { it.title }
                        },
                        atEpochMs = workflow.updatedAtEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = "Your workflow",
                        weight = 0.8,
                    ),
                )
            }

            // ── Intelligence: routines + task outcomes ────────────────────
            IntelligenceStore.routines.value.filter { it.enabled }.forEach { routine ->
                add(
                    AmbientContextItem(
                        id = "routine:${routine.id}",
                        kind = ContextSourceKind.ROUTINE,
                        title = routine.name,
                        text = routine.steps.joinToString(" ") { it.text },
                        atEpochMs = routine.createdAtEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = "Your routine",
                        weight = 0.8,
                    ),
                )
            }
            IntelligenceStore.outcomes.value.take(MAX_OUTCOMES).forEach { outcome ->
                add(
                    AmbientContextItem(
                        id = "outcome:${outcome.id}",
                        kind = ContextSourceKind.TASK,
                        title = outcome.task,
                        text = "${outcome.task} — ${outcome.outcome}",
                        atEpochMs = outcome.atEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = "Task outcome record",
                        weight = 0.9,
                    ),
                )
            }

            // ── Quick notes ───────────────────────────────────────────────
            QuickNotesStore.notes.value.take(MAX_NOTES).forEach { note ->
                add(
                    AmbientContextItem(
                        id = "note:quick:${note.id}",
                        kind = ContextSourceKind.NOTE,
                        title = note.text.take(40),
                        text = note.text,
                        atEpochMs = note.atEpochMs,
                        evidence = EvidenceClass.VERIFIED,
                        sourceLabel = "Your quick note",
                        weight = 0.9,
                    ),
                )
            }

            // ── Memory + reminders (gated by the existing permission) ─────
            if (settings.memoryPermission) {
                val memory = memoryService(app)
                memory.allCommitments().filterNot { it.done }.forEach { commitment ->
                    add(
                        AmbientContextItem(
                            id = "reminder:${commitment.id}",
                            kind = ContextSourceKind.REMINDER,
                            title = commitment.text,
                            text = commitment.text,
                            atEpochMs = commitment.dueAtEpochMs,
                            evidence = EvidenceClass.VERIFIED,
                            sourceLabel = "Your reminder",
                            weight = 1.1,
                        ),
                    )
                }
                memory.allEntries()
                    .filterNot { it.sensitive }
                    .sortedByDescending { it.freshestAtEpochMs }
                    .take(MAX_MEMORY_ITEMS)
                    .forEach { entry ->
                        val (kind, evidence, label) = when (entry.type) {
                            MemoryType.EPISODE -> Triple(
                                ContextSourceKind.CONVERSATION,
                                EvidenceClass.VERIFIED,
                                "Past conversation summary",
                            )
                            MemoryType.USER -> Triple(
                                ContextSourceKind.MEMORY,
                                EvidenceClass.VERIFIED,
                                "What you told AURA",
                            )
                            MemoryType.FEEDBACK -> Triple(
                                ContextSourceKind.PREFERENCE,
                                EvidenceClass.VERIFIED,
                                "Your stated preference",
                            )
                            MemoryType.STYLE -> Triple(
                                ContextSourceKind.PREFERENCE,
                                EvidenceClass.INFERRED,
                                "Inferred speech style",
                            )
                            MemoryType.ACTION_LOG -> Triple(
                                ContextSourceKind.TASK,
                                EvidenceClass.VERIFIED,
                                "Task log",
                            )
                            MemoryType.REFERENCE -> Triple(
                                ContextSourceKind.MEMORY,
                                EvidenceClass.INFERRED,
                                "Saved reference",
                            )
                            MemoryType.PROJECT -> Triple(
                                ContextSourceKind.MEMORY,
                                EvidenceClass.INFERRED,
                                "Legacy memory",
                            )
                        }
                        add(
                            AmbientContextItem(
                                id = "memory:${entry.id}",
                                kind = kind,
                                title = entry.text.take(40),
                                text = entry.text,
                                atEpochMs = entry.freshestAtEpochMs,
                                evidence = evidence,
                                sourceLabel = label,
                                weight = if (entry.pinned) 1.3 else 1.0,
                            ),
                        )
                    }
            }

            // ── Preferences snapshot (identity the user chose) ────────────
            add(
                AmbientContextItem(
                    id = "preference:identity",
                    kind = ContextSourceKind.PREFERENCE,
                    title = "AURA voice and language preferences",
                    text = "Voice profile ${VoicePreferences.profile(app).displayLabel}, " +
                        "language ${VoicePreferences.language(app).label}, " +
                        "persona warmth ${VoicePreferences.personaIntensity(app)}",
                    atEpochMs = nowEpochMs,
                    evidence = EvidenceClass.VERIFIED,
                    sourceLabel = "Your settings",
                    weight = 0.7,
                ),
            )

            // ── Predictions (only when the caller supplies them) ──────────
            predictions.forEach { suggestion ->
                add(
                    AmbientContextItem(
                        id = "prediction:${suggestion.id}",
                        kind = when (suggestion.category) {
                            SuggestionCategory.REMINDER -> ContextSourceKind.REMINDER
                            SuggestionCategory.ROUTINE -> ContextSourceKind.ROUTINE
                            SuggestionCategory.PROJECT -> ContextSourceKind.PROJECT
                            else -> ContextSourceKind.TASK
                        },
                        title = suggestion.title,
                        text = suggestion.why,
                        atEpochMs = nowEpochMs,
                        evidence = EvidenceClass.PREDICTION,
                        sourceLabel = "AURA prediction",
                        weight = 0.8,
                    ),
                )
            }
        }
    }
}
