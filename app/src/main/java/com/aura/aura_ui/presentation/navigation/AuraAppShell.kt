package com.aura.aura_ui.presentation.navigation

import androidx.compose.foundation.border

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.shape.CircleShape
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
import com.aura.aura_ui.presentation.components.dockTintedGlass
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import com.aura.aura_ui.ecosystem.ApiKeysHubScreen
import com.aura.aura_ui.ecosystem.OrbReactionsScreen
import com.aura.aura_ui.ecosystem.ExploreHubScreen
import com.aura.aura_ui.ecosystem.VisualHubScreen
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
    const val CHAT_HUB = "chat_hub"
    const val SORA_PROJECTS = "sora/projects"
    const val SORA_CODE = "sora/code"
    const val SORA_ARTIFACTS = "sora/artifacts"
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
    const val AGENT_HUD_CENTER = "agent/hud_center"
    const val AGENT_STUDIO_TOOLS = "agent/studio_tools"
    const val AGENT_NETWORK = "agent/network"
    const val AGENT_WORKSPACE = "agent/workspace"
    const val AGENT_KNOWLEDGE_HUB = "agent/knowledge_hub"
    const val AGENT_CREATOR_STUDIO = "agent/creator_studio"
    const val AGENT_VISUAL_HUB = "agent/visual_hub"
    const val AGENT_EXPLORE = "agent/explore"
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
    const val SETTINGS_API_KEYS = "settings/api_keys"
    const val SETTINGS_ORB_REACTIONS = "settings/orb_reactions"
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
    AuraRoutes.HOME, AuraRoutes.SORA_PROJECTS, AuraRoutes.SORA_CODE, AuraRoutes.SORA_ARTIFACTS,
)

// Sora preview dock: Chat · Projects · Code · Artifacts (single dark glass pill look).
private val bottomTabs = listOf(
    BottomTab(AuraRoutes.HOME, "Chat", Icons.Outlined.Home, Icons.Filled.Home),
    BottomTab(AuraRoutes.SORA_PROJECTS, "Projects", Icons.Outlined.SmartToy, Icons.Filled.SmartToy),
    BottomTab(AuraRoutes.SORA_CODE, "Code", Icons.Outlined.Hub, Icons.Filled.Hub),
    BottomTab(AuraRoutes.SORA_ARTIFACTS, "Artifacts", Icons.Outlined.Settings, Icons.Filled.Settings),
)

/** Dock order index for a route (subpages count as their parent tab),
 *  used only to pick the tab-switch slide direction. */
private fun tabIndex(route: String?): Int = when {
    route == null -> 0
    route == AuraRoutes.HOME || route == AuraRoutes.CHAT_HUB -> 0
    route == AuraRoutes.SORA_PROJECTS -> 1
    route == AuraRoutes.SORA_CODE -> 2
    route == AuraRoutes.SORA_ARTIFACTS -> 3
    route.startsWith("settings") -> 3
    else -> 1 // agent + everything under it
}

