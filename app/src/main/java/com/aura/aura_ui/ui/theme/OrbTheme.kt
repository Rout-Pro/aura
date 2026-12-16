package com.aura.aura_ui.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// ORB THEME (Iris v19/v20) — how the Orb is dressed on Home.
// CHARACTER (v20) is the default: the approved 3D character model living
// inside the glass Orb, with blush, hearts and a voice-reactive ring.
// CLASSIC is the original Siri-like Orb, kept one tap away in Character &
// Wallpaper for anyone who prefers it; HUD_REACTOR adds the rotating HUD
// ring around the Classic Orb. Every theme is the same sole voice
// control — only the dress changes.
// ============================================================================

enum class OrbTheme(val label: String, val blurb: String) {
    CHARACTER(
        "Character",
        "Iris herself inside the glass Orb — blushing, hearts drifting; " +
            "when the chat turns funny she dances as a morphing chibi " +
            "(hair, cat ears, neon bow). The default look.",
    ),
    CLASSIC(
        "Classic",
        "The original Siri-like Iris Orb, flowing cyan, violet and pink light.",
    ),
    HUD_REACTOR(
        "HUD Reactor",
        "A rotating instrument ring around the Orb — segments and nodes that " +
            "react to listening and speaking. Light on battery, still under " +
            "reduced motion.",
    ),
    HUD_CORE(
        "HUD Core",
        "A command-core Orb: glowing orange core, counter-rotating blue and " +
            "orange dashed rings, tick dial and a grid floor glow. Reacts to " +
            "listening, thinking and speaking.",
    ),
    ;

    companion object {
        /** Unknown/absent stored values fall back to the default look. */
        fun fromStored(raw: String?): OrbTheme =
            entries.firstOrNull { it.name == raw } ?: CHARACTER
    }
}

/**
 * Process-global [theme] flow (same pattern as CharacterModePrefs) so Home
 * updates the moment the choice flips in Settings, without a restart.
 */
object OrbThemePrefs {
    private const val PREFS = "aura_presence"
    private const val KEY_ORB_THEME = "orb_theme"
    // One-time v20 migration: the character Orb becomes the look for
    // everyone once, including installs that stored Classic/HUD earlier.
    // After that the user's own choice in Character & Wallpaper sticks.
    private const val KEY_CHARACTER_DEFAULT_V20 = "orb_character_default_v20"

    private val _theme = MutableStateFlow(OrbTheme.CHARACTER)
    val theme: StateFlow<OrbTheme> = _theme.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val store = prefs(context)
        if (!store.getBoolean(KEY_CHARACTER_DEFAULT_V20, false)) {
            store.edit()
                .putString(KEY_ORB_THEME, OrbTheme.CHARACTER.name)
                .putBoolean(KEY_CHARACTER_DEFAULT_V20, true)
                .apply()
            _theme.value = OrbTheme.CHARACTER
        } else {
            _theme.value = OrbTheme.fromStored(store.getString(KEY_ORB_THEME, null))
        }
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
