package com.aura.aura_ui.collective

/**
 * AURA 11.0 — Collective Intelligence facade.
 *
 * Single entry point + honest status labels for UI wiring. Everything in
 * this package is pure logic: no Android APIs, no network, no model calls,
 * no background execution. Coordinators wire it to existing app surfaces;
 * nothing here replaces or removes an existing feature.
 */
object Collective11 {

    const val VERSION: String = "11.0"

    fun newMasterController(): MasterController =
        MasterController(MasterController.defaultRoster())

    /** Honest status lines for Settings / About style surfaces. */
    fun statusLines(): List<String> = listOf(
        "Collective Intelligence Network $VERSION: 12 specialist agent roles " +
            "coordinated by a Master Controller (planning/coordination model; " +
            "model calls use your configured providers).",
        "Long-Horizon Execution: objectives, milestones, checkpoints and resume. " +
            ANDROID_BACKGROUND_LIMIT_LABEL,
        "AI Research Lab: QUESTION to REPORT workflow with source credibility " +
            "scoring. Citations only for real retrieved sources — never fabricated.",
        "Controlled Self-Evolution: proposals are reviewable text behind a user " +
            "approval gate with test + regression stages. Production code is " +
            "never rewritten silently and security controls are never disabled.",
        "Universal Memory: categorized, source-attributed, versioned. " +
            "Credentials are refused and never stored in memory.",
        "Decision Support: evidence, assumptions, risks and confidence shown. " +
            PREDICTION_NOT_FACT_LABEL,
        "Model Orchestration: quality-aware routing with spending limits. " +
            "Unknown latency/cost shows as ${ModelRouter11.NOT_CONFIGURED}; " +
            "API keys are never exposed by routing.",
        "Knowledge Graph: user-confirmed vs AI-inferred relations kept separate. " +
            KEYWORD_CLUSTER_LABEL + "."
    )

    /** Things that stay NOT CONFIGURED until the user provides them. */
    fun notConfiguredLines(): List<String> = listOf(
        "Model providers: NOT CONFIGURED until the user adds keys in Settings.",
        "Model latency/cost/quality estimates: NOT CONFIGURED unless supplied " +
            "by a configured provider.",
        "Background long-horizon execution: limited by Android; resume happens " +
            "when the app runs again (see background limit label)."
    )
}
