package com.aura.aura_ui.irisos

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Environment
import android.os.StatFs
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import android.widget.Toast
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.agent.features.AuraFeatureCatalog
import com.aura.aura_ui.data.preferences.EdgeLightPrefs
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.ecosystem.EcosystemStore
import com.aura.aura_ui.hud.CalendarAwareness
import com.aura.aura_ui.hud.DailyBriefing
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.auraPressScale
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.random.Random

// ============================================================================
// Studio components (v40, Iris OS screen removed v42) — honestly-addable UI ideas
// reference, rebuilt original inside the existing Iris: Now Bar, Spotlight,
// Emotion XY Pad, Now Brief, Focus Timer + generated soundscape, Glass
// Studio, real telemetry tiles, Quick Actions bento and workflow launcher.
// No fake numbers: every value below is read from Android or a real store.
// ============================================================================

private val IceAccent = Color(0xFF7FD4E8)
private val EmeraldAccent = Color(0xFF34D399)

@Composable
private fun IrisOsCard(
    title: String,
    subtitle: String? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            // v41 Apex look (Gyan approved the Apex preview): OLED-deep
            // heavy frosted glass — near-opaque dark emerald-tinted
            // base, emerald rim, soft emerald glow. Nothing behind a
            // card is readable; no fake SAMPLE numbers anywhere.
            .shadow(
                elevation = 14.dp,
                shape = LiquidGlass.ShapeCard,
                clip = false,
                ambientColor = EmeraldAccent.copy(alpha = 0.16f),
                spotColor = EmeraldAccent.copy(alpha = 0.16f),
            )
            .clip(LiquidGlass.ShapeCard)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF10201B).copy(alpha = 0.94f),
                        Color(0xFF070F0D).copy(alpha = 0.96f),
                    ),
                ),
            )
            .border(1.dp, EmeraldAccent.copy(alpha = 0.30f), LiquidGlass.ShapeCard)
            .padding(18.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = LiquidGlass.Ink,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = LiquidGlass.InkDim,
            )
        }
        Spacer(Modifier.height(12.dp))
        content()
    }
}

@Composable
private fun ChipRow(
    options: List<Pair<String, Boolean>>,
    onPick: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { index, (label, selected) ->
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (selected) EmeraldAccent else Color.White.copy(alpha = 0.06f),
                    )
                    .border(
                        1.dp,
                        if (selected) EmeraldAccent
                        else Color.White.copy(alpha = 0.16f),
                        CircleShape,
                    )
                    .clickable { onPick(index) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = if (selected) Color(0xFF04241A) else LiquidGlass.InkDim,
                )
            }
        }
    }
}

private fun personaLabel(style: PersonaStyle): String = when (style) {
    PersonaStyle.PROFESSIONAL -> "Professional"
    PersonaStyle.GF -> "Ruby"
    PersonaStyle.BUTLER -> "Butler"
    PersonaStyle.STANDARD -> "Standard"
    PersonaStyle.DARK -> "Dark"
    PersonaStyle.DOST -> "Dost"
}

/**
 * Now Bar — the expandable status pill from the reference, on Home under
 * the header. Collapsed: live voice state + persona + Spotlight button.
 * Expanded: persona quick-switch (Professional / Ruby / Butler, written to
 * the real VoicePreferences) and quick toggles bound to real state
 * (hands-free continuous mode, Edge Light).
 */
@Composable
fun IrisNowBar(
    onOpenSpotlight: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    var persona by remember { mutableStateOf(VoicePreferences.personaStyle(context)) }
    var continuous by remember { mutableStateOf(VoicePreferences.continuousMode(context)) }
    remember(context) { EdgeLightPrefs.hydrate(context) }
    val edgeSettings by EdgeLightPrefs.settings.collectAsStateWithLifecycle()
    val voiceStatus by VoiceStatusRegistry.status.collectAsStateWithLifecycle()
    val statusText = when (voiceStatus) {
        AuraStatus.Idle -> "Ready"
        AuraStatus.Listening -> "Listening"
        AuraStatus.Thinking -> "Thinking"
        AuraStatus.Speaking -> "Speaking"
        AuraStatus.Acting -> "Working"
        AuraStatus.Verifying -> "Verifying"
    }
    val statusColor = when (voiceStatus) {
        AuraStatus.Idle -> EmeraldAccent
        AuraStatus.Listening -> Color(0xFF34FFAA)
        AuraStatus.Thinking -> Color(0xFFF59E0B)
        AuraStatus.Speaking -> Color(0xFF2DD4BF)
        AuraStatus.Acting, AuraStatus.Verifying -> IceAccent
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(26.dp))
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0xFF141B26).copy(alpha = 0.94f),
                        Color(0xFF0B1018).copy(alpha = 0.94f),
                    ),
                ),
            )
            .border(1.dp, EmeraldAccent.copy(alpha = 0.35f), RoundedCornerShape(26.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(statusColor),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Iris · $statusText",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                    maxLines = 1,
                )
                Text(
                    personaLabel(persona) + " mode",
                    style = MaterialTheme.typography.bodySmall,
                    color = LiquidGlass.InkDim,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { onOpenSpotlight() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Search,
                    contentDescription = "Spotlight search",
                    tint = LiquidGlass.Ink,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable { expanded = !expanded },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse Now Bar" else "Expand Now Bar",
                    tint = LiquidGlass.Ink,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
        AnimatedVisibility(visible = expanded) {
            Column {
                Spacer(Modifier.height(14.dp))
                Text(
                    "PERSONA",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 2.sp,
                    ),
                    color = LiquidGlass.InkFaint,
                )
                Spacer(Modifier.height(8.dp))
                val personas = listOf(
                    PersonaStyle.PROFESSIONAL,
                    PersonaStyle.GF,
                    PersonaStyle.BUTLER,
                )
                ChipRow(
                    options = personas.map { personaLabel(it) to (persona == it) },
                    onPick = { index ->
                        persona = personas[index]
                        VoicePreferences.setPersonaStyle(context, personas[index])
                    },
                )
                Spacer(Modifier.height(14.dp))
                NowBarToggle(
                    icon = Icons.Outlined.Mic,
                    label = "Hands-free listening",
                    sub = "Mic re-opens after every reply",
                    checked = continuous,
                    onChange = {
                        continuous = it
                        VoicePreferences.setContinuousMode(context, it)
                    },
                )
                NowBarToggle(
                    icon = Icons.Outlined.Bolt,
                    label = "Edge Light",
                    sub = "State glow around the screen edges",
                    checked = edgeSettings.enabled,
                    onChange = { EdgeLightPrefs.setEnabled(context, it) },
                )
            }
        }
    }
}

