package com.aura.aura_ui.data.database

import androidx.room.TypeConverter
import org.json.JSONArray

/**
 * Room type converters for List<String> ↔ JSON string.
 * Used by AuraContactEntity fields: phoneNumbers, emails, aliases.
 */
class Converters {

    @TypeConverter
    fun fromJsonString(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(value)
            // Corrupted/foreign rows: non-string entries are skipped, and
            // the list is capped so one poisoned row cannot OOM a read.
            (0 until minOf(array.length(), MAX_ITEMS))
                .mapNotNull { array.optString(it).takeIf { v -> v.isNotEmpty() } }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @TypeConverter
    fun toJsonString(list: List<String>?): String {
        if (list == null) return "[]"
        val array = JSONArray()
        list.take(MAX_ITEMS).forEach { array.put(it.take(MAX_ITEM_CHARS)) }
        return array.toString()
    }

    private companion object {
        const val MAX_ITEMS = 100
        const val MAX_ITEM_CHARS = 512
    }
}
