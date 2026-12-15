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
    "Deepgram" to "Speech-to-text — not wired yet. Iris listens with Gemini Live / on-device speech.",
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
