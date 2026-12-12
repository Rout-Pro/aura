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
                        "Add a voice in Voice Settings. Until then AURA replies " +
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
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ResponseStyle.entries.forEach { style ->
                        AmbientChip(
                            label = style.label,
                            selected = style == state.responseStyle,
                            onClick = { onResponseStyleChange(style) },
                        )
                    }
                }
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
                            "What AURA may start on its own. Presence and quiet " +
                                "hours still apply on top of these.",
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
                    detail = "Follow-ups on things you asked AURA to track",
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
                        "Turning all three off makes AURA purely reactive — " +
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
        subtitle = "How AURA sounds, speaks and helps — your way.",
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

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun PersonalAiIdentityPreview() {
    PersonalAiIdentityScreen()
}