@Composable
private fun NowBarToggle(
    icon: ImageVector,
    label: String,
    sub: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = IceAccent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LiquidGlass.Ink,
            )
            Text(sub, style = MaterialTheme.typography.bodySmall, color = LiquidGlass.InkDim)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ── Spotlight ────────────────────────────────────────────────────────────────

data class SpotlightItem(
    val title: String,
    val subtitle: String,
    val keywords: String,
    val route: String? = null,
    val packageName: String? = null,
    val command: String? = null,
)

/** Ranked substring search over Spotlight items. Pure, unit-tested. */
internal fun spotlightSearch(
    items: List<SpotlightItem>,
    query: String,
    limit: Int = 30,
): List<SpotlightItem> {
    val q = query.trim().lowercase()
    if (q.isBlank()) return items.take(limit)
    val words = q.split(' ').filter { it.isNotBlank() }
    return items.mapNotNull { item ->
        val title = item.title.lowercase()
        val hay = "$title ${item.subtitle.lowercase()} ${item.keywords.lowercase()}"
        var score = 0
        for (word in words) {
            score += when {
                title == word -> 100
                title.startsWith(word) -> 70
                title.split(' ').any { it.startsWith(word) } -> 55
                word in hay -> 30
                else -> return@mapNotNull null
            }
        }
        item to score
    }.sortedByDescending { it.second }.take(limit).map { it.first }
}

/**
 * Spotlight command palette: one search over Iris features (the real
 * feature catalog), screens, voice commands and installed apps.
 * Tapping a result opens it — route, app launch, or a seeded command.
 */
