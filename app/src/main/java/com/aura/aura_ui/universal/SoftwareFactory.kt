package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Software Factory pipeline model.
 *
 *   IDEA -> REQUIREMENTS -> ARCHITECTURE -> DESIGN -> CODE
 *        -> BUILD -> TEST -> DEBUG -> VERIFY -> EXPORT
 *
 * Honest status per stage: BUILD and TEST cannot run on the phone and are
 * labelled NOT CONFIGURED / "build needs computer/GitHub" until a real
 * external build result is supplied. A build is only ever reported
 * successful when a real artifact/result is recorded — never assumed.
 * File management, version history, rollback and export are modelled as
 * data; actual file IO is the caller's job (workspace layer).
 */

enum class FactoryStage {
    IDEA, REQUIREMENTS, ARCHITECTURE, DESIGN, CODE,
    BUILD, TEST, DEBUG, VERIFY, EXPORT,
}

enum class FactoryProjectType(val displayName: String) {
    ANDROID_APP("Android app"),
    WEBSITE("Website"),
    WEB_APP("Web app"),
    HTML_PAGE("HTML page"),
    UTILITY("Utility / script"),
    AUTOMATION("Automation"),
    DOCUMENTATION("Documentation"),
}

enum class FactoryStageStatus {
    PENDING, IN_PROGRESS, DONE_VERIFIED, DONE_UNVERIFIED,
    FAILED, SKIPPED, NOT_CONFIGURED_ON_PHONE,
}

data class FactoryStageState(
    val stage: FactoryStage,
    val status: FactoryStageStatus = FactoryStageStatus.PENDING,
    val detail: String = "",
) {
    /** Where this stage can really run for a given project type. */
    fun availabilityFor(type: FactoryProjectType): StageAvailability = when (stage) {
        FactoryStage.BUILD, FactoryStage.TEST ->
            if (type == FactoryProjectType.ANDROID_APP) {
                StageAvailability.NEEDS_COMPUTER
            } else {
                // HTML/docs can be "built"/checked on-device; real test
                // runners for web/utility code still need a computer.
                if (stage == FactoryStage.BUILD) StageAvailability.ON_DEVICE
                else StageAvailability.NEEDS_COMPUTER
            }
        FactoryStage.CODE, FactoryStage.DESIGN -> StageAvailability.NEEDS_USER_KEY
        else -> StageAvailability.ON_DEVICE
    }

    fun honestLabel(type: FactoryProjectType): String = when {
        status == FactoryStageStatus.NOT_CONFIGURED_ON_PHONE ->
            "${stage.name}: NOT CONFIGURED on phone — build needs computer/GitHub"
        availabilityFor(type) == StageAvailability.NEEDS_COMPUTER &&
            status == FactoryStageStatus.PENDING ->
            "${stage.name}: needs computer/GitHub (not run on phone)"
        else -> "${stage.name}: ${status.name}"
    }
}

/** One generated/managed file in a factory project. Content lives on disk. */
data class FactoryFile(
    val path: String,
    val language: String = "",
    val sizeBytes: Long = 0L,
    val generatedByAgentId: String = "",
    val lastModifiedEpochMs: Long = 0L,
)

/** One saved version of the project (snapshot metadata, not content). */
data class ProjectVersion(
    val versionLabel: String,
    val summary: String,
    val filePaths: List<String>,
    val createdAtEpochMs: Long = 0L,
    /** True only when this version was really built+verified externally. */
    val buildVerified: Boolean = false,
)

enum class ExportFormat { ZIP_SOURCE, APK_EXTERNAL, HTML_SINGLE_FILE, MARKDOWN_DOCS, JSON_BUNDLE }

data class ExportRecord(
    val format: ExportFormat,
    val destinationLabel: String,
    val atEpochMs: Long = 0L,
    /** Honest note, e.g. "APK built on GitHub Actions, not on phone". */
    val note: String = "",
)

/**
 * A software-factory project. Pure state + transitions; rollback only
 * moves the current-version pointer and records history — it never
 * deletes versions.
 */
