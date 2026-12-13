package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassIconWell
import android.content.Context
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.ambient.AmbientStore
import com.aura.aura_ui.ambient.Formality
import com.aura.aura_ui.ambient.IdentityExtras
import com.aura.aura_ui.ambient.Verbosity
import com.aura.aura_ui.data.preferences.VoiceLanguage
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.intelligence.IntelligenceStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// PERSONAL AI IDENTITY (v9) — how AURA presents itself to this user.
//
// Embeddable settings section ([PersonalAiIdentitySection]) plus a
// full-screen wrapper. Personality / style / formality / verbosity are
// product options; language and voice lists come from the coordinator so
// only real, configured voices are ever offered. Empty voice list shows an
// honest NOT CONFIGURED line instead of invented voices.
// ============================================================================

@Composable
fun PersonalAiIdentitySection(
    state: PersonalAiIdentityState = PersonalAiIdentityState(),
    onPersonalityChange: (PersonalityStyle) -> Unit = {},
    onLanguageChange: (String) -> Unit = {},
    onVoiceChange: (String) -> Unit = {},
    onOpenVoiceSettings: () -> Unit = {},
    onResponseStyleChange: (ResponseStyle) -> Unit = {},
    onFormalityChange: (FormalityLevel) -> Unit = {},
    onVerbosityChange: (VerbosityLevel) -> Unit = {},
    onProactiveSuggestionsToggle: (Boolean) -> Unit = {},
    onProactiveRemindersToggle: (Boolean) -> Unit = {},
    onProactiveBriefingsToggle: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        // ── Personality ─────────────────────────────────────────────────
        AmbientSection("Personality") {
            Column {
                AmbientBody(state.personality.detail)
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PersonalityStyle.entries.forEach { style ->
                        AmbientChip(
                            label = style.label,
                            selected = style == state.personality,
                            onClick = { onPersonalityChange(style) },
                        )
                    }
                }
            }
        }

        // ── Language ────────────────────────────────────────────────────
        AmbientSection("Language") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.Language)
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AmbientTitle("Conversation language")
                        AmbientBody(
                            state.languageOptions
                                .firstOrNull { it.id == state.selectedLanguageId }
                                ?.let { it.detail ?: it.label }
                                ?: "Not set yet",
                            dim = true,
                        )
                    }
                }
                if (state.languageOptions.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.languageOptions.forEach { option ->
                            AmbientChip(
                                label = option.label,
                                selected = option.id == state.selectedLanguageId,
                                onClick = { onLanguageChange(option.id) },
                            )
                        }
                    }
                }
            }
        }

        // ── Voice ───────────────────────────────────────────────────────
        AmbientSection("Voice") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.RecordVoiceOver)
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AmbientTitle("Speaking voice")
                        AmbientBody(
                            state.voiceOptions
                                .firstOrNull { it.id == state.selectedVoiceId }
                                ?.let { it.detail ?: it.label }
                                ?: "No voice configured yet",
                            dim = true,
                        )
                    }
                    Spacer(Modifier.size(10.dp))
                    if (state.voiceOptions.isEmpty()) {
                        NotConfiguredPill()
                    }
                }
                if (state.voiceOptions.isEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    AmbientBody(
                        "Add a voice in Voice Settings. Until then Iris replies " +
                            "in text and never pretends a voice is set up.",
                        dim = true,
                    )
                    Spacer(Modifier.height(12.dp))
                    GlassActionButton(
                        text = "Open Voice Settings",
                        onClick = onOpenVoiceSettings,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.voiceOptions.forEach { option ->
                            AmbientChip(
                                label = option.label,
                                selected = option.id == state.selectedVoiceId,
                                onClick = { onVoiceChange(option.id) },
                            )
                        }
                    }
                }
            }
        }

        // ── Response style ──────────────────────────────────────────────
        AmbientSection("Response Style") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.Forum)
                    Spacer(Modifier.size(13.dp))
                    AmbientTitle("How answers are shaped", modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                AmbientBody(
                    "Formality and verbosity are saved preferences. They are " +
                        "stored on this phone; the live persona prompt does not " +
                        "apply them yet, so this screen does not claim otherwise.",
                    dim = true,
                )
                AmbientRowDivider()
                AmbientTitle("Formality")
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FormalityLevel.entries.forEach { level ->
                        AmbientChip(
                            label = level.label,
                            selected = level == state.formality,
                            onClick = { onFormalityChange(level) },
                        )
                    }
                }
                AmbientRowDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.Speed)
                    Spacer(Modifier.size(13.dp))
                    AmbientTitle("Verbosity", modifier = Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VerbosityLevel.entries.forEach { level ->
                        AmbientChip(
                            label = level.label,
                            selected = level == state.verbosity,
                            onClick = { onVerbosityChange(level) },
                        )
                    }
                }
            }
        }

        // ── Proactive preferences ───────────────────────────────────────
        AmbientSection("Proactive Preferences") {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.Notifications)
                    Spacer(Modifier.size(13.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AmbientTitle("Proactive help")
                        AmbientBody(
                            "What Iris may start on its own. Turning any of " +
                                "these on also turns the proactive master switch " +
                                "on; presence and quiet hours still apply.",
                            dim = true,
                        )
                    }
                }
                AmbientRowDivider()
                IdentityToggleRow(
                    title = "Suggestions",
                    detail = "Useful ideas based on context, asked first",
                    checked = state.proactiveSuggestions,
                    onCheckedChange = onProactiveSuggestionsToggle,
                )
                AmbientRowDivider()
                IdentityToggleRow(
                    title = "Reminders",
                    detail = "Follow-ups on things you asked Iris to track",
                    checked = state.proactiveReminders,
                    onCheckedChange = onProactiveRemindersToggle,
                )
                AmbientRowDivider()
                IdentityToggleRow(
                    title = "Briefings",
                    detail = "A short summary at times you choose",
                    checked = state.proactiveBriefings,
                    onCheckedChange = onProactiveBriefingsToggle,
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    GlassIconWell(icon = Icons.Outlined.Tune)
                    Spacer(Modifier.size(13.dp))
                    AmbientBody(
                        "Turning all three off makes Iris purely reactive — " +
                            "it only speaks when spoken to.",
                        dim = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun IdentityToggleRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            AmbientTitle(title)
            AmbientBody(detail, dim = true)
        }
        Spacer(Modifier.size(10.dp))
        AuraSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            showStateLabel = true,
        )
    }
}

