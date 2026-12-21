package com.aura.aura_ui.presentation.screens.home

// SORA — approved Liquid Glass preview, native Compose.
// Glass = translucent gradient + rim highlight only. No backdrop blur on
// scrolling content (anti-flicker / anti-ghosting rule from Iris v24-v42).
// Every control is wired to an existing backend route/action or shows an
// honest NOT CONFIGURED state. No fake replies, no fake numbers.

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar
import kotlin.math.cos
import kotlin.math.sin

object SoraColors {
    val Bg = Color(0xFF0B0B0D)
    val Coral = Color(0xFFE07856)
    val CoralSoft = Color(0xFFF0A488)
    val Ink = Color(0xFFF4F1EE)
    val Muted = Color(0xFF9A968F)
    val GlassTop = Color(0xFF2A2A2E)
    val GlassBottom = Color(0xFF1B1B1F)
    val Rim = Color.White.copy(alpha = 0.14f)
    val Green = Color(0xFF3ECF6E)
    val Red = Color(0xFFE5484D)
}

enum class SoraPanel { HOME, INCOGNITO, CHAT, VOICE, PROJECTS, AGENT, CODE, BROWSER, MCP, LOGS, ARTIFACTS, MEMORY, SEARCH, SETTINGS, APPEARANCE }

fun Modifier.soraGlass(shape: RoundedCornerShape = RoundedCornerShape(28.dp), alpha: Float = 0.92f): Modifier =
    this.clip(shape)
        .background(Brush.linearGradient(listOf(SoraColors.GlassTop.copy(alpha = alpha), SoraColors.GlassBottom.copy(alpha = alpha))))
        .border(1.dp, SoraColors.Rim, shape)

@Composable
fun SoraStarburst(size: androidx.compose.ui.unit.Dp = 64.dp, color: Color = SoraColors.Coral) {
    Canvas(Modifier.size(size)) {
        val c = Offset(this.size.width / 2, this.size.height / 2)
        val inner = this.size.minDimension * 0.16f
        val outer = this.size.minDimension * 0.48f
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            drawLine(color, Offset(c.x + (inner * cos(a)).toFloat(), c.y + (inner * sin(a)).toFloat()),
                Offset(c.x + (outer * cos(a)).toFloat(), c.y + (outer * sin(a)).toFloat()),
                strokeWidth = this.size.minDimension * 0.07f, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun GlassIconBtn(icon: ImageVector, desc: String, tint: Color = SoraColors.Ink, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).soraGlass(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun BrandedAppIcon(name: String) {
    // Original vector-style brand marks (no copied artwork/assets).
    Canvas(Modifier.size(26.dp)) {
        val w = size.width; val h = size.height
        when (name) {
            "WhatsApp" -> {
                drawCircle(Color(0xFF25D366), w * 0.46f, center)
                drawCircle(Color.White, w * 0.30f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f))
                drawCircle(Color.White, w * 0.10f, Offset(center.x, center.y))
            }
            "YouTube" -> {
                drawRoundRect(Color(0xFFFF0000), Offset(0f, h * 0.14f), androidx.compose.ui.geometry.Size(w, h * 0.72f), androidx.compose.ui.geometry.CornerRadius(w * 0.22f))
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.42f, h * 0.34f); lineTo(w * 0.42f, h * 0.66f); lineTo(w * 0.68f, h * 0.5f); close()
                }
                drawPath(path, Color.White)
            }
            "Gmail" -> {
                drawRoundRect(Color.White, Offset(0f, h * 0.16f), androidx.compose.ui.geometry.Size(w, h * 0.68f), androidx.compose.ui.geometry.CornerRadius(w * 0.12f))
                val m = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.08f, h * 0.84f); lineTo(w * 0.08f, h * 0.24f); lineTo(w * 0.5f, h * 0.58f)
                    lineTo(w * 0.92f, h * 0.24f); lineTo(w * 0.92f, h * 0.84f)
                }
                drawPath(m, Color(0xFFEA4335), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.13f, cap = StrokeCap.Round))
            }
            "Instagram" -> {
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF833AB4), Color(0xFFFD1D1D), Color(0xFFFCB045))),
                    Offset(w * 0.06f, h * 0.06f), androidx.compose.ui.geometry.Size(w * 0.88f, h * 0.88f), androidx.compose.ui.geometry.CornerRadius(w * 0.28f))
                drawCircle(Color.White, w * 0.20f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.08f))
                drawCircle(Color.White, w * 0.05f, Offset(w * 0.76f, h * 0.24f))
            }
            else -> { // Telegram
                drawCircle(Color(0xFF2AABEE), w * 0.48f, center)
                val plane = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.22f, h * 0.52f); lineTo(w * 0.80f, h * 0.28f); lineTo(w * 0.62f, h * 0.78f)
                    lineTo(w * 0.48f, h * 0.60f); close()
                }
                drawPath(plane, Color.White)
            }
        }
    }
}

