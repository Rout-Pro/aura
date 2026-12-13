package com.aura.aura_ui.presentation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.data.preferences.EdgeLightPrefs
import com.aura.aura_ui.data.preferences.EdgeLightPreset
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraWordmark
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.EdgeLightAgentState
import com.aura.aura_ui.presentation.components.EdgeLightOverlay
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.presentation.components.swatchColor
import com.aura.aura_ui.presentation.components.swatchColors
import com.aura.aura_ui.ui.theme.Mono
import kotlinx.coroutines.delay

// ============================================================================
// EDGE LIGHT SETTINGS — enable toggle, auto (agent-state) mode, preset
// picker, and per-preset speed/intensity sliders, with a live preview.
// Black minimal glass, same Mono components as every other settings screen.
//
// The preview always animates (even while the feature is toggled off) so the
// user can see a preset before enabling it; in auto mode it cycles through
// the agent states. Music Sync previews at its dim resting glow because
// there is no microphone level on this screen — no fake beat.
// ============================================================================

private fun presetIcon(preset: EdgeLightPreset): ImageVector = when (preset) {
    EdgeLightPreset.AURORA -> Icons.Outlined.AutoAwesome
    EdgeLightPreset.NEON_PULSE -> Icons.Outlined.Bolt
    EdgeLightPreset.BREATHING_GLOW -> Icons.Outlined.Spa
    EdgeLightPreset.RAINBOW_SWEEP -> Icons.Outlined.Palette
    EdgeLightPreset.ICE_BLUE -> Icons.Outlined.AcUnit
    EdgeLightPreset.SUNSET -> Icons.Outlined.WbTwilight
    EdgeLightPreset.OCEAN -> Icons.Outlined.Waves
    EdgeLightPreset.MONO_WHITE -> Icons.Outlined.Circle
    EdgeLightPreset.MUSIC_SYNC -> Icons.Outlined.GraphicEq
}

private fun stateLabel(state: EdgeLightAgentState): String = when (state) {
    EdgeLightAgentState.IDLE -> "Idle"
    EdgeLightAgentState.LISTENING -> "Listening"
    EdgeLightAgentState.THINKING -> "Thinking"
    EdgeLightAgentState.SPEAKING -> "Speaking"
    EdgeLightAgentState.ACTING -> "Acting"
}

