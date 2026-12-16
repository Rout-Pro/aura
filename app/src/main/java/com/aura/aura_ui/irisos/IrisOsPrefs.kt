package com.aura.aura_ui.irisos

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// IRIS OS (v40) — original implementation inspired by the user's Iris OS
// reference mockup. Only the honestly-addable UI ideas were taken (Now Bar,
// Spotlight, Emotion Pad, Now Brief, Focus Timer, Glass Studio, telemetry,
// Quick Actions). No mockup code, no fake numbers, no transparent dock.
// ============================================================================

/**
 * Glass Studio settings for the Home dock material. Every value is clamped
 * inside frosted limits: tint alpha can never drop below [OPACITY_MIN], so
 * text behind the dock can never become readable (the v37 lesson), and blur
 * stays pill-bounded in the dock modifier.
 */
data class GlassStudioSettings(
    val blurDp: Float = DEFAULT_BLUR_DP,
    val rim: Float = 1f,
    val glow: Float = 1f,
    val radiusDp: Float = DEFAULT_RADIUS_DP,
    val opacity: Float = DEFAULT_OPACITY,
) {
    fun clamped(): GlassStudioSettings = copy(
        blurDp = blurDp.coerceIn(BLUR_MIN_DP, BLUR_MAX_DP),
        rim = rim.coerceIn(0f, 1f),
        glow = glow.coerceIn(0f, 1f),
        radiusDp = radiusDp.coerceIn(RADIUS_MIN_DP, RADIUS_MAX_DP),
        opacity = opacity.coerceIn(OPACITY_MIN, OPACITY_MAX),
    )

    companion object {
        const val BLUR_MIN_DP = 16f
        const val BLUR_MAX_DP = 40f
        const val DEFAULT_BLUR_DP = 38f
        const val RADIUS_MIN_DP = 20f
        const val RADIUS_MAX_DP = 30f
        const val DEFAULT_RADIUS_DP = 30f
        // Frosted floor: below 0.80 the ice tint would let scrolling text
        // read through the dock. Glass Studio can never cross it.
        const val OPACITY_MIN = 0.80f
        const val OPACITY_MAX = 0.96f
        const val DEFAULT_OPACITY = 0.88f
    }
}

object GlassStudioPrefs {
    private const val PREFS = "iris_os_glass_studio"

    private val _settings = MutableStateFlow(GlassStudioSettings())
    val settings: StateFlow<GlassStudioSettings> = _settings.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        hydrated = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _settings.value = GlassStudioSettings(
            blurDp = p.getFloat("blur", GlassStudioSettings.DEFAULT_BLUR_DP),
            rim = p.getFloat("rim", 1f),
            glow = p.getFloat("glow", 1f),
            radiusDp = p.getFloat("radius", GlassStudioSettings.DEFAULT_RADIUS_DP),
            opacity = p.getFloat("opacity", GlassStudioSettings.DEFAULT_OPACITY),
        ).clamped()
    }

    fun update(context: Context, next: GlassStudioSettings) {
        val clamped = next.clamped()
        _settings.value = clamped
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat("blur", clamped.blurDp)
            .putFloat("rim", clamped.rim)
            .putFloat("glow", clamped.glow)
            .putFloat("radius", clamped.radiusDp)
            .putFloat("opacity", clamped.opacity)
            .apply()
    }

    fun reset(context: Context) = update(context, GlassStudioSettings())
}

/**
 * Emotion XY Pad position. x: -1 playful … +1 executive.
 * y: -1 calm … +1 energetic. Persisted; mapped onto the real persona
 * intensity and appended to the persona prompt (see VoicePreferences),
 * so the pad changes how Iris actually speaks, not just a label.
 */
data class EmotionPadState(val x: Float = 0f, val y: Float = 0f) {
    fun clamped(): EmotionPadState =
        copy(x = x.coerceIn(-1f, 1f), y = y.coerceIn(-1f, 1f))

    /** Short English label for the current quadrant. */
    fun label(): String {
        val horizontal = when {
            x < -0.33f -> "Playful"
            x > 0.33f -> "Executive"
            else -> "Balanced"
        }
        val vertical = when {
            y < -0.33f -> "Calm"
            y > 0.33f -> "Energetic"
            else -> "Steady"
        }
        return "$vertical · $horizontal"
    }

    /** Persona intensity (0..1) the pad maps to: energetic/playful = warmer. */
    fun personaIntensity(): Float =
        (0.55f + y * 0.25f - x * 0.15f).coerceIn(0.1f, 0.95f)

    /** One prompt line describing the chosen tone. */
    fun promptLine(): String {
        val style = when {
            x < -0.33f -> "more playful and light, with gentle humour"
            x > 0.33f -> "more executive: crisp, direct and decision-focused"
            else -> "balanced between playful and executive"
        }
        val energy = when {
            y < -0.33f -> "calm and unhurried"
            y > 0.33f -> "energetic and upbeat"
            else -> "steady in energy"
        }
        return "Tone dial (Emotion Pad): speak $energy, $style. " +
            "This dial never overrides the persona guardrails or honesty rules."
    }
}

object EmotionPadPrefs {
    private const val PREFS = "iris_os_emotion_pad"

    private val _state = MutableStateFlow(EmotionPadState())
    val state: StateFlow<EmotionPadState> = _state.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        hydrated = true
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = EmotionPadState(
            x = p.getFloat("x", 0f),
            y = p.getFloat("y", 0f),
        ).clamped()
    }

    fun current(context: Context): EmotionPadState {
        hydrate(context)
        return _state.value
    }

    fun update(context: Context, next: EmotionPadState) {
        val clamped = next.clamped()
        _state.value = clamped
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putFloat("x", clamped.x)
            .putFloat("y", clamped.y)
            .apply()
    }
}
