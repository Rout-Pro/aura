package com.aura.aura_ui.hud

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

// ============================================================================
// HUD KEYS (Iris v36) — the user's own keys for connected services:
// YouTube Data API key + channel, OpenWeather key + city. Same encrypted
// file as the other key stores ("aura_secure_keys"), distinct key names,
// same self-heal as TavilyKeyStore. Keys are entered in-app only
// (Settings → API Keys → Connected services), never in chat, never logged,
// never shown unmasked, and only ever sent to their own provider.
// Without a key the feature is honestly NOT CONFIGURED — no fake data.
// ============================================================================

class HudKeys(context: Context) {

    private val prefs: SharedPreferences = open(context.applicationContext)

    private fun open(appContext: Context): SharedPreferences {
        fun encrypted(): SharedPreferences {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        }
        runCatching { encrypted() }.onSuccess { return it }
            .onFailure {
                Log.w(TAG, "EncryptedSharedPreferences unavailable; resetting and retrying", it)
            }
        appContext.deleteSharedPreferences(PREFS_NAME)
        return runCatching { encrypted() }.getOrElse { t ->
            Log.w(TAG, "EncryptedSharedPreferences still unavailable, plain fallback", t)
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    // ── YouTube ──────────────────────────────────────────────────────────

    fun youtubeApiKey(): String? =
        prefs.getString(KEY_YOUTUBE, null)?.takeIf { it.isNotBlank() }

    fun setYoutubeApiKey(value: String): Boolean =
        prefs.edit().putString(KEY_YOUTUBE, value.trim()).commit()

    fun clearYoutubeApiKey(): Boolean = prefs.edit().remove(KEY_YOUTUBE).commit()

    fun youtubeConfigured(): Boolean = youtubeApiKey() != null

    /** Channel handle ("@name"), channel id ("UC…") or legacy username. */
    fun youtubeChannel(): String? =
        prefs.getString(KEY_YT_CHANNEL, null)?.takeIf { it.isNotBlank() }

    fun setYoutubeChannel(value: String): Boolean =
        prefs.edit().putString(KEY_YT_CHANNEL, value.trim()).commit()

    // ── Weather (OpenWeather) ────────────────────────────────────────────

    fun weatherApiKey(): String? =
        prefs.getString(KEY_WEATHER, null)?.takeIf { it.isNotBlank() }

    fun setWeatherApiKey(value: String): Boolean =
        prefs.edit().putString(KEY_WEATHER, value.trim()).commit()

    fun clearWeatherApiKey(): Boolean = prefs.edit().remove(KEY_WEATHER).commit()

    fun weatherConfigured(): Boolean = weatherApiKey() != null

    fun weatherCity(): String =
        prefs.getString(KEY_WEATHER_CITY, null)?.takeIf { it.isNotBlank() } ?: ""

    fun setWeatherCity(value: String): Boolean =
        prefs.edit().putString(KEY_WEATHER_CITY, value.trim()).commit()

    companion object {
        private const val TAG = "HudKeys"
        private const val PREFS_NAME = "aura_secure_keys"
        private const val KEY_YOUTUBE = "youtube_data_api_key"
        private const val KEY_YT_CHANNEL = "youtube_channel_ref"
        private const val KEY_WEATHER = "openweather_api_key"
        private const val KEY_WEATHER_CITY = "openweather_city"
    }
}
