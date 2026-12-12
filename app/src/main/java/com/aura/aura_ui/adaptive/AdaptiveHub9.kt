package com.aura.aura_ui.adaptive

/**
 * AURA 9.0 hub: one entry point the coordinator/UI can wire without
 * depending on any parallel package. Holds the adaptive engine,
 * operations manager, memory engine and quality intelligence together.
 */
class AdaptiveHub9(initialConfig: Map<String, String> = emptyMap()) {
    val engine = AdaptiveEngine(initialConfig)
    val operations = OperationsManager()
    val memory = MemoryExperienceEngine()
    val quality = QualityIntelligence()

    /** Honest one-screen summary for a dashboard card. */
    fun summary(): String {
        val patterns = engine.detectPatterns()
        val pending = engine.proposals().count { it.status == ProposalStatus.PENDING_APPROVAL }
        val issues = quality.detectIssues()
        return buildString {
            appendLine("AURA 9.0 Adaptive Intelligence")
            appendLine("Pipeline: ${AdaptivePipeline.describe()}")
            appendLine("Outcomes recorded: ${engine.outcomes().size}")
            appendLine("Patterns detected: ${patterns.size}")
            appendLine("Proposals awaiting your approval: $pending")
            appendLine("Config version: v${engine.currentConfig.version} " +
                "(changes only after your approval)")
            appendLine("Operations: ${operations.tasks().size} task(s), " +
                "${operations.detectedFailures().size} needing attention")
            appendLine("Quality issues: ${issues.size}")
            appendLine(SelfImprovementLimits.NEVER_SILENT_REWRITE)
        }.trim()
    }
}
