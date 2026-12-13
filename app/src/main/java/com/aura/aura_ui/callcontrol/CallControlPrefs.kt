package com.aura.aura_ui.callcontrol

import android.content.Context

// ============================================================================
// CALL CONTROL PREFS (v18) — plain settings, all default OFF / private:
//   * feature itself OFF until the user turns it on and grants permissions
//   * caller announcement ON only inside the feature
//   * speaking unknown NUMBERS defaults OFF (privacy) — names only
//   * post-call summary ON only inside the feature
// The last summary text is kept so the settings screen can show it; it
// contains a name or "unknown number", never a raw number unless the user
// opted into speaking numbers.
// ============================================================================

object CallControlPrefs {

    private const val PREFS = "iris_call_control"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_ANNOUNCE_CALLER = "announce_caller"
    private const val KEY_SPEAK_NUMBER = "speak_unknown_number"
    private const val KEY_ANNOUNCE_SUMMARY = "announce_summary"
    private const val KEY_LAST_SUMMARY = "last_summary"
    private const val KEY_LAST_SUMMARY_AT = "last_summary_at_ms"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)
    fun setEnabled(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_ENABLED, value).apply()

    fun announceCaller(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ANNOUNCE_CALLER, true)

    fun setAnnounceCaller(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_ANNOUNCE_CALLER, value).apply()

    /** Privacy: OFF by default — unknown numbers are never spoken aloud. */
    fun speakUnknownNumber(context: Context): Boolean =
        prefs(context).getBoolean(KEY_SPEAK_NUMBER, false)

    fun setSpeakUnknownNumber(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_SPEAK_NUMBER, value).apply()

    fun announceSummary(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ANNOUNCE_SUMMARY, true)

    fun setAnnounceSummary(context: Context, value: Boolean) =
        prefs(context).edit().putBoolean(KEY_ANNOUNCE_SUMMARY, value).apply()

    fun lastSummary(context: Context): String? =
        prefs(context).getString(KEY_LAST_SUMMARY, null)

    fun lastSummaryAtMs(context: Context): Long =
        prefs(context).getLong(KEY_LAST_SUMMARY_AT, 0L)

    fun saveLastSummary(context: Context, text: String) {
        prefs(context).edit()
            .putString(KEY_LAST_SUMMARY, text)
            .putLong(KEY_LAST_SUMMARY_AT, System.currentTimeMillis())
            .apply()
    }
}
