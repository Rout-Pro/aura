package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeviceHub
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.mcp.McpHealthRegistry
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.mcp.McpServerHealth

/**
 * Command Center — the AURA 4.0 hub inside the Agent section.
 * Organised groups, real counts, honest NOT CONFIGURED labels.
 * Existing screens (Brain, MCP, Activity, Memory, Notes) are linked,
 * never duplicated.
 */
@Composable
fun CommandCenterScreen(
    onBack: () -> Unit,
    onOpenAgentNetwork: () -> Unit,
    onOpenWorkspace: () -> Unit,
    onOpenKnowledgeHub: () -> Unit,
    onOpenCreatorStudio: () -> Unit,
    onOpenWebResearch: () -> Unit,
    onOpenModelManager: () -> Unit,
    onOpenWorkflowBuilder: () -> Unit,
    onOpenDeviceIntelligence: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenIntelligence: () -> Unit,
    onOpenBrain: () -> Unit,
    onOpenMcpCenter: () -> Unit,
    onOpenActivity: () -> Unit,
    onOpenMemory: () -> Unit,
    // v18 entries; optional so existing call sites stay valid.
    onOpenMemoryGraph: () -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    onOpenLiveVision: () -> Unit = {},
    onOpenHomeControl: () -> Unit = {},
    // v19 entries; optional so existing call sites stay valid.
    onOpenWorldMonitor: () -> Unit = {},
    onOpenFileTools: () -> Unit = {},
    onOpenBackgroundJobs: () -> Unit = {},
    onOpenVideoEdit: () -> Unit = {},
    // v36 HUD Command Center; optional so existing call sites stay valid.
    onOpenHudCenter: () -> Unit = {},
) {
    val context = LocalContext.current
    val scheme = rememberMonoScheme()
    val projects by EcosystemStore.projects.collectAsStateWithLifecycle()
    val documents by EcosystemStore.documents.collectAsStateWithLifecycle()
    val workflows by EcosystemStore.workflows.collectAsStateWithLifecycle()
    val creative by EcosystemStore.creative.collectAsStateWithLifecycle()
    val working by AgentNetwork.working.collectAsStateWithLifecycle()
    val mcpHealth by McpHealthRegistry.health.collectAsStateWithLifecycle()
    val hasText by produceStateOnResume(initial = false) {
        EcosystemAi.hasTextProvider(context)
    }

    val mcpLabel = when (mcpHealth) {
        is McpServerHealth.Listening -> "MCP server listening on your local network"
        is McpServerHealth.Starting -> "MCP server starting"
        is McpServerHealth.Crashed -> "MCP server crashed — tap to see why"
        is McpServerHealth.Stopped -> "MCP server stopped"
    }

    EcoScreen(
        title = "Command Center",
        subtitle = "Iris 4.0 — your AI ecosystem, on this phone.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Hub,
                            contentDescription = null,
                            tint = com.aura.aura_ui.presentation.components.LiquidGlass.Ink,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.size(10.dp))
                        EcoTitle("Ecosystem status", modifier = Modifier.weight(1f))
                        EcoStatusPill(
                            label = if (working.isEmpty()) "IDLE" else "WORKING",
                            ready = working.isEmpty(),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    EcoBody(
                        "${projects.size} project(s) · ${documents.size} document(s) · " +
                            "${workflows.size} workflow(s) · ${creative.size} creation(s). " +
                            if (hasText) {
                                "AI provider connected."
                            } else {
                                "AI text NOT CONFIGURED — add a key in Model Manager."
                            },
                    )
                    EcoBody(mcpLabel, dim = true)
                    if (!EcosystemStore.isEncrypted) {
                        Spacer(Modifier.height(6.dp))
                        EcoBody(
                            "Warning: this phone's keystore is unavailable, so ecosystem " +
                                "data is stored without encryption.",
                        )
                    }
                }
            }
        }

        item { EcoSectionLabel("Command core") }
        item {
            MonoCardGroup(scheme) {
                MonoRow(
                    icon = Icons.Outlined.Hub,
                    title = "HUD Command Center",
                    subtitle = "Stocks, daily briefing, calendar, YouTube, " +
                        "meeting notes, tasks, memory — live status",
                    onClick = onOpenHudCenter,
                )
            }
        }

        item { EcoSectionLabel("Agents") }
        item {
            MonoCardGroup(scheme) {
                MonoRow(
                    icon = Icons.Outlined.SmartToy,
                    title = "Agent Network",
                    subtitle = if (working.isEmpty()) {
                        "10 specialists · orchestrator, research, creative and more"
                    } else {
                        "${working.size} agent(s) working right now"
                    },
                    onClick = onOpenAgentNetwork,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Insights,
                    title = "Intelligence",
                    subtitle = "Predictions, routines and proactive suggestions (3.0)",
                    onClick = onOpenIntelligence,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Psychology,
                    title = "Brain",
                    subtitle = "The model and provider Iris thinks with",
                    onClick = onOpenBrain,
                )
            }
        }

        item { EcoSectionLabel("Workspace") }
        item {
            MonoCardGroup(scheme) {
                MonoRow(
                    icon = Icons.Outlined.Folder,
                    title = "Personal Workspace",
                    subtitle = "Projects, tasks, notes, research and creations",
                    onClick = onOpenWorkspace,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.AutoAwesome,
                    title = "Knowledge Hub",
                    subtitle = "Your documents — import, search, ask with sources",
                    onClick = onOpenKnowledgeHub,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Palette,
                    title = "Creator Studio",
                    subtitle = "Images, captions, scripts — video NOT CONFIGURED",
                    onClick = onOpenCreatorStudio,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.PhotoCamera,
                    title = "Live Vision",
                    subtitle = "Screen commentary + camera vision, only when you ask",
                    onClick = onOpenLiveVision,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Search,
                    title = "Web Intelligence",
                    subtitle = "Research with sources and citations",
                    onClick = onOpenWebResearch,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Public,
                    title = "World Monitor",
                    subtitle = "Live headlines on a world map, with an AI news digest",
                    onClick = onOpenWorldMonitor,
                )
            }
        }

        item { EcoSectionLabel("Build & automate") }
        item {
            MonoCardGroup(scheme) {
                MonoRow(
                    icon = Icons.Outlined.Timeline,
                    title = "Workflow Builder",
                    subtitle = "Steps, approvals, run history",
                    onClick = onOpenWorkflowBuilder,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.History,
                    title = "Automation History",
                    subtitle = "Past agent sessions and activity",
                    onClick = onOpenActivity,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.DeviceHub,
                    title = "Model Manager",
                    subtitle = "Providers, keys, routing and fallback",
                    onClick = onOpenModelManager,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Schedule,
                    title = "Background Jobs",
                    subtitle = "Scheduled research you create — nothing runs until you do",
                    onClick = onOpenBackgroundJobs,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.FolderOpen,
                    title = "File Tools",
                    subtitle = "Organise, duplicates and large files — only in a folder you pick",
                    onClick = onOpenFileTools,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Movie,
                    title = "Video Auto-Edit",
                    subtitle = "Pick a video and Iris edits it on this phone",
                    onClick = onOpenVideoEdit,
                )
            }
        }

        item { EcoSectionLabel("Device & trust") }
        item {
            MonoCardGroup(scheme) {
                MonoRow(
                    icon = Icons.Outlined.PhoneAndroid,
                    title = "Device Intelligence",
                    subtitle = "Battery, network, storage, permissions",
                    onClick = onOpenDeviceIntelligence,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Security,
                    title = "Security & Audit",
                    subtitle = "Permissions, audit log, duplicate review",
                    onClick = onOpenSecurity,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Hub,
                    title = "MCP Ecosystem",
                    subtitle = mcpLabel,
                    onClick = onOpenMcpCenter,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Memory,
                    title = "Memory",
                    subtitle = "Memories, commitments and learnings",
                    onClick = onOpenMemory,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Hub,
                    title = "Memory Graph",
                    subtitle = "Your memories, reminders and documents as a network",
                    onClick = onOpenMemoryGraph,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.SmartToy,
                    title = "Character & Wallpaper",
                    subtitle = "Animated companion on Home + Iris live wallpaper",
                    onClick = onOpenCharacter,
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Home,
                    title = "Home Control",
                    subtitle = "Phone controls & scenes — house devices NOT CONFIGURED",
                    onClick = onOpenHomeControl,
                )
            }
        }
    }
}
