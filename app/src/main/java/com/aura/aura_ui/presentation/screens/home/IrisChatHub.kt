package com.aura.aura_ui.presentation.screens.home

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.provider.OpenableColumns
import android.speech.RecognizerIntent
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.ScreenShare
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material.icons.outlined.WavingHand
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.aura.aura_ui.R
import com.aura.aura_ui.agent.conversation.BrainChat
import com.aura.aura_ui.agent.conversation.BrainChatTurn
import com.aura.aura_ui.agent.conversation.Persona
import com.aura.aura_ui.agent.conversation.PersonaOwner
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.presentation.components.AuraLogoAvatar
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.presentation.components.drawCatChibi
import com.aura.aura_ui.presentation.components.drawOrbReactionFace
import com.aura.aura_ui.presentation.components.IrisOrbCharacter
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.presentation.components.FlowCaption
import com.aura.aura_ui.presentation.components.IrisPod
import com.aura.aura_ui.presentation.components.IrisStateDeck
import com.aura.aura_ui.presentation.components.PodGlowPrefs
import com.aura.aura_ui.presentation.components.PodLiveState
import com.aura.aura_ui.presentation.components.PodMode
import com.aura.aura_ui.presentation.components.PodSfx
import com.aura.aura_ui.presentation.components.PodTool
import com.aura.aura_ui.presentation.components.PodVoicePhase
import com.aura.aura_ui.presentation.components.podIsExpanded
import com.aura.aura_ui.presentation.components.podLiveState
import com.aura.aura_ui.presentation.components.podThinkingStep
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.frostedGlass
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.videoedit.VideoEditActivity
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// ============================================================================
// CHAT HUB (v26) — tapping the IRIS pill on Home opens this full page:
// one place for chat, photos, files, voice notes and video edit, in
// Iris's own dark liquid-glass language. Replies come from the user's
// own configured brain (BrainChat) with the saved Professional/Ruby
// persona; no key = an honest message, never a fake reply. History is
// kept on the phone only (SharedPreferences JSON, last 200 messages);
// attachments are copied into filesDir/chat_hub so they survive.
// ============================================================================

internal enum class ChatKind { TEXT, IMAGE, FILE, VOICE, VIDEO }

internal data class ChatMsg(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val kind: ChatKind = ChatKind.TEXT,
    val path: String? = null,
    val name: String? = null,
    val ts: Long = System.currentTimeMillis(),
    val durationMs: Long = 0,
)

internal data class ChatThread(
    val id: String,
    val title: String,
    val ts: Long,
    val main: Boolean = false,
)

/** Title for a side chat from its first user message. */
internal fun chatThreadTitle(firstUserText: String): String {
    val clean = firstUserText.trim().replace(Regex("\\s+"), " ")
    return when {
        clean.isBlank() -> "New chat"
        clean.length <= 42 -> clean
        else -> clean.take(42).trimEnd() + "…"
    }
}

/** Drawer search: filter chats by title (blank query = all). */
internal fun filterChatThreads(
    threads: List<ChatThread>,
    query: String,
): List<ChatThread> {
    val q = query.trim()
    if (q.isBlank()) return threads
    return threads.filter { it.title.contains(q, ignoreCase = true) }
}

/**
 * Dashed choice buttons: numbered options Iris offered in her last
 * reply ("1. ... 2. ..."), else the standard follow-ups.
 */
internal fun chatChoiceOptions(lastAssistantText: String?): List<String> {
    val numbered = lastAssistantText.orEmpty().lines().mapNotNull { line ->
        Regex("^\\s*(?:\\d+[.)]|[-•])\\s+(.{3,60})$").find(line)
            ?.groupValues?.get(1)?.trim()
    }.distinct().take(4)
    return if (numbered.size >= 2) numbered
    else listOf("Explain more", "Give an example", "Short mein batao")
}

internal object ChatHubStore {
    private const val PREFS = "iris_chat_hub"
    private const val KEY = "messages"
    private const val KEY_THREADS = "threads"
    private const val KEY_ACTIVE = "active_thread"
    const val MAIN_ID = "main"
    private const val MAX = 200

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun keyFor(threadId: String) =
        if (threadId == MAIN_ID) KEY else "messages_$threadId"

    fun load(context: Context): List<ChatMsg> = loadThread(context, MAIN_ID)

    fun loadThread(context: Context, threadId: String): List<ChatMsg> = runCatching {
        val raw = prefs(context).getString(keyFor(threadId), null)
            ?: return emptyList()
        val arr = JSONArray(raw)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            ChatMsg(
                id = o.optLong("id"),
                fromUser = o.optBoolean("user"),
                text = o.optString("text"),
                kind = runCatching { ChatKind.valueOf(o.optString("kind")) }
                    .getOrDefault(ChatKind.TEXT),
                path = o.optString("path").takeIf { it.isNotBlank() },
                name = o.optString("name").takeIf { it.isNotBlank() },
                ts = o.optLong("ts"),
                durationMs = o.optLong("dur"),
            )
        }
    }.getOrDefault(emptyList())

    fun save(context: Context, messages: List<ChatMsg>) =
        saveThread(context, MAIN_ID, messages)

    fun saveThread(context: Context, threadId: String, messages: List<ChatMsg>) {
        val arr = JSONArray()
        messages.takeLast(MAX).forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id).put("user", m.fromUser).put("text", m.text)
                    .put("kind", m.kind.name).put("path", m.path ?: "")
                    .put("name", m.name ?: "").put("ts", m.ts).put("dur", m.durationMs),
            )
        }
        prefs(context).edit().putString(keyFor(threadId), arr.toString()).apply()
    }

    /** Main chat first, then side chats newest-first. Migrates v32 data. */
    fun loadThreads(context: Context): List<ChatThread> {
        val raw = prefs(context).getString(KEY_THREADS, null)
        val side = runCatching {
            val arr = JSONArray(raw ?: "[]")
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id")
                if (id.isBlank() || id == MAIN_ID) null
                else ChatThread(id, o.optString("title", "New chat"), o.optLong("ts"))
            }
        }.getOrDefault(emptyList())
        val mainTs = loadThread(context, MAIN_ID).lastOrNull()?.ts ?: 0L
        return listOf(ChatThread(MAIN_ID, "Main chat", mainTs, main = true)) +
            side.sortedByDescending { it.ts }
    }

    fun saveThreads(context: Context, threads: List<ChatThread>) {
        val arr = JSONArray()
        threads.filter { !it.main }.forEach { t ->
            arr.put(JSONObject().put("id", t.id).put("title", t.title).put("ts", t.ts))
        }
        prefs(context).edit().putString(KEY_THREADS, arr.toString()).apply()
    }

    fun activeThread(context: Context): String =
        prefs(context).getString(KEY_ACTIVE, MAIN_ID) ?: MAIN_ID

    fun setActiveThread(context: Context, threadId: String) {
        prefs(context).edit().putString(KEY_ACTIVE, threadId).apply()
    }

    fun deleteThread(context: Context, threadId: String) {
        if (threadId == MAIN_ID) return
        prefs(context).edit().remove(keyFor(threadId)).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
        File(context.filesDir, "chat_hub").deleteRecursively()
    }
}

private fun chatDir(context: Context): File =
    File(context.filesDir, "chat_hub").apply { mkdirs() }

private fun displayName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) return c.getString(0) ?: "File" }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: "File"
}

/** Copy a picked item into chat storage so the bubble survives restarts. */
private suspend fun copyIntoChat(context: Context, uri: Uri, name: String): File? =
    withContext(Dispatchers.IO) {
        runCatching {
            val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80)
            val out = File(chatDir(context), "${System.currentTimeMillis()}_$safe")
            context.contentResolver.openInputStream(uri)?.use { input ->
                out.outputStream().use { input.copyTo(it) }
            } ?: return@runCatching null
            out
        }.getOrNull()
    }

