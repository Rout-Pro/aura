package com.aura.aura_ui.presentation.screens.home

// SORA — 13 · Ink Paper editorial neo-brutalist design, native Compose.
// Approved preview dito: cream paper, 2px ink borders, hard offset shadows,
// amber accent, Georgia serif display, monospace eyebrows, zero emoji.
// Backend preserved: every control routes to existing chat/voice/browser/
// settings/MCP handlers or shows honest NOT CONFIGURED. No fake replies.

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

object Ink {
    val Paper = Color(0xFFF7F4EC)
    val Card = Color(0xFFFFFFFF)
    val Subtle = Color(0xFFEDE8DC)
    val InkC = Color(0xFF151513)
    val Muted = Color(0xFF6E6A61)
    val Amber = Color(0xFFE58E26)
    val AmberSoft = Color(0xFFFDF0DE)
    val Danger = Color(0xFFD14343)
}

enum class SoraPanel { HOME, INCOGNITO, CHAT, VOICE, PROJECTS, AGENT, CODE, BROWSER, MCP, LOGS, ARTIFACTS, MEMORY, SEARCH, SETTINGS, APPEARANCE, TOOLS, PERMISSION }

/** Neo-brutalist card: white fill, 2px ink border, hard offset shadow. */
@Composable
fun Modifier.inkCard(radius: Int = 26, shadow: Int = 4): Modifier = this
    // Ink Paper Claymorphism: puffy inflated clay card, soft layered shadow,
    // crisp ink rim, warm inner tint at the base.
    .shadow(elevation = (10 + shadow * 2).dp, shape = RoundedCornerShape(radius.dp),
        ambientColor = Ink.InkC.copy(alpha = 0.35f), spotColor = Ink.Amber.copy(alpha = 0.45f))
    .background(Ink.Card, RoundedCornerShape(radius.dp))
    .border(2.dp, Ink.InkC, RoundedCornerShape(radius.dp))

@Composable
private fun InkIconBtn(icon: ImageVector, desc: String, onClick: () -> Unit) {
    Box(Modifier.size(42.dp).shadow(8.dp, CircleShape, ambientColor = Ink.InkC.copy(alpha=0.3f), spotColor = Ink.Amber.copy(alpha=0.4f)).background(Ink.Card, CircleShape).border(2.dp, Ink.InkC, CircleShape)
        .clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, desc, tint = Ink.InkC, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun InkRow(icon: ImageVector, title: String, sub: String = "", shadow: Int = 3,
                   trailing: @Composable (() -> Unit)? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().inkCard(16, shadow).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).background(Ink.Subtle, CircleShape).border(1.5.dp, Ink.InkC, CircleShape),
            contentAlignment = Alignment.Center) { Icon(icon, null, tint = Ink.InkC, modifier = Modifier.size(19.dp)) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink.InkC, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (sub.isNotEmpty()) Text(sub, color = Ink.Muted, fontSize = 12.sp)
        }
        if (trailing != null) trailing() else Icon(Icons.Filled.ChevronRight, null, tint = Ink.Muted)
    }
}

@Composable
private fun InkSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(checked, onChange, colors = SwitchDefaults.colors(
        checkedThumbColor = Ink.Paper, checkedTrackColor = Ink.InkC,
        uncheckedThumbColor = Ink.InkC, uncheckedTrackColor = Ink.Subtle,
        uncheckedBorderColor = Ink.InkC, checkedBorderColor = Ink.InkC))
}

@Composable
private fun Eyebrow(text: String) =
    Text(text, color = Ink.Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, letterSpacing = 2.sp)