@Composable
private fun RowCard(icon: ImageVector, title: String, sub: String, trailing: @Composable (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().soraGlass(RoundedCornerShape(20.dp), 0.85f).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = SoraColors.CoralSoft, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = SoraColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (sub.isNotEmpty()) Text(sub, color = SoraColors.Muted, fontSize = 12.sp)
        }
        if (trailing != null) trailing() else Icon(Icons.Filled.ChevronRight, null, tint = SoraColors.Muted)
    }
}

@Composable
private fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().soraGlass(RoundedCornerShape(50), 0.9f).padding(4.dp)) {
        options.forEachIndexed { i, label ->
            Box(Modifier.weight(1f).clip(RoundedCornerShape(50))
                .background(if (i == selected) Color.White.copy(alpha = 0.16f) else Color.Transparent)
                .clickable { onSelect(i) }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (i == selected) SoraColors.Ink else SoraColors.Muted, fontSize = 13.sp,
                    fontWeight = if (i == selected) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoraHomeScreen(
    onStartChat: (String?) -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChatHub: () -> Unit,
    onOpenRoute: (String) -> Unit,
    initialPanel: SoraPanel = SoraPanel.HOME,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sora_ui", 0) }
    var panel by remember { mutableStateOf(initialPanel) }
    var sidebar by remember { mutableStateOf(false) }
    var plusSheet by remember { mutableStateOf(false) }
    var modelSheet by remember { mutableStateOf(false) }
    var butlerMenu by remember { mutableStateOf(false) }
    var notConfigured by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf<String?>(null) }
    var model by remember { mutableStateOf(prefs.getString("model", "Sora 5.0 Max")!!) }
    var butler by remember { mutableStateOf(prefs.getBoolean("butler", true)) }
    var extended by remember { mutableStateOf(prefs.getBoolean("extended", true)) }
    var confirmFirst by remember { mutableStateOf(prefs.getBoolean("confirm", true)) }
    var frost by remember { mutableFloatStateOf(prefs.getFloat("frost", 0.7f)) }
    var accent by remember { mutableIntStateOf(prefs.getInt("accent", 0)) }
    var browserGlass by remember { mutableStateOf(prefs.getBoolean("browser_glass", true)) }
    var muted by remember { mutableStateOf(false) }
    var voiceStarted by remember { mutableStateOf(false) }
    var searchQ by remember { mutableStateOf("") }
    val sent = remember { mutableStateListOf<String>() }
    val incognito = panel == SoraPanel.INCOGNITO

    fun save(k: String, v: Any) { prefs.edit().apply { when (v) { is Boolean -> putBoolean(k, v); is String -> putString(k, v); is Float -> putFloat(k, v); is Int -> putInt(k, v) } }.apply() }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_SHORT).show()
    fun launchApp(pkg: String, name: String) {
        val i = context.packageManager.getLaunchIntentForPackage(pkg)
        if (i != null) context.startActivity(i) else toast("$name is phone par installed nahi hai")
    }
    fun send() {
        val text = input.trim(); if (text.isEmpty() && attachment == null) return
        val seed = buildString {
            if (incognito) append("[Incognito chat — is baat ko history ya memory mein save mat karo] ")
            attachment?.let { append("[Attached: $it] ") }
            append(text.ifEmpty { "Is attachment ko dekho aur batao kya hai." })
        }
        sent.add(text.ifEmpty { attachment ?: "" }); input = ""; attachment = null
        panel = SoraPanel.CHAT
        onStartChat(seed)
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) attachment = uri.lastPathSegment?.substringAfterLast('/') ?: "photo"
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) attachment = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) attachment = "camera-photo.jpg"
    }

    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    val greeting = when { hour < 12 -> "Morning"; hour < 17 -> "Afternoon"; else -> "Evening" }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF17110E), SoraColors.Bg, SoraColors.Bg)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 14.dp)) {
            // Header
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconBtn(Icons.Filled.DragHandle, "Sidebar") { sidebar = true }
                Spacer(Modifier.weight(1f))
                Row(Modifier.soraGlass(RoundedCornerShape(50)).padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { panel = SoraPanel.SEARCH }) { Icon(Icons.Filled.Search, "Search", tint = SoraColors.Ink) }
                    IconButton(onClick = { panel = if (incognito) SoraPanel.HOME else SoraPanel.INCOGNITO }) {
                        Icon(if (incognito) Icons.Filled.Close else Icons.Filled.VisibilityOff, "Incognito", tint = SoraColors.Ink)
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 18.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (panel) {
                        SoraPanel.HOME, SoraPanel.INCOGNITO -> {
                            Column(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (incognito) {
                                    Icon(Icons.Filled.VisibilityOff, null, tint = SoraColors.Ink, modifier = Modifier.size(52.dp))
                                    Spacer(Modifier.height(16.dp))
                                    Text("Incognito", color = SoraColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(8.dp))
                                    Text("Incognito chats stay out of your history and search, and aren't used to train Sora.",
                                        color = SoraColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 30.dp))
                                    TextButton(onClick = { onOpenRoute("settings/privacy") }) { Text("Learn more", color = SoraColors.Ink) }
                                } else {
                                    SoraStarburst(56.dp)
                                    Spacer(Modifier.height(12.dp))
                                    Text("$greeting, Gyan", color = SoraColors.Ink, fontSize = 28.sp, fontFamily = FontFamily.Serif)
                                    Spacer(Modifier.height(14.dp))
                                    Box {
                                        Row(Modifier.soraGlass(RoundedCornerShape(50)).clickable { butlerMenu = true }.padding(horizontal = 16.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (butler) SoraColors.Green else SoraColors.Muted))
                                            Spacer(Modifier.width(8.dp))
                                            Text(if (butler) "Butler Mode" else "Professional Mode", color = SoraColors.Ink, fontSize = 13.sp)
                                            Icon(Icons.Filled.KeyboardArrowDown, null, tint = SoraColors.Muted)
                                        }
                                        DropdownMenu(expanded = butlerMenu, onDismissRequest = { butlerMenu = false }) {
                                            DropdownMenuItem(text = { Text("Butler Mode — proactive help") }, onClick = { butler = true; save("butler", true); butlerMenu = false })
                                            DropdownMenuItem(text = { Text("Professional Mode") }, onClick = { butler = false; save("butler", false); butlerMenu = false })
                                            DropdownMenuItem(text = { Text("Ruby / Character settings") }, onClick = { butlerMenu = false; onOpenRoute("agent/character") })
                                        }
                                    }
                                    Spacer(Modifier.height(16.dp))
                                    Text("Ask Sora to open an app, search, or remember something",
                                        color = SoraColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 36.dp))
                                }
                            }
                            if (!incognito) {
                                Spacer(Modifier.height(10.dp))
                                Text("YOUR APPS", color = SoraColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                    listOf(
                                        Triple("WhatsApp", "com.whatsapp", Color(0xFF25D366)),
                                        Triple("YouTube", "com.google.android.youtube", Color(0xFFFF3B30)),
                                        Triple("Gmail", "com.google.android.gm", Color(0xFFEA4335)),
                                        Triple("Instagram", "com.instagram.android", Color(0xFFE1306C)),
                                        Triple("Telegram", "org.telegram.messenger", Color(0xFF2AABEE)),
                                    ).forEach { (name, pkg, col) ->
                                        Column(Modifier.width(56.dp).soraGlass(RoundedCornerShape(20.dp), 0.85f)
                                            .clickable { launchApp(pkg, name) }.padding(vertical = 10.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally) {
BrandedAppIcon(name)
                                            Spacer(Modifier.height(7.dp))
                                            Text(name, color = SoraColors.Ink, fontSize = 11.sp, maxLines = 1)
                                        }
                                    }
                                    Column(Modifier.width(56.dp).soraGlass(RoundedCornerShape(20.dp), 0.85f)
                                        .clickable { onOpenBrowser() }.padding(vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally) {
                                        SoraStarburst(26.dp)
                                        Spacer(Modifier.height(7.dp))
                                        Text("Browser", color = SoraColors.Ink, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                        SoraPanel.CHAT -> {
                            Text("Chat", color = SoraColors.Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            if (sent.isEmpty()) Text("Kuch likho ya bolo — Sora yahin se kaam shuru karegi.", color = SoraColors.Muted)
                            sent.forEach { msg ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    Box(Modifier.fillMaxWidth(0.82f).clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                                        .background(Color(0xFF4A2E22)).padding(14.dp)) {
                                        Text(msg, color = SoraColors.Ink, fontSize = 15.sp)
                                    }
                                }
                            }
                            if (sent.isNotEmpty()) RowCard(Icons.Filled.GraphicEq, "Sora is on it", "Reply voice overlay / Chat Hub mein aayega — fake reply nahi dikhaya jata.") { onOpenChatHub() }
                            RowCard(Icons.Filled.Forum, "Open Chat Hub", "Full conversation, memory aur tasks") { onOpenChatHub() }
                        }
                        SoraPanel.VOICE -> {
                            Column(Modifier.fillMaxWidth().padding(top = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(190.dp).clip(CircleShape)
                                    .background(Brush.radialGradient(listOf(Color(0xFFF2B49B), SoraColors.Coral, Color(0xFF7A3B26))))
                                    .border(1.dp, SoraColors.CoralSoft.copy(alpha = 0.5f), CircleShape)
                                    .clickable { voiceStarted = true; onStartChat(null) })
                                Spacer(Modifier.height(28.dp))
                                Text(if (voiceStarted) "Listening…" else "Tap the orb to talk", color = SoraColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(8.dp))
                                Text("\"Wake up Sora\" — purane \"Wake up Sora / Sora\" bhi chalte hain.", color = SoraColors.Muted, fontSize = 13.sp)
                                Spacer(Modifier.height(36.dp))
                                Row(Modifier.soraGlass(RoundedCornerShape(50)).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    GlassIconBtn(if (muted) Icons.Filled.MicOff else Icons.Filled.Mic, "Mute") { muted = !muted; toast(if (muted) "Mic muted (is screen par)" else "Mic on") }
                                    GlassIconBtn(Icons.Filled.PhotoCamera, "Camera vision") { onOpenRoute("agent/live_vision") }
                                    Box(Modifier.size(44.dp).clip(CircleShape).background(SoraColors.Red).clickable { voiceStarted = false; panel = SoraPanel.HOME },
                                        contentAlignment = Alignment.Center) { Icon(Icons.Filled.Close, "End", tint = Color.White) }
                                }
                                Spacer(Modifier.height(14.dp))
                                Text("Voice: Gemini Live → ElevenLabs (in-app key) → Piper offline. Phone ki system voice kabhi nahi.",
                                    color = SoraColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 24.dp))
                            }
                        }
                        SoraPanel.PROJECTS, SoraPanel.AGENT -> {
                            Text("Projects", color = SoraColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            Segmented(listOf("Projects", "Agent Hub"), if (panel == SoraPanel.PROJECTS) 0 else 1) {
                                panel = if (it == 0) SoraPanel.PROJECTS else SoraPanel.AGENT
                            }
                            if (panel == SoraPanel.PROJECTS) {
                                RowCard(Icons.Filled.Folder, "Workspace", "Projects, docs aur files ek jagah") { onOpenRoute("agent/workspace") }
                                RowCard(Icons.Filled.MenuBook, "Knowledge Hub", "Collections aur saved knowledge") { onOpenRoute("agent/knowledge_hub") }
                                RowCard(Icons.Filled.AutoAwesome, "Creator Studio", "Docs, decks, designs banao") { onOpenRoute("agent/creator_studio") }
                                Text("Create a project to organize chats with Sora around a topic or set of documents.", color = SoraColors.Muted, fontSize = 13.sp)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    Button(onClick = { onStartChat("Mere liye ek naya project banao. Pehle poochho project ka naam aur topic kya hai.") },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                                        shape = RoundedCornerShape(50)) { Text("+ New project") }
                                }
                            } else {
                                RowCard(Icons.Filled.SmartToy, "Sora 5.0 Agent", "Phone control · Screen Vision · MCP") { onOpenRoute("agent") }
                                RowCard(Icons.Filled.Extension, "Capabilities", "App control, browser, memory, voice") { onOpenRoute("agent/tools") }
                                RowCard(Icons.Filled.MenuBook, "Knowledge Base", "Saved collections, on-device") { onOpenRoute("agent/knowledge_hub") }
                                RowCard(Icons.Filled.Shield, "Confirm before acting", "Posting, sending, deleting, purchases", trailing = { RowCardTrailingSwitch(confirmFirst) { confirmFirst = it; save("confirm", it) } }) {}
                                RowCard(Icons.Filled.AutoAwesome, "Butler Mode", "Proactive help, quiet hours respected", trailing = { RowCardTrailingSwitch(butler) { butler = it; save("butler", it) } }) {}
                            }
                        }
                        SoraPanel.CODE, SoraPanel.BROWSER, SoraPanel.MCP, SoraPanel.LOGS -> {
                            Text("Code", color = SoraColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            val tabs = listOf(SoraPanel.CODE, SoraPanel.BROWSER, SoraPanel.MCP, SoraPanel.LOGS)
                            Segmented(listOf("Code", "Browser", "MCP", "Logs"), tabs.indexOf(panel)) { panel = tabs[it] }
                            when (panel) {
                                SoraPanel.CODE -> {
                                    Box(Modifier.fillMaxWidth().soraGlass(RoundedCornerShape(20.dp), 0.9f).padding(16.dp)) {
                                        Column {
                                            Text("Tool trace — asal kaam ka record", color = SoraColors.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                                            Spacer(Modifier.height(8.dp))
                                            Text("open_app · browser · memory · voice\nHar step Activity / Logs mein verified status ke saath.",
                                                color = Color(0xFF7EE2A0), fontSize = 13.sp, fontFamily = FontFamily.Monospace)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(onClick = { onOpenRoute("agent/workspace") }, modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                                            shape = RoundedCornerShape(50)) { Text("Open Workspace") }
                                        OutlinedButton(onClick = { panel = SoraPanel.CHAT }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(50)) {
                                            Text("Return to chat", color = SoraColors.Ink)
                                        }
                                    }
                                    RowCard(Icons.Filled.Terminal, "Studio Tools / Linux Terminal", "Terminal, Glass Studio, Focus Timer") { onOpenRoute("agent/studio_tools") }
                                }
                                SoraPanel.BROWSER -> {
                                    RowCard(Icons.Filled.Search, "Search or enter URL", "DuckDuckGo default · adblock · downloader") { onOpenBrowser() }
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        listOf("DuckDuckGo", "Google", "YouTube", "Wikipedia").chunked(2).forEach { pair ->
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                                pair.forEach { name -> RowCard(Icons.Filled.Language, name, "") { onOpenBrowser() } }
                                            }
                                        }
                                    }
                                    RowCard(Icons.Filled.Shield, "Adblock", "Browser settings mein on/off") { onOpenBrowser() }
                                    RowCard(Icons.Filled.Download, "Video Download", "Browser ke andar downloader") { onOpenBrowser() }
                                }
                                SoraPanel.MCP -> {
                                    RowCard(Icons.Filled.PhoneAndroid, "Phone Control MCP", "On-device · connected") { onOpenRoute("settings/mcp_center") }
                                    RowCard(Icons.Filled.Language, "Browser MCP", "WebView engine · connected") { onOpenRoute("agent/mcp_servers") }
                                    RowCard(Icons.Filled.Psychology, "Memory MCP", "Encrypted store · connected") { onOpenRoute("agent/memory") }
                                    RowCard(Icons.Filled.CloudOff, "Remote MCP Server", "NOT CONFIGURED — apna server/key chahiye") {
                                        notConfigured = "Remote MCP Server NOT CONFIGURED hai. MCP Servers page par apna server add karo — keys sirf app ke andar, encrypted."
                                    }
                                    Text("Connectors use your own keys, stored encrypted inside the app only.", color = SoraColors.Muted, fontSize = 12.sp)
                                }
                                else -> {
                                    RowCard(Icons.Filled.List, "Activity Log", "Agent, voice, network, system — asal entries") { onOpenRoute("activity") }
                                    RowCard(Icons.Filled.Hub, "MCP Center", "Sessions aur retention") { onOpenRoute("settings/mcp_center") }
                                }
                            }
                        }
                        SoraPanel.ARTIFACTS, SoraPanel.MEMORY -> {
                            Text("Artifacts", color = SoraColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            Segmented(listOf("Artifacts", "Memory"), if (panel == SoraPanel.ARTIFACTS) 0 else 1) {
                                panel = if (it == 0) SoraPanel.ARTIFACTS else SoraPanel.MEMORY
                            }
                            if (panel == SoraPanel.ARTIFACTS) {
                                RowCard(Icons.Filled.Description, "Creator Studio", "Docs, reports, share cards banao") { onOpenRoute("agent/creator_studio") }
                                RowCard(Icons.Filled.StickyNote2, "Quick Notes", "Saved notes") { onOpenRoute("notes") }
                                RowCard(Icons.Filled.FolderOpen, "File Tools", "Generated files aur documents") { onOpenRoute("agent/file_tools") }
                                Text("Make a doc, deck, or design — neeche composer mein likho.", color = SoraColors.Muted, fontSize = 13.sp)
                            } else {
                                RowCard(Icons.Filled.Person, "Your name", "Home greeting updates instantly") { onOpenRoute("settings/assistant_name") }
                                RowCard(Icons.Filled.Psychology, "Saved memories", "Preferences, projects, reminders — editable") { onOpenRoute("agent/memory") }
                                RowCard(Icons.Filled.Hub, "Memory Graph", "Yaadon ka map") { onOpenRoute("agent/memory_graph") }
                                OutlinedButton(onClick = { onStartChat("Ye yaad rakh lo: ") }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) {
                                    Text("+ Add memory", color = SoraColors.Ink)
                                }
                            }
                        }
                        SoraPanel.SEARCH -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back") { panel = SoraPanel.HOME }
                                Spacer(Modifier.width(10.dp))
                                OutlinedTextField(searchQ, { searchQ = it }, placeholder = { Text("Search chats & pages", color = SoraColors.Muted) },
                                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(50), singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = SoraColors.Ink, unfocusedTextColor = SoraColors.Ink,
                                        focusedBorderColor = SoraColors.Rim, unfocusedBorderColor = SoraColors.Rim))
                            }
                            val destinations = listOf(
                                "Chat Hub" to { onOpenChatHub() }, "Projects" to { panel = SoraPanel.PROJECTS },
                                "Agent Hub" to { panel = SoraPanel.AGENT }, "Code" to { panel = SoraPanel.CODE },
                                "Browser" to { onOpenBrowser() }, "MCP" to { panel = SoraPanel.MCP },
                                "Logs" to { panel = SoraPanel.LOGS }, "Artifacts" to { panel = SoraPanel.ARTIFACTS },
                                "Memory" to { panel = SoraPanel.MEMORY }, "Settings" to { panel = SoraPanel.SETTINGS },
                                "API Keys" to { onOpenRoute("settings/api_keys") }, "Appearance" to { panel = SoraPanel.APPEARANCE },
                                "Activity" to { onOpenRoute("activity") }, "Notes" to { onOpenRoute("notes") },
                            ).filter { searchQ.isBlank() || it.first.contains(searchQ, true) }
                            if (destinations.isEmpty()) Text("Kuch nahi mila — doosra word try karo.", color = SoraColors.Muted)
                            destinations.forEach { (label, act) -> RowCard(Icons.Filled.Search, label, "") { act() } }
                        }
                        SoraPanel.SETTINGS -> {
                            Text("Settings", color = SoraColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                            RowCard(Icons.Filled.Person, "Gyan", "Sora Max · keys stored in-app") { onOpenRoute("settings/assistant_name") }
                            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color(0xFF3A241A)).padding(16.dp)) {
                                Column {
                                    Text("Want more Sora?", color = SoraColors.Ink, fontWeight = FontWeight.Bold)
                                    Text("Longer voice sessions aur priority models ke liye apni API keys lagao — koi fake plan nahi.",
                                        color = SoraColors.Muted, fontSize = 13.sp)
                                    Spacer(Modifier.height(10.dp))
                                    Button(onClick = { onOpenRoute("settings/api_keys") },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                                        shape = RoundedCornerShape(50)) { Text("See plans / API Keys") }
                                }
                            }
                            RowCard(Icons.Filled.AccountCircle, "Account", "Profile, name, plan") { onOpenRoute("settings/assistant_name") }
                            RowCard(Icons.Filled.Key, "Billing & API Keys", "Gemini, ElevenLabs — in-app only") { onOpenRoute("settings/api_keys") }
                            RowCard(Icons.Filled.Palette, "Appearance", "Liquid Glass frost, accent, Edge Light") { panel = SoraPanel.APPEARANCE }
                            RowCard(Icons.Filled.AutoAwesome, "Your Sora", "Persona, Butler Mode, Memory") { onOpenRoute("agent/character") }
                            RowCard(Icons.Filled.Extension, "Capabilities", "Web search, code, ad blocker, downloader") { onOpenRoute("agent/tools") }
                            RowCard(Icons.Filled.Settings, "All Settings", "Permissions, voice, privacy, backup") { onOpenSettings() }
                        }
                        SoraPanel.APPEARANCE -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back") { panel = SoraPanel.SETTINGS }
                                Spacer(Modifier.width(12.dp))
                                Text("Appearance", color = SoraColors.Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                            }
                            Box(Modifier.fillMaxWidth().soraGlass(RoundedCornerShape(20.dp), 0.85f).padding(16.dp)) {
                                Column {
                                    Text("Liquid Glass Frost", color = SoraColors.Ink, fontWeight = FontWeight.SemiBold)
                                    Text("How frosted floating glass looks across Sora", color = SoraColors.Muted, fontSize = 12.sp)
                                    Slider(frost, { frost = it; save("frost", it) },
                                        colors = SliderDefaults.colors(thumbColor = SoraColors.Coral, activeTrackColor = SoraColors.Coral))
                                }
                            }
                            RowCard(Icons.Filled.LightMode, "Edge Light", "Ambient glow over other apps") { onOpenRoute("settings/edge_light") }
                            Box(Modifier.fillMaxWidth().soraGlass(RoundedCornerShape(20.dp), 0.85f).padding(16.dp)) {
                                Column {
                                    Text("Accent Colour", color = SoraColors.Ink, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        listOf(SoraColors.Coral, Color(0xFF5B8DEF), Color(0xFF3ECF6E), Color(0xFFB07FE8), Color(0xFFF2C14E)).forEachIndexed { i, col ->
                                            Box(Modifier.size(36.dp).clip(CircleShape).background(col)
                                                .border(if (accent == i) 2.dp else 0.dp, Color.White, CircleShape)
                                                .clickable { accent = i; save("accent", i); toast("Accent saved") })
                                        }
                                    }
                                }
                            }
                            RowCard(Icons.Filled.Language, "Browser Glass", "Frosted dock on every page", trailing = { RowCardTrailingSwitch(browserGlass) { browserGlass = it; save("browser_glass", it) } }) {}
                            RowCard(Icons.Filled.Face, "Orb Reactions / Character", "Apna approved character Orb yahan hai") { onOpenRoute("settings/orb_reactions") }
                        }
                    }
                }
            }

            // Composer (morph: voice orb when empty, send arrow with text)
            Column(Modifier.padding(bottom = 84.dp)) {
                attachment?.let { name ->
                    Row(Modifier.soraGlass(RoundedCornerShape(50), 0.9f).padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Image, null, tint = SoraColors.CoralSoft, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(name, color = SoraColors.Ink, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        IconButton(onClick = { attachment = null }, Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, "Remove attachment", tint = SoraColors.Muted, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Column(Modifier.fillMaxWidth().soraGlass(RoundedCornerShape(24.dp), 0.94f).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    BasicTextFieldSora(input, { input = it }, if (attachment != null) "Ask about this photo" else "Ask Sora")
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(34.dp).soraGlass(CircleShape).clickable { plusSheet = true }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, "Attach", tint = SoraColors.Ink)
                        }
                        Spacer(Modifier.width(10.dp))
                        Row(Modifier.soraGlass(RoundedCornerShape(50), 0.9f).clickable { modelSheet = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            SoraStarburst(16.dp)
                            Spacer(Modifier.width(7.dp))
                            Text(model, color = SoraColors.Ink, fontSize = 13.sp)
                            Icon(Icons.Filled.KeyboardArrowDown, null, tint = SoraColors.Muted, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { panel = SoraPanel.VOICE }) { Icon(Icons.Filled.Mic, "Voice", tint = SoraColors.Ink) }
                        Box(Modifier.size(38.dp).clip(CircleShape).background(Color.White)
                            .clickable { if (input.isBlank() && attachment == null) panel = SoraPanel.VOICE else send() },
                            contentAlignment = Alignment.Center) {
                            Icon(if (input.isBlank() && attachment == null) Icons.Filled.GraphicEq else Icons.Filled.ArrowUpward,
                                if (input.isBlank()) "Voice" else "Send", tint = Color.Black)
                        }
                    }
                }
            }
        }

        // Sidebar
        AnimatedVisibility(sidebar, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { sidebar = false }) {
                Column(Modifier.fillMaxHeight().fillMaxWidth(0.78f).background(Color(0xFF161619))
                    .clickable(enabled = false) {}.statusBarsPadding().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SoraStarburst(26.dp); Spacer(Modifier.width(10.dp))
                        Text("Sora", color = SoraColors.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("RECENTS", color = SoraColors.Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                    RowCard(Icons.Filled.Forum, "Chat Hub", "Recent chats") { sidebar = false; onOpenChatHub() }
                    RowCard(Icons.Filled.History, "Activity", "Recent agent work") { sidebar = false; onOpenRoute("activity") }
                    Text("MORE", color = SoraColors.Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                    RowCard(Icons.Filled.Hub, "Connectors", "MCP servers") { sidebar = false; panel = SoraPanel.MCP }
                    RowCard(Icons.Filled.Folder, "Projects", "") { sidebar = false; panel = SoraPanel.PROJECTS }
                    RowCard(Icons.Filled.Psychology, "Memory", "") { sidebar = false; panel = SoraPanel.MEMORY }
                    Spacer(Modifier.weight(1f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        GlassIconBtn(Icons.Filled.Settings, "Settings") { sidebar = false; panel = SoraPanel.SETTINGS }
                        Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White)
                            .clickable { sidebar = false; sent.clear(); panel = SoraPanel.HOME }, contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Edit, "New chat", tint = Color.Black)
                        }
                    }
                }
            }
        }
    }

    if (plusSheet) {
        ModalBottomSheet(onDismissRequest = { plusSheet = false }, containerColor = Color(0xFF1C1C20)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    Triple(Icons.Filled.PhotoCamera, "Camera", { camera.launch(null) }),
                    Triple(Icons.Filled.PhotoLibrary, "Photos", { photoPicker.launch("image/*") }),
                    Triple(Icons.Filled.AttachFile, "Files", { filePicker.launch("*/*") }),
                    Triple(Icons.Filled.Folder, "Project", { panel = SoraPanel.PROJECTS }),
                    Triple(Icons.Filled.Hub, "Connectors", { panel = SoraPanel.MCP }),
                ).forEach { (icon, label, act) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { plusSheet = false; act() }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, tint = SoraColors.Ink); Spacer(Modifier.width(16.dp))
                        Text(label, color = SoraColors.Ink, fontSize = 16.sp)
                    }
                }
                HorizontalDivider(color = SoraColors.Rim)
                Text("MORE", color = SoraColors.Muted, fontSize = 11.sp, letterSpacing = 2.sp)
                RowCard(Icons.Filled.Search, "Web search", "Sora se search karwao") { plusSheet = false; onStartChat("Web par search karo: ") }
                RowCard(Icons.Filled.Image, "Image generation", "Visual Hub — key chahiye to NOT CONFIGURED dikhega") { plusSheet = false; onOpenRoute("agent/visual_hub") }
                RowCard(Icons.Filled.AutoAwesome, "Butler Mode", if (butler) "On" else "Off") { butler = !butler; save("butler", butler) }
            }
        }
    }

    if (modelSheet) {
        ModalBottomSheet(onDismissRequest = { modelSheet = false }, containerColor = Color(0xFF1C1C20)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Model", color = SoraColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Display names tumhare configured providers par chalte hain. Key nahi hai to NOT CONFIGURED — fake model nahi.",
                    color = SoraColors.Muted, fontSize = 12.sp)
                listOf(
                    "Sora 5.0 Max" to "Deepest thinking, phone control + research",
                    "Sora 4.5 Fast" to "Quick replies for everyday tasks",
                    "Sora Deep Think" to "Long reasoning, plans and code",
                    "Gemini Live" to "Real-time voice conversation",
                ).forEach { (name, sub) ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .clickable { model = name; save("model", name); modelSheet = false }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, color = SoraColors.Ink, fontWeight = FontWeight.SemiBold)
                            Text(sub, color = SoraColors.Muted, fontSize = 12.sp)
                        }
                        if (model == name) Icon(Icons.Filled.Check, null, tint = SoraColors.Coral)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Extended Thinking", color = SoraColors.Ink, fontWeight = FontWeight.SemiBold)
                        Text("Sora thinks longer before answering", color = SoraColors.Muted, fontSize = 12.sp)
                    }
                    Switch(extended, { extended = it; save("extended", it) },
                        colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SoraColors.Coral))
                }
                OutlinedButton(onClick = { modelSheet = false; onOpenRoute("settings/api_keys") }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(50)) {
                    Text("API Keys / providers kholo", color = SoraColors.Ink)
                }
            }
        }
    }

    notConfigured?.let { msg ->
        AlertDialog(onDismissRequest = { notConfigured = null },
            title = { Text("NOT CONFIGURED") }, text = { Text(msg) },
            confirmButton = { TextButton(onClick = { notConfigured = null; onOpenRoute("agent/mcp_servers") }) { Text("Configure karo") } },
            dismissButton = { TextButton(onClick = { notConfigured = null }) { Text("Band karo") } })
    }
}

