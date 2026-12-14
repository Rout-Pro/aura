package com.aura.aura_ui.presentation.screens.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import com.aura.aura_ui.agent.conversation.PersonaOwner
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.data.preferences.BrowserLaunchAction
import com.aura.aura_ui.data.preferences.BrowserQuickLaunchStore
import com.aura.aura_ui.data.preferences.RecentCommand
import com.aura.aura_ui.data.preferences.browserLaunchAction
import com.aura.aura_ui.data.preferences.RecentCommandTime
import com.aura.aura_ui.data.preferences.RecentCommandsStore
import com.aura.aura_ui.presentation.components.AiDisclaimer
import com.aura.aura_ui.presentation.components.rememberTapGuard
import com.aura.aura_ui.presentation.components.AuraLogoAvatar
import com.aura.aura_ui.presentation.components.AuraOrb
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceSessionControls
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.AuraWordmark
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.auraHomeEnter
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.presentation.components.AuraWhiteLogo
import com.aura.aura_ui.presentation.components.BloodDot
import com.aura.aura_ui.presentation.components.dockBottomClearance
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.ui.theme.Capsule
import com.aura.aura_ui.ui.theme.CapsuleScheme
import java.util.Calendar

// ============================================================================
// HOME — Capsule design (2026-07-10), liquid-glass revision. Deep navy-black
// canvas; glass Iris pill + Browser pill + activity button in the frosted
// header; ONE glass hero card carrying the greeting and display headline;
// the character Orb as the only voice control with one quiet rotating
// command suggestion under it (the three big Try Saying cards were
// removed in v22 at the user's request — they read oversized); the
// flowing strip of the user's own apps (AppFlowStrip, back
// at the user's request, built draw-phase-only so it cannot lag); health
// banner in
// a red tint when a core permission is broken. The frosted dock
// (AuraAppShell) floats below. The overlay opens only from here.
// ============================================================================

/** Core-permission health used by the conditional banner. */
data class HomeHealth(
    val accessibilityEnabled: Boolean,
    val overlayGranted: Boolean,
    val micGranted: Boolean,
) {
    val broken: Boolean get() = !accessibilityEnabled || !overlayGranted || !micGranted

    val firstIssue: String
        get() = when {
            !accessibilityEnabled -> "Accessibility service is off"
            !overlayGranted -> "Overlay permission missing"
            !micGranted -> "Microphone permission missing"
            else -> ""
        }
}

/** Where the health banner's Fix action goes for a given [HomeHealth]. */
internal enum class HomeHealthFixTarget {
    /** Accessibility is off: straight to the system Accessibility settings. */
    ACCESSIBILITY_SYSTEM_SETTINGS,

    /** Overlay/mic issue: the in-app Check Permissions route. */
    CHECK_PERMISSIONS,
}

/**
 * Accessibility gets the direct system page — it is the one fix Android
 * only allows there, and routing through Check Permissions first just
 * added a tap. Overlay and mic keep the in-app route, where their
 * guided flows live.
 */
internal fun homeHealthFixTarget(health: HomeHealth): HomeHealthFixTarget =
    if (!health.accessibilityEnabled) {
        HomeHealthFixTarget.ACCESSIBILITY_SYSTEM_SETTINGS
    } else {
        HomeHealthFixTarget.CHECK_PERMISSIONS
    }

/**
 * Honest hint under the Orb. Tapping the Orb while a session is live
 * ENDS the session (it never pauses), so the hint says exactly that.
 */
internal fun orbHintText(sessionActive: Boolean): String =
    if (sessionActive) {
        "Tap the Orb to end the session"
    } else {
        "Say a command, or tap the suggestion below"
    }

