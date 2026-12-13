package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Security
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.mcp.McpHealthRegistry
import com.aura.mcp.McpServerHealth

/**
 * Security & Audit: unified permission status, MCP health, the ecosystem
 * audit log, prompt-injection protection status, and duplicate review
 * (user decides — nothing is ever auto-merged).
 */
@Composable
fun SecurityScreen(
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenMcpCenter: () -> Unit,
) {
    val context = LocalContext.current
    val audit by EcosystemStore.audit.collectAsStateWithLifecycle()
    val documents by EcosystemStore.documents.collectAsStateWithLifecycle()
    val links by EcosystemStore.links.collectAsStateWithLifecycle()
    val mcpHealth by McpHealthRegistry.health.collectAsStateWithLifecycle()
    // Snapshot + duplicate/injection scans are IO/heavy: off the main
    // thread, and the permission verdict refreshes on resume instead of
    // going stale after a trip to system settings.
    val device by produceStateOnResume<DeviceIntelligence.Snapshot?>(initial = null) {
        DeviceIntelligence.snapshot(context)
    }
    var duplicates by remember {
        mutableStateOf<List<EcosystemLogic.DuplicatePair>>(emptyList())
    }
    var injectionDocs by remember { mutableStateOf<List<EcoDocument>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(documents, links) {
        val computed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            EcosystemLogic.findDuplicates(EcosystemStore.allItemRefs()) to
                documents.filter {
                    EcosystemLogic.looksLikeInjection(it.text.take(30_000))
                }
        }
        duplicates = computed.first
        injectionDocs = computed.second
    }
    var dismissedDuplicates by remember { mutableStateOf<Set<String>>(emptySet()) }
    val now = System.currentTimeMillis()

    val mcpLabel = when (val health = mcpHealth) {
        is McpServerHealth.Listening ->
            "Listening on your local network (port ${health.port}). " +
                "Only paired clients on your network can connect."
        is McpServerHealth.Starting -> "Starting…"
        is McpServerHealth.Crashed -> "Crashed: ${health.reason}"
        is McpServerHealth.Stopped -> "Stopped. No external client can connect."
    }

    EcoScreen(
        title = "Security & Audit",
        subtitle = "Permissions, protection and a local audit trail.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    Row {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle("Permissions")
                            EcoBody(
                                "${device?.permissionsGranted ?: 0} of ${device?.permissionsTotal ?: 0} granted · " +
                                    if (device?.corePermissionsHealthy == true) {
                                        "core permissions healthy"
                                    } else {
                                        "some core permissions missing"
                                    },
                                dim = true,
                            )
                        }
                        EcoStatusPill(
                            label = if (device?.corePermissionsHealthy == true) "HEALTHY" else "CHECK",
                            ready = device?.corePermissionsHealthy == true,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    EcoButton("Review permissions", onClick = onOpenPermissions)
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item {
            EcoCard {
                Column {
                    EcoTitle("MCP / API ecosystem")
                    Spacer(Modifier.height(6.dp))
                    EcoBody(mcpLabel, dim = true)
                    Spacer(Modifier.height(12.dp))
                    EcoButton("Open MCP Center", onClick = onOpenMcpCenter)
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item {
            EcoCard {
                Column {
                    EcoTitle("Prompt-injection protection")
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "Imported documents and web content are untrusted data. They can be " +
                            "searched and quoted, but they can never authorize an action, " +
                            "skip a confirmation, or read your keys.",
                        dim = true,
                    )
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        if (injectionDocs.isEmpty()) {
                            "No imported document currently contains instruction-like text."
                        } else {
                            "${injectionDocs.size} document(s) contain instruction-like text " +
                                "and are flagged in Knowledge Hub: " +
                                injectionDocs.joinToString { it.name }
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "Ecosystem storage: " + if (EcosystemStore.isEncrypted) {
                            "encrypted on this phone (AES-256, Keystore)."
                        } else {
                            "WARNING — keystore unavailable on this phone, stored unencrypted."
                        },
                        dim = true,
                    )
                }
            }
        }

        item { EcoSectionLabel("Duplicate review (${duplicates.size})") }
        if (duplicates.isEmpty()) {
            item {
                EcoCard {
                    EcoBody(
                        "No possible duplicates found across projects, notes, documents " +
                            "and creations.",
                        dim = true,
                    )
                }
            }
        }
        items(
            duplicates.filter { "${it.a.id}-${it.b.id}" !in dismissedDuplicates }.take(10),
            key = { "${it.a.id}-${it.b.id}" },
        ) { pair ->
            EcoCard {
                Column {
                    EcoTitle("Possible duplicate — your call")
                    Spacer(Modifier.height(6.dp))
                    EcoBody("• ${pair.a.kind}: ${pair.a.label}")
                    EcoBody("• ${pair.b.kind}: ${pair.b.label}")
                    EcoBody(
                        "${pair.reason} · ${(pair.score * 100).toInt()}% similar. " +
                            "Iris never merges automatically.",
                        dim = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row {
                        EcoButton("Link as related") {
                            EcosystemStore.addLink(context, pair.a, pair.b, "possible duplicate")
                            dismissedDuplicates = dismissedDuplicates + "${pair.a.id}-${pair.b.id}"
                        }
                        Spacer(Modifier.size(10.dp))
                        EcoButton("Not duplicates") {
                            dismissedDuplicates = dismissedDuplicates + "${pair.a.id}-${pair.b.id}"
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        item { EcoSectionLabel("Audit history (${audit.size})") }
        if (audit.isEmpty()) {
            item {
                EcoEmptyState(
                    Icons.Outlined.Security,
                    "No audit entries yet",
                    "Ecosystem actions — imports, creations, workflow runs, key changes — " +
                        "are logged here, on this phone only.",
                )
            }
        }
        items(audit.take(40), key = { it.id }) { entry ->
            EcoCard {
                Column {
                    Row {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle("${entry.actor} — ${entry.action}")
                            if (entry.detail.isNotBlank()) {
                                EcoBody(entry.detail, dim = true)
                            }
                        }
                        EcoStatusPill(
                            label = entry.outcome.uppercase(),
                            ready = entry.outcome == "ok",
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    EcoBody(EcosystemLogic.relativeTime(entry.atEpochMs, now), dim = true)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
