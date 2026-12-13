package com.aura.aura_ui.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Edge Light presets. The actual colours/motion for each preset live in
 * `presentation/components/EdgeLight.kt` — this enum is only the persisted
 * identity plus the label/description the settings screen shows.
 */
enum class EdgeLightPreset(val displayName: String, val description: String) {
    AURORA("Aurora", "Slow teal, violet and pink sweep around the edges"),
    NEON_PULSE("Neon Pulse", "Magenta and cyan glow that pulses"),
    BREATHING_GLOW("Breathing Glow", "Soft white-blue glow that slowly breathes"),
    RAINBOW_SWEEP("Rainbow Sweep", "Full rainbow rotating around the screen"),
    ICE_BLUE("Ice Blue", "Calm ice-blue and cyan sweep"),
    SUNSET("Sunset", "Warm orange melting into pink and purple"),
    OCEAN("Ocean", "Deep blue rolling into teal"),
    MONO_WHITE("Mono White", "Pure white glow that slowly breathes"),
    MUSIC_SYNC(
        "Music Sync (mic level)",
        "Reacts to the microphone level while Iris is listening — " +
            "it does not read music playing in other apps",
    ),
}

/**
 * Snapshot of the Edge Light settings.
 *
 * [speed] and [intensity] are the values saved for the currently selected
 * [preset] — every preset keeps its own pair (see [EdgeLightPrefs]), so
 * switching presets restores that preset's last-used speed/intensity.
 */
data class EdgeLightSettings(
    val enabled: Boolean = true,
    val preset: EdgeLightPreset = EdgeLightPreset.AURORA,
    /** When true, colour/motion follow the agent state instead of [preset]. */
    val autoMode: Boolean = true,
    /** Animation speed multiplier, [EdgeLightPrefs.SPEED_MIN]..[EdgeLightPrefs.SPEED_MAX]. */
    val speed: Float = 1f,
    /** Glow strength, [EdgeLightPrefs.INTENSITY_MIN]..[EdgeLightPrefs.INTENSITY_MAX]. */
    val intensity: Float = 0.8f,
)

/**
 * Edge Light persistence, following the [DeveloperModeStore] pattern:
 * a process-global [StateFlow] backed by the shared `aura_settings`
 * SharedPreferences, hydrated once per process.
 *
 * Defaults: ON with the Aurora preset. The user asked for this feature, and
 * the overlay only animates while the app is on screen, so defaulting on is
 * the visible, expected behaviour; it can be turned off in one tap in
 * Edge Light settings. Note this is separate from the pre-existing white
 * automation glow (`ThemeManager.enableEdgeGlow` / `overlay/EdgeGlow.kt`),
 * which keeps its own toggle and is untouched by these prefs.
 */
object EdgeLightPrefs {
    private const val PREFS_NAME = "aura_settings"
    private const val KEY_ENABLED = "edge_light_enabled"
    private const val KEY_PRESET = "edge_light_preset"
    private const val KEY_AUTO_MODE = "edge_light_auto_mode"

    const val SPEED_MIN = 0.25f
    const val SPEED_MAX = 2.5f
    const val INTENSITY_MIN = 0.1f
    const val INTENSITY_MAX = 1f

    private fun speedKey(preset: EdgeLightPreset) = "edge_light_speed_${preset.name.lowercase()}"
    private fun intensityKey(preset: EdgeLightPreset) =
        "edge_light_intensity_${preset.name.lowercase()}"

    private val _settings = MutableStateFlow(EdgeLightSettings())

    /** Observed by the overlay host (AppShell) and the settings screen. */
    val settings: StateFlow<EdgeLightSettings> = _settings.asStateFlow()

    @Volatile
    private var hydrated = false

    /** Read the persisted values once per process; safe to call from composition. */
    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val prefs = prefs(context)
        val preset = runCatching {
            EdgeLightPreset.valueOf(
                prefs.safeString(KEY_PRESET, EdgeLightPreset.AURORA.name)
                    ?: EdgeLightPreset.AURORA.name,
            )
        }.getOrDefault(EdgeLightPreset.AURORA)
        _settings.value = EdgeLightSettings(
            enabled = prefs.safeBoolean(KEY_ENABLED, true),
            preset = preset,
            autoMode = prefs.safeBoolean(KEY_AUTO_MODE, true),
            speed = prefs.safeFloat(speedKey(preset), 1f).finiteCoerceIn(SPEED_MIN, SPEED_MAX, 1f),
            intensity = prefs.safeFloat(intensityKey(preset), 0.8f)
                .finiteCoerceIn(INTENSITY_MIN, INTENSITY_MAX, 0.8f),
        )
        hydrated = true
    }

    @Synchronized
    fun setEnabled(context: Context, value: Boolean) {
        hydrate(context)
        _settings.value = _settings.value.copy(enabled = value)
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()
    }

    /** Switch preset, restoring that preset's own saved speed/intensity. */
    @Synchronized
    fun setPreset(context: Context, preset: EdgeLightPreset) {
        hydrate(context)
        val prefs = prefs(context)
        _settings.value = _settings.value.copy(
            preset = preset,
            speed = prefs.safeFloat(speedKey(preset), 1f).finiteCoerceIn(SPEED_MIN, SPEED_MAX, 1f),
            intensity = prefs.safeFloat(intensityKey(preset), 0.8f)
                .finiteCoerceIn(INTENSITY_MIN, INTENSITY_MAX, 0.8f),
        )
        prefs.edit().putString(KEY_PRESET, preset.name).apply()
    }

    @Synchronized
    fun setAutoMode(context: Context, value: Boolean) {
        hydrate(context)
        _settings.value = _settings.value.copy(autoMode = value)
        prefs(context).edit().putBoolean(KEY_AUTO_MODE, value).apply()
    }

    /** Saved against the currently selected preset. */
    @Synchronized
    fun setSpeed(context: Context, value: Float) {
        hydrate(context)
        val clamped = value.finiteCoerceIn(SPEED_MIN, SPEED_MAX, 1f)
        _settings.value = _settings.value.copy(speed = clamped)
        prefs(context).edit().putFloat(speedKey(_settings.value.preset), clamped).apply()
    }

    /** Saved against the currently selected preset. */
    @Synchronized
    fun setIntensity(context: Context, value: Float) {
        hydrate(context)
        val clamped = value.finiteCoerceIn(INTENSITY_MIN, INTENSITY_MAX, 0.8f)
        _settings.value = _settings.value.copy(intensity = clamped)
        prefs(context).edit().putFloat(intensityKey(_settings.value.preset), clamped).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
