package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// AURA 8.0 (v9) — AI Software / App Creation Studio (pure model + templates).
//
// HARD HONESTY RULE: Aura runs on a phone. It can write prototype FILES
// (HTML/CSS/JS, docs, code components) into local storage, but it cannot
// compile an Android app, run a build, or publish anything. Every generated
// project carries [CreationStudio8.PROTOTYPE_LABEL] in its README, its spec
// and its export manifest. Never claim "app built" from this package.
//
// Generation provenance is always labelled: AI-provider text when a provider
// is configured (see CreationFiles8.generateWithAiOrTemplate), otherwise the
// built-in templates below, labelled as template-based.
// ============================================================================

@Serializable
data class CreationIdea8(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val description: String = "",
    /** e.g. "web prototype", "android app idea", "tool/script". */
    val kind: String = "web prototype",
    val features: List<String> = emptyList(),
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
data class TechSpec8(
    val ideaId: String,
    val title: String,
    val summary: String,
    val features: List<String>,
    val screensOrPages: List<String>,
    val dataNeeds: List<String>,
    val constraints: List<String>,
    /** "Template-based (no AI provider used)" or the provider label. */
    val generatedByLabel: String,
)

@Serializable
data class ArchitecturePlan8(
    val ideaId: String,
    val layers: List<String>,
    val components: List<String>,
    val dataFlow: List<String>,
    val buildStepsOnComputer: List<String>,
    val generatedByLabel: String,
)

@Serializable
data class GeneratedFile8(
    /** Relative path inside the project, e.g. "index.html", "docs/SPEC.md". */
    val path: String,
    val content: String,
    val language: String = "",
)

@Serializable
data class FileVersion8(
    val version: Int,
    val content: String,
    val note: String = "",
    val savedAtMillis: Long = System.currentTimeMillis(),
)

/** One node of the file-explorer tree shown in the studio UI. */
data class FileTreeNode8(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val children: List<FileTreeNode8> = emptyList(),
    val currentVersion: Int = 0,
)

/**
 * Versioned in-memory file store for one creation project.
 * Every write creates a new version; nothing is silently overwritten, and
 * any earlier version can be restored (which itself becomes a new version,
 * so history is never destroyed).
 */
class ProjectFiles8(initial: List<GeneratedFile8> = emptyList()) {

    private val versions = LinkedHashMap<String, MutableList<FileVersion8>>()

    init {
        initial.forEach { write(it.path, it.content, note = "Generated") }
    }

    fun paths(): List<String> = versions.keys.sorted()

    fun currentContent(path: String): String? = versions[path]?.lastOrNull()?.content

    fun currentVersion(path: String): Int = versions[path]?.size ?: 0

    fun history(path: String): List<FileVersion8> = versions[path]?.toList() ?: emptyList()

    /** Write (or edit) a file. Returns the new version number, or null for a bad path. */
    fun write(
        path: String,
        content: String,
        note: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): Int? {
        val clean = sanitizePath(path) ?: return null
        val list = versions.getOrPut(clean) { mutableListOf() }
        // Identical re-save does not create noise versions.
        if (list.lastOrNull()?.content == content) return list.size
        list += FileVersion8(
            version = list.size + 1,
            content = content,
            note = note,
            savedAtMillis = nowMillis,
        )
        return list.size
    }

    /** Restore an old version as a NEW version on top. False if not found. */
    fun restore(path: String, version: Int, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val clean = sanitizePath(path) ?: return false
        val target = versions[clean]?.firstOrNull { it.version == version } ?: return false
        write(clean, target.content, note = "Restored from v$version", nowMillis = nowMillis)
        return true
    }

    fun delete(path: String): Boolean {
        val clean = sanitizePath(path) ?: return false
        return versions.remove(clean) != null
    }

    /** Snapshot of current files, for export / persistence. */
    fun snapshot(): List<GeneratedFile8> = paths().map { path ->
        GeneratedFile8(
            path = path,
            content = currentContent(path).orEmpty(),
            language = languageFor(path),
        )
    }

    /** Nested tree for a file-explorer UI, directories first, then A–Z. */
    fun tree(): List<FileTreeNode8> {
        data class MutableNode(
            val name: String,
            val path: String,
            val isDirectory: Boolean,
            val children: MutableMap<String, MutableNode> = linkedMapOf(),
        )

        val root = MutableNode("", "", true)
        for (path in paths()) {
            val parts = path.split('/')
            var node = root
            var built = ""
            for ((index, part) in parts.withIndex()) {
                built = if (built.isEmpty()) part else "$built/$part"
                val isDir = index < parts.lastIndex
                node = node.children.getOrPut(part) { MutableNode(part, built, isDir) }
            }
        }
        fun convert(node: MutableNode): FileTreeNode8 = FileTreeNode8(
            name = node.name,
            path = node.path,
            isDirectory = node.isDirectory,
            children = node.children.values
                .sortedWith(compareByDescending<MutableNode> { it.isDirectory }.thenBy { it.name })
                .map { convert(it) },
            currentVersion = if (node.isDirectory) 0 else currentVersion(node.path),
        )
        return root.children.values
            .sortedWith(compareByDescending<MutableNode> { it.isDirectory }.thenBy { it.name })
            .map { convert(it) }
    }

    companion object {
        /**
         * Reject absolute paths, ".." traversal and empty segments so a
         * generated/edited path can never escape the project folder.
         */
        fun sanitizePath(path: String): String? {
            val clean = path.trim().replace('\\', '/').trim('/')
            if (clean.isEmpty() || clean.length > 200) return null
            val parts = clean.split('/')
            if (parts.any { it.isEmpty() || it == "." || it == ".." }) return null
            if (parts.any { part -> part.any { ch -> ch.code < 32 } }) return null
            return clean
        }

        fun languageFor(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "html"
            "css" -> "css"
            "js" -> "javascript"
            "ts" -> "typescript"
            "kt", "kts" -> "kotlin"
            "md" -> "markdown"
            "json" -> "json"
            "py" -> "python"
            else -> "text"
        }

        /** Only text files are viewable/editable in the studio. */
        fun isEditableText(path: String): Boolean =
            languageFor(path) in setOf(
                "html", "css", "javascript", "typescript", "kotlin",
                "markdown", "json", "python", "text",
            )
    }
}

/** What an export contains — shown to the user before sharing/zipping. */
data class ExportManifest8(
    val projectTitle: String,
    val filePaths: List<String>,
    val totalBytes: Long,
    val label: String = CreationStudio8.PROTOTYPE_LABEL,
)

object CreationStudio8 {

    /** Exact label required on every generated project. Do not reword. */
    const val PROTOTYPE_LABEL: String =
        "Prototype files ready — building needs a computer/GitHub"

    const val TEMPLATE_LABEL: String =
        "Template-based generation (no AI provider was used for this text)"

    fun slug(title: String): String =
        title.lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "aura-project" }
            .take(48)

    /** Idea → technical spec. Template-based; AI text can replace fields later. */
    fun specFromIdea(idea: CreationIdea8, generatedByLabel: String = TEMPLATE_LABEL): TechSpec8 {
        val features = idea.features.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf("Home screen with the main action", "Settings", "About") }
        return TechSpec8(
            ideaId = idea.id,
            title = idea.title.trim().ifEmpty { "Untitled idea" },
            summary = idea.description.trim()
                .ifEmpty { "A ${idea.kind} called ${idea.title.trim()}." },
            features = features,
            screensOrPages = listOf("Home") + features.take(5) + listOf("Settings"),
            dataNeeds = listOf(
                "User-entered data stored locally first",
                "No account or server assumed until the user asks for one",
            ),
            constraints = listOf(
                PROTOTYPE_LABEL,
                "No API keys hardcoded in generated files",
                "Works offline for the prototype screens",
            ),
            generatedByLabel = generatedByLabel,
        )
    }

    fun architectureFromSpec(
        spec: TechSpec8,
        generatedByLabel: String = TEMPLATE_LABEL,
    ): ArchitecturePlan8 = ArchitecturePlan8(
        ideaId = spec.ideaId,
        layers = listOf(
            "UI layer — pages/screens only, no business rules",
            "State layer — one place that holds app state",
            "Data layer — local storage first; network only when configured",
        ),
        components = spec.screensOrPages.map { "$it screen/page" } +
            listOf("Shared styles", "App entry point"),
        dataFlow = listOf(
            "User action → state update → UI re-render",
            "Save → local storage → reload on start",
        ),
        buildStepsOnComputer = listOf(
            "Unzip the exported project on a computer (or push it to GitHub)",
            "Open index.html in a browser to try the web prototype as-is",
            "For a real Android app: create an Android Studio project and port " +
                "the screens/logic, or ask Aura to generate the Kotlin source and " +
                "build it with GitHub Actions — the phone itself cannot compile it",
            "Test on a real device before sharing with anyone",
        ),
        generatedByLabel = generatedByLabel,
    )

    /**
     * Generate the prototype file set. [aiExtraFiles] lets an AI provider add
     * or replace files; template files remain the honest fallback.
     */
    fun generatePrototypeFiles(
        idea: CreationIdea8,
        spec: TechSpec8,
        architecture: ArchitecturePlan8,
        aiExtraFiles: List<GeneratedFile8> = emptyList(),
    ): List<GeneratedFile8> {
        val title = escapeHtml(spec.title)
        val featureItems = spec.features.joinToString("\n") {
            "        <li>${escapeHtml(it)}</li>"
        }
        val files = linkedMapOf<String, GeneratedFile8>()
        fun put(path: String, content: String) {
            files[path] = GeneratedFile8(path, content, ProjectFiles8.languageFor(path))
        }

        put(
            "README.md",
            """
            # ${spec.title}

            > **$PROTOTYPE_LABEL**

            ${spec.summary}

            ## What is in this folder
            - `index.html` — open in any browser to try the prototype
            - `styles.css`, `app.js` — prototype styling and behaviour
            - `docs/SPEC.md` — technical specification
            - `docs/ARCHITECTURE.md` — architecture plan and build steps

            ## Honest status
            These are prototype files generated on the phone by Aura
            (${spec.generatedByLabel}). Nothing here has been compiled,
            installed, or published. $PROTOTYPE_LABEL.
            """.trimIndent() + "\n",
        )
        put(
            "index.html",
            """
            <!DOCTYPE html>
            <!-- $PROTOTYPE_LABEL -->
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>$title — prototype</title>
              <link rel="stylesheet" href="styles.css">
            </head>
            <body>
              <main class="card">
                <h1>$title</h1>
                <p>${escapeHtml(spec.summary)}</p>
                <h2>Planned features</h2>
                <ul>
            $featureItems
                </ul>
                <button id="mainAction" type="button">Try the main action</button>
                <p id="status" role="status"></p>
                <footer>$PROTOTYPE_LABEL</footer>
              </main>
              <script src="app.js"></script>
            </body>
            </html>
            """.trimIndent() + "\n",
        )
        put(
            "styles.css",
            """
            /* $PROTOTYPE_LABEL */
            body { font-family: system-ui, sans-serif; margin: 0; padding: 24px;
                   background: #0b0b10; color: #f2f2f5; }
            .card { max-width: 560px; margin: 0 auto; background: #17171f;
                    border: 1px solid #2a2a36; border-radius: 16px; padding: 24px; }
            button { background: #6c5cff; color: #fff; border: 0; border-radius: 10px;
                     padding: 12px 18px; font-size: 16px; cursor: pointer; }
            footer { margin-top: 24px; font-size: 12px; opacity: 0.7; }
            """.trimIndent() + "\n",
        )
        put(
            "app.js",
            """
            // $PROTOTYPE_LABEL
            // Prototype behaviour only — replace with real logic during the build.
            document.getElementById('mainAction')?.addEventListener('click', () => {
              document.getElementById('status').textContent =
                'Prototype action works. Real feature logic is added at build time.';
            });
            """.trimIndent() + "\n",
        )
        put("docs/SPEC.md", specMarkdown(spec))
        put("docs/ARCHITECTURE.md", architectureMarkdown(architecture))

        for (extra in aiExtraFiles) {
            val clean = ProjectFiles8.sanitizePath(extra.path) ?: continue
            files[clean] = extra.copy(path = clean)
        }
        return files.values.toList()
    }

    fun specMarkdown(spec: TechSpec8): String = buildString {
        appendLine("# Technical spec — ${spec.title}")
        appendLine()
        appendLine("> **$PROTOTYPE_LABEL**")
        appendLine()
        appendLine("Generated by: ${spec.generatedByLabel}")
        appendLine()
        appendLine("## Summary")
        appendLine(spec.summary)
        appendLine()
        appendLine("## Features")
        spec.features.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Screens / pages")
        spec.screensOrPages.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Data needs")
        spec.dataNeeds.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Constraints")
        spec.constraints.forEach { appendLine("- $it") }
    }

    fun architectureMarkdown(plan: ArchitecturePlan8): String = buildString {
        appendLine("# Architecture plan")
        appendLine()
        appendLine("> **$PROTOTYPE_LABEL**")
        appendLine()
        appendLine("Generated by: ${plan.generatedByLabel}")
        appendLine()
        appendLine("## Layers")
        plan.layers.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Components")
        plan.components.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## Data flow")
        plan.dataFlow.forEach { appendLine("- $it") }
        appendLine()
        appendLine("## To build the real app (on a computer / GitHub)")
        plan.buildStepsOnComputer.forEachIndexed { i, step -> appendLine("${i + 1}. $step") }
    }

    fun exportManifest(projectTitle: String, files: List<GeneratedFile8>): ExportManifest8 =
        ExportManifest8(
            projectTitle = projectTitle,
            filePaths = files.map { it.path }.sorted(),
            totalBytes = files.sumOf { it.content.toByteArray(Charsets.UTF_8).size.toLong() },
        )

    /** Parse the strict SUMMARY/FEATURES reply; null when it does not match. */
    fun parseAiSpec(text: String): Pair<String, List<String>>? {
        var summary = ""
        val features = mutableListOf<String>()
        var inFeatures = false
        for (rawLine in text.lines()) {
            val line = rawLine.trim()
            when {
                line.startsWith("SUMMARY:", ignoreCase = true) -> {
                    summary = line.substringAfter(':').trim()
                    inFeatures = false
                }
                line.startsWith("FEATURES:", ignoreCase = true) -> inFeatures = true
                inFeatures && line.startsWith("-") -> {
                    line.removePrefix("-").trim()
                        .takeIf { it.isNotEmpty() }
                        ?.let { features += it }
                }
            }
        }
        if (summary.isEmpty() && features.isEmpty()) return null
        return summary to features.take(8)
    }

    fun escapeHtml(text: String): String = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