/** Re-checks the core permissions every time the screen resumes. */
@Composable
fun rememberHomeHealth(): HomeHealth {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var health by remember { mutableStateOf(checkHealth(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) health = checkHealth(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return health
}

private fun checkHealth(context: Context): HomeHealth {
    // Registry check (Settings.Secure string read), not
    // getEnabledAccessibilityServiceList(): that parcels an
    // AccessibilityServiceInfo for every enabled service on the phone and
    // ran on the main thread on every Home ON_RESUME — the return-from-
    // system-settings frame. Same verdict, far cheaper.
    val accessibilityOn =
        com.aura.aura_ui.presentation.permissions.PermissionRegistry
            .byId("accessibility")
            ?.let {
                com.aura.aura_ui.presentation.permissions.PermissionRegistry
                    .isGrantedSafe(it, context)
            } ?: false
    return HomeHealth(
        accessibilityEnabled = accessibilityOn,
        overlayGranted = Settings.canDrawOverlays(context),
        micGranted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED,
    )
}

@Composable
fun AuraHomeScreen(
    onStartChat: (seedCommand: String?) -> Unit,
    onOpenActivity: () -> Unit,
    onOpenBrowser: () -> Unit,
    onFixHealth: () -> Unit,
    onOpenNotes: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier,
    runActive: Boolean = false,
) {
    val cs = Capsule.scheme()
    val health = rememberHomeHealth()
    // The user's own name if they set one (Settings → Voice & Companion), else
    // no name at all. This was hardcoded to the developer's name, so every
    // install greeted its user as "Dinesh".
    val context = LocalContext.current
    // Name + time-of-day greeting, refreshed on every resume so a name set
    // in Settings (or the hour rolling over while the app sat in recents)
    // shows up without a cold start.
    var name by remember { mutableStateOf(PersonaOwner.get(context)) }
    var greeting by remember { mutableStateOf(greetingForHour()) }
    val homeLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(homeLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                name = PersonaOwner.get(context)
                greeting = greetingForHour()
                // Feature-enable confirmation lives in MainActivity.onResume
                // (any screen), not only here on Home.
            }
        }
        homeLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { homeLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Recent activity: the last commands actually given (persisted by
    // RecentCommandsStore from the overlay's executeAgent funnel). Hydrated
    // here so a cold start shows them; the flow keeps the list live when a
    // command finishes while Home is behind the overlay.
    // Orb state comes from the live voice session: the overlay publishes
    // phase + audio level to VoiceStatusRegistry, and mute/hold live in
    // VoiceSessionControls. No local/fake state.
    val voiceStatus by VoiceStatusRegistry.status.collectAsStateWithLifecycle()
    // v18 Character mode: companion sprite beside the Orb when enabled.
    // v20 Orb theme: CHARACTER (default) is Iris herself inside the
    // glass Orb; CLASSIC is the original Siri-like Orb; HUD_REACTOR adds
    // the instrument ring behind the Classic Orb.
    androidx.compose.runtime.LaunchedEffect(context) {
        com.aura.aura_ui.presence.character.CharacterModePrefs.hydrate(context)
        com.aura.aura_ui.ui.theme.OrbThemePrefs.hydrate(context)
    }
    val characterModeOn by com.aura.aura_ui.presence.character.CharacterModePrefs
        .enabled.collectAsStateWithLifecycle()
    val orbTheme by com.aura.aura_ui.ui.theme.OrbThemePrefs.theme
        .collectAsStateWithLifecycle()
    val audioLevelState = VoiceStatusRegistry.audioLevel.collectAsStateWithLifecycle()
    val sessionControls by VoiceSessionControls.state.collectAsStateWithLifecycle()
    val sessionActive = voiceStatus != AuraStatus.Idle || sessionControls.anyEngaged
    val orbState = when (voiceStatus) {
        AuraStatus.Listening -> AuraOrbState.LISTENING
        AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying ->
            AuraOrbState.PROCESSING
        AuraStatus.Speaking -> AuraOrbState.SPEAKING
        // AuraStatus carries no error phase by design; a broken core
        // permission is the real warning signal Home already tracks.
        AuraStatus.Idle -> if (health.broken) AuraOrbState.ERROR else AuraOrbState.IDLE
    }
    val orbStatusText = when (orbState) {
        AuraOrbState.IDLE -> "Tap the orb to talk"
        AuraOrbState.LISTENING -> "Listening…"
        AuraOrbState.PROCESSING -> "Working on it…"
        AuraOrbState.SPEAKING -> "Speaking…"
        // Health banner below names the exact issue; this only flags it.
        AuraOrbState.ERROR -> "A setup step needs attention"
    }
    val haptic = rememberHapticFeedback()
    // Orb start/end is decided from live session status, which lags the
    // tap: a double-tap used to fire onStartChat twice (or start then
    // instantly end). One Orb action per guard window.
    val orbGuard = rememberTapGuard()
    remember(context) { RecentCommandsStore.hydrate(context) }
    val recentCommands by RecentCommandsStore.commands.collectAsStateWithLifecycle()
    // Iris Browser sheet + its Quick Launch toggle. The toggle's only
    // effect is this routing: ON opens the browser straight from the
    // pill, OFF shows the sheet first. Long-pressing the pill always
    // opens the sheet, so the toggle can be turned back off.
    remember(context) { BrowserQuickLaunchStore.hydrate(context) }
    val browserQuickLaunch by BrowserQuickLaunchStore.enabled.collectAsStateWithLifecycle()
    var showBrowserSheet by rememberSaveable { mutableStateOf(false) } // rotation keeps the sheet
    // v25 (user video): tapping the IRIS brand pill opens her profile
    // panel; the + button opens in-app chat (type a message to Iris).
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }
    var showChatSheet by rememberSaveable { mutableStateOf(false) }
    val onBrowserPillTap = {
        when (browserLaunchAction(browserQuickLaunch)) {
            BrowserLaunchAction.OPEN_DIRECTLY -> onOpenBrowser()
            BrowserLaunchAction.SHOW_SHEET -> showBrowserSheet = true
        }
    }

    // Status-bar inset: the app is edge-to-edge (MainActivity), and Home is
    // the one tab that does not sit in AuraScreenScaffold — its frosted
    // header used to start at y=0, so the wordmark sat UNDER the clock /
    // recording pill / battery and only "Aur" showed (v15 video). The
    // header's frosted layer still extends behind the status bar, but its
    // content starts below the inset, and the scroll column's top spacer
    // grows by the same inset so the hero clears the taller header.
    val statusBarTop = with(LocalDensity.current) {
        WindowInsets.statusBars.getTop(this).toDp()
    }
    val headerClearance = statusBarTop + 84.dp

    // No ambientGlow here: the shell Box (AuraAppShell) already paints it
    // full-screen behind the NavHost, so Home stays transparent and the
    // shell glow shows through — painting it again doubled the
    // full-screen gradient layers (and the glow intensity) on Home only.
    Box(
        modifier = modifier.fillMaxSize(),
    ) {
        // Scrollable body FIRST, frosted header overlaid on top (preview v2):
        // content scrolls behind the header and dims under its translucent
        // glass instead of overlapping the brand text. Top padding clears
        // the header at rest; bottom clearance clears the floating dock.
        Column(
            modifier = Modifier.fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = 18.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val fit = homeScale(bodyHeightDp = maxHeight.value, widthDp = maxWidth.value)
                // v22: the inner column's minimum height is the FULL
                // viewport. It used to be maxHeight - 84dp, which parked
                // the disclaimer + dock-clearance spacer 84dp short of
                // the screen bottom — the disclaimer sat half behind the
                // floating dock and could not scroll clear of it. With
                // the full height, SpaceBetween puts the disclaimer
                // exactly one dock-clearance above the bottom edge.
                val viewport = maxHeight
                val homeScroll = rememberScrollState()
                Column(modifier = Modifier.fillMaxSize().verticalScroll(homeScroll)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = viewport),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            // Clears the frosted header INCLUDING the
                            // status-bar inset (see headerClearance above).
                            Spacer(Modifier.height(headerClearance))
                            // ── THE HERO — one grainy-peach card carrying the voice moment.
                            Box(
                                modifier = Modifier.auraHomeEnter(1)
                                    .graphicsLayer {
                                        // Gentle parallax: the greeting
                                        // drifts slower than the scroll.
                                        translationY = homeScroll.value * 0.08f
                                    },
                            ) {
                            HeroCard(
                                cs = cs,
                                greeting = if (name.isNullOrBlank()) greeting else "$greeting, $name",
                                runActive = runActive,
                                fit = fit,
                            )
                            }
                            if (health.broken) {
                                Spacer(Modifier.height(12.dp))
                                HealthBanner(
                                    cs = cs,
                                    issue = health.firstIssue,
                                    onFix = {
                                        when (homeHealthFixTarget(health)) {
                                            HomeHealthFixTarget.ACCESSIBILITY_SYSTEM_SETTINGS -> {
                                                val permission =
                                                    PermissionRegistry.byId("accessibility")
                                                val opened = permission?.let {
                                                    openPermissionSystemPage(
                                                        context,
                                                        it,
                                                        onScreenCapture = {},
                                                    )
                                                } ?: false
                                                // Never a dead tap: if the system
                                                // page would not open, fall back
                                                // to Check Permissions.
                                                if (!opened) onFixHealth()
                                            }
                                            HomeHealthFixTarget.CHECK_PERMISSIONS ->
                                                onFixHealth()
                                        }
                                    },
                                )
                            }
                            // ── THE ORB — the voice control itself, in the
                            // place the Daily Briefing card used to sit.
                            // Tap starts the voice session; tap again
                            // ends it through the same controls bridge
                            // the notification End button uses.
                            Column(
                                modifier = Modifier.fillMaxWidth().auraHomeEnter(2),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val orbSize = (152.dp * fit).coerceIn(136.dp, 172.dp)
                                    // v19 HUD Reactor: ring BEHIND the Orb,
                                    // only when the user picked that theme.
                                    // Classic renders exactly as before.
                                    if (orbTheme ==
                                        com.aura.aura_ui.ui.theme.OrbTheme.HUD_REACTOR
                                    ) {
                                        com.aura.aura_ui.ui.theme.HudReactorRing(
                                            state = orbState,
                                            level = audioLevelState,
                                            size = orbSize * 1.45f,
                                        )
                                    }
                                    val onOrbTap = {
                                        if (orbGuard.tryAcquire()) {
                                            haptic(AuraHapticType.LIGHT)
                                            if (sessionActive) {
                                                VoiceSessionControls.endSession()
                                            } else {
                                                onStartChat(null)
                                            }
                                        }
                                    }
                                    if (orbTheme ==
                                        com.aura.aura_ui.ui.theme.OrbTheme.CHARACTER
                                    ) {
                                        // v20 default: Iris herself inside
                                        // the glass Orb — same tap, same
                                        // sole voice control.
                                        com.aura.aura_ui.presentation.components
                                            .IrisOrbCharacter(
                                                state = orbState,
                                                level = audioLevelState,
                                                persona = com.aura.aura_ui.data
                                                    .preferences.VoicePreferences
                                                    .personaStyle(context),
                                                onTap = onOrbTap,
                                                size = orbSize,
                                            )
                                    } else {
                                        AuraOrb(
                                            state = orbState,
                                            level = audioLevelState,
                                            onTap = onOrbTap,
                                            size = orbSize,
                                        )
                                    }
                                    // The small companion sprite would
                                    // duplicate the character Orb, so it
                                    // only rides beside Classic/HUD.
                                    if (characterModeOn && orbTheme !=
                                        com.aura.aura_ui.ui.theme.OrbTheme.CHARACTER
                                    ) {
                                        com.aura.aura_ui.presence.character.IrisCharacter(
                                            persona = com.aura.aura_ui.data.preferences
                                                .VoicePreferences.personaStyle(context),
                                            state = orbState,
                                            size = 72.dp,
                                            // Lip-sync: the mouth follows the
                                            // real live voice level.
                                            voiceLevel = audioLevelState,
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .offset(x = 34.dp, y = 10.dp),
                                        )
                                    }
                                    // Attention signal is a small badge, never
                                    // a colour change: the orb keeps its
                                    // Siri-like colours in every state (v13).
                                    if (orbState == AuraOrbState.ERROR) {
                                        // In HUD mode the Box is the ring, so
                                        // pull the badge back to the Orb's edge.
                                        val badgeInset = if (orbTheme ==
                                            com.aura.aura_ui.ui.theme.OrbTheme.HUD_REACTOR
                                        ) {
                                            orbSize * 0.225f + 18.dp
                                        } else {
                                            18.dp
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = -badgeInset, y = badgeInset)
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFF59E0B)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                "!",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 13.sp,
                                                ),
                                                color = Color(0xFF1A1206),
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    orbStatusText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = cs.sub,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    orbHintText(sessionActive),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = LiquidGlass.InkFaint,
                                    textAlign = TextAlign.Center,
                                )
                                // One quiet rotating example command —
                                // the whole Try Saying job in a single
                                // line (v22: the three big cards are
                                // gone). Tap runs the example.
                                if (!sessionActive) {
                                    TrySayingLine(onPromptTap = onStartChat)
                                }
                            }
                            // Real history beats example prompts: once the
                            // user has said anything, their last commands sit
                            // right under the hero, tap to run again. Hidden
                            // entirely while empty — no placeholder card.
                            if (recentCommands.isNotEmpty()) {
                                Spacer(Modifier.height(16.dp))
                                RecentCommandsSection(
                                    cs = cs,
                                    commands = recentCommands.take(RecentCommandsStore.HOME_LIMIT),
                                    onCommand = onStartChat,
                                )
                            }
                        }

                        // v24 Today at a glance: real battery + storage,
                        // read from Android, no fake numbers.
                        TodayAtGlanceCard()
                        // ── App flow: the user's own apps drifting past,
                        // tap to open; edge fades melt icons into the
                        // canvas at both ends of the strip.
                        Column(
                            modifier = Modifier.fillMaxWidth().auraHomeEnter(3)
                                .padding(top = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "YOUR APPS",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 3.4.sp,
                                ),
                                color = LiquidGlass.InkFaint,
                            )
                            Spacer(Modifier.height(10.dp))
                            AppFlowStrip(
                                cs = cs,
                                onFallbackCommand = { onStartChat(it) },
                            )
                        }

                        Column(modifier = Modifier.auraHomeEnter(4)) {
                            // No quick chips, no Talk button (preview v2):
                            // the Orb is the only voice control on Home.
                            Spacer(Modifier.height(14.dp))
                            AiDisclaimer(smallText = true)
                            // Clearance so the last content scrolls clear
                            // of the floating dock overlay (dock height +
                            // navigation-bar inset, v13).
                            Spacer(Modifier.height(dockBottomClearance()))
                        }
                    }
                }
            }
        }
        // ── Frosted glass header (preview .topbar): near-opaque frosted
        // layer (LiquidGlass.headerBrush, 94%→90%) with a hairline bottom
        // edge; scrolled content survives behind it only as a faint colour
        // hint, never readable text. The background is painted BEFORE
        // statusBarsPadding(), so the frosted layer extends behind the
        // status bar as one calm surface while the wordmark row itself
        // starts strictly below the clock/battery inset — no overlap, no
        // ghost text (v15 video). No per-frame cost, no blur pass.
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .background(LiquidGlass.headerBrush)
                .drawBehind {
                    drawLine(
                        color = Color(0x17FFFFFF),
                        start = Offset(0f, size.height - 0.5f),
                        end = Offset(size.width, size.height - 0.5f),
                        strokeWidth = 1f,
                    )
                }
                .statusBarsPadding()
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal),
                )
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().auraHomeEnter(0),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HomeBrandPill(cs = cs, activeRun = runActive, onClick = { showProfileSheet = true })
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AuraBrowserButton(
                        cs = cs,
                        onClick = onBrowserPillTap,
                        onLongClick = { showBrowserSheet = true },
                    )
                    CircleIconButton(
                        icon = Icons.Outlined.Add,
                        contentDescription = "Chat with Iris",
                        cs = cs,
                        onClick = { showChatSheet = true },
                    )
                    // Dynamic status icon (v25): the header icon changes
                    // with what Iris is doing — mic while listening,
                    // search while thinking, computer while acting,
                    // speaker while speaking, chart when idle.
                    AnimatedContent(
                        targetState = voiceStatus,
                        label = "irisStatusIcon",
                    ) { status ->
                        CircleIconButton(
                            icon = when (status) {
                                AuraStatus.Listening -> Icons.Outlined.Mic
                                AuraStatus.Thinking -> Icons.Outlined.Search
                                AuraStatus.Acting, AuraStatus.Verifying ->
                                    Icons.Outlined.Computer
                                AuraStatus.Speaking -> Icons.Outlined.VolumeUp
                                AuraStatus.Idle -> Icons.Outlined.ShowChart
                            },
                            contentDescription = "Activity logs and traces",
                            cs = cs,
                            onClick = onOpenActivity,
                        )
                    }
                }
            }
        }
        if (showProfileSheet) {
            IrisProfileSheet(
                cs = cs,
                ownerName = name,
                statusText = orbStatusText,
                onChat = { showProfileSheet = false; showChatSheet = true },
                onSettings = { showProfileSheet = false; onOpenSettings() },
                onActivity = { showProfileSheet = false; onOpenActivity() },
                onDismiss = { showProfileSheet = false },
            )
        }
        if (showChatSheet) {
            IrisChatSheet(
                cs = cs,
                onSend = { text ->
                    showChatSheet = false
                    onStartChat(text)
                },
                onDismiss = { showChatSheet = false },
            )
        }
        if (showBrowserSheet) {
            IrisBrowserSheet(
                cs = cs,
                quickLaunch = browserQuickLaunch,
                onQuickLaunchChange = { BrowserQuickLaunchStore.setEnabled(context, it) },
                onLaunch = {
                    showBrowserSheet = false
                    onOpenBrowser()
                },
                onDismiss = { showBrowserSheet = false },
            )
        }
    }
}