data class SoftwareFactoryProject(
    val id: String,
    val name: String,
    val type: FactoryProjectType,
    val idea: String,
    val stages: List<FactoryStageState> = FactoryStage.entries.map { FactoryStageState(it) },
    val files: List<FactoryFile> = emptyList(),
    val versions: List<ProjectVersion> = emptyList(),
    val currentVersionLabel: String = "",
    val exports: List<ExportRecord> = emptyList(),
    val history: List<String> = emptyList(),
) {
    fun stageState(stage: FactoryStage): FactoryStageState? =
        stages.firstOrNull { it.stage == stage }

    fun currentStage(): FactoryStage? = stages.firstOrNull {
        it.status != FactoryStageStatus.DONE_VERIFIED &&
            it.status != FactoryStageStatus.SKIPPED &&
            it.status != FactoryStageStatus.NOT_CONFIGURED_ON_PHONE
    }?.stage

    private fun withStage(
        stage: FactoryStage,
        status: FactoryStageStatus,
        detail: String,
        historyEntry: String,
    ): SoftwareFactoryProject = copy(
        stages = stages.map {
            if (it.stage == stage) it.copy(status = status, detail = detail) else it
        },
        history = history + historyEntry,
    )

    /**
     * Advance a stage. BUILD/TEST for Android can never be marked done
     * from the phone: attempting it records NOT_CONFIGURED_ON_PHONE
     * unless [externalResult] proves a real external build/test ran.
     */
    fun advanceStage(
        stage: FactoryStage,
        verified: Boolean,
        detail: String = "",
        externalResult: String = "",
    ): SoftwareFactoryProject {
        val needsComputer =
            FactoryStageState(stage).availabilityFor(type) ==
                StageAvailability.NEEDS_COMPUTER
        if (needsComputer && externalResult.isBlank()) {
            return withStage(
                stage,
                FactoryStageStatus.NOT_CONFIGURED_ON_PHONE,
                "build needs computer/GitHub — not run on phone",
                "${stage.name}: NOT CONFIGURED on phone (needs computer/GitHub)",
            )
        }
        val status = if (verified) {
            FactoryStageStatus.DONE_VERIFIED
        } else {
            FactoryStageStatus.DONE_UNVERIFIED
        }
        val note = if (externalResult.isNotBlank()) {
            "$detail (external: $externalResult)".trim()
        } else detail
        return withStage(stage, status, note, "${stage.name}: ${status.name} $note".trim())
    }

    fun failStage(stage: FactoryStage, error: String): SoftwareFactoryProject =
        withStage(stage, FactoryStageStatus.FAILED, error, "${stage.name}: FAILED $error")

    fun addFile(file: FactoryFile): SoftwareFactoryProject = copy(
        files = files.filterNot { it.path == file.path } + file,
        history = history + "file added: ${file.path}",
    )

    fun removeFile(path: String): SoftwareFactoryProject = copy(
        files = files.filterNot { it.path == path },
        history = history + "file removed: $path",
    )

    /** Save a version snapshot of the current file list. */
    fun saveVersion(
        versionLabel: String,
        summary: String,
        buildVerified: Boolean = false,
        atEpochMs: Long = 0L,
    ): SoftwareFactoryProject {
        require(versions.none { it.versionLabel == versionLabel }) {
            "version $versionLabel already exists"
        }
        val version = ProjectVersion(
            versionLabel = versionLabel,
            summary = summary,
            filePaths = files.map { it.path },
            createdAtEpochMs = atEpochMs,
            // A version is build-verified only if BUILD really verified.
            buildVerified = buildVerified &&
                stageState(FactoryStage.BUILD)?.status ==
                FactoryStageStatus.DONE_VERIFIED,
        )
        return copy(
            versions = versions + version,
            currentVersionLabel = versionLabel,
            history = history + "version saved: $versionLabel — $summary",
        )
    }

    /**
     * Roll back the current-version pointer to an existing version.
     * Returns null for an unknown label. Newer versions are kept.
     */
    fun rollbackTo(versionLabel: String): SoftwareFactoryProject? {
        if (versions.none { it.versionLabel == versionLabel }) return null
        return copy(
            currentVersionLabel = versionLabel,
            history = history + "rolled back to $versionLabel (newer versions kept)",
        )
    }

    fun recordExport(record: ExportRecord): SoftwareFactoryProject = copy(
        exports = exports + record,
        history = history + "exported ${record.format.name} -> ${record.destinationLabel}",
    )

    /** Honest status report; unverified/blocked stages stay visible. */
    fun statusReport(): String = buildString {
        appendLine("$name (${type.displayName}) — $idea")
        stages.forEach { appendLine("- " + it.honestLabel(type)) }
        appendLine("Files: ${files.size}, versions: ${versions.size}" +
            if (currentVersionLabel.isNotBlank()) ", current: $currentVersionLabel" else "")
        if (exports.isNotEmpty()) {
            appendLine("Exports: " + exports.joinToString { it.format.name })
        }
    }.trimEnd()
}