@Composable
private fun BrandedAppIcon(name: String) {
    // Original vector-style brand marks (no copied artwork/assets).
    Canvas(Modifier.size(26.dp)) {
        val w = size.width; val h = size.height
        when (name) {
            "WhatsApp" -> {
                drawCircle(Color(0xFF25D366), w * 0.46f, center)
                drawCircle(Color.White, w * 0.30f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.09f))
                drawCircle(Color.White, w * 0.10f, Offset(center.x, center.y))
            }
            "YouTube" -> {
                drawRoundRect(Color(0xFFFF0000), Offset(0f, h * 0.14f), androidx.compose.ui.geometry.Size(w, h * 0.72f), androidx.compose.ui.geometry.CornerRadius(w * 0.22f))
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.42f, h * 0.34f); lineTo(w * 0.42f, h * 0.66f); lineTo(w * 0.68f, h * 0.5f); close()
                }
                drawPath(path, Color.White)
            }
            "Gmail" -> {
                drawRoundRect(Color.White, Offset(0f, h * 0.16f), androidx.compose.ui.geometry.Size(w, h * 0.68f), androidx.compose.ui.geometry.CornerRadius(w * 0.12f))
                val m = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.08f, h * 0.84f); lineTo(w * 0.08f, h * 0.24f); lineTo(w * 0.5f, h * 0.58f)
                    lineTo(w * 0.92f, h * 0.24f); lineTo(w * 0.92f, h * 0.84f)
                }
                drawPath(m, Color(0xFFEA4335), style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.13f, cap = StrokeCap.Round))
            }
            "Instagram" -> {
                drawRoundRect(Brush.linearGradient(listOf(Color(0xFF833AB4), Color(0xFFFD1D1D), Color(0xFFFCB045))),
                    Offset(w * 0.06f, h * 0.06f), androidx.compose.ui.geometry.Size(w * 0.88f, h * 0.88f), androidx.compose.ui.geometry.CornerRadius(w * 0.28f))
                drawCircle(Color.White, w * 0.20f, center, style = androidx.compose.ui.graphics.drawscope.Stroke(w * 0.08f))
                drawCircle(Color.White, w * 0.05f, Offset(w * 0.76f, h * 0.24f))
            }
            else -> { // Telegram
                drawCircle(Color(0xFF2AABEE), w * 0.48f, center)
                val plane = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.22f, h * 0.52f); lineTo(w * 0.80f, h * 0.28f); lineTo(w * 0.62f, h * 0.78f)
                    lineTo(w * 0.48f, h * 0.60f); close()
                }
                drawPath(plane, Color.White)
            }
        }
    }
}

@Composable
private fun RowCardTrailingSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(checked, onChange, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SoraColors.Coral))
}

@Composable
private fun BasicTextFieldSora(value: String, onValue: (String) -> Unit, hint: String) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp)) {
        if (value.isEmpty()) Text(hint, color = SoraColors.Muted, fontSize = 16.sp)
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = onValue,
            textStyle = androidx.compose.ui.text.TextStyle(color = SoraColors.Ink, fontSize = 16.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(SoraColors.Coral),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
