package com.aura.aura_ui.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// ORB THEME (Iris v19, Team K) — how the Orb is dressed on Home.
// CLASSIC is the existing look and stays the default: choosing HUD_REACTOR
// only adds the rotating HUD ring around the same Orb, it never replaces or
// recolours the Orb itself. The design is original to Iris (segmented rings,
// tick marks, orbiting nodes) — not copied from any film or franchise.
// ============================================================================

enum class OrbTheme(val label: String, val blurb: String) {
    CLASSIC(
        "Classic",
        "The original Iris Orb, exactly as it is now.",
    ),
    HUD_REACTOR(
        "HUD Reactor",
        "A rotating instrument ring around the Orb — segments and nodes that " +
            "react to listening and speaking. Light on battery, still under " +
            "reduced motion.",
    ),
    ;

    companion object {
        /** Unknown/absent stored values fall back to the default look. */
        fun fromStored(raw: String?): OrbTheme =
            entries.firstOrNull { it.name == raw } ?: CLASSIC
    }
}

/**
 * Process-global [theme] flow (same pattern as CharacterModePrefs) so Home
 * updates the moment the choice flips in Settings, without a restart.
 */
object OrbThemePrefs {
    private const val PREFS = "aura_presence"
    private const val KEY_ORB_THEME = "orb_theme"

    private val _theme = MutableStateFlow(OrbTheme.CLASSIC)
    val theme: StateFlow<OrbTheme> = _theme.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        _theme.value = OrbTheme.fromStored(
            prefs(context).getString(KEY_ORB_THEME, null),
        )
        hydrated = true
    }

    fun current(context: Context): OrbTheme {
        hydrate(context)
        return _theme.value
    }

    fun setTheme(context: Context, value: OrbTheme) {
        hydrate(context)
        prefs(context).edit().putString(KEY_ORB_THEME, value.name).apply()
        _theme.value = value
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
