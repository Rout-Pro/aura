package com.aura.aura_ui.hud

import android.Manifest
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.agent.memory.EncryptedMemoryService
import com.aura.aura_ui.agent.memory.MemoryType
import com.aura.aura_ui.agent.memory.UserProfileStore
import com.aura.aura_ui.agent.memory.memoryStore
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoStatusPill
import com.aura.aura_ui.ecosystem.EcoTextField
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.ecosystem.EcosystemStore
import com.aura.aura_ui.guardian.VoiceGuardianStore
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

// ============================================================================
// HUD CARDS (Iris v36) — calendar, YouTube, Gmail, meeting notes, tasks,
// long-term memory, voice/wake-word/calls. Same clean glass language as
// the rest of the Command Center; every state is real or NOT CONFIGURED.
// ============================================================================

@Composable
internal fun CardHeader(
    title: String,
    detail: String,
    pillLabel: String,
    pillReady: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            EcoTitle(title)
            EcoBody(detail, dim = true)
        }
        Spacer(Modifier.width(8.dp))
        EcoStatusPill(pillLabel, ready = pillReady)
    }
}

// ── Calendar ─────────────────────────────────────────────────────────────

@Composable
internal fun CalendarCard(onChanged: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(CalendarAwareness.hasReadPermission(context))
    }
    var events by remember { mutableStateOf<List<CalendarEventItem>>(emptyList()) }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        granted = result[Manifest.permission.READ_CALENDAR] == true
        onChanged()
    }
    LaunchedEffect(granted) {
        events = if (granted) {
            withContext(Dispatchers.IO) { CalendarAwareness.todayEvents(context) }
        } else {
            emptyList()
        }
    }
    EcoCard {
        Column {
            CardHeader(
                "Today's calendar",
                if (granted) {
                    "Real events from your phone calendar."
                } else {
                    "Permission off — Iris cannot see your events yet."
                },
                if (granted) "LIVE" else "NOT CONFIGURED",
                granted,
            )
            Spacer(Modifier.height(10.dp))
            if (!granted) {
                EcoBody(
                    "Grant calendar permission and Iris will read today's " +
                        "events, count your meetings in the briefing, and " +
                        "add events by voice — always after your confirmation. " +
                        "Events are read on this phone only.",
                )
                Spacer(Modifier.height(10.dp))
                EcoPrimaryButton("Grant calendar permission") {
                    launcher.launch(
                        arrayOf(
                            Manifest.permission.READ_CALENDAR,
                            Manifest.permission.WRITE_CALENDAR,
                        ),
                    )
                }
            } else if (events.isEmpty()) {
                EcoBody("No events today. The day is clear.")
            } else {
                events.take(8).forEach { event ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(7.dp).clip(CircleShape)
                                .background(Color(0xFF3FA9F5)),
                        )
                        Spacer(Modifier.width(10.dp))
                        EcoBody(event.cardLine())
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EcoBody(
                "Try: \"Aaj kya hai?\" · \"Kal shaam 5 baje meeting calendar " +
                    "mein add karo\" (Iris confirms before adding).",
                dim = true,
            )
        }
    }
}

// ── YouTube ──────────────────────────────────────────────────────────────

