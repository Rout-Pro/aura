package com.aura.aura_ui.presentation.screens.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import com.aura.aura_ui.ecosystem.AgentNetwork
import com.aura.aura_ui.ecosystem.produceStateOnResume
import com.aura.aura_ui.mcp.bridge.CustomEndpointStore
import com.aura.aura_ui.mcp.bridge.ProviderKeyStore
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.CharcoalCard
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.ui.theme.Capsule
import com.aura.aura_ui.ui.theme.CapsuleScheme

// ============================================================================
// AGENT HUB — frosted liquid glass (v5/v6): the Brain as the screen's strong
// glass hero card, then grouped glass rows for capabilities & knowledge.
// Rule (spec §3): changes how the AGENT behaves → here; how the APP behaves
// → Settings.
//
// Every 4.0/5.0-11.0 card (and the Brain) opens an honest bottom sheet first:
// what the destination really does — including its NOT CONFIGURED parts —
// then a Launch button into the real screen. Nothing here claims a status
// it did not read: the Command Center badge is AgentNetwork's live working
// set (the same source the Command Center screen shows), and the Brain card
// + sheet read the real provider selection from ProviderKeyStore /
// CustomEndpointStore. API keys are only ever checked for presence — never
// displayed or logged.
// ============================================================================

/** The destinations that get an intro sheet before their real screen. */
internal enum class AgentHubSheet {
    BRAIN, COMMAND_CENTER, AMBIENT, MARKETPLACE,
    REASONING, SIMULATION, CREATION, IDENTITY, PRIVACY,
}

/** Sheet copy for one destination. Pure data so honesty is unit-tested. */
internal data class AgentHubEntry(
    val sheet: AgentHubSheet,
    val eyebrow: String,
    val title: String,
    val description: String,
    val launchLabel: String,
)

internal val AGENT_HUB_ENTRIES: List<AgentHubEntry> = listOf(
    AgentHubEntry(
        sheet = AgentHubSheet.COMMAND_CENTER,
        eyebrow = "IRIS 4.0",
        title = "Command Center",
        description = "The Iris 4.0 ecosystem hub: agent network, workspace, Creator Studio, " +
            "knowledge hub, model manager and more. The badge on this row is live — IDLE when " +
            "no specialist agent is working, or the real count while they are.",
        launchLabel = "Launch Command Center",
    ),
    AgentHubEntry(
        sheet = AgentHubSheet.AMBIENT,
        eyebrow = "IRIS 5.0 - 11.0",
        title = "Ambient Command Center",
        description = "Presence, devices, tasks, routines and suggestions across your day. " +
            "Cloud sync is NOT CONFIGURED — no sync account exists yet, so context stays on " +
            "this phone and other devices show as not connected until they are set up.",
        launchLabel = "Launch Ambient",
    ),
    AgentHubEntry(
        sheet = AgentHubSheet.MARKETPLACE,
        eyebrow = "IRIS 5.0 - 11.0",
        title = "Agent Marketplace",
        description = "Agent profiles, integrations, workflow templates and routines. Enabling " +
            "an agent only saves its profile and scopes on this phone — no agent starts " +
            "running by itself. Real work happens in chat, with your confirmation before " +
            "consequential steps.",
        launchLabel = "Launch Marketplace",
    ),
    AgentHubEntry(
        sheet = AgentHubSheet.REASONING,
        eyebrow = "IRIS 5.0 - 11.0",
        title = "Reasoning Studio",
        description = "A workspace for saved reasoning sessions. The actual reasoning — " +
            "breaking a problem down and weighing the options — happens in chat; this studio " +
            "keeps the saved sessions so you can revisit them.",
        launchLabel = "Launch Reasoning Studio",
    ),
    AgentHubEntry(
        sheet = AgentHubSheet.SIMULATION,
        eyebrow = "IRIS 5.0 - 11.0",
        title = "Simulation Studio",
        description = "A workspace for saved simulations. Scenarios are compared in chat and " +
            "every number is a labelled estimate, not a prediction; this studio keeps the " +
            "saved runs.",
        launchLabel = "Launch Simulation Studio",
    ),
    AgentHubEntry(
        sheet = AgentHubSheet.CREATION,
        eyebrow = "IRIS 5.0 - 11.0",
        title = "Creation Studio",
        description = "A workspace for software project prototypes and their files. The actual " +
            "creating happens in chat, and projects stay labelled prototypes until a real " +
            "build exists. This is not Creator Studio (inside Command Center), which makes " +
            "images, captions and scripts.",
        launchLabel = "Launch Creation Studio",
    ),
    AgentHubEntry(
        sheet = AgentHubSheet.IDENTITY,
        eyebrow = "IRIS 5.0 - 11.0",
        title = "Personal AI Identity",
        description = "How Iris presents itself to you: personality, language, voice and " +
            "response style. Only real, configured voices are offered — nothing is invented.",
        launchLabel = "Launch Identity",
    ),
    AgentHubEntry(
        sheet = AgentHubSheet.PRIVACY,
        eyebrow = "IRIS 5.0 - 11.0",
        title = "Privacy Center",
        description = "What Iris can reach, and how to take it back: devices, permissions, " +
            "sync and data controls. Memory sync is NOT CONFIGURED — memories stay on this " +
            "phone.",
        launchLabel = "Launch Privacy Center",
    ),
)

