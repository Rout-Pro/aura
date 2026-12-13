package com.aura.aura_ui.presence.character

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Iris v18 — Character mode switch. When ON, the animated companion sprite
 * sits beside the Orb on Home and follows the voice state and persona.
 * Process-global [enabled] flow (same pattern as VoiceStatusRegistry) so
 * Home updates the moment the toggle flips, without a restart.
 */
object CharacterModePrefs {
    private const val PREFS = "aura_presence"
    private const val KEY_CHARACTER_MODE = "character_mode_enabled"

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        _enabled.value = prefs(context).getBoolean(KEY_CHARACTER_MODE, false)
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    fun isEnabled(context: Context): Boolean {
        hydrate(context)
        return _enabled.value
    }

    fun setEnabled(context: Context, value: Boolean) {
        hydrate(context)
        prefs(context).edit().putBoolean(KEY_CHARACTER_MODE, value).apply()
        _enabled.value = value
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