/**
 * Iris Browser bottom sheet: what the browser is, the Quick Launch
 * toggle, and the Launch button that opens the real WebView browser
 * (MainActivity.openAuraBrowser via [onLaunch]). Quick Launch ON skips
 * this sheet on future Browser-pill taps — that skip is its entire
 * effect, and the copy says so. Nothing is kept warm in the background.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IrisBrowserSheet(
    cs: CapsuleScheme,
    quickLaunch: Boolean,
    onQuickLaunchChange: (Boolean) -> Unit,
    onLaunch: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LiquidGlass.Sheet,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .navigationBarsPadding()
                .padding(bottom = 22.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AuraWhiteLogo(size = 26.dp)
                Text(
                    text = "Iris Browser",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                    ),
                    color = cs.ink,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Iris's built-in browser. Pages open inside Iris, " +
                    "and Iris can read and act on them when you ask.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                color = cs.sub,
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Quick Launch",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        ),
                        color = cs.ink,
                    )
                    Text(
                        text = "Skip this sheet and open the browser straight " +
                            "from the Browser button. Long-press the Browser " +
                            "button to change this later.",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                        color = cs.sub,
                    )
                }
                AuraSwitch(
                    checked = quickLaunch,
                    onCheckedChange = onQuickLaunchChange,
                    showStateLabel = true,
                )
            }
            Spacer(Modifier.height(20.dp))
            GlassActionButton(
                text = "Launch Browser",
                onClick = onLaunch,
                primary = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Branded entry point for the visible Iris WebView browser. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AuraBrowserButton(
    cs: CapsuleScheme,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    // combinedClickable, not Surface(onClick): long-press must always
    // reach the Iris Browser sheet, even with Quick Launch on, or the
    // toggle could never be turned back off.
    Box(
        modifier = Modifier.height(43.dp).auraPressScale(interaction, pressedScale = 0.95f)
            .liquidGlass(Capsule.ShapePill, strong = true)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AuraWhiteLogo(size = 20.dp)
            Text(
                text = "Browser",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = cs.ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    cs: CapsuleScheme,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = androidx.compose.ui.graphics.Color.Transparent,
        interactionSource = interaction,
        modifier = Modifier.size(43.dp).auraPressScale(interaction, pressedScale = 0.92f)
            .liquidGlass(CircleShape, strong = true),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = cs.ink, modifier = Modifier.size(19.dp))
        }
    }
}

/**
 * The hero: greeting eyebrow, oversized display prompt, and the charcoal talk
 * pill — all inside one soft peach-gradient card (the app's warmest object).
 */