/** Live Command Center badge text — real count only, never a static claim. */
internal fun commandCenterBadgeLabel(workingCount: Int): String =
    if (workingCount <= 0) "IDLE" else "$workingCount WORKING"

/** One provider as the Brain sheet needs it — plain inputs, no store types. */
internal data class BrainProviderInput(
    val id: String,
    val displayName: String,
    val isBuiltIn: Boolean,
    val requiresKey: Boolean,
    val defaultModelId: String,
)

/** One rendered Brain-sheet row: real configured/selected state, no invented model. */
internal data class BrainProviderRow(
    val displayName: String,
    val isCustom: Boolean,
    val isSelected: Boolean,
    val isConfigured: Boolean,
    val statusLabel: String,
    /** Chosen model, or the provider's own default — null when neither exists. */
    val modelLabel: String?,
)

internal fun buildBrainProviderRows(
    providers: List<BrainProviderInput>,
    selectedId: String,
    configuredIds: Set<String>,
    chosenModels: Map<String, String?>,
): List<BrainProviderRow> = providers.map { provider ->
    val configured = !provider.requiresKey || provider.id in configuredIds
    val selected = provider.id == selectedId
    val chosen = chosenModels[provider.id]?.takeIf { it.isNotBlank() }
    BrainProviderRow(
        displayName = provider.displayName,
        isCustom = !provider.isBuiltIn,
        isSelected = selected,
        isConfigured = configured,
        statusLabel = when {
            selected && configured -> "SELECTED"
            selected -> "SELECTED · NOT CONFIGURED — key chahiye"
            configured && !provider.requiresKey -> "NO KEY NEEDED"
            configured -> "KEY SAVED"
            else -> "NOT CONFIGURED — key chahiye"
        },
        // Only Groq/Gemini ship a default; every other provider shows a model
        // only once the user has actually picked one. Never invent a name.
        modelLabel = chosen ?: provider.defaultModelId.takeIf { it.isNotBlank() }
            ?.let { "Default: $it" },
    )
}

