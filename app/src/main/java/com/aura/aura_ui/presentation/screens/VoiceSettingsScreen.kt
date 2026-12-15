package com.aura.aura_ui.presentation.screens

import com.aura.aura_ui.presentation.components.dockBottomClearance

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon as AndroidIcon
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.agent.conversation.CompanionConfig
import com.aura.aura_ui.agent.conversation.LiveModelResolver
import com.aura.aura_ui.audio.AuraTTSManager
import com.aura.aura_ui.presentation.components.ColumnScopeMarker
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.audio.AudioOutputRouter
import com.aura.aura_ui.data.preferences.AudioOutputMode
import com.aura.aura_ui.data.preferences.ThemeManager
import com.aura.aura_ui.data.preferences.VoiceLanguage
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.presentation.components.MonoSegmented
import com.aura.aura_ui.presentation.components.MonoSwitch
import com.aura.aura_ui.R
import com.aura.aura_ui.services.AuraTileService
import com.aura.aura_ui.services.WakeWordListeningService
import com.aura.aura_ui.presentation.components.MonoTopBar
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.ui.theme.Mono
import com.aura.aura_ui.ui.theme.MonoScheme
import com.aura.aura_ui.voice.ElevenLabsSettings
import com.aura.aura_ui.voice.ElevenLabsSpeaker
import com.aura.aura_ui.voice.LocalVoiceModels
import com.aura.aura_ui.voice.LocalVoices
import com.aura.aura_ui.voice.PiperSpeaker
import com.aura.aura_ui.voice.SttEngineInfo
import com.aura.aura_ui.voice.SttEnginePolicy
import com.aura.aura_ui.voice.SttEngineStatus
import com.aura.aura_ui.voice.neural.NeuralTtsSettings
import com.aura.aura_ui.voice.neural.NeuralVoiceCatalog
import com.aura.aura_ui.voice.neural.SpeakingStyle
import com.aura.aura_ui.voice.neural.TtsEngineMode
import com.aura.aura_ui.voice.neural.TtsHistory
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

private const val PREFS_NAME = "aura_voice_settings"
private const val KEY_SELECTED_VOICE = "selected_voice_id"
private const val KEY_GEMINI_LIVE_VOICE = "gemini_live_voice"
// Matches the default profile (Female — Warm); CompanionConfig.voice() is the live read.
private const val DEFAULT_GEMINI_VOICE = "Sulafat"

/**
 * Gemini Live prebuilt voices. There is no ListVoices API — the set is a fixed enum
 * (`PrebuiltVoiceConfig.voice_name`) documented at ai.google.dev/gemini-api/docs/live-api, so it is
 * maintained by hand. [description] is null where Google gives no character note.
 */
private data class GeminiVoice(val name: String, val description: String? = null)

private val GEMINI_LIVE_VOICES = listOf(
    GeminiVoice("Achird", "Casual & friendly"),
    GeminiVoice("Charon", "Deep & authoritative"),
    GeminiVoice("Fenrir", "Expressive & animated"),
    GeminiVoice("Puck", "Upbeat & bright"),
    GeminiVoice("Gacrux", "Mature & measured"),
    GeminiVoice("Zubenelgenubi", "Relaxed & casual"),
    GeminiVoice("Aoede", "Bright & clear"),
    GeminiVoice("Sulafat", "Warm & gentle"),
    GeminiVoice("Kore", "Firm & confident"),
    GeminiVoice("Schedar", "Even & composed"),
    GeminiVoice("Pulcherrima", "Forward & expressive"),
) + listOf(
    "Zephyr", "Leda", "Orus", "Callirrhoe", "Autonoe", "Enceladus", "Iapetus", "Umbriel", "Algieba",
    "Despina", "Erinome", "Algenib", "Rasalgethi", "Laomedeia", "Achernar", "Alnilam", "Vindemiatrix",
    "Sadachbia", "Sadaltager",
).map { GeminiVoice(it) }

/**
 * Voice settings, split by engine: on-device (Moonshine recognition + Piper voices), Gemini Live,
 * and the optional ElevenLabs voice. Spoken replies follow the order shown in
 * [VoiceOutputOrderSection]; the phone's system voice is fallback only.
 *
 * - Reads/Writes: prefs `aura_voice_settings` keys `selected_voice_id`, `gemini_live_voice`;
 *   `CompanionConfig.liveModel`.
 * - Why the tab opens on the active mode: the mode switch itself lives on the Companion screen;
 *   this screen only configures each engine.
 */
@Composable
fun VoiceSettingsScreen(modifier: Modifier = Modifier) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val companion = remember { CompanionConfig(context) }
    val liveInUse = remember { companion.useGeminiLive && companion.byokKey() != null }
    var tab by rememberSaveable { mutableIntStateOf(if (liveInUse) 1 else 0) }

    Column(
        modifier = modifier
            .fillMaxSize(), // shell paints the ambient backdrop; no double glow
    ) {
        MonoTopBar(
            title = "Voice",
            subtitle = "In use: " + if (liveInUse) "Gemini Live" else "On-device",
            scheme = scheme,
        )
        // One scroll for everything: language/persona/hands-free are shared by both
        // engines, so they sit above the engine tabs instead of being duplicated in each.
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = Mono.ScreenH),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                bottom = dockBottomClearance(),
            ),
        ) {
            item { LanguagePersonaSection(scheme) }
            item { HandsFreeSection(scheme) }
            item { VoiceIntensitySection(scheme) }
            item { ListeningRangeSection(scheme) }
            item { QuickPanelTileSection(scheme) }
            item { AudioOutputSection(scheme) }
            item { VoiceOutputOrderSection(scheme) }
            item { NeuralTtsSection(scheme) }
            item { SttEngineSection(scheme) }
            item {
                MonoSectionLabel("Engine", scheme)
                MonoSegmented(
                    options = listOf("On-device", "Gemini Live"),
                    selectedIndex = tab,
                    onSelect = { tab = it },
                    scheme = scheme,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            if (tab == 0) onDeviceItems(scheme) else geminiLiveItems(scheme, companion)
        }
    }
}

private fun LazyListScope.onDeviceItems(scheme: MonoScheme) { item { OnDeviceTab(scheme) } }

