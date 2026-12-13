package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Model Manager: every provider AURA can use, what it is for, whether it is
 * configured, a real connection test, and the capability routing + fallback
 * order. Keys are entered here into the existing encrypted store
 * (EncryptedSharedPreferences via ProviderKeyStore) — never hardcoded,
 * never logged, never shown again after saving.
 */
@Composable
fun ModelManagerScreen(
    onBack: () -> Unit,
    onOpenBrain: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenSearchKeySettings: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    // Keystore-backed statuses: read on IO, re-read on resume and after a
    // key save (refresh), never remembered stale in composition.
    val statuses by produceStateOnResume(
        initial = emptyList<EcosystemAi.ProviderStatus>(),
        refreshKey = refresh,
    ) { EcosystemAi.providerStatuses(context) }
    val brains by produceStateOnResume(
        initial = emptyList<com.aura.aura_ui.agent.conversation.Brain>(),
        refreshKey = refresh,
    ) { EcosystemAi.textBrains(context) }
    var testResults by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var testingId by remember { mutableStateOf<String?>(null) }
    var keyDrafts by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var expandedKeyId by remember { mutableStateOf<String?>(null) }

    EcoScreen(
        title = "Model Manager",
        subtitle = "Providers, your keys, routing and fallback.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    EcoTitle("Capability routing")
                    Spacer(Modifier.height(8.dp))
                    EcoBody(
                        "AI text: " + if (brains.isEmpty()) {
                            "NOT CONFIGURED — save a provider key below."
                        } else {
                            brains.joinToString(" → ") {
                                "${it.endpoint.displayName} (${it.modelId})"
                            } + " — tried in this order, each at most once."
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "Image: Pollinations (free) · Voice: ElevenLabs → Piper → system · " +
                            "Web search: Tavily · Video: NOT CONFIGURED.",
                        dim = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "Usage and limits belong to your own provider account — Iris " +
                            "cannot see your quota, so it never invents a number.",
                        dim = true,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        item { EcoSectionLabel("Providers") }
        items(statuses, key = { it.id }) { status ->
            val isLlm = status.id !in setOf(
                "pollinations-image", "video-generation", "elevenlabs", "piper", "tavily",
            )
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(
                                status.displayName +
                                    if (status.isSelected) " · selected" else "",
                            )
                            EcoBody(status.capability, dim = true)
                        }
                        EcoStatusPill(
                            label = if (status.configured) "READY" else "NOT CONFIGURED",
                            ready = status.configured,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    EcoBody(status.detail, dim = true)

                    testResults[status.id]?.let { result ->
                        Spacer(Modifier.height(8.dp))
                        EcoBody(result)
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoButton(
                            text = if (testingId == status.id) "Testing…" else "Test connection",
                            enabled = testingId == null,
                        ) {
                            testingId = status.id
                            scope.launch {
                              try {
                                val result = EcosystemAi.testProvider(context, status.id)
                                testResults = testResults + (status.id to result)
                                EcosystemStore.audit(
                                    context, "Model Manager",
                                    "Connection test", status.displayName,
                                    outcome = if (result.startsWith("Connected") ||
                                        result.startsWith("Ready")
                                    ) {
                                        "ok"
                                    } else {
                                        "not completed"
                                    },
                                )
                              } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                testResults = testResults +
                                    (status.id to "Test failed: ${t.message ?: "unknown error"}")
                              } finally {
                                testingId = null
                              }
                            }
                        }
                        if (isLlm && !status.isSelected && status.configured) {
                            EcoButton("Use first") {
                                EcosystemAi.selectEndpoint(context, status.id)
                                refresh++
                            }
                        }
                    }

                    if (isLlm) {
                        Spacer(Modifier.height(10.dp))
                        if (expandedKeyId == status.id) {
                            EcoTextField(
                                value = keyDrafts[status.id] ?: "",
                                onValueChange = { value ->
                                    keyDrafts = keyDrafts + (status.id to value)
                                },
                                placeholder = "Paste your ${status.displayName} API key",
                                isPassword = true,
                            )
                            Spacer(Modifier.height(8.dp))
                            EcoBody(
                                "Stored encrypted on this phone only. Never shown again, " +
                                    "never logged, sent only to ${status.displayName}.",
                                dim = true,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                EcoPrimaryButton(
                                    "Save key",
                                    enabled = !(keyDrafts[status.id].isNullOrBlank()),
                                ) {
                                    EcosystemAi.saveLlmKey(
                                        context,
                                        status.id,
                                        keyDrafts[status.id].orEmpty(),
                                    )
                                    keyDrafts = keyDrafts - status.id
                                    expandedKeyId = null
                                    EcosystemStore.audit(
                                        context, "Model Manager", "Key saved", status.displayName,
                                    )
                                    refresh++
                                }
                                if (status.configured) {
                                    EcoButton("Remove key") {
                                        EcosystemAi.clearLlmKey(context, status.id)
                                        expandedKeyId = null
                                        refresh++
                                    }
                                }
                            }
                        } else {
                            EcoButton(if (status.configured) "Change key" else "Add key") {
                                expandedKeyId = status.id
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item { EcoSectionLabel("Related settings") }
        item {
            EcoCard {
                Column {
                    EcoBody(
                        "Model choice and generation controls live in Brain. Voice keys " +
                            "live in Voice settings. The Tavily search key lives in Settings.",
                        dim = true,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoButton("Brain", onClick = onOpenBrain)
                        EcoButton("Voice", onClick = onOpenVoiceSettings)
                        EcoButton("Search key", onClick = onOpenSearchKeySettings)
                    }
                }
            }
        }
    }
}
