package com.aura.aura_ui.agent.memory

import android.content.Context

/**
 * User privacy switches for memory (Settings → Memory), both default ON because remembering
 * is the point of the feature; turning one off must be a deliberate choice.
 *
 * [learningsEnabled] gates learned navigation paths. [memoryEnabled] pauses saving new
 * conversation memory (facts, preferences, style notes, episode summaries and task logs);
 * existing memories stay readable and deletable, and reminders the user explicitly sets
 * still work. Enforced in [EncryptedMemoryService] via its saving gate, wired in
 * [memoryService] — explicit user actions in Settings → Memory (add/edit) bypass the pause.
 */
class MemoryPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("aura_memory_prefs", Context.MODE_PRIVATE)

    var learningsEnabled: Boolean
        get() = prefs.getBoolean(KEY_LEARN, true)
        set(v) { prefs.edit().putBoolean(KEY_LEARN, v).apply() }

    var memoryEnabled: Boolean
        get() = prefs.getBoolean(KEY_MEMORY, true)
        set(v) { prefs.edit().putBoolean(KEY_MEMORY, v).apply() }

    private companion object {
        const val KEY_LEARN = "learnings_enabled"
        const val KEY_MEMORY = "memory_enabled"
    }
}