@Composable
private fun OnDeviceTab(scheme: MonoScheme) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var selectedId by remember { mutableStateOf(LocalVoices.byId(prefs.getString(KEY_SELECTED_VOICE, null)).id) }
    var playingId by remember { mutableStateOf<String?>(null) }
    val selected = LocalVoices.byId(selectedId)
    val selectedState by remember(selectedId) { LocalVoiceModels.state(context, selected.model) }.collectAsStateWithLifecycle()
    // This preview is for one specific Piper voice, so it plays that voice directly —
    // never ElevenLabs and never the system voice. (Reply previews follow the full
    // voice order instead; see LanguagePersonaSection.)
    fun play(voice: LocalVoices.Voice) {
        playingId = voice.id
        ElevenLabsSpeaker.stop()
        PiperSpeaker.speak(
            context,
            if (voice.language == "hi") {
                "नमस्ते बॉस, मैं आइरिस हूँ। बताइए, आज मैं आपके लिए क्या करूँ?"
            } else {
                LocalVoices.PREVIEW_TEXT
            },
            voice,
            speed = VoicePreferences.effectiveRate(context),
            volume = NeuralTtsSettings.volume(context),
            onError = { if (playingId == voice.id) playingId = null },
        ) { if (playingId == voice.id) playingId = null }
    }
    fun stop() {
        PiperSpeaker.stop()
        playingId = null
    }

    Column {

            MonoSectionLabel("Speech recognition", scheme)
            MonoCardGroup(scheme) {
                ModelRow(LocalVoiceModels.MOONSHINE, Icons.Default.Mic, "Moonshine", "Understands what you say")
            }
            Hint("Everything runs on this phone — nothing is sent anywhere. Download once, over Wi-Fi.", scheme)
            MonoSectionLabel("Voice", scheme)
            if (selectedState != LocalVoiceModels.State.Ready) {
                Hint(
                    "Download ${selected.name} for the on-device voice. Until a Piper voice " +
                        "is downloaded, replies use ElevenLabs if it is switched on below, " +
                        "otherwise the system voice (fallback only).",
                    scheme,
                )
            }
            MonoCardGroup(scheme) {
                LocalVoices.all.forEachIndexed { i, voice ->
                    if (i > 0) MonoDivider()
                    VoiceRow(
                        voice = voice,
                        selected = voice.id == selectedId,
                        playing = voice.id == playingId,
                        scheme = scheme,
                        onSelect = { ready ->
                            haptic(AuraHapticType.LIGHT)
                            prefs.edit().putString(KEY_SELECTED_VOICE, voice.id).apply()
                            selectedId = voice.id
                            // A voice that is not on the phone yet is fetched, never previewed with the system voice.
                            if (ready) play(voice) else LocalVoiceModels.startDownload(context, voice.model)
                        },
                        onPlayToggle = { if (voice.id == playingId) stop() else play(voice) },
                    )
                }
            }
            Spacer(Modifier.height(32.dp))
    }
}

/** One voice: tap to use it (downloading it first if needed); preview, progress or Download on the right. */
@Composable
private fun ColumnScopeMarker.VoiceRow(
    voice: LocalVoices.Voice,
    selected: Boolean,
    playing: Boolean,
    scheme: MonoScheme,
    onSelect: (ready: Boolean) -> Unit,
    onPlayToggle: () -> Unit,
) {
    val context = LocalContext.current
    val state by remember(voice.id) { LocalVoiceModels.state(context, voice.model) }.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }
    val base = "${voice.accent} · ${voice.gender}" + if (voice.language == "hi") " · Hindi offline" else ""

    MonoRow(
        icon = if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
        title = voice.name,
        subtitle = when (val st = state) {
            LocalVoiceModels.State.Ready -> base
            LocalVoiceModels.State.Missing -> "$base · ${voice.model.approxMb} MB"
            is LocalVoiceModels.State.Downloading -> "$base · downloading ${(st.progress * 100).toInt()}%"
            is LocalVoiceModels.State.Failed -> "$base · ${st.message}"
        },
        onClick = { onSelect(state == LocalVoiceModels.State.Ready) },
        trailing = {
            when (val st = state) {
                LocalVoiceModels.State.Ready -> Row {
                    IconButton(onClick = onPlayToggle) {
                        Icon(
                            imageVector = if (playing) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = if (playing) "Stop preview" else "Preview ${voice.name}",
                            tint = scheme.textPrimary,
                        )
                    }
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Delete ${voice.name}", tint = scheme.textSecondary)
                    }
                }
                is LocalVoiceModels.State.Downloading -> DownloadProgress(st.progress, scheme)
                LocalVoiceModels.State.Missing, is LocalVoiceModels.State.Failed ->
                    DownloadButton(retry = st is LocalVoiceModels.State.Failed, scheme) {
                        LocalVoiceModels.startDownload(context, voice.model)
                    }
            }
        },
    )

    if (confirmDelete) {
        ConfirmDeleteDialog(voice.name, voice.model.approxMb, onDismiss = { confirmDelete = false }) {
            LocalVoiceModels.delete(context, voice.model)
        }
    }
}

/** One downloadable model: live status in the subtitle, Download / progress / Delete on the right. */
@Composable
private fun ColumnScopeMarker.ModelRow(
    model: LocalVoiceModels.Model,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
) {
    val context = LocalContext.current
    val scheme = rememberMonoScheme()
    val state by remember(model) { LocalVoiceModels.state(context, model) }.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(false) }

    MonoRow(
        icon = icon,
        title = title,
        subtitle = when (val st = state) {
            LocalVoiceModels.State.Ready -> "$description · ready"
            LocalVoiceModels.State.Missing -> "$description · ${model.approxMb} MB"
            is LocalVoiceModels.State.Downloading -> "Downloading ${(st.progress * 100).toInt()}%"
            is LocalVoiceModels.State.Failed -> st.message
        },
        trailing = {
            when (val st = state) {
                LocalVoiceModels.State.Ready ->
                    TextButton(onClick = { confirmDelete = true }) { Text("Delete", color = scheme.textSecondary) }
                is LocalVoiceModels.State.Downloading -> DownloadProgress(st.progress, scheme)
                LocalVoiceModels.State.Missing, is LocalVoiceModels.State.Failed ->
                    DownloadButton(retry = st is LocalVoiceModels.State.Failed, scheme) {
                        LocalVoiceModels.startDownload(context, model)
                    }
            }
        },
    )

    if (confirmDelete) {
        ConfirmDeleteDialog(title, model.approxMb, onDismiss = { confirmDelete = false }) {
            LocalVoiceModels.delete(context, model)
        }
    }
}

@Composable
private fun DownloadProgress(progress: Float, scheme: MonoScheme) {
    CircularProgressIndicator(
        progress = { progress },
        modifier = Modifier.padding(horizontal = 12.dp).size(24.dp),
        strokeWidth = 3.dp,
        color = scheme.textPrimary,
    )
}