@Composable
internal fun YouTubeCard(onOpenApiKeys: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var statsLine by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var configured by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        configured = withContext(Dispatchers.IO) {
            val keys = HudKeys(context)
            keys.youtubeConfigured() && keys.youtubeChannel() != null
        }
    }
    EcoCard {
        Column {
            CardHeader(
                "YouTube",
                if (configured) {
                    "Open, search, play + real channel stats."
                } else {
                    "Open and search are live. Channel stats need your " +
                        "YouTube Data API key."
                },
                if (configured) "LIVE" else "KEY NEEDED",
                configured,
            )
            Spacer(Modifier.height(10.dp))
            EcoTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search or play — e.g. Free Fire short",
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EcoPrimaryButton("Play") {
                    if (query.isBlank()) {
                        YouTubeHub.openApp(context)
                    } else {
                        scope.launch { statsLine = YouTubeHub.play(context, query) }
                    }
                }
                EcoButton("Search") {
                    if (query.isNotBlank()) YouTubeHub.search(context, query)
                }
                EcoButton("Open app") { YouTubeHub.openApp(context) }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EcoButton(
                    if (busy) "Reading…" else "Channel stats",
                    enabled = !busy,
                ) {
                    busy = true
                    scope.launch {
                        statsLine = when (val r = YouTubeHub.channelStats(context)) {
                            is YouTubeHub.StatsResult.Ok -> r.stats.cardLine()
                            is YouTubeHub.StatsResult.NotConfigured -> r.message
                            is YouTubeHub.StatsResult.Failed -> r.message
                        }
                        busy = false
                    }
                }
                if (!configured) {
                    EcoButton("Add API key") { onOpenApiKeys() }
                }
            }
            statsLine?.let {
                Spacer(Modifier.height(8.dp))
                EcoBody(it)
            }
            Spacer(Modifier.height(8.dp))
            EcoBody(
                "Uploads are not automated: YouTube upload needs OAuth " +
                    "sign-in to your channel account, which Iris does not " +
                    "hold. Stats are never faked without your key.",
                dim = true,
            )
        }
    }
}

// ── Gmail ────────────────────────────────────────────────────────────────

@Composable
internal fun GmailCard() {
    val context = LocalContext.current
    EcoCard {
        Column {
            CardHeader(
                "Gmail summary",
                "Inbox reading needs Google OAuth sign-in.",
                "NOT CONFIGURED",
                false,
            )
            Spacer(Modifier.height(10.dp))
            EcoBody(
                "Iris does not hold your Google account sign-in, so she " +
                    "cannot read or summarise your inbox yet — and will " +
                    "never show a fake one. When Google sign-in is " +
                    "connected, this card will show real unread mail " +
                    "summaries. Until then, open Gmail directly:",
            )
            Spacer(Modifier.height(10.dp))
            EcoButton("Open Gmail") {
                val launched = runCatching {
                    context.startActivity(
                        context.packageManager
                            .getLaunchIntentForPackage("com.google.android.gm")
                            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            ?: throw IllegalStateException("no gmail"),
                    )
                    true
                }.getOrDefault(false)
                if (!launched) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://mail.google.com"),
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            }
        }
    }
}

// ── Meeting notes ────────────────────────────────────────────────────────

