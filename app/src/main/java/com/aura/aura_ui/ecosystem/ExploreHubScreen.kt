package com.aura.aura_ui.ecosystem

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.R
import com.aura.aura_ui.agent.commands.LatestNewsFetcher
import com.aura.aura_ui.agent.commands.NewsResult
import com.aura.aura_ui.agent.conversation.PersonaOwner
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.audio.AuraTTSManager
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.overlay.FloatingBarService
import com.aura.aura_ui.personal.AssistantIdentity
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar

// ============================================================================
// EXPLORE (v28) — original Iris hub for the Stonic-inspired set:
// Your World, Awareness, Visual Memories, Guided Tour + What's New,
// First Meeting, character looks + personas, Notes & To-do, Player
// control, Working status, Floating bar, living wallpaper glow,
// feedback voice note and API setup guides. Real cores only; every
// limit is labelled honestly in the UI. Black minimal frosted
// liquid glass, professional English, nothing oversized.
// ============================================================================

private enum class ExplorePage(val label: String) {
    HOME("Explore"),
    YOUR_WORLD("Your World"),
    AWARENESS("Awareness"),
    VISUAL_MEMORIES("Visual Memories"),
    TOUR("Guided Tour"),
    FIRST_MEETING("First Meeting"),
    LOOKS("Looks & Personas"),
    NOTES_TODO("Notes & To-do"),
    PLAYER("Player"),
    WORKING("Working"),
    FEEDBACK("Feedback & Guides"),
}

private fun prefs(context: Context) =
    context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)