@Composable
fun IrisSpotlightDialog(
    onDismiss: () -> Unit,
    onOpenRoute: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onOpenBrowser: () -> Unit,
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf<List<SpotlightItem>>(emptyList()) }
    LaunchedEffect(context) {
        apps = withContext(Dispatchers.IO) { loadLauncherApps(context) }
    }
    val items = remember(apps) {
        buildList {
            add(
                SpotlightItem(
                    "Iris Browser", "DuckDuckGo, tabs, bookmarks",
                    "browser duckduckgo google youtube web internet",
                    command = "__browser__",
                ),
            )
            add(
                SpotlightItem(
                    "Chat with Iris", "Chat Hub — type, photo, files",
                    "chat message baat photo", route = "chat_hub",
                ),
            )
            add(
                SpotlightItem(
                    "Studio Tools", "Emotion Pad, Focus, Glass Studio, Linux",
                    "studio tools emotion focus glass linux kali terminal spotlight",
                    route = "agent/studio_tools",
                ),
            )
            add(
                SpotlightItem(
                    "API Keys", "Model keys yahan daalo",
                    "api key model moddel gemini groq elevenlabs",
                    route = "settings/api_keys",
                ),
            )
            add(
                SpotlightItem(
                    "Check Permissions", "Mic, accessibility, overlay ON/OFF",
                    "permission access mic overlay", route = "settings/permissions",
                ),
            )
            add(
                SpotlightItem(
                    "Daily Briefing", "Aaj ka briefing suno",
                    "briefing subah digest aaj", command = "Aaj ka briefing sunao",
                ),
            )
            add(
                SpotlightItem(
                    "Command Center", "HUD, stocks, meeting notes, calendar",
                    "hud command center stock share meeting calendar",
                    route = "agent/hud_center",
                ),
            )
            add(
                SpotlightItem(
                    "Visual Hub", "Tasveer bana kar samjhao",
                    "visual hub tasveer image samjhao", route = "agent/visual_hub",
                ),
            )
            add(
                SpotlightItem(
                    "Explore", "Your World, notes, to-do",
                    "explore world news notes todo", route = "agent/explore",
                ),
            )
            add(
                SpotlightItem(
                    "Workflow Builder", "Apne workflows banao",
                    "workflow automation routine", route = "agent/workflow_builder",
                ),
            )
            add(
                SpotlightItem(
                    "Voice Settings", "Persona, Neural TTS, ElevenLabs",
                    "voice awaaz persona ruby professional tts",
                    route = "agent/voice",
                ),
            )
            add(
                SpotlightItem(
                    "Orb Reactions", "Apni photo/video reaction mein lagao",
                    "reaction orb photo video", route = "settings/orb_reactions",
                ),
            )
            AuraFeatureCatalog.all.forEach { feature ->
                add(
                    SpotlightItem(
                        feature.name,
                        feature.description.take(90),
                        feature.aliases.joinToString(" "),
                        command = feature.name + " kholo",
                    ),
                )
            }
            addAll(apps)
        }
    }
    val results = remember(items, query) { spotlightSearch(items, query) }

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xF2141B26))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(28.dp))
                .padding(18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Search,
                    contentDescription = null,
                    tint = IceAccent,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Spotlight",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Feature, command ya app khojo…") },
                singleLine = true,
            )
            Spacer(Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (results.isEmpty()) {
                    Text(
                        "Kuch nahi mila. Dusra naam try karo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LiquidGlass.InkDim,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
                results.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                onDismiss()
                                when {
                                    item.packageName != null -> launchApp(context, item.packageName)
                                    item.route != null -> onOpenRoute(item.route)
                                    item.command == "__browser__" -> onOpenBrowser()
                                    item.command != null -> onRunCommand(item.command)
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            when {
                                item.packageName != null -> Icons.Outlined.Apps
                                item.route != null -> Icons.Outlined.GridView
                                else -> Icons.Outlined.Bolt
                            },
                            contentDescription = null,
                            tint = IceAccent,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.title,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = LiquidGlass.Ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                item.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = LiquidGlass.InkDim,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun loadLauncherApps(context: Context): List<SpotlightItem> = runCatching {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    pm.queryIntentActivities(intent, 0)
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            SpotlightItem(
                title = label,
                subtitle = "App kholo",
                keywords = "app $pkg",
                packageName = pkg,
            )
        }
        .distinctBy { it.packageName }
        .sortedBy { it.title.lowercase() }
}.getOrDefault(emptyList())

private fun launchApp(context: Context, packageName: String) {
    runCatching {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}

// ── Now Brief ────────────────────────────────────────────────────────────────

private data class BriefCard(
    val icon: ImageVector,
    val title: String,
    val line: String,
    val action: String,
)

/**
 * Now Brief horizontal rail — real data only: date, battery, today's
 * calendar (permission-gated, honestly labelled), open tasks from the
 * real task store. Tap a card to hear/do the matching thing.
 */
@Composable
fun IrisNowBrief(
    onRunCommand: (String) -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    remember(context) { EcosystemStore.hydrate(context) }
    val tasks by EcosystemStore.tasks.collectAsStateWithLifecycle()
    val cards = remember(tasks) {
        val (batteryPct, charging) = DailyBriefing.battery(context)
        val events = if (CalendarAwareness.hasReadPermission(context)) {
            CalendarAwareness.todayEvents(context)
        } else {
            null
        }
        val openTasks = tasks.filter { !it.isCompleted }
        listOf(
            BriefCard(
                Icons.Outlined.CalendarMonth,
                "Today",
                DailyBriefing.dateLine(),
                "briefing",
            ),
            BriefCard(
                Icons.Outlined.BatteryChargingFull,
                "Battery",
                if (batteryPct >= 0) {
                    "$batteryPct%" + if (charging) " · charging" else ""
                } else {
                    "Battery status unavailable"
                },
                "briefing",
            ),
            BriefCard(
                Icons.Outlined.Schedule,
                "Calendar",
                when {
                    events == null -> "Permission OFF — events nahi dikh sakte"
                    events.isEmpty() -> "Aaj koi event nahi"
                    else -> events.first().cardLine() +
                        if (events.size > 1) " · +${events.size - 1} more" else ""
                },
                "calendar",
            ),
            BriefCard(
                Icons.Outlined.TaskAlt,
                "Tasks",
                if (openTasks.isEmpty()) {
                    "Koi open task nahi"
                } else {
                    "${openTasks.size} open · ${openTasks.first().title}"
                },
                "tasks",
            ),
        )
    }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            "NOW BRIEF",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.4.sp,
            ),
            color = LiquidGlass.InkFaint,
        )
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(cards) { card ->
                Column(
                    modifier = Modifier
                        .width(190.dp)
                        .liquidGlass(RoundedCornerShape(24.dp))
                        .clickable {
                            when (card.action) {
                                "tasks" -> onOpenTasks()
                                "calendar" -> onRunCommand("Aaj calendar mein kya hai?")
                                else -> onRunCommand("Aaj ka briefing sunao")
                            }
                        }
                        .padding(14.dp),
                ) {
                    Icon(
                        card.icon,
                        contentDescription = null,
                        tint = IceAccent,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        card.title,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = LiquidGlass.Ink,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        card.line,
                        style = MaterialTheme.typography.bodySmall,
                        color = LiquidGlass.InkDim,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

// ── Quick Actions bento + workflow launcher ─────────────────────────────────

data class IrisOsAction(
    val icon: ImageVector,
    val label: String,
    val route: String? = null,
    val command: String? = null,
    val browser: Boolean = false,
)

@Composable
fun IrisQuickActions(
    onOpenRoute: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val actions = listOf(
        IrisOsAction(Icons.Outlined.ChatBubbleOutline, "Chat", route = "chat_hub"),
        IrisOsAction(Icons.Outlined.Language, "Browser", browser = true),
        IrisOsAction(Icons.Outlined.Image, "Visual Hub", route = "agent/visual_hub"),
        IrisOsAction(Icons.Outlined.Explore, "Explore", route = "agent/explore"),
        IrisOsAction(Icons.Outlined.Hub, "Command Center", route = "agent/hud_center"),
        IrisOsAction(Icons.Outlined.Key, "API Keys", route = "settings/api_keys"),
        IrisOsAction(Icons.Outlined.Timer, "Focus Timer", route = "agent/studio_tools"),
        IrisOsAction(Icons.Outlined.Palette, "Glass Studio", route = "agent/studio_tools"),
    )
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            "QUICK ACTIONS",
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.4.sp,
            ),
            color = LiquidGlass.InkFaint,
        )
        Spacer(Modifier.height(10.dp))
        actions.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { action ->
                    // v41 bento polish (Iris OS HTML): tactile press
                    // scale on every tile, same as dock/rows.
                    val tileInteraction = remember { MutableInteractionSource() }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .auraPressScale(tileInteraction, pressedScale = 0.96f)
                            .liquidGlass(RoundedCornerShape(22.dp))
                            .clickable(interactionSource = tileInteraction, indication = null) {
                                when {
                                    action.browser -> onOpenBrowser()
                                    action.route != null -> onOpenRoute(action.route)
                                    action.command != null -> onRunCommand(action.command)
                                }
                            }
                            .padding(vertical = 14.dp, horizontal = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            action.icon,
                            contentDescription = action.label,
                            tint = IceAccent,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            action.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = LiquidGlass.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

// ── Emotion XY Pad ───────────────────────────────────────────────────────────

@Composable
private fun EmotionPadCard() {
    val context = LocalContext.current
    remember(context) { EmotionPadPrefs.hydrate(context) }
    val pad by EmotionPadPrefs.state.collectAsStateWithLifecycle()
    IrisOsCard(
        title = "Emotion Pad",
        subtitle = "Tone dial — ${pad.label()}. Drag the puck; Iris speaks in this tone.",
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF16202E), Color(0xFF0A0F16)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)),
        ) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            fun applyOffset(offset: Offset) {
                val x = ((offset.x / widthPx) * 2f - 1f).coerceIn(-1f, 1f)
                val y = (1f - (offset.y / heightPx) * 2f).coerceIn(-1f, 1f)
                val next = EmotionPadState(x, y)
                EmotionPadPrefs.update(context, next)
                VoicePreferences.setPersonaIntensity(context, next.personaIntensity())
            }
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(widthPx, heightPx) {
                        detectTapGestures { applyOffset(it) }
                    }
                    .pointerInput(widthPx, heightPx) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            applyOffset(change.position)
                        }
                    },
            ) {
                val grid = Color.White.copy(alpha = 0.08f)
                drawLine(grid, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1f)
                drawLine(grid, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1f)
                val puck = Offset(
                    (pad.x + 1f) / 2f * size.width,
                    (1f - (pad.y + 1f) / 2f) * size.height,
                )
                drawCircle(EmeraldAccent.copy(alpha = 0.25f), radius = 30f, center = puck)
                drawCircle(EmeraldAccent, radius = 15f, center = puck)
                drawCircle(Color.White, radius = 6f, center = puck)
            }
            Text(
                "Energetic",
                style = MaterialTheme.typography.labelSmall,
                color = LiquidGlass.InkFaint,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
            )
            Text(
                "Calm",
                style = MaterialTheme.typography.labelSmall,
                color = LiquidGlass.InkFaint,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
            )
            Text(
                "Playful",
                style = MaterialTheme.typography.labelSmall,
                color = LiquidGlass.InkFaint,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp),
            )
            Text(
                "Executive",
                style = MaterialTheme.typography.labelSmall,
                color = LiquidGlass.InkFaint,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        ChipRow(
            options = listOf(
                "Calm Professional" to (pad.x > 0.33f && pad.y < -0.33f),
                "Balanced" to (pad.x in -0.33f..0.33f && pad.y in -0.33f..0.33f),
                "Playful Ruby" to (pad.x < -0.33f && pad.y > 0.33f),
            ),
            onPick = { index ->
                val next = when (index) {
                    0 -> EmotionPadState(0.7f, -0.7f)
                    2 -> EmotionPadState(-0.7f, 0.7f)
                    else -> EmotionPadState(0f, 0f)
                }
                EmotionPadPrefs.update(context, next)
                VoicePreferences.setPersonaIntensity(context, next.personaIntensity())
            },
        )
    }
}