private fun decodeSampled(path: String, maxPx: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()

private fun imageDataUrl(path: String): String? = runCatching {
    val bmp = decodeSampled(path, 1024) ?: return null
    val bytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
    "data:image/jpeg;base64," + Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
}.getOrNull()

private fun modeLabel(style: PersonaStyle): String = when (style) {
    PersonaStyle.PROFESSIONAL -> "Professional Mode"
    PersonaStyle.GF -> "Ruby Mode"
    PersonaStyle.BUTLER -> "Butler Mode"
    PersonaStyle.DARK -> "Dark Mode"
    PersonaStyle.DOST -> "Dost Mode"
    PersonaStyle.STANDARD -> "Online"
}

@Composable
fun IrisChatHubScreen(
    onBack: () -> Unit,
    onOpenMemory: () -> Unit = {},
    onOpenIdeas: () -> Unit = {},
    onOpenTasks: () -> Unit = {},
    onOpenApps: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // v33 chat page: main chat + side chats, stored on the phone.
    var threads by remember { mutableStateOf(ChatHubStore.loadThreads(context)) }
    var activeThreadId by remember {
        mutableStateOf(
            ChatHubStore.activeThread(context)
                .takeIf { id -> threads.any { it.id == id } }
                ?: ChatHubStore.MAIN_ID,
        )
    }
    var messages by remember {
        mutableStateOf(ChatHubStore.loadThread(context, activeThreadId))
    }
    var drawerOpen by remember { mutableStateOf(false) }
    var drawerQuery by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<ChatThread?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ChatThread?>(null) }
    var input by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var showAttach by remember { mutableStateOf(false) }
    var showClear by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showProfile by remember { mutableStateOf(false) }
    // v30 Iris Pod: compact pill <-> Ask/Tools/Vision/Voice card <-> orb.
    var podMode by remember { mutableStateOf(PodMode.COMPACT) }
    var podSpeaking by remember { mutableStateOf(false) }
    var podReplyingTo by remember { mutableStateOf("") }
    var podToast by remember { mutableStateOf("") }
    var podToastNonce by remember { mutableIntStateOf(0) }
    var podSpeakGen by remember { mutableIntStateOf(0) }
    val podTts = remember { com.aura.aura_ui.audio.AuraTTSManager(context) }
    val voiceControls by com.aura.aura_ui.services.VoiceSessionControls.state.collectAsState()
    val glowIntensity = remember { PodGlowPrefs.get(context) }
    // v31 Iris Live: deck SFX toggle, screen-share session, annotate,
    // spoken-reply text for the typewriter, thinking-step progress.
    var podSfxOn by remember { mutableStateOf(PodSfx.isEnabled(context)) }
    // v33: the share frame follows the explicit ScreenShareSession, NOT
    // the Screen Vision permission switch (defaults ON — keying the
    // frame off it showed a stuck green frame on every Chat entry).
    val screenShareOn by com.aura.aura_ui.overlay.ScreenShareSession
        .active.collectAsState()
    val shareFrameShowing by com.aura.aura_ui.overlay.ScreenShareSession
        .frameShowing.collectAsState()
    val screenSinceMs by com.aura.aura_ui.overlay.ScreenShareSession
        .startedAtMs.collectAsState()
    var screenElapsedSec by remember { mutableStateOf(0L) }
    var annotateOn by remember { mutableStateOf(false) }
    var podReplyText by remember { mutableStateOf("") }
    var thinkingSinceMs by remember { mutableStateOf(0L) }
    fun podShowToast(text: String) {
        podToast = text
        podToastNonce++
    }
    // Screen Share LIVE REC timer: real elapsed since the session
    // started. This effect never shows/hides the frame — the session
    // owns it, so entering Chat can no longer summon a stuck frame.
    LaunchedEffect(screenShareOn, screenSinceMs) {
        if (screenShareOn && screenSinceMs > 0L) {
            while (true) {
                screenElapsedSec =
                    (System.currentTimeMillis() - screenSinceMs) / 1000L
                delay(500)
            }
        } else {
            screenElapsedSec = 0L
        }
    }
    LaunchedEffect(thinking) {
        if (thinking) thinkingSinceMs = System.currentTimeMillis()
    }
    val liveCaption by VoiceStatusRegistry.caption.collectAsState()
    val voiceStatus by VoiceStatusRegistry.status.collectAsState()
    val voiceLevel = VoiceStatusRegistry.audioLevel.collectAsState()
    var recording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    var playingId by remember { mutableStateOf<Long?>(null) }
    val listState = rememberLazyListState()
    val style = remember { VoicePreferences.personaStyle(context) }
    val recorderRef = remember { arrayOfNulls<MediaRecorder>(1) }
    val recordFileRef = remember { arrayOfNulls<File>(1) }
    val playerRef = remember { arrayOfNulls<MediaPlayer>(1) }
    var cameraFile by remember { mutableStateOf<File?>(null) }

    fun persist(next: List<ChatMsg>) {
        messages = next
        ChatHubStore.saveThread(context, activeThreadId, next)
        val now = next.lastOrNull()?.ts ?: System.currentTimeMillis()
        threads = threads.map { t ->
            if (t.id != activeThreadId) t
            else t.copy(
                ts = now,
                title = if (!t.main && (t.title == "New chat" || t.title.isBlank())) {
                    chatThreadTitle(next.firstOrNull { it.fromUser }?.text.orEmpty())
                } else {
                    t.title
                },
            )
        }
        ChatHubStore.saveThreads(context, threads)
        // Funny chat -> dance reaction, love chat -> heart-eyes
        // close-up reaction in the Orb (v27).
        next.lastOrNull()?.text?.let {
            com.aura.aura_ui.presentation.components.OrbReaction.triggerFromChat(it)
        }
    }

    fun append(msg: ChatMsg): List<ChatMsg> {
        val next = messages + msg
        persist(next)
        return next
    }

    fun switchThread(threadId: String) {
        if (threadId == activeThreadId) {
            drawerOpen = false
            return
        }
        activeThreadId = threadId
        ChatHubStore.setActiveThread(context, threadId)
        messages = ChatHubStore.loadThread(context, threadId)
        input = ""
        podMode = PodMode.COMPACT
        drawerOpen = false
        drawerQuery = ""
    }

    fun newSideChat() {
        val id = "side_${System.currentTimeMillis()}"
        val thread = ChatThread(id, "New chat", System.currentTimeMillis())
        threads = listOf(threads.first()) + listOf(thread) +
            threads.drop(1)
        ChatHubStore.saveThreads(context, threads)
        switchThread(id)
    }

    fun historyOf(list: List<ChatMsg>): List<BrainChatTurn> = list
        .filter { it.kind == ChatKind.TEXT && it.text.isNotBlank() }
        .map { BrainChatTurn(if (it.fromUser) "user" else "assistant", it.text) }

    // v28 Think Deeper (Explore toggle): longer step-by-step reasoning.
    fun thinkDeeperInstruction(): String {
        val on = runCatching {
            context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
                .getBoolean("think_deeper", false)
        }.getOrDefault(false)
        return if (on) {
            "\n\nThink Deeper is ON: for hard questions, reason step by step " +
                "internally, check alternatives, then give a clear structured " +
                "answer with the reasoning summary. For simple chat, stay natural."
        } else {
            ""
        }
    }

    // v28 custom persona (Explore): style only; safety/honesty rules stay.
    fun customPersonaInstruction(): String {
        val prefs = runCatching {
            context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
        }.getOrNull() ?: return ""
        val name = prefs.getString("custom_persona_name", "")?.trim().orEmpty()
        val text = prefs.getString("custom_persona_text", "")?.trim().orEmpty()
        if (text.isBlank()) return ""
        return "\n\nCustom persona" +
            (if (name.isNotBlank()) " \"$name\"" else "") +
            " style requested by the user: " + text.take(600) +
            "\nApply this style only where it does not conflict with the " +
            "persona, safety and honesty rules above."
    }

    fun systemPrompt(): String =
        Persona.text(
            PersonaOwner.get(context),
            style = style,
            assistantName = com.aura.aura_ui.personal.AssistantIdentity.current(context),
        ) + "\n\n" + VoicePreferences.promptInstruction(context) +
            "\n\nThis is a typed text chat inside the Iris app, not a voice call. " +
            "Write naturally for reading; short paragraphs are fine. The user can also " +
            "send photos, files and voice notes here, and open the video editor from here. " +
            "If the user uses abusive or foul language, stay completely calm, never " +
            "abuse back, and gently ask them to speak respectfully while still helping." +
            thinkDeeperInstruction() + customPersonaInstruction()

    fun noBrainReply(): String = when (style) {
        PersonaStyle.GF ->
            "Babu, abhi mera brain connected nahi hai, isliye main sach mein jawab nahi de " +
                "pa rahi. Agent tab → Brain mein apni API key daal do, phir main yahin " +
                "tumse dil se baat karungi. Photo aur file bhej sakte ho, woh yahin rahenge."
        else ->
            "Boss, my brain is not connected yet, so I cannot honestly reply. Add your " +
                "API key in Agent → Brain, then I will answer right here. Photos and " +
                "files you send stay saved in this chat."
    }

    fun askBrain(userText: String, imagePath: String? = null, base: List<ChatMsg>, onReply: ((String) -> Unit)? = null) {
        thinking = true
        scope.launch {
            val brain = withContext(Dispatchers.IO) { BrainChat.resolve(context) }
            val reply = if (brain == null) {
                noBrainReply()
            } else {
                val dataUrl = imagePath?.let { withContext(Dispatchers.IO) { imageDataUrl(it) } }
                BrainChat.completeConversation(
                    brain = brain,
                    systemPrompt = systemPrompt(),
                    history = historyOf(base.dropLast(1)),
                    userText = userText,
                    imageDataUrl = dataUrl,
                ) ?: if (imagePath != null) {
                    "Boss, photo mil gayi, lekin chuna hua model photo nahi padh paya — " +
                        "shayad ye vision model nahi hai, ya key ka quota khatam hai. " +
                        "Agent → Brain mein vision wala model chuno, phir photo phir bhejo."
                } else {
                    "Boss, brain se jawab nahi aaya — network ya key/model ki dikkat ho " +
                        "sakti hai. Agent → Brain mein model aur key check karke phir bhejo."
                }
            }
            thinking = false
            persist(messages + ChatMsg(System.nanoTime(), false, reply))
            onReply?.invoke(reply)
        }
    }

    fun sendText() {
        val text = input.trim()
        if (text.isEmpty() || thinking) return
        input = ""
        val next = append(ChatMsg(System.nanoTime(), true, text))
        askBrain(text, base = next)
    }

    // v30 pod send: real brain chat, then the reply is spoken for real
    // (AuraTTSManager chain) while the pod shows Speaking; interrupt stops it.
    fun speakPodReply(reply: String) {
        val gen = ++podSpeakGen
        podSpeaking = true
        podReplyText = reply
        val voiceId = context
            .getSharedPreferences("aura_voice_settings", Context.MODE_PRIVATE)
            .getString("selected_voice_id", null) ?: "en-US-AriaNeural"
        runCatching {
            podTts.speak(
                reply.take(900), voiceId, bypassAutoSpeak = true,
                onOutcome = { spoken, _ ->
                    if (!spoken && gen == podSpeakGen) {
                        podSpeaking = false
                        if (podMode == PodMode.VOICE) podMode = PodMode.COMPACT
                    }
                },
                onComplete = {
                    if (gen == podSpeakGen) {
                        podSpeaking = false
                        if (podMode == PodMode.VOICE) podMode = PodMode.COMPACT
                    }
                },
            )
        }.onFailure {
            podSpeaking = false
            if (podMode == PodMode.VOICE) podMode = PodMode.COMPACT
        }
    }

    fun sendPodText(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || thinking) return
        podReplyingTo = clean
        val next = append(ChatMsg(System.nanoTime(), true, clean))
        askBrain(clean, base = next) { reply -> speakPodReply(reply) }
    }

    val dictationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val spoken = result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            podMode = PodMode.VOICE
            sendPodText(spoken)
        }
    }

    // ── v31 Iris Live state actions (deck + pod share these) ─────────
    fun startLiveVoice() {
        if (android.provider.Settings.canDrawOverlays(context)) {
            com.aura.aura_ui.overlay.AuraOverlayService
                .showAndListen(context, "chat_hub_pod")
        } else {
            // No overlay permission: honest toast + real dictation
            // fallback (spoken text is sent to the brain and answered).
            podShowToast("Overlay permission off — using dictation instead")
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                VoicePreferences.sttLanguageTag(context)?.let {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, it)
                }
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Bolo, main sun rahi hoon")
            }
            runCatching { dictationLauncher.launch(intent) }.onFailure {
                podShowToast("No speech recognizer on this phone")
                podMode = PodMode.COMPACT
            }
        }
    }

    fun startScreenShare() {
        val framed = com.aura.aura_ui.overlay.ScreenShareSession.start(context)
        podShowToast(
            if (framed) {
                "Screen Share on — green frame shows Iris can see"
            } else {
                "Screen Vision on — banking/password screens stay private"
            },
        )
    }

    fun stopScreenShare() {
        com.aura.aura_ui.overlay.ScreenShareSession.stop(context)
        annotateOn = false
        podMode = PodMode.COMPACT
    }

    fun toggleAnnotate() {
        if (annotateOn) {
            com.aura.aura_ui.overlay.AnnotateOverlay.hide(context)
            annotateOn = false
        } else {
            val shown = com.aura.aura_ui.overlay.AnnotateOverlay.show(context) {
                annotateOn = false
            }
            if (shown) {
                annotateOn = true
                podShowToast("Annotate on — screen par ungli se draw karo, Done dabao")
            } else {
                podShowToast("Annotate ke liye overlay permission chahiye")
            }
        }
    }

    /** Deck tap: switch the pod to that state for real. */
    fun deckStateAction(state: PodLiveState) {
        PodSfx.play(context, PodSfx.Kind.STATE)
        when (state) {
            PodLiveState.IDLE -> podMode = PodMode.COMPACT
            PodLiveState.LISTENING -> {
                com.aura.aura_ui.services.VoiceSessionControls.setMuted(false)
                podMode = PodMode.VOICE
                startLiveVoice()
            }
            PodLiveState.THINKING -> {
                if (thinking || voiceStatus == AuraStatus.Thinking) {
                    podMode = PodMode.VOICE
                } else {
                    // Honest: thinking only happens while Iris works.
                    podShowToast("Thinking tab aayega jab Iris kaam karegi — kuch bhejo")
                    podMode = PodMode.ASK
                }
            }
            PodLiveState.SPEAKING -> {
                if (podSpeaking || voiceStatus == AuraStatus.Speaking) {
                    podMode = PodMode.VOICE
                } else {
                    podShowToast("Abhi Iris bol nahi rahi — kuch poochho, jawab bolegi")
                    podMode = PodMode.ASK
                }
            }
            PodLiveState.PAUSE -> {
                com.aura.aura_ui.services.VoiceSessionControls.setMuted(true)
                podMode = PodMode.VOICE
            }
            PodLiveState.SCREEN -> {
                startScreenShare()
                podMode = PodMode.SCREEN
            }
            PodLiveState.CAMERA -> podMode = PodMode.CAMERA
        }
    }

    fun sendImage(file: File, caption: String) {
        val text = caption.ifBlank { "Is photo mein kya hai? Dhyaan se dekho aur batao." }
        val next = append(
            ChatMsg(System.nanoTime(), true, caption, ChatKind.IMAGE, file.absolutePath, file.name),
        )
        askBrain(text, imagePath = file.absolutePath, base = next)
    }

    fun sendVideo(uri: Uri, name: String) {
        append(
            ChatMsg(
                System.nanoTime(), true,
                "Video edit ke liye bheja hai — editor khul raha hai.",
                ChatKind.VIDEO, uri.toString(), name,
            ),
        )
        VideoEditActivity.open(context, uri)
    }

    fun handlePicked(uri: Uri) {
        val name = displayName(context, uri)
        val mime = context.contentResolver.getType(uri).orEmpty()
        scope.launch {
            when {
                mime.startsWith("video/") -> sendVideo(uri, name)
                mime.startsWith("image/") -> {
                    val file = copyIntoChat(context, uri, name)
                    if (file != null) {
                        val caption = input.trim(); input = ""
                        sendImage(file, caption)
                    } else {
                        append(ChatMsg(System.nanoTime(), false,
                            "Boss, photo copy nahi ho payi — phir se chun kar bhejo."))
                    }
                }
                else -> {
                    val file = copyIntoChat(context, uri, name)
                    if (file == null) {
                        append(ChatMsg(System.nanoTime(), false,
                            "Boss, file copy nahi ho payi — phir se chun kar bhejo."))
                        return@launch
                    }
                    val next = append(
                        ChatMsg(System.nanoTime(), true, input.trim(), ChatKind.FILE,
                            file.absolutePath, name),
                    )
                    input = ""
                    val textLike = mime.startsWith("text/") ||
                        name.substringAfterLast('.', "").lowercase() in
                        setOf("txt", "md", "json", "csv", "log", "xml")
                    if (textLike) {
                        val content = withContext(Dispatchers.IO) {
                            runCatching { file.readText().take(8000) }.getOrDefault("")
                        }
                        askBrain(
                            "User ne file bheji hai: $name\n\nFile ka content:\n$content\n\n" +
                                "Is file ko padho, saar batao aur user ke sawaal ka jawab do.",
                            base = next,
                        )
                    } else {
                        persist(messages + ChatMsg(System.nanoTime(), false,
                            "Boss, file mil gayi: $name. Is type ki file ka content main " +
                                "abhi seedha nahi padh sakti — text wali file (txt, md, " +
                                "json, csv) bhejoge to padh kar jawab dungi."))
                    }
                }
            }
        }
    }

    // ── Launchers ────────────────────────────────────────────────────────
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { ok ->
        val file = cameraFile
        if (ok && file != null && file.length() > 0) {
            val caption = input.trim(); input = ""
            sendImage(file, caption)
        }
    }
    val photoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri -> if (uri != null) handlePicked(uri) }
    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) handlePicked(uri) }
    val videoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) sendVideo(uri, displayName(context, uri)) }
    // v31 Camera Vision pod: real CAMERA permission request.
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            podShowToast("Camera permission off — Settings se ON karo")
        }
    }
    fun launchCamera() {
        val file = File(chatDir(context), "photo_${System.currentTimeMillis()}.jpg")
        cameraFile = file
        runCatching {
            val uri = FileProvider.getUriForFile(
                context, "${context.packageName}.fileprovider", file,
            )
            cameraLauncher.launch(uri)
        }.onFailure {
            append(ChatMsg(System.nanoTime(), false,
                "Boss, camera khul nahi paya — Photo library se photo bhej do."))
        }
    }

    fun startRecording() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            append(ChatMsg(System.nanoTime(), false,
                "Boss, voice note ke liye microphone permission chahiye — " +
                    "Settings → Check Permissions se ON kar do."))
            return
        }
        runCatching {
            val file = File(chatDir(context), "voice_${System.currentTimeMillis()}.m4a")
            @Suppress("DEPRECATION")
            val recorder = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(file.absolutePath)
                prepare(); start()
            }
            recorderRef[0] = recorder
            recordFileRef[0] = file
            recordSeconds = 0
            recording = true
        }.onFailure {
            append(ChatMsg(System.nanoTime(), false,
                "Boss, recording shuru nahi ho payi — mic kisi aur app mein busy ho sakta hai."))
        }
    }

    fun stopRecording(send: Boolean) {
        val file = recordFileRef[0]
        runCatching { recorderRef[0]?.stop() }
        runCatching { recorderRef[0]?.release() }
        recorderRef[0] = null
        recording = false
        if (!send || file == null || file.length() == 0L) {
            file?.delete()
            return
        }
        append(
            ChatMsg(System.nanoTime(), true, "", ChatKind.VOICE, file.absolutePath,
                "Voice note", durationMs = recordSeconds * 1000L),
        )
        persist(messages + ChatMsg(System.nanoTime(), false,
            "Voice note mil gaya, Boss — upar tap karke sun sakte ho. Recorded note ke " +
                "shabd main abhi seedha nahi padh sakti; neeche mic dabakar bolo to main " +
                "likh kar jawab dungi."))
    }

    LaunchedEffect(recording) {
        while (recording) {
            delay(1000)
            recordSeconds++
            if (recordSeconds >= 300) stopRecording(send = true)
        }
    }
    // v30: overlay pod tool tiles that need an in-app picker hand off here
    // via a one-shot preference; consumed once, stale requests ignored.
    LaunchedEffect(Unit) {
        val prefs = context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
        val tool = prefs.getString("pod_pending_tool", null)
        val ts = prefs.getLong("pod_pending_tool_ts", 0L)
        if (tool != null) {
            prefs.edit().remove("pod_pending_tool").remove("pod_pending_tool_ts").apply()
            if (System.currentTimeMillis() - ts < 5 * 60 * 1000L) {
                delay(450)
                when (tool) {
                    "gallery" -> runCatching { photoLauncher.launch("image/*") }
                    "files" -> runCatching { fileLauncher.launch(arrayOf("*/*")) }
                    "voice_note" -> startRecording()
                    "video_edit" -> runCatching { videoLauncher.launch(arrayOf("video/*")) }
                    "camera" -> launchCamera()
                }
            }
        }
    }
    // Voice pod returns to compact when the real session has gone idle.
    LaunchedEffect(podMode, voiceStatus, thinking, podSpeaking) {
        if (podMode == PodMode.VOICE && !thinking && !podSpeaking &&
            voiceStatus == AuraStatus.Idle
        ) {
            delay(7000)
            if (podMode == PodMode.VOICE && !thinking && !podSpeaking &&
                VoiceStatusRegistry.status.value == AuraStatus.Idle
            ) {
                podMode = PodMode.COMPACT
            }
        }
    }
    LaunchedEffect(messages.size, thinking) {
        val target = messages.size + if (thinking) 1 else 0
        if (target > 0) listState.animateScrollToItem(target - 1)
    }
    DisposableEffect(Unit) {
        onDispose {
            runCatching { recorderRef[0]?.release() }
            runCatching { playerRef[0]?.release() }
            runCatching { podTts.stop() }
            runCatching { podTts.release() }
            // v33: leaving Chat (back / navigation) always clears the
            // share frame + annotate layer — no glow left behind on
            // other screens or apps.
            com.aura.aura_ui.overlay.ScreenShareSession.stop(context)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize().background(LiquidGlass.Bg)
            .statusBarsPadding()
            // v29 keyboard fix: IME and navigation-bar insets counted
            // ONCE (union). Before, imePadding() on the root plus
            // navigationBarsPadding() on the bar — with no explicit
            // windowSoftInputMode, vivo also panned the window — lifted
            // the whole UI: header under the status bar, pill floating
            // mid-screen over a black void (user screenshot).
            .windowInsetsPadding(
                WindowInsets.ime.union(WindowInsets.navigationBars),
            ),
    ) {
        // ── Header (marked layout): round search button left, the
        // living character Orb centre, round profile button right —
        // black minimal frosted liquid glass, Iris's own design.
        // The Orb's animation follows what Iris is really doing:
        // listening / thinking / speaking / working / searching / idle.
        val reactionKind by com.aura.aura_ui.presentation.components
            .OrbReaction.kind.collectAsState()

        val hubState = when {
            recording || voiceStatus == AuraStatus.Listening -> HubOrbState.LISTENING
            thinking || voiceStatus == AuraStatus.Thinking -> HubOrbState.THINKING
            playingId != null || voiceStatus == AuraStatus.Speaking -> HubOrbState.SPEAKING
            voiceStatus == AuraStatus.Acting || voiceStatus == AuraStatus.Verifying ->
                HubOrbState.WORKING
            showSearch && searchQuery.isNotBlank() -> HubOrbState.SEARCHING
            else -> HubOrbState.IDLE
        }
        // v33 chat page header: hamburger (drawer) left, Iris avatar +
        // name pill top centre, new side chat right. Back gesture /
        // drawer Home returns to Home.
        Box(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            CircleBtn(
                Icons.Outlined.Menu, "Open chats menu",
                modifier = Modifier.align(Alignment.CenterStart),
            ) { drawerOpen = true }
            Row(
                modifier = Modifier.align(Alignment.Center)
                    .liquidGlass(RoundedCornerShape(999.dp), strong = true)
                    .padding(start = 6.dp, end = 16.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    ChatCharacterOrb(state = hubState, reactionKind = reactionKind, compact = true)
                    Box(
                        Modifier.size(18.dp).clip(CircleShape)
                            .background(Color(0xFF141A2A))
                            .border(1.dp, Color(0x47FFFFFF), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            when (hubState) {
                                HubOrbState.LISTENING -> Icons.Outlined.Mic
                                HubOrbState.THINKING -> Icons.Outlined.Psychology
                                HubOrbState.SPEAKING -> Icons.Outlined.VolumeUp
                                HubOrbState.WORKING -> Icons.Outlined.Computer
                                HubOrbState.SEARCHING -> Icons.Outlined.Search
                                HubOrbState.IDLE -> Icons.Outlined.WavingHand
                            },
                            contentDescription = hubState.label,
                            tint = LiquidGlass.Ink,
                            modifier = Modifier.size(11.dp),
                        )
                    }
                }
                Column {
                    Text(
                        "Iris",
                        color = LiquidGlass.Ink, fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        com.aura.aura_ui.presentation.components
                            .reactionLabel(reactionKind)
                            ?: if (hubState == HubOrbState.IDLE) {
                                modeLabel(style)
                            } else {
                                hubState.label
                            },
                        color = LiquidGlass.InkFaint, fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
            CircleBtn(
                Icons.Outlined.EditNote, "New side chat",
                modifier = Modifier.align(Alignment.CenterEnd),
            ) { newSideChat() }
        }

        // v32: Quick State Deck removed (Gyan: "Pehle jaisa krdena,
        // Gemini wala acha nahi laga") — Chat Hub is back to the
        // pre-v31 look: header + centre character + round message/flow
        // bar. Voice/pod functions stay on the bar (+ tools, mic,
        // camera, Ask Iris) exactly as before.

        // ── In-chat search ───────────────────────────────────────────────
        if (showSearch) {
            val matches = if (searchQuery.isBlank()) 0 else messages.count {
                it.text.contains(searchQuery, ignoreCase = true) ||
                    (it.name?.contains(searchQuery, ignoreCase = true) == true)
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .frostedGlass(RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, contentDescription = null,
                    tint = LiquidGlass.InkFaint, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { q ->
                        searchQuery = q
                        val idx = messages.indexOfFirst {
                            q.isNotBlank() && (it.text.contains(q, ignoreCase = true) ||
                                it.name?.contains(q, ignoreCase = true) == true)
                        }
                        if (idx >= 0) scope.launch { listState.animateScrollToItem(idx) }
                    },
                    modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                    textStyle = TextStyle(color = LiquidGlass.Ink, fontSize = 15.sp),
                    cursorBrush = SolidColor(LiquidGlass.AccentGreen),
                    singleLine = true,
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) {
                            Text("Search in chat", color = LiquidGlass.InkFaint, fontSize = 15.sp)
                        }
                        inner()
                    },
                )
                if (searchQuery.isNotBlank()) {
                    Text(
                        if (matches == 0) "No matches" else "$matches found",
                        color = LiquidGlass.InkFaint, fontSize = 12.sp,
                    )
                }
            }
        }

        // ── Messages ─────────────────────────────────────────────────────
        // v30: expanded pod dims the chat behind it (frosted scrim);
        // tapping outside the pod collapses it back to the compact pill.
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        val stageScale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (podIsExpanded(podMode)) 0.965f else 1f,
            animationSpec = androidx.compose.animation.core.tween(
                420,
                easing = com.aura.aura_ui.presentation.components.IrisMotion.SpringLift,
            ),
            label = "podStageScale",
        )
        val stageAlpha by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (podIsExpanded(podMode)) 0.45f else 1f,
            animationSpec = androidx.compose.animation.core.tween(
                420,
                easing = com.aura.aura_ui.presentation.components.IrisMotion.SpringLift,
            ),
            label = "podStageAlpha",
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize()
                // v31 stage: pod lifted → chat scale .965, blur 8,
                // opacity .45 (420ms spring-lift). Blur only this
                // bounded stage, never full-screen scrolling glass.
                .graphicsLayer {
                    scaleX = stageScale
                    scaleY = stageScale
                    alpha = stageAlpha
                }
                .then(
                    if (podIsExpanded(podMode) &&
                        android.os.Build.VERSION.SDK_INT >= 31
                    ) {
                        Modifier.blur(8.dp)
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (messages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AuraLogoAvatar(size = 64.dp)
                        Spacer(Modifier.height(14.dp))
                        Text("Chat with Iris", color = LiquidGlass.Ink, fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Message, photo, file or voice note — everything lives here.\n" +
                                "Tap + for camera, photos, files and video edit.",
                            color = LiquidGlass.InkFaint, fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 24.dp),
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                ChatBubble(
                    msg = msg,
                    playing = playingId == msg.id,
                    highlight = if (showSearch) searchQuery else "",
                    onPlayVoice = {
                        if (playingId == msg.id) {
                            runCatching { playerRef[0]?.stop() }
                            playingId = null
                        } else {
                            runCatching {
                                playerRef[0]?.release()
                                playerRef[0] = MediaPlayer().apply {
                                    setDataSource(msg.path)
                                    setOnCompletionListener { playingId = null }
                                    prepare(); start()
                                }
                                playingId = msg.id
                            }
                        }
                    },
                    onOpenVideo = {
                        msg.path?.let { VideoEditActivity.open(context, Uri.parse(it)) }
                    },
                )
            }
            if (thinking) {
                item {
                    Row(Modifier.fillMaxWidth()) {
                        Box(
                            Modifier.liquidGlass(RoundedCornerShape(20.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text("Iris is typing…", color = LiquidGlass.InkDim, fontSize = 13.sp)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(6.dp)) }
        }
        if (podIsExpanded(podMode)) {
            Box(
                modifier = Modifier.fillMaxSize()
                    .background(Color(0x8C05070F))
                    .clickable { podMode = PodMode.COMPACT },
            )
        }
        }

        // ── Attach menu ──────────────────────────────────────────────────
        if (showAttach) {
            Column(
                modifier = Modifier.padding(start = 14.dp, bottom = 8.dp)
                    .widthIn(min = 230.dp)
                    .animateContentSize(
                        animationSpec = androidx.compose.animation.core.tween(
                            420,
                            easing = com.aura.aura_ui.presentation.components
                                .IrisMotion.SpringLift,
                        ),
                    )
                    .frostedGlass(RoundedCornerShape(24.dp))
                    .padding(vertical = 6.dp),
            ) {
                AttachRow(Icons.Outlined.PhotoCamera, "Camera", "Take a photo for Iris") {
                    showAttach = false
                    launchCamera()
                }
                AttachRow(Icons.Outlined.ScreenShare, "Screen share", "Let Iris see your screen") {
                    showAttach = false
                    com.aura.aura_ui.data.preferences.ScreenVisionStore.hydrate(context)
                    val now = !com.aura.aura_ui.data.preferences.ScreenVisionStore.enabled.value
                    com.aura.aura_ui.data.preferences.ScreenVisionStore.setEnabled(context, now)
                    // Vision off ends any share session + frame at once.
                    if (!now) {
                        com.aura.aura_ui.overlay.ScreenShareSession.stop(context)
                        annotateOn = false
                    }
                    append(ChatMsg(System.nanoTime(), false,
                        if (now) "Screen Vision ON hai, Boss." else "Screen Vision OFF kar diya, Boss."))
                }
                AttachRow(Icons.Outlined.PhotoLibrary, "Photos", "Send a photo from gallery") {
                    showAttach = false; photoLauncher.launch("image/*")
                }
                AttachRow(Icons.Outlined.FolderOpen, "Files", "Send a file or document") {
                    showAttach = false; fileLauncher.launch(arrayOf("*/*"))
                }
                AttachRow(Icons.Outlined.Mic, "Voice note", "Record and send your voice") {
                    showAttach = false; startRecording()
                }
                AttachRow(Icons.Outlined.Movie, "Video edit", "Auto-edit a video in 9:16") {
                    showAttach = false; videoLauncher.launch(arrayOf("video/*"))
                }
            }
        }

        // ── Recording bar / Message bar ──────────────────────────────────
        if (recording) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .frostedGlass(RoundedCornerShape(28.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape)
                    .background(LiquidGlass.Danger))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Recording  %d:%02d".format(recordSeconds / 60, recordSeconds % 60),
                    color = LiquidGlass.Ink, fontSize = 14.sp,
                    modifier = Modifier.weight(1f),
                )
                CircleBtn(Icons.Outlined.Close, "Cancel recording") {
                    stopRecording(send = false)
                }
                Spacer(Modifier.width(8.dp))
                CircleBtn(Icons.Outlined.Stop, "Send voice note", filled = true) {
                    stopRecording(send = true)
                }
            }
        } else {
            // ── v30 Iris Pod ─────────────────────────────────────────
            // Compact pill (+ · video · Ask Iris... · mic · X) with the
            // blue-white plasma glow, springing into Ask / Tools / Live
            // Vision / Live Voice cards above the persistent bottom bar.
            // Every control does real work: brain chat + spoken reply,
            // camera vision, pickers, screen vision, overlay voice session.
            val podPhase = when {
                podSpeaking || voiceStatus == AuraStatus.Speaking ->
                    PodVoicePhase.SPEAKING
                thinking || voiceStatus == AuraStatus.Thinking ||
                    voiceStatus == AuraStatus.Acting ||
                    voiceStatus == AuraStatus.Verifying -> PodVoicePhase.THINKING
                else -> PodVoicePhase.LISTENING
            }
            val caption = when {
                liveCaption.isNotBlank() -> liveCaption
                voiceStatus == AuraStatus.Speaking ->
                    messages.lastOrNull { !it.fromUser }?.text.orEmpty()
                else -> ""
            }
            // Yellow live caption retained while the bar is compact;
            // expanded, the pod quote pill carries the transcript.
            if (!podIsExpanded(podMode)) FlowCaption(caption)
            IrisPod(
                mode = podMode,
                phase = podPhase,
                level = voiceLevel.value,
                muted = voiceControls.muted,
                replyingTo = podReplyingTo,
                lastContext = messages.lastOrNull { it.text.isNotBlank() }?.text.orEmpty(),
                canSend = !thinking,
                glowIntensity = glowIntensity,
                externalToast = podToast,
                externalToastNonce = podToastNonce,
                transcript = liveCaption,
                replyText = podReplyText,
                thinkingStep = podThinkingStep(
                    elapsedMs = if (thinkingSinceMs == 0L) {
                        0L
                    } else {
                        System.currentTimeMillis() - thinkingSinceMs
                    },
                    replyReady = podSpeaking,
                ),
                screenShareOn = screenShareOn,
                screenElapsedSec = screenElapsedSec,
                annotateOn = annotateOn,
                onModeChange = { next ->
                    // v32: Chat Hub always keeps the round message/flow
                    // bar — X collapses to the compact bar, never to a
                    // lone restore orb (pre-v31 look).
                    podMode = if (next == PodMode.MINIMIZED) {
                        PodMode.COMPACT
                    } else {
                        next
                    }
                },
                onSend = { text -> sendPodText(text) },
                onTool = { tool ->
                    PodSfx.play(context, PodSfx.Kind.CLICK)
                    when (tool) {
                        PodTool.CAMERA -> podMode = PodMode.CAMERA
                        PodTool.SCREEN -> {
                            startScreenShare()
                            podMode = PodMode.SCREEN
                        }
                        PodTool.LIVE_VOICE -> {
                            com.aura.aura_ui.services.VoiceSessionControls
                                .setMuted(false)
                            podMode = PodMode.VOICE
                            startLiveVoice()
                        }
                        PodTool.DEEP_THINK -> {
                            // Real Think Deeper switch (Explore), then Ask.
                            context.getSharedPreferences(
                                "aura_settings", Context.MODE_PRIVATE,
                            ).edit().putBoolean("think_deeper", true).apply()
                            podShowToast("Deep Think on — ab gehri soch ke jawab")
                            podMode = PodMode.ASK
                        }
                        PodTool.GALLERY -> {
                            podMode = PodMode.COMPACT
                            runCatching { photoLauncher.launch("image/*") }
                                .onFailure { podShowToast("Gallery could not open") }
                        }
                        PodTool.FILES -> {
                            podMode = PodMode.COMPACT
                            runCatching { fileLauncher.launch(arrayOf("*/*")) }
                                .onFailure { podShowToast("Files could not open") }
                        }
                        PodTool.VOICE_NOTE -> {
                            podMode = PodMode.COMPACT
                            startRecording()
                        }
                        PodTool.VIDEO_EDIT -> {
                            podMode = PodMode.COMPACT
                            runCatching { videoLauncher.launch(arrayOf("video/*")) }
                                .onFailure { podShowToast("Video picker could not open") }
                        }
                    }
                },
                onMic = { startLiveVoice() },
                onVisionOpen = {
                    podMode = PodMode.COMPACT
                    runCatching {
                        com.aura.aura_ui.livevision.CameraVisionActivity.open(context, "")
                    }.onFailure { podShowToast("Live Vision could not open") }
                },
                onInterrupt = {
                    // Barge-in: stop the spoken reply, go back to listening.
                    if (podSpeaking) {
                        podSpeakGen++
                        runCatching { podTts.stop() }
                        podSpeaking = false
                        podShowToast("Listening again")
                        startLiveVoice()
                    } else if (!com.aura.aura_ui.overlay.AuraOverlayService
                            .interruptAndListen()
                    ) {
                        podShowToast("Nothing is speaking right now")
                    } else {
                        podShowToast("Listening again")
                    }
                },
                onToggleMute = {
                    com.aura.aura_ui.services.VoiceSessionControls
                        .setMuted(!voiceControls.muted)
                },
                onStopSession = {
                    podSpeakGen++
                    runCatching { podTts.stop() }
                    podSpeaking = false
                    com.aura.aura_ui.services.VoiceSessionControls.endSession()
                },
                onPause = {
                    if (podSpeaking) {
                        podSpeakGen++
                        runCatching { podTts.stop() }
                        podSpeaking = false
                    }
                    com.aura.aura_ui.services.VoiceSessionControls.setMuted(true)
                },
                onResume = {
                    com.aura.aura_ui.services.VoiceSessionControls.setMuted(false)
                    startLiveVoice()
                },
                onStopShare = { stopScreenShare() },
                onAnnotateToggle = { toggleAnnotate() },
                onCameraCapture = { bmp ->
                    // Shutter → save → brain vision → spoken reply, with
                    // the pod showing Thinking then Speaking for real.
                    podMode = PodMode.VOICE
                    podReplyingTo = "Camera photo"
                    scope.launch {
                        val file = withContext(Dispatchers.IO) {
                            runCatching {
                                val f = File(
                                    chatDir(context),
                                    "pod_photo_${System.currentTimeMillis()}.jpg",
                                )
                                f.outputStream().use { out ->
                                    bmp.compress(
                                        android.graphics.Bitmap.CompressFormat.JPEG,
                                        88, out,
                                    )
                                }
                                f
                            }.getOrNull()
                        }
                        if (file == null) {
                            podShowToast("Photo save nahi hui — phir try karo")
                            podMode = PodMode.CAMERA
                        } else {
                            val next = append(
                                ChatMsg(
                                    System.nanoTime(), true, "", ChatKind.IMAGE,
                                    file.absolutePath, file.name,
                                ),
                            )
                            askBrain(
                                "Is photo mein kya hai? Dhyaan se dekho aur batao.",
                                imagePath = file.absolutePath,
                                base = next,
                            ) { reply -> speakPodReply(reply) }
                        }
                    }
                },
                onRequestCameraPermission = {
                    runCatching {
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    }.onFailure { podShowToast("Permission dialog nahi khula") }
                },
                modifier = Modifier.fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 8.dp),
            )
        }

        // v33 dashed choice buttons: options Iris offered in her last
        // reply, or standard follow-ups. Tap sends it as your message.
        if (messages.isNotEmpty() && !thinking && !recording &&
            podMode == PodMode.COMPACT
        ) {
            val options = chatChoiceOptions(
                messages.lastOrNull { !it.fromUser }?.text,
            )
            LazyRow(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(options) { option ->
                    DashedOptionButton(option) { sendPodText(option) }
                }
            }
        }

        // v33 bottom icon row: every icon opens a real Iris feature.
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChatPageIcon(Icons.Outlined.ChatBubbleOutline, "Chat", selected = true) {}
            ChatPageIcon(Icons.Outlined.Psychology, "Memory") { onOpenMemory() }
            ChatPageIcon(Icons.Outlined.Lightbulb, "Ideas") { onOpenIdeas() }
            ChatPageIcon(Icons.Outlined.TaskAlt, "Tasks") { onOpenTasks() }
            ChatPageIcon(Icons.Outlined.GridView, "Apps") { onOpenApps() }
            ChatPageIcon(Icons.Outlined.Menu, "Chats menu") { drawerOpen = true }
        }
        Spacer(Modifier.height(8.dp))
    }

    // v33: ONE green frame only. The overlay frame is the owner; this
    // single in-app border is only the no-overlay-permission fallback
    // inside Chat Hub, so the two never stack into a double glow.
    if (screenShareOn && !shareFrameShowing) {
        Box(
            modifier = Modifier.fillMaxSize()
                .padding(3.dp)
                .border(2.5.dp, Color(0xFF22C55E), RoundedCornerShape(26.dp)),
        )
    }
    }

    // ── v33 chats drawer ─────────────────────────────────────────────
    if (drawerOpen) {
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier.fillMaxSize().background(Color(0x9903070F))
                    .clickable { drawerOpen = false },
            )
            Column(
                modifier = Modifier.fillMaxHeight().fillMaxWidth(0.84f)
                    .background(Color(0xF20B0E16))
                    .border(1.dp, Color(0x2EFFFFFF))
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AuraLogoAvatar(size = 36.dp)
                    Column(Modifier.weight(1f)) {
                        Text("Iris", color = LiquidGlass.Ink, fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold)
                        Text(modeLabel(style), color = LiquidGlass.InkFaint,
                            fontSize = 12.sp)
                    }
                    CircleBtn(Icons.Outlined.Close, "Close menu") {
                        drawerOpen = false
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .frostedGlass(RoundedCornerShape(999.dp))
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null,
                        tint = LiquidGlass.InkFaint, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = drawerQuery,
                        onValueChange = { drawerQuery = it },
                        modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                        textStyle = TextStyle(color = LiquidGlass.Ink, fontSize = 14.sp),
                        cursorBrush = SolidColor(LiquidGlass.AccentGreen),
                        singleLine = true,
                        decorationBox = { inner ->
                            if (drawerQuery.isEmpty()) {
                                Text("Search chats", color = LiquidGlass.InkFaint,
                                    fontSize = 14.sp)
                            }
                            inner()
                        },
                    )
                }
                Spacer(Modifier.height(16.dp))
                val visibleThreads = filterChatThreads(threads, drawerQuery)
                val mainThread = visibleThreads.firstOrNull { it.main }
                if (mainThread != null) {
                    ChatThreadRow(
                        thread = mainThread,
                        selected = activeThreadId == mainThread.id,
                        onClick = { switchThread(mainThread.id) },
                        onRename = null,
                        onDelete = null,
                    )
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Side chats", color = LiquidGlass.InkFaint,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    CircleBtn(Icons.Outlined.Add, "New side chat") { newSideChat() }
                }
                Spacer(Modifier.height(6.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(visibleThreads.filter { !it.main }, key = { it.id }) { thread ->
                        ChatThreadRow(
                            thread = thread,
                            selected = activeThreadId == thread.id,
                            onClick = { switchThread(thread.id) },
                            onRename = {
                                renameTarget = thread
                                renameText = thread.title
                            },
                            onDelete = { deleteTarget = thread },
                        )
                    }
                    if (visibleThreads.none { !it.main }) {
                        item {
                            Text(
                                if (drawerQuery.isBlank()) {
                                    "No side chats yet — tap + to start one."
                                } else {
                                    "No chats match your search."
                                },
                                color = LiquidGlass.InkFaint, fontSize = 13.sp,
                                modifier = Modifier.padding(vertical = 10.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(18.dp), strong = true)
                        .clickable { drawerOpen = false; onBack() }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = null, tint = LiquidGlass.Ink,
                        modifier = Modifier.size(19.dp))
                    Text("Back to Home", color = LiquidGlass.Ink, fontSize = 14.sp,
                        fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .liquidGlass(RoundedCornerShape(18.dp), strong = true)
                        .clickable { drawerOpen = false; showProfile = true }
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.Groups, contentDescription = null,
                        tint = LiquidGlass.Ink, modifier = Modifier.size(19.dp))
                    Text("Profile", color = LiquidGlass.Ink, fontSize = 14.sp,
                        fontWeight = FontWeight.Medium)
                }
            }
        }
    }

    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    label = { Text("Chat name") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = renameText.trim()
                    if (name.isNotBlank()) {
                        threads = threads.map {
                            if (it.id == target.id) it.copy(title = name) else it
                        }
                        ChatHubStore.saveThreads(context, threads)
                    }
                    renameTarget = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            },
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete this chat?") },
            text = { Text("\"${target.title}\" and its messages will be deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    ChatHubStore.deleteThread(context, target.id)
                    threads = threads.filter { it.id != target.id }
                    ChatHubStore.saveThreads(context, threads)
                    if (activeThreadId == target.id) {
                        activeThreadId = ChatHubStore.MAIN_ID
                        ChatHubStore.setActiveThread(context, ChatHubStore.MAIN_ID)
                        messages = ChatHubStore.loadThread(
                            context, ChatHubStore.MAIN_ID,
                        )
                    }
                    deleteTarget = null
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            },
        )
    }


    if (showProfile) {
        AlertDialog(
            onDismissRequest = { showProfile = false },
            title = { Text("Iris") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(modeLabel(style), fontWeight = FontWeight.SemiBold)
                    Text(
                        PersonaOwner.get(context)?.let { "Your assistant, $it." }
                            ?: "Your phone, hands-free.",
                    )
                    Text(
                        "Chat, photos, files, voice notes and video edit — all here. " +
                            "Replies use your own API key from Agent → Brain.",
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showProfile = false; onBack() }) {
                    Text("Back to Home")
                }
            },
            dismissButton = {
                TextButton(onClick = { showProfile = false; showClear = true }) {
                    Text("Clear chat")
                }
            },
        )
    }

    if (showClear) {
        AlertDialog(
            onDismissRequest = { showClear = false },
            title = { Text("Clear chat?") },
            text = { Text("All messages and attachments in this chat will be deleted from this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    showClear = false
                    ChatHubStore.clear(context)
                    messages = emptyList()
                    threads = ChatHubStore.loadThreads(context)
                    activeThreadId = ChatHubStore.MAIN_ID
                }) { Text("Clear") }
            },
            dismissButton = {
                TextButton(onClick = { showClear = false }) { Text("Cancel") }
            },
        )
    }
}

