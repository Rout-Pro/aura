package com.aura.aura_ui.ambient

/**
 * AURA v9 — Ambient / Universal Context layer: shared vocabulary.
 *
 * This package EXTENDS the v8 intelligence layer and the ecosystem layer; it
 * does not replace them. [com.aura.aura_ui.intelligence.PersonalContextEngine]
 * still owns tokenisation and the original retrieval scoring primitives,
 * [com.aura.aura_ui.intelligence.SuggestionEngine] still owns predictive
 * suggestions, and the existing stores (memory, ecosystem, intelligence,
 * quick notes, voice preferences) stay the single source of truth. Ambient
 * adds what v8 did not have:
 *  - one relevance-scored retrieval across ALL of those stores, with every
 *    item labelled by how much it may be trusted ([EvidenceClass]);
 *  - "continue the same project" resolution that never mixes unrelated
 *    projects and honestly says "none" instead of guessing;
 *  - user-selected presence (never inferred by surveillance);
 *  - one Personal AI Identity settings model over the existing persona/voice
 *    settings;
 *  - contextual assistance suggestions for ecosystem tasks / workflows /
 *    research that v8's engine does not see;
 *  - user-defined environment scenes over existing safe phone actions
 *    (smart-home hardware is NOT CONFIGURED and labelled as such);
 *  - verified / stale / unverified labelling for live information.
 *
 * Honesty rules, same as the rest of AURA: nothing is fabricated to fill a
 * gap, imported/document/web content is untrusted data that can never
 * authorize an action, and consequential or physical actions need the
 * user's own confirmation.
 */

/** Where an ambient context item came from. */
enum class ContextSourceKind {
    CONVERSATION, TASK, PROJECT, PREFERENCE, REMINDER,
    ROUTINE, DOCUMENT, MEMORY, NOTE, RESEARCH, WORKFLOW,
}

/**
 * How much an item may be trusted. The label travels with the item into any
 * prompt/UI rendering so a guess is never presented as a fact.
 *
 *  - [VERIFIED]: a record of something that actually happened or that the
 *    user explicitly stated/saved (a reminder they set, a task outcome, a
 *    project they created, a note they wrote).
 *  - [INFERRED]: derived from real data but not stated by the user (speech
 *    style notes, a research answer that has not been re-checked, a legacy
 *    memory row of unknown origin).
 *  - [PREDICTION]: a forward-looking guess (a predictive suggestion). It
 *    may be offered, never asserted.
 */
enum class EvidenceClass(val label: String, val rankFactor: Double) {
    VERIFIED("Verified", 1.0),
    INFERRED("Inferred", 0.8),
    PREDICTION("Prediction", 0.6),
}

/**
 * One retrievable piece of ambient context, gathered from an existing store
 * by [AmbientContextSources]. [projectId] scopes the item to one project
 * ("eco:<id>" / "intel:<id>"); blank means unscoped (memory, preferences).
 * Items from unrelated projects are never mixed into a project-scoped
 * answer — see [UniversalContextEngine.retrieve].
 */
data class AmbientContextItem(
    val id: String,
    val kind: ContextSourceKind,
    val title: String,
    val text: String,
    val atEpochMs: Long,
    val evidence: EvidenceClass,
    /** Human-readable provenance, e.g. "Your reminder", "Imported document". */
    val sourceLabel: String,
    val projectId: String = "",
    val projectName: String = "",
    val weight: Double = 1.0,
)

/**
 * A project as the ambient layer sees it, unified across the ecosystem
 * workspace ([com.aura.aura_ui.ecosystem.EcoProject]) and intelligence
 * project memory ([com.aura.aura_ui.intelligence.ProjectMemory]). The same
 * project saved in both places is merged by name in
 * [UniversalContextEngine.mergeProjects] so "continue" never offers the
 * user two copies of one project as if they were different choices.
 */
data class AmbientProjectRef(
    /** Scoped id: "eco:<id>" or "intel:<id>". */
    val id: String,
    val name: String,
    val summary: String = "",
    val lastTouchedAtEpochMs: Long = 0L,
    val archived: Boolean = false,
    val expiresAtEpochMs: Long = 0L,
    /** "workspace", "memory", or "workspace+memory" after a merge. */
    val source: String = "workspace",
) {
    fun isLive(nowEpochMs: Long): Boolean =
        !archived && (expiresAtEpochMs == 0L || expiresAtEpochMs > nowEpochMs)
}