// ── Focus Timer + generated soundscape ──────────────────────────────────────

private enum class Soundscape(val label: String) {
    OFF("Off"), RAIN("Rain"), BROWN("Brown noise"),
}

/** Generated noise soundscape (no audio files, no network). */
private class SoundscapePlayer {
    private var track: AudioTrack? = null
    private var thread: Thread? = null
    @Volatile private var running = false

    fun start(kind: Soundscape) {
        stop()
        if (kind == Soundscape.OFF) return
        val sampleRate = 22050
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        val audioTrack = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBuffer, sampleRate))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return
        track = audioTrack
        running = true
        audioTrack.play()
        thread = Thread {
            val random = Random(System.nanoTime())
            val buffer = ShortArray(2048)
            var brown = 0.0
            var rainLow = 0.0
            while (running) {
                for (i in buffer.indices) {
                    val white = random.nextDouble() * 2.0 - 1.0
                    val sample = when (kind) {
                        Soundscape.BROWN -> {
                            brown = (brown + 0.02 * white) / 1.02
                            brown * 3.5
                        }
                        Soundscape.RAIN -> {
                            // Filtered noise with slow swells reads as rain.
                            rainLow += 0.08 * (white - rainLow)
                            rainLow * 1.6
                        }
                        Soundscape.OFF -> 0.0
                    }
                    buffer[i] = (sample.coerceIn(-1.0, 1.0) * 9000).toInt().toShort()
                }
                runCatching { audioTrack.write(buffer, 0, buffer.size) }
            }
        }.apply { isDaemon = true; start() }
    }

    fun stop() {
        running = false
        thread?.interrupt()
        thread = null
        runCatching { track?.pause(); track?.flush(); track?.release() }
        track = null
    }
}

