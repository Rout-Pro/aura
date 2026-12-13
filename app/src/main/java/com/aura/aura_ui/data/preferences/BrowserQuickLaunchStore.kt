package com.aura.aura_ui.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What tapping Home's Browser pill does, given the Quick Launch setting. */
enum class BrowserLaunchAction {
    /** Quick Launch is on: open the Iris Browser straight away, no sheet. */
    OPEN_DIRECTLY,

    /** Quick Launch is off: show the Iris Browser sheet first. */
    SHOW_SHEET,
}

/** Pure routing for the Browser pill — unit-tested, no Android involved. */
fun browserLaunchAction(quickLaunchEnabled: Boolean): BrowserLaunchAction =
    if (quickLaunchEnabled) BrowserLaunchAction.OPEN_DIRECTLY else BrowserLaunchAction.SHOW_SHEET

/**
 * Browser Quick Launch — the one real consumer of the toggle on Home's
 * Iris Browser sheet, following the [DeveloperModeStore] pattern: a
 * process-global [StateFlow] backed by the shared `aura_settings`
 * SharedPreferences, hydrated once per process.
 *
 * ON means the Browser pill skips the sheet and opens the browser
 * directly; OFF means the sheet shows first. That is the whole effect —
 * the label on the sheet says exactly this, nothing is "kept warm" in
 * the background. The sheet stays reachable with Quick Launch on via a
 * long-press on the Browser pill, so the toggle can always be turned
 * back off.
 */
object BrowserQuickLaunchStore {
    private const val PREFS_NAME = "aura_settings"
    private const val KEY_ENABLED = "browser_quick_launch_enabled"

    private val _enabled = MutableStateFlow(false)

    /** Observed by Home (pill routing + the sheet's toggle). */
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var hydrated = false

    /** Read the persisted value once per process; safe to call from composition. */
    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        _enabled.value = prefs(context).safeBoolean(KEY_ENABLED, false)
        hydrated = true
    }

    @Synchronized
    fun setEnabled(context: Context, value: Boolean) {
        hydrated = true
        _enabled.value = value
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
