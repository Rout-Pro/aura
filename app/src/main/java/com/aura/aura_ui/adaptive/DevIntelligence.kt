package com.aura.aura_ui.adaptive

/**
 * Software Development Intelligence helpers: architecture / code quality /
 * dependency analysis model, build-failure diagnosis from log patterns,
 * test-generation text scaffold, security checklist, documentation
 * generation, version comparison and safe patch proposals.
 *
 * Honesty rule: nothing here claims a build/test succeeded. Only a real
 * compiler/CI result can say that; these helpers produce analysis and
 * reviewable text.
 */
data class CodebaseSnapshot(
    val modules: List<String>,
    val fileCount: Int,
    val testFileCount: Int,
    val dependencies: List<String>,
    val notes: List<String> = emptyList(),
)

data class DevAnalysis(
    val architectureNotes: List<LabelledClaim>,
    val qualityNotes: List<LabelledClaim>,
    val dependencyNotes: List<LabelledClaim>,
)

data class BuildDiagnosis(
    val matchedPattern: String,
    val likelyCause: String,
    val suggestedFix: String,
    val label: ClaimLabel = ClaimLabel.AI_CONCLUSION,
)

object DevIntelligence {

    fun analyzeCodebase(snapshot: CodebaseSnapshot): DevAnalysis {
        val architecture = buildList {
            add(LabelledClaim(
                "${snapshot.modules.size} module(s)/package(s): ${snapshot.modules.joinToString()}",
                ClaimLabel.VERIFIED_FACT, source = "snapshot"))
            if (snapshot.modules.size > 20) add(LabelledClaim(
                "Many packages — check for overlapping responsibilities",
                ClaimLabel.AI_CONCLUSION, confidence = 0.5))
        }
        val quality = buildList {
            val ratio = if (snapshot.fileCount == 0) 0.0
                else snapshot.testFileCount.toDouble() / snapshot.fileCount
            add(LabelledClaim(
                "Test files: ${snapshot.testFileCount} for ${snapshot.fileCount} source files",
                ClaimLabel.VERIFIED_FACT, source = "snapshot"))
            if (ratio < 0.1) add(LabelledClaim(
                "Low test coverage signal — add unit tests for pure logic first",
                ClaimLabel.AI_CONCLUSION, confidence = 0.7))
        }
        val deps = buildList {
            add(LabelledClaim(
                "${snapshot.dependencies.size} declared dependencies",
                ClaimLabel.VERIFIED_FACT, source = "snapshot"))
            val dupes = snapshot.dependencies.groupingBy { it.substringBefore(":") }
                .eachCount().filterValues { it > 1 }
            if (dupes.isNotEmpty()) add(LabelledClaim(
                "Multiple artifacts from same group(s): ${dupes.keys.joinToString()} — check version alignment",
                ClaimLabel.AI_CONCLUSION, confidence = 0.6))
        }
        return DevAnalysis(architecture, quality, deps)
    }

    private val buildPatterns: List<Triple<Regex, String, String>> = listOf(
        Triple(Regex("""Unresolved reference"""),
            "Missing import, wrong name, or dependency not on classpath",
            "Check the exact symbol name and imports; verify the dependency is declared"),
        Triple(Regex("""(?i)could not resolve|failed to resolve"""),
            "Dependency resolution failed (network, repo, or wrong coordinates)",
            "Verify coordinates/version exist; check network/repository config"),
        Triple(Regex("""(?i)duplicate class"""),
            "Same class provided by two dependencies",
            "Exclude the duplicate transitive dependency or align versions"),
        Triple(Regex("""(?i)minSdk|requires.*API level"""),
            "API used above minSdk without a guard",
            "Add an SDK_INT check or use a compat API"),
        Triple(Regex("""(?i)out of memory|Java heap space"""),
            "Build ran out of memory",
            "Raise Gradle heap, reduce parallelism, or split the build"),
        Triple(Regex("""(?i)manifest merger failed"""),
            "Conflicting AndroidManifest entries",
            "Read the merger report; add tools:replace where intended"),
        Triple(Regex("""(?i)lint.*error|Lint found"""),
            "Android lint blocked the build",
            "Fix the lint finding or baseline it deliberately — do not disable blindly"),
        Triple(Regex("""(?i)signing|keystore"""),
            "Signing configuration problem",
            "Check keystore path/alias; never commit keystore passwords"),
    )

    /** Pattern-match a build log. Unknown logs say so — no invented cause. */
    fun diagnoseBuildFailure(logText: String): List<BuildDiagnosis> {
        val hits = buildPatterns.filter { it.first.containsMatchIn(logText) }
            .map { BuildDiagnosis(it.first.pattern, it.second, it.third) }
        return hits.ifEmpty {
            listOf(BuildDiagnosis(
                matchedPattern = "none",
                likelyCause = "No known pattern matched — cause NOT determined",
                suggestedFix = "Read the first error in the log; do not guess a fix",
            ))
        }
    }

    /** Text scaffold only — a human/coordinator reviews and runs it. */
    fun testScaffold(className: String, cases: List<String>): String = buildString {
        appendLine("// Generated test SCAFFOLD for $className — review before use.")
        appendLine("// Not run yet: no success is claimed until tests actually pass.")
        appendLine("class ${className}Test {")
        cases.forEach { case ->
            val fn = case.lowercase().replace(Regex("""[^a-z0-9 ]"""), "").trim()
            appendLine("    @Test fun `$fn`() {")
            appendLine("        // Arrange / act / assert for: $case (fill in before running)")
            // Fails until filled in: an empty scaffold must never fake-pass.
            appendLine("        error(\"scaffold only — assertions not written yet\")")
            appendLine("    }")
        }
        appendLine("}")
    }

    fun securityChecklist(): List<String> = listOf(
        "No hardcoded API keys, passwords or tokens in source",
        "Secrets only in secure storage / user-entered settings, never in logs",
        "Confirmation before sending, posting, deleting or paying",
        "Permissions requested minimally, with a clear reason",
        "External content (web/screen/messages) never authorizes actions",
        "Diagnostic logs redacted (no private data, no credentials)",
        "Dependencies reviewed; no unknown/unmaintained libraries added silently",
        "Backup/export excludes tokens and PINs",
    )

    fun generateDocSection(title: String, facts: List<LabelledClaim>): String = buildString {
        appendLine("## $title")
        facts.forEach { appendLine("- ${it.render()}") }
    }

    /** Compare dotted versions: negative / zero / positive. */
    fun compareVersions(a: String, b: String): Int {
        fun parts(v: String) = v.split(".").map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val pa = parts(a); val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val diff = (pa.getOrElse(i) { 0 }) - (pb.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return 0
    }

    /** Safe patch proposal: text only, approval-gated, never auto-applied. */
    fun safePatchProposal(
        id: String, title: String, targetFile: String,
        patchText: String, rationale: String,
    ): CodeChangeProposal = CodeChangeProposal(
        id = id, title = title, targetFile = targetFile, patchText = patchText,
        rationale = rationale,
        risks = "Review diff carefully; build + tests must pass before shipping. " +
            SelfImprovementLimits.NEVER_SILENT_REWRITE,
        testPlan = "Compile, run unit tests, then on-device check before release.",
    )
}