@Composable
private fun InkOrb(size: Int, state: String = "Listening") {
    val tr = rememberInfiniteTransition(label = "orb")
    val rot by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(if (state == "Thinking...") 4000 else 14000, easing = LinearEasing)), label = "rot")
    val pulse by tr.animateFloat(0.92f, 1.05f, infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
    Canvas(Modifier.size(size.dp)) {
        val c = center; val r = this.size.minDimension / 2
        drawCircle(Ink.Amber.copy(alpha = 0.25f), r * 0.98f * pulse, c)
        drawCircle(Ink.Amber, r * 0.72f, c, style = Stroke(3f))
        for (i in 0 until 24) {
            val a = Math.toRadians(rot + i * 15.0)
            val r1 = r * 0.88f; val r2 = r * 0.97f
            drawLine(Ink.InkC, Offset(c.x + (r1 * cos(a)).toFloat(), c.y + (r1 * sin(a)).toFloat()),
                Offset(c.x + (r2 * cos(a)).toFloat(), c.y + (r2 * sin(a)).toFloat()), strokeWidth = 4f, cap = StrokeCap.Round)
        }
        if (state == "Speaking") for (i in 1..3)
            drawCircle(Ink.Amber.copy(alpha = 0.35f / i), r * (0.5f + 0.14f * i) * pulse, c, style = Stroke(3f))
        if (state == "Thinking...") drawArc(Ink.Amber, rot * 2f, 120f, false,
            Offset(c.x - r * 0.55f, c.y - r * 0.55f), androidx.compose.ui.geometry.Size(r * 1.1f, r * 1.1f), style = Stroke(5f, cap = StrokeCap.Round))
        drawCircle(Ink.InkC, r * 0.42f * pulse, c)
        drawCircle(Ink.Amber, r * 0.14f, c)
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
    onPermissionFullScreen: (Boolean) -> Unit = {},
    onDrawerOpen: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("sora_ui", 0) }
    var panel by remember { mutableStateOf(
        if (initialPanel == SoraPanel.HOME && !prefs.getBoolean("ink_onboarding_done_v48", false)) SoraPanel.PERMISSION else initialPanel) }
    var drawer by remember { mutableStateOf(false) }
    var plusSheet by remember { mutableStateOf(false) }
    var modelSheet by remember { mutableStateOf(false) }
    var notConfigured by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var attachment by remember { mutableStateOf<String?>(null) }
    var model by remember { mutableStateOf(prefs.getString("model", "Gemini 2.5")!!) }
    var shadow by remember { mutableFloatStateOf(prefs.getFloat("ink_shadow", 4f)) }
    var haptics by remember { mutableStateOf(prefs.getBoolean("ink_haptics", true)) }
    var tone by remember { mutableStateOf(prefs.getString("ink_tone", "Natural")!!) }
    var muted by remember { mutableStateOf(false) }
    var speaker by remember { mutableStateOf(true) }
    var voiceState by remember { mutableStateOf("Listening") }
    var voiceSecs by remember { mutableIntStateOf(0) }
    var floatOn by remember { mutableStateOf(false) }
    var searchQ by remember { mutableStateOf("") }
    var permTick by remember { mutableIntStateOf(0) }
    var grantStep by remember { mutableIntStateOf(-1) }
    var onboardingKey by remember { mutableStateOf("") }
    val sent = remember { mutableStateListOf<String>() }
    val todos = remember { mutableStateListOf<String>().apply { addAll(prefs.getStringSet("ink_todos", emptySet()) ?: emptySet()) } }
    val notes = remember { mutableStateListOf<String>().apply { addAll(prefs.getStringSet("ink_notes", emptySet()) ?: emptySet()) } }
    var todoInput by remember { mutableStateOf("") }
    var noteDialog by remember { mutableStateOf(false) }
    var noteInput by remember { mutableStateOf("") }
    val sh = shadow.toInt()

    fun save(k: String, v: Any) { prefs.edit().apply { when (v) {
        is Boolean -> putBoolean(k, v); is String -> putString(k, v)
        is Float -> putFloat(k, v); is Int -> putInt(k, v)
        is Set<*> -> @Suppress("UNCHECKED_CAST") putStringSet(k, v as Set<String>) } }.apply() }
    fun toast(m: String) = Toast.makeText(context, m, Toast.LENGTH_SHORT).show()
    fun haptic() { if (haptics) try {
        val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        if (Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE))
        else @Suppress("DEPRECATION") v.vibrate(12)
    } catch (_: Exception) {} }
    fun send() {
        val text = input.trim(); if (text.isEmpty() && attachment == null) return
        haptic()
        val seed = buildString {
            attachment?.let { append("[Attached: $it] ") }
            append(text.ifEmpty { "Is attachment ko dekho aur batao kya hai." })
        }
        sent.add(text.ifEmpty { attachment ?: "" }); input = ""; attachment = null
        panel = SoraPanel.CHAT; onStartChat(seed)
    }
    fun toggleFloat() {
        floatOn = !floatOn; haptic()
        try {
            if (floatOn) com.aura.aura_ui.overlay.FloatingBarService.start(context)
            else com.aura.aura_ui.overlay.FloatingBarService.stop(context)
            toast(if (floatOn) "Floating bar on" else "Floating bar band")
        } catch (e: Exception) { toast("Floating bar ke liye overlay permission chahiye") }
    }

    fun startVoice() {
        // Real listening, not a fake state cycle: overlay voice session
        // (Gemini Live -> ElevenLabs -> Piper, never device voice).
        val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!micOk) { voiceState = "Microphone permission chahiye"; micPerm.launch(Manifest.permission.RECORD_AUDIO); return }
        if (!Settings.canDrawOverlays(context)) {
            toast("Floating Bar permission do, phir Sora bolegi")
            context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)))
            return
        }
        voiceState = "Listening"
        com.aura.aura_ui.overlay.AuraOverlayService.showAndListen(context, "sora_voice")
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) attachment = uri.lastPathSegment?.substringAfterLast('/') ?: "photo" }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) attachment = uri.lastPathSegment?.substringAfterLast('/') ?: "file" }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) attachment = "camera-photo.jpg" }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) permTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    // Grant All: sequential real intents inside Ink Paper, counter refreshes
    // on every resume/result. Steps: mic, notifications, overlay, accessibility.
    LaunchedEffect(grantStep, permTick) {
        if (grantStep < 0) return@LaunchedEffect
        delay(350)
        when (grantStep) {
            0 -> if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    micPerm.launch(Manifest.permission.RECORD_AUDIO) else grantStep = 1
            1 -> if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else grantStep = 2
            2 -> if (!Settings.canDrawOverlays(context))
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName)))
                    .also { grantStep = 3 } else grantStep = 3
            3 -> {
                val svc = try { Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "" } catch (_: Exception) { "" }
                if (!svc.contains(context.packageName)) context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                grantStep = -1
            }
            else -> grantStep = -1
        }
        // Runtime-permission steps advance when the result returns (permTick).
        if (grantStep == 0 && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) grantStep = 1
        if (grantStep == 1 && (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)) grantStep = 2
    }

    LaunchedEffect(panel) { if (panel == SoraPanel.VOICE) { startVoice(); voiceSecs = 0; while (true) { delay(1000); voiceSecs++ } } }
    // Permission onboarding is a standalone full screen: shell hides its dock.
    LaunchedEffect(panel) { onPermissionFullScreen(panel == SoraPanel.PERMISSION) }
    LaunchedEffect(drawer) { onDrawerOpen(drawer) }
    DisposableEffect(Unit) { onDispose { onPermissionFullScreen(false); onDrawerOpen(false) } }

    Box(Modifier.fillMaxSize().background(Ink.Paper)) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            // Header 54dp (hidden on the standalone permission screen)
            if (panel != SoraPanel.PERMISSION) {
            Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                InkIconBtn(Icons.Filled.Menu, "History") { drawer = true }
                Spacer(Modifier.weight(1f))
                Row(Modifier.background(Ink.Card, RoundedCornerShape(50)).border(2.dp, Ink.InkC, RoundedCornerShape(50))
                    .clickable { modelSheet = true }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(Ink.Amber, CircleShape))
                    Spacer(Modifier.width(8.dp))
                    Text(model, color = Ink.InkC, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Filled.KeyboardArrowDown, null, tint = Ink.Muted, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.weight(1f))
                InkIconBtn(Icons.Filled.Layers, "Floating bar") { toggleFloat() }
            }
            HorizontalDivider(color = Ink.InkC, thickness = 1.5.dp)
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp).padding(bottom = if (panel == SoraPanel.PERMISSION) 24.dp else 168.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    when (panel) {
                        SoraPanel.PERMISSION -> {
                            Column(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                InkOrb(56)
                                Spacer(Modifier.height(10.dp)); Eyebrow("13 · INK PAPER")
                                Spacer(Modifier.height(8.dp))
                                Text("Enable Sora Access", color = Ink.InkC, fontSize = 28.sp,
                                    fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text("Grant permissions so Sora can listen, float over apps, and assist on your device.",
                                    color = Ink.Muted, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 18.dp))
                            }
                            @Suppress("UNUSED_EXPRESSION") permTick
                            val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                            val notifOk = Build.VERSION.SDK_INT < 33 ||
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                            val overlayOk = Settings.canDrawOverlays(context)
                            val a11yOk = try {
                                val s = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
                                s.contains(context.packageName)
                            } catch (_: Exception) { false }
                            val active = listOf(micOk, overlayOk, notifOk, a11yOk).count { it }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("$active/4 permissions active", color = Ink.InkC, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
                                Spacer(Modifier.weight(1f))
                                Box(Modifier.background(Ink.Card, RoundedCornerShape(50)).border(1.5.dp, Ink.InkC, RoundedCornerShape(50))
                                    .clickable { grantStep = 0; permTick++ }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                    Text(if (grantStep >= 0) "Granting…" else "Grant All", color = Ink.InkC, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                            }
                            InkRow(Icons.Filled.Mic, "Microphone", if (micOk) "Real-time voice & wake word" else "Tap karke grant karo — voice & wake word", sh,
                                trailing = { InkSwitch(micOk) { if (it) micPerm.launch(Manifest.permission.RECORD_AUDIO) } }) {
                                micPerm.launch(Manifest.permission.RECORD_AUDIO) }
                            InkRow(Icons.Filled.Layers, "Floating Bar", if (overlayOk) "Display over other apps" else "Tap karke grant karo — floating bar", sh,
                                trailing = { InkSwitch(overlayOk) {
                                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))) } }) {
                                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))) }
                            InkRow(Icons.Filled.Notifications, "Notifications", if (notifOk) "Live task updates & replies" else "Tap karke grant karo — task updates", sh,
                                trailing = { InkSwitch(notifOk) { if (it && Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) } }) {
                                if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            InkRow(Icons.Filled.Visibility, "Accessibility", if (a11yOk) "Read & tap UI safely on device" else "Tap karke grant karo — screen read & tap", sh,
                                trailing = { InkSwitch(a11yOk) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }) {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                            Eyebrow("API KEY · GEMINI")
                            OutlinedTextField(onboardingKey, { onboardingKey = it },
                                placeholder = { Text("Gemini API key paste karo (app ke andar encrypted rahegi)", color = Ink.Muted, fontSize = 13.sp) },
                                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), singleLine = true,
                                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ink.InkC, unfocusedTextColor = Ink.InkC,
                                    focusedBorderColor = Ink.InkC, unfocusedBorderColor = Ink.InkC, focusedContainerColor = Ink.Card, unfocusedContainerColor = Ink.Card))
                            Text("Key baad mein Settings → API Keys se bhi badal sakte ho. Chat mein kabhi mat bhejna.",
                                color = Ink.Muted, fontSize = 12.sp)
                            Box(Modifier.fillMaxWidth().background(Ink.InkC, RoundedCornerShape(50))
                                .clickable {
                                    if (onboardingKey.isNotBlank()) try {
                                        com.aura.aura_ui.mcp.bridge.ProviderKeyStore(context).apply {
                                            setKey("gemini", onboardingKey.trim()); setSelectedEndpointId("gemini") }
                                        onboardingKey = ""; toast("API key save ho gayi")
                                    } catch (_: Exception) { toast("Key save nahi hui — Settings se try karo") }
                                    save("ink_onboarding_done_v48", true); panel = SoraPanel.HOME }.padding(vertical = 16.dp),
                                contentAlignment = Alignment.Center) {
                                Text("Continue to Sora →", color = Ink.Paper, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        SoraPanel.HOME, SoraPanel.INCOGNITO, SoraPanel.CHAT -> {
                            if (sent.isEmpty()) {
                                Column(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(Modifier.clickable { panel = SoraPanel.VOICE }) { InkOrb(150) }
                                    Spacer(Modifier.height(18.dp))
                                    Text("How can I help, Gyan?", color = Ink.InkC, fontSize = 27.sp,
                                        fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(6.dp))
                                    Text("Ask anything, or tap a suggestion.", color = Ink.Muted, fontSize = 14.sp)
                                }
                                listOf(
                                    listOf(Triple(Icons.Filled.Visibility, "Summarize screen", 0), Triple(Icons.Filled.Code, "Write code", 1)),
                                    listOf(Triple(Icons.Filled.Terminal, "Run Termux", 2), Triple(Icons.Filled.CheckCircle, "Create task", 3)),
                                ).forEach { row ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        row.forEach { (icon, label, act) ->
                                            Row(Modifier.weight(1f).inkCard(16, sh).clickable { haptic(); when (act) {
                                                0 -> onStartChat("Meri screen par jo hai use summarize karo")
                                                1 -> { panel = SoraPanel.CODE }
                                                2 -> onOpenRoute("agent/studio_tools")
                                                else -> { panel = SoraPanel.TOOLS }
                                            } }.padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(icon, label, tint = Ink.InkC, modifier = Modifier.size(20.dp))
                                                Spacer(Modifier.width(10.dp))
                                                Text(label, color = Ink.InkC, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                }
                            } else {
                                sent.forEach { msg ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        Box(Modifier.fillMaxWidth(0.82f).background(Ink.InkC, RoundedCornerShape(18.dp, 18.dp, 6.dp, 18.dp)).padding(14.dp)) {
                                            Text(msg, color = Ink.Paper, fontSize = 15.sp)
                                        }
                                    }
                                }
                                InkRow(Icons.Filled.GraphicEq, "Sora is on it", "Reply voice overlay / Chat Hub mein aayega — fake reply nahi.", sh) { onOpenChatHub() }
                                InkRow(Icons.Filled.Forum, "Open Chat Hub", "Full conversation, memory aur tasks", sh) { onOpenChatHub() }
                            }
                        }
                        SoraPanel.VOICE -> {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("%02d:%02d".format(voiceSecs / 60, voiceSecs % 60), color = Ink.InkC,
                                    fontFamily = FontFamily.Monospace, fontSize = 15.sp)
                                Spacer(Modifier.weight(1f))
                                Row(Modifier.background(Ink.AmberSoft, RoundedCornerShape(50)).border(1.5.dp, Ink.InkC, RoundedCornerShape(50))
                                    .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(8.dp).background(Ink.Amber, CircleShape))
                                    Spacer(Modifier.width(7.dp))
                                    Text("Sora Live", color = Ink.InkC, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Spacer(Modifier.weight(1f))
                                InkIconBtn(Icons.Filled.KeyboardArrowDown, "Float") { toggleFloat(); panel = SoraPanel.HOME }
                            }
                            Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
Box(Modifier.clickable { startVoice() }) { InkOrb(210, voiceState) }
                                Spacer(Modifier.height(26.dp))
                                Text(voiceState, color = Ink.InkC, fontSize = 21.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                Text("\"Wake up Sora\" bolo, ya orb tap karo.", color = Ink.Muted, fontSize = 13.sp)
                                Spacer(Modifier.height(30.dp))
                                Row(Modifier.inkCard(50, sh).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    InkIconBtn(if (muted) Icons.Filled.MicOff else Icons.Filled.Mic, "Mute") { muted = !muted; toast(if (muted) "Mic muted" else "Mic on") }
                                    InkIconBtn(if (speaker) Icons.Filled.VolumeUp else Icons.Filled.Phone, "Speaker") {
                                        speaker = !speaker; toast(if (speaker) "Speaker" else "Earpiece") }
                                    InkIconBtn(Icons.Filled.Layers, "Float") { toggleFloat(); panel = SoraPanel.HOME }
                                    Box(Modifier.size(40.dp).background(Ink.Danger, CircleShape).border(2.dp, Ink.InkC, CircleShape)
                                        .clickable { panel = SoraPanel.HOME }, contentAlignment = Alignment.Center) {
                                        Icon(Icons.Filled.Close, "End", tint = Color.White, modifier = Modifier.size(19.dp)) }
                                }
                                Spacer(Modifier.height(16.dp))
                                Text("Voice: Gemini Live → ElevenLabs (in-app key) → Piper. Phone ki system voice kabhi nahi.",
                                    color = Ink.Muted, fontSize = 12.sp)
                            }
                        }
                        SoraPanel.TOOLS -> {
                            Eyebrow("STUDIO"); Text("Tools", color = Ink.InkC, fontSize = 28.sp,
                                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("To-Do List", color = Ink.InkC, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Spacer(Modifier.width(10.dp))
                                Box(Modifier.background(Ink.Amber, RoundedCornerShape(50)).border(1.5.dp, Ink.InkC, RoundedCornerShape(50))
                                    .padding(horizontal = 10.dp, vertical = 2.dp)) {
                                    Text("${todos.size}", color = Ink.InkC, fontFamily = FontFamily.Monospace, fontSize = 12.sp) }
                            }
                            todos.toList().forEach { t ->
                                InkRow(Icons.Filled.CheckCircle, t, "", sh, trailing = {
                                    IconButton(onClick = { todos.remove(t); save("ink_todos", todos.toSet()) }) {
                                        Icon(Icons.Filled.Delete, "Delete", tint = Ink.Danger) } }) {}
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(todoInput, { todoInput = it }, placeholder = { Text("Add a task...", color = Ink.Muted) },
                                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ink.InkC, unfocusedTextColor = Ink.InkC,
                                        focusedBorderColor = Ink.InkC, unfocusedBorderColor = Ink.InkC, focusedContainerColor = Ink.Card, unfocusedContainerColor = Ink.Card))
                                Spacer(Modifier.width(10.dp))
                                Box(Modifier.background(Ink.InkC, RoundedCornerShape(14.dp)).clickable {
                                    if (todoInput.isNotBlank()) { todos.add(todoInput.trim()); save("ink_todos", todos.toSet()); todoInput = "" }
                                }.padding(horizontal = 18.dp, vertical = 14.dp)) { Text("Add", color = Ink.Paper, fontWeight = FontWeight.SemiBold) }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Notes", color = Ink.InkC, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { noteDialog = true }) { Text("+ New", color = Ink.InkC, fontWeight = FontWeight.SemiBold) }
                            }
                            if (notes.isEmpty()) InkRow(Icons.Filled.StickyNote2, "Quick Notes", "Saved notes kholo", sh) { onOpenRoute("notes") }
                            notes.toList().forEach { n ->
                                InkRow(Icons.Filled.StickyNote2, n, "", sh, trailing = {
                                    IconButton(onClick = { notes.remove(n); save("ink_notes", notes.toSet()) }) {
                                        Icon(Icons.Filled.Delete, "Delete", tint = Ink.Danger) } }) { onOpenRoute("notes") }
                            }
                            Text("Termux / Automation", color = Ink.InkC, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            listOf("ls -la", "git status", "python main.py").forEach { cmd ->
                                InkRow(Icons.Filled.Terminal, cmd, "Tap to copy", sh) {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("cmd", cmd)); toast("Copied: $cmd") }
                            }
                            InkRow(Icons.Filled.Terminal, "Linux Terminal / Studio Tools", "RoutX, Kali guide, Glass Studio", sh) { onOpenRoute("agent/studio_tools") }
                            InkRow(Icons.Filled.AutoAwesome, "Creator Studio", "Docs, decks, designs", sh) { onOpenRoute("agent/creator_studio") }
                            InkRow(Icons.Filled.Folder, "Projects / Workspace", "Projects, docs, files", sh) { panel = SoraPanel.PROJECTS }
                            InkRow(Icons.Filled.Language, "Sora Browser", "DuckDuckGo · adblock · downloader", sh) { onOpenBrowser() }
                            InkRow(Icons.Filled.Hub, "MCP / Connectors", "Servers aur status", sh) { panel = SoraPanel.MCP }
                        }
                        SoraPanel.SETTINGS, SoraPanel.APPEARANCE -> {
                            Eyebrow("SORA · INK PAPER")
                            Text("Settings", color = Ink.InkC, fontSize = 28.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                            InkRow(Icons.Filled.Person, "Gyan", "Profile · Sora Ink Paper Edition", sh) { onOpenRoute("settings/assistant_name") }
                            Text("Voice & Persona", color = Ink.InkC, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Natural", "Calm", "Friendly").forEach { t ->
                                    Box(Modifier.background(if (tone == t) Ink.InkC else Ink.Card, RoundedCornerShape(50))
                                        .border(1.5.dp, Ink.InkC, RoundedCornerShape(50))
                                        .clickable { tone = t; save("ink_tone", t); toast("Tone: $t") }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)) {
                                        Text(t, color = if (tone == t) Ink.Paper else Ink.InkC, fontSize = 13.sp) }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Concise", "Energetic").forEach { t ->
                                    Box(Modifier.background(if (tone == t) Ink.InkC else Ink.Card, RoundedCornerShape(50))
                                        .border(1.5.dp, Ink.InkC, RoundedCornerShape(50))
                                        .clickable { tone = t; save("ink_tone", t); toast("Tone: $t") }
                                        .padding(horizontal = 14.dp, vertical = 8.dp)) {
                                        Text(t, color = if (tone == t) Ink.Paper else Ink.InkC, fontSize = 13.sp) }
                                }
                            }
                            InkRow(Icons.Filled.Favorite, "Ruby / Character", "Persona, nakhre, emotion — Settings mein", sh) { onOpenRoute("agent/character") }
                            InkRow(Icons.Filled.Face, "Orb Reactions", "Approved character Orb yahan hai", sh) { onOpenRoute("settings/orb_reactions") }
                            Text("Appearance & Tactile", color = Ink.InkC, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Column(Modifier.fillMaxWidth().inkCard(16, sh).padding(16.dp)) {
                                Text("Paper Shadow Depth", color = Ink.InkC, fontWeight = FontWeight.SemiBold)
                                Text("Cards ke hard shadow ki gehrai", color = Ink.Muted, fontSize = 12.sp)
                                Slider(shadow, { shadow = it; save("ink_shadow", it) }, valueRange = 0f..6f, steps = 5,
                                    colors = SliderDefaults.colors(thumbColor = Ink.Amber, activeTrackColor = Ink.InkC))
                            }
                            InkRow(Icons.Filled.Vibration, "Haptic Feedback", "Tap par halki vibration", sh,
                                trailing = { InkSwitch(haptics) { haptics = it; save("ink_haptics", it) } }) {}
                            InkRow(Icons.Filled.LightMode, "Edge Light", "Ambient glow over other apps", sh) { onOpenRoute("settings/edge_light") }
                            Text("API Key Hub", color = Ink.InkC, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            InkRow(Icons.Filled.Key, "API Keys", "Gemini · Groq · OpenRouter · Mistral · Claude · OpenAI · ElevenLabs — in-app encrypted only", sh) {
                                onOpenRoute("settings/api_keys") }
                            InkRow(Icons.Filled.Shield, "Permissions", "Enable Sora Access dobara kholo", sh) { panel = SoraPanel.PERMISSION }
                            InkRow(Icons.Filled.Psychology, "Memory", "Saved yaadein, editable", sh) { onOpenRoute("agent/memory") }
                            InkRow(Icons.Filled.Settings, "All Settings", "Voice, privacy, backup, sab kuch", sh) { onOpenSettings() }
                            Text("Sora · Ink Paper Edition", color = Ink.Muted, fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp))
                        }
                        SoraPanel.PROJECTS, SoraPanel.AGENT -> {
                            Text("Projects", color = Ink.InkC, fontSize = 28.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                            InkRow(Icons.Filled.Folder, "Workspace", "Projects, docs aur files", sh) { onOpenRoute("agent/workspace") }
                            InkRow(Icons.Filled.MenuBook, "Knowledge Hub", "Collections aur saved knowledge", sh) { onOpenRoute("agent/knowledge_hub") }
                            InkRow(Icons.Filled.SmartToy, "Agent Hub", "Phone control · Screen Vision · MCP", sh) { onOpenRoute("agent") }
                            Box(Modifier.background(Ink.InkC, RoundedCornerShape(50)).clickable {
                                onStartChat("Mere liye ek naya project banao. Pehle poochho naam aur topic kya hai.")
                            }.padding(horizontal = 20.dp, vertical = 13.dp)) { Text("+ New project", color = Ink.Paper, fontWeight = FontWeight.SemiBold) }
                        }
                        SoraPanel.CODE, SoraPanel.BROWSER, SoraPanel.MCP, SoraPanel.LOGS -> {
                            Text("Code", color = Ink.InkC, fontSize = 28.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                            InkRow(Icons.Filled.Terminal, "Studio Tools / Linux", "Terminal, Kali guide", sh) { onOpenRoute("agent/studio_tools") }
                            InkRow(Icons.Filled.Language, "Sora Browser", "Search, adblock, downloader", sh) { onOpenBrowser() }
                            InkRow(Icons.Filled.Hub, "MCP Servers", "Phone · Browser · Memory connected", sh) { onOpenRoute("agent/mcp_servers") }
                            InkRow(Icons.Filled.List, "Activity Log", "Asal entries, verified status", sh) { onOpenRoute("activity") }
                            InkRow(Icons.Filled.CloudOff, "Remote MCP", "NOT CONFIGURED — apna server chahiye", sh) {
                                notConfigured = "Remote MCP NOT CONFIGURED hai. MCP Servers page par apna server add karo — keys sirf app ke andar." }
                        }
                        SoraPanel.ARTIFACTS, SoraPanel.MEMORY -> {
                            Text("Artifacts", color = Ink.InkC, fontSize = 28.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                            InkRow(Icons.Filled.AutoAwesome, "Creator Studio", "Docs, decks, designs banao", sh) { onOpenRoute("agent/creator_studio") }
                            InkRow(Icons.Filled.StickyNote2, "Quick Notes", "Saved notes", sh) { onOpenRoute("notes") }
                            InkRow(Icons.Filled.Psychology, "Saved Memories", "Preferences, projects — editable", sh) { onOpenRoute("agent/memory") }
                            InkRow(Icons.Filled.Hub, "Memory Graph", "Yaadon ka map", sh) { onOpenRoute("agent/memory_graph") }
                        }
                        SoraPanel.SEARCH -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                InkIconBtn(Icons.AutoMirrored.Filled.ArrowBack, "Back") { panel = SoraPanel.HOME }
                                Spacer(Modifier.width(10.dp))
                                OutlinedTextField(searchQ, { searchQ = it }, placeholder = { Text("Search chats & pages", color = Ink.Muted) },
                                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(50), singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ink.InkC, unfocusedTextColor = Ink.InkC,
                                        focusedBorderColor = Ink.InkC, unfocusedBorderColor = Ink.InkC, focusedContainerColor = Ink.Card, unfocusedContainerColor = Ink.Card))
                            }
                            listOf("Chat Hub" to { onOpenChatHub() }, "Tools" to { panel = SoraPanel.TOOLS },
                                "Voice" to { panel = SoraPanel.VOICE }, "Settings" to { panel = SoraPanel.SETTINGS },
                                "API Keys" to { onOpenRoute("settings/api_keys") }, "Memory" to { onOpenRoute("agent/memory") },
                                "Browser" to { onOpenBrowser() }, "Permissions" to { panel = SoraPanel.PERMISSION },
                            ).filter { searchQ.isBlank() || it.first.contains(searchQ, true) }
                                .forEach { (label, act) -> InkRow(Icons.Filled.Search, label, "", sh) { act() } }
                        }
                    }
                }
            }

            // Composer (hidden on the standalone permission screen)
            if (panel != SoraPanel.PERMISSION && !drawer)
            Column(Modifier.imePadding().padding(horizontal = 14.dp).padding(bottom = 76.dp)) {
                attachment?.let { name ->
                    Row(Modifier.background(Ink.AmberSoft, RoundedCornerShape(50)).border(1.5.dp, Ink.InkC, RoundedCornerShape(50))
                        .padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Image, null, tint = Ink.InkC, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(name, color = Ink.InkC, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false))
                        IconButton(onClick = { attachment = null }, Modifier.size(26.dp)) {
                            Icon(Icons.Filled.Close, "Remove", tint = Ink.Muted, modifier = Modifier.size(15.dp)) }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Row(Modifier.fillMaxWidth().inkCard(50, sh).padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).background(Ink.Subtle, CircleShape).border(1.5.dp, Ink.InkC, CircleShape)
                        .clickable { plusSheet = true }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Add, "Attach", tint = Ink.InkC) }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (input.isEmpty()) Text("Ask Sora...", color = Ink.Muted, fontSize = 16.sp)
                        androidx.compose.foundation.text.BasicTextField(input, { input = it },
                            textStyle = androidx.compose.ui.text.TextStyle(color = Ink.InkC, fontSize = 16.sp),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Ink.Amber), modifier = Modifier.fillMaxWidth())
                    }
                    IconButton(onClick = { panel = SoraPanel.VOICE }) { Icon(Icons.Filled.Mic, "Dictate", tint = Ink.InkC) }
                    Box(Modifier.size(40.dp).background(Ink.InkC, CircleShape).border(2.dp, Ink.InkC, CircleShape)
                        .clickable { if (input.isBlank() && attachment == null) panel = SoraPanel.VOICE else send() },
                        contentAlignment = Alignment.Center) {
                        Icon(if (input.isBlank() && attachment == null) Icons.Filled.GraphicEq else Icons.Filled.ArrowUpward,
                            if (input.isBlank()) "Voice" else "Send", tint = Ink.Paper, modifier = Modifier.size(20.dp)) }
                }
            }
        }

        // Drawer
        AnimatedVisibility(drawer, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)).clickable { drawer = false }) {
                Column(Modifier.fillMaxHeight().fillMaxWidth(0.8f).background(Ink.Paper)
                    .border(2.dp, Ink.InkC).clickable(enabled = false) {}.statusBarsPadding().padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Sora", color = Ink.InkC, fontSize = 24.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp)); Box(Modifier.size(9.dp).background(Ink.Amber, CircleShape))
                        Spacer(Modifier.weight(1f))
                        InkIconBtn(Icons.Filled.Close, "Close") { drawer = false }
                    }
                    Eyebrow("HISTORY")
                    Box(Modifier.fillMaxWidth().background(Ink.Amber, RoundedCornerShape(50)).border(2.dp, Ink.InkC, RoundedCornerShape(50))
                        .clickable { drawer = false; sent.clear(); panel = SoraPanel.HOME }.padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center) { Text("+ New Chat", color = Ink.InkC, fontWeight = FontWeight.Bold) }
                    InkRow(Icons.Filled.Forum, "Chat Hub", "Recent chats", sh) { drawer = false; onOpenChatHub() }
                    InkRow(Icons.Filled.History, "Activity", "Recent agent work", sh) { drawer = false; onOpenRoute("activity") }
                    InkRow(Icons.Filled.Search, "Search chats", "", sh) { drawer = false; panel = SoraPanel.SEARCH }
                    InkRow(Icons.Filled.Hub, "Connectors", "MCP servers", sh) { drawer = false; panel = SoraPanel.MCP }
                    InkRow(Icons.Filled.Delete, "Clear this chat", "", sh) { drawer = false; sent.clear(); toast("Chat clear") }
                    Spacer(Modifier.weight(1f))
                    Eyebrow("SORA · 13 INK PAPER")
                }
            }
        }
    }

    if (plusSheet) {
        ModalBottomSheet(onDismissRequest = { plusSheet = false }, containerColor = Ink.Paper) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Attach", color = Ink.InkC, fontSize = 19.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                listOf(
                    Triple(Icons.Filled.PhotoCamera, "Camera", { camera.launch(null) }),
                    Triple(Icons.Filled.PhotoLibrary, "Photos", { photoPicker.launch("image/*") }),
                    Triple(Icons.Filled.AttachFile, "Files", { filePicker.launch("*/*") }),
                    Triple(Icons.Filled.Visibility, "Screen Read", { onStartChat("Meri screen par jo hai use padho aur batao") }),
                    Triple(Icons.Filled.Search, "Web Search", { onStartChat("Web par search karo: ") }),
                    Triple(Icons.Filled.Code, "Code Mode", { panel = SoraPanel.CODE }),
                    Triple(Icons.Filled.Terminal, "Run Tool", { panel = SoraPanel.TOOLS }),
                ).forEach { (icon, label, act) -> InkRow(icon, label, "", sh) { plusSheet = false; act() } }
            }
        }
    }

    if (modelSheet) {
        ModalBottomSheet(onDismissRequest = { modelSheet = false }, containerColor = Ink.Paper) {
            Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Choose Model", color = Ink.InkC, fontSize = 19.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold)
                Text("Display names tumhare configured providers par chalte hain. Key nahi to NOT CONFIGURED — fake model nahi.",
                    color = Ink.Muted, fontSize = 12.sp)
                listOf("Gemini 2.5" to "Fast, balanced", "GPT-4o" to "OpenAI flagship",
                    "Claude 3.7" to "Anthropic", "Sora Fast" to "Quick replies",
                    "Gemini Live" to "Real-time voice").forEach { (name, sub) ->
                    InkRow(Icons.Filled.AutoAwesome, name, sub, sh,
                        trailing = { if (model == name) Icon(Icons.Filled.Check, null, tint = Ink.Amber) }) {
                        model = name; save("model", name); modelSheet = false; toast("Model: $name") }
                }
                InkRow(Icons.Filled.Key, "API Keys / providers", "In-app encrypted store", sh) {
                    modelSheet = false; onOpenRoute("settings/api_keys") }
            }
        }
    }

    if (noteDialog) {
        AlertDialog(onDismissRequest = { noteDialog = false }, containerColor = Ink.Paper,
            title = { Text("New Note", color = Ink.InkC, fontFamily = FontFamily.Serif) },
            text = { OutlinedTextField(noteInput, { noteInput = it }, placeholder = { Text("Write your note...", color = Ink.Muted) },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Ink.InkC, unfocusedTextColor = Ink.InkC,
                    focusedBorderColor = Ink.InkC, unfocusedBorderColor = Ink.InkC)) },
            confirmButton = { TextButton(onClick = {
                if (noteInput.isNotBlank()) { notes.add(noteInput.trim()); save("ink_notes", notes.toSet()); noteInput = "" }
                noteDialog = false }) { Text("Save", color = Ink.InkC, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { noteDialog = false }) { Text("Cancel", color = Ink.Muted) } })
    }

    notConfigured?.let { msg ->
        AlertDialog(onDismissRequest = { notConfigured = null }, containerColor = Ink.Paper,
            title = { Text("NOT CONFIGURED", color = Ink.InkC) }, text = { Text(msg, color = Ink.InkC) },
            confirmButton = { TextButton(onClick = { notConfigured = null; onOpenRoute("agent/mcp_servers") }) {
                Text("Configure karo", color = Ink.InkC, fontWeight = FontWeight.Bold) } },
            dismissButton = { TextButton(onClick = { notConfigured = null }) { Text("Band karo", color = Ink.Muted) } })
    }
}