@Composable
private fun FocusTimerCard() {
    var minutes by remember { mutableIntStateOf(25) }
    var remainingSec by remember { mutableLongStateOf(25 * 60L) }
    var running by remember { mutableStateOf(false) }
    var soundscape by remember { mutableStateOf(Soundscape.OFF) }
    val player = remember { SoundscapePlayer() }
    DisposableEffect(Unit) { onDispose { player.stop() } }
    LaunchedEffect(running) {
        while (running && remainingSec > 0) {
            delay(1000)
            if (running) remainingSec -= 1
        }
        if (remainingSec <= 0L) {
            running = false
            player.stop()
            soundscape = Soundscape.OFF
        }
    }
    val mm = remainingSec / 60
    val ss = remainingSec % 60
    IrisOsCard(
        title = "Focus Timer",
        subtitle = "Deep-work timer with a generated soundscape. No files, no network.",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Timer,
                contentDescription = null,
                tint = IceAccent,
                modifier = Modifier.size(30.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                "%02d:%02d".format(mm, ss),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.Bold,
                ),
                color = LiquidGlass.Ink,
            )
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF17333F))
                    .border(1.dp, IceAccent.copy(alpha = 0.6f), CircleShape)
                    .clickable {
                        if (remainingSec <= 0L) remainingSec = minutes * 60L
                        running = !running
                        if (running) player.start(soundscape) else player.stop()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (running) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (running) "Pause focus timer" else "Start focus timer",
                    tint = Color(0xFFEAF6FA),
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable {
                        running = false
                        remainingSec = minutes * 60L
                        player.stop()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Stop,
                    contentDescription = "Reset focus timer",
                    tint = LiquidGlass.Ink,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        ChipRow(
            options = listOf(15, 25, 50, 90).map { "$it min" to (minutes == it) },
            onPick = { index ->
                minutes = listOf(15, 25, 50, 90)[index]
                if (!running) remainingSec = minutes * 60L
            },
        )
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.Waves,
                contentDescription = null,
                tint = IceAccent,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Soundscape",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = LiquidGlass.Ink,
            )
        }
        Spacer(Modifier.height(8.dp))
        ChipRow(
            options = Soundscape.entries.map { it.label to (soundscape == it) },
            onPick = { index ->
                soundscape = Soundscape.entries[index]
                if (running) player.start(soundscape)
            },
        )
        if (remainingSec <= 0L) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = EmeraldAccent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Focus session complete. Well done, Boss.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = LiquidGlass.Ink,
                )
            }
        }
    }
}

// ── Glass Studio ─────────────────────────────────────────────────────────────

@Composable
private fun GlassSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = LiquidGlass.Ink,
            modifier = Modifier.weight(1f),
        )
        Text(
            valueText,
            style = MaterialTheme.typography.bodySmall,
            color = LiquidGlass.InkDim,
        )
    }
    Slider(value = value, onValueChange = onChange, valueRange = range)
}

@Composable
private fun GlassStudioCard() {
    val context = LocalContext.current
    remember(context) { GlassStudioPrefs.hydrate(context) }
    val glass by GlassStudioPrefs.settings.collectAsStateWithLifecycle()
    IrisOsCard(
        title = "Glass Studio",
        subtitle = "Dock glass apne hisaab se. Frosted limit ke andar hi rahega — " +
            "peeche ka text kabhi nahi padhega.",
    ) {
        // Live preview of the dock material with the chosen values.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(glass.radiusDp.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(214, 232, 238).copy(alpha = glass.opacity),
                            Color(196, 222, 232).copy(alpha = (glass.opacity - 0.02f).coerceAtLeast(0.78f)),
                        ),
                    ),
                )
                .border(
                    1.dp,
                    Color.White.copy(alpha = 0.35f + glass.rim * 0.55f),
                    RoundedCornerShape(glass.radiusDp.dp),
                )
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = Color(0xFF2F454F),
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    "Home dock preview",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color(0xFF17333F),
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "Blur ${glass.blurDp.roundToInt()}dp",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF2F454F),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        GlassSlider(
            "Backdrop blur", "${glass.blurDp.roundToInt()}dp", glass.blurDp,
            GlassStudioSettings.BLUR_MIN_DP..GlassStudioSettings.BLUR_MAX_DP,
        ) { GlassStudioPrefs.update(context, glass.copy(blurDp = it)) }
        GlassSlider(
            "Rim light", "${(glass.rim * 100).roundToInt()}%", glass.rim, 0f..1f,
        ) { GlassStudioPrefs.update(context, glass.copy(rim = it)) }
        GlassSlider(
            "Glow", "${(glass.glow * 100).roundToInt()}%", glass.glow, 0f..1f,
        ) { GlassStudioPrefs.update(context, glass.copy(glow = it)) }
        GlassSlider(
            "Corner radius", "${glass.radiusDp.roundToInt()}dp", glass.radiusDp,
            GlassStudioSettings.RADIUS_MIN_DP..GlassStudioSettings.RADIUS_MAX_DP,
        ) { GlassStudioPrefs.update(context, glass.copy(radiusDp = it)) }
        GlassSlider(
            "Frost opacity", "${(glass.opacity * 100).roundToInt()}%", glass.opacity,
            GlassStudioSettings.OPACITY_MIN..GlassStudioSettings.OPACITY_MAX,
        ) { GlassStudioPrefs.update(context, glass.copy(opacity = it)) }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Opacity 80% se neeche nahi jayegi — dock transparent kabhi nahi hoga.",
                style = MaterialTheme.typography.bodySmall,
                color = LiquidGlass.InkDim,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .clickable { GlassStudioPrefs.reset(context) }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    "Reset",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = LiquidGlass.Ink,
                )
            }
        }
    }
}

// ── System telemetry (real values only) ─────────────────────────────────────

private data class Telemetry(
    val batteryPct: Int,
    val charging: Boolean,
    val storageFreeGb: Double?,
    val storageTotalGb: Double?,
    val ramFreeGb: Double?,
    val ramTotalGb: Double?,
)