@Composable
fun ExploreHubScreen(onBack: () -> Unit, onOpenChat: () -> Unit = {}) {
    val context = LocalContext.current
    var page by remember { mutableStateOf(ExplorePage.HOME) }
    val tts = remember { AuraTTSManager(context) }
    DisposableEffect(Unit) {
        onDispose {
            tts.stop()
            tts.release()
        }
    }
    fun speak(text: String) {
        val voiceId = context
            .getSharedPreferences("aura_voice_settings", Context.MODE_PRIVATE)
            .getString("selected_voice_id", null) ?: "en-US-AriaNeural"
        tts.speak(text, voiceId, bypassAutoSpeak = true)
    }

    EcoScreen(
        title = page.label,
        subtitle = when (page) {
            ExplorePage.HOME -> "Everything new in Iris, in one place."
            ExplorePage.YOUR_WORLD -> "Three daily picks, honest sources."
            ExplorePage.AWARENESS -> "Opt-in speak-first moments. Off by default."
            ExplorePage.VISUAL_MEMORIES -> "Photos with their stories, on this phone."
            ExplorePage.TOUR -> "A short tour with Iris's voice."
            ExplorePage.FIRST_MEETING -> "Names, persona and voice — skippable."
            ExplorePage.LOOKS -> "Orb looks, persona presets, custom persona."
            ExplorePage.NOTES_TODO -> "Notes and tasks, stored on this phone."
            ExplorePage.PLAYER -> "Play, pause, next — media keys, honest limits."
            ExplorePage.WORKING -> "What Iris is doing right now."
            ExplorePage.FEEDBACK -> "Voice feedback and step-by-step setup guides."
        },
        onBack = { if (page == ExplorePage.HOME) onBack() else page = ExplorePage.HOME },
    ) {
        when (page) {
            ExplorePage.HOME -> {
                item {
                    EcoCard {
                        Column {
                            EcoTitle("What's new in Iris")
                            Spacer(Modifier.height(6.dp))
                            ExploreLogic.WHATS_NEW.forEach { line ->
                                EcoBody("•  $line", dim = true)
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                items(ExplorePage.entries.drop(1), key = { it.name }) { target ->
                    EcoCard {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                                .clickable { page = target }
                                .padding(vertical = 2.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                EcoTitle(target.label)
                                EcoBody(exploreBlurb(target), dim = true)
                            }
                            EcoBody("›")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                item {
                    FloatingBarCard()
                    Spacer(Modifier.height(10.dp))
                    WallpaperGlowCard()
                    Spacer(Modifier.height(10.dp))
                    ThinkDeeperCard()
                }
            }
            ExplorePage.YOUR_WORLD -> item { YourWorldCard(onOpenChat, ::speak) }
            ExplorePage.AWARENESS -> item { AwarenessCard(::speak) }
            ExplorePage.VISUAL_MEMORIES -> item { VisualMemoriesCard() }
            ExplorePage.TOUR -> item { TourCard(::speak) { tts.stop() } }
            ExplorePage.FIRST_MEETING -> item { FirstMeetingCard(::speak) }
            ExplorePage.LOOKS -> item { LooksCard() }
            ExplorePage.NOTES_TODO -> item { NotesTodoCard() }
            ExplorePage.PLAYER -> item { PlayerCard() }
            ExplorePage.WORKING -> item { WorkingCard() }
            ExplorePage.FEEDBACK -> item { FeedbackCard() }
        }
    }
}

private fun exploreBlurb(page: ExplorePage): String = when (page) {
    ExplorePage.YOUR_WORLD -> "Daily picks from fresh news + your interests"
    ExplorePage.AWARENESS -> "Speak-first moments, quiet hours respected"
    ExplorePage.VISUAL_MEMORIES -> "Save a photo with its story"
    ExplorePage.TOUR -> "2–3 minute tour, skip any time"
    ExplorePage.FIRST_MEETING -> "What should Iris call you?"
    ExplorePage.LOOKS -> "Accessories, glow tints, persona presets"
    ExplorePage.NOTES_TODO -> "Quick notes and tasks"
    ExplorePage.PLAYER -> "Control music and video playback"
    ExplorePage.WORKING -> "Live task status with Stop"
    ExplorePage.FEEDBACK -> "Record feedback, API setup guides"
    ExplorePage.HOME -> ""
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            EcoTitle(title)
            EcoBody(subtitle, dim = true)
        }
        AuraSwitch(showStateLabel = true, checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun FloatingBarCard() {
    val context = LocalContext.current
    var enabled by remember {
        mutableStateOf(prefs(context).getBoolean(FloatingBarService.KEY_ENABLED, false))
    }
    val canDraw = Settings.canDrawOverlays(context)
    EcoCard {
        Column {
            ToggleRow(
                "Floating bar",
                "Small draggable bar over other apps: mic, open Iris, mute, close. " +
                    "It steps aside during calls.",
                enabled,
            ) { value ->
                enabled = value
                prefs(context).edit()
                    .putBoolean(FloatingBarService.KEY_ENABLED, value).apply()
                if (value) FloatingBarService.start(context) else FloatingBarService.stop(context)
            }
            if (enabled && !canDraw) {
                Spacer(Modifier.height(8.dp))
                EcoBody(
                    "Overlay permission is off, so the bar cannot appear yet. " +
                        "Allow \"Display over other apps\" for Iris:",
                )
                Spacer(Modifier.height(8.dp))
                EcoButton("Open overlay permission") {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WallpaperGlowCard() {
    val context = LocalContext.current
    var enabled by remember {
        mutableStateOf(prefs(context).getBoolean("living_wallpaper_glow", true))
    }
    EcoCard {
        ToggleRow(
            "Living wallpaper glow",
            "The live wallpaper Orb glows green while listening, rings while " +
                "speaking and orbits dots while thinking. Battery-light.",
            enabled,
        ) { value ->
            enabled = value
            prefs(context).edit().putBoolean("living_wallpaper_glow", value).apply()
        }
    }
}

@Composable
private fun ThinkDeeperCard() {
    val context = LocalContext.current
    var enabled by remember {
        mutableStateOf(prefs(context).getBoolean("think_deeper", false))
    }
    EcoCard {
        Column {
            ToggleRow(
                "Think Deeper",
                "For hard questions: Iris reasons step by step before answering " +
                    "in Chat. Needs your configured brain key; without one she " +
                    "says so honestly instead of pretending.",
                enabled,
            ) { value ->
                enabled = value
                prefs(context).edit().putBoolean("think_deeper", value).apply()
            }
            Spacer(Modifier.height(6.dp))
            EcoBody(
                "One ongoing chat: Professional, Ruby and personas share the same " +
                    "Chat Hub history. Search there is keyword search (honest label — " +
                    "not semantic). Clearing chat keeps your saved memories.",
                dim = true,
            )
        }
    }
}

@Composable
private fun YourWorldCard(onOpenChat: () -> Unit, speak: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val notes by EcosystemStore.notes.collectAsStateWithLifecycle()
    var picks by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var status by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    fun load(refresh: Boolean) {
        loading = true
        scope.launch {
            val today = Calendar.getInstance().let {
                "${it.get(Calendar.YEAR)}-${it.get(Calendar.DAY_OF_YEAR)}"
            }
            val cachedDay = prefs(context).getString("your_world_day", "")
            val cached = prefs(context).getString("your_world_picks", "") ?: ""
            if (!refresh && cachedDay == today && cached.isNotBlank()) {
                picks = cached.split("\n").mapNotNull { line ->
                    val parts = line.split("|", limit = 2)
                    if (parts.size == 2) parts[0] to parts[1] else null
                }
                status = "Today's picks (cached for today). Source: Google News RSS."
                loading = false
                return@launch
            }
            when (val result = LatestNewsFetcher().fetchTop(9)) {
                is NewsResult.Success -> {
                    val titles = result.headlines.map { it.title }
                    val chosen = ExploreLogic.pickForWorld(
                        titles,
                        notes.map { it.title },
                        count = 3,
                    )
                    picks = chosen.map { title ->
                        val headline = result.headlines.first { it.title == title }
                        title to (headline.source ?: "Google News")
                    }
                    prefs(context).edit()
                        .putString("your_world_day", today)
                        .putString(
                            "your_world_picks",
                            picks.joinToString("\n") { "${it.first}|${it.second}" },
                        )
                        .apply()
                    status = "Fresh picks from Google News RSS, matched with your " +
                        "saved interests where possible."
                }
                is NewsResult.Failure -> {
                    status = "Fresh news could not be fetched (${result.reason}). " +
                        "No stale picks are shown as fresh — check connection and refresh."
                }
            }
            loading = false
        }
    }
    LaunchedEffect(Unit) { load(refresh = false) }

    EcoCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    EcoTitle("Your World — today's 3 picks")
                    EcoBody(status.ifBlank { "Loading fresh picks…" }, dim = true)
                }
                EcoButton(if (loading) "Loading…" else "Refresh") {
                    if (!loading) load(refresh = true)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (picks.isEmpty() && !loading) {
                EcoBody("No picks yet. Tap Refresh when you are online.", dim = true)
            }
            picks.forEach { (title, source) ->
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(LiquidGlass.Fill)
                        .clickable { speak(title) }
                        .padding(12.dp),
                ) {
                    EcoTitle(title)
                    EcoBody("Source: $source · tap to hear it", dim = true)
                }
                Spacer(Modifier.height(8.dp))
            }
            if (picks.isNotEmpty()) {
                EcoButton("Talk about these in Chat") { onOpenChat() }
                Spacer(Modifier.height(8.dp))
            }
            EcoBody(
                "Around You weather: NOT CONFIGURED — no weather source or " +
                    "location permission is set up, so Iris will not invent weather.",
                dim = true,
            )
        }
    }
}

@Composable
private fun AwarenessCard(speak: (String) -> Unit) {
    val context = LocalContext.current
    var optedIn by remember {
        mutableStateOf(prefs(context).getBoolean("awareness_opt_in", false))
    }
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    val inCall = audio?.mode == AudioManager.MODE_IN_CALL ||
        audio?.mode == AudioManager.MODE_IN_COMMUNICATION
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
    val dndOn = (nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL) !=
        NotificationManager.INTERRUPTION_FILTER_ALL
    val maySpeak = ExploreLogic.awarenessMaySpeak(optedIn, hour, inCall = inCall, dndOn = dndOn)
    var spoken by remember { mutableStateOf(false) }

    EcoCard {
        Column {
            // Thought bubble: why Iris would / would not speak first.
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(LiquidGlass.Fill)
                    .border(1.dp, LiquidGlass.StrokeSoft, RoundedCornerShape(18.dp))
                    .padding(12.dp),
            ) {
                EcoBody("💭 " + ExploreLogic.awarenessReason(optedIn, hour, inCall = inCall, dndOn = dndOn))
            }
            Spacer(Modifier.height(12.dp))
            ToggleRow(
                "Awareness",
                "Opt-in only. Iris may speak first in good moments — never " +
                    "during calls, Do Not Disturb or quiet hours (22:00–07:00). " +
                    "No covert monitoring; this checks only time, call and DND state.",
                optedIn,
            ) { value ->
                optedIn = value
                prefs(context).edit().putBoolean("awareness_opt_in", value).apply()
            }
            if (optedIn) {
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EcoPrimaryButton("Speak-first moment", enabled = maySpeak && !spoken) {
                        spoken = true
                        speak(
                            "Boss, ek chhoti si baat — aaj ke Your World picks ready hain, " +
                                "aur main yahin hoon jab bhi baat karni ho.",
                        )
                    }
                    EcoButton("Turn off now") {
                        optedIn = false
                        prefs(context).edit().putBoolean("awareness_opt_in", false).apply()
                    }
                }
                if (!maySpeak) {
                    Spacer(Modifier.height(8.dp))
                    EcoBody("Right now Iris stays silent — see the thought bubble above.", dim = true)
                }
            }
        }
    }
}

@Composable
private fun VisualMemoriesCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var caption by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var deletePath by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    val dir = remember { File(context.filesDir, "visual_memories").apply { mkdirs() } }
    val memories = remember(refreshTick, query) {
        val meta = prefs(context).getString("visual_memories_meta", "") ?: ""
        meta.split("\n").mapNotNull { line ->
            val parts = line.split("|", limit = 2)
            if (parts.size == 2 && File(parts[0]).exists()) parts[0] to parts[1] else null
        }.filter { query.isBlank() || query.lowercase() in it.second.lowercase() }
    }
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(dir, "memory-${System.currentTimeMillis()}.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { input.copyTo(it) }
                    } ?: error("Could not read that photo")
                    file
                }.getOrNull()
            }
            if (saved == null) {
                status = "That photo could not be saved. Try another one."
            } else {
                val story = caption.ifBlank { "A saved moment" }
                val existing = prefs(context).getString("visual_memories_meta", "") ?: ""
                prefs(context).edit()
                    .putString(
                        "visual_memories_meta",
                        listOf(existing, "${saved.absolutePath}|${story.replace("|", " ")}")
                            .filter { it.isNotBlank() }.joinToString("\n"),
                    )
                    .apply()
                // Included in memory search as a note (no face recognition, ever).
                EcosystemStore.addNote(
                    context,
                    projectId = "",
                    title = "Visual memory: ${story.take(40)}",
                    body = story,
                    sourceLabel = "Visual Memories",
                )
                caption = ""
                status = "Visual memory saved on this phone."
                refreshTick++
            }
        }
    }

    EcoCard {
        Column {
            EcoBody(
                "Save a photo with its story. Stored only on this phone, " +
                    "searchable here and in memory. No face recognition.",
                dim = true,
            )
            Spacer(Modifier.height(10.dp))
            EcoTextField(caption, { caption = it }, "Story / caption for the photo…")
            Spacer(Modifier.height(10.dp))
            EcoPrimaryButton("Pick photo & save memory") { picker.launch("image/*") }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                EcoBody(status)
            }
            Spacer(Modifier.height(12.dp))
            EcoTextField(query, { query = it }, "Search memories…")
            Spacer(Modifier.height(10.dp))
            if (memories.isEmpty()) {
                EcoBody("No visual memories yet.", dim = true)
            }
            memories.forEach { (path, story) ->
                EcoLocalImage(path = path, modifier = Modifier.fillMaxWidth().height(190.dp))
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { EcoBody(story) }
                    EcoButton("Delete") { deletePath = path }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
    deletePath?.let { path ->
        EcoConfirmDialog(
            title = "Delete this visual memory?",
            message = "The photo copy and its story are removed from this phone.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                runCatching { File(path).delete() }
                val meta = prefs(context).getString("visual_memories_meta", "") ?: ""
                prefs(context).edit()
                    .putString(
                        "visual_memories_meta",
                        meta.split("\n").filter { !it.startsWith("$path|") }
                            .joinToString("\n"),
                    )
                    .apply()
                deletePath = null
                refreshTick++
            },
            onDismiss = { deletePath = null },
        )
    }
}

@Composable
private fun TourCard(speak: (String) -> Unit, stopSpeaking: () -> Unit) {
    var step by remember { mutableIntStateOf(-1) }
    EcoCard {
        Column {
            if (step < 0) {
                EcoBody(
                    "A 2–3 minute tour of Iris's main features, in her voice. " +
                        "Skip or exit any time; replay whenever you like.",
                    dim = true,
                )
                Spacer(Modifier.height(10.dp))
                EcoPrimaryButton("Start Guided Tour") {
                    step = 0
                    val s = ExploreLogic.TOUR_STEPS[0]
                    speak("${s.title}. ${s.body}")
                }
            } else {
                val current = ExploreLogic.TOUR_STEPS[step]
                EcoBody("Step ${step + 1} of ${ExploreLogic.TOUR_STEPS.size}", dim = true)
                Spacer(Modifier.height(6.dp))
                EcoTitle(current.title)
                Spacer(Modifier.height(6.dp))
                EcoBody(current.body)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (step > 0) {
                        EcoButton("Back") {
                            step--
                            val s = ExploreLogic.TOUR_STEPS[step]
                            speak("${s.title}. ${s.body}")
                        }
                    }
                    if (step < ExploreLogic.TOUR_STEPS.lastIndex) {
                        EcoPrimaryButton("Next") {
                            step++
                            val s = ExploreLogic.TOUR_STEPS[step]
                            speak("${s.title}. ${s.body}")
                        }
                    } else {
                        EcoPrimaryButton("Finish") {
                            step = -1
                            stopSpeaking()
                        }
                    }
                    EcoButton("Skip tour") {
                        step = -1
                        stopSpeaking()
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstMeetingCard(speak: (String) -> Unit) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var ownerName by remember { mutableStateOf(PersonaOwner.get(context) ?: "") }
    var assistantName by remember { mutableStateOf(AssistantIdentity.current(context)) }
    var persona by remember {
        mutableStateOf(
            runCatching { VoicePreferences.personaStyle(context) }
                .getOrDefault(PersonaStyle.PROFESSIONAL),
        )
    }
    var done by remember {
        mutableStateOf(prefs(context).getBoolean("first_meeting_done", false))
    }
    EcoCard {
        Column {
            if (done && step == 0) {
                EcoBody(
                    "First Meeting is saved. You can redo it any time — " +
                        "nothing is reset.",
                    dim = true,
                )
                Spacer(Modifier.height(10.dp))
                EcoButton("Redo First Meeting") { step = 1 }
                return@Column
            }
            when (step) {
                0 -> {
                    EcoBody(
                        "One question at a time. Skip anything — Iris keeps " +
                            "working either way.",
                        dim = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoPrimaryButton("Start") {
                            step = 1
                            speak("Pehle ye batao, main tumhe kis naam se bulaun?")
                        }
                        EcoButton("Skip") {
                            prefs(context).edit()
                                .putBoolean("first_meeting_done", true).apply()
                            done = true
                        }
                    }
                }
                1 -> {
                    EcoTitle("What should Iris call you?")
                    Spacer(Modifier.height(8.dp))
                    EcoTextField(ownerName, { ownerName = it }, "Your name…")
                    Spacer(Modifier.height(10.dp))
                    EcoPrimaryButton("Next") {
                        PersonaOwner.set(context, ownerName)
                        step = 2
                        speak("Aur mera naam kya rakhen? Iris hi theek hai, ya kuch aur?")
                    }
                }
                2 -> {
                    EcoTitle("What should you call Iris?")
                    Spacer(Modifier.height(8.dp))
                    EcoTextField(assistantName, { assistantName = it }, "Assistant name…")
                    Spacer(Modifier.height(10.dp))
                    EcoPrimaryButton("Next") {
                        runCatching { AssistantIdentity.rename(context, assistantName) }
                        step = 3
                        speak("Ab andaaz chuno — Professional, Ruby, Butler ya Dost?")
                    }
                }
                else -> {
                    EcoTitle("Pick a persona")
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(
                            PersonaStyle.PROFESSIONAL, PersonaStyle.GF,
                            PersonaStyle.BUTLER, PersonaStyle.DOST, PersonaStyle.STANDARD,
                        ).forEach { style ->
                            EcoChip(style.name.lowercase().replaceFirstChar { it.uppercase() },
                                persona == style) { persona = style }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    EcoPrimaryButton("Save & finish") {
                        runCatching { VoicePreferences.setPersonaStyle(context, persona) }
                        prefs(context).edit()
                            .putBoolean("first_meeting_done", true).apply()
                        done = true
                        step = 0
                        speak("Ho gaya. Ab se main tumhe wahi naam se bulaungi jo tumne chuna.")
                    }
                }
            }
        }
    }
}

@Composable
private fun LooksCard() {
    val context = LocalContext.current
    var accessory by remember {
        mutableStateOf(prefs(context).getString("orb_look_accessory", "None") ?: "None")
    }
    var tint by remember {
        mutableStateOf(prefs(context).getString("orb_look_tint", "Natural") ?: "Natural")
    }
    var preset by remember {
        mutableStateOf(prefs(context).getString("persona_preset", "") ?: "")
    }
    var customName by remember {
        mutableStateOf(prefs(context).getString("custom_persona_name", "") ?: "")
    }
    var customText by remember {
        mutableStateOf(prefs(context).getString("custom_persona_text", "") ?: "")
    }
    var status by remember { mutableStateOf("") }
    EcoCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(76.dp).clip(CircleShape)
                        .border(2.dp, lookTintColor(tint), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = painterResource(R.drawable.iris_orb_character),
                        contentDescription = "Iris Orb look preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(76.dp).clip(CircleShape),
                    )
                    if (accessory != "None") {
                        Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                            EcoBody(
                                when (accessory) {
                                    "Bow" -> "🎀"
                                    "Star clip" -> "⭐"
                                    "Flower" -> "🌸"
                                    else -> "💗"
                                },
                            )
                        }
                    }
                }
                Spacer(Modifier.size(12.dp))
                Column(Modifier.weight(1f)) {
                    EcoTitle("Orb character look")
                    EcoBody(
                        "Original accessory + glow tint overlays, drawn over the " +
                            "character. Quality of the artwork is unchanged.",
                        dim = true,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            EcoBody("Accessory", dim = true)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExploreLogic.LOOK_ACCESSORIES.forEach { option ->
                    EcoChip(option, accessory == option) {
                        accessory = option
                        prefs(context).edit().putString("orb_look_accessory", option).apply()
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EcoBody("Glow tint", dim = true)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExploreLogic.LOOK_TINTS.forEach { option ->
                    EcoChip(option, tint == option) {
                        tint = option
                        prefs(context).edit().putString("orb_look_tint", option).apply()
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            EcoTitle("Persona presets")
            EcoBody(
                "Switching is live. Professional and Ruby keep their rules " +
                    "and guardrails in every preset.",
                dim = true,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ExploreLogic.PERSONA_PRESETS.forEach { option ->
                    EcoChip(option.label, preset == option.id) {
                        preset = option.id
                        prefs(context).edit().putString("persona_preset", option.id).apply()
                        runCatching {
                            VoicePreferences.setPersonaStyle(
                                context, PersonaStyle.valueOf(option.style),
                            )
                        }
                        status = "${option.label} persona is live."
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            EcoTitle("Custom persona")
            Spacer(Modifier.height(8.dp))
            EcoTextField(customName, { customName = it }, "Persona name…")
            Spacer(Modifier.height(8.dp))
            EcoTextField(
                customText, { customText = it },
                "Personality: how should Iris talk in this persona?",
                singleLine = false, minLines = 2,
            )
            Spacer(Modifier.height(10.dp))
            EcoPrimaryButton("Save custom persona") {
                prefs(context).edit()
                    .putString("custom_persona_name", customName.trim())
                    .putString("custom_persona_text", customText.trim())
                    .apply()
                status = "Custom persona saved. It shapes Iris's style; " +
                    "safety and honesty rules always stay."
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                EcoBody(status)
            }
        }
    }
}

private fun lookTintColor(tint: String): Color = when (tint) {
    "Pink glow" -> Color(0xFFFF7AC3)
    "Blue glow" -> Color(0xFF57C7E8)
    "Golden glow" -> Color(0xFFF2C14E)
    else -> LiquidGlass.StrokeSoft
}

@Composable
private fun NotesTodoCard() {
    val context = LocalContext.current
    val notes by EcosystemStore.notes.collectAsStateWithLifecycle()
    var noteTitle by remember { mutableStateOf("") }
    var noteBody by remember { mutableStateOf("") }
    var taskText by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var deleteNoteId by remember { mutableStateOf<String?>(null) }
    var deleteTask by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }
    val tasks = remember(refreshTick) {
        (prefs(context).getString("explore_tasks", "") ?: "")
            .split("\n").mapNotNull { line ->
                val parts = line.split("|", limit = 2)
                if (parts.size == 2) (parts[0] == "1") to parts[1] else null
            }
    }
    fun saveTasks(list: List<Pair<Boolean, String>>) {
        prefs(context).edit()
            .putString(
                "explore_tasks",
                list.joinToString("\n") { "${if (it.first) 1 else 0}|${it.second}" },
            )
            .apply()
        refreshTick++
    }
    EcoCard {
        Column {
            EcoTitle("New note")
            Spacer(Modifier.height(8.dp))
            EcoTextField(noteTitle, { noteTitle = it }, "Note title…")
            Spacer(Modifier.height(8.dp))
            EcoTextField(
                noteBody, { noteBody = it }, "Note text…",
                singleLine = false, minLines = 2,
            )
            Spacer(Modifier.height(10.dp))
            EcoPrimaryButton("Save note", enabled = noteTitle.isNotBlank()) {
                EcosystemStore.addNote(
                    context, projectId = "", title = noteTitle.trim(),
                    body = noteBody.trim(), sourceLabel = "Explore",
                )
                noteTitle = ""
                noteBody = ""
                status = "Note saved on this phone."
            }
            Spacer(Modifier.height(14.dp))
            EcoTitle("To-do")
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    EcoTextField(taskText, { taskText = it }, "New task…")
                }
                EcoPrimaryButton("Add", enabled = taskText.isNotBlank()) {
                    saveTasks(tasks + (false to taskText.trim().replace("|", " ")))
                    taskText = ""
                }
            }
            Spacer(Modifier.height(6.dp))
            EcoBody(
                "Reminders: use Iris's voice reminders (\"mujhe yaad dilana…\") — " +
                    "to-do items here are a list, not alarms.",
                dim = true,
            )
            Spacer(Modifier.height(10.dp))
            tasks.forEach { (doneTask, text) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = doneTask,
                        onCheckedChange = { value ->
                            saveTasks(tasks.map {
                                if (it.second == text) value to it.second else it
                            })
                        },
                    )
                    Spacer(Modifier.size(8.dp))
                    Box(Modifier.weight(1f)) {
                        EcoBody(if (doneTask) "✓ $text" else text)
                    }
                    EcoButton("Delete") { deleteTask = text }
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            EcoTextField(query, { query = it }, "Search notes…")
            Spacer(Modifier.height(10.dp))
            val visible = notes.filter {
                query.isBlank() ||
                    query.lowercase() in it.title.lowercase() ||
                    query.lowercase() in it.body.lowercase()
            }
            if (visible.isEmpty()) EcoBody("No notes match.", dim = true)
            visible.take(20).forEach { note ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        EcoTitle(note.title)
                        if (note.body.isNotBlank()) EcoBody(note.body, dim = true)
                    }
                    EcoButton("Delete") { deleteNoteId = note.id }
                }
                Spacer(Modifier.height(8.dp))
            }
            if (status.isNotBlank()) EcoBody(status)
        }
    }
    deleteNoteId?.let { id ->
        EcoConfirmDialog(
            title = "Delete this note?",
            message = "It is removed from this phone.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                EcosystemStore.deleteNote(context, id)
                deleteNoteId = null
            },
            onDismiss = { deleteNoteId = null },
        )
    }
    deleteTask?.let { text ->
        EcoConfirmDialog(
            title = "Delete this task?",
            message = text,
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                saveTasks(tasks.filter { it.second != text })
                deleteTask = null
            },
            onDismiss = { deleteTask = null },
        )
    }
}

@Composable
private fun PlayerCard() {
    val context = LocalContext.current
    var status by remember { mutableStateOf("") }
    fun send(command: ExploreLogic.PlayerCommand, label: String) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val keyCode = when (command) {
            ExploreLogic.PlayerCommand.PLAY -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
            ExploreLogic.PlayerCommand.PAUSE -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
            ExploreLogic.PlayerCommand.NEXT -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            ExploreLogic.PlayerCommand.PREVIOUS -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
            ExploreLogic.PlayerCommand.NONE -> return
        }
        val sent = runCatching {
            audio?.dispatchMediaKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keyCode),
            )
            audio?.dispatchMediaKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keyCode),
            )
            audio != null
        }.getOrDefault(false)
        status = if (sent) {
            "$label sent to the active media app."
        } else {
            "No media app answered. Open your music/video app first."
        }
    }
    EcoCard {
        Column {
            EcoBody(
                "Controls the media app Android currently routes keys to " +
                    "(YouTube, music apps) where Android permits. Iris cannot " +
                    "force control inside every third-party app, and there is " +
                    "no fake mini-player — this is the honest control surface.",
                dim = true,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                EcoButton("⏮ Previous") {
                    send(ExploreLogic.PlayerCommand.PREVIOUS, "Previous")
                }
                EcoPrimaryButton("▶ Play") { send(ExploreLogic.PlayerCommand.PLAY, "Play") }
                EcoButton("⏸ Pause") { send(ExploreLogic.PlayerCommand.PAUSE, "Pause") }
                EcoButton("Next ⏭") { send(ExploreLogic.PlayerCommand.NEXT, "Next") }
            }
            Spacer(Modifier.height(10.dp))
            EcoBody(
                "By voice: \"gaana roko\", \"agla gaana\", \"pichla gaana\", " +
                    "\"play karo\".",
                dim = true,
            )
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                EcoBody(status)
            }
        }
    }
}

