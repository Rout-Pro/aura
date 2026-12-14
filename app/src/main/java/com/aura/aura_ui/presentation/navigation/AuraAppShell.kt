package com.aura.aura_ui.presentation.navigation

import androidx.compose.foundation.border

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.hilt.navigation.compose.hiltViewModel
import com.aura.aura_ui.remote.GateState
import com.aura.aura_ui.remote.RemoteGateViewModel
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import com.google.firebase.analytics.FirebaseAnalytics
import com.google.firebase.crashlytics.FirebaseCrashlytics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.aura.aura_ui.presentation.screens.CompanionScreen
import com.aura.aura_ui.presentation.screens.McpCenterScreen
import com.aura.aura_ui.presentation.screens.RestrictedAppsScreen
import com.aura.aura_ui.presentation.screens.McpLogRetentionScreen
import com.aura.aura_ui.BuildConfig
import com.aura.aura_ui.presentation.screens.eval.EvalSuiteScreen
import com.aura.aura_ui.presentation.screens.McpServersScreen
import com.aura.aura_ui.presentation.screens.McpSessionDetailScreen
import com.aura.aura_ui.presentation.screens.McpSessionLogScreen
import com.aura.aura_ui.presentation.screens.TrustedDevicesScreen
import com.aura.aura_ui.presentation.screens.MemoryScreen
import com.aura.aura_ui.presentation.screens.ProviderSettingsScreen
import com.aura.aura_ui.presentation.screens.QuickNotesScreen
import com.aura.aura_ui.presentation.screens.SkillsScreen
import com.aura.aura_ui.presentation.screens.TavilyKeyScreen
import com.aura.aura_ui.presentation.screens.VoiceSettingsScreen
import com.aura.aura_ui.presentation.screens.agent.AgentHubScreen
import com.aura.aura_ui.presentation.screens.agent.HooksScreen
import com.aura.aura_ui.presentation.screens.agent.ToolsScreen
import androidx.compose.ui.graphics.Color
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.components.rememberReducedMotion
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.presentation.components.ambientGlow
import com.aura.aura_ui.presentation.components.DockGeometry
import com.aura.aura_ui.presentation.components.frostedGlass
import com.aura.aura_ui.presentation.components.rememberTapGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.aura.aura_ui.presentation.screens.home.AuraHomeScreen
import com.aura.aura_ui.presentation.screens.legal.LicensesScreen
import com.aura.aura_ui.presentation.screens.legal.PrivacyPolicyScreen
import com.aura.aura_ui.presentation.screens.legal.TermsScreen
import com.aura.aura_ui.presentation.screens.settings.MonoSettingsScreen
import com.aura.aura_ui.presentation.screens.settings.RemoteSmsSettingsScreen
import com.aura.aura_ui.presentation.screens.settings.PermissionsHealthScreen
import com.aura.aura_ui.guardian.VoiceGuardianScreen
import com.aura.aura_ui.callcontrol.CallControlScreen
import com.aura.aura_ui.ui.theme.Mono
import com.aura.aura_ui.ui.theme.MonoScheme
import com.aura.aura_ui.data.preferences.EdgeLightPrefs
import com.aura.aura_ui.presentation.components.EdgeLightOverlay
import com.aura.aura_ui.presentation.components.EdgeLightAgentState
import com.aura.aura_ui.presentation.screens.EdgeLightSettingsScreen
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.services.AutomationPillRegistry
import com.aura.aura_ui.intelligence.IntelligenceDashboardScreen
import com.aura.aura_ui.ecosystem.AgentNetworkScreen
import com.aura.aura_ui.ecosystem.CommandCenterScreen
import com.aura.aura_ui.ecosystem.CreatorStudioScreen
import com.aura.aura_ui.ecosystem.DeviceIntelligenceScreen
import com.aura.aura_ui.marketplace.MarketplaceScreen
import com.aura.aura_ui.ui.ambient.AmbientCommandCenterRoute
import com.aura.aura_ui.ui.ambient.CreationStudioScreen
import com.aura.aura_ui.ui.ambient.PersonalAiIdentityRoute
import com.aura.aura_ui.ui.ambient.PrivacyCenterRoute
import com.aura.aura_ui.ui.ambient.ReasoningStudioScreen
import com.aura.aura_ui.ui.ambient.SimulationStudioScreen
import com.aura.aura_ui.ecosystem.KnowledgeHubScreen
import com.aura.aura_ui.ecosystem.ModelManagerScreen
import com.aura.aura_ui.ecosystem.SecurityScreen
import com.aura.aura_ui.ecosystem.WebResearchScreen
import com.aura.aura_ui.ecosystem.WorkflowBuilderScreen
import com.aura.aura_ui.ecosystem.WorkspaceScreen
import com.aura.aura_ui.homecontrol.HomeControlScreen
import com.aura.aura_ui.livevision.LiveVisionScreen
import com.aura.aura_ui.backgroundjobs.BackgroundJobsScreen
import com.aura.aura_ui.filetools.FileToolsScreen
import com.aura.aura_ui.newsroom.WorldMonitorScreen
import com.aura.aura_ui.videoedit.VideoEditActivity

// ============================================================================
// APP SHELL — the single-activity navigation host that replaces both the old
// auto-overlay entry and MainActivity's hand-rolled settings state machine.
//
// Four top-level tabs (Home · Agent · Activity · Settings); every pre-existing
// screen is REHOMED here, not rewritten. Spec §3 rule: agent-behavior screens
// live under Agent, app-behavior screens under Settings.
// ============================================================================

object AuraRoutes {
    const val HOME = "home"
    const val AGENT = "agent"
    const val ACTIVITY = "activity"
    const val SETTINGS = "settings"