private fun readTelemetry(context: Context): Telemetry {
    val (batteryPct, charging) = DailyBriefing.battery(context)
    val stat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
    val memInfo = ActivityManager.MemoryInfo()
    runCatching {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
            ?.getMemoryInfo(memInfo)
    }
    val gb = 1024.0 * 1024 * 1024
    return Telemetry(
        batteryPct = batteryPct,
        charging = charging,
        storageFreeGb = stat?.let { it.availableBytes / gb },
        storageTotalGb = stat?.let { it.totalBytes / gb },
        ramFreeGb = if (memInfo.totalMem > 0) memInfo.availMem / gb else null,
        ramTotalGb = if (memInfo.totalMem > 0) memInfo.totalMem / gb else null,
    )
}

@Composable
private fun TelemetryCard() {
    val context = LocalContext.current
    var telemetry by remember { mutableStateOf(readTelemetry(context)) }
    LaunchedEffect(context) {
        while (true) {
            delay(5000)
            telemetry = readTelemetry(context)
        }
    }
    IrisOsCard(
        title = "System",
        subtitle = "Asal values, phone se live. Koi fake number nahi.",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TelemetryTile(
                Icons.Outlined.BatteryChargingFull, "Battery",
                if (telemetry.batteryPct >= 0) {
                    "${telemetry.batteryPct}%" + if (telemetry.charging) " ⚡" else ""
                } else {
                    "—"
                },
                Modifier.weight(1f),
            )
            TelemetryTile(
                Icons.Outlined.PhoneAndroid, "Storage free",
                telemetry.storageFreeGb?.let {
                    "%.1f GB".format(it) +
                        (telemetry.storageTotalGb?.let { t -> " / %.0f".format(t) } ?: "")
                } ?: "—",
                Modifier.weight(1f),
            )
            TelemetryTile(
                Icons.Outlined.Memory, "RAM free",
                telemetry.ramFreeGb?.let {
                    "%.1f GB".format(it) +
                        (telemetry.ramTotalGb?.let { t -> " / %.0f".format(t) } ?: "")
                } ?: "—",
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun TelemetryTile(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .liquidGlass(RoundedCornerShape(20.dp))
            .padding(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = IceAccent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            value,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = LiquidGlass.Ink,
            maxLines = 1,
        )
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = LiquidGlass.InkDim,
            maxLines = 1,
        )
    }
}

// ── Workflow launcher ────────────────────────────────────────────────────────

@Composable
private fun WorkflowLauncherCard(
    onOpenRoute: (String) -> Unit,
    onRunCommand: (String) -> Unit,
) {
    val workflows = listOf(
        Triple(Icons.Outlined.Schedule, "Morning Briefing", "Aaj ka briefing sunao"),
        Triple(Icons.Outlined.Work, "Meeting Notes", "Meeting notes kholo"),
        Triple(Icons.Outlined.GraphicEq, "Voice Session", "Voice session shuru karo"),
        Triple(Icons.Outlined.Public, "World Monitor", "World monitor kholo"),
    )
    IrisOsCard(
        title = "Workflows",
        subtitle = "Ek tap mein kaam shuru. Consequential step se pehle Iris confirm karegi.",
    ) {
        workflows.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (icon, label, command) ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .liquidGlass(RoundedCornerShape(20.dp))
                            .clickable { onRunCommand(command) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = EmeraldAccent,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = LiquidGlass.Ink,
                            maxLines = 2,
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(20.dp))
                .clickable { onOpenRoute("agent/workflow_builder") }
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Tune,
                contentDescription = null,
                tint = IceAccent,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "Workflow Builder",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = LiquidGlass.Ink,
                )
                Text(
                    "Apne steps wala workflow banao",
                    style = MaterialTheme.typography.bodySmall,
                    color = LiquidGlass.InkDim,
                )
            }
        }
    }
}


// ── Apex plasma + Linux (v41) ────────────────────────────────────────────────

/**
 * Apex plasma orb card: emerald plasma core on OLED black with the
 * preview's state pills. The highlighted pill is Iris's REAL voice
 * state from VoiceStatusRegistry — Screen/Camera/Pause stay dim unless
 * that state is genuinely active; tapping a pill never fakes a state.
 */
@Composable
private fun ApexPlasmaCard() {
    val voiceStatus by VoiceStatusRegistry.status.collectAsStateWithLifecycle()
    val (stateLabel, stateColor) = when (voiceStatus) {
        AuraStatus.Idle -> "Idle" to EmeraldAccent
        AuraStatus.Listening -> "Listening" to Color(0xFF34FFAA)
        AuraStatus.Thinking -> "Thinking" to Color(0xFFF59E0B)
        AuraStatus.Speaking -> "Speaking" to Color(0xFF2DD4BF)
        AuraStatus.Acting -> "Working" to IceAccent
        AuraStatus.Verifying -> "Verifying" to IceAccent
    }
    IrisOsCard(
        title = "Iris Apex",
        subtitle = "Plasma state asal voice se badalta hai — abhi: $stateLabel",
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.size(190.dp)) {
                val c = center
                val r = size.minDimension / 2f
                // OLED core disc
                drawCircle(color = Color(0xFF030807), radius = r, center = c)
                // Plasma lobes: layered radial glows, state-tinted
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            stateColor.copy(alpha = 0.85f),
                            stateColor.copy(alpha = 0.35f),
                            Color.Transparent,
                        ),
                        center = Offset(c.x - r * 0.18f, c.y - r * 0.10f),
                        radius = r * 0.95f,
                    ),
                    radius = r,
                    center = c,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.90f),
                            stateColor.copy(alpha = 0.45f),
                            Color.Transparent,
                        ),
                        center = Offset(c.x - r * 0.22f, c.y - r * 0.16f),
                        radius = r * 0.52f,
                    ),
                    radius = r * 0.72f,
                    center = c,
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF0EA5A4).copy(alpha = 0.40f),
                            Color.Transparent,
                        ),
                        center = Offset(c.x + r * 0.42f, c.y + r * 0.38f),
                        radius = r * 0.70f,
                    ),
                    radius = r,
                    center = c,
                )
                // Emerald rim
                drawCircle(
                    color = EmeraldAccent.copy(alpha = 0.45f),
                    radius = r - 1f,
                    center = c,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        val pills = listOf("Idle", "Listening", "Thinking", "Speaking", "Screen", "Camera", "Pause")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            pills.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    row.forEach { label ->
                        val active = label == stateLabel
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (active) EmeraldAccent
                                    else Color.White.copy(alpha = 0.06f),
                                )
                                .border(
                                    1.dp,
                                    if (active) EmeraldAccent
                                    else Color.White.copy(alpha = 0.16f),
                                    CircleShape,
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = if (active) Color(0xFF04241A) else LiquidGlass.InkDim,
                            )
                        }
                    }
                }
            }
        }
    }
}