@Composable
private fun DownloadButton(retry: Boolean, scheme: MonoScheme, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Text(if (retry) "Retry" else "Download", color = scheme.textPrimary, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ConfirmDeleteDialog(name: String, approxMb: Int, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete $name?") },
        text = { Text("Frees $approxMb MB. You can download it again any time.") },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) { Text("Delete", color = Mono.Blood) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun LazyListScope.geminiLiveItems(scheme: MonoScheme, companion: CompanionConfig) {
    item { GeminiLiveTab(scheme, companion) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeminiLiveTab(scheme: MonoScheme, companion: CompanionConfig) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    val prefs = remember { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var selected by remember { mutableStateOf(companion.voice()) }
    val selectedVoice = GEMINI_LIVE_VOICES.firstOrNull { it.name == selected }

    Column {

            MonoSectionLabel("Model", scheme)
            MonoCardGroup(scheme) {
                LiveModelPicker(scheme, companion, Modifier.padding(16.dp))
            }
            MonoSectionLabel("Voice", scheme)
            MonoCardGroup(scheme) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = selected + (selectedVoice?.description?.let { " — $it" } ?: ""),
                        style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                        color = scheme.textPrimary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        GEMINI_LIVE_VOICES.forEach { voice ->
                            VoiceChip(voice.name, voice.name == selected, scheme) {
                                haptic(AuraHapticType.LIGHT)
                                prefs.edit().putString(KEY_GEMINI_LIVE_VOICE, voice.name).apply()
                                selected = voice.name
                            }
                        }
                    }
                }
            }
            Hint("Gemini voices play only inside a Live session; there is no offline preview.", scheme)
            Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun VoiceChip(label: String, selected: Boolean, scheme: MonoScheme, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = Mono.ShapePill,
        color = if (selected) Mono.Ink else scheme.chip,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Mono.TextOnInk else scheme.textPrimary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
        )
    }
}

@Composable
private fun Hint(text: String, scheme: MonoScheme) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = scheme.textSecondary,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp),
    )
}

/**
 * Picks which Gemini Live model drives the conversation. Lists only bidiGenerateContent-capable models
 * via [LiveModelResolver.listLiveModels] — the same filter the Live controller auto-resolves with — so it
 * can never offer a model Live can't connect to. "Auto" (null) lets [LiveModelResolver] choose at connect.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveModelPicker(scheme: MonoScheme, cfg: CompanionConfig, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(cfg.liveModel) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val hasKey = remember { cfg.byokKey() != null }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!hasKey) {
            Text(
                text = "Add a Gemini key in Settings → Brain to use Gemini Live.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.textSecondary,
            )
            return@Column
        }

        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
            OutlinedTextField(
                value = selected?.removePrefix("models/") ?: "Auto (recommended)",
                onValueChange = {},
                readOnly = true,
                label = { Text("Live model") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                modifier = Modifier
                    .fillMaxWidth()
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(
                    text = {
                        Text(
                            "Auto (recommended)",
                            fontWeight = if (selected == null) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = { selected = null; cfg.liveModel = null; expanded = false },
                )
                if (models.isNotEmpty()) HorizontalDivider(color = scheme.divider)
                models.forEach { m ->
                    DropdownMenuItem(
                        text = {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    m.removePrefix("models/"),
                                    fontWeight = if (m == selected) FontWeight.SemiBold else FontWeight.Normal,
                                )
                                if (m.contains("translate")) {
                                    Text("translation", style = MaterialTheme.typography.labelSmall, color = scheme.textSecondary)
                                }
                            }
                        },
                        onClick = { selected = m; cfg.liveModel = m; expanded = false },
                    )
                }
            }
        }

        TextButton(
            enabled = !fetching,
            onClick = {
                scope.launch {
                    fetching = true
                    error = null
                    val key = cfg.byokKey()
                    if (key == null) {
                        error = "No Gemini key configured."
                    } else {
                        val live = LiveModelResolver.listLiveModels(key)
                        if (live.isEmpty()) error = "Couldn't fetch Live models. Check your key."
                        models = live
                    }
                    fetching = false
                }
            },
        ) {
            if (fetching) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Mono.Ink)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                if (models.isEmpty()) "Fetch Live models" else "Refresh (${models.size})",
                color = scheme.textPrimary,
            )
        }
        error?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = Mono.Blood) }
    }
}

/**
 * Language + voice profile/persona, shared by both engines. Every choice persists through
 * [VoicePreferences] immediately; profile taps also move the Piper/Gemini/ElevenLabs voice
 * selection so the engines never disagree with the persona.
 */