    const val AGENT_BRAIN = "agent/brain"
    const val AGENT_TOOLS = "agent/tools"
    const val AGENT_HOOKS = "agent/hooks"
    const val AGENT_SKILLS = "agent/skills"
    const val AGENT_MEMORY = "agent/memory"
    const val AGENT_MEMORY_GRAPH = "agent/memory_graph"
    const val AGENT_CHARACTER = "agent/character"
    const val AGENT_R2 = "agent/r2_companion"
    const val AGENT_INTELLIGENCE = "agent/intelligence"
    const val AGENT_MCP_SERVERS = "agent/mcp_servers"
    const val AGENT_COMPANION = "agent/companion"
    const val AGENT_VOICE = "agent/voice"

    // AURA 4.0 ecosystem — all inside the Agent section, no new bottom tab.
    const val AGENT_COMMAND_CENTER = "agent/command_center"
    const val AGENT_NETWORK = "agent/network"
    const val AGENT_WORKSPACE = "agent/workspace"
    const val AGENT_KNOWLEDGE_HUB = "agent/knowledge_hub"
    const val AGENT_CREATOR_STUDIO = "agent/creator_studio"
    const val AGENT_WEB_RESEARCH = "agent/web_research"
    const val AGENT_MODEL_MANAGER = "agent/model_manager"
    const val AGENT_WORKFLOW_BUILDER = "agent/workflow_builder"
    const val AGENT_DEVICE = "agent/device"
    const val AGENT_SECURITY = "agent/security"
    // v18 live vision + home control.
    const val AGENT_LIVE_VISION = "agent/live_vision"
    const val AGENT_HOME_CONTROL = "agent/home_control"
    // v19 tools. Video Auto-Edit is its own activity, so it has no route.
    const val AGENT_WORLD_MONITOR = "agent/world_monitor"
    const val AGENT_FILE_TOOLS = "agent/file_tools"
    const val AGENT_BACKGROUND_JOBS = "agent/background_jobs"
    // AURA 5.0-11.0 ambient/universal layers — inside Agent, no new bottom tab.
    const val AGENT_AMBIENT = "agent/ambient"
    const val AGENT_PRIVACY_CENTER = "agent/privacy_center"
    const val AGENT_MARKETPLACE = "agent/marketplace"
    const val AGENT_STUDIO_REASONING = "agent/studio_reasoning"
    const val AGENT_STUDIO_SIMULATION = "agent/studio_simulation"
    const val AGENT_STUDIO_CREATION = "agent/studio_creation"
    const val AGENT_IDENTITY = "agent/identity"

    const val SETTINGS_TAVILY = "settings/tavily"
    const val SETTINGS_MCP_CENTER = "settings/mcp_center"
    const val SETTINGS_TRUSTED_DEVICES = "settings/trusted_devices"
    const val SETTINGS_RESTRICTED_APPS = "settings/restricted_apps"
    const val SETTINGS_PERMISSIONS = "settings/permissions"
    const val SETTINGS_EDGE_LIGHT = "settings/edge_light"
    const val SETTINGS_REMOTE_SMS = "settings/remote_sms"
    // v18 personal: rename, routines/tools, guided setup.
    const val SETTINGS_ASSISTANT_NAME = "settings/assistant_name"
    const val SETTINGS_ROUTINES_TOOLS = "settings/routines_tools"
    const val SETTINGS_GUIDED_SETUP = "settings/guided_setup"
    const val SETTINGS_VOICE_GUARDIAN = "settings/voice_guardian"
    const val SETTINGS_CALL_CONTROL = "settings/call_control"
    const val NOTES = "notes"
    const val SETTINGS_PRIVACY = "settings/privacy"
    const val SETTINGS_TERMS = "settings/terms"
    const val SETTINGS_LICENSES = "settings/licenses"

    /**
     * Debug-only eval cockpit. Registered behind `BuildConfig.DEBUG` below, so in a release build
     * this string names a destination the graph does not contain.
     */
    const val EVAL_SUITE = "eval"

    const val ACTIVITY_SESSION = "activity/session/{sessionId}"
    const val ACTIVITY_RETENTION = "activity/retention"

    // Encoded: a session id containing '/' or '?' would otherwise split
    // into extra route segments and the destination would never match.
    fun sessionDetail(sessionId: String) =
        "activity/session/${android.net.Uri.encode(sessionId)}"
}

private data class BottomTab(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
)

private val tabRoutes: Set<String?> = setOf(
    AuraRoutes.HOME,
    AuraRoutes.AGENT,
    AuraRoutes.SETTINGS_MCP_CENTER,
    AuraRoutes.SETTINGS,
)

private val bottomTabs = listOf(
    BottomTab(AuraRoutes.HOME, "Home", Icons.Outlined.Home, Icons.Filled.Home),
    BottomTab(AuraRoutes.AGENT, "Agent", Icons.Outlined.SmartToy, Icons.Filled.SmartToy),
    BottomTab(AuraRoutes.SETTINGS_MCP_CENTER, "MCP", Icons.Outlined.Hub, Icons.Filled.Hub),
    BottomTab(AuraRoutes.SETTINGS, "Settings", Icons.Outlined.Settings, Icons.Filled.Settings),
)

/**
 * @param onStartChat open the chat overlay (optionally seeded with an example command).
 * @param onRequestScreenCapture launch the MediaProjection consent (needs the Activity).
 * @param deepRoute a subpage to push once on entry (launcher shortcut into
 *   Remote SMS): the shell starts on its parent tab and this is navigated to
 *   on top, so Back returns to that tab instead of nowhere.
 */