private data class LinuxStep(val title: String, val body: String, val command: String? = null)

/**
 * Linux section (v41, Gyan's order): terminal launcher + official Kali
 * NetHunter Rootless install guide. Iris does not run a fake terminal
 * and ships no attack tools — it opens Termux if installed (honest
 * message if not) and gives the official rootless steps with
 * copy-command buttons. Commands verified against
 * https://www.kali.org/docs/nethunter/nethunter-rootless/ (2026-12-17).
 */
@Composable
private fun LinuxCard() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val termuxInstalled = remember {
        context.packageManager.getLaunchIntentForPackage("com.termux") != null
    }
    val freeGb = remember {
        runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            stat.availableBytes / (1024.0 * 1024.0 * 1024.0)
        }.getOrNull()
    }
    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "Link nahi khula — browser check karo", Toast.LENGTH_SHORT).show()
        }
    }
    val steps = listOf(
        LinuxStep(
            "1. NetHunter Store lagao",
            "store.nethunter.com se NetHunter Store app install karo.",
        ),
        LinuxStep(
            "2. Store se teen app lagao",
            "NetHunter Store se Termux, NetHunter-KeX client aur Hacker's Keyboard install karo. Pehli baar Termux \"installing\" par atke to Enter dabao.",
        ),
        LinuxStep(
            "3. Termux mein storage permission",
            "Termux kholo aur ye command chalao, permission Allow karo.",
            "termux-setup-storage",
        ),
        LinuxStep(
            "4. wget lagao",
            "Installer download karne ke liye.",
            "pkg install wget",
        ),
        LinuxStep(
            "5. Official installer download karo",
            "Kali ke official docs wala installer script.",
            "wget -O install-nethunter-termux https://offs.ec/2MceZWr",
        ),
        LinuxStep(
            "6. Installer ko chalane layak banao",
            "",
            "chmod +x install-nethunter-termux",
        ),
        LinuxStep(
            "7. Install chalao",
            "Download bada hoga, time lagega. Beech mein Termux band mat karna.",
            "./install-nethunter-termux",
        ),
        LinuxStep(
            "8. Kali chalao",
            "Install ke baad Termux mein ye likho. Chhota naam: nh",
            "nethunter",
        ),
        LinuxStep(
            "9. Desktop (KeX) pehli baar",
            "Pehle password set karo, phir desktop chalao aur KeX client app se connect karo.",
            "nethunter kex passwd",
        ),
        LinuxStep(
            "10. Desktop start / stop",
            "Start ke liye pehli, band karne ke liye dusri command.",
            "nethunter kex &",
        ),
    )
    val linuxPrefs = remember {
        context.getSharedPreferences("linux_setup", android.content.Context.MODE_PRIVATE)
    }
    var doneSteps by remember {
        mutableStateOf(
            linuxPrefs.getStringSet("done", emptySet())!!.mapNotNull { it.toIntOrNull() }.toSet(),
        )
    }
    val nextStep = steps.indices.firstOrNull { it !in doneSteps }
    IrisOsCard(
        title = "Linux — Kali NetHunter Rootless",
        subtitle = "Root nahi chahiye, warranty wala jhanjhat nahi — stock phone par chalta hai.",
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.Terminal,
                contentDescription = null,
                tint = EmeraldAccent,
                modifier = Modifier.size(26.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (termuxInstalled) "Termux is phone par hai"
                    else "Termux is phone par nahi hai",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                )
                Text(
                    if (freeGb != null) {
                        "Free storage abhi: ${"%.1f".format(freeGb)} GB — Kali install ke liye kai GB free rakho, pura desktop aur bada hota hai."
                    } else {
                        "Kali install ke liye kai GB free storage rakho."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = LiquidGlass.InkDim,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(EmeraldAccent)
                    .clickable {
                        val launch = context.packageManager
                            .getLaunchIntentForPackage("com.termux")
                        if (launch != null) {
                            context.startActivity(launch)
                        } else {
                            Toast.makeText(
                                context,
                                "Termux nahi mila — pehle NetHunter Store se lagao",
                                Toast.LENGTH_LONG,
                            ).show()
                            openUrl("https://store.nethunter.com")
                        }
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Terminal kholo",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color(0xFF04241A),
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(1.dp, EmeraldAccent.copy(alpha = 0.45f), CircleShape)
                    .clickable {
                        openUrl("https://www.kali.org/docs/nethunter/nethunter-rootless/")
                    }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Official guide",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = LiquidGlass.Ink,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        tint = EmeraldAccent,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        // v42 auto-suggest: next command based on completed steps.
        val suggested = nextStep?.let { steps[it] }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(EmeraldAccent.copy(alpha = 0.12f))
                .border(1.dp, EmeraldAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Text(
                if (suggested != null) "Next step — ye karo" else "Setup complete",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = EmeraldAccent,
            )
            Text(
                suggested?.title ?: "Sab step ho gaye. Terminal kholo aur nethunter chalao.",
                style = MaterialTheme.typography.bodyMedium,
                color = LiquidGlass.Ink,
                modifier = Modifier.padding(top = 4.dp),
            )
            if (suggested?.command != null) {
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(EmeraldAccent)
                        .clickable {
                            clipboard.setText(AnnotatedString(suggested.command))
                            Toast.makeText(context, "Next command copy ho gaya", Toast.LENGTH_SHORT).show()
                        }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        "Copy: " + suggested.command,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color(0xFF04241A),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Common commands — tap to copy",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = LiquidGlass.Ink,
        )
        Spacer(Modifier.height(8.dp))
        listOf(
            "pkg update" to "Termux packages fresh karo",
            "termux-setup-storage" to "Storage permission do",
            "nethunter" to "Kali terminal chalao",
            "nethunter kex &" to "Kali desktop start karo",
            "nethunter kex stop" to "Kali desktop band karo",
            "sudo apt update" to "Kali ke andar update check karo",
        ).forEach { (cmd, explain) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .clickable {
                        clipboard.setText(AnnotatedString(cmd))
                        Toast.makeText(context, "Command copy ho gaya", Toast.LENGTH_SHORT).show()
                    }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        cmd,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            fontSize = 13.sp,
                        ),
                        color = Color(0xFF9FF5D2),
                    )
                    Text(
                        explain,
                        style = MaterialTheme.typography.bodySmall,
                        color = LiquidGlass.InkDim,
                    )
                }
                Icon(
                    Icons.Outlined.ContentCopy,
                    contentDescription = "Copy command",
                    tint = EmeraldAccent,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        steps.forEachIndexed { index, step ->
            Column(
                modifier = Modifier
                    .padding(vertical = 7.dp)
                    .then(
                        if (index == nextStep) {
                            Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, EmeraldAccent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(10.dp)
                        } else {
                            Modifier
                        },
                    ),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(
                                if (index in doneSteps) EmeraldAccent
                                else Color.White.copy(alpha = 0.08f),
                            )
                            .border(1.dp, EmeraldAccent.copy(alpha = 0.5f), CircleShape)
                            .clickable {
                                doneSteps = if (index in doneSteps) {
                                    doneSteps - index
                                } else {
                                    doneSteps + index
                                }
                                linuxPrefs.edit()
                                    .putStringSet("done", doneSteps.map { it.toString() }.toSet())
                                    .apply()
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (index in doneSteps) {
                            Text(
                                "✓",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                ),
                                color = Color(0xFF04241A),
                            )
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        step.title + if (index == nextStep) "  ← next" else "",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (index in doneSteps) LiquidGlass.InkDim else LiquidGlass.Ink,
                    )
                }
                if (step.body.isNotEmpty()) {
                    Text(
                        step.body,
                        style = MaterialTheme.typography.bodySmall,
                        color = LiquidGlass.InkDim,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (step.command != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF030807).copy(alpha = 0.92f))
                            .border(
                                1.dp,
                                EmeraldAccent.copy(alpha = 0.30f),
                                RoundedCornerShape(14.dp),
                            )
                            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            step.command,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                fontSize = 13.sp,
                            ),
                            color = Color(0xFF9FF5D2),
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(EmeraldAccent.copy(alpha = 0.16f))
                                .clickable {
                                    clipboard.setText(AnnotatedString(step.command))
                                    Toast.makeText(
                                        context,
                                        "Command copy ho gaya — Termux mein paste karo",
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy command",
                                    tint = EmeraldAccent,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    "Copy",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = EmeraldAccent,
                                )
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Desktop band karna ho to: nethunter kex stop · Update ke liye Kali ke andar: sudo apt update && sudo apt full-upgrade -y",
            style = MaterialTheme.typography.bodySmall,
            color = LiquidGlass.InkDim,
        )
    }
}

// ── Studio Tools (v42: Iris OS screen removed at Gyan's order; the
// useful cards live here under Settings/Agent, no Iris OS branding) ──

@Composable
fun StudioToolsScreen(
    onBack: () -> Unit,
    onOpenRoute: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onOpenBrowser: () -> Unit,
) {
    var spotlightOpen by remember { mutableStateOf(false) }
    AuraScreenScaffold(
        title = "Studio Tools",
        subtitle = "Emotion · Focus · Glass · Linux",
        onBack = onBack,
    ) {
        EmotionPadCard()
        Spacer(Modifier.height(16.dp))
        FocusTimerCard()
        Spacer(Modifier.height(16.dp))
        GlassStudioCard()
        Spacer(Modifier.height(16.dp))
        TelemetryCard()
        Spacer(Modifier.height(16.dp))
        WorkflowLauncherCard(onOpenRoute = onOpenRoute, onRunCommand = onRunCommand)
        Spacer(Modifier.height(16.dp))
        LinuxCard()
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(RoundedCornerShape(20.dp))
                .clickable { spotlightOpen = true }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = IceAccent,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    "Spotlight",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                )
                Text(
                    "Feature, command ya app — ek search mein sab",
                    style = MaterialTheme.typography.bodySmall,
                    color = LiquidGlass.InkDim,
                )
            }
        }
    }
    if (spotlightOpen) {
        IrisSpotlightDialog(
            onDismiss = { spotlightOpen = false },
            onOpenRoute = onOpenRoute,
            onRunCommand = onRunCommand,
            onOpenBrowser = onOpenBrowser,
        )
    }
}
