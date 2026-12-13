package com.aura.aura_ui.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether `read_screen` sends an annotated screenshot alongside its character grid.
 * On by default. Same shape as [DeveloperModeStore]; hydrated in `AuraApplication` because
 * the MCP servers read it from services that never open a Compose screen.
 */
object ReadScreenImageStore {
    private const val PREFS_NAME = "aura_settings"
    private const val KEY_ENABLED = "read_screen_image_enabled"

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