@Composable
private fun HeroCard(
    cs: CapsuleScheme,
    greeting: String,
    runActive: Boolean,
    fit: Float,
) {
    // v18: user-chosen assistant name, live from the one identity store.
    val assistantName by com.aura.aura_ui.personal.AssistantIdentity.name
        .collectAsStateWithLifecycle()
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            // Deep navy glass (v18): the old deep-teal pool read as a
            // green card in the v17 screenshot. Navy base, a whisper of
            // violet top-right and blue bottom-left — no green anywhere —
            // so the white headline stays the brightest thing on Home.
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF131C36), Color(0xFF0B1122)),
                ),
            )
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF2A2160), Color.Transparent),
                        center = Offset(size.width * 0.92f, -size.height * 0.15f),
                        radius = size.width * 0.85f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF14304F), Color.Transparent),
                        center = Offset(-size.width * 0.08f, size.height * 1.12f),
                        radius = size.width * 0.9f,
                    ),
                )
            }
            .liquidGlass(androidx.compose.foundation.shape.RoundedCornerShape(20.dp)),
    ) {
        // Compact professional greeting (v13): preview-sized, never oversized.
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    greeting.uppercase(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.2.sp,
                    ),
                    color = cs.sub,
                )
                if (runActive) BloodDot(size = 6.dp)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tell me what's next.",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    lineHeight = 23.sp,
                ),
                // Pure white, bold: the one headline on Home.
                color = Color.White,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                // v18: the user-chosen assistant name, same everywhere.
                "$assistantName sees your screen and gets it done.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                color = Color(0xFFB9C0D4),
            )
        }
    }
}

