package com.aura.aura_ui.presentation.screens.home

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BubbleChart
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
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
import com.aura.aura_ui.data.preferences.RecentCommand
import com.aura.aura_ui.data.preferences.RecentCommandTime
import com.aura.aura_ui.data.preferences.RecentCommandsStore
import com.aura.aura_ui.presentation.components.AiDisclaimer
import com.aura.aura_ui.presentation.components.AuraLogoAvatar
import com.aura.aura_ui.presentation.components.AuraOrb
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceSessionControls
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.presentation.components.AuraWordmark
import com.aura.aura_ui.presentation.components.auraHomeEnter
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.presentation.components.AuraWhiteLogo
import com.aura.aura_ui.presentation.components.BloodDot
import com.aura.aura_ui.presentation.components.dockBottomClearance
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.ui.theme.Capsule
import com.aura.aura_ui.ui.theme.CapsuleScheme
import java.util.Calendar

// ============================================================================
// HOME — Capsule design (2026-07-10). Greige canvas; ONE grainy-peach hero
// card carrying the greeting and display headline; below it the curved app
// marquee (AppPromptMarquee, 2026-08-16, which replaced the 2×2 capability-card
// sheet); the charcoal talk pill; health banner as a white card with the
// vermilion accent. The black capsule nav (AuraAppShell) floats below.
// The overlay opens only from here.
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
    remember(context) { RecentCommandsStore.hydrate(context) }
    val recentCommands by RecentCommandsStore.commands.collectAsStateWithLifecycle()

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
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val fit = homeScale(bodyHeightDp = maxHeight.value, widthDp = maxWidth.value)
                val viewport = (maxHeight - 84.dp).coerceAtLeast(0.dp)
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
                                HealthBanner(cs = cs, issue = health.firstIssue, onFix = onFixHealth)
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
                                    AuraOrb(
                                        state = orbState,
                                        level = audioLevelState,
                                        onTap = {
                                            haptic(AuraHapticType.LIGHT)
                                            if (sessionActive) {
                                                VoiceSessionControls.endSession()
                                            } else {
                                                onStartChat(null)
                                            }
                                        },
                                        size = (152.dp * fit).coerceIn(136.dp, 172.dp),
                                    )
                                    // Attention signal is a small badge, never
                                    // a colour change: the orb keeps its
                                    // Siri-like colours in every state (v13).
                                    if (orbState == AuraOrbState.ERROR) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = (-18).dp, y = 18.dp)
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
                                    "Tap the Orb to pause or resume",
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = LiquidGlass.InkFaint,
                                    textAlign = TextAlign.Center,
                                )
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

                        // ── The curved app marquee: the user's own apps arcing across the
                        // screen, one example prompt at a time.
                        Column(
                            // Tighter once real history is on screen, so the
                            // talk pill stays in reach without scrolling.
                            modifier = Modifier.fillMaxWidth().auraHomeEnter(3)
                                .padding(vertical = if (recentCommands.isEmpty()) 12.dp else 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                "TRY SAYING",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 3.4.sp,
                                ),
                                color = LiquidGlass.InkFaint,
                            )
                            Spacer(Modifier.height(10.dp * fit))
                            Box(modifier = Modifier.fillMaxWidth()) {
                                AppPromptMarquee(cs = cs, scale = fit, onPromptTap = onStartChat)
                                Icon(
                                    imageVector = Icons.Default.BubbleChart,
                                    contentDescription = null,
                                    tint = cs.sub.copy(alpha = 0.24f),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .offset(x = 6.dp, y = 30.dp * fit)
                                        .rotate(-10f)
                                        .size(18.dp),
                                )
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = cs.accent.copy(alpha = 0.32f),
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .offset(x = (-10).dp, y = (-16).dp)
                                        .rotate(10f)
                                        .size(17.dp),
                                )
                            }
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
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().auraHomeEnter(0),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeLogoBadge(activeRun = runActive)
                    AuraWordmark(color = cs.ink, fontSize = 24.sp)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AuraBrowserButton(cs = cs, onClick = onOpenBrowser)
                    CircleIconButton(
                        icon = Icons.Outlined.Timeline,
                        contentDescription = "Activity logs and traces",
                        cs = cs,
                        onClick = onOpenActivity,
                    )
                }
            }
        }
    }
}

/** Branded entry point for the visible AURA WebView browser. */
@Composable
private fun AuraBrowserButton(cs: CapsuleScheme, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = Capsule.ShapePill,
        color = androidx.compose.ui.graphics.Color.Transparent,
        interactionSource = interaction,
        modifier = Modifier.height(43.dp).auraPressScale(interaction, pressedScale = 0.95f)
            .liquidGlass(Capsule.ShapePill, strong = true),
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
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
            // Dark green / blue atmosphere inside the frosted hero: deep
            // teal pooling top-right, deep blue bottom-left, both fading
            // into the glass so the serif headline stays the brightest thing.
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF0E3A34), Color.Transparent),
                        center = Offset(size.width * 0.92f, -size.height * 0.15f),
                        radius = size.width * 0.85f,
                    ),
                )
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF12294D), Color.Transparent),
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
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 19.sp,
                    lineHeight = 23.sp,
                ),
                color = cs.ink,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                "Iris sees your screen and gets it done.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.5.sp),
                color = cs.sub,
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
        modifier = Modifier.fillMaxWidth().auraPressScale(interaction, pressedScale = 0.985f)
            .liquidGlass(Capsule.ShapePill),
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
 * - Why the width cap: the marquee spaces its apps by screen width, so a large scale on a narrow
 *   phone would push neighbouring icons into each other.
 */
internal fun homeScale(bodyHeightDp: Float, widthDp: Float): Float =
    minOf(bodyHeightDp / HOME_DESIGN_HEIGHT_DP, widthDp / HOME_MIN_WIDTH_PER_SCALE_DP).coerceIn(0.8f, 1.3f)

/** Natural height of the home body (hero, marquee, talk pill, disclaimer) at scale 1. */
private const val HOME_DESIGN_HEIGHT_DP = 620f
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
 * Header logo badge (preview `.logo-badge`): the coloured mark inside a
 * frosted-glass circle, same 43dp footprint and glass language as the
 * Browser pill and Activity button beside it — not a solid white bubble,
 * which was the one non-glass object in the header.
 */
@Composable
private fun HomeLogoBadge(activeRun: Boolean) {
    Box(
        modifier = Modifier.size(43.dp).liquidGlass(CircleShape, strong = true),
        contentAlignment = Alignment.Center,
    ) {
        AuraLogoAvatar(size = 24.dp)
        if (activeRun) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF050507)),
                contentAlignment = Alignment.Center,
            ) {
                BloodDot(size = 6.dp)
            }
        }
    }
}