@Composable
private fun LanguagePersonaSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    var language by remember { mutableStateOf(VoicePreferences.language(context)) }
    var profile by remember { mutableStateOf(VoicePreferences.profile(context)) }
    var speed by remember { mutableStateOf(VoicePreferences.speed(context)) }
    var pitch by remember { mutableStateOf(VoicePreferences.pitch(context)) }
    var intensity by remember { mutableStateOf(VoicePreferences.personaIntensity(context)) }
    var personaStyle by remember { mutableStateOf(VoicePreferences.personaStyle(context)) }
    var playing by remember { mutableStateOf<VoiceProfile?>(null) }
    // Preview through the same voice order replies use: ElevenLabs (when switched on
    // with a key), then the profile's Piper voice, and the system voice only as the
    // last fallback — never as the default preview voice.
    val tts = remember { AuraTTSManager(context) }
    DisposableEffect(Unit) { onDispose { tts.release() } }

    fun preview(p: VoiceProfile) {
        playing = p
        // Fetch the profile's Piper voice once, so the next preview (and replies)
        // speak with it instead of another downloaded voice. No-op when ready.
        LocalVoiceModels.startDownload(context, LocalVoices.byId(p.localVoiceId).model)
        // Every engine previews THIS profile: ElevenLabs gets its preset (a custom voice
        // id still wins, exactly as it would after selecting the profile), and pace/pitch
        // are the profile's own under the user's sliders — not the saved profile's.
        tts.speak(
            VoicePreferences.PROFILE_PREVIEW_TEXT, p.localVoiceId,
            elevenLabsVoiceId = ElevenLabsSettings.customVoiceId(context)
                .ifBlank { p.elevenLabsPresetId },
            rateOverride = (p.rate * VoicePreferences.speed(context)).coerceIn(0.5f, 2.0f),
            pitchOverride = (p.pitch * VoicePreferences.pitch(context)).coerceIn(0.5f, 2.0f),
            bypassAutoSpeak = true,
        ) {
            if (playing == p) playing = null
        }
    }

    Column {
        MonoSectionLabel("Language", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MonoSegmented(
                    options = listOf("English", "Hindi", "Hinglish auto"),
                    selectedIndex = language.ordinal,
                    onSelect = { i ->
                        haptic(AuraHapticType.LIGHT)
                        language = VoiceLanguage.entries[i]
                        VoicePreferences.setLanguage(context, language)
                    },
                    scheme = scheme,
                )
                Text(
                    text = language.blurb,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }
        if (language != VoiceLanguage.ENGLISH) {
            Hint(
                "Hindi listening uses this phone's Hindi speech recognizer (hi-IN) — the " +
                    "downloadable Moonshine model is English-only. For Hindi replies, " +
                    "ElevenLabs speaks natural Hindi online, and the downloadable " +
                    "Priyamvada/Rohan Piper voices speak Hindi offline (Neural TTS below). " +
                    "Roman Hinglish is spoken by the online voice or an English Piper voice.",
                scheme,
            )
        }

        MonoSectionLabel("Voice profile", scheme)
        MonoCardGroup(scheme) {
            VoiceProfile.entries.forEachIndexed { i, p ->
                if (i > 0) MonoDivider()
                MonoRow(
                    icon = if (p == profile) Icons.Default.CheckCircle
                    else Icons.Default.RecordVoiceOver,
                    title = p.displayLabel,
                    subtitle = p.blurb,
                    onClick = {
                        haptic(AuraHapticType.LIGHT)
                        profile = p
                        VoicePreferences.setProfile(context, p)
                        preview(p)
                    },
                    trailing = {
                        IconButton(onClick = {
                            if (playing == p) {
                                tts.stop(); playing = null
                            } else {
                                // Preview must sound like the profile, so select it first.
                                profile = p
                                VoicePreferences.setProfile(context, p)
                                preview(p)
                            }
                        }) {
                            Icon(
                                imageVector = if (playing == p) Icons.Default.Stop
                                else Icons.Default.PlayArrow,
                                contentDescription = "Preview ${p.displayLabel} voice",
                                tint = scheme.textPrimary,
                            )
                        }
                    },
                )
            }
        }

        Hint(
            "A profile sets the Gemini Live, ElevenLabs and on-device voices together. " +
                "Preview speaks through ElevenLabs when it is on, otherwise the on-device " +
                "voice, which downloads once (about 64 MB) when first selected.",
            scheme,
        )

        MonoSectionLabel("Conversation mode", scheme)
        MonoCardGroup(scheme) {
            val modes = listOf(
                Triple(
                    PersonaStyle.STANDARD, "Standard",
                    "Warm, friendly companion",
                ),
                Triple(
                    PersonaStyle.PROFESSIONAL, "Professional Mode",
                    "Sharp, warm assistant in Hinglish; calls you Boss",
                ),
                Triple(
                    PersonaStyle.GF, "GF Mode",
                    "Ruby — romantic, caring and playful Hinglish",
                ),
                Triple(
                    PersonaStyle.BUTLER, "Butler Mode",
                    "Calm, loyal household aide; calls you Sir",
                ),
                Triple(
                    PersonaStyle.DARK, "Dark Persona",
                    "Deep, heavy, slow-spoken — a persona, not a theme",
                ),
                Triple(
                    PersonaStyle.DOST, "Dost Mode",
                    "Fast, warm best-friend energy in Hinglish",
                ),
            )
            modes.forEachIndexed { i, (mode, title, subtitle) ->
                if (i > 0) MonoDivider()
                MonoRow(
                    icon = if (mode == personaStyle) Icons.Default.CheckCircle
                    else Icons.Default.RecordVoiceOver,
                    title = title,
                    subtitle = subtitle,
                    onClick = {
                        haptic(AuraHapticType.LIGHT)
                        personaStyle = mode
                        VoicePreferences.setPersonaStyle(context, mode)
                    },
                )
            }
        }
        Hint(
            "The mode changes how Iris speaks. Butler, Dark and Dost also shape " +
                "the system voice's pace and pitch; Gemini Live picks the persona " +
                "up on the next session. Or say \"Butler mode on karo\".",
            scheme,
        )

        MonoSectionLabel("Persona", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SliderRow(
                    label = "Caring / friendly",
                    valueText = "${(intensity * 100).toInt()}%",
                    value = intensity,
                    range = 0f..1f,
                    scheme = scheme,
                ) { v ->
                    intensity = v
                    VoicePreferences.setPersonaIntensity(context, v)
                }
                Text(
                    text = VoicePreferences.personaPrompt(context),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }
        Hint(
            "Saved and sent with the system prompt. " +
                "Gemini Live picks it up on the next session.",
            scheme,
        )

        MonoSectionLabel("Speed & pitch", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SliderRow(
                    label = "Speed",
                    valueText = "%.2f×".format(speed),
                    value = speed,
                    range = VoicePreferences.SPEED_MIN..VoicePreferences.SPEED_MAX,
                    scheme = scheme,
                ) { v ->
                    speed = v
                    VoicePreferences.setSpeed(context, v)
                }
                SliderRow(
                    label = "Pitch",
                    valueText = "%.2f×".format(pitch),
                    value = pitch,
                    range = VoicePreferences.PITCH_MIN..VoicePreferences.PITCH_MAX,
                    scheme = scheme,
                ) { v ->
                    pitch = v
                    VoicePreferences.setPitch(context, v)
                }
            }
        }
        Hint(
            "Speed applies to every voice. Pitch applies only to the system voice " +
                "(fallback only); Piper and ElevenLabs keep their own pitch.",
            scheme,
        )
    }
}


/**
 * Honest Hindi voice-pack line for [SttEngineSection]. Null pack state means
 * Android has not answered (or cannot) — never guess "installed".
 */
internal fun hindiVoicePackLine(info: SttEngineInfo?, packCheckDone: Boolean): String = when {
    info == null -> "Hindi voice pack: checking…"
    info.languageTag != "hi-IN" ->
        "Hindi voice pack: set the language to Hindi or Hinglish above to check it."
    info.onDeviceLanguageReady == true ->
        "Hindi voice pack: installed — Hindi recognition works offline on this phone."
    info.onDeviceLanguageReady == false ->
        "Hindi voice pack: not installed yet. Without it, on-device Hindi " +
            "recognition may not work."
    packCheckDone ->
        "Hindi voice pack: this Android version cannot report whether it is installed."
    else -> "Hindi voice pack: checking…"
}

/**
 * Which speech-recognition engine will hear the next voice turn, and whether
 * the Hindi on-device pack is present. Read live from [SttEngineStatus]
 * (probe on open/resume, pack state from Android itself) — no cached claim.
 * The pack download starts ONLY from the button tap below.
 */
@Composable
private fun SttEngineSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val info by SttEngineStatus.state.collectAsStateWithLifecycle()
    var packCheckDone by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var downloadNote by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        SttEngineStatus.probe(context)
        packCheckDone = false
        SttEngineStatus.checkLanguageSupport(context) { packCheckDone = true }
    }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column {
        MonoSectionLabel("Speech recognition engine", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = info?.label ?: "Checking which engine listens…",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                    ),
                    color = scheme.textPrimary,
                )
                info?.let {
                    Text(
                        text = it.privacyNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                    )
                }
                Text(
                    text = hindiVoicePackLine(info, packCheckDone),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                // The download is Android's own flow for the CURRENT
                // recognition language, so offer it only when that is
                // Hindi and the pack is not already known installed.
                if (info?.languageTag == "hi-IN" && info?.onDeviceLanguageReady != true) {
                    if (Build.VERSION.SDK_INT >= SttEnginePolicy.MODEL_SUPPORT_MIN_SDK) {
                        TextButton(
                            enabled = !downloading,
                            onClick = {
                                downloading = true
                                downloadNote = null
                                SttEngineStatus.requestLanguageModelDownload(context) { ok ->
                                    downloading = false
                                    downloadNote = if (ok) {
                                        "Hindi voice pack installed."
                                    } else {
                                        "The download did not finish. Check your " +
                                            "connection and try again."
                                    }
                                    if (ok) refresh()
                                }
                            },
                        ) {
                            Text(
                                if (downloading) {
                                    "Downloading Hindi voice pack…"
                                } else {
                                    "Download Hindi voice pack"
                                },
                                color = scheme.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        Text(
                            text = "Downloading the pack from here needs Android 13 " +
                                "or newer. On this phone, add it from system " +
                                "Settings → Languages / Voice input if offered.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.textSecondary,
                        )
                    }
                }
                downloadNote?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                    )
                }
            }
        }
        Hint(
            "This is the engine that hears you when Iris listens on this phone. " +
                "On-device recognition never sends your voice anywhere; the system " +
                "recognizer only prefers offline and may use the internet.",
            scheme,
        )
    }
}