/** The Brain card's current-provider line. Null row = still loading. */
internal fun brainCardLine(selected: BrainProviderRow?): String = when {
    selected == null -> "Loading current provider…"
    !selected.isConfigured -> "${selected.displayName} · NOT CONFIGURED — key chahiye"
    selected.modelLabel != null -> "${selected.displayName} · ${selected.modelLabel}"
    else -> "${selected.displayName} · no model chosen yet"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentHubScreen(
    onOpenBrain: () -> Unit,
    onOpenTools: () -> Unit,
    onOpenHooks: () -> Unit,
    onOpenSkills: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenMemoryGraph: () -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    onOpenR2: () -> Unit = {},
    onOpenIntelligence: () -> Unit,
    onOpenCommandCenter: () -> Unit,
    onOpenMcpServers: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenAmbient: () -> Unit,
    onOpenMarketplace: () -> Unit,
    onOpenPrivacyCenter: () -> Unit,
    onOpenReasoning: () -> Unit,
    onOpenSimulation: () -> Unit,
    onOpenCreation: () -> Unit,
    onOpenIdentity: () -> Unit,
    // v19 entries; optional so existing call sites stay valid.
    onOpenWorldMonitor: () -> Unit = {},
    onOpenFileTools: () -> Unit = {},
    onOpenBackgroundJobs: () -> Unit = {},
    onOpenVideoEdit: () -> Unit = {},
    onOpenVisualHub: () -> Unit = {},
    onOpenExplore: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val cs = Capsule.scheme()
    val context = LocalContext.current

    var sheet by remember { mutableStateOf<AgentHubSheet?>(null) }
    // Double-tap guard: one Launch tap navigates once, however fast the
    // second tap lands before the sheet leaves composition.
    var launched by remember { mutableStateOf(false) }
    fun openSheet(target: AgentHubSheet) {
        launched = false
        sheet = target
    }
    fun launch(target: AgentHubSheet) {
        if (launched) return
        launched = true
        sheet = null
        when (target) {
            AgentHubSheet.BRAIN -> onOpenBrain()
            AgentHubSheet.COMMAND_CENTER -> onOpenCommandCenter()
            AgentHubSheet.AMBIENT -> onOpenAmbient()
            AgentHubSheet.MARKETPLACE -> onOpenMarketplace()
            AgentHubSheet.REASONING -> onOpenReasoning()
            AgentHubSheet.SIMULATION -> onOpenSimulation()
            AgentHubSheet.CREATION -> onOpenCreation()
            AgentHubSheet.IDENTITY -> onOpenIdentity()
            AgentHubSheet.PRIVACY -> onOpenPrivacyCenter()
        }
    }

    // Real status, same source as the Command Center screen itself.
    val working by AgentNetwork.working.collectAsStateWithLifecycle()

    // Current provider/model for the Brain card + sheet, read off the main
    // thread and refreshed on resume (returning from Brain settings shows
    // the new selection). Presence checks only — key values never leave
    // ProviderKeyStore.
    val brainRows by produceStateOnResume<List<BrainProviderRow>?>(initial = null) {
        val keyStore = ProviderKeyStore(context.applicationContext)
        val endpoints = CustomEndpointStore(
            EncryptedJsonStore(context.applicationContext, CustomEndpointStore.STORE_NAME),
        ).allEndpoints()
        buildBrainProviderRows(
            providers = endpoints.map {
                BrainProviderInput(
                    id = it.id,
                    displayName = it.displayName,
                    isBuiltIn = it.isBuiltIn,
                    requiresKey = it.requiresKey,
                    defaultModelId = it.defaultModelId,
                )
            },
            selectedId = keyStore.getSelectedEndpointId(),
            configuredIds = endpoints.filter { keyStore.isConfigured(it.id) }
                .map { it.id }.toSet(),
            chosenModels = endpoints.associate { it.id to keyStore.getSelectedModel(it.id) },
        )
    }
    val selectedBrain = brainRows?.firstOrNull { it.isSelected }

    AuraScreenScaffold(
        title = "Agent",
        subtitle = "How Iris thinks and acts.",
        modifier = modifier,
    ) {
        Spacer(Modifier.height(6.dp))

        // ── The Brain — the screen's strong-glass focal card.
        CharcoalCard(cs = cs, onClick = { openSheet(AgentHubSheet.BRAIN) }) {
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
                    "Which AI thinks for Iris — provider, API key and model, on your own key.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = cs.onCharDim,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    brainCardLine(selectedBrain),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = when {
                        selectedBrain == null -> cs.onCharDim
                        selectedBrain.isConfigured -> LiquidGlass.AccentGreen
                        else -> Color(0xFFFFB340)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        MonoSectionLabel("Iris 4.0", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Hub,
                title = "Command Center",
                subtitle = "Agent network, workspace, creator studio, models & more",
                onClick = { openSheet(AgentHubSheet.COMMAND_CENTER) },
                trailing = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatusBadge(
                            label = commandCenterBadgeLabel(working.size),
                            ready = working.isEmpty(),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = scheme.textSecondary,
                            modifier = Modifier.size(com.aura.aura_ui.ui.theme.Mono.IconRow),
                        )
                    }
                },
            )
        }

        MonoSectionLabel("Iris 5.0 - 11.0", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Ambient Command Center",
                subtitle = "Presence, devices, tasks, routines & suggestions",
                onClick = { openSheet(AgentHubSheet.AMBIENT) },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Extension,
                title = "Agent Marketplace",
                subtitle = "Agents, integrations, templates & routines",
                onClick = { openSheet(AgentHubSheet.MARKETPLACE) },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Psychology,
                title = "Reasoning Studio",
                subtitle = "Problem decomposition & decision support",
                onClick = { openSheet(AgentHubSheet.REASONING) },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Hub,
                title = "Simulation Studio",
                subtitle = "Scenarios, estimates & risk analysis",
                onClick = { openSheet(AgentHubSheet.SIMULATION) },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Construction,
                title = "Creation Studio",
                subtitle = "Software prototypes & project files",
                onClick = { openSheet(AgentHubSheet.CREATION) },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Personal AI Identity",
                subtitle = "Personality, language, voice & style",
                onClick = { openSheet(AgentHubSheet.IDENTITY) },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Security,
                title = "Privacy Center",
                subtitle = "Devices, permissions, sync & data controls",
                onClick = { openSheet(AgentHubSheet.PRIVACY) },
            )
        }

        MonoSectionLabel("Iris 19", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Public,
                title = "World Monitor",
                subtitle = "Live headlines on a world map, with an AI news digest",
                onClick = onOpenWorldMonitor,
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
                icon = Icons.Outlined.Schedule,
                title = "Background Jobs",
                subtitle = "Scheduled research you create — nothing runs until you do",
                onClick = onOpenBackgroundJobs,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Movie,
                title = "Video Auto-Edit",
                subtitle = "Pick a video and Iris edits it on this phone",
                onClick = onOpenVideoEdit,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Visual Hub",
                subtitle = "Ask out loud — Iris generates a visual and explains it",
                onClick = onOpenVisualHub,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Explore,
                title = "Explore",
                subtitle = "Your World, Awareness, tour, looks, notes & more",
                onClick = onOpenExplore,
            )
        }

        MonoSectionLabel("Capabilities", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Construction,
                title = "Tools",
                subtitle = "Everything Iris can do on this device",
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
                title = "Memory Graph",
                subtitle = "Memories as a network — confirmed vs Iris-linked",
                onClick = onOpenMemoryGraph,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Character & Wallpaper",
                subtitle = "Companion sprite, personas, live wallpaper",
                onClick = onOpenCharacter,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "R2 Companion",
                subtitle = "Gaming companion — R2 trigger, Lovely Sweet voice, cue pads",
                onClick = onOpenR2,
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

    // ── Intro sheet (SkillsScreen pattern): outside the scaffold, honest
    // description first, Launch into the real screen second.
    sheet?.let { current ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { sheet = null },
            sheetState = sheetState,
            containerColor = LiquidGlass.Sheet,
        ) {
            if (current == AgentHubSheet.BRAIN) {
                BrainSheet(
                    cs = cs,
                    rows = brainRows,
                    launchEnabled = !launched,
                    onLaunch = { launch(AgentHubSheet.BRAIN) },
                )
            } else {
                val entry = AGENT_HUB_ENTRIES.first { it.sheet == current }
                EntrySheet(
                    cs = cs,
                    entry = entry,
                    launchEnabled = !launched,
                    onLaunch = { launch(current) },
                )
            }
        }
    }
}