@Composable
private fun HealthBanner(cs: CapsuleScheme, issue: String, onFix: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onFix,
        shape = Capsule.ShapePill,
        color = androidx.compose.ui.graphics.Color.Transparent,
        interactionSource = interaction,
        // Red/pink tint: a broken core permission is the one thing on
        // Home that must read as "look here now" at a glance.
        modifier = Modifier.fillMaxWidth().auraPressScale(interaction, pressedScale = 0.985f)
            .clip(Capsule.ShapePill)
            .background(LiquidGlass.DangerSoft)
            .border(1.dp, LiquidGlass.DangerStroke, Capsule.ShapePill),
    ) {
        Row(
            modifier = Modifier.padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            BloodDot(size = 9.dp)
            Text(
                issue,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = cs.ink,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier.height(38.dp).liquidGlass(Capsule.ShapePill, strong = true)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Fix",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                    color = cs.ink,
                )
            }
        }
    }
}

/**
 * How much to grow or shrink the home body so it fills [bodyHeightDp] instead of leaving a gap
 * below the disclaimer on tall phones.
 * - Contract: 1.0 at the [HOME_DESIGN_HEIGHT_DP] the layout was drawn for; clamped to 0.8..1.3.
 * - Why the width cap: a large scale on a narrow phone would crowd the
 *   Orb and app-flow tiles into the screen edges.
 */
