package com.aura.aura_ui.data.repository

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import com.aura.aura_ui.data.preferences.safeBoolean
import com.aura.aura_ui.data.preferences.safeString
import javax.inject.Inject

/**
 * Implementation of SettingsRepository using SharedPreferences.
 */
class SettingsRepositoryImpl
    @Inject
    constructor(
        private val context: Context,
    ) : SettingsRepository {
        private val sharedPreferences: SharedPreferences =
            context.applicationContext.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)

        /** Serializes list read-modify-writes from concurrent coroutines. */
        private val lock = Any()

        private val _microphonePermission = MutableStateFlow(false)
        private val _overlayPermission = MutableStateFlow(false)
        private val _serviceRunning = MutableStateFlow(false)
        private val _serverUrl = MutableStateFlow<String?>(null)
        private val _useAutoDiscovery = MutableStateFlow(true)
        private val _serverUrls = MutableStateFlow<List<String>>(emptyList())

        init {
            // Load initial values from SharedPreferences
            _microphonePermission.value = sharedPreferences.safeBoolean("microphone_permission", false)
            _overlayPermission.value = sharedPreferences.safeBoolean("overlay_permission", false)
            _serviceRunning.value = sharedPreferences.safeBoolean("service_running", false)
            _serverUrl.value = sharedPreferences.safeString("server_url", null)
            _useAutoDiscovery.value = sharedPreferences.safeBoolean("use_auto_discovery", true)
            _serverUrls.value = loadServerUrls()
        }

        override fun observeMicrophonePermission(): Flow<Boolean> = _microphonePermission.asStateFlow()

        override suspend fun updateMicrophonePermission(granted: Boolean) {
            _microphonePermission.value = granted
            sharedPreferences.edit().putBoolean("microphone_permission", granted).apply()
        }

        override fun observeOverlayPermission(): Flow<Boolean> = _overlayPermission.asStateFlow()

        override suspend fun updateOverlayPermission(granted: Boolean) {
            _overlayPermission.value = granted
            sharedPreferences.edit().putBoolean("overlay_permission", granted).apply()
        }

        override fun observeServiceRunning(): Flow<Boolean> = _serviceRunning.asStateFlow()

        override suspend fun updateServiceRunning(running: Boolean) {
            _serviceRunning.value = running
            sharedPreferences.edit().putBoolean("service_running", running).apply()
        }

        override fun observeServerUrl(): Flow<String?> = _serverUrl.asStateFlow()

        override suspend fun updateServerUrl(url: String?) {
            val clean = url?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_URL_CHARS }
            _serverUrl.value = clean
            sharedPreferences.edit().putString("server_url", clean).apply()
        }

        override fun observeUseAutoDiscovery(): Flow<Boolean> = _useAutoDiscovery.asStateFlow()

        override suspend fun updateUseAutoDiscovery(useAutoDiscovery: Boolean) {
            _useAutoDiscovery.value = useAutoDiscovery
            sharedPreferences.edit().putBoolean("use_auto_discovery", useAutoDiscovery).apply()
        }

        override fun observeServerUrls(): Flow<List<String>> = _serverUrls.asStateFlow()

        override suspend fun getServerUrls(): List<String> = _serverUrls.value

        override suspend fun saveServerUrls(urls: List<String>) {
            val clean = urls.map { it.trim() }
                .filter { it.isNotEmpty() && it.length <= MAX_URL_CHARS }
                .distinct()
                .take(MAX_SERVER_URLS)
            synchronized(lock) {
                _serverUrls.value = clean
                sharedPreferences.edit()
                    .putString("server_urls", JSONArray(clean).toString()).apply()
            }
        }

        override suspend fun addServerUrl(url: String) {
            synchronized(lock) {
                val currentUrls = _serverUrls.value.toMutableList()
                if (!currentUrls.contains(url.trim())) {
                    currentUrls.add(url.trim())
                    val clean = currentUrls.filter { it.isNotEmpty() && it.length <= MAX_URL_CHARS }
                        .distinct().take(MAX_SERVER_URLS)
                    _serverUrls.value = clean
                    sharedPreferences.edit()
                        .putString("server_urls", JSONArray(clean).toString()).apply()
                }
            }
        }

        override suspend fun removeServerUrl(url: String) {
            synchronized(lock) {
                val clean = _serverUrls.value.filterNot { it == url }
                _serverUrls.value = clean
                sharedPreferences.edit()
                    .putString("server_urls", JSONArray(clean).toString()).apply()
            }
        }

        private companion object {
            const val MAX_SERVER_URLS = 20
            const val MAX_URL_CHARS = 2_048
        }

        private fun loadServerUrls(): List<String> {
            val jsonString = sharedPreferences.safeString("server_urls", null) ?: return emptyList()
            return try {
                val jsonArray = JSONArray(jsonString)
                (0 until minOf(jsonArray.length(), MAX_SERVER_URLS))
                    .mapNotNull { jsonArray.optString(it).takeIf { v -> v.isNotBlank() } }
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
