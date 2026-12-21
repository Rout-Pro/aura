package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================
// API KEYS HUB (v29) — ONE easy place for every key. Gyan could not find
// where to put his model/API keys, so Settings, Settings search
// ("api key", "model", "moddel", provider names…) and the voice command
// "API key kahan daalu" all land here. Every row shows the REAL
// configured / NOT CONFIGURED state from EcosystemAi.providerStatuses
// (keys stay masked in the existing encrypted stores — never displayed,
// never logged) and tapping opens the exact screen that takes that key,
// with the Brain provider preselected. Providers with no real feature
// wired yet (Deepgram, Cloudflare, Sarvam) are listed honestly as not
// supported instead of fake fields.
// ============================================================================

/** Providers Iris does not use yet — honest rows, no fake key fields. */
internal val API_KEYS_NOT_SUPPORTED = listOf(
    "Deepgram" to "Speech-to-text — not wired yet. Sora listens with Gemini Live / on-device speech.",
    "Cloudflare" to "Workers AI — not wired yet. Use any Brain provider above.",
    "Sarvam" to "Indian-language AI — not wired yet. Hindi voice works via Gemini / Piper.",
)

@Composable
fun ApiKeysHubScreen(
    onBack: () -> Unit,
    onOpenBrainProvider: (String) -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenTavilyKey: () -> Unit,
) {
    val context = LocalContext.current
    var statuses by remember { mutableStateOf<List<EcosystemAi.ProviderStatus>>(emptyList()) }
    LaunchedEffect(Unit) {
        statuses = withContext(Dispatchers.IO) {
            runCatching { EcosystemAi.providerStatuses(context) }.getOrDefault(emptyList())
        }
    }
    val brain = statuses.filter {
        it.capability.startsWith("AI text")
    }
    val others = statuses.filter {
        it.id == "elevenlabs" || it.id == "tavily"
    }

    EcoScreen(
        title = "API Keys",
        subtitle = "Every model and service key, in one place. Tap a row to add or change its key.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    EcoTitle("Where do I put my key?")
                    Spacer(Modifier.height(4.dp))
                    EcoBody(
                        "Pick the provider below and tap it — the key field opens " +
                            "right there. Keys are stored encrypted on this phone, " +
                            "shown masked, and never sent anywhere except their own provider.",
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        item { EcoSectionLabel("Brain — model providers") }
        items(brain, key = { it.id }) { status ->
            ApiKeyRow(
                name = status.displayName + if (status.isSelected) "  ·  selected" else "",
                detail = status.detail,
                configured = status.configured,
            ) { onOpenBrainProvider(status.id) }
        }
        item {
            Spacer(Modifier.height(10.dp))
            EcoSectionLabel("Voice & search")
        }
        items(others, key = { it.id }) { status ->
            ApiKeyRow(
                name = status.displayName,
                detail = "${status.capability} · ${status.detail}",
                configured = status.configured,
            ) {
                if (status.id == "elevenlabs") onOpenVoiceSettings() else onOpenTavilyKey()
            }
        }
        item {
            Spacer(Modifier.height(10.dp))
            EcoSectionLabel("Connected services")
        }
        item { ConnectedServicesCard() }
        item {
            Spacer(Modifier.height(10.dp))
            EcoSectionLabel("Not supported yet")
        }
        items(API_KEYS_NOT_SUPPORTED, key = { it.first }) { (name, detail) ->
            ApiKeyRow(
                name = name,
                detail = "NOT SUPPORTED YET — $detail",
                configured = false,
                enabled = false,
            ) { }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun ApiKeyRow(
    name: String,
    detail: String,
    configured: Boolean,
    enabled: Boolean = true,
    onTap: () -> Unit,
) {
    EcoCard {
        Row(
            modifier = Modifier.fillMaxWidth()
                .then(if (enabled) Modifier.clickable { onTap() } else Modifier)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EcoTitle(name)
                Spacer(Modifier.height(2.dp))
                EcoBody(detail, dim = true)
            }
            Spacer(Modifier.width(10.dp))
            EcoStatusPill(
                label = when {
                    !enabled -> "NOT SUPPORTED"
                    configured -> "KEY SAVED"
                    else -> "NOT CONFIGURED"
                },
                ready = configured,
            )
        }
    }
    Spacer(Modifier.height(6.dp))
}


/**
 * v36 connected services: the user's own YouTube Data API key + channel
 * and OpenWeather key + city, saved encrypted on this phone via HudKeys.
 * Without them those features stay honestly NOT CONFIGURED.
 */
@androidx.compose.runtime.Composable
private fun ConnectedServicesCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    var youtubeKey by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf("")
    }
    var youtubeChannel by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf("")
    }
    var weatherKey by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf("")
    }
    var weatherCity by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf("")
    }
    var youtubeSaved by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    var weatherSaved by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    var note by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<String?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val keys = com.aura.aura_ui.hud.HudKeys(context)
            youtubeSaved = keys.youtubeConfigured()
            youtubeChannel = keys.youtubeChannel() ?: ""
            weatherSaved = keys.weatherConfigured()
            weatherCity = keys.weatherCity()
        }
    }
    EcoCard {
        androidx.compose.foundation.layout.Column {
            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.weight(1f),
                ) {
                    EcoTitle("YouTube Data API")
                    EcoBody(
                        "Channel subscribers/views + direct play. Free key: " +
                            "Google Cloud Console → YouTube Data API v3.",
                        dim = true,
                    )
                }
                EcoStatusPill(
                    if (youtubeSaved) "KEY SAVED" else "NOT CONFIGURED",
                    ready = youtubeSaved,
                )
            }
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(8.dp),
            )
            EcoTextField(
                value = youtubeKey,
                onValueChange = { youtubeKey = it },
                placeholder = if (youtubeSaved) {
                    "Key saved — paste to replace"
                } else {
                    "Paste YouTube Data API key"
                },
                isPassword = true,
            )
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(6.dp),
            )
            EcoTextField(
                value = youtubeChannel,
                onValueChange = { youtubeChannel = it },
                placeholder = "Your channel — e.g. @yourchannel",
            )
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(8.dp),
            )
            androidx.compose.foundation.layout.Row(
                horizontalArrangement =
                    androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                EcoPrimaryButton("Save YouTube") {
                    val keys = com.aura.aura_ui.hud.HudKeys(context)
                    if (youtubeKey.isNotBlank()) {
                        keys.setYoutubeApiKey(youtubeKey)
                        youtubeKey = ""
                    }
                    keys.setYoutubeChannel(youtubeChannel)
                    youtubeSaved = keys.youtubeConfigured()
                    note = if (youtubeSaved && youtubeChannel.isNotBlank()) {
                        "YouTube saved — channel stats ab asal numbers denge."
                    } else {
                        "Saved. Key aur channel dono chahiye stats ke liye."
                    }
                }
                if (youtubeSaved) {
                    EcoButton("Remove key") {
                        com.aura.aura_ui.hud.HudKeys(context).clearYoutubeApiKey()
                        youtubeSaved = false
                        note = "YouTube key removed."
                    }
                }
            }
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(14.dp),
            )
            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                androidx.compose.foundation.layout.Column(
                    androidx.compose.ui.Modifier.weight(1f),
                ) {
                    EcoTitle("Weather (OpenWeather)")
                    EcoBody(
                        "Real weather in your daily briefing. Free key: " +
                            "openweathermap.org → API keys.",
                        dim = true,
                    )
                }
                EcoStatusPill(
                    if (weatherSaved) "KEY SAVED" else "NOT CONFIGURED",
                    ready = weatherSaved,
                )
            }
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(8.dp),
            )
            EcoTextField(
                value = weatherKey,
                onValueChange = { weatherKey = it },
                placeholder = if (weatherSaved) {
                    "Key saved — paste to replace"
                } else {
                    "Paste OpenWeather API key"
                },
                isPassword = true,
            )
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(6.dp),
            )
            EcoTextField(
                value = weatherCity,
                onValueChange = { weatherCity = it },
                placeholder = "Your city — e.g. Delhi, IN",
            )
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(8.dp),
            )
            androidx.compose.foundation.layout.Row(
                horizontalArrangement =
                    androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
            ) {
                EcoPrimaryButton("Save weather") {
                    val keys = com.aura.aura_ui.hud.HudKeys(context)
                    if (weatherKey.isNotBlank()) {
                        keys.setWeatherApiKey(weatherKey)
                        weatherKey = ""
                    }
                    keys.setWeatherCity(weatherCity)
                    weatherSaved = keys.weatherConfigured()
                    note = if (weatherSaved && weatherCity.isNotBlank()) {
                        "Weather saved — briefing mein asal mausam aayega."
                    } else {
                        "Saved. Key aur city dono chahiye weather ke liye."
                    }
                }
                if (weatherSaved) {
                    EcoButton("Remove key") {
                        com.aura.aura_ui.hud.HudKeys(context).clearWeatherApiKey()
                        weatherSaved = false
                        note = "Weather key removed."
                    }
                }
            }
            note?.let {
                androidx.compose.foundation.layout.Spacer(
                    androidx.compose.ui.Modifier.height(8.dp),
                )
                EcoBody(it, dim = true)
            }
            androidx.compose.foundation.layout.Spacer(
                androidx.compose.ui.Modifier.height(8.dp),
            )
            EcoBody(
                "Gmail is NOT CONFIGURED: inbox access needs Google OAuth " +
                    "sign-in, not an API key — see HUD Command Center → Gmail.",
                dim = true,
            )
        }
    }
    androidx.compose.foundation.layout.Spacer(
        androidx.compose.ui.Modifier.height(6.dp),
    )
}