@Composable
internal fun MeetingNotesCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var recording by remember { mutableStateOf(false) }
    var transcript by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    var audioOn by remember { mutableStateOf(false) }
    var statusLine by remember { mutableStateOf<String?>(null) }
    var elapsedSec by remember { mutableStateOf(0L) }
    var session by remember { mutableStateOf<MeetingSession?>(null) }
    val sessionHolder = remember {
        object { var current: MeetingSession? = null }
    }
    val notes by MeetingNotesStore.notes.collectAsStateWithLifecycle()

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            statusLine = "Microphone ready — tap Start meeting."
        } else {
            statusLine = "Microphone permission denied — meeting notes " +
                "cannot record without it."
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { MeetingNotesStore.hydrate(context) }
    }
    LaunchedEffect(recording) {
        if (recording) {
            val start = System.currentTimeMillis()
            while (recording) {
                elapsedSec = (System.currentTimeMillis() - start) / 1000
                delay(500)
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            sessionHolder.current?.stop()
            sessionHolder.current = null
        }
    }

    EcoCard {
        Column {
            CardHeader(
                "Meeting notes",
                "You start it, REC stays visible, transcript builds live.",
                if (recording) "RECORDING" else "LIVE",
                true,
            )
            Spacer(Modifier.height(10.dp))
            if (recording) {
                val pulse by rememberInfiniteTransition(label = "rec")
                    .animateFloat(
                        initialValue = 0.35f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(700),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "recPulse",
                    )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(11.dp).clip(CircleShape)
                            .background(Color(0xFFFF3B30).copy(alpha = pulse)),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "REC  ${elapsedSec / 60}:${(elapsedSec % 60).toString().padStart(2, '0')}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color(0xFFFF6B61),
                    )
                    Spacer(Modifier.width(10.dp))
                    EcoBody(
                        if (audioOn) {
                            "Audio file + transcript"
                        } else {
                            "Transcript only (mic busy on this phone)"
                        },
                        dim = true,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 72.dp, max = 180.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(LiquidGlass.Ink.copy(alpha = 0.045f))
                        .padding(12.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    EcoBody(
                        listOf(transcript, partial)
                            .filter { it.isNotBlank() }
                            .joinToString("\n")
                            .ifBlank { "Listening… bolna shuru karo." },
                    )
                }
                Spacer(Modifier.height(10.dp))
                EcoPrimaryButton("Stop & save notes") {
                    val current = session
                    sessionHolder.current = null
                    recording = false
                    if (current != null) {
                        val (finalTranscript, audioPath, duration) = current.stop()
                        session = null
                        statusLine = "Saving…"
                        scope.launch {
                            val (summary, summaryNote) =
                                MeetingSummarizer.summarize(context, finalTranscript)
                            val note = MeetingNote(
                                id = UUID.randomUUID().toString(),
                                title = "Meeting — " +
                                    java.text.SimpleDateFormat(
                                        "d MMM, h:mm a", java.util.Locale.US,
                                    ).format(current.startedAtMs),
                                startedAtMs = current.startedAtMs,
                                durationMs = duration,
                                transcript = finalTranscript,
                                summary = summary,
                                audioPath = audioPath,
                            )
                            withContext(Dispatchers.IO) {
                                MeetingNotesStore.save(context, note)
                            }
                            statusLine = when {
                                finalTranscript.isBlank() ->
                                    "Saved, but transcript khaali raha — " +
                                        "awaaz saaf nahi aayi."
                                summary != null ->
                                    "Saved with summary + action items."
                                else -> summaryNote
                                    ?: "Saved (transcript only)."
                            }
                            transcript = ""
                            partial = ""
                        }
                    }
                }
            } else {
                EcoBody(
                    "Live transcript on this phone; summary + action items " +
                        "use your brain key. Without a key, notes save as " +
                        "transcript-only — labelled, never faked.",
                )
                Spacer(Modifier.height(10.dp))
                EcoPrimaryButton("Start meeting") {
                    val hasMic = androidx.core.content.ContextCompat
                        .checkSelfPermission(
                            context, Manifest.permission.RECORD_AUDIO,
                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (!hasMic) {
                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        val newSession = MeetingSession(context) { t, p, audio ->
                            transcript = t
                            partial = p
                            audioOn = audio
                        }
                        val error = newSession.start()
                        if (error != null) {
                            statusLine = error
                        } else {
                            session = newSession
                            sessionHolder.current = newSession
                            transcript = ""
                            partial = ""
                            elapsedSec = 0
                            recording = true
                            statusLine = null
                        }
                    }
                }
            }
            statusLine?.let {
                Spacer(Modifier.height(8.dp))
                EcoBody(it, dim = true)
            }
            if (notes.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "SAVED MEETINGS",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.8.sp,
                        fontSize = 10.sp,
                    ),
                    color = LiquidGlass.InkFaint,
                )
                notes.take(5).forEach { note ->
                  androidx.compose.runtime.key(note.id) {
                    var expanded by remember { mutableStateOf(false) }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(LiquidGlass.Ink.copy(alpha = 0.045f))
                            .border(
                                1.dp,
                                LiquidGlass.Ink.copy(alpha = 0.07f),
                                RoundedCornerShape(14.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(
                                    Modifier.weight(1f)
                                        .clickable { expanded = !expanded },
                                ) {
                                    EcoTitle(note.title)
                                    EcoBody(
                                        note.dateLine() + " · " +
                                            if (note.summary != null) {
                                                "summary + actions"
                                            } else {
                                                "transcript only"
                                            } +
                                            if (note.audioPath != null) {
                                                " · audio saved"
                                            } else {
                                                ""
                                            },
                                        dim = true,
                                    )
                                }
                                Icon(
                                    Icons.Outlined.Share,
                                    contentDescription = "Share meeting notes",
                                    tint = LiquidGlass.InkDim,
                                    modifier = Modifier.size(19.dp)
                                        .clickable {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_SEND,
                                                    ).apply {
                                                        type = "text/plain"
                                                        putExtra(
                                                            Intent.EXTRA_SUBJECT,
                                                            note.title,
                                                        )
                                                        putExtra(
                                                            Intent.EXTRA_TEXT,
                                                            note.shareText(),
                                                        )
                                                        addFlags(
                                                            Intent.FLAG_ACTIVITY_NEW_TASK,
                                                        )
                                                    }.let {
                                                        Intent.createChooser(
                                                            it, "Share meeting notes",
                                                        ).addFlags(
                                                            Intent.FLAG_ACTIVITY_NEW_TASK,
                                                        )
                                                    },
                                                )
                                            }
                                        },
                                )
                                Spacer(Modifier.width(12.dp))
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = "Delete meeting notes",
                                    tint = LiquidGlass.InkDim,
                                    modifier = Modifier.size(19.dp)
                                        .clickable {
                                            scope.launch {
                                                withContext(Dispatchers.IO) {
                                                    MeetingNotesStore.delete(
                                                        context, note.id,
                                                    )
                                                }
                                            }
                                        },
                                )
                            }
                            AnimatedVisibility(
                                visible = expanded,
                                enter = fadeIn(),
                                exit = fadeOut(),
                            ) {
                                Column {
                                    Spacer(Modifier.height(8.dp))
                                    EcoBody(
                                        note.summary
                                            ?: note.transcript.ifBlank {
                                                "(empty transcript)"
                                            },
                                    )
                                }
                            }
                        }
                    }
                  }
                }
            }
        }
    }
}

