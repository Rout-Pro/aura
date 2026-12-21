package com.aura.aura_ui.hud

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.agent.memory.MemoryPrefs
import com.aura.aura_ui.audio.AuraTTSManager
import com.aura.aura_ui.data.preferences.ThemeManager
import com.aura.aura_ui.ecosystem.AgentNetwork
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoScreen
import com.aura.aura_ui.ecosystem.EcoSectionLabel
import com.aura.aura_ui.ecosystem.EcoStatusPill
import com.aura.aura_ui.ecosystem.EcoTextField
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.guardian.VoiceGuardianStore
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// HUD COMMAND CENTER (Iris v36) — one clean, professional page for the
// command-core capabilities: live HUD Core Orb, multi-agent status,
// capability list with REAL live / NOT CONFIGURED state (tap to run),
// daily briefing, stocks + watchlist, calendar, YouTube, Gmail status,
// meeting notes, tasks, long-term memory, voice guardian + wake word.
// Consistent glass, one type hierarchy, nothing oversized, no fake data.
// ============================================================================

@Composable
fun HudCommandCenterScreen(
    onBack: () -> Unit,
    onOpenAgentNetwork: () -> Unit = {},
    onOpenApiKeys: () -> Unit = {},
    onOpenVoiceGuardian: () -> Unit = {},
    onOpenMemory: () -> Unit = {},
    onOpenVoiceSettings: () -> Unit = {},
    onOpenCallControl: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val voiceStatus by VoiceStatusRegistry.status.collectAsStateWithLifecycle()
    val audioLevel = VoiceStatusRegistry.audioLevel.collectAsStateWithLifecycle()
    val orbState = when (voiceStatus) {
        AuraStatus.Listening -> AuraOrbState.LISTENING
        AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying ->
            AuraOrbState.PROCESSING
        AuraStatus.Speaking -> AuraOrbState.SPEAKING
        AuraStatus.Idle -> AuraOrbState.IDLE
    }

    // Real capability state, refreshed on entry.
    var refreshTick by remember { mutableStateOf(0) }
    var youtubeReady by remember { mutableStateOf(false) }
    var weatherReady by remember { mutableStateOf(false) }
    var calendarReady by remember { mutableStateOf(false) }
    var guardianOn by remember { mutableStateOf(false) }
    var guardianEnrolled by remember { mutableStateOf(false) }
    var wakeWordOn by remember { mutableStateOf(false) }
    var memoryOn by remember { mutableStateOf(false) }
    var meetingsToday by remember { mutableStateOf<Int?>(null) }
    var profileName by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(refreshTick) {
        withContext(Dispatchers.IO) {
            val keys = HudKeys(context)
            youtubeReady = keys.youtubeConfigured() && keys.youtubeChannel() != null
            weatherReady = keys.weatherConfigured() && keys.weatherCity().isNotBlank()
            calendarReady = CalendarAwareness.hasReadPermission(context)
            val guardian = VoiceGuardianStore.create(context)
            guardianOn = guardian.enabled
            guardianEnrolled = guardian.enrolled
            ThemeManager.initialize(context)
            wakeWordOn = ThemeManager.enableWakeWord.value
            memoryOn = MemoryPrefs(context).memoryEnabled
            profileName = DailyBriefing.profileName(context)
            meetingsToday = if (calendarReady) {
                CalendarAwareness.todayEvents(context).size
            } else {
                null
            }
        }
    }

    // Briefing state
    var briefing by remember { mutableStateOf<Briefing?>(null) }
    var briefingBusy by remember { mutableStateOf(false) }
    var speakStatus by remember { mutableStateOf<String?>(null) }
    val tts = remember { AuraTTSManager(context) }
    fun buildBriefing(speak: Boolean) {
        if (briefingBusy) return
        briefingBusy = true
        scope.launch {
            val built = DailyBriefing.build(context)
            briefing = built
            briefingBusy = false
            refreshTick++
            if (speak) {
                speakStatus = "Speaking…"
                val voiceId = context
                    .getSharedPreferences("aura_voice_settings", android.content.Context.MODE_PRIVATE)
                    .getString("selected_voice_id", null) ?: "en-US-AriaNeural"
                tts.speak(
                    built.spokenText.take(1400), voiceId,
                    bypassAutoSpeak = true,
                    onOutcome = { spoken, engine ->
                        speakStatus = if (spoken) {
                            "Spoken with $engine (neural voice)."
                        } else {
                            "Neural voice is NOT CONFIGURED — add an " +
                                "ElevenLabs key or download a Piper voice " +
                                "in Settings → Voice. The device voice is " +
                                "never used."
                        }
                    },
                )
            }
        }
    }

    // Stocks state
    var stockInput by remember { mutableStateOf("") }
    var stockLines by remember { mutableStateOf<List<String>>(emptyList()) }
    var stockBusy by remember { mutableStateOf(false) }
    var watchlist by remember { mutableStateOf(WatchlistStore.symbols(context)) }
    fun runStocks(symbols: List<String>, label: String) {
        if (stockBusy || symbols.isEmpty()) return
        stockBusy = true
        scope.launch {
            val quotes = StockQuotes.quotes(symbols)
            stockLines = if (quotes.isEmpty()) {
                listOf(
                    "Rate nahi mil paya — market data source ne jawab nahi " +
                        "diya. Purana rate taaza kehkar nahi dikhaya jayega.",
                )
            } else {
                quotes.map { it.cardLine() } +
                    listOf("Delayed market data · ${quotes.first().source}")
            }
            stockBusy = false
        }
    }

    EcoScreen(
        title = "HUD Command Center",
        subtitle = "Stocks, briefing, calendar, YouTube and meetings — one command core.",
        onBack = onBack,
    ) {
        // ── Header: greeting + live HUD Core Orb + meetings pill ────────
        item {
            Box(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xFF0A0F1E))
                    .border(1.dp, Color(0xFF26304D), RoundedCornerShape(22.dp))
                    .padding(horizontal = 18.dp, vertical = 16.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        DailyBriefing.greeting(name = profileName),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                        ),
                        color = Color.White,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        DailyBriefing.dateLine(),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9FB3D9),
                    )
                    Spacer(Modifier.height(8.dp))
                    HudCoreOrb(
                        state = orbState,
                        level = audioLevel,
                        onTap = { buildBriefing(speak = true) },
                        size = 168.dp,
                    )
                    Text(
                        when (orbState) {
                            AuraOrbState.LISTENING -> "Listening…"
                            AuraOrbState.PROCESSING -> "Working on it…"
                            AuraOrbState.SPEAKING -> "Speaking…"
                            else -> "Tap the core for your spoken briefing"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF9FB3D9),
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HudPill(
                            text = when (meetingsToday) {
                                null -> "Calendar permission off"
                                0 -> "No meetings today"
                                1 -> "1 meeting today"
                                else -> "$meetingsToday meetings today"
                            },
                            ready = meetingsToday != null,
                        )
                        val (pct, charging) = DailyBriefing.battery(context)
                        if (pct >= 0) {
                            HudPill(
                                text = "Battery $pct%" +
                                    if (charging) " · charging" else "",
                                ready = pct > 20,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // ── Capabilities: real state, tap to run ────────────────────────
        item { EcoSectionLabel("Capabilities — tap to run") }
        item {
            EcoCard {
                Column {
                    CapabilityRow(
                        Icons.Outlined.WbSunny, "Daily Briefing",
                        "Date, battery, calendar, weather, news, watchlist",
                        ready = true, readyLabel = "LIVE",
                    ) { buildBriefing(speak = true) }
                    CapabilityRow(
                        Icons.Outlined.ShowChart, "Stocks & Watchlist",
                        "Real quotes, no key needed · \"NVDA ka rate\"",
                        ready = true, readyLabel = "LIVE",
                    ) {
                        runStocks(
                            watchlist.ifEmpty { listOf("^NSEI", "^GSPC", "NVDA") },
                            "report",
                        )
                    }
                    CapabilityRow(
                        Icons.Outlined.CalendarMonth, "Calendar",
                        if (calendarReady) {
                            "Today's events + add by voice with confirmation"
                        } else {
                            "Permission off — grant it in the Calendar card"
                        },
                        ready = calendarReady,
                        readyLabel = if (calendarReady) "LIVE" else "NOT CONFIGURED",
                    ) { refreshTick++ }
                    CapabilityRow(
                        Icons.Outlined.PlayCircleOutline, "YouTube",
                        if (youtubeReady) {
                            "Open, search, play + real channel stats"
                        } else {
                            "Open/search live · stats need your Data API key"
                        },
                        ready = youtubeReady,
                        readyLabel = if (youtubeReady) "LIVE" else "KEY NEEDED",
                    ) { YouTubeHub.openApp(context) }
                    CapabilityRow(
                        Icons.Outlined.Email, "Gmail",
                        "Inbox summary needs Google OAuth sign-in",
                        ready = false, readyLabel = "NOT CONFIGURED",
                    ) { }
                    CapabilityRow(
                        Icons.Outlined.Mic, "Meeting Notes",
                        "Visible recording, live transcript, summary + actions",
                        ready = true, readyLabel = "LIVE",
                    ) { }
                    CapabilityRow(
                        Icons.Outlined.GraphicEq, "Voice Guardian",
                        when {
                            guardianOn -> "Owner-only ON — sirf tumhari awaaz"
                            guardianEnrolled -> "Enrolled — toggle ON karo"
                            else -> "Enrol your voice for owner-only commands"
                        },
                        ready = guardianOn,
                        readyLabel = if (guardianOn) "ON" else "OFF",
                    ) { onOpenVoiceGuardian() }
                    CapabilityRow(
                        Icons.Outlined.Memory, "Long-term Memory",
                        if (memoryOn) {
                            "Saving ON — saved facts below"
                        } else {
                            "Saving paused — existing facts still shown"
                        },
                        ready = memoryOn,
                        readyLabel = if (memoryOn) "ON" else "PAUSED",
                    ) { onOpenMemory() }
                    CapabilityRow(
                        Icons.Outlined.Call, "Call Handling",
                        "Incoming call announce + answer/cut by voice. " +
                            "AI answering calls for you is NOT built.",
                        ready = true, readyLabel = "PARTIAL",
                        last = true,
                    ) { onOpenCallControl() }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // ── Multi-agent HUD ─────────────────────────────────────────────
        item { EcoSectionLabel("Multi-agent status") }
        item { MultiAgentHudCard(onOpenAgentNetwork) ; Spacer(Modifier.height(12.dp)) }

        // ── Daily briefing ──────────────────────────────────────────────
        item { EcoSectionLabel("Daily briefing") }
        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            EcoTitle("Morning digest")
                            EcoBody(
                                "Built from real sources only. Weather " +
                                    if (weatherReady) {
                                        "is configured."
                                    } else {
                                        "is NOT CONFIGURED until you add a key."
                                    },
                                dim = true,
                            )
                        }
                        EcoStatusPill("LIVE", ready = true)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EcoPrimaryButton(
                            if (briefingBusy) "Building…" else "Build",
                            enabled = !briefingBusy,
                        ) { buildBriefing(speak = false) }
                        EcoButton(
                            "Speak it",
                            enabled = !briefingBusy,
                        ) { buildBriefing(speak = true) }
                    }
                    AnimatedVisibility(
                        visible = briefing != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        Column {
                            Spacer(Modifier.height(12.dp))
                            briefing?.sections?.forEach { section ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        section.title.uppercase(),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 0.8.sp,
                                            fontSize = 10.sp,
                                        ),
                                        color = LiquidGlass.InkFaint,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (!section.ready) {
                                        EcoStatusPill("NOT CONFIGURED", ready = false)
                                    }
                                }
                                Spacer(Modifier.height(3.dp))
                                EcoBody(section.body)
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                    speakStatus?.let {
                        Spacer(Modifier.height(6.dp))
                        EcoBody(it, dim = true)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // ── Stocks ──────────────────────────────────────────────────────
        item { EcoSectionLabel("Stocks") }
        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            EcoTitle("Stock report")
                            EcoBody(
                                "Real delayed quotes · try NVDA, Reliance, Nifty, Bitcoin.",
                                dim = true,
                            )
                        }
                        EcoStatusPill("LIVE", ready = true)
                    }
                    Spacer(Modifier.height(10.dp))
                    EcoTextField(
                        value = stockInput,
                        onValueChange = { stockInput = it },
                        placeholder = "Ticker or name — e.g. NVDA",
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EcoPrimaryButton(
                            if (stockBusy) "Fetching…" else "Quote",
                            enabled = !stockBusy,
                        ) {
                            val symbol = StockQuotes.resolveSymbol(stockInput)
                            if (symbol == null) {
                                stockLines = listOf(
                                    "Ticker samajh nahi aaya — NVDA, TCS, " +
                                        "RELIANCE jaisa naam/ticker likho.",
                                )
                            } else {
                                runStocks(listOf(symbol), "quote")
                            }
                        }
                        EcoButton("Report", enabled = !stockBusy) {
                            runStocks(
                                watchlist.ifEmpty { listOf("^NSEI", "^GSPC", "NVDA") },
                                "report",
                            )
                        }
                        EcoButton("Add") {
                            val symbol = StockQuotes.resolveSymbol(stockInput)
                            stockLines = when {
                                symbol == null -> listOf(
                                    "Pehle sahi ticker/name likho, phir add karo.",
                                )
                                WatchlistStore.add(context, symbol) -> {
                                    watchlist = WatchlistStore.symbols(context)
                                    listOf(
                                        "${StockQuotes.displayName(symbol)} " +
                                            "watchlist mein add ho gaya.",
                                    )
                                }
                                else -> listOf(
                                    "Watchlist full hai (${WatchlistStore.MAX}).",
                                )
                            }
                        }
                    }
                    if (watchlist.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "WATCHLIST — tap × to remove",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.8.sp,
                                fontSize = 10.sp,
                            ),
                            color = LiquidGlass.InkFaint,
                        )
                        Spacer(Modifier.height(6.dp))
                        watchlist.chunked(3).forEach { rowSymbols ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rowSymbols.forEach { symbol ->
                                    HudPill(
                                        text = "${StockQuotes.displayName(symbol)}  ×",
                                        ready = true,
                                    ) {
                                        WatchlistStore.remove(context, symbol)
                                        watchlist = WatchlistStore.symbols(context)
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    AnimatedVisibility(
                        visible = stockLines.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                    ) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            stockLines.forEach { line ->
                                EcoBody(line)
                                Spacer(Modifier.height(2.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        // ── Cards from HudCards.kt ──────────────────────────────────────
        item { EcoSectionLabel("Calendar") }
        item {
            CalendarCard(onChanged = { refreshTick++ })
            Spacer(Modifier.height(12.dp))
        }
        item { EcoSectionLabel("YouTube") }
        item {
            YouTubeCard(onOpenApiKeys = onOpenApiKeys)
            Spacer(Modifier.height(12.dp))
        }
        item { EcoSectionLabel("Gmail") }
        item { GmailCard(); Spacer(Modifier.height(12.dp)) }
        item { EcoSectionLabel("Meeting notes") }
        item { MeetingNotesCard(); Spacer(Modifier.height(12.dp)) }
        item { EcoSectionLabel("Sora ke kaam — tasks") }
        item { TasksCard(); Spacer(Modifier.height(12.dp)) }
        item { EcoSectionLabel("Long-term memory") }
        item {
            MemoryCard(onOpenMemory = onOpenMemory)
            Spacer(Modifier.height(12.dp))
        }
        item { EcoSectionLabel("Voice, wake word & calls") }
        item {
            VoiceCallCard(
                guardianOn = guardianOn,
                guardianEnrolled = guardianEnrolled,
                wakeWordOn = wakeWordOn,
                onOpenVoiceGuardian = onOpenVoiceGuardian,
                onOpenVoiceSettings = onOpenVoiceSettings,
                onOpenCallControl = onOpenCallControl,
                onChanged = { refreshTick++ },
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
internal fun HudPill(
    text: String,
    ready: Boolean,
    onClick: (() -> Unit)? = null,
) {
    val color = if (ready) Color(0xFF2FD68F) else Color(0xFFFFB340)
    Box(
        modifier = Modifier
            .clip(LiquidGlass.ShapePill)
            .background(color.copy(alpha = 0.13f))
            .border(1.dp, color.copy(alpha = 0.38f), LiquidGlass.ShapePill)
            .then(
                if (onClick != null) Modifier.clickable { onClick() } else Modifier,
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun CapabilityRow(
    icon: ImageVector,
    title: String,
    detail: String,
    ready: Boolean,
    readyLabel: String,
    last: Boolean = false,
    onTap: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .clickable { onTap() }
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(LiquidGlass.Ink.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = LiquidGlass.Ink,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            EcoTitle(title)
            EcoBody(detail, dim = true)
        }
        Spacer(Modifier.width(8.dp))
        EcoStatusPill(readyLabel, ready = ready)
    }
    if (!last) {
        Box(
            Modifier.fillMaxWidth().height(1.dp)
                .background(LiquidGlass.Ink.copy(alpha = 0.07f)),
        )
    }
}

@Composable
private fun MultiAgentHudCard(onOpenAgentNetwork: () -> Unit) {
    val context = LocalContext.current
    val working by AgentNetwork.working.collectAsStateWithLifecycle()
    val lastResult by AgentNetwork.lastResult.collectAsStateWithLifecycle()
    var availability by remember { mutableStateOf<Map<AgentNetwork.RoleId, String>>(emptyMap()) }
    LaunchedEffect(Unit) {
        availability = withContext(Dispatchers.IO) {
            runCatching { AgentNetwork.availability(context) }
                .getOrDefault(emptyMap())
        }
    }
    EcoCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.SmartToy,
                    contentDescription = null,
                    tint = LiquidGlass.Ink,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(9.dp))
                Column(Modifier.weight(1f)) {
                    EcoTitle("Agent network")
                    EcoBody(
                        if (working.isEmpty()) {
                            "10 specialists idle — orchestrator routes each request."
                        } else {
                            "${working.size} agent(s) working right now."
                        },
                        dim = true,
                    )
                }
                EcoStatusPill(
                    if (working.isEmpty()) "IDLE" else "WORKING",
                    ready = working.isEmpty(),
                )
            }
            Spacer(Modifier.height(10.dp))
            AgentNetwork.roles.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { role ->
                        val isWorking = role.id in working
                        val avail = availability[role.id] ?: "—"
                        val ready = avail == "Ready"
                        Box(
                            modifier = Modifier.weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(LiquidGlass.Ink.copy(alpha = 0.045f))
                                .border(
                                    1.dp,
                                    LiquidGlass.Ink.copy(alpha = 0.07f),
                                    RoundedCornerShape(14.dp),
                                )
                                .padding(horizontal = 11.dp, vertical = 9.dp),
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        Modifier.size(7.dp).clip(CircleShape)
                                            .background(
                                                when {
                                                    isWorking -> Color(0xFF3FA9F5)
                                                    ready -> Color(0xFF2FD68F)
                                                    else -> Color(0xFFFFB340)
                                                },
                                            ),
                                    )
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        role.title,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.5.sp,
                                        ),
                                        color = LiquidGlass.Ink,
                                        maxLines = 1,
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    when {
                                        isWorking -> "Working…"
                                        lastResult[role.id] != null ->
                                            lastResult[role.id]!!
                                        else -> avail
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                    ),
                                    color = LiquidGlass.InkFaint,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { onOpenAgentNetwork() }
                    .padding(vertical = 2.dp),
            ) {
                Icon(
                    Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = LiquidGlass.AccentGreen,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                EcoBody("Open Agent Network to run a specialist →")
            }
        }
    }
}