/** Small live-status pill, same colours as Command Center's EcoStatusPill. */
@Composable
private fun StatusBadge(label: String, ready: Boolean) {
    val color = if (ready) LiquidGlass.AccentGreen else Color(0xFFFFB340)
    Box(
        modifier = Modifier
            .clip(LiquidGlass.ShapePill)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), LiquidGlass.ShapePill)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
            ),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun EntrySheet(
    cs: CapsuleScheme,
    entry: AgentHubEntry,
    launchEnabled: Boolean,
    onLaunch: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .navigationBarsPadding(),
    ) {
        Text(
            entry.eyebrow,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp,
            ),
            color = cs.accent,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            entry.title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            ),
            color = cs.ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            entry.description,
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
            color = cs.sub,
        )
        Spacer(Modifier.height(20.dp))
        GlassActionButton(
            text = entry.launchLabel,
            onClick = onLaunch,
            primary = true,
            enabled = launchEnabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
    }
}

/**
 * The Brain sheet: the real provider list (built-ins + the user's custom
 * endpoints) with each one's configured/selected state. Read-only on
 * purpose — keys are entered and models fetched live in Brain settings,
 * which the Launch button opens.
 */
@Composable
private fun BrainSheet(
    cs: CapsuleScheme,
    rows: List<BrainProviderRow>?,
    launchEnabled: Boolean,
    onLaunch: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .navigationBarsPadding(),
    ) {
        Text(
            "THE BRAIN",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp,
            ),
            color = cs.accent,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Model & provider",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.5).sp,
            ),
            color = cs.ink,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Which AI thinks for Iris, on your own key. This is the real provider list — " +
                "built-ins plus your custom endpoints. Keys are entered and models are " +
                "fetched live from the provider in Brain settings.",
            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
            color = cs.sub,
        )
        Spacer(Modifier.height(16.dp))
        if (rows == null) {
            Text(
                "Loading providers…",
                style = MaterialTheme.typography.bodySmall,
                color = cs.sub,
            )
        } else {
            Column(
                modifier = Modifier
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rows.forEach { row -> BrainProviderRowView(cs = cs, row = row) }
            }
        }
        Spacer(Modifier.height(20.dp))
        GlassActionButton(
            text = "Open Brain settings",
            onClick = onLaunch,
            primary = true,
            enabled = launchEnabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BrainProviderRowView(cs: CapsuleScheme, row: BrainProviderRow) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(LiquidGlass.ShapeCardSmall)
            .background(if (row.isSelected) LiquidGlass.FillStrong else LiquidGlass.Fill)
            .border(
                1.dp,
                if (row.isSelected) LiquidGlass.Stroke else LiquidGlass.StrokeSoft,
                LiquidGlass.ShapeCardSmall,
            )
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                if (row.isCustom) "${row.displayName} · Custom" else row.displayName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = cs.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (row.modelLabel != null) {
                Text(
                    row.modelLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.size(10.dp))
        Text(
            row.statusLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
            ),
            color = when {
                row.isSelected && row.isConfigured -> LiquidGlass.AccentGreen
                row.isConfigured -> cs.sub
                else -> Color(0xFFFFB340)
            },
            maxLines = 2,
        )
    }
}