// ── Tasks checklist ──────────────────────────────────────────────────────

@Composable
internal fun TasksCard() {
    val context = LocalContext.current
    val tasks by EcosystemStore.tasks.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { EcosystemStore.hydrate(context) }
    }
    val open = tasks.filter { !it.isCompleted }
    val done = tasks.filter { it.isCompleted }
    EcoCard {
        Column {
            CardHeader(
                "Iris ke kaam",
                "${open.size} open · ${done.size} done — tap ✓ to complete.",
                "LIVE",
                true,
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    EcoTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = "Naya kaam likho…",
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(LiquidGlass.Ink)
                        .clickable {
                            if (input.isNotBlank()) {
                                EcosystemStore.addTask(context, "", input)
                                input = ""
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Add,
                        contentDescription = "Add task",
                        tint = Color.Black,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            if (tasks.isEmpty()) {
                Spacer(Modifier.height(10.dp))
                EcoBody("No tasks yet. Add one above — it shows in your briefing.")
            }
            (open + done).take(12).forEach { task ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(24.dp)
                            .clip(CircleShape)
                            .background(
                                if (task.isCompleted) {
                                    Color(0xFF2FD68F)
                                } else {
                                    Color.Transparent
                                },
                            )
                            .border(
                                1.5.dp,
                                if (task.isCompleted) {
                                    Color(0xFF2FD68F)
                                } else {
                                    LiquidGlass.InkFaint
                                },
                                CircleShape,
                            )
                            .clickable {
                                EcosystemStore.setTaskCompleted(
                                    context, task.id, !task.isCompleted,
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (task.isCompleted) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = "Completed",
                                tint = Color.Black,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(11.dp))
                    Text(
                        task.title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            textDecoration = if (task.isCompleted) {
                                TextDecoration.LineThrough
                            } else {
                                null
                            },
                        ),
                        color = if (task.isCompleted) {
                            LiquidGlass.InkFaint
                        } else {
                            LiquidGlass.Ink
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete task",
                        tint = LiquidGlass.InkFaint,
                        modifier = Modifier.size(18.dp)
                            .clickable {
                                EcosystemStore.deleteTask(context, task.id)
                            },
                    )
                }
            }
        }
    }
}

// ── Long-term memory ─────────────────────────────────────────────────────

@Composable
internal fun MemoryCard(onOpenMemory: () -> Unit) {
    val context = LocalContext.current
    var rows by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var total by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val profile = runCatching { UserProfileStore(context).load() }
                .getOrNull()
            val entries = runCatching {
                EncryptedMemoryService(memoryStore(context)).allEntries()
            }.getOrDefault(emptyList())
            val facts = entries.filter {
                it.type == MemoryType.USER || it.type == MemoryType.FEEDBACK ||
                    it.type == MemoryType.STYLE
            }.sortedByDescending { it.freshestAtEpochMs }
            total = facts.size
            val out = mutableListOf<Pair<String, String>>()
            profile?.name?.takeIf { it.isNotBlank() }?.let {
                out += "Name" to it
            }
            HudKeys(context).youtubeChannel()?.let {
                out += "YouTube channel" to it
            }
            facts.take(10).forEach { entry ->
                val label = when {
                    entry.subject.isNotBlank() ->
                        entry.subject.replaceFirstChar { c -> c.uppercase() }
                    entry.type == MemoryType.FEEDBACK -> "Preference"
                    entry.type == MemoryType.STYLE -> "Voice / style"
                    else -> "Fact"
                }
                out += label to entry.text
            }
            rows = out
        }
    }
    EcoCard {
        Column {
            CardHeader(
                "Saved facts",
                "From Iris's real memory store on this phone.",
                if (total > 0) "$total SAVED" else "EMPTY",
                total > 0,
            )
            Spacer(Modifier.height(10.dp))
            if (rows.isEmpty()) {
                EcoBody(
                    "Nothing saved yet. Tell Iris a fact — \"yaad rakho, " +
                        "mera channel … hai\" — and it will appear here " +
                        "with a SAVED tag. Nothing is invented for this list.",
                )
            } else {
                rows.forEach { (label, value) ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                label.uppercase(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.7.sp,
                                    fontSize = 10.sp,
                                ),
                                color = LiquidGlass.InkFaint,
                            )
                            EcoBody(value)
                        }
                        Spacer(Modifier.width(8.dp))
                        EcoStatusPill("SAVED", ready = true)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EcoButton("Open full Memory") { onOpenMemory() }
        }
    }
}