@Composable
fun AuraAppShell(
    onStartChat: (seedCommand: String?) -> Unit,
    onRequestScreenCapture: () -> Unit,
    onOpenBrowser: () -> Unit,
    startDestination: String = AuraRoutes.HOME,
    deepRoute: String? = null,
    navController: NavHostController = rememberNavController(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val shellContext = LocalContext.current
    LaunchedEffect(currentRoute) {
        val route = currentRoute ?: return@LaunchedEffect
        // Off the main thread: Firebase init/log work must never sit in the
        // tab-switch frame. Guarded: analytics must never crash navigation
        // when Firebase failed to initialise (placeholder google-services.json).
        withContext(Dispatchers.IO) {
            runCatching {
                FirebaseAnalytics.getInstance(shellContext).logEvent(
                    FirebaseAnalytics.Event.SCREEN_VIEW,
                    Bundle().apply { putString(FirebaseAnalytics.Param.SCREEN_NAME, route) },
                )
            }
            runCatching { FirebaseCrashlytics.getInstance().log("nav: $route") }
        }
    }
    val scheme = rememberMonoScheme()

    val gateViewModel: RemoteGateViewModel = hiltViewModel()
    val gateState by gateViewModel.gateState.collectAsStateWithLifecycle()

    when (val state = gateState) {
        is GateState.KillSwitchBlocked ->
            BlockScreen(title = "Iris is turned off", message = state.message, updateUrl = null, scheme = scheme)
        is GateState.VersionBlocked ->
            BlockScreen(title = "Update required", message = state.message, updateUrl = state.updateUrl, scheme = scheme)
        else -> {
            // Allowed or UpdateAvailable: render the app; overlay a dismissible
            // update banner above the nav content when an update is available.
            // Saveable: rotation must not resurrect a banner the user dismissed.
            var updateDismissed by rememberSaveable { mutableStateOf(false) }
            // Edge-light state is collected inside ShellEdgeLight below,
            // NOT here: voice status / automation / edge settings changing
            // used to recompose this whole shell — NavHost and dock included
            // — on every listening/thinking/speaking transition.
            // Launcher-shortcut deep link: push the subpage once the NavHost
            // below is composed (this effect runs after that composition, so
            // the graph exists). Inside the allowed branch on purpose — while
            // the gate blocks there is no NavHost and navigate() would throw.
            LaunchedEffect(deepRoute) {
                val route = deepRoute ?: return@LaunchedEffect
                if (navController.currentDestination?.route != route) {
                    navController.navigate(route) { launchSingleTop = true }
                }
            }
    Box(Modifier.fillMaxSize().ambientGlow()) {
    // Floating dock (preview v2): the capsule OVERLAYS the content instead
    // of reserving a Scaffold bottom bar, so screens scroll behind its
    // frosted liquid glass (near-opaque — see MonoBottomBar). Screens carry
    // bottom clearance (AuraScreenScaffold / Home) so the last row can
    // scroll clear of it.
    val onSelectTab = remember(navController) {
        { route: String ->
            if (navController.currentDestination?.route != route) {
                navController.navigate(route) {
                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }
    val onCapsuleBack: () -> Unit = remember(navController) { { navController.navigateUp() } }
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            if (state is GateState.UpdateAvailable && state.updateUrl.isNotBlank() && !updateDismissed) {
                UpdateBanner(
                    updateUrl = state.updateUrl,
                    scheme = scheme,
                    onDismiss = { updateDismissed = true },
                )
            }
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            // Instant swap, no fade (v16): the old 140ms fadeIn started the
            // incoming screen at alpha 0 over the near-black ambient
            // backdrop, so every tab switch flashed through a dim/black
            // frame (v15 video) and forced a full-screen alpha layer to
            // composite on top of the incoming screen's first, heaviest
            // frame. Crossfading both screens instead is what caused the
            // 2026-12-12 text-over-text ghosting. So: neither screen ever
            // fades — the new screen is simply there at full opacity on
            // its first frame, like an iOS tab bar, and the dock pill
            // spring + icon pop carry the sense of motion. This is also
            // the reduced-motion behaviour, so no special case is needed.
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
            // ── Top level ──────────────────────────────────────────────
            composable(AuraRoutes.HOME) {
                AuraHomeScreen(
                    onStartChat = onStartChat,
                    onOpenActivity = { navController.navigate(AuraRoutes.ACTIVITY) },
                    onOpenBrowser = onOpenBrowser,
                    onFixHealth = { navController.navigate(AuraRoutes.SETTINGS_PERMISSIONS) },
                    onOpenNotes = { navController.navigate(AuraRoutes.NOTES) },
                )
            }
            composable(AuraRoutes.AGENT) {
                AgentHubScreen(
                    onOpenBrain = { navController.navigate(AuraRoutes.AGENT_BRAIN) },
                    onOpenTools = { navController.navigate(AuraRoutes.AGENT_TOOLS) },
                    onOpenHooks = { navController.navigate(AuraRoutes.AGENT_HOOKS) },
                    onOpenSkills = { navController.navigate(AuraRoutes.AGENT_SKILLS) },
                    onOpenMemory = { navController.navigate(AuraRoutes.AGENT_MEMORY) },
                    onOpenMemoryGraph = { navController.navigate(AuraRoutes.AGENT_MEMORY_GRAPH) },
                    onOpenCharacter = { navController.navigate(AuraRoutes.AGENT_CHARACTER) },
                    onOpenR2 = { navController.navigate(AuraRoutes.AGENT_R2) },
                    onOpenIntelligence = { navController.navigate(AuraRoutes.AGENT_INTELLIGENCE) },
                    onOpenCommandCenter = { navController.navigate(AuraRoutes.AGENT_COMMAND_CENTER) },
                    onOpenMcpServers = { navController.navigate(AuraRoutes.AGENT_MCP_SERVERS) },
                    onOpenVoice = { navController.navigate(AuraRoutes.AGENT_COMPANION) },
                    onOpenAmbient = { navController.navigate(AuraRoutes.AGENT_AMBIENT) },
                    onOpenMarketplace = { navController.navigate(AuraRoutes.AGENT_MARKETPLACE) },
                    onOpenPrivacyCenter = { navController.navigate(AuraRoutes.AGENT_PRIVACY_CENTER) },
                    onOpenReasoning = { navController.navigate(AuraRoutes.AGENT_STUDIO_REASONING) },
                    onOpenSimulation = { navController.navigate(AuraRoutes.AGENT_STUDIO_SIMULATION) },
                    onOpenCreation = { navController.navigate(AuraRoutes.AGENT_STUDIO_CREATION) },
                    onOpenIdentity = { navController.navigate(AuraRoutes.AGENT_IDENTITY) },
                    onOpenWorldMonitor = {
                        navController.navigate(AuraRoutes.AGENT_WORLD_MONITOR)
                    },
                    onOpenFileTools = { navController.navigate(AuraRoutes.AGENT_FILE_TOOLS) },
                    onOpenBackgroundJobs = {
                        navController.navigate(AuraRoutes.AGENT_BACKGROUND_JOBS)
                    },
                    onOpenVideoEdit = { VideoEditActivity.open(shellContext) },
                )
            }
            composable(AuraRoutes.ACTIVITY) {
                McpSessionLogScreen(
                    onNavigateBack = { navController.navigateUp() },
                    onOpenSession = { id -> navController.navigate(AuraRoutes.sessionDetail(id)) },
                    onOpenRetention = { navController.navigate(AuraRoutes.ACTIVITY_RETENTION) },
                )
            }
            composable(AuraRoutes.SETTINGS) {
                MonoSettingsScreen(
                    onOpenPermissions = { navController.navigate(AuraRoutes.SETTINGS_PERMISSIONS) },
                    onOpenTavilyKey = { navController.navigate(AuraRoutes.SETTINGS_TAVILY) },
                    onRequestScreenCapture = onRequestScreenCapture,
                    onOpenPrivacy = { navController.navigate(AuraRoutes.SETTINGS_PRIVACY) },
                    onOpenTerms = { navController.navigate(AuraRoutes.SETTINGS_TERMS) },
                    onOpenLicenses = { navController.navigate(AuraRoutes.SETTINGS_LICENSES) },
                    onOpenRestrictedApps = { navController.navigate(AuraRoutes.SETTINGS_RESTRICTED_APPS) },
                    onOpenEdgeLight = { navController.navigate(AuraRoutes.SETTINGS_EDGE_LIGHT) },
                    onOpenRemoteSms = { navController.navigate(AuraRoutes.SETTINGS_REMOTE_SMS) },
                    onOpenVoiceGuardian = { navController.navigate(AuraRoutes.SETTINGS_VOICE_GUARDIAN) },
                    onOpenCallControl = { navController.navigate(AuraRoutes.SETTINGS_CALL_CONTROL) },
                    onOpenNotes = { navController.navigate(AuraRoutes.NOTES) },
                    onOpenIntelligence = { navController.navigate(AuraRoutes.AGENT_INTELLIGENCE) },
                    onOpenAssistantName = { navController.navigate(AuraRoutes.SETTINGS_ASSISTANT_NAME) },
                    onOpenRoutinesTools = { navController.navigate(AuraRoutes.SETTINGS_ROUTINES_TOOLS) },
                    onOpenGuidedSetup = { navController.navigate(AuraRoutes.SETTINGS_GUIDED_SETUP) },
                    onOpenEvalSuite = if (BuildConfig.DEBUG) {
                        { navController.navigate(AuraRoutes.EVAL_SUITE) }
                    } else {
                        null
                    },
                )
            }
            // The eval cockpit spends real provider quota driving the agent through the whole task
            // suite, so it is not part of a release graph at all — not merely hidden in one.
            if (BuildConfig.DEBUG) {
                composable(AuraRoutes.EVAL_SUITE) {
                    EvalSuiteScreen(
                        onOpenTrace = { id -> navController.navigate(AuraRoutes.sessionDetail(id)) },
                    )
                }
            }

            // ── Agent sub-screens ─────────────────────────────────────
            composable(AuraRoutes.AGENT_BRAIN) {
                ProviderSettingsScreen(
                    onNavigateBack = { navController.navigateUp() },
                    onOpenTrustedDevices = { navController.navigate(AuraRoutes.SETTINGS_TRUSTED_DEVICES) },
                    onOpenRestrictedApps = { navController.navigate(AuraRoutes.SETTINGS_RESTRICTED_APPS) },
                    onOpenActivityLog = { navController.navigate(AuraRoutes.ACTIVITY) },
                    onOpenRetention = { navController.navigate(AuraRoutes.ACTIVITY_RETENTION) },
                )
            }
            composable(AuraRoutes.AGENT_TOOLS) {
                ToolsScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_HOOKS) {
                HooksScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_SKILLS) {
                SkillsScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_MEMORY) {
                MemoryScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_MEMORY_GRAPH) {
                com.aura.aura_ui.presence.graph.MemoryGraphScreen(
                    onBack = { navController.navigateUp() },
                )
            }
            composable(AuraRoutes.AGENT_CHARACTER) {
                com.aura.aura_ui.presence.character.CharacterModeScreen(
                    onBack = { navController.navigateUp() },
                    onOpenMemoryGraph = { navController.navigate(AuraRoutes.AGENT_MEMORY_GRAPH) },
                )
            }
            composable(AuraRoutes.AGENT_R2) {
                com.aura.aura_ui.gaming.R2CompanionScreen(
                    onBack = { navController.navigateUp() },
                )
            }
            composable(AuraRoutes.AGENT_INTELLIGENCE) {
                IntelligenceDashboardScreen(
                    onNavigateBack = { navController.navigateUp() },
                    onStartChat = onStartChat,
                    onOpenMemory = { navController.navigate(AuraRoutes.AGENT_MEMORY) },
                    onOpenMemoryGraph = { navController.navigate(AuraRoutes.AGENT_MEMORY_GRAPH) },
                    onOpenCharacter = { navController.navigate(AuraRoutes.AGENT_CHARACTER) },
                    onOpenR2 = { navController.navigate(AuraRoutes.AGENT_R2) },
                )
            }
            composable(AuraRoutes.AGENT_MCP_SERVERS) {
                McpServersScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_COMPANION) {
                CompanionScreen(
                    onNavigateBack = { navController.navigateUp() },
                    onOpenVoiceSettings = { navController.navigate(AuraRoutes.AGENT_VOICE) },
                )
            }
            composable(AuraRoutes.AGENT_VOICE) {
                VoiceSettingsScreen()
            }

            // ── AURA 4.0 ecosystem (Command Center) ───────────────────
            composable(AuraRoutes.AGENT_COMMAND_CENTER) {
                CommandCenterScreen(
                    onBack = { navController.navigateUp() },
                    onOpenAgentNetwork = { navController.navigate(AuraRoutes.AGENT_NETWORK) },
                    onOpenWorkspace = { navController.navigate(AuraRoutes.AGENT_WORKSPACE) },
                    onOpenKnowledgeHub = { navController.navigate(AuraRoutes.AGENT_KNOWLEDGE_HUB) },
                    onOpenCreatorStudio = { navController.navigate(AuraRoutes.AGENT_CREATOR_STUDIO) },
                    onOpenWebResearch = { navController.navigate(AuraRoutes.AGENT_WEB_RESEARCH) },
                    onOpenModelManager = { navController.navigate(AuraRoutes.AGENT_MODEL_MANAGER) },
                    onOpenWorkflowBuilder = { navController.navigate(AuraRoutes.AGENT_WORKFLOW_BUILDER) },
                    onOpenDeviceIntelligence = { navController.navigate(AuraRoutes.AGENT_DEVICE) },
                    onOpenSecurity = { navController.navigate(AuraRoutes.AGENT_SECURITY) },
                    onOpenIntelligence = { navController.navigate(AuraRoutes.AGENT_INTELLIGENCE) },
                    onOpenBrain = { navController.navigate(AuraRoutes.AGENT_BRAIN) },
                    onOpenMcpCenter = { navController.navigate(AuraRoutes.SETTINGS_MCP_CENTER) },
                    onOpenActivity = { navController.navigate(AuraRoutes.ACTIVITY) },
                    onOpenMemory = { navController.navigate(AuraRoutes.AGENT_MEMORY) },
                    onOpenMemoryGraph = { navController.navigate(AuraRoutes.AGENT_MEMORY_GRAPH) },
                    onOpenCharacter = { navController.navigate(AuraRoutes.AGENT_CHARACTER) },
                    onOpenR2 = { navController.navigate(AuraRoutes.AGENT_R2) },
                    onOpenLiveVision = { navController.navigate(AuraRoutes.AGENT_LIVE_VISION) },
                    onOpenHomeControl = { navController.navigate(AuraRoutes.AGENT_HOME_CONTROL) },
                    onOpenWorldMonitor = {
                        navController.navigate(AuraRoutes.AGENT_WORLD_MONITOR)
                    },
                    onOpenFileTools = { navController.navigate(AuraRoutes.AGENT_FILE_TOOLS) },
                    onOpenBackgroundJobs = {
                        navController.navigate(AuraRoutes.AGENT_BACKGROUND_JOBS)
                    },
                    onOpenVideoEdit = { VideoEditActivity.open(shellContext) },
                )
            }
            // v19 tools (entries in Agent Hub + Command Center).
            composable(AuraRoutes.AGENT_WORLD_MONITOR) {
                WorldMonitorScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_FILE_TOOLS) {
                FileToolsScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_BACKGROUND_JOBS) {
                BackgroundJobsScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_LIVE_VISION) {
                LiveVisionScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_HOME_CONTROL) {
                HomeControlScreen(
                    onBack = { navController.navigateUp() },
                    onRunWithAgent = { goal -> onStartChat(goal) },
                )
            }
            composable(AuraRoutes.AGENT_NETWORK) {
                AgentNetworkScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_WORKSPACE) {
                WorkspaceScreen(
                    onBack = { navController.navigateUp() },
                    onOpenKnowledgeHub = { navController.navigate(AuraRoutes.AGENT_KNOWLEDGE_HUB) },
                    onOpenCreatorStudio = { navController.navigate(AuraRoutes.AGENT_CREATOR_STUDIO) },
                    onOpenWorkflowBuilder = { navController.navigate(AuraRoutes.AGENT_WORKFLOW_BUILDER) },
                )
            }
            composable(AuraRoutes.AGENT_KNOWLEDGE_HUB) {
                KnowledgeHubScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_CREATOR_STUDIO) {
                CreatorStudioScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_WEB_RESEARCH) {
                WebResearchScreen(
                    onBack = { navController.navigateUp() },
                    onOpenSearchKeySettings = { navController.navigate(AuraRoutes.SETTINGS_TAVILY) },
                )
            }
            composable(AuraRoutes.AGENT_MODEL_MANAGER) {
                ModelManagerScreen(
                    onBack = { navController.navigateUp() },
                    onOpenBrain = { navController.navigate(AuraRoutes.AGENT_BRAIN) },
                    onOpenVoiceSettings = { navController.navigate(AuraRoutes.AGENT_VOICE) },
                    onOpenSearchKeySettings = { navController.navigate(AuraRoutes.SETTINGS_TAVILY) },
                )
            }
            composable(AuraRoutes.AGENT_WORKFLOW_BUILDER) {
                WorkflowBuilderScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_DEVICE) {
                DeviceIntelligenceScreen(
                    onBack = { navController.navigateUp() },
                    onOpenPermissions = { navController.navigate(AuraRoutes.SETTINGS_PERMISSIONS) },
                )
            }
            composable(AuraRoutes.AGENT_SECURITY) {
                SecurityScreen(
                    onBack = { navController.navigateUp() },
                    onOpenPermissions = { navController.navigate(AuraRoutes.SETTINGS_PERMISSIONS) },
                    onOpenMcpCenter = { navController.navigate(AuraRoutes.SETTINGS_MCP_CENTER) },
                )
            }

            // ── AURA 5.0-11.0 ambient / universal ─────────────────────
            composable(AuraRoutes.AGENT_AMBIENT) {
                AmbientCommandCenterRoute(
                    onBack = { navController.navigateUp() },
                    onOpenVoiceSettings = { navController.navigate(AuraRoutes.AGENT_VOICE) },
                    onOpenPrivacyCenter = {
                        navController.navigate(AuraRoutes.AGENT_PRIVACY_CENTER)
                    },
                    onStartChat = onStartChat,
                )
            }
            composable(AuraRoutes.AGENT_PRIVACY_CENTER) {
                PrivacyCenterRoute(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_MARKETPLACE) {
                MarketplaceScreen(
                    onBack = { navController.navigateUp() },
                    // Run now opens chat seeded with the routine — the real
                    // execution lane, with its usual confirmations.
                    onRunRoutine = { def ->
                        onStartChat(
                            "Marketplace routine chalao: ${def.name}. ${def.summary} " +
                                "Consequential step se pehle mujhse confirm karo.",
                        )
                    },
                )
            }
            composable(AuraRoutes.AGENT_STUDIO_REASONING) {
                ReasoningStudioScreen(
                    onBack = { navController.navigateUp() },
                    onNewSession = {
                        onStartChat(
                            "Ek mushkil problem ko step-by-step reason karke samjhao. " +
                                "Pehle mujhse problem poochho.",
                        )
                    },
                )
            }
            composable(AuraRoutes.AGENT_STUDIO_SIMULATION) {
                SimulationStudioScreen(
                    onBack = { navController.navigateUp() },
                    onNewSimulation = {
                        onStartChat(
                            "Ek simulation chalao: scenarios compare karke labelled " +
                                "estimates do. Pehle mujhse topic poochho.",
                        )
                    },
                )
            }
            composable(AuraRoutes.AGENT_STUDIO_CREATION) {
                CreationStudioScreen(
                    onBack = { navController.navigateUp() },
                    onNewProject = {
                        onStartChat(
                            "Mere liye ek naya project banao. Pehle poochho kya banana hai; " +
                                "prototype ko prototype hi bolna, built app ka daava mat karna.",
                        )
                    },
                )
            }
            composable(AuraRoutes.AGENT_IDENTITY) {
                PersonalAiIdentityRoute(
                    onBack = { navController.navigateUp() },
                    onOpenVoiceSettings = { navController.navigate(AuraRoutes.AGENT_VOICE) },
                )
            }

            // ── Settings sub-screens ──────────────────────────────────
            composable(AuraRoutes.SETTINGS_PERMISSIONS) {
                PermissionsHealthScreen(
                    onNavigateBack = { navController.navigateUp() },
                    onRequestScreenCapture = onRequestScreenCapture,
                )
            }
            composable(AuraRoutes.SETTINGS_TAVILY) {
                TavilyKeyScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_PRIVACY) {
                PrivacyPolicyScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_TERMS) {
                TermsScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_LICENSES) {
                LicensesScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_MCP_CENTER) {
                McpCenterScreen(
                    onNavigateBack = { navController.navigateUp() },
                    onOpenActivityLog = { navController.navigate(AuraRoutes.ACTIVITY) },
                    onOpenRetention = { navController.navigate(AuraRoutes.ACTIVITY_RETENTION) },
                    onOpenTrustedDevices = { navController.navigate(AuraRoutes.SETTINGS_TRUSTED_DEVICES) },
                    onOpenRestrictedApps = { navController.navigate(AuraRoutes.SETTINGS_RESTRICTED_APPS) },
                )
            }
            composable(AuraRoutes.SETTINGS_EDGE_LIGHT) {
                EdgeLightSettingsScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_REMOTE_SMS) {
                RemoteSmsSettingsScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_VOICE_GUARDIAN) {
                VoiceGuardianScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_CALL_CONTROL) {
                CallControlScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.NOTES) {
                QuickNotesScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_TRUSTED_DEVICES) {
                TrustedDevicesScreen(onNavigateBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.SETTINGS_RESTRICTED_APPS) {
                RestrictedAppsScreen(onNavigateBack = { navController.navigateUp() })
            }
            // v18 personal screens.
            composable(AuraRoutes.SETTINGS_ASSISTANT_NAME) {
                com.aura.aura_ui.personal.AssistantNameScreen(
                    onBack = { navController.navigateUp() },
                )
            }
            composable(AuraRoutes.SETTINGS_ROUTINES_TOOLS) {
                com.aura.aura_ui.personal.RoutinesToolsScreen(
                    onBack = { navController.navigateUp() },
                )
            }
            composable(AuraRoutes.SETTINGS_GUIDED_SETUP) {
                com.aura.aura_ui.personal.GuidedSetupScreen(
                    onBack = { navController.navigateUp() },
                )
            }

            // ── Activity sub-screens ──────────────────────────────────
            composable(
                route = AuraRoutes.ACTIVITY_SESSION,
                arguments = listOf(navArgument("sessionId") { type = NavType.StringType }),
            ) { entry ->
                McpSessionDetailScreen(
                    sessionId = entry.arguments?.getString("sessionId").orEmpty(),
                    onNavigateBack = { navController.navigateUp() },
                )
            }
            composable(AuraRoutes.ACTIVITY_RETENTION) {
                McpLogRetentionScreen(onNavigateBack = { navController.navigateUp() })
            }
        }
        }
    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
        MonoBottomBar(
            currentRoute = currentRoute,
            scheme = scheme,
            onSelect = onSelectTab,
            onBack = onCapsuleBack,
        )
    }
    ShellEdgeLight()
    }
        }
    }
}

/**
 * Edge light with its state collected in isolation: only this leaf
 * recomposes when the voice status, automation pill or edge settings
 * change — never the NavHost or dock above it. The audio level stays a
 * State read in the overlay's draw phase, so level updates recompose
 * nothing at all.
 */
@Composable
private fun ShellEdgeLight() {
    val edgeContext = LocalContext.current
    remember(edgeContext) { EdgeLightPrefs.hydrate(edgeContext) }
    val edgeSettings by EdgeLightPrefs.settings.collectAsStateWithLifecycle()
    val voiceStatus by VoiceStatusRegistry.status.collectAsStateWithLifecycle()
    val edgeAudioLevel = VoiceStatusRegistry.audioLevel.collectAsStateWithLifecycle()
    val automationActive by AutomationPillRegistry.active.collectAsStateWithLifecycle()
    val edgeState = when (voiceStatus) {
        AuraStatus.Listening -> EdgeLightAgentState.LISTENING
        AuraStatus.Thinking -> EdgeLightAgentState.THINKING
        AuraStatus.Speaking -> EdgeLightAgentState.SPEAKING
        AuraStatus.Acting, AuraStatus.Verifying -> EdgeLightAgentState.ACTING
        AuraStatus.Idle ->
            if (automationActive) EdgeLightAgentState.ACTING else EdgeLightAgentState.IDLE
    }
    EdgeLightOverlay(
        settings = edgeSettings,
        agentState = edgeState,
        audioLevel = edgeAudioLevel,
    )
}

/**
 * Human-readable titles the contextual capsule shows on subpages.
 * Fallback: the last route segment, capitalised.
 */
private val routeTitles = mapOf(
    AuraRoutes.SETTINGS_ASSISTANT_NAME to "Assistant name",
    AuraRoutes.SETTINGS_ROUTINES_TOOLS to "Routines & Tools",
    AuraRoutes.SETTINGS_GUIDED_SETUP to "Guided setup",
    AuraRoutes.AGENT_BRAIN to "Brain",
    AuraRoutes.AGENT_TOOLS to "Tools",
    AuraRoutes.AGENT_HOOKS to "Hooks",
    AuraRoutes.AGENT_SKILLS to "Skills",
    AuraRoutes.AGENT_MEMORY to "Memory",
    AuraRoutes.AGENT_INTELLIGENCE to "Intelligence",
    AuraRoutes.AGENT_MCP_SERVERS to "MCP Servers",
    AuraRoutes.AGENT_COMPANION to "Companion",
    AuraRoutes.AGENT_R2 to "R2 Companion",
    AuraRoutes.AGENT_VOICE to "Voice",
    AuraRoutes.AGENT_COMMAND_CENTER to "Command Center",
    AuraRoutes.AGENT_NETWORK to "Agent Network",
    AuraRoutes.AGENT_WORKSPACE to "Workspace",
    AuraRoutes.AGENT_KNOWLEDGE_HUB to "Knowledge Hub",
    AuraRoutes.AGENT_CREATOR_STUDIO to "Creator Studio",
    AuraRoutes.AGENT_LIVE_VISION to "Live Vision",
    AuraRoutes.AGENT_HOME_CONTROL to "Home Control",
    AuraRoutes.AGENT_WEB_RESEARCH to "Web Intelligence",
    AuraRoutes.AGENT_MODEL_MANAGER to "Model Manager",
    AuraRoutes.AGENT_WORKFLOW_BUILDER to "Workflow Builder",
    AuraRoutes.AGENT_DEVICE to "Device",
    AuraRoutes.AGENT_SECURITY to "Security",
    AuraRoutes.AGENT_AMBIENT to "Ambient",
    AuraRoutes.AGENT_PRIVACY_CENTER to "Privacy Center",
    AuraRoutes.AGENT_MARKETPLACE to "Agent Marketplace",
    AuraRoutes.AGENT_STUDIO_REASONING to "Reasoning Studio",
    AuraRoutes.AGENT_STUDIO_SIMULATION to "Simulation Studio",
    AuraRoutes.AGENT_STUDIO_CREATION to "Creation Studio",
    AuraRoutes.AGENT_IDENTITY to "Personal AI Identity",
    AuraRoutes.ACTIVITY to "Activity",
    AuraRoutes.ACTIVITY_SESSION to "Session",
    AuraRoutes.ACTIVITY_RETENTION to "Retention",
    AuraRoutes.SETTINGS_TAVILY to "Search key",
    AuraRoutes.SETTINGS_PERMISSIONS to "Permissions",
    AuraRoutes.SETTINGS_EDGE_LIGHT to "Edge Light",
    AuraRoutes.SETTINGS_REMOTE_SMS to "Remote SMS",
    AuraRoutes.SETTINGS_VOICE_GUARDIAN to "Voice Guardian",
    AuraRoutes.SETTINGS_CALL_CONTROL to "Call Control",
    AuraRoutes.NOTES to "Quick Notes",
    AuraRoutes.SETTINGS_MCP_CENTER to "MCP Center",
    AuraRoutes.SETTINGS_TRUSTED_DEVICES to "Trusted devices",
    AuraRoutes.SETTINGS_RESTRICTED_APPS to "Restricted apps",
    AuraRoutes.AGENT_MEMORY_GRAPH to "Memory Graph",
    AuraRoutes.AGENT_CHARACTER to "Character",
    AuraRoutes.EVAL_SUITE to "Eval suite",
    AuraRoutes.SETTINGS_PRIVACY to "Privacy",
    AuraRoutes.SETTINGS_TERMS to "Terms",
    AuraRoutes.SETTINGS_LICENSES to "Licences",
)

private fun titleFor(route: String?): String =
    routeTitles[route]
        ?: route?.substringAfterLast('/')?.substringBefore('{')
            ?.replace('_', ' ')
            ?.replaceFirstChar { it.uppercase() }
            .orEmpty()

/**
 * The Capsule nav (2026-07-10 redesign): one BLACK floating capsule strip in
 * both themes — AURA's control element. On top-level tabs it holds the four
 * icons (active = highlight round + vermilion dot); on subpages it MORPHS into
 * ‹ back · title, so the capsule is the only navigation chrome in the app.
 */
@Composable
private fun MonoBottomBar(
    currentRoute: String?,
    scheme: MonoScheme,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
) {
    val capsule = com.aura.aura_ui.ui.theme.Capsule.scheme()
    val isTabLevel = currentRoute == null || bottomTabs.any { it.route == currentRoute }

    // Preview geometry (DockGeometry): inset from both edges and lifted
    // off the navigation bar — a floating pill, never a full-width bar.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = DockGeometry.SideMargin,
                end = DockGeometry.SideMargin,
                bottom = DockGeometry.BottomMargin,
            ),
    ) {
        // Frosted liquid glass (v16): the old fill was the capsule colour
        // forced to 38% alpha under a 13% white wash, so screen text read
        // straight through the dock (v15 video). frostedGlass lays a
        // near-opaque deep-navy frosted base under one quiet sheen and
        // hairline: content behind survives only as a faint
        // colour hint, the dock's own icons/labels stay crisp, and it is
        // static drawing — no blur pass to cost scroll frames. The Surface
        // itself stays transparent so nothing double-paints under it.
        Surface(
            shape = RoundedCornerShape(percent = 50),
            color = Color.Transparent,
            // Soft lift shadow (preview 0 20px 44px rgba(0,0,0,.55)):
            // static elevation, no per-frame cost.
            shadowElevation = 18.dp,
            modifier = Modifier.fillMaxWidth()
                .height(DockGeometry.Height)
                .frostedGlass(RoundedCornerShape(percent = 50)),
        ) {
            androidx.compose.animation.AnimatedContent(
                targetState = isTabLevel,
                transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
                label = "capsuleMode",
            ) { tabLevel ->
                if (tabLevel) {
                    CapsuleTabs(currentRoute = currentRoute, capsule = capsule, onSelect = onSelect)
                } else {
                    CapsuleContext(title = titleFor(currentRoute), capsule = capsule, onBack = onBack)
                }
            }
        }
    }
}

/** Subpage mode: ‹ back (left) · page title (center) · symmetry spacer (right). */
@Composable
private fun CapsuleContext(
    title: String,
    capsule: com.aura.aura_ui.ui.theme.CapsuleScheme,
    onBack: () -> Unit,
) {
    val haptic = rememberHapticFeedback()
    // Two fast taps used to pop two screens (navigateUp twice before the
    // capsule morphed back to tabs). One back per guard window.
    val backGuard = rememberTapGuard()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(DockGeometry.Height)
            .padding(horizontal = DockGeometry.InnerPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val backInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .size(32.dp)
                .auraPressScale(backInteraction, pressedScale = 0.92f)
                .clip(Mono.ShapePill)
                .background(Color.White.copy(alpha = 0.10f))
                .clickable(
                    interactionSource = backInteraction,
                    indication = ripple(color = Color.White.copy(alpha = 0.35f)),
                    onClick = {
                        if (backGuard.tryAcquire()) {
                            haptic(AuraHapticType.LIGHT)
                            onBack()
                        }
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = capsule.onCapsule,
                modifier = Modifier.size(17.dp),
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = capsule.onCapsule,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.size(32.dp))
    }
}

/** Top-level mode: the four tab icons with the sliding highlight. */
@Composable
private fun CapsuleTabs(
    currentRoute: String?,
    capsule: com.aura.aura_ui.ui.theme.CapsuleScheme,
    onSelect: (String) -> Unit,
) {
    val selectedIndex = bottomTabs.indexOfFirst { it.route == currentRoute }.coerceAtLeast(0)
    // Animated as a float index and read inside graphicsLayer below, so each
    // spring frame only moves the highlight layer — it never recomposes the
    // tab row (the old animateDpAsState + Modifier.offset read the value in
    // composition and rebuilt the whole capsule every frame).
    val reducedMotion = rememberReducedMotion()
    val highlightIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        // Preview spring: cubic-bezier(.34,1.45,.44,1) — a gentle overshoot.
        // Reduced motion: the pill snaps to the selected tab instead.
        animationSpec = if (reducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            spring(dampingRatio = 0.72f, stiffness = 340f)
        },
        label = "navHighlight",
    )
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(DockGeometry.Height)
            .padding(DockGeometry.InnerPadding),
    ) {
        val itemWidthPx = constraints.maxWidth / bottomTabs.size.toFloat()
        val highlightWidthDp = with(density) { itemWidthPx.toDp() }

        // Active pill fills the whole tab slot and springs between tabs
        // (preview .dock-pill). Read in graphicsLayer only — no recomposition
        // of the tab row per spring frame.
        Box(
            modifier = Modifier
                .graphicsLayer { translationX = highlightIndex * itemWidthPx }
                .size(width = highlightWidthDp, height = DockGeometry.PillHeight)
                .clip(Mono.ShapePill)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.13f)),
                    ),
                )
                .border(
                    1.dp,
                    Color.White.copy(alpha = 0.24f),
                    Mono.ShapePill,
                ),
        )

        Row(modifier = Modifier.fillMaxSize()) {
            bottomTabs.forEach { tab ->
                CapsuleTabItem(
                    tab = tab,
                    selected = tab.route == currentRoute,
                    capsule = capsule,
                    onSelect = onSelect,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** One dock tab: spring press-scale, ripple pulse, animated tint + icon pop. */
@Composable
private fun CapsuleTabItem(
    tab: BottomTab,
    selected: Boolean,
    capsule: com.aura.aura_ui.ui.theme.CapsuleScheme,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = rememberHapticFeedback()
    val isSelected = selected
    val tint by animateColorAsState(
        targetValue = if (selected) capsule.onCapsule else capsule.onCapsuleDim,
        animationSpec = tween(160),
        label = "tabTint",
    )
    val iconScale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 450f),
        label = "tabIconPop",
    )
    Column(
        modifier = modifier
            .fillMaxSize()
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = isSelected
            }
            .auraPressScale(interaction, pressedScale = 0.94f)
            .clip(Mono.ShapePill)
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = Color.White.copy(alpha = 0.30f)),
            ) {
                if (!selected) haptic(AuraHapticType.LIGHT)
                onSelect(tab.route)
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(
            imageVector = if (selected) tab.selectedIcon else tab.icon,
            // Null: merged tab semantics announce the label text below once.
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = tint,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}