internal fun homeScale(bodyHeightDp: Float, widthDp: Float): Float =
    minOf(bodyHeightDp / HOME_DESIGN_HEIGHT_DP, widthDp / HOME_MIN_WIDTH_PER_SCALE_DP).coerceIn(0.8f, 1.3f)

/**
 * Natural height of the home body (hero, Orb, app flow, disclaimer)
 * at scale 1. Lowered from 690 in v22 when the three Try Saying cards
 * (~110dp) were removed, so tall phones distribute the freed space
 * instead of inflating the Orb past its preview size.
 */
private const val HOME_DESIGN_HEIGHT_DP = 580f
private const val HOME_MIN_WIDTH_PER_SCALE_DP = 250f

/**
 * Recent activity — the last few commands the user actually gave, newest
 * first, each with when it was said. A tap re-runs the command through the
 * exact same seeded-overlay path as the quick chips below (it runs as if
 * typed/spoken again, and moves back to the top of this list). Rendered only
 * when non-empty; the caller hides the whole section otherwise.
 */
@Composable
private fun RecentCommandsSection(
    cs: CapsuleScheme,
    commands: List<RecentCommand>,
    onCommand: (String?) -> Unit,
) {
    // One "now" for every row label, remembered per list so a recomposition
    // never re-formats times mid-scroll.
    val now = remember(commands) { System.currentTimeMillis() }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            "RECENT ACTIVITY",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 2.sp),
            color = cs.sub,
            modifier = Modifier.padding(start = 4.dp),
        )
        Spacer(Modifier.height(8.dp))
        Surface(
            shape = Capsule.ShapeCard,
            color = androidx.compose.ui.graphics.Color.Transparent,
            modifier = Modifier.fillMaxWidth().liquidGlass(Capsule.ShapeCard),
        ) {
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                commands.forEachIndexed { index, command ->
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp)
                                .height(1.dp)
                                .background(cs.line),
                        )
                    }
                    RecentCommandRow(
                        cs = cs,
                        command = command,
                        timeLabel = remember(command, now) {
                            RecentCommandTime.label(command.atEpochMs, now)
                        },
                        onClick = { onCommand(command.text) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentCommandRow(
    cs: CapsuleScheme,
    command: RecentCommand,
    timeLabel: String,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticFeedback()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptic(AuraHapticType.LIGHT)
            onClick()
        },
        color = androidx.compose.ui.graphics.Color.Transparent,
        interactionSource = interaction,
        modifier = Modifier.fillMaxWidth().auraPressScale(interaction, pressedScale = 0.985f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = command.text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = cs.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = timeLabel,
                style = MaterialTheme.typography.labelSmall,
                color = cs.sub,
                maxLines = 1,
            )
            Icon(
                imageVector = Icons.Default.Refresh,
                contentDescription = "Run again",
                tint = cs.sub,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

/** Time-of-day greeting for the hero eyebrow (local hour). */
private fun greetingForHour(): String =
    when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Good night"
    }

/**
 * Header brand pill: logo mark + "Iris" wordmark together inside one
 * frosted-glass pill, same 43dp height and glass language as the
 * Browser pill and Activity button beside it.
 */
@Composable
private fun HomeBrandPill(cs: CapsuleScheme, activeRun: Boolean, onClick: () -> Unit = {}) {
    Box(
        modifier = Modifier.height(43.dp)
            .liquidGlass(Capsule.ShapePill, strong = true)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                AuraLogoAvatar(size = 24.dp)
                if (activeRun) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 3.dp, y = (-3).dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(LiquidGlass.Bg),
                        contentAlignment = Alignment.Center,
                    ) {
                        BloodDot(size = 6.dp)
                    }
                }
            }
            AuraWordmark(color = cs.ink, fontSize = 22.sp)
        }
    }
}


