package com.aura.aura_ui.universe

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.aura.aura_ui.ecosystem.EcosystemAi
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// ============================================================================
// AURA 8.0 (v9) — Creation Studio Android side: local storage, zip export,
// share intent, and optional AI-provider generation.
//
// Storage layout (app-private, no permissions needed):
//   filesDir/universe/projects/<slug>/…   prototype files (source of truth
//                                         for the explorer/editor UI)
//   cacheDir/universe-exports/<slug>.zip  export zip — cacheDir is already
//                                         covered by res/xml/file_paths.xml
//                                         (cache-path "."), so the existing
//                                         FileProvider can share it without
//                                         manifest changes.
//
// The phone NEVER compiles/builds the project. Export = zip of prototype
// files + [CreationStudio8.PROTOTYPE_LABEL] in the share text.
// ============================================================================

object CreationFiles8 {

    fun projectsRoot(context: Context): File =
        File(context.applicationContext.filesDir, "universe/projects").apply { mkdirs() }

    fun projectDir(context: Context, title: String): File =
        File(projectsRoot(context), CreationStudio8.slug(title)).apply { mkdirs() }

    /**
     * Write the current snapshot of [files] into the project folder.
     * Returns the relative paths actually written. Paths are re-sanitised
     * and checked against the project folder so nothing escapes it.
     */
    fun writeProject(
        context: Context,
        title: String,
        files: List<GeneratedFile8>,
    ): List<String> {
        val root = projectDir(context, title)
        val rootPath = root.canonicalPath
        val written = mutableListOf<String>()
        for (file in files) {
            val clean = ProjectFiles8.sanitizePath(file.path) ?: continue
            val target = File(root, clean)
            if (!target.canonicalPath.startsWith(rootPath + File.separator)) continue
            target.parentFile?.mkdirs()
            target.writeText(file.content, Charsets.UTF_8)
            written += clean
        }
        return written
    }

    /** Read a project folder back into the versioned model (each file = v1). */
    fun readProject(context: Context, title: String): ProjectFiles8 {
        val root = projectDir(context, title)
        val found = mutableListOf<GeneratedFile8>()
        root.walkTopDown()
            .filter { it.isFile }
            .take(MAX_FILES)
            .forEach { file ->
                if (file.length() > MAX_FILE_BYTES) return@forEach
                val relative = file.relativeTo(root).path.replace(File.separatorChar, '/')
                if (ProjectFiles8.sanitizePath(relative) == null) return@forEach
                runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.let { text ->
                    found += GeneratedFile8(relative, text, ProjectFiles8.languageFor(relative))
                }
            }
        return ProjectFiles8(found)
    }

    fun listProjectTitles(context: Context): List<String> =
        projectsRoot(context).listFiles()
            ?.filter { it.isDirectory }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()

    /**
     * Zip the project snapshot into cacheDir for sharing. The zip contains
     * exactly the manifest files; returns null on any IO failure (caller
     * shows an honest error, never a fake success).
     */
    fun zipProject(
        context: Context,
        title: String,
        files: List<GeneratedFile8>,
    ): File? = runCatching {
        val exportDir = File(context.applicationContext.cacheDir, "universe-exports")
            .apply { mkdirs() }
        val zipFile = File(exportDir, CreationStudio8.slug(title) + ".zip")
        ZipOutputStream(zipFile.outputStream().buffered()).use { zip ->
            for (file in files) {
                val clean = ProjectFiles8.sanitizePath(file.path) ?: continue
                zip.putNextEntry(ZipEntry(clean))
                zip.write(file.content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        zipFile
    }.getOrNull()

    /**
     * Share intent for an exported zip via the existing FileProvider
     * ("${applicationId}.fileprovider", see AndroidManifest). The share text
     * always carries the prototype label so receivers are not misled.
     */
    fun shareZipIntent(context: Context, zipFile: File, title: String): Intent {
        val uri = FileProvider.getUriForFile(
            context.applicationContext,
            context.applicationContext.packageName + ".fileprovider",
            zipFile,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "$title — Aura prototype files")
            putExtra(
                Intent.EXTRA_TEXT,
                "$title\n${CreationStudio8.PROTOTYPE_LABEL}.\n" +
                    "Unzip and open index.html in a browser to try the prototype.",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    data class GenerationOutcome8(
        val files: ProjectFiles8,
        val spec: TechSpec8,
        val architecture: ArchitecturePlan8,
        /** Provider label, or the template label when no provider answered. */
        val generatedByLabel: String,
        val note: String,
    )

    /**
     * Idea → spec → architecture → prototype files.
     *
     * When an AI text provider is configured (existing EcosystemAi routing),
     * the provider is asked for an improved spec summary + feature list and
     * the result is labelled with the provider name. When no provider is
     * configured or the call fails, generation falls back to the built-in
     * templates and says so — it never pretends AI wrote template text.
     */
    suspend fun generateWithAiOrTemplate(
        context: Context,
        idea: CreationIdea8,
    ): GenerationOutcome8 {
        var label = CreationStudio8.TEMPLATE_LABEL
        var note = "Generated from built-in templates on the phone."
        var effectiveIdea = idea

        if (EcosystemAi.hasTextProvider(context)) {
            val prompt = buildString {
                appendLine("You are helping draft a software prototype spec.")
                appendLine("Idea title: ${idea.title}")
                appendLine("Description: ${idea.description}")
                appendLine("Kind: ${idea.kind}")
                appendLine()
                appendLine("Reply in exactly this format, nothing else:")
                appendLine("SUMMARY: <one or two sentences>")
                appendLine("FEATURES:")
                appendLine("- <feature>")
                appendLine("- <feature>")
                appendLine("(3 to 6 feature lines)")
            }
            when (val result = EcosystemAi.completeText(context, prompt)) {
                is EcosystemAi.TextResult.Ok -> {
                    val parsed = CreationStudio8.parseAiSpec(result.text)
                    if (parsed != null) {
                        val (summary, features) = parsed
                        effectiveIdea = idea.copy(
                            description = summary.ifBlank { idea.description },
                            features = features.ifEmpty { idea.features },
                        )
                        label = "AI provider: ${result.providerLabel} (spec text); " +
                            "prototype files from Aura templates"
                        note = "Spec drafted by ${result.providerLabel}; " +
                            "prototype files generated from templates. Review before use."
                    } else {
                        note = "AI provider replied but the spec could not be parsed; " +
                            "template generation used instead."
                    }
                }
                is EcosystemAi.TextResult.NotConfigured -> {
                    note = result.message + " Template generation used instead."
                }
                is EcosystemAi.TextResult.Failed -> {
                    note = result.message + " Template generation used instead."
                }
            }
        }

        val spec = CreationStudio8.specFromIdea(effectiveIdea, generatedByLabel = label)
        val architecture = CreationStudio8.architectureFromSpec(spec, generatedByLabel = label)
        val generated = CreationStudio8.generatePrototypeFiles(effectiveIdea, spec, architecture)
        return GenerationOutcome8(
            files = ProjectFiles8(generated),
            spec = spec,
            architecture = architecture,
            generatedByLabel = label,
            note = note + " " + CreationStudio8.PROTOTYPE_LABEL + ".",
        )
    }

    private const val MAX_FILES = 200
    private const val MAX_FILE_BYTES = 512_000L
}
