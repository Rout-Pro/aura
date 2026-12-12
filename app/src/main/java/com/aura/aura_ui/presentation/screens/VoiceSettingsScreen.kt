package com.aura.aura_ui.presentation.screens

import com.aura.aura_ui.presentation.components.ambientGlow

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
import androidx.compose.runtime.collectAsState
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
import com.aura.aura_ui.voice.LocalVoiceModels
import com.aura.aura_ui.voice.LocalVoices
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch

private const val PREFS_NAME = "aura_voice_settings"
private const val KEY_SELECTED_VOICE = "selected_voice_id"
private const val KEY_GEMINI_LIVE_VOICE = "gemini_live_voice"
private const val DEFAULT_GEMINI_VOICE = "Achird"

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
    GeminiVoice("Kore", "Firm & confident"),
    GeminiVoice("Schedar", "Even & composed"),
    GeminiVoice("Pulcherrima", "Forward & expressive"),
) + listOf(
    "Zephyr", "Leda", "Orus", "Callirrhoe", "Autonoe", "Enceladus", "Iapetus", "Umbriel", "Algieba",
    "Despina", "Erinome", "Algenib", "Rasalgethi", "Laomedeia", "Achernar", "Alnilam", "Vindemiatrix",
    "Sadachbia", "Sadaltager", "Sulafat",
).map { GeminiVoice(it) }

/**
 * Voice settings, split by engine: on-device (Moonshine recognition + Piper voices) and Gemini Live.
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
            .fillMaxSize()
            .ambientGlow(),
    ) {
        MonoTopBar(
            title = "Voice",
            subtitle = "In use: " + if (liveInUse) "Gemini Live" else "On-device",
            scheme = scheme,
        )
        // One scroll for everything: language/persona/hands-free are shared by both
        // engines, so they sit above the engine tabs instead of being duplicated in each.
        LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item { LanguagePersonaSection(scheme) }
            item { HandsFreeSection(scheme) }
            item { QuickPanelTileSection(scheme) }
            item { AudioOutputSection(scheme) }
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
    val selectedState by remember(selectedId) { LocalVoiceModels.state(context, selected.model) }.collectAsState()
    // Previews go through the same engine replies use, so the user hears exactly what they will get.
    val tts = remember { AuraTTSManager(context) }
    DisposableEffect(Unit) { onDispose { tts.release() } }

    fun play(voice: LocalVoices.Voice) {
        playingId = voice.id
        tts.speak(LocalVoices.PREVIEW_TEXT, voice.id) { if (playingId == voice.id) playingId = null }
    }
    fun stop() {
        tts.stop()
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
                Hint("Download ${selected.name} to hear it. Until then the phone's built-in voice speaks.", scheme)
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
    val state by remember(voice.id) { LocalVoiceModels.state(context, voice.model) }.collectAsState()
    var confirmDelete by remember { mutableStateOf(false) }
    val base = "${voice.accent} · ${voice.gender}"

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
    val state by remember(model) { LocalVoiceModels.state(context, model) }.collectAsState()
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
 * [VoicePreferences] immediately; profile taps also move the Piper/Gemini voice selection so
 * the engines never disagree with the persona.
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
    var playing by remember { mutableStateOf<VoiceProfile?>(null) }
    // Preview through the same engine replies use (system TTS for Hindi, Piper/system else).
    val tts = remember { AuraTTSManager(context) }
    DisposableEffect(Unit) { onDispose { tts.release() } }

    fun preview(p: VoiceProfile) {
        playing = p
        tts.speak(VoicePreferences.previewText(context), p.localVoiceId) {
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
                    "downloadable Moonshine model is English-only. Hindi replies use the " +
                    "phone's Hindi voice; if none is installed, Android falls back to its " +
                    "default voice.",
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
                    title = p.label,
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
                                contentDescription = "Preview ${p.label} voice",
                                tint = scheme.textPrimary,
                            )
                        }
                    },
                )
            }
        }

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
            "Saved and sent with the system prompt. Warmth stays friendly and platonic. " +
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
            "Speed applies to every voice. Pitch applies to the phone's built-in voice " +
                "(Hindi replies and previews); downloaded Piper voices keep their own pitch.",
            scheme,
        )
    }
}

/** Wake word + continuous hands-free toggles, surfaced here as well as in Settings. */
@Composable
private fun HandsFreeSection(scheme: MonoScheme) {
    val context = LocalContext.current
    val wakeWordEnabled by ThemeManager.enableWakeWord.collectAsState()
    var continuous by remember { mutableStateOf(VoicePreferences.continuousMode(context)) }

    Column {
        MonoSectionLabel("Hands-free", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Default.Hearing,
                title = "\"Wake up AURA\" wake word",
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
        "drag the \"Aura\" tile into the panel. Then tap the tile to start " +
        "talking."
    var hint by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                "Tap the button and choose \"Add\" when the system asks. Then open " +
                    "the quick panel and tap the Aura tile to start talking. " +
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
                title = "Add the Aura tile to your quick panel",
                subtitle = "Talk to Aura in one tap — start and stop from the panel",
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
                                "Aura",
                                AndroidIcon.createWithResource(context, R.drawable.ic_qs_aura),
                                ContextCompat.getMainExecutor(context),
                                java.util.function.Consumer { result: Int ->
                                    hint = when (result) {
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                            "Done! The Aura tile is in your quick panel — " +
                                                "open the panel and tap it to start talking."
                                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                            "The Aura tile is already in your quick panel — " +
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
                    "Connect Bluetooth earbuds and AURA's voice (and mic) will move to them; " +
                        "disconnect and it returns to the phone speaker."
                } else {
                    "AURA will speak from the phone speaker even with earbuds connected."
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
