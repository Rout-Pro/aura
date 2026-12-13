package com.aura.aura_ui.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One quick note the user saved from the Quick Notes screen (typed or dictated). */
data class QuickNote(
    val id: String,
    val text: String,
    val atEpochMs: Long,
)

/**
 * Quick Notes — short notes kept only on this device, newest first.
 *
 * Follows the [RecentCommandsStore] pattern: a process-global [StateFlow]
 * backed by the shared `aura_settings` SharedPreferences, hydrated once per
 * process. Nothing leaves the phone; there is no sync and no account.
 */
object QuickNotesStore {
    private const val PREFS_NAME = "aura_settings"
    private const val KEY_NOTES = "quick_notes_json"

    /** Stored cap; older notes drop off once the list grows past this. */
    const val MAX_STORED = 100

    /** One note cannot bloat the shared prefs file without bound. */
    const val MAX_NOTE_CHARS = 4_000

    private val _notes = MutableStateFlow<List<QuickNote>>(emptyList())

    /** Newest first. Empty until [hydrate] runs or the first note is saved. */
    val notes: StateFlow<List<QuickNote>> = _notes.asStateFlow()

    @Volatile
    private var hydrated = false

    /** Load the persisted list once per process. Safe to call from any screen. */
    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val raw = prefs(context).safeString(KEY_NOTES, null)
        _notes.value = raw?.let { decode(it) } ?: emptyList()
        hydrated = true
    }

    /** Save [text] as the newest note. Blank text is ignored. Returns the saved note, if any. */
    @Synchronized
    fun add(
        context: Context,
        text: String,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): QuickNote? {
        val clean = text.trim().take(MAX_NOTE_CHARS)
        if (clean.isBlank()) return null
        hydrate(context)
        val note = QuickNote(id = UUID.randomUUID().toString(), text = clean, atEpochMs = nowEpochMs)
        persist(context, (listOf(note) + _notes.value).take(MAX_STORED))
        return note
    }

    /** Delete the note with [id]. Unknown ids are a no-op. */
    @Synchronized
    fun delete(context: Context, id: String) {
        hydrate(context)
        val updated = _notes.value.filterNot { it.id == id }
        if (updated.size != _notes.value.size) persist(context, updated)
    }

    private fun persist(context: Context, list: List<QuickNote>) {
        _notes.value = list
        prefs(context).edit().putString(KEY_NOTES, encode(list)).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    internal fun encode(list: List<QuickNote>): String {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("t", it.text)
                    .put("at", it.atEpochMs),
            )
        }
        return array.toString()
    }

    internal fun decode(raw: String): List<QuickNote> = runCatching {
        val array = JSONArray(raw)
        buildList<QuickNote> {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val text = obj.optString("t").trim()
                val at = obj.optLong("at", 0L)
                if (id.isNotEmpty() && text.isNotEmpty() && at > 0L &&
                    this.none { note -> note.id == id }
                ) {
                    add(QuickNote(id.take(64), text.take(MAX_NOTE_CHARS), at))
                }
            }
        }.take(MAX_STORED)
    }.getOrDefault(emptyList())
}