/**
 * Chat Hub character (v27) — normally the user's character girl
 * photo half-peeking out of a frosted circle in the header; when the
 * chat turns funny, Iris's own original cat-hat chibi (blonde hair,
 * green eyes, black cat hat, red bow, tail, paw dance, morphing neon
 * colours; inspired by a reference the user shared, no copied
 * artwork) dances inside the Orb as a reaction for a few seconds.
 * She bobs and tilts gently; the REAL hub state shows
 * around her — green listening rings, thinking dots, a rotating search
 * arc, a working pulse ring, speaking waveform bars — plus the badge
 * and label under the Orb.
 */
@Composable
private fun ChatCharacterOrb(state: HubOrbState, reactionKind: com.aura.aura_ui.presentation.components.ReactionKind, compact: Boolean = false) {
    val funny = reactionKind == com.aura.aura_ui.presentation.components.ReactionKind.FUNNY
    val cool = reactionKind == com.aura.aura_ui.presentation.components.ReactionKind.COOL
    val love = reactionKind == com.aura.aura_ui.presentation.components.ReactionKind.LOVE
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "chatOrb")
    val t by transition.animateFloat(
        initialValue = 0f, targetValue = (2 * Math.PI).toFloat(),
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(
                durationMillis = when (state) {
                    HubOrbState.WORKING -> 700
                    HubOrbState.SPEAKING -> 900
                    HubOrbState.LISTENING -> 1400
                    else -> 2200
                },
                easing = androidx.compose.animation.core.LinearEasing,
            ),
        ),
        label = "chatOrbPhase",
    )
    val bobDp = kotlin.math.sin(t) * 1.6f
    val tiltDeg = when (state) {
        HubOrbState.SEARCHING -> kotlin.math.sin(t * 0.5f) * 3.5f
        HubOrbState.LISTENING -> 1.5f
        else -> kotlin.math.sin(t * 0.7f) * 1.2f
    }
    val ringColor = if (cool) Color(0xFF8FB7FF) else if (funny || love) Color(0xFFFF5CA8) else when (state) {
        HubOrbState.LISTENING -> Color(0xFF2EE66B)
        HubOrbState.THINKING -> Color(0xFFB7A6FF)
        HubOrbState.SPEAKING -> Color(0xFFFF6FAE)
        HubOrbState.WORKING -> Color(0xFF3FD9F2)
        HubOrbState.SEARCHING -> Color(0xFF3FD9F2)
        HubOrbState.IDLE -> Color(0x66FFFFFF)
    }
    val faceSize = if (compact) 38.dp else 62.dp
    val orbW = if (compact) 46.dp else 76.dp
    val orbH = if (compact) 40.dp else 66.dp
    Box(
        Modifier.size(width = orbW, height = orbH),
        contentAlignment = Alignment.TopCenter,
    ) {
        // Frosted circle she peeks out of.
        Box(
            Modifier.align(Alignment.BottomCenter)
                .size(if (compact) 33.dp else 54.dp)
                .frostedGlass(CircleShape),
        )
        // State ring / rings / dots / bars around her (Canvas behind
        // the photo, so nothing ever draws over her face).
        androidx.compose.foundation.Canvas(
            modifier = Modifier.align(Alignment.TopCenter)
                .size(width = orbW, height = orbH),
        ) {
            val cx = size.width / 2f
            val cy = size.height * 0.47f
            val baseR = size.width * 0.425f
            when (state) {
                HubOrbState.LISTENING -> {
                    for (i in 1..2) {
                        val r = baseR + i * size.width * 0.055f +
                            kotlin.math.sin(t + i) * 1.5f
                        drawCircle(
                            color = ringColor.copy(alpha = 0.45f - i * 0.16f),
                            radius = r,
                            center = androidx.compose.ui.geometry.Offset(cx, cy),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f),
                        )
                    }
                }
                HubOrbState.SEARCHING -> {
                    val sweepStart = (t * 57.3f) % 360f
                    drawArc(
                        color = ringColor,
                        startAngle = sweepStart, sweepAngle = 110f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(cx - baseR, cy - baseR),
                        size = androidx.compose.ui.geometry.Size(baseR * 2, baseR * 2),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = 3f,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        ),
                    )
                }
                HubOrbState.WORKING -> {
                    val pulse = 1f + 0.05f * kotlin.math.sin(t * 2f)
                    drawCircle(
                        color = ringColor.copy(alpha = 0.8f),
                        radius = baseR * pulse,
                        center = androidx.compose.ui.geometry.Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
                    )
                }
                HubOrbState.THINKING -> {
                    for (i in 0..2) {
                        val lift = kotlin.math.max(
                            0f, kotlin.math.sin(t + i * 1.1f),
                        ) * size.height * 0.05f
                        drawCircle(
                            color = ringColor,
                            radius = size.width * 0.032f,
                            center = androidx.compose.ui.geometry.Offset(
                                cx + (i - 1) * size.width * 0.13f,
                                size.height * 0.05f - lift,
                            ),
                        )
                    }
                    drawCircle(
                        color = ringColor.copy(alpha = 0.55f),
                        radius = baseR,
                        center = androidx.compose.ui.geometry.Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f),
                    )
                }
                HubOrbState.SPEAKING -> {
                    drawCircle(
                        color = ringColor.copy(
                            alpha = 0.55f + 0.3f * kotlin.math.abs(kotlin.math.sin(t * 1.5f)),
                        ),
                        radius = baseR,
                        center = androidx.compose.ui.geometry.Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
                    )
                    // Waveform bars under the Orb.
                    val bars = 7
                    val barW = size.width * 0.045f
                    val gap = size.width * 0.075f
                    val totalW = bars * barW + (bars - 1) * gap
                    val baseY = size.height * 0.96f
                    for (i in 0 until bars) {
                        val wave = 0.35f + 0.65f *
                            kotlin.math.abs(kotlin.math.sin(t * 1.5f + i * 0.8f))
                        val hgt = size.height * 0.03f + size.height * 0.09f * wave
                        val x = cx - totalW / 2f + i * (barW + gap) + barW / 2f
                        drawLine(
                            color = ringColor,
                            start = androidx.compose.ui.geometry.Offset(x, baseY - hgt / 2f),
                            end = androidx.compose.ui.geometry.Offset(x, baseY + hgt / 2f),
                            strokeWidth = barW,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                }
                HubOrbState.IDLE -> {
                    drawCircle(
                        color = ringColor,
                        radius = baseR,
                        center = androidx.compose.ui.geometry.Offset(cx, cy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
                    )
                }
            }
        }
        val mediaContext = LocalContext.current
        val assignedMedia = androidx.compose.runtime.remember(reactionKind) {
            if (reactionKind == com.aura.aura_ui.presentation.components.ReactionKind.NONE) {
                null
            } else {
                com.aura.aura_ui.presentation.components.ReactionMediaStore
                    .get(mediaContext, reactionKind)
            }
        }
        if (assignedMedia != null) {
            // v29: assigned photo/video, STATIC (no bob/tilt) in the Orb.
            com.aura.aura_ui.presentation.components.ReactionMediaView(
                assignment = assignedMedia,
                size = faceSize,
                modifier = Modifier.align(Alignment.TopCenter)
                    .border(1.dp, Color(0x47FFFFFF), CircleShape),
            )
        } else if (reactionKind != com.aura.aura_ui.presentation.components.ReactionKind.NONE && !funny) {
            // v27 + v28 reaction faces — one dispatch, both Orbs.
            androidx.compose.foundation.Canvas(
                modifier = Modifier.align(Alignment.TopCenter)
                    .size(faceSize)
                    .graphicsLayer {
                        translationY = bobDp * density
                        rotationZ = tiltDeg
                    }
                    .clip(CircleShape)
                    .border(1.dp, Color(0x47FFFFFF), CircleShape),
            ) {
                drawOrbReactionFace(
                    kind = reactionKind,
                    center = center,
                    radius = size.minDimension * 0.50f,
                    phase = t * 1.35f,
                )
            }
        } else if (funny) {
            // Funny reaction (v27): the cat-hat chibi dances inside
            // the Orb — paw dance, morphing neon colours, high
            // quality vector lines, smooth on the hub clock.
            androidx.compose.foundation.Canvas(
                modifier = Modifier.align(Alignment.TopCenter)
                    .size(faceSize)
                    .graphicsLayer {
                        translationY = bobDp * density
                        rotationZ = tiltDeg
                    }
                    .clip(CircleShape)
                    .border(1.dp, Color(0x47FFFFFF), CircleShape),
            ) {
                drawRect(
                    brush = androidx.compose.ui.graphics.Brush.radialGradient(
                        colors = listOf(Color(0xFFFFF4FA), Color(0xFFE8F7E9)),
                        center = center,
                        radius = size.minDimension * 0.72f,
                    ),
                    size = size,
                )
                drawCatChibi(
                    center = center,
                    radius = size.minDimension * 0.48f,
                    phase = t * 1.6f,
                    mood = com.aura.aura_ui.presentation.components.ChibiMood.DANCE,
                )
            }
        } else {
            // Normal state: the user's character girl photo inside
            // the Orb, clean face crop, lossless, one circular clip.
            Image(
                painter = painterResource(R.drawable.iris_chat_character),
                contentDescription = "Iris character",
                contentScale = ContentScale.Crop,
                modifier = Modifier.align(Alignment.TopCenter)
                    .size(faceSize)
                    .graphicsLayer {
                        translationY = bobDp * density
                        rotationZ = tiltDeg
                    }
                    .clip(CircleShape)
                    .border(1.dp, Color(0x47FFFFFF), CircleShape),
            )
        }
    }
}