@Composable
private fun TodayAtGlanceCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val info = remember(context) {
        val bm = context.getSystemService(Context.BATTERY_SERVICE)
            as? android.os.BatteryManager
        val battery = bm?.getIntProperty(
            android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY,
        )?.takeIf { it in 0..100 }
        val stat = runCatching {
            android.os.StatFs(android.os.Environment.getDataDirectory().path)
        }.getOrNull()
        val freeGb = stat?.let {
            it.availableBytes.toDouble() / (1024.0 * 1024 * 1024)
        }
        val date = java.text.SimpleDateFormat(
            "EEEE, d MMMM", java.util.Locale.ENGLISH,
        ).format(java.util.Date())
        Triple(date, battery, freeGb)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .liquidGlass(
                androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                "TODAY",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp, fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 2.4.sp,
                ),
                color = LiquidGlass.InkFaint,
            )
            Text(
                info.first,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = LiquidGlass.Ink,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                listOfNotNull(
                    info.second?.let { "Battery $it%" },
                    info.third?.let { "%.1f GB free".format(it) },
                ).joinToString(" · ").ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall,
                color = LiquidGlass.InkFaint,
            )
        }
    }
}

/** v25: IRIS brand-pill tap — her profile panel (Orb, owner, shortcuts). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IrisProfileSheet(
    cs: CapsuleScheme,
    ownerName: String?,
    statusText: String,
    onChat: () -> Unit,
    onSettings: () -> Unit,
    onActivity: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LiquidGlass.Sheet,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 22.dp)
                .navigationBarsPadding()
                .padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AuraLogoAvatar(size = 64.dp)
            AuraWordmark(color = cs.ink, fontSize = 26.sp)
            Text(
                text = ownerName?.let { "Your assistant, $it" } ?: "Your phone, hands-free.",
                style = MaterialTheme.typography.bodyMedium,
                color = cs.ink.copy(alpha = 0.7f),
            )
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = cs.ink.copy(alpha = 0.55f),
            )
            Button(onClick = onChat, modifier = Modifier.fillMaxWidth()) {
                Text("Chat with Iris")
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(onClick = onSettings, modifier = Modifier.weight(1f)) {
                    Text("Settings")
                }
                TextButton(onClick = onActivity, modifier = Modifier.weight(1f)) {
                    Text("Activity")
                }
            }
        }
    }
}

/** v25: + button — type a message to Iris inside the app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IrisChatSheet(
    cs: CapsuleScheme,
    onSend: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var text by rememberSaveable { mutableStateOf("") }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = LiquidGlass.Sheet,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 22.dp)
                .navigationBarsPadding()
                .padding(bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Chat with Iris",
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                ),
                color = cs.ink,
            )
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Type a message for Iris…") },
                minLines = 2,
            )
            Button(
                onClick = { if (text.isNotBlank()) onSend(text.trim()) },
                enabled = text.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Outlined.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text("Send to Iris")
            }
        }
    }
}
