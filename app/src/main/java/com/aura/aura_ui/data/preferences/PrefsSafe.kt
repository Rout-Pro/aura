package com.aura.aura_ui.data.preferences

import android.content.SharedPreferences

/**
 * Corruption-tolerant SharedPreferences reads.
 *
 * A pref written by an older build (or restored from a poisoned backup) can
 * hold the wrong type for a key; the platform getters then throw
 * ClassCastException. A settings read must degrade to its default, never
 * crash the process — especially on the startup path.
 */
internal fun SharedPreferences.safeBoolean(key: String, default: Boolean): Boolean =
    runCatching { getBoolean(key, default) }.getOrDefault(default)

internal fun SharedPreferences.safeString(key: String, default: String?): String? =
    runCatching { getString(key, default) }.getOrDefault(default)

internal fun SharedPreferences.safeInt(key: String, default: Int): Int =
    runCatching { getInt(key, default) }.getOrDefault(default)

internal fun SharedPreferences.safeLong(key: String, default: Long): Long =
    runCatching { getLong(key, default) }.getOrDefault(default)

internal fun SharedPreferences.safeFloat(key: String, default: Float): Float =
    runCatching { getFloat(key, default) }.getOrDefault(default)
        .takeIf { it.isFinite() } ?: default

/** Finite-and-clamped float for slider-style settings (NaN must never persist). */
internal fun Float.finiteCoerceIn(min: Float, max: Float, fallback: Float): Float =
    if (isFinite()) coerceIn(min, max) else fallback
