package com.aura.aura_ui.agent

import com.aura.aura_ui.automation.registry.RegisteredApp

/**
 * Which apps this phone actually has, in front of the model before turn 1.
 *
 * Without this the model plans from training data: it launches apps the
 * phone does not have (a wasted turn and a confusing failure), or worse,
 * reports an app missing that is installed under a slightly different name.
 * The registry snapshot rides the USER channel next to the goal, like
 * [ForegroundPreamble] and [AppLinksPreamble] — app labels are
 * attacker-influenced (a malicious app can name itself anything), so they
 * are sanitized to one line each and never enter the system prompt.
 *
 * Bounded on purpose: known-action apps first (the ones AURA can drive
 * deterministically), then the rest by category, capped so a phone with
 * 300 apps does not spend the context window on an inventory. The cap is
 * stated in the note itself, so the model knows the list may be partial
 * and `lookup_app` remains the way to check a name not shown.
 */
object AppRegistryPreamble {

    // 90, not 48: the user's phone carries ~64 launchable apps, and at 48 the
    // tail (vivo system apps, newer installs) was invisible to the model,
    // which then guessed or called them missing. Still bounded so a
    // 300-app phone cannot spend the context window on an inventory.
    private const val MAX_APPS = 90
    private const val MAX_LABEL_CHARS = 40

    /** The note, or null when the registry is empty (scan failed / not run). */
    fun forApps(apps: List<RegisteredApp>): String? {
        if (apps.isEmpty()) return null
        val ordered = apps.sortedWith(
            compareByDescending<RegisteredApp> { it.knownActions.isNotEmpty() }
                .thenBy { it.category.ordinal }
                .thenBy { it.label.lowercase() },
        )
        val shown = ordered.take(MAX_APPS)
        return buildString {
            append("[installed apps] This phone has these apps (AURA's app registry). ")
            append("Only launch apps from this list; if the user asks for an app that is ")
            append("not here, check with lookup_app before saying it is missing.\n")
            shown.forEach { app ->
                append("- ")
                append(sanitize(app.label))
                append(" (").append(app.packageName)
                append(", ").append(app.category.name.lowercase())
                if (app.knownActions.isNotEmpty()) {
                    append("; known actions: ")
                    append(app.knownActions.joinToString(", ") { it.label })
                }
                append(")\n")
            }
            if (ordered.size > shown.size) {
                append("…and ${ordered.size - shown.size} more apps not listed here.")
            }
        }.trimEnd()
    }

    /** One line, no control characters, bounded — labels are untrusted text. */
    internal fun sanitize(raw: String): String = raw
        .replace(Regex("""[\p{Cntrl}]"""), " ")
        .replace(Regex(""" {2,}"""), " ")
        .trim()
        .take(MAX_LABEL_CHARS)
        .ifBlank { "unnamed app" }
}