/** Full-screen wrapper, if the coordinator routes identity as its own page. */
@Composable
fun PersonalAiIdentityScreen(
    state: PersonalAiIdentityState = PersonalAiIdentityState(),
    onBack: () -> Unit = {},
    onPersonalityChange: (PersonalityStyle) -> Unit = {},
    onLanguageChange: (String) -> Unit = {},
    onVoiceChange: (String) -> Unit = {},
    onOpenVoiceSettings: () -> Unit = {},
    onResponseStyleChange: (ResponseStyle) -> Unit = {},
    onFormalityChange: (FormalityLevel) -> Unit = {},
    onVerbosityChange: (VerbosityLevel) -> Unit = {},
    onProactiveSuggestionsToggle: (Boolean) -> Unit = {},
    onProactiveRemindersToggle: (Boolean) -> Unit = {},
    onProactiveBriefingsToggle: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    AuraScreenScaffold(
        title = "Personal AI Identity",
        subtitle = "How Iris sounds, speaks and helps — your way.",
        onBack = onBack,
        modifier = modifier,
    ) {
        PersonalAiIdentitySection(
            state = state,
            onPersonalityChange = onPersonalityChange,
            onLanguageChange = onLanguageChange,
            onVoiceChange = onVoiceChange,
            onOpenVoiceSettings = onOpenVoiceSettings,
            onResponseStyleChange = onResponseStyleChange,
            onFormalityChange = onFormalityChange,
            onVerbosityChange = onVerbosityChange,
            onProactiveSuggestionsToggle = onProactiveSuggestionsToggle,
            onProactiveRemindersToggle = onProactiveRemindersToggle,
            onProactiveBriefingsToggle = onProactiveBriefingsToggle,
        )
        Spacer(Modifier.height(28.dp))
    }
}


// ============================================================================
// WIRED ROUTE — identity is VoicePreferences (mode/language/voice) plus
// IntelligenceStore proactive categories plus AmbientStore formality/
// verbosity. The same stores Settings → Voice and Intelligence use, so the
// screens can never disagree. A running Live session keeps the persona it
// started with; a mode change applies from the next conversation.
// ============================================================================

