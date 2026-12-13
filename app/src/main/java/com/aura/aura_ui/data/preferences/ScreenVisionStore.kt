package com.aura.aura_ui.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The user's Screen Vision switch (Settings → Screen Vision).
 *
 * ON (default): Iris may take an on-demand screenshot and use vision/OCR
 * when the accessibility tree cannot describe the screen, or when the user
 * asks about a picture — never continuously, never on restricted /
 * banking / password screens (those stay shut regardless of this switch;
 * see [com.aura.aura_ui.accessibility.ScreenVisionPolicy]).
 *
 * OFF: no screenshots at all, from any caller. The accessibility tree is
 * still read for tasks the user asked for, with password fields masked.
 *
 * Same shape as [ReadScreenImageStore]; hydrated lazily by the accessibility
 * service on connect (and by Settings when it renders the toggle), because
 * the capture gate must know the value in services that never open Compose.
 * Settings UI: collect [enabled], call [setEnabled] — that is the whole API.
 */
object ScreenVisionStore {
    private const val PREFS_NAME = "aura_settings"
    private const val KEY_ENABLED = "screen_vision_enabled"

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        _enabled.value = prefs(context).safeBoolean(KEY_ENABLED, true)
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