@Composable
private fun WorkingCard() {
    val scope = rememberCoroutineScope()
    val running = com.aura.aura_ui.agent.ledger.ActiveRunRegistry.shared.current
    var status by remember { mutableStateOf("") }
    EcoCard {
        Column {
            if (running == null) {
                EcoTitle("Nothing is running")
                Spacer(Modifier.height(6.dp))
                EcoBody(
                    "When Iris runs an agent task, its live step shows here " +
                        "and in the working overlay, with Stop always reachable. " +
                        "Risky actions ask aloud first; long jobs finish in the " +
                        "background with a completion notice.",
                    dim = true,
                )
            } else {
                val snapshot = running.snapshot()
                EcoTitle("Iris is working")
                Spacer(Modifier.height(6.dp))
                EcoBody(snapshot.goal)
                EcoBody(
                    "Steps settled: ${snapshot.settledSteps} of " +
                        "${snapshot.planSteps.size} · tool calls: ${snapshot.toolCalls}",
                    dim = true,
                )
                snapshot.planSteps.take(6).forEach { step ->
                    EcoBody("• ${step.text}", dim = true)
                }
                Spacer(Modifier.height(10.dp))
                EcoPrimaryButton("Ask Iris to stop") {
                    scope.launch {
                        running.setDirective(
                            "Stop this task now and report what was done.",
                        )
                    }
                    status = "Stop instruction sent to the running task. " +
                        "The overlay Stop remains the hard stop."
                }
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                EcoBody(status)
            }
        }
    }
}