/** +1 when moving to a right-hand tab, -1 to a left-hand one. */
private fun tabDirection(from: String?, to: String?): Int =
    if (tabIndex(to) >= tabIndex(from)) 1 else -1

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
            BlockScreen(title = "Sora is turned off", message = state.message, updateUrl = null, scheme = scheme)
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
    // v32 dock backdrop: NavHost content is recorded into this layer
    // (display list only) so the dock islands can draw it back blurred
    // inside their pill clip (Look 5 tinted glass). Content itself
    // draws directly/opaque — no translucent full-screen layer (v24
    // ghosting). Recording pauses on Chat Hub, where the dock hides.
    val dockBackdrop = rememberGraphicsLayer()
    var navOrigin by remember { mutableStateOf(Offset.Zero) }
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
        // v25: NO full-screen capture layer. v24 recorded the whole
        // NavHost into a translucent GraphicsLayer for dock backdrop
        // blur; that recreated the pre-v22 translucent-window ghosting
        // (Settings text doubling/smearing while scrolling) and the
        // blur geometry never actually drew. Content draws directly;
        // the dock's frosted material carries the glass look.
        val reducedMotion = rememberReducedMotion()
        Column(modifier = Modifier.fillMaxSize()) {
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
                .weight(1f)
                .onGloballyPositioned { navOrigin = it.positionInRoot() }
                .drawWithContent {
                    if (currentRoute != AuraRoutes.CHAT_HUB) {
                        dockBackdrop.record { this@drawWithContent.drawContent() }
                    }
                    drawContent()
                },
            // v41 tab switch, new look (Gyan: "tab switch or new look
            // or animation"): directional micro-slide — the incoming
            // screen glides in from the side of the tapped tab (right
            // tabs from the right, left tabs from the left) over 260ms
            // with a shallow fade from 55% (never from 0: the v15
            // black-flash lesson), while the outgoing screen slips
            // 1/32 width the other way and fades in 140ms. The overlap
            // window is short and mostly opaque, so no text-over-text
            // ghosting (2026-12-12 lesson); layer-phase only, no
            // relayout. Reduced motion = instant swap, as before.
            enterTransition = {
                if (reducedMotion) EnterTransition.None else {
                    val dir = tabDirection(
                        initialState.destination.route,
                        targetState.destination.route,
                    )
                    slideInHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        initialOffsetX = { full -> dir * full / 18 },
                    ) + fadeIn(tween(200), initialAlpha = 0.55f)
                }
            },
            exitTransition = {
                if (reducedMotion) ExitTransition.None else {
                    val dir = tabDirection(
                        initialState.destination.route,
                        targetState.destination.route,
                    )
                    slideOutHorizontally(
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        targetOffsetX = { full -> -dir * full / 32 },
                    ) + fadeOut(tween(140))
                }
            },
            popEnterTransition = {
                if (reducedMotion) EnterTransition.None else {
                    slideInHorizontally(
                        animationSpec = tween(260, easing = FastOutSlowInEasing),
                        initialOffsetX = { full -> -full / 18 },
                    ) + fadeIn(tween(200), initialAlpha = 0.55f)
                }
            },
            popExitTransition = {
                if (reducedMotion) ExitTransition.None else {
                    slideOutHorizontally(
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        targetOffsetX = { full -> full / 32 },
                    ) + fadeOut(tween(140))
                }
            },
        ) {
            // ── Top level ──────────────────────────────────────────────
            composable(AuraRoutes.HOME) {
                com.aura.aura_ui.presentation.screens.home.SoraHomeScreen(
                    onStartChat = onStartChat,
                    onOpenBrowser = onOpenBrowser,
                    onOpenSettings = { onSelectTab(AuraRoutes.SETTINGS) },
                    onOpenChatHub = { navController.navigate(AuraRoutes.CHAT_HUB) },
                    onOpenRoute = { route -> navController.navigate(route) },
                )
            }
            composable(AuraRoutes.SORA_PROJECTS) {
                com.aura.aura_ui.presentation.screens.home.SoraHomeScreen(
                    onStartChat = onStartChat, onOpenBrowser = onOpenBrowser,
                    onOpenSettings = { onSelectTab(AuraRoutes.SETTINGS) },
                    onOpenChatHub = { navController.navigate(AuraRoutes.CHAT_HUB) },
                    onOpenRoute = { route -> navController.navigate(route) },
                    initialPanel = com.aura.aura_ui.presentation.screens.home.SoraPanel.PROJECTS,
                )
            }
            composable(AuraRoutes.SORA_CODE) {
                com.aura.aura_ui.presentation.screens.home.SoraHomeScreen(
                    onStartChat = onStartChat, onOpenBrowser = onOpenBrowser,
                    onOpenSettings = { onSelectTab(AuraRoutes.SETTINGS) },
                    onOpenChatHub = { navController.navigate(AuraRoutes.CHAT_HUB) },
                    onOpenRoute = { route -> navController.navigate(route) },
                    initialPanel = com.aura.aura_ui.presentation.screens.home.SoraPanel.CODE,
                )
            }
            composable(AuraRoutes.SORA_ARTIFACTS) {
                com.aura.aura_ui.presentation.screens.home.SoraHomeScreen(
                    onStartChat = onStartChat, onOpenBrowser = onOpenBrowser,
                    onOpenSettings = { onSelectTab(AuraRoutes.SETTINGS) },
                    onOpenChatHub = { navController.navigate(AuraRoutes.CHAT_HUB) },
                    onOpenRoute = { route -> navController.navigate(route) },
                    initialPanel = com.aura.aura_ui.presentation.screens.home.SoraPanel.ARTIFACTS,
                )
            }
            composable(AuraRoutes.CHAT_HUB) {
                com.aura.aura_ui.presentation.screens.home.IrisChatHubScreen(
                    onBack = { navController.navigateUp() },
                    onOpenMemory = { navController.navigate(AuraRoutes.AGENT_MEMORY) },
                    onOpenIdeas = { navController.navigate(AuraRoutes.AGENT_CREATOR_STUDIO) },
                    onOpenTasks = { navController.navigate(AuraRoutes.AGENT_BACKGROUND_JOBS) },
                    onOpenApps = { onSelectTab(AuraRoutes.HOME) },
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
                    onOpenVisualHub = { navController.navigate(AuraRoutes.AGENT_VISUAL_HUB) },
                    onOpenExplore = { navController.navigate(AuraRoutes.AGENT_EXPLORE) },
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
                    onOpenVoice = { navController.navigate(AuraRoutes.AGENT_VOICE) },
                    onOpenApiKeys = { navController.navigate(AuraRoutes.SETTINGS_API_KEYS) },
                    onOpenOrbReactions = { navController.navigate(AuraRoutes.SETTINGS_ORB_REACTIONS) },
                    onOpenStudioTools = { navController.navigate(AuraRoutes.AGENT_STUDIO_TOOLS) },
                    onOpenCharacter = { navController.navigate(AuraRoutes.AGENT_CHARACTER) },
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
            composable(
                AuraRoutes.AGENT_BRAIN + "?provider={provider}",
                arguments = listOf(
                    navArgument("provider") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) { entry ->
                ProviderSettingsScreen(
                    initialEndpointId = entry.arguments?.getString("provider"),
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
                    onOpenHudCenter = { navController.navigate(AuraRoutes.AGENT_HUD_CENTER) },
                )
            }
            // v36 HUD Command Center.
            composable(AuraRoutes.AGENT_HUD_CENTER) {
                com.aura.aura_ui.hud.HudCommandCenterScreen(
                    onBack = { navController.navigateUp() },
                    onOpenAgentNetwork = { navController.navigate(AuraRoutes.AGENT_NETWORK) },
                    onOpenApiKeys = { navController.navigate(AuraRoutes.SETTINGS_API_KEYS) },
                    onOpenVoiceGuardian = {
                        navController.navigate(AuraRoutes.SETTINGS_VOICE_GUARDIAN)
                    },
                    onOpenMemory = { navController.navigate(AuraRoutes.AGENT_MEMORY) },
                    onOpenVoiceSettings = { navController.navigate(AuraRoutes.AGENT_VOICE) },
                    onOpenCallControl = {
                        navController.navigate(AuraRoutes.SETTINGS_CALL_CONTROL)
                    },
                )
            }
            // v42: Iris OS screen removed; useful cards live in
            // Studio Tools (Emotion, Focus, Glass, Linux).
            composable(AuraRoutes.AGENT_STUDIO_TOOLS) {
                com.aura.aura_ui.irisos.StudioToolsScreen(
                    onBack = { navController.navigateUp() },
                    onOpenRoute = { route -> navController.navigate(route) },
                    onRunCommand = { command -> onStartChat(command) },
                    onOpenBrowser = onOpenBrowser,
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
            composable(AuraRoutes.AGENT_VISUAL_HUB) {
                VisualHubScreen(onBack = { navController.navigateUp() })
            }
            composable(AuraRoutes.AGENT_EXPLORE) {
                ExploreHubScreen(
                    onBack = { navController.navigateUp() },
                    onOpenChat = { navController.navigate(AuraRoutes.CHAT_HUB) },
                )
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
            composable(AuraRoutes.SETTINGS_API_KEYS) {
                ApiKeysHubScreen(
                    onBack = { navController.navigateUp() },
                    onOpenBrainProvider = { providerId ->
                        navController.navigate(
                            AuraRoutes.AGENT_BRAIN + "?provider=" + providerId,
                        )
                    },
                    onOpenVoiceSettings = { navController.navigate(AuraRoutes.AGENT_VOICE) },
                    onOpenTavilyKey = { navController.navigate(AuraRoutes.SETTINGS_TAVILY) },
                )
            }
            composable(AuraRoutes.SETTINGS_ORB_REACTIONS) {
                OrbReactionsScreen(onBack = { navController.navigateUp() })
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
                    onOpenApiKeys = { navController.navigate(AuraRoutes.SETTINGS_API_KEYS) },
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
    // Chat Hub is a full page with its own message bar — the dock would
    // sit on top of it, so it stays hidden there.
    if (currentRoute != AuraRoutes.CHAT_HUB) {
    Box(modifier = Modifier.align(Alignment.BottomCenter)) {
        MonoBottomBar(
            currentRoute = currentRoute,
            scheme = scheme,
            onSelect = onSelectTab,
            onBack = onCapsuleBack,
            backdrop = dockBackdrop,
            backdropOrigin = { navOrigin },
        )
    }
    }
    // v42: no edge glow inside Iris itself (Gyan order) —
    // Edge Light overlay over other apps is unchanged.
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
    // v33 dedupe: while a Screen Share session owns the green frame,
    // the shell Edge Light stays off — exactly one edge glow at a time.
    val screenShareActive by com.aura.aura_ui.overlay.ScreenShareSession
        .active.collectAsStateWithLifecycle()
    if (com.aura.aura_ui.overlay.edgeFrameOwner(screenShareActive) ==
        com.aura.aura_ui.overlay.EdgeFrameOwner.SCREEN_SHARE
    ) {
        return
    }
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
    AuraRoutes.AGENT_STUDIO_TOOLS to "Studio Tools",
    AuraRoutes.AGENT_NETWORK to "Agent Network",
    AuraRoutes.AGENT_WORKSPACE to "Workspace",
    AuraRoutes.AGENT_KNOWLEDGE_HUB to "Knowledge Hub",
    AuraRoutes.AGENT_CREATOR_STUDIO to "Creator Studio",
    AuraRoutes.AGENT_VISUAL_HUB to "Visual Hub",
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
    AuraRoutes.CHAT_HUB to "Chat",
    AuraRoutes.ACTIVITY to "Activity",
    AuraRoutes.ACTIVITY_SESSION to "Session",
    AuraRoutes.ACTIVITY_RETENTION to "Retention",
    AuraRoutes.SETTINGS_TAVILY to "Search key",
    AuraRoutes.SETTINGS_API_KEYS to "API Keys",
    AuraRoutes.SETTINGS_ORB_REACTIONS to "Orb Reactions",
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
 * The dock — v23 "Ruby App Fixed Dock #06: Split Liquid Island
 * (Zero-Clip)", the user's exact design in native Compose:
 * two frosted liquid-glass islands 10dp apart — a wide left pill
 * (Home/Agent/MCP) and a separate round right pill (Settings alone) —
 * 60dp tall, 48dp tabs, fully round. The selected tab expands
 * (flex 2.35) and shows its label beside the outlined icon; the rest
 * are icon-only. Settings selected expands the right island while the
 * left pill shrinks. Spring ~0.42s, label slides/fades in, and widths
 * are normalised by DockGeometry so nothing ever clips.
 *
 * Material (v39, Look 10 Clear Ice Rim — Gyan's pick): ice glass
 * rgba(214,232,238) at .88/.86 alpha with 38dp backdrop blur bounded
 * to each island's pill clip, chamakti white rim, dark slate icons
 * (#2F454F), selected capsule deep ice-navy (#17333F) with pale label
 * (#EAF6FA) expanding fluidly; Settings circle shares the material.
 * Frosted, never transparent: behind-text stays unreadable.
 * On subpages the left island morphs into ‹ back · title and the right
 * island stays as the Settings shortcut.
 */
@Composable
private fun MonoBottomBar(
    currentRoute: String?,

    scheme: MonoScheme,
    onSelect: (String) -> Unit,
    onBack: () -> Unit,
    backdrop: GraphicsLayer? = null,
    backdropOrigin: () -> Offset = { Offset.Zero },
) {
    val capsule = com.aura.aura_ui.ui.theme.Capsule.scheme()
    val isTabLevel = currentRoute == null || bottomTabs.any { it.route == currentRoute }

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
        androidx.compose.animation.AnimatedContent(
            targetState = isTabLevel,
            transitionSpec = {
                // v41: dock morphs between tabs/context with a soft
                // rise+fade instead of an instant swap.
                (fadeIn(tween(220)) + androidx.compose.animation.slideInVertically(
                    tween(260, easing = FastOutSlowInEasing),
                ) { it / 4 }) togetherWith
                    (fadeOut(tween(140)) + androidx.compose.animation.slideOutVertically(
                        tween(200, easing = FastOutSlowInEasing),
                    ) { it / 4 })
            },
            label = "dockMode",
        ) { tabLevel ->
            if (tabLevel) {
                CapsuleTabs(currentRoute = currentRoute, capsule = capsule, onSelect = onSelect, backdrop = backdrop, backdropOrigin = backdropOrigin)
            } else {
                CapsuleContext(
                    title = titleFor(currentRoute),
                    capsule = capsule,
                    onBack = onBack,
                    onOpenSettings = { onSelect(AuraRoutes.SETTINGS) },
                    backdrop = backdrop,
                    backdropOrigin = backdropOrigin,
                )
            }
        }
    }
}

/** One frosted liquid-glass island: pill shape, inset highlight, drop shadow. */
@Composable
private fun DockIsland(
    modifier: Modifier = Modifier,
    backdrop: GraphicsLayer? = null,
    backdropOrigin: () -> Offset = { Offset.Zero },
    content: @Composable () -> Unit,
) {
    val dockContext = LocalContext.current
    remember(dockContext) { com.aura.aura_ui.irisos.GlassStudioPrefs.hydrate(dockContext) }
    val glass by com.aura.aura_ui.irisos.GlassStudioPrefs.settings
        .collectAsStateWithLifecycle()
    val islandShape = RoundedCornerShape(glass.radiusDp.dp)
    Surface(
        shape = islandShape,
        color = Color.Transparent,
        shadowElevation = 0.dp,
        modifier = modifier
            .height(DockGeometry.Height)
            .dockTintedGlass(islandShape, backdrop, backdropOrigin),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier.padding(DockGeometry.InnerPadding),
                contentAlignment = Alignment.Center,
            ) { content() }
        }
    }
}

/** Subpage mode: ‹ back · title in the left island, Settings island right. */
@Composable
private fun CapsuleContext(
    title: String,
    capsule: com.aura.aura_ui.ui.theme.CapsuleScheme,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    backdrop: GraphicsLayer? = null,
    backdropOrigin: () -> Offset = { Offset.Zero },
) {
    val haptic = rememberHapticFeedback()
    // Two fast taps used to pop two screens (navigateUp twice before the
    // dock morphed back to tabs). One back per guard window.
    val backGuard = rememberTapGuard()
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
    Row(
        modifier = Modifier.width(DockGeometry.DesignWidth.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement
            .spacedBy(DockGeometry.IslandGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DockIsland(modifier = Modifier.weight(1f), backdrop = backdrop, backdropOrigin = backdropOrigin) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val backInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(DockGeometry.PillHeight)
                        .auraPressScale(backInteraction, pressedScale = 0.92f)
                        .clip(CircleShape)
                        .background(Color(0xFFFFFFFF).copy(alpha = 0.08f))
                        .clickable(
                            interactionSource = backInteraction,
                            indication = ripple(color = Color(0xFFFFFFFF).copy(alpha = 0.18f)),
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
                        tint = Color(0xFFCFC9C2),
                        modifier = Modifier.size(20.dp),
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color(0xFFFFFFFF),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                )
            }
        }
        DockIsland(modifier = Modifier.width(DockGeometry.Height), backdrop = backdrop, backdropOrigin = backdropOrigin) {
            val settingsInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .size(DockGeometry.PillHeight)
                    .auraPressScale(settingsInteraction, pressedScale = 0.92f)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = settingsInteraction,
                        indication = ripple(color = Color(0xFFFFFFFF).copy(alpha = 0.18f)),
                        onClick = {
                            haptic(AuraHapticType.LIGHT)
                            onOpenSettings()
                        },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = Color(0xFFCFC9C2),
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
    }
}

/**
 * Top-level mode: split islands with expanding selected tab. Each tab's
 * flex springs between 1 and 2.35 (~0.42s soft spring); island/tab
 * widths come from DockGeometry's normalised math, so the two islands
 * plus the 10dp gap always sum to the dock width — zero clip, mid-
 * animation included. Reduced motion snaps instead of springing.
 */
@Composable
private fun CapsuleTabs(
    currentRoute: String?,
    capsule: com.aura.aura_ui.ui.theme.CapsuleScheme,
    onSelect: (String) -> Unit,
    backdrop: GraphicsLayer? = null,
    backdropOrigin: () -> Offset = { Offset.Zero },
) {
    val reducedMotion = rememberReducedMotion()
    val flexSpec = if (reducedMotion) {
        androidx.compose.animation.core.snap()
    } else {
        // v31 fluid: sliding liquid-glass indicator stretch + spring
        // overshoot on tab switch (layout/design unchanged).
        spring<Float>(dampingRatio = 0.72f, stiffness = 210f)
    }
    val flexes = bottomTabs.map { tab ->
        val flex by animateFloatAsState(
            targetValue = DockGeometry.flexFor(tab.route == currentRoute),
            animationSpec = flexSpec,
            label = "dockFlex-${tab.label}",
        )
        flex
    }
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        // Design width centred; only narrower screens scale down.
        val totalWidth = minOf(maxWidth.value, DockGeometry.DesignWidth)
        val (leftWidth, rightWidth) = DockGeometry.islandWidths(totalWidth, flexes)
        Row(
            modifier = Modifier.width(totalWidth.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement
                .spacedBy(DockGeometry.IslandGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DockIsland(modifier = Modifier.width(leftWidth.dp), backdrop = backdrop, backdropOrigin = backdropOrigin) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    bottomTabs.take(3).forEachIndexed { index, tab ->
                        CapsuleTabItem(
                            tab = tab,
                            selected = tab.route == currentRoute,
                            capsule = capsule,
                            onSelect = onSelect,
                            modifier = Modifier.width(
                                DockGeometry.tabWidth(totalWidth, flexes, index).dp,
                            ),
                        )
                    }
                }
            }
            DockIsland(modifier = Modifier.width(rightWidth.dp), backdrop = backdrop, backdropOrigin = backdropOrigin) {
                val tab = bottomTabs[3]
                CapsuleTabItem(
                    tab = tab,
                    selected = tab.route == currentRoute,
                    capsule = capsule,
                    onSelect = onSelect,
                    modifier = Modifier.width(
                        DockGeometry.tabWidth(totalWidth, flexes, 3).dp,
                    ),
                )
            }
        }
    }
}

/**
 * One dock tab: outlined vector icon always; the label slides/fades in
 * beside it only when selected. Selected gets the light glass
 * highlight so the choice reads at a glance. Zero-clip: single line,
 * no wrap, content centred inside the tab's normalised width.
 */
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
    val tint by animateColorAsState(
        // Clear Ice: dark slate on ice, pale on the deep selected capsule.
        targetValue = if (selected) Color.White else Color(0xFFCFC9C2),
        animationSpec = tween(200),
        label = "tabTint",
    )
    val highlightAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(260),
        label = "tabHighlight",
    )
    Row(
        modifier = modifier
            .height(DockGeometry.PillHeight)
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
            }
            .auraPressScale(interaction, pressedScale = 0.94f)
            .clip(CircleShape)
            // Selected capsule: solid deep ice-navy #17333F (preview
            // --sel-bg), fluidly sliding/expanding with the flex spring.
            .background(Color.White.copy(alpha = 0.16f * highlightAlpha))
            .border(
                1.dp,
                Color.White.copy(alpha = 0.25f * highlightAlpha),
                CircleShape,
            )
            .clickable(
                interactionSource = interaction,
                indication = ripple(color = Color(0xFFFFFFFF).copy(alpha = 0.18f)),
            ) {
                if (!selected) haptic(AuraHapticType.LIGHT)
                onSelect(tab.route)
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(
            // Outlined thin-line vector icons in both states (design #06).
            imageVector = tab.icon,
            // Null: merged tab semantics announce the label once.
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        AnimatedVisibility(
            visible = selected,
            enter = fadeIn(tween(240)) + expandHorizontally(tween(320)),
            exit = fadeOut(tween(160)) + shrinkHorizontally(tween(240)),
        ) {
            Text(
                text = tab.label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = tint,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}