/**
 * Neural TTS (v21): engine mode, voice identity (Pyari Female default),
 * speaking style, volume/pause, auto-speak, pronunciation dictionary,
 * history and reset. Every control writes through [NeuralTtsSettings] and
 * takes effect on the next sentence; nothing here is decorative.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NeuralTtsSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    var mode by remember { mutableStateOf(NeuralTtsSettings.mode(context)) }
    var style by remember { mutableStateOf(NeuralTtsSettings.style(context)) }
    var identityId by remember { mutableStateOf(NeuralTtsSettings.identityId(context)) }
    var volume by remember { mutableStateOf(NeuralTtsSettings.volume(context)) }
    var pause by remember { mutableStateOf(NeuralTtsSettings.pauseMs(context).toFloat()) }
    var autoSpeak by remember { mutableStateOf(NeuralTtsSettings.autoSpeak(context)) }
    var allowSystem by remember { mutableStateOf(NeuralTtsSettings.allowSystemFallback(context)) }
    var historyOn by remember { mutableStateOf(NeuralTtsSettings.historyEnabled(context)) }
    var historyCount by remember { mutableStateOf(TtsHistory.entries(context).size) }
    var dictionary by remember { mutableStateOf(NeuralTtsSettings.dictionaryText(context)) }
    var status by remember { mutableStateOf<String?>(null) }
    var previewing by remember { mutableStateOf<String?>(null) }
    val tts = remember { AuraTTSManager(context) }
    DisposableEffect(Unit) { onDispose { tts.release() } }
    val identity = NeuralVoiceCatalog.byId(identityId)
    val lastEngine = NeuralTtsSettings.lastEngine(context)

    fun selectIdentity(id: String) {
        val picked = NeuralVoiceCatalog.byId(id)
        identityId = picked.id
        NeuralTtsSettings.setIdentityId(context, picked.id)
        // Keep the older pickers in agreement: offline voice + online preset.
        picked.offline?.let { offlineId ->
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_SELECTED_VOICE, offlineId).apply()
            LocalVoiceModels.startDownload(context, LocalVoices.byId(offlineId).model)
        }
        picked.online?.let { onlineId ->
            if (ElevenLabsSettings.presets.any { it.id == onlineId }) {
                ElevenLabsSettings.setPresetId(context, onlineId)
                ElevenLabsSettings.setCustomVoiceId(context, "")
            }
        }
        picked.preferredStyle?.let { preferred ->
            style = preferred
            NeuralTtsSettings.setStyle(context, preferred)
        }
        status = "${picked.displayName} selected. ${picked.qualityNote}"
    }

    fun previewIdentity(id: String) {
        val picked = NeuralVoiceCatalog.byId(id)
        selectIdentity(id)
        previewing = id
        tts.speak(
            picked.sampleText,
            picked.offline ?: LocalVoices.DEFAULT_ID,
            elevenLabsVoiceId = picked.online,
            bypassAutoSpeak = true,
            onOutcome = { spoken, engine ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    previewing = null
                    status = if (spoken) {
                        "Preview spoken by $engine."
                    } else {
                        "Preview could not speak in ${mode.label} mode. " +
                            "Check the key, network, or download the offline voice below."
                    }
                }
            },
        ) { previewing = null }
    }

    Column {
        MonoSectionLabel("Neural TTS", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Voice engine mode",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.textPrimary,
                )
                MonoSegmented(
                    options = TtsEngineMode.entries.map { it.label },
                    selectedIndex = mode.ordinal,
                    onSelect = { i ->
                        haptic(AuraHapticType.LIGHT)
                        mode = TtsEngineMode.entries[i]
                        NeuralTtsSettings.setMode(context, mode)
                    },
                    scheme = scheme,
                )
                Text(
                    mode.blurb,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                if (lastEngine != null) {
                    Text(
                        "Last spoken by: $lastEngine",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                    )
                }
            }
        }

        MonoSectionLabel("Voice", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NeuralVoiceCatalog.all.forEach { voice ->
                        VoiceChip(voice.displayName, voice.id == identityId, scheme) {
                            haptic(AuraHapticType.LIGHT)
                            selectIdentity(voice.id)
                        }
                    }
                }
                Text(
                    "${identity.displayName} · ${identity.category.label} · ${identity.accent}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.textPrimary,
                )
                Text(
                    identity.description + " " + identity.modelInfo + ". " + identity.qualityNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        if (previewing != null) {
                            tts.stop(); previewing = null
                        } else {
                            previewIdentity(identityId)
                        }
                    }) {
                        Text(
                            if (previewing != null) "Stop preview" else "Preview voice",
                            color = scheme.textPrimary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    TextButton(onClick = { tts.stop(); previewing = null }) {
                        Text("Stop speaking", color = scheme.textSecondary)
                    }
                }
                status?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.textSecondary)
                }
            }
        }
        Hint(
            "Pyari Female is the recommended default: the warmest female voice online " +
                "(ElevenLabs Bella, needs your key below) and the Hindi female voice " +
                "Priyamvada offline (downloaded automatically when selected, about 64 MB). " +
                "Gemini Live keeps Sulafat, its warmest female voice. Online and offline " +
                "voices do not sound identical.",
            scheme,
        )

        MonoSectionLabel("Speaking style", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpeakingStyle.entries.forEach { entry ->
                        VoiceChip(entry.label, entry == style, scheme) {
                            haptic(AuraHapticType.LIGHT)
                            style = entry
                            NeuralTtsSettings.setStyle(context, entry)
                        }
                    }
                }
                Text(
                    style.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                SliderRow(
                    label = "Voice volume",
                    valueText = "${(volume * 100).toInt()}%",
                    value = volume,
                    range = NeuralTtsSettings.VOLUME_MIN..NeuralTtsSettings.VOLUME_MAX,
                    scheme = scheme,
                ) { v ->
                    volume = v
                    NeuralTtsSettings.setVolume(context, v)
                }
                SliderRow(
                    label = "Pause between sentences",
                    valueText = "${pause.toInt()} ms",
                    value = pause,
                    range = NeuralTtsSettings.PAUSE_MIN_MS.toFloat()..
                        NeuralTtsSettings.PAUSE_MAX_MS.toFloat(),
                    scheme = scheme,
                ) { v ->
                    pause = v
                    NeuralTtsSettings.setPauseMs(context, v.toInt())
                }
            }
        }

        MonoSectionLabel("Speech behaviour", scheme)
        MonoCardGroup(scheme) {
            Column {
                MonoRow(
                    icon = Icons.Default.RecordVoiceOver,
                    title = "Auto speak replies",
                    subtitle = if (autoSpeak) {
                        "Assistant replies are spoken aloud"
                    } else {
                        "Text-only replies; previews still play"
                    },
                    trailing = {
                        MonoSwitch(
                            showStateLabel = true,
                            checked = autoSpeak,
                            onCheckedChange = { on ->
                                haptic(AuraHapticType.LIGHT)
                                autoSpeak = on
                                NeuralTtsSettings.setAutoSpeak(context, on)
                            },
                            scheme = scheme,
                        )
                    },
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Default.RecordVoiceOver,
                    title = "System voice fallback",
                    subtitle = if (allowSystem) {
                        "Phone voice only when no neural voice can speak (Auto/Offline)"
                    } else {
                        "Never use the phone's robotic voice; stay silent instead"
                    },
                    trailing = {
                        MonoSwitch(
                            showStateLabel = true,
                            checked = allowSystem,
                            onCheckedChange = { on ->
                                haptic(AuraHapticType.LIGHT)
                                allowSystem = on
                                NeuralTtsSettings.setAllowSystemFallback(context, on)
                            },
                            scheme = scheme,
                        )
                    },
                )
                MonoDivider()
                MonoRow(
                    icon = Icons.Default.RecordVoiceOver,
                    title = "Spoken history (metadata only)",
                    subtitle = if (historyOn) {
                        "On · $historyCount entries · engine, voice and time only, never text"
                    } else {
                        "Off · nothing about spoken replies is stored"
                    },
                    trailing = {
                        MonoSwitch(
                            showStateLabel = true,
                            checked = historyOn,
                            onCheckedChange = { on ->
                                haptic(AuraHapticType.LIGHT)
                                historyOn = on
                                NeuralTtsSettings.setHistoryEnabled(context, on)
                                TtsHistory.setEnabled(context, on)
                                historyCount = TtsHistory.entries(context).size
                            },
                            scheme = scheme,
                        )
                    },
                )
                if (historyOn && historyCount > 0) {
                    MonoDivider()
                    Column(Modifier.padding(16.dp)) {
                        TextButton(onClick = {
                            TtsHistory.clear(context)
                            historyCount = 0
                            status = "Spoken history cleared."
                        }) {
                            Text("Clear spoken history", color = scheme.textSecondary)
                        }
                    }
                }
            }
        }

        MonoSectionLabel("Pronunciation dictionary", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = dictionary,
                    onValueChange = { dictionary = it },
                    label = { Text("One per line: word=spoken form") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                )
                TextButton(onClick = {
                    NeuralTtsSettings.setDictionaryText(context, dictionary)
                    status = "Pronunciation dictionary saved on this phone."
                }) {
                    Text(
                        "Save dictionary",
                        color = scheme.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
        Hint(
            "Example: Gyan=Gyaan. Your dictionary stays on this phone and is applied " +
                "before speech, along with built-in Hindi/Hinglish pronunciation, numbers, " +
                "dates and abbreviations. Code, links and markdown are never read aloud raw.",
            scheme,
        )

        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp)) {
                TextButton(onClick = {
                    NeuralTtsSettings.reset(context)
                    TtsHistory.setEnabled(context, false)
                    mode = NeuralTtsSettings.mode(context)
                    style = NeuralTtsSettings.style(context)
                    volume = NeuralTtsSettings.volume(context)
                    pause = NeuralTtsSettings.pauseMs(context).toFloat()
                    autoSpeak = NeuralTtsSettings.autoSpeak(context)
                    allowSystem = NeuralTtsSettings.allowSystemFallback(context)
                    historyOn = false
                    historyCount = 0
                    dictionary = ""
                    status = "Neural TTS settings reset. Keys, voices and downloads are untouched."
                }) {
                    Text("Reset voice settings", color = scheme.textSecondary)
                }
            }
        }
    }
}

/**
 * The voice output order, plus the optional ElevenLabs voice. Gemini Live keeps its own
 * natural voice for live conversation; everything else AURA says (replies, previews,
 * offline lines, remote SAY) tries ElevenLabs first when switched on, then the on-device
 * Piper voice, and the phone's system voice only when neither can speak.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceOutputOrderSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var enabled by remember { mutableStateOf(ElevenLabsSettings.enabled(context)) }
    var hasKey by remember { mutableStateOf(ElevenLabsSettings.hasKey(context)) }
    var keyInput by remember { mutableStateOf("") }
    var presetId by remember { mutableStateOf(ElevenLabsSettings.presetId(context)) }
    var customId by remember { mutableStateOf(ElevenLabsSettings.customVoiceId(context)) }
    var status by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    Column {
        MonoSectionLabel("Voice output order", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OrderLine("1", "Gemini Live", "Live conversation voice", scheme)
                OrderLine("2", "ElevenLabs", "When switched on below", scheme)
                OrderLine("3", "Piper", "On-device neural voice (downloaded)", scheme)
                OrderLine("4", "System voice (fallback only)", "Only if nothing above can speak", scheme)
            }
        }

        MonoSectionLabel("ElevenLabs voice", scheme)
        MonoCardGroup(scheme) {
            Column {
                MonoRow(
                    icon = Icons.Default.RecordVoiceOver,
                    title = "Use ElevenLabs voice",
                    subtitle = when {
                        enabled && hasKey -> "On — replies speak with ElevenLabs first"
                        enabled -> "On, but no API key saved yet"
                        else -> "Off — Piper speaks, system voice is fallback only"
                    },
                    trailing = {
                        MonoSwitch(
                            showStateLabel = true,
                            checked = enabled,
                            onCheckedChange = { on ->
                                haptic(AuraHapticType.LIGHT)
                                enabled = on
                                ElevenLabsSettings.setEnabled(context, on)
                                status = if (on && !hasKey) {
                                    "Add your ElevenLabs API key below to turn this on."
                                } else {
                                    null
                                }
                            },
                            scheme = scheme,
                        )
                    },
                )
                MonoDivider()
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text(if (hasKey) "API key (saved — enter to replace)" else "ElevenLabs API key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            enabled = keyInput.isNotBlank(),
                            onClick = {
                                if (ElevenLabsSettings.saveKey(context, keyInput)) {
                                    hasKey = true
                                    keyInput = ""
                                    status = "API key saved securely on this phone."
                                } else {
                                    status = "Secure storage is unavailable on this phone, " +
                                        "so the key was not saved."
                                }
                            },
                        ) { Text("Save key", color = scheme.textPrimary, fontWeight = FontWeight.SemiBold) }
                        if (hasKey) {
                            TextButton(onClick = {
                                ElevenLabsSettings.clearKey(context)
                                hasKey = false
                                status = "API key removed. Piper speaks again."
                            }) { Text("Remove key", color = scheme.textSecondary) }
                        }
                        TextButton(
                            enabled = !testing,
                            onClick = {
                                testing = true
                                status = null
                                val started = ElevenLabsSpeaker.speak(
                                    context,
                                    VoicePreferences.previewText(context),
                                    speed = VoicePreferences.effectiveRate(context),
                                    onDone = {
                                        mainHandler.post {
                                            testing = false
                                            status = "ElevenLabs voice is working."
                                        }
                                    },
                                    onFailure = { reason ->
                                        mainHandler.post {
                                            testing = false
                                            status = "$reason. Replies will use Piper instead."
                                        }
                                    },
                                )
                                if (!started) {
                                    testing = false
                                    status = "Save an API key and switch ElevenLabs on first."
                                }
                            },
                        ) {
                            Text(
                                if (testing) "Testing…" else "Test voice",
                                color = scheme.textPrimary,
                            )
                        }
                    }
                    status?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.textSecondary)
                    }
                }
                MonoDivider()
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Voice",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.textPrimary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ElevenLabsSettings.presets.forEach { preset ->
                            VoiceChip(preset.name, preset.id == presetId && customId.isBlank(), scheme) {
                                haptic(AuraHapticType.LIGHT)
                                presetId = preset.id
                                customId = ""
                                ElevenLabsSettings.setPresetId(context, preset.id)
                                ElevenLabsSettings.setCustomVoiceId(context, "")
                            }
                        }
                    }
                    Text(
                        text = ElevenLabsSettings.presets.firstOrNull { it.id == presetId }
                            ?.let { "${it.name} — ${it.note}" } ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                    )
                    OutlinedTextField(
                        value = customId,
                        onValueChange = { customId = it },
                        label = { Text("Custom voice ID (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(onClick = {
                        ElevenLabsSettings.setCustomVoiceId(context, customId)
                        status = if (customId.isBlank()) {
                            "Using the preset voice above."
                        } else {
                            "Custom voice ID saved — it replaces the preset."
                        }
                    }) { Text("Save voice ID", color = scheme.textPrimary, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        Hint(
            "ElevenLabs needs internet and uses your own ElevenLabs plan. It speaks Hindi, " +
                "Hinglish and English. If it cannot speak (no network, quota, voice not on " +
                "your plan), Iris falls back to the Piper voice automatically — the system " +
                "voice is used only when neither can speak. Your key stays encrypted on " +
                "this phone and is sent only to ElevenLabs.",
            scheme,
        )
    }
}

@Composable
private fun OrderLine(number: String, title: String, subtitle: String, scheme: MonoScheme) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = number,
            style = MaterialTheme.typography.labelLarge,
            color = scheme.textSecondary,
            modifier = Modifier.width(14.dp),
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = scheme.textPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.textSecondary,
            )
        }
    }
}

/** Wake word + continuous hands-free toggles, surfaced here as well as in Settings. */
/**
 * v23 listening range (approved preview, section 4): Near / Room /
 * Across-the-room + mic sensitivity. Real effects only — VAD threshold
 * scale, pause tolerance, recognizer silence extras and wake-word
 * threshold (see ListeningRange). Android allows no mic gain knob, and
 * the copy says so instead of promising magic.
 */
