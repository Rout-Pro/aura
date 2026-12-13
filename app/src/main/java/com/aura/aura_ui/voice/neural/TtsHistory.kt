package com.aura.aura_ui.voice.neural

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Opt-in history of spoken utterances (Iris v21) — metadata only.
 *
 * What is stored per entry: when, which engine, which voice, how many
 * characters, how long it played. The spoken text and the audio are never
 * stored, by construction: [Entry] has no field that could hold them.
 * Recording is off until the user turns it on ([setEnabled]); turning it
 * off again clears what was collected. At most [MAX_ENTRIES] entries are
 * kept, newest first, in a private SharedPreferences file.
 */
object TtsHistory {

    data class Entry(
        val timestampMs: Long,
        val engine: String,
        val voice: String,
        val charCount: Int,
        val durationMs: Long,
    )

    const val MAX_ENTRIES = 50

    private const val PREFS = "aura_tts_history"
    private const val KEY_ENABLED = "history_enabled"
    private const val KEY_ENTRIES = "history_entries"
    private const val MAX_LABEL_CHARS = 64

    private val lock = Any()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    /** Turning history off also erases everything collected so far. */
    fun setEnabled(context: Context, enabled: Boolean) {
        synchronized(lock) {
            val edit = prefs(context).edit().putBoolean(KEY_ENABLED, enabled)
            if (!enabled) edit.remove(KEY_ENTRIES)
            edit.apply()
        }
    }

    /**
     * Record one finished utterance. Returns false (and stores nothing)
     * when the user has not opted in. [engine]/[voice] are labels such as
     * "ElevenLabs"/"Rachel" or "Piper"/voice id — never the spoken text.
     */
    fun record(
        context: Context,
        engine: String,
        voice: String,
        charCount: Int,
        durationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        synchronized(lock) {
            if (!isEnabled(context)) return false
            val entry = sanitize(Entry(nowMs, engine, voice, charCount, durationMs))
            val updated = appended(entries(context), entry)
            prefs(context).edit().putString(KEY_ENTRIES, encode(updated)).apply()
            return true
        }
    }

    /** Newest first; empty when nothing was recorded (or data is unreadable). */
    fun entries(context: Context): List<Entry> =
        decode(prefs(context).getString(KEY_ENTRIES, null))

    /** Delete one entry (first exact match). True when something was removed. */
    fun delete(context: Context, entry: Entry): Boolean {
        synchronized(lock) {
            val current = entries(context)
            val index = current.indexOf(entry)
            if (index < 0) return false
            val updated = current.toMutableList().apply { removeAt(index) }
            prefs(context).edit().putString(KEY_ENTRIES, encode(updated)).apply()
            return true
        }
    }

    /** Erase all entries; the opt-in setting itself is left as it is. */
    fun clear(context: Context) {
        synchronized(lock) {
            prefs(context).edit().remove(KEY_ENTRIES).apply()
        }
    }

    // ─── Pure core (unit-tested without Android) ─────────────────────────

    internal fun sanitize(entry: Entry): Entry = entry.copy(
        engine = entry.engine.trim().take(MAX_LABEL_CHARS),
        voice = entry.voice.trim().take(MAX_LABEL_CHARS),
        charCount = entry.charCount.coerceAtLeast(0),
        durationMs = entry.durationMs.coerceAtLeast(0),
    )

    /** [entry] at the head, older entries trimmed to [MAX_ENTRIES]. */
    internal fun appended(existing: List<Entry>, entry: Entry): List<Entry> =
        (listOf(entry) + existing).take(MAX_ENTRIES)

    internal fun encode(entries: List<Entry>): String {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject()
                    .put("t", e.timestampMs)
                    .put("engine", e.engine)
                    .put("voice", e.voice)
                    .put("chars", e.charCount)
                    .put("durationMs", e.durationMs),
            )
        }
        return array.toString()
    }

    /** Tolerant: null/blank/corrupt input decodes to an empty history. */
    internal fun decode(json: String?): List<Entry> {
        if (json.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<Entry>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            out += sanitize(
                Entry(
                    timestampMs = obj.optLong("t"),
                    engine = obj.optString("engine"),
                    voice = obj.optString("voice"),
                    charCount = obj.optInt("chars"),
                    durationMs = obj.optLong("durationMs"),
                ),
            )
            if (out.size >= MAX_ENTRIES) break
        }
        return out
    }
}
