package com.aura.aura_ui.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * App preference switches that Settings actually offers. Every switch here
 * is persisted and read by a real consumer — no mock/dead toggles:
 *  - haptics → HapticUtils
 *  - notifications → alert notifiers (suggestions, routines, reminders,
 *    MCP approval/health) check [notificationsEnabled] before posting
 *  - screen capture → AuraAccessibilityService / ScreenCaptureManager
 *  - edge glow → AuraOverlayService
 *  - wake word → WakeWordListeningService start/stop at the toggle sites
 */
object ThemeManager {
    private const val PREFS = "aura_settings"
    private const val KEY_NOTIFICATIONS = "notifications_enabled"

    private val _enableHapticFeedback = MutableStateFlow(true)
    val enableHapticFeedback: StateFlow<Boolean> = _enableHapticFeedback.asStateFlow()

    private val _enableNotifications = MutableStateFlow(true)
    val enableNotifications: StateFlow<Boolean> = _enableNotifications.asStateFlow()

    private val _enableScreenCapture = MutableStateFlow(true)
    val enableScreenCapture: StateFlow<Boolean> = _enableScreenCapture.asStateFlow()

    // Rim glow around the screen edge while AURA is open or running
    // (com.aura.aura_ui.overlay.EdgeGlow). Purely cosmetic — off costs no function.
    private val _enableEdgeGlow = MutableStateFlow(true)
    val enableEdgeGlow: StateFlow<Boolean> = _enableEdgeGlow.asStateFlow()

    // Wake word detection preference
    private val _enableWakeWord = MutableStateFlow(false)
    val enableWakeWord: StateFlow<Boolean> = _enableWakeWord.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    /**
     * Load *only* the edge-lighting pref, for callers with no Activity behind them
     * (AuraOverlayService can start from boot or the wake-word service). Deliberately
     * not [initialize]: that re-reads every persisted pref, which mid-session would
     * clobber in-memory state.
     */
    fun hydrateEdgeGlow(context: Context) {
        if (appContext == null) appContext = context.applicationContext
        _enableEdgeGlow.value = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .safeBoolean("edge_glow_enabled", true)
    }

    /**
     * Initialize ThemeManager with saved preferences from SharedPreferences.
     * Call this from Application.onCreate() or MainActivity.
     */
    fun initialize(context: Context) {
        appContext = context.applicationContext
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _enableWakeWord.value = prefs.safeBoolean("wake_word_enabled", false)
        _enableScreenCapture.value = prefs.safeBoolean("screen_capture_enabled", true)
        _enableEdgeGlow.value = prefs.safeBoolean("edge_glow_enabled", true)
        _enableHapticFeedback.value = prefs.safeBoolean("haptic_feedback_enabled", true)
        _enableNotifications.value = prefs.safeBoolean(KEY_NOTIFICATIONS, true)
    }

    /** Persisted: a haptics choice that resets on restart reads as a bug. */
    fun updateHapticFeedback(enabled: Boolean) {
        _enableHapticFeedback.value = enabled
        persist("haptic_feedback_enabled", enabled)
    }

    /**
     * Persisted, and enforced: alert notifiers call [notificationsEnabled]
     * before posting, so OFF really means no task/approval/suggestion alerts.
     * (Foreground-service status notifications are Android-required and are
     * not gated by this switch.)
     */
    fun updateNotifications(enabled: Boolean) {
        _enableNotifications.value = enabled
        persist(KEY_NOTIFICATIONS, enabled)
    }

    /**
     * Live read for notifiers, including background ones that may run before
     * [initialize]: prefs are the source of truth, the flow mirrors them.
     */
    fun notificationsEnabled(context: Context): Boolean =
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .safeBoolean(KEY_NOTIFICATIONS, true)
        }.getOrDefault(_enableNotifications.value)

    fun updateScreenCapture(enabled: Boolean) {
        _enableScreenCapture.value = enabled
        persist("screen_capture_enabled", enabled)
    }

    /** Persisted, unlike most toggles here — a cosmetic choice that resets on restart reads as a bug. */
    fun updateEdgeGlow(enabled: Boolean) {
        _enableEdgeGlow.value = enabled
        persist("edge_glow_enabled", enabled)
    }

    fun updateWakeWord(enabled: Boolean) {
        _enableWakeWord.value = enabled
        persist("wake_word_enabled", enabled)
    }

    private fun persist(key: String, enabled: Boolean) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            ?.edit()?.putBoolean(key, enabled)?.apply()
    }
}