@Composable
fun PersonalAiIdentityRoute(onBack: () -> Unit, onOpenVoiceSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(PersonalAiIdentityState()) }
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(refresh) {
        state = withContext(Dispatchers.IO) { loadIdentityState(context) }
    }

    fun act(block: (Context) -> Unit) {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { block(context.applicationContext) }
            }
            refresh++
        }
    }

    PersonalAiIdentityScreen(
        state = state,
        onBack = onBack,
        onPersonalityChange = { style ->
            act { ctx ->
                VoicePreferences.setPersonaStyle(
                    ctx,
                    when (style) {
                        PersonalityStyle.PROFESSIONAL -> PersonaStyle.PROFESSIONAL
                        PersonalityStyle.RUBY -> PersonaStyle.GF
                        PersonalityStyle.STANDARD -> PersonaStyle.STANDARD
                        PersonalityStyle.BUTLER -> PersonaStyle.BUTLER
                        PersonalityStyle.DARK -> PersonaStyle.DARK
                        PersonalityStyle.DOST -> PersonaStyle.DOST
                    },
                )
            }
        },
        onLanguageChange = { id ->
            act { ctx ->
                VoiceLanguage.entries.firstOrNull { it.name == id }
                    ?.let { VoicePreferences.setLanguage(ctx, it) }
            }
        },
        onVoiceChange = { id ->
            act { ctx ->
                VoiceProfile.entries.firstOrNull { it.name == id }
                    ?.let { VoicePreferences.setProfile(ctx, it) }
            }
        },
        onOpenVoiceSettings = onOpenVoiceSettings,
        // No store backs a separate response-style choice; the section no
        // longer offers chips for it.
        onResponseStyleChange = {},
        onFormalityChange = { level ->
            act { ctx ->
                AmbientStore.hydrate(ctx)
                AmbientStore.saveIdentityExtras(
                    ctx,
                    AmbientStore.identityExtras.value.copy(
                        formality = when (level) {
                            FormalityLevel.CASUAL -> Formality.CASUAL
                            FormalityLevel.NEUTRAL -> Formality.BALANCED
                            FormalityLevel.FORMAL -> Formality.FORMAL
                        },
                    ),
                )
            }
        },
        onVerbosityChange = { level ->
            act { ctx ->
                AmbientStore.hydrate(ctx)
                AmbientStore.saveIdentityExtras(
                    ctx,
                    AmbientStore.identityExtras.value.copy(
                        verbosity = when (level) {
                            VerbosityLevel.BRIEF -> Verbosity.BRIEF
                            VerbosityLevel.BALANCED -> Verbosity.BALANCED
                            VerbosityLevel.DETAILED -> Verbosity.DETAILED
                        },
                    ),
                )
            }
        },
        onProactiveSuggestionsToggle = { enabled ->
            act { ctx ->
                IntelligenceStore.updateSettings(ctx) { it.copy(masterEnabled = enabled) }
            }
        },
        onProactiveRemindersToggle = { enabled ->
            act { ctx ->
                IntelligenceStore.updateSettings(ctx) {
                    it.copy(
                        remindersEnabled = enabled,
                        masterEnabled = it.masterEnabled || enabled,
                    )
                }
            }
        },
        onProactiveBriefingsToggle = { enabled ->
            act { ctx ->
                IntelligenceStore.updateSettings(ctx) {
                    it.copy(
                        dailyEnabled = enabled,
                        masterEnabled = it.masterEnabled || enabled,
                    )
                }
            }
        },
    )
}

/** One full real-state read. Call on IO. */
private fun loadIdentityState(context: Context): PersonalAiIdentityState {
    val app = context.applicationContext
    AmbientStore.hydrate(app)
    IntelligenceStore.hydrate(app)
    val extras: IdentityExtras = AmbientStore.identityExtras.value
    val proactive = IntelligenceStore.settings.value
    return PersonalAiIdentityState(
        personality = when (VoicePreferences.personaStyle(app)) {
            PersonaStyle.PROFESSIONAL -> PersonalityStyle.PROFESSIONAL
            PersonaStyle.GF -> PersonalityStyle.RUBY
            PersonaStyle.STANDARD -> PersonalityStyle.STANDARD
            PersonaStyle.BUTLER -> PersonalityStyle.BUTLER
            PersonaStyle.DARK -> PersonalityStyle.DARK
            PersonaStyle.DOST -> PersonalityStyle.DOST
        },
        languageOptions = VoiceLanguage.entries.map {
            IdentityOption(it.name, it.label, it.blurb)
        },
        selectedLanguageId = VoicePreferences.language(app).name,
        voiceOptions = VoiceProfile.entries.map {
            IdentityOption(it.name, it.displayLabel, it.blurb)
        },
        selectedVoiceId = VoicePreferences.profile(app).name,
        formality = when (extras.formality) {
            Formality.CASUAL -> FormalityLevel.CASUAL
            Formality.BALANCED -> FormalityLevel.NEUTRAL
            Formality.FORMAL -> FormalityLevel.FORMAL
        },
        verbosity = when (extras.verbosity) {
            Verbosity.BRIEF -> VerbosityLevel.BRIEF
            Verbosity.BALANCED -> VerbosityLevel.BALANCED
            Verbosity.DETAILED -> VerbosityLevel.DETAILED
        },
        proactiveSuggestions = proactive.masterEnabled,
        proactiveReminders = proactive.masterEnabled && proactive.remindersEnabled,
        proactiveBriefings = proactive.masterEnabled && proactive.dailyEnabled,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun PersonalAiIdentityPreview() {
    PersonalAiIdentityScreen()
}
