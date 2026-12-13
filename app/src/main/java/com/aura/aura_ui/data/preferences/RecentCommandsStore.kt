package com.aura.aura_ui.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** One command the user actually gave AURA, with when they gave it. */
data class RecentCommand(
    val text: String,
    val atEpochMs: Long,
)

/**
 * "Aaj ki baatein" — the last few commands the user gave, persisted so Home can
 * show them (and re-run one on tap) across process death.
 *
 * Recorded from the ONE funnel every real command passes through
 * (`AuraOverlayService.executeAgent`: voice, typed, Home quick chips and
 * re-runs alike), after ask_user answers and control utterances ("pause")
 * have been peeled off — so what lands here is always a command worth
 * repeating, never an answer or a "ruko".
 *
 * Follows the [EdgeLightPrefs] pattern: a process-global [StateFlow] backed by
 * the shared `aura_settings` SharedPreferences, hydrated once per process.
 * The overlay's in-memory `recentCommands` chips are a separate, session-only
 * surface and are untouched.
 */
object RecentCommandsStore {
    private const val PREFS_NAME = "aura_settings"
    private const val KEY_COMMANDS = "recent_commands_json"

    /** Stored cap; Home shows the first [HOME_LIMIT]. */
    const val MAX_STORED = 8
    const val HOME_LIMIT = 5
    const val MAX_COMMAND_CHARS = 500

    private val _commands = MutableStateFlow<List<RecentCommand>>(emptyList())

    /** Newest first. Empty until [hydrate] runs or the first command lands. */
    val commands: StateFlow<List<RecentCommand>> = _commands.asStateFlow()

    @Volatile
    private var hydrated = false

    /** Load the persisted list once per process. Safe to call from any screen. */
    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val raw = prefs(context).safeString(KEY_COMMANDS, null)
        _commands.value = raw?.let { decode(it) } ?: emptyList()
        hydrated = true
    }

    /**
     * Record [text] as the newest command. Repeating a command moves it to the
     * front with a fresh time instead of duplicating it — a re-run from Home
     * is the same command, said again.
     */
    @Synchronized
    fun record(context: Context, text: String, nowEpochMs: Long = System.currentTimeMillis()) {
        val clean = text.trim().take(MAX_COMMAND_CHARS)
        if (clean.isBlank()) return
        hydrate(context)
        val updated = (listOf(RecentCommand(clean, nowEpochMs)) +
            _commands.value.filterNot { it.text.equals(clean, ignoreCase = true) })
            .take(MAX_STORED)
        _commands.value = updated
        prefs(context).edit().putString(KEY_COMMANDS, encode(updated)).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun encode(list: List<RecentCommand>): String {
        val array = JSONArray()
        list.forEach { array.put(JSONObject().put("t", it.text).put("at", it.atEpochMs)) }
        return array.toString()
    }

    private fun decode(raw: String): List<RecentCommand> = runCatching {
        val array = JSONArray(raw)
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val text = obj.optString("t").trim()
                val at = obj.optLong("at", 0L)
                if (text.isNotEmpty() && at > 0L) add(RecentCommand(text.take(MAX_COMMAND_CHARS), at))
            }
        }.take(MAX_STORED)
    }.getOrDefault(emptyList())
}

/**
 * The small time label beside a recent command, in the user's own mix:
 * "abhi", "5 min pehle", "2 ghante pehle", then clock time for today,
 * "kal 7:30 PM" for yesterday, and a date beyond that. Pure (clock injected)
 * so it is unit-testable without Android.
 */
object RecentCommandTime {

    fun label(atEpochMs: Long, nowEpochMs: Long): String {
        val diffMs = nowEpochMs - atEpochMs
        return when {
            diffMs < -DAY_MS -> SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
                .format(atEpochMs)
            diffMs < 60_000L -> "abhi"
            diffMs < 60 * 60_000L -> "${diffMs / 60_000L} min pehle"
            diffMs < 6 * 60 * 60_000L -> {
                val hours = diffMs / (60 * 60_000L)
                if (hours == 1L) "1 ghanta pehle" else "$hours ghante pehle"
            }
            sameDay(atEpochMs, nowEpochMs) -> "aaj ${clock(atEpochMs)}"
            sameDay(atEpochMs, nowEpochMs - DAY_MS) -> "kal ${clock(atEpochMs)}"
            else -> SimpleDateFormat("d MMM, h:mm a", Locale.ENGLISH)
                .format(atEpochMs)
        }
    }

    private const val DAY_MS = 24 * 60 * 60_000L

    private fun clock(atEpochMs: Long): String =
        SimpleDateFormat("h:mm a", Locale.ENGLISH).format(atEpochMs)

    private fun sameDay(a: Long, b: Long): Boolean {
        val ca = Calendar.getInstance().apply { timeInMillis = a }
        val cb = Calendar.getInstance().apply { timeInMillis = b }
        return ca.get(Calendar.YEAR) == cb.get(Calendar.YEAR) &&
            ca.get(Calendar.DAY_OF_YEAR) == cb.get(Calendar.DAY_OF_YEAR)
    }
}