@Composable
private fun ListeningRangeSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val haptic = rememberHapticFeedback()
    var range by remember {
        mutableStateOf(com.aura.aura_ui.voice.ListeningRangePrefs.range(context))
    }
    var sensitivity by remember {
        mutableStateOf(
            com.aura.aura_ui.voice.ListeningRangePrefs.sensitivity(context).toFloat(),
        )
    }
    Column {
        MonoSectionLabel("Listening range", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "How far away your voice should still wake and reach Iris.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                MonoSegmented(
                    options = com.aura.aura_ui.voice.ListeningRange.entries.map { it.label },
                    selectedIndex = range.ordinal,
                    onSelect = { i ->
                        haptic(AuraHapticType.LIGHT)
                        range = com.aura.aura_ui.voice.ListeningRange.entries[i]
                        com.aura.aura_ui.voice.ListeningRangePrefs.setRange(context, range)
                    },
                    scheme = scheme,
                )
                Text(
                    range.blurb + when (range) {
                        com.aura.aura_ui.voice.ListeningRange.NEAR ->
                            " — normal sensitivity, fewest false wakes."
                        com.aura.aura_ui.voice.ListeningRange.ROOM ->
                            " — softer voices still count as speech."
                        com.aura.aura_ui.voice.ListeningRange.ACROSS_ROOM ->
                            " — maximum sensitivity with noise filtering, so a normal " +
                                "speaking voice from the far side of the room still " +
                                "reaches Iris. Best when the phone sits on a table " +
                                "or charger."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                SliderRow(
                    label = "Mic sensitivity",
                    valueText = "${sensitivity.toInt()}%",
                    value = sensitivity,
                    range = 0f..100f,
                    scheme = scheme,
                ) { v ->
                    sensitivity = v
                    com.aura.aura_ui.voice.ListeningRangePrefs
                        .setSensitivity(context, v.toInt())
                }
                Text(
                    "Fine-tune after choosing a range. Higher sensitivity hears " +
                        "softer voices, but may also pick up TV or fan noise. " +
                        "The wake word uses the new range next time it starts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }
        Hint(
            "Far does not mean magic: Android does not let apps raise the mic " +
                "gain, so this lowers how soft a voice Iris still treats as " +
                "speech, waits longer through pauses, and wakes more easily. " +
                "In a loud room or with music playing, moving closer will " +
                "always work better. Your choice is saved.",
            scheme,
        )
    }
}

/** v30: Voice Intensity — scales the Iris Pod plasma glow (persisted). */
@Composable
private fun VoiceIntensitySection(scheme: MonoScheme) {
    val context = LocalContext.current
    var intensity by remember {
        mutableStateOf(
            com.aura.aura_ui.presentation.components.PodGlowPrefs.get(context),
        )
    }
    Column {
        MonoSectionLabel("Voice Intensity", scheme)
        MonoCardGroup(scheme) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SliderRow(
                    label = "Pod glow intensity",
                    valueText = "%.1f×".format(intensity),
                    value = intensity,
                    range = com.aura.aura_ui.presentation.components.PodGlowPrefs.MIN..
                        com.aura.aura_ui.presentation.components.PodGlowPrefs.MAX,
                    scheme = scheme,
                ) { v ->
                    intensity = v
                    com.aura.aura_ui.presentation.components.PodGlowPrefs.set(context, v)
                }
            }
        }
        Hint(
            "Controls how bright the plasma glow is on the Iris Pod bar " +
                "(Chat Hub and floating bar). Default is 1.0×.",
            scheme,
        )
        // v31 Iris Live Quick State Deck preview: same deck as Chat Hub;
        // SFX toggle is real + persisted, state pills preview the pod
        // colour here (in Chat Hub they switch the live session).
        var previewState by remember {
            mutableStateOf(com.aura.aura_ui.presentation.components.PodLiveState.IDLE)
        }
        var sfxOn by remember {
            mutableStateOf(
                com.aura.aura_ui.presentation.components.PodSfx.isEnabled(context),
            )
        }
        Spacer(Modifier.height(14.dp))
        MonoSectionLabel("Iris Live • Ultra Pro Max", scheme)
        com.aura.aura_ui.presentation.components.IrisStateDeck(
            active = previewState,
            sfxOn = sfxOn,
            onSfxToggle = { on ->
                sfxOn = on
                com.aura.aura_ui.presentation.components.PodSfx.setEnabled(context, on)
                if (on) {
                    com.aura.aura_ui.presentation.components.PodSfx.play(
                        context,
                        com.aura.aura_ui.presentation.components.PodSfx.Kind.CLICK,
                    )
                }
            },
            onState = { state ->
                previewState = state
                com.aura.aura_ui.presentation.components.PodSfx.play(
                    context,
                    com.aura.aura_ui.presentation.components.PodSfx.Kind.STATE,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Hint(
            "Preview: tap a state to see its pod colour. In Chat Hub the " +
                "same deck really starts listening, camera vision, screen " +
                "share or pause. SFX is the pod's soft click/state sound.",
            scheme,
        )
    }
}

@Composable
private fun HandsFreeSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val wakeWordEnabled by ThemeManager.enableWakeWord.collectAsStateWithLifecycle()
    var continuous by remember { mutableStateOf(VoicePreferences.continuousMode(context)) }

    Column {
        MonoSectionLabel("Hands-free", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Default.Hearing,
                title = "\"Wake up Iris\" wake word",
                subtitle = "Always listening for the wake phrase",
                trailing = {
                    MonoSwitch(
                        showStateLabel = true,
                        checked = wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            ThemeManager.updateWakeWord(enabled)
                            if (enabled) WakeWordListeningService.start(context)
                            else WakeWordListeningService.stop(context)
                        },
                        scheme = scheme,
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Default.Mic,
                title = "Continuous conversation",
                subtitle = "Mic re-opens after every reply and stays open",
                trailing = {
                    MonoSwitch(
                        showStateLabel = true,
                        checked = continuous,
                        onCheckedChange = { enabled ->
                            continuous = enabled
                            VoicePreferences.setContinuousMode(context, enabled)
                        },
                        scheme = scheme,
                    )
                },
            )
        }
        Hint(
            "Say \"ruko\" / \"pause\" to pause, \"band karo\" / \"stop\" to stop, " +
                "\"chalu karo\" / \"continue\" to resume, \"settings kholo\" for settings. " +
                "Wake word needs microphone permission and uses battery while listening.",
            scheme,
        )
    }
}

/**
 * Quick Settings tile: "Aura — Talk" in the pull-down panel. Tap starts
 * a voice session, tap again while active ends it (see AuraTileService).
 * Android 13+ can prompt to add the tile from here via
 * StatusBarManager.requestAddTileService; older versions only allow the
 * manual panel-edit (pencil) route, which the hint spells out.
 */
@Composable
private fun QuickPanelTileSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val manualHint = "Open the quick panel, tap the pencil (edit) icon and " +
        "drag the \"Iris\" tile into the panel. Then tap the tile to start " +
        "talking."
    var hint by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "Tap the button and choose \"Add\" when the system asks. Then open " +
                    "the quick panel and tap the Iris tile to start talking. " +
                    "Tap it again during a session to end it."
            } else {
                "On this Android version the tile must be added manually. $manualHint"
            },
        )
    }

    Column {
        MonoSectionLabel("Quick panel tile", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Default.GridView,
                title = "Add the Iris tile to your quick panel",
                subtitle = "Talk to Iris in one tap — start and stop from the panel",
                onClick = {
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        hint = manualHint
                    } else {
                        // Never crash on this button: any failure (no status
                        // bar service, OEM quirk) falls back to the manual
                        // instructions instead.
                        runCatching {
                            val statusBarManager =
                                context.getSystemService(StatusBarManager::class.java)
                                    ?: error("StatusBarManager unavailable")
                            statusBarManager.requestAddTileService(
                                ComponentName(context, AuraTileService::class.java),
                                "Iris",
                                AndroidIcon.createWithResource(context, R.drawable.ic_qs_aura),
                                ContextCompat.getMainExecutor(context),
                                java.util.function.Consumer { result: Int ->
                                    hint = when (result) {
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                            "Done! The Iris tile is in your quick panel — " +
                                                "open the panel and tap it to start talking."
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                            "The Iris tile is already in your quick panel — " +
                                                "open the panel and tap it to start talking."
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                                            "The tile was not added. Try again, or add it " +
                                                "manually: $manualHint"
                                        StatusBarManager.TILE_ADD_REQUEST_ERROR_REQUEST_IN_PROGRESS ->
                                            "A request is already in progress — check the " +
                                                "system prompt and choose \"Add\" there."
                                        else -> "The tile could not be added. Add it manually: $manualHint"
                                }
                                },
                                )
                        }.onFailure {
                            hint = "The tile could not be added. Add it manually: $manualHint"
                        }
                    }
                },
            )
        }
        Hint(hint, scheme)
    }
}