@Composable
fun EdgeLightSettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current

    remember(context) { EdgeLightPrefs.hydrate(context) }
    val settings by EdgeLightPrefs.settings.collectAsStateWithLifecycle()

    // Auto-mode preview cycles the states so each colour can be seen.
    var previewState by remember { mutableStateOf(EdgeLightAgentState.LISTENING) }
    LaunchedEffect(settings.autoMode) {
        if (!settings.autoMode) return@LaunchedEffect
        val cycle = listOf(
            EdgeLightAgentState.LISTENING,
            EdgeLightAgentState.THINKING,
            EdgeLightAgentState.SPEAKING,
            EdgeLightAgentState.ACTING,
            EdgeLightAgentState.IDLE,
        )
        var index = 0
        while (true) {
            previewState = cycle[index % cycle.size]
            index++
            delay(2_200)
        }
    }

    AuraScreenScaffold(
        title = "Edge Light",
        subtitle = "Animated glow around the screen edges",
        onBack = onNavigateBack,
        modifier = modifier,
    ) {
        // ── Live preview ────────────────────────────────────────────────
        Spacer(Modifier.height(Mono.Space.sm))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .liquidGlass(Mono.ShapeCard),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                AuraWordmark(color = scheme.textPrimary, fontSize = 24.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        settings.autoMode -> "Auto · ${stateLabel(previewState)}"
                        settings.preset == EdgeLightPreset.MUSIC_SYNC ->
                            "Music Sync (mic level) · resting glow — " +
                                "brightens with the mic level while Iris listens"
                        else -> settings.preset.displayName
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                if (!settings.enabled) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Preview only — Edge Light is off",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                    )
                }
            }
            EdgeLightOverlay(
                settings = settings.copy(enabled = true),
                agentState = previewState,
                audioLevel = 0f,
                cornerRadius = 26.dp,
            )
        }

        // ── Enable + auto mode ──────────────────────────────────────────
        MonoSectionLabel("Edge Light", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.BlurOn,
                title = "Edge Light",
                subtitle = "Glow around the edges while you are in the app",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = settings.enabled,
                        onCheckedChange = { EdgeLightPrefs.setEnabled(context, it) },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Psychology,
                title = "Auto — follow Iris",
                subtitle = "Colour changes with what Iris is doing. " +
                    "Picking a preset below turns this off.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = settings.autoMode,
                        onCheckedChange = { EdgeLightPrefs.setAutoMode(context, it) },
                    )
                },
            )
            if (settings.autoMode) {
                MonoDivider()
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    EdgeLightAgentState.entries.forEach { state ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(state.swatchColor),
                            )
                            Text(
                                text = stateLabel(state),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.textPrimary,
                            )
                        }
                    }
                }
            }
        }

        // ── Presets — preview 2-column glass grid with gradient swatches ──
        MonoSectionLabel("Presets", scheme)
        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            EdgeLightPreset.entries.chunked(2).forEach { rowPresets ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    rowPresets.forEach { preset ->
                        val selected = !settings.autoMode && settings.preset == preset
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .liquidGlass(RoundedCornerShape(26.dp), strong = selected)
                                .then(
                                    if (selected) {
                                        Modifier.border(
                                            1.5.dp,
                                            Color.White.copy(alpha = 0.45f),
                                            RoundedCornerShape(26.dp),
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable {
                                    EdgeLightPrefs.setPreset(context, preset)
                                    if (settings.autoMode) {
                                        EdgeLightPrefs.setAutoMode(context, false)
                                    }
                                }
                                .padding(13.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(15.dp))
                                    .background(Brush.linearGradient(preset.swatchColors)),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = preset.displayName,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                    ),
                                    color = scheme.textPrimary,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected",
                                        tint = Color(0xFF5DF08C),
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = preset.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.textSecondary,
                            )
                        }
                    }
                    if (rowPresets.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // ── Speed + intensity (saved per preset) ────────────────────────
        MonoSectionLabel("Tune · ${settings.preset.displayName}", scheme)
        MonoCardGroup(scheme) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Glow speed",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = scheme.textPrimary,
                    )
                    Text(
                        text = String.format("%.2f×", settings.speed),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.textSecondary,
                    )
                }
                Slider(
                    value = settings.speed,
                    onValueChange = { EdgeLightPrefs.setSpeed(context, it) },
                    valueRange = EdgeLightPrefs.SPEED_MIN..EdgeLightPrefs.SPEED_MAX,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color(0x29FFFFFF),
                    ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Glow intensity",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.Medium,
                        ),
                        color = scheme.textPrimary,
                    )
                    Text(
                        text = "${(settings.intensity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.textSecondary,
                    )
                }
                Slider(
                    value = settings.intensity,
                    onValueChange = { EdgeLightPrefs.setIntensity(context, it) },
                    valueRange = EdgeLightPrefs.INTENSITY_MIN..EdgeLightPrefs.INTENSITY_MAX,
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color(0x29FFFFFF),
                    ),
                )
                Text(
                    text = "Speed and intensity are saved separately for each preset.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }

        // ── Honest notes ────────────────────────────────────────────────
        MonoSectionLabel("Good to know", scheme)
        MonoCardGroup(scheme) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Battery: Edge Light animates only while Iris is on " +
                        "screen and stops completely when switched off. Faster " +
                        "speeds and higher intensity use a little more power.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Text(
                    text = "Music Sync (mic level) reacts to the microphone level " +
                        "while Iris is listening. It cannot hear music playing " +
                        "in other apps, and with no mic level it rests at a dim glow.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Text(
                    text = "This is separate from the white edge glow shown while " +
                        "Iris works in other apps — that has its own \"Edge lighting\" " +
                        "switch in Settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }
        Spacer(Modifier.height(Mono.Space.xxl))
    }
}