// ── Voice guardian / wake word / calls ───────────────────────────────────

@Composable
internal fun VoiceCallCard(
    guardianOn: Boolean,
    guardianEnrolled: Boolean,
    wakeWordOn: Boolean,
    onOpenVoiceGuardian: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenCallControl: () -> Unit,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }
    EcoCard {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    EcoTitle("Sirf meri awaaz suno")
                    EcoBody(
                        when {
                            guardianOn ->
                                "Owner-only ON — bade commands sirf tumhari " +
                                    "awaaz par chalenge."
                            guardianEnrolled ->
                                "Voice enrolled hai. ON karne par bade " +
                                    "commands sirf tumhari awaaz par chalenge."
                            else ->
                                "Pehle apni awaaz enrol karo, phir ye ON hoga."
                        },
                        dim = true,
                    )
                }
                Spacer(Modifier.width(10.dp))
                AuraSwitch(
                    checked = guardianOn,
                    onCheckedChange = { on ->
                        if (on && !guardianEnrolled) {
                            note = "Pehle enrol karo — Voice Guardian " +
                                "screen khol raha hoon."
                            onOpenVoiceGuardian()
                        } else {
                            VoiceGuardianStore.create(context).enabled = on
                            note = if (on) {
                                "Owner-only ON ho gaya."
                            } else {
                                "Owner-only band kar diya."
                            }
                            onChanged()
                        }
                    },
                    showStateLabel = true,
                )
            }
            note?.let {
                Spacer(Modifier.height(6.dp))
                EcoBody(it, dim = true)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EcoButton(
                    if (guardianEnrolled) "Re-enrol voice" else "Enrol my voice",
                ) { onOpenVoiceGuardian() }
                EcoButton("Wake word: ${if (wakeWordOn) "ON" else "OFF"}") {
                    onOpenVoiceSettings()
                }
            }
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(LiquidGlass.Ink.copy(alpha = 0.07f)),
            )
            Spacer(Modifier.height(12.dp))
            CardHeader(
                "Call handling",
                "Incoming call announce + answer/cut by voice.",
                "PARTIAL",
                true,
            )
            Spacer(Modifier.height(8.dp))
            EcoBody(
                "Real today: Iris announces incoming calls and can answer " +
                    "or cut them on your voice command. NOT built: Iris " +
                    "answering calls on your behalf and talking to the " +
                    "caller — that needs carrier/telephony access Android " +
                    "does not give apps, so it is labelled, not faked.",
            )
            Spacer(Modifier.height(10.dp))
            EcoButton("Call control settings") { onOpenCallControl() }
        }
    }
}