/**
 * Where AURA's voice plays. Auto prefers connected Bluetooth/wired earbuds (voice and mic
 * move there during a conversation); Phone speaker always uses the loudspeaker. The line
 * under the switch shows the device that would be used right now.
 */
@Composable
private fun AudioOutputSection(scheme: MonoScheme) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(VoicePreferences.audioOutputMode(context)) }
    // Re-read the live route whenever the choice changes (and once on entry).
    val currentLabel = remember(mode) { AudioOutputRouter.currentOutputLabel(context) }

    Column {
        MonoSectionLabel("Audio output", scheme)
        MonoSegmented(
            options = AudioOutputMode.entries.map { it.label },
            selectedIndex = mode.ordinal,
            onSelect = { index ->
                mode = AudioOutputMode.entries[index]
                VoicePreferences.setAudioOutputMode(context, mode)
            },
            scheme = scheme,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        Hint(
            "Now playing on: $currentLabel. " +
                if (mode == AudioOutputMode.AUTO) {
                    "Connect Bluetooth earbuds and Iris's voice (and mic) will move to them; " +
                        "disconnect and it returns to the phone speaker."
                } else {
                    "Iris will speak from the phone speaker even with earbuds connected."
                },
            scheme,
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    scheme: MonoScheme,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.textPrimary,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.textSecondary,
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = scheme.textPrimary,
                activeTrackColor = scheme.textPrimary,
                inactiveTrackColor = scheme.divider,
            ),
        )
    }
}