private enum class HubOrbState(val label: String) {
    IDLE("Wake up, Iris"),
    LISTENING("Listening…"),
    THINKING("Thinking…"),
    SPEAKING("Speaking…"),
    WORKING("Working…"),
    SEARCHING("Searching…"),
}

@Composable
private fun CircleBtn(
    icon: ImageVector,
    description: String,
    filled: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier.size(42.dp).clip(CircleShape)
            .then(
                if (filled) Modifier.background(LiquidGlass.AccentGreen)
                else Modifier.liquidGlass(CircleShape, strong = true),
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon, contentDescription = description,
            tint = if (filled) Color(0xFF06280F) else LiquidGlass.Ink,
            modifier = Modifier.size(20.dp),
        )
    }
}


/** Dashed-outline choice button (v33 chat page). */
@Composable
private fun DashedOptionButton(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color(0x14FFFFFF))
            .drawBehind {
                drawRoundRect(
                    color = Color(0x8CFFFFFF),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(
                        size.height / 2f,
                    ),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = 1.2.dp.toPx(),
                        pathEffect = androidx.compose.ui.graphics.PathEffect
                            .dashPathEffect(floatArrayOf(10f, 8f)),
                    ),
                )
            }
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(label, color = LiquidGlass.Ink, fontSize = 13.sp,
            fontWeight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
private fun ChatPageIcon(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(16.dp))
            .then(
                if (selected) Modifier.background(Color(0x24FFFFFF))
                else Modifier,
            )
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Icon(
            icon, contentDescription = label,
            tint = if (selected) LiquidGlass.Ink else LiquidGlass.InkFaint,
            modifier = Modifier.size(21.dp),
        )
        Text(
            label,
            color = if (selected) LiquidGlass.Ink else LiquidGlass.InkFaint,
            fontSize = 10.sp, fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun ChatThreadRow(
    thread: ChatThread,
    selected: Boolean,
    onClick: () -> Unit,
    onRename: (() -> Unit)?,
    onDelete: (() -> Unit)?,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (selected) Modifier.background(Color(0x24FFFFFF))
                else Modifier,
            )
            .clickable { onClick() }
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                thread.title, color = LiquidGlass.Ink, fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold
                else FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (thread.ts > 0L) {
                Text(
                    SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                        .format(Date(thread.ts)),
                    color = LiquidGlass.InkFaint, fontSize = 11.sp,
                )
            }
        }
        if (onRename != null || onDelete != null) {
            Box {
                CircleBtn(Icons.Outlined.MoreVert, "Chat options") {
                    menuOpen = true
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                ) {
                    if (onRename != null) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            onClick = { menuOpen = false; onRename() },
                        )
                    }
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            onClick = { menuOpen = false; onDelete() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachRow(
    icon: ImageVector,
    label: String,
    subtitle: String = "",
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).clip(CircleShape)
                .background(Color(0xFF1E222E)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = label, tint = LiquidGlass.Ink,
                modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(label, color = LiquidGlass.Ink, fontSize = 15.sp,
                fontWeight = FontWeight.Medium)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = LiquidGlass.InkFaint, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun ChatBubble(
    msg: ChatMsg,
    playing: Boolean,
    highlight: String = "",
    onPlayVoice: () -> Unit,
    onOpenVideo: () -> Unit,
) {
    val time = remember(msg.ts) {
        SimpleDateFormat("h:mm a", Locale.ENGLISH).format(Date(msg.ts))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (msg.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 300.dp)
                .then(
                    if (msg.fromUser) {
                        Modifier.clip(RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                            .background(Color(0xFF3A2A33))
                            .border(1.dp, Color(0x33FF9EC6),
                                RoundedCornerShape(22.dp, 22.dp, 6.dp, 22.dp))
                    } else {
                        Modifier.liquidGlass(RoundedCornerShape(22.dp, 22.dp, 22.dp, 6.dp))
                    },
                )
                .padding(horizontal = 14.dp, vertical = 10.dp),
        ) {
            when (msg.kind) {
                ChatKind.IMAGE -> {
                    val bmp = remember(msg.path) {
                        msg.path?.let { decodeSampled(it, 640) }
                    }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = msg.name ?: "Photo",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    } else {
                        Text("Photo", color = LiquidGlass.InkDim, fontSize = 13.sp)
                    }
                    if (msg.text.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(msg.text, color = LiquidGlass.Ink, fontSize = 14.5.sp)
                    }
                }
                ChatKind.FILE -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Description, contentDescription = null,
                            tint = LiquidGlass.Ink, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(msg.name ?: "File", color = LiquidGlass.Ink, fontSize = 14.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (msg.text.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(msg.text, color = LiquidGlass.Ink, fontSize = 14.5.sp)
                    }
                }
                ChatKind.VOICE -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { onPlayVoice() },
                    ) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape)
                                .background(LiquidGlass.AccentGreen),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (playing) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                                contentDescription = if (playing) "Stop" else "Play voice note",
                                tint = Color(0xFF06280F), modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("Voice note", color = LiquidGlass.Ink, fontSize = 14.sp,
                                fontWeight = FontWeight.Medium)
                            if (msg.durationMs > 0) {
                                val s = msg.durationMs / 1000
                                Text("%d:%02d".format(s / 60, s % 60),
                                    color = LiquidGlass.InkFaint, fontSize = 12.sp)
                            }
                        }
                    }
                }
                ChatKind.VIDEO -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Movie, contentDescription = null,
                            tint = LiquidGlass.Ink, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(msg.name ?: "Video", color = LiquidGlass.Ink, fontSize = 14.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (msg.text.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(msg.text, color = LiquidGlass.InkDim, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(LiquidGlass.AccentGreen)
                            .clickable { onOpenVideo() }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text("Open video editor", color = Color(0xFF06280F),
                            fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                ChatKind.TEXT -> {
                    val matched = highlight.isNotBlank() &&
                        msg.text.contains(highlight, ignoreCase = true)
                    Text(
                        msg.text,
                        color = if (matched) Color(0xFFFFD166) else LiquidGlass.Ink,
                        fontSize = 14.5.sp, lineHeight = 20.sp,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(time, color = LiquidGlass.InkFaint, fontSize = 10.5.sp,
                modifier = Modifier.align(Alignment.End))
        }
    }
}
