package com.aura.aura_ui.workspace6

import com.aura.aura_ui.ecosystem.EcoCreative
import com.aura.aura_ui.ecosystem.EcoCreativeKind
import com.aura.aura_ui.ecosystem.EcosystemAi
import java.util.UUID

/**
 * Creative Intelligence helpers: creator-project organisation, generation
 * status/history, and honest provider availability over the existing
 * Creator Studio data ([EcoCreative] rows + [EcosystemAi] provider status).
 *
 * The honesty line that matters here: a VIDEO_PLAN is text (script/scenes)
 * and works with any text provider; real text-to-VIDEO needs a video
 * provider, and while none is configured it is labelled NOT CONFIGURED —
 * a plan is never presented as a generated video.
 */
object CreativeIntelligence6 {

    /** Kind string for real text-to-video attempts (not an EcoCreativeKind). */
    const val KIND_VIDEO = "VIDEO"

    fun newCreatorProject(
        name: String,
        description: String = "",
        ecoProjectId: String = "",
        nowEpochMs: Long,
    ): CreatorProject? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        return CreatorProject(
            id = UUID.randomUUID().toString(),
            name = clean,
            description = description.trim(),
            ecoProjectId = ecoProjectId,
            createdAtEpochMs = nowEpochMs,
            updatedAtEpochMs = nowEpochMs,
        )
    }

    // ── Organisation over existing EcoCreative rows ─────────────────────────

    data class ProjectShelf(
        /** EcoProject.id the outputs belong to; "" = unfiled. */
        val ecoProjectId: String,
        val items: List<EcoCreative>,
        val byKind: Map<String, Int>,
        val latestAtEpochMs: Long,
    )

    /** Group existing creative outputs into per-project shelves, newest first. */
    fun organise(creatives: List<EcoCreative>): List<ProjectShelf> =
        creatives.groupBy { it.projectId }
            .map { (projectId, items) ->
                ProjectShelf(
                    ecoProjectId = projectId,
                    items = items.sortedByDescending { it.createdAtEpochMs },
                    byKind = items.groupingBy { it.kind }.eachCount(),
                    latestAtEpochMs = items.maxOfOrNull { it.createdAtEpochMs } ?: 0L,
                )
            }
            .sortedByDescending { it.latestAtEpochMs }

    /** Outputs belonging to one creator project (via its linked EcoProject). */
    fun itemsFor(
        project: CreatorProject,
        creatives: List<EcoCreative>,
    ): List<EcoCreative> =
        creatives.filter { it.projectId == project.ecoProjectId }
            .sortedByDescending { it.createdAtEpochMs }

    fun searchCreatives(query: String, creatives: List<EcoCreative>): List<EcoCreative> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return creatives.sortedByDescending { it.createdAtEpochMs }
        return creatives.filter {
            q in it.prompt.lowercase() || q in it.output.lowercase() ||
                q in it.kind.lowercase()
        }.sortedByDescending { it.createdAtEpochMs }
    }

    // ── Generation history / status ─────────────────────────────────────────

    /** Wrap an existing EcoCreative row as a finished generation record. */
    fun fromEcoCreative(item: EcoCreative, creatorProjectId: String = ""): GenerationRecord =
        GenerationRecord(
            id = UUID.randomUUID().toString(),
            creatorProjectId = creatorProjectId,
            kind = item.kind,
            prompt = item.prompt,
            status = GenerationStatus.SUCCEEDED.name,
            providerLabel = item.providerLabel,
            outputRefId = item.id,
            filePath = item.filePath,
            createdAtEpochMs = item.createdAtEpochMs,
            finishedAtEpochMs = item.createdAtEpochMs,
        )

    fun history(
        records: List<GenerationRecord>,
        creatorProjectId: String? = null,
        limit: Int = 50,
    ): List<GenerationRecord> =
        records.filter { creatorProjectId == null || it.creatorProjectId == creatorProjectId }
            .sortedByDescending { it.createdAtEpochMs }
            .take(limit)

    fun statusCounts(records: List<GenerationRecord>): Map<String, Int> =
        records.groupingBy { it.status }.eachCount()

    /** Transition a record; terminal states cannot be reopened silently. */
    fun transition(
        record: GenerationRecord,
        newStatus: GenerationStatus,
        errorLabel: String = "",
        outputRefId: String = record.outputRefId,
        filePath: String = record.filePath,
        nowEpochMs: Long,
    ): GenerationRecord? {
        val terminal = setOf(
            GenerationStatus.SUCCEEDED.name,
            GenerationStatus.FAILED.name,
            GenerationStatus.NOT_CONFIGURED.name,
            GenerationStatus.CANCELLED.name,
        )
        if (record.status in terminal) return null
        val finished = newStatus.name in terminal
        return record.copy(
            status = newStatus.name,
            errorLabel = errorLabel.take(160),
            outputRefId = outputRefId,
            filePath = filePath,
            finishedAtEpochMs = if (finished) nowEpochMs else record.finishedAtEpochMs,
        )
    }

    // ── Honest provider availability ────────────────────────────────────────

    data class Availability(
        val kind: String,
        val configured: Boolean,
        val label: String,
    )

    /**
     * Can [kind] actually be generated with the currently configured
     * providers? [kind] is an EcoCreativeKind name or [KIND_VIDEO].
     */
    fun availability(
        kind: String,
        statuses: List<EcosystemAi.ProviderStatus>,
    ): Availability {
        fun status(id: String) = statuses.firstOrNull { it.id == id }
        return when (kind) {
            KIND_VIDEO -> {
                val video = status("video-generation")
                if (video?.configured == true) {
                    Availability(kind, true, "Video provider configured: ${video.detail}")
                } else {
                    Availability(
                        kind, false,
                        "NOT CONFIGURED — no video generation provider. " +
                            "A video plan (script + scenes) can be written as text instead.",
                    )
                }
            }
            EcoCreativeKind.IMAGE.name -> {
                val image = status("pollinations-image")
                if (image?.configured == true) {
                    Availability(kind, true, "Image generation via ${image.displayName} — ${image.detail}")
                } else {
                    Availability(kind, false, "NOT CONFIGURED — no image provider available.")
                }
            }
            else -> {
                // Captions, scripts, titles, hashtags, video plans: text work.
                val text = statuses.filter {
                    it.configured && it.capability.contains("AI text", ignoreCase = true)
                }
                if (text.isNotEmpty()) {
                    Availability(
                        kind, true,
                        "Text generation via ${text.joinToString { it.displayName }}.",
                    )
                } else {
                    Availability(
                        kind, false,
                        "NOT CONFIGURED — no AI text provider key is saved yet. " +
                            "Add a free Gemini key in Agent → Brain.",
                    )
                }
            }
        }
    }

    /** Availability for every creative kind plus real video, for a status list UI. */
    fun allAvailability(
        statuses: List<EcosystemAi.ProviderStatus>,
    ): List<Availability> =
        EcoCreativeKind.entries.map { availability(it.name, statuses) } +
            availability(KIND_VIDEO, statuses)

    /**
     * Guard before starting a generation: returns the record to persist.
     * Unconfigured kinds produce a NOT_CONFIGURED history record (honest
     * trail) instead of a fake success.
     */
    fun beginGeneration(
        kind: String,
        prompt: String,
        creatorProjectId: String = "",
        statuses: List<EcosystemAi.ProviderStatus>,
        nowEpochMs: Long,
    ): GenerationRecord {
        val availability = availability(kind, statuses)
        return GenerationRecord(
            id = UUID.randomUUID().toString(),
            creatorProjectId = creatorProjectId,
            kind = kind,
            prompt = prompt.trim(),
            status = if (availability.configured) {
                GenerationStatus.QUEUED.name
            } else {
                GenerationStatus.NOT_CONFIGURED.name
            },
            errorLabel = if (availability.configured) "" else availability.label,
            createdAtEpochMs = nowEpochMs,
            finishedAtEpochMs = if (availability.configured) 0L else nowEpochMs,
        )
    }
}
