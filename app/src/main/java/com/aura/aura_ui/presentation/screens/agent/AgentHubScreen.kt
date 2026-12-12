package com.aura.aura_ui.presentation.screens.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.CharcoalCard
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.ui.theme.Capsule

// ============================================================================
// AGENT HUB — frosted liquid glass (v5/v6): the Brain as the screen's strong
// glass hero card, then grouped glass rows for capabilities & knowledge.
// Rule (spec §3): changes how the AGENT behaves → here; how the APP behaves
// → Settings.
// ============================================================================

@Composable
fun AgentHubScreen(
    onOpenBrain: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenHooks: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenIntelligence: () -> Unit = {},
    onOpenCommandCenter: () -> Unit = {},
    onOpenMcpServers: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenAmbient: () -> Unit = {},
    onOpenMarketplace: () -> Unit = {},
    onOpenPrivacyCenter: () -> Unit = {},
    onOpenReasoning: () -> Unit = {},
    onOpenSimulation: () -> Unit = {},
    onOpenCreation: () -> Unit = {},
    onOpenIdentity: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val cs = Capsule.scheme()

    AuraScreenScaffold(
        title = "Agent",
        subtitle = "How AURA thinks and acts.",
        modifier = modifier,
    ) {
        Spacer(Modifier.height(6.dp))

        // ── The Brain — the screen's strong-glass focal card.
        CharcoalCard(cs = cs, onClick = onOpenBrain) {
            Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(cs.accent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Psychology,
                            contentDescription = null,
                            tint = cs.onAccent,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "THE BRAIN",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.8.sp,
                            ),
                            color = LiquidGlass.InkFaint,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "Model & provider",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.2).sp,
                            ),
                            color = cs.onChar,
                            maxLines = 1,
                        )
                    }
                    // Arrow in a quiet glass circle — same affordance language
                    // as the row chevrons, without shouting over the title.
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(LiquidGlass.Fill)
                            .border(1.dp, LiquidGlass.StrokeSoft, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = LiquidGlass.InkDim,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Spacer(Modifier.height(11.dp))
                Text(
                    "Which AI thinks for AURA — provider, API key and model, on your own key.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = cs.onCharDim,
                )
            }
        }

        MonoSectionLabel("AURA 4.0", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Hub,
                title = "Command Center",
                subtitle = "Agent network, workspace, creator studio, models & more",
                onClick = onOpenCommandCenter,
            )
        }

        MonoSectionLabel("AURA 5.0 - 11.0", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Ambient Command Center",
                subtitle = "Presence, devices, tasks, routines & suggestions",
                onClick = onOpenAmbient,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Extension,
                title = "Agent Marketplace",
                subtitle = "Agents, integrations, templates & routines",
                onClick = onOpenMarketplace,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Psychology,
                title = "Reasoning Studio",
                subtitle = "Problem decomposition & decision support",
                onClick = onOpenReasoning,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Hub,
                title = "Simulation Studio",
                subtitle = "Scenarios, estimates & risk analysis",
                onClick = onOpenSimulation,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Construction,
                title = "Creation Studio",
                subtitle = "Software prototypes & project files",
                onClick = onOpenCreation,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Personal AI Identity",
                subtitle = "Personality, language, voice & style",
                onClick = onOpenIdentity,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Security,
                title = "Privacy Center",
                subtitle = "Devices, permissions, sync & data controls",
                onClick = onOpenPrivacyCenter,
            )
        }

        MonoSectionLabel("Capabilities", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Construction,
                title = "Tools",
                subtitle = "Everything AURA can do on this device",
                onClick = onOpenTools,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Security,
                title = "Hooks",
                subtitle = "The guard pipeline actions pass through",
                onClick = onOpenHooks,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Skills",
                subtitle = "Reusable task playbooks",
                onClick = onOpenSkills,
            )
        }

        MonoSectionLabel("Knowledge", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Memory,
                title = "Memory",
                subtitle = "Memories, commitments & learnings",
                onClick = onOpenMemory,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Intelligence",
                subtitle = "Suggestions, routines & proactive controls",
                onClick = onOpenIntelligence,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Extension,
                title = "MCP Servers",
                subtitle = "External tool servers",
                onClick = onOpenMcpServers,
            )
        }

        MonoSectionLabel("Conversation", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Voice & Companion",
                subtitle = "Gemini Live, voices, conversation",
                onClick = onOpenVoice,
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}
