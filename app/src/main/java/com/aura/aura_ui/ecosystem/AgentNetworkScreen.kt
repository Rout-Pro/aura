package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.DeviceHub
import androidx.compose.material.icons.outlined.FactCheck
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.launch

private fun roleIcon(role: AgentNetwork.RoleId): ImageVector = when (role) {
    AgentNetwork.RoleId.ORCHESTRATOR -> Icons.Outlined.Hub
    AgentNetwork.RoleId.RESEARCH -> Icons.Outlined.Search
    AgentNetwork.RoleId.AUTOMATION -> Icons.Outlined.Construction
    AgentNetwork.RoleId.CREATIVE -> Icons.Outlined.Palette
    AgentNetwork.RoleId.CODING -> Icons.Outlined.Code
    AgentNetwork.RoleId.MEMORY -> Icons.Outlined.Memory
    AgentNetwork.RoleId.KNOWLEDGE -> Icons.Outlined.School
    AgentNetwork.RoleId.WORKFLOW -> Icons.Outlined.Timeline
    AgentNetwork.RoleId.VERIFICATION -> Icons.Outlined.FactCheck
    AgentNetwork.RoleId.MODEL_ROUTING -> Icons.Outlined.DeviceHub
}

/**
 * Agent Network screen: who does what, who is working right now, and the
 * last real result per specialist. Run a request through the orchestrator
 * or straight to one specialist.
 */
@Composable
fun AgentNetworkScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val working by AgentNetwork.working.collectAsStateWithLifecycle()
    val lastResult by AgentNetwork.lastResult.collectAsStateWithLifecycle()
    val availability by produceStateOnResume(
        initial = emptyMap<AgentNetwork.RoleId, String>(),
    ) { AgentNetwork.availability(context) }

    var request by remember { mutableStateOf("") }
    var selectedRole by remember { mutableStateOf(AgentNetwork.RoleId.ORCHESTRATOR) }
    var running by remember { mutableStateOf(false) }
    var resultText by remember { mutableStateOf("") }
    var resultSources by remember { mutableStateOf<List<String>>(emptyList()) }
    var saveConfirm by remember { mutableStateOf(false) }

    EcoScreen(
        title = "Agent Network",
        subtitle = "One orchestrator, specialised agents, real status.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    EcoTitle("Give the network a task")
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "The orchestrator routes it to the right specialist. " +
                            "Consequential actions still ask you first — no agent can skip that.",
                        dim = true,
                    )
                    Spacer(Modifier.height(12.dp))
                    EcoTextField(
                        value = request,
                        onValueChange = { request = it },
                        placeholder = "e.g. Research the best budget phone under 15000",
                        singleLine = false,
                        minLines = 2,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EcoChip(
                            "Orchestrator",
                            selectedRole == AgentNetwork.RoleId.ORCHESTRATOR,
                        ) { selectedRole = AgentNetwork.RoleId.ORCHESTRATOR }
                        EcoChip(
                            "Research",
                            selectedRole == AgentNetwork.RoleId.RESEARCH,
                        ) { selectedRole = AgentNetwork.RoleId.RESEARCH }
                        EcoChip(
                            "Creative",
                            selectedRole == AgentNetwork.RoleId.CREATIVE,
                        ) { selectedRole = AgentNetwork.RoleId.CREATIVE }
                        EcoChip(
                            "Knowledge",
                            selectedRole == AgentNetwork.RoleId.KNOWLEDGE,
                        ) { selectedRole = AgentNetwork.RoleId.KNOWLEDGE }
                    }
                    Spacer(Modifier.height(12.dp))
                    EcoPrimaryButton(
                        text = if (running) "Working…" else "Run",
                        enabled = !running && request.isNotBlank(),
                    ) {
                        running = true
                        resultText = ""
                        resultSources = emptyList()
                        scope.launch {
                            try {
                                val result = AgentNetwork.run(context, selectedRole, request)
                                resultText = when (result) {
                                    is AgentNetwork.RoleResult.Ok -> result.text
                                    is AgentNetwork.RoleResult.NotConfigured -> result.message
                                    is AgentNetwork.RoleResult.Failed -> result.message
                                }
                                resultSources = (result as? AgentNetwork.RoleResult.Ok)?.sources
                                    ?: emptyList()
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                resultText = "Run failed: ${t.message ?: "unknown error"}"
                            } finally {
                                running = false
                            }
                        }
                    }
                }
            }
        }

        if (resultText.isNotBlank()) {
            item { EcoSectionLabel("Result") }
            item {
                EcoCard {
                    Column {
                        EcoBody(resultText)
                        if (resultSources.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            EcoTitle("Sources")
                            resultSources.forEach { source ->
                                Spacer(Modifier.height(4.dp))
                                EcoBody("• $source", dim = true)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EcoButton("Save to notes") { saveConfirm = true }
                        }
                    }
                }
            }
        }

        item { EcoSectionLabel("Specialists") }
        items(AgentNetwork.roles, key = { it.id.name }) { role ->
            val isWorking = role.id in working
            val status = availability[role.id] ?: "Ready"
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            roleIcon(role.id),
                            contentDescription = null,
                            tint = LiquidGlass.Ink,
                            modifier = Modifier.size(19.dp),
                        )
                        Spacer(Modifier.size(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(role.title)
                            EcoBody(role.capability, dim = true)
                        }
                        EcoStatusPill(
                            label = when {
                                isWorking -> "WORKING"
                                status == "Ready" -> "READY"
                                else -> "NOT CONFIGURED"
                            },
                            ready = !isWorking && status == "Ready",
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    EcoBody("Needs: ${role.needsProvider} · $status", dim = true)
                    lastResult[role.id]?.let { last ->
                        Spacer(Modifier.height(4.dp))
                        EcoBody("Last result: $last")
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = LiquidGlass.InkDim,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.size(8.dp))
                        EcoTitle("How the network stays honest")
                    }
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "Deterministic work runs in code, not through a model. AI work uses " +
                            "your one configured provider with fallback — never duplicate paid " +
                            "calls for the same request. Research results are cached for " +
                            "10 minutes. No role can post, send, delete or pay without your " +
                            "confirmation.",
                        dim = true,
                    )
                }
            }
        }
    }

    if (saveConfirm) {
        EcoConfirmDialog(
            title = "Save to notes?",
            message = "Save this result as a workspace note and a quick note?",
            confirmText = "Save",
            onConfirm = {
                EcosystemStore.addNote(
                    context,
                    projectId = "",
                    title = request.take(48).ifBlank { "Agent result" },
                    body = resultText + if (resultSources.isNotEmpty()) {
                        "\n\nSources:\n" + resultSources.joinToString("\n")
                    } else {
                        ""
                    },
                    sourceLabel = "Saved from Agent Network",
                )
                QuickNotesStore.add(context, resultText.take(500))
                saveConfirm = false
            },
            onDismiss = { saveConfirm = false },
        )
    }
}
