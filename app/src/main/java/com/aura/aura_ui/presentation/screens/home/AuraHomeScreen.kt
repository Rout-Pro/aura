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
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.ambientGlow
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
            .byId("accessibility")?.isGranted(context) ?: false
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
    val voiceStatus by VoiceStatusRegistry.status.collectAsState()
    val audioLevelState = VoiceStatusRegistry.audioLevel.collectAsState()
    val sessionControls by VoiceSessionControls.state.collectAsState()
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
    val recentCommands by RecentCommandsStore.commands.collectAsState()

    Box(
        modifier = modifier
            .fillMaxSize()
            .ambientGlow(),
    ) {
        // 20.dp = Mono.ScreenH, the same horizontal rhythm every other
        // screen sits on (Home was 18, a hair tighter than the rest).
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(14.dp))

            // ── Top row: brand (left) · Activity entry (right).
            Row(
                modifier = Modifier.fillMaxWidth().auraHomeEnter(0),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HomeLogoBadge(activeRun = runActive)
                    AuraWordmark(color = cs.ink, fontSize = 25.sp)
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

            // The body fills the screen on every phone: three groups pinned top / middle / bottom,
            // with the marquee and hero scaled to the height available. It still scrolls when the
            // content is taller than the screen (small phones, large font scale).
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val fit = homeScale(bodyHeightDp = maxHeight.value, widthDp = maxWidth.value)
                val viewport = maxHeight
                Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(min = viewport),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Spacer(Modifier.height(16.dp))
                            // ── THE HERO — one grainy-peach card carrying the voice moment.
                            Box(modifier = Modifier.auraHomeEnter(1)) {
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
                                    size = (196.dp * fit).coerceIn(168.dp, 220.dp),
                                )
                                Text(
                                    orbStatusText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = cs.sub,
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
                            QuickCommandChips(cs = cs, onCommand = onStartChat)
                            Spacer(Modifier.height(12.dp))
                            TalkPill(cs = cs, fit = fit, onClick = { onStartChat(null) })
                            Spacer(Modifier.height(14.dp))
                            AiDisclaimer(smallText = true)
                            // Clearance for the floating dock.
                            Spacer(Modifier.height(28.dp))
                        }
                    }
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
        shape = Capsule.ShapeHero,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier.fillMaxWidth()
            .clip(Capsule.ShapeHero)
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
            .liquidGlass(Capsule.ShapeHero),
    ) {
        Box {
            HeroDoodles(cs)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 28.dp * fit),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        greeting.uppercase(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 3.4.sp,
                        ),
                        color = cs.sub,
                    )
                    if (runActive) BloodDot(size = 6.dp)
                }
                Spacer(Modifier.height(14.dp * fit))
                Text(
                    text = "Tell me\nwhat's next.",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Medium,
                        fontSize = 34.sp,
                        lineHeight = 39.sp,
                        letterSpacing = 0.1.sp,
                    ),
                    color = cs.ink,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "AURA sees your screen and gets it done.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.sub,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Quiet, touchless accents that make the hero feel made rather than filled. */
@Composable
private fun HeroDoodles(cs: CapsuleScheme) {
    Box(modifier = Modifier.fillMaxSize()) {
        Icon(
            imageVector = Icons.Default.AutoAwesome,
            contentDescription = null,
            tint = cs.accent.copy(alpha = 0.38f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-22).dp, y = 38.dp)
                .rotate(9f)
                .alpha(0.72f)
                .size(20.dp),
        )
        Icon(
            imageVector = Icons.Default.GraphicEq,
            contentDescription = null,
            tint = cs.sub.copy(alpha = 0.42f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 24.dp, y = (-25).dp)
                .rotate(-8f)
                .alpha(0.72f)
                .size(22.dp),
        )
    }
}

/** The charcoal talk pill — the dark object inside the light hero. */
@Composable
private fun TalkPill(cs: CapsuleScheme, fit: Float, onClick: () -> Unit) {
    val haptic = rememberHapticFeedback()
    val interaction = remember { MutableInteractionSource() }
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Surface(
            onClick = {
                haptic(AuraHapticType.LIGHT)
                onClick()
            },
            shape = Capsule.ShapePill,
            color = androidx.compose.ui.graphics.Color.Transparent,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().auraPressScale(interaction, pressedScale = 0.985f)
                .liquidGlass(Capsule.ShapePill, strong = true),
        ) {
            // Text pill only — no mic button; the orb above is the
            // voice entry. Tapping still opens the same chat overlay.
            Box(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 15.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Talk to AURA",
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = cs.ink,
                )
            }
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

/**
 * One-tap example commands. A tap opens the chat overlay seeded with the
 * command, which runs exactly as if typed (see AuraOverlayService seed
 * handling) — no separate fake flow. Horizontally scrollable so the row
 * never squeezes on narrow phones.
 */
@Composable
private fun QuickCommandChips(cs: CapsuleScheme, onCommand: (String?) -> Unit) {
    val haptic = rememberHapticFeedback()
    val commands = listOf(
        "Open WhatsApp",
        "Take a screenshot",
        "Open Settings",
        "Turn on the torch",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        commands.forEach { command ->
            val interaction = remember { MutableInteractionSource() }
            Surface(
                onClick = {
                    haptic(AuraHapticType.LIGHT)
                    onCommand(command)
                },
                shape = Capsule.ShapePill,
                color = androidx.compose.ui.graphics.Color.Transparent,
                interactionSource = interaction,
                modifier = Modifier.auraPressScale(interaction, pressedScale = 0.95f)
                    .liquidGlass(Capsule.ShapePill, strong = true),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Bolt,
                        contentDescription = null,
                        tint = cs.sub,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = command,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = cs.ink,
                        maxLines = 1,
                    )
                }
            }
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