@Composable
private fun FeedbackCard() {
    val context = LocalContext.current
    var recording by remember { mutableStateOf(false) }
    var savedFile by remember { mutableStateOf<File?>(null) }
    var status by remember { mutableStateOf("") }
    val recorder = remember { arrayOfNulls<MediaRecorder>(1) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorder[0]?.release() }
            runCatching { player[0]?.release() }
        }
    }
    EcoCard {
        Column {
            EcoTitle("Voice feedback")
            Spacer(Modifier.height(6.dp))
            EcoBody(
                "Record a voice note, listen back, then save or share it " +
                    "yourself. Nothing is sent silently — ever.",
                dim = true,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!recording) {
                    EcoPrimaryButton("● Record") {
                        val file = File(
                            File(context.filesDir, "feedback").apply { mkdirs() },
                            "feedback-${System.currentTimeMillis()}.m4a",
                        )
                        val ok = runCatching {
                            val rec = if (android.os.Build.VERSION.SDK_INT >= 31) {
                                MediaRecorder(context)
                            } else {
                                @Suppress("DEPRECATION") MediaRecorder()
                            }
                            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                            rec.setOutputFile(file.absolutePath)
                            rec.prepare()
                            rec.start()
                            recorder[0] = rec
                            savedFile = file
                        }.isSuccess
                        recording = ok
                        status = if (ok) "Recording…" else
                            "Microphone could not start. Check mic permission."
                    }
                } else {
                    EcoPrimaryButton("■ Stop") {
                        runCatching {
                            recorder[0]?.stop()
                            recorder[0]?.release()
                        }
                        recorder[0] = null
                        recording = false
                        status = "Saved on this phone. Listen or share below."
                    }
                }
                savedFile?.let { file ->
                    if (!recording && file.exists()) {
                        EcoButton("▶ Listen") {
                            runCatching {
                                player[0]?.release()
                                player[0] = MediaPlayer().apply {
                                    setDataSource(file.absolutePath)
                                    prepare()
                                    start()
                                }
                            }.onFailure { status = "Playback failed." }
                        }
                        EcoButton("Share") {
                            runCatching {
                                val uri = FileProvider.getUriForFile(
                                    context, "${context.packageName}.fileprovider", file,
                                )
                                context.startActivity(
                                    Intent.createChooser(
                                        Intent(Intent.ACTION_SEND).apply {
                                            type = "audio/*"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        },
                                        "Share voice feedback",
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                )
                            }.onFailure { status = "Share failed on this phone." }
                        }
                    }
                }
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                EcoBody(status)
            }
            Spacer(Modifier.height(16.dp))
            EcoTitle("API setup guides")
            EcoBody(
                "Keys are entered in the app only — never send a key in chat.",
                dim = true,
            )
            ExploreLogic.SETUP_GUIDES.forEach { guide ->
                Spacer(Modifier.height(12.dp))
                EcoTitle(guide.title)
                guide.steps.forEachIndexed { index, step ->
                    EcoBody("${index + 1}. $step", dim = true)
                }
            }
            Spacer(Modifier.height(14.dp))
            EcoBody(
                "Tutorials: Guided Tour in Explore, Visual Hub examples, and " +
                    "the setup guides above cover the main flows.",
                dim = true,
            )
        }
    }
}
