package com.aura.aura_ui.presence.character

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.presentation.components.AuraOrb
import com.aura.aura_ui.presentation.components.AuraOrbState
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presence.persona.PersonaCatalog
import com.aura.aura_ui.presence.wallpaper.WallpaperSetup
import com.aura.aura_ui.presence.wallpaper.WallpaperStyle
import com.aura.aura_ui.presence.wallpaper.WigglePart
import com.aura.aura_ui.presence.wallpaper.CharacterExpression
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.ui.theme.HudReactorRing
import com.aura.aura_ui.ui.theme.OrbTheme
import com.aura.aura_ui.ui.theme.OrbThemePrefs
import com.aura.aura_ui.services.VoiceStatusRegistry
import kotlinx.coroutines.delay

/**
 * Iris v18 — Character & Wallpaper. The companion sprite beside the Orb,
 * persona switching, and the live wallpaper setup with honest status:
 * the wallpaper is only "active" when Android says Iris is the current
 * wallpaper, and opening the picker is never reported as setting it.
 */
@Composable
fun CharacterModeScreen(
    onBack: () -> Unit,
    onOpenMemoryGraph: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val characterOn by CharacterModePrefs.enabled.collectAsStateWithLifecycle()
    val orbTheme by OrbThemePrefs.theme.collectAsStateWithLifecycle()
    val voiceStatus by VoiceStatusRegistry.status.collectAsStateWithLifecycle()
    val audioLevel = VoiceStatusRegistry.audioLevel.collectAsStateWithLifecycle()
    var persona by remember { mutableStateOf(VoicePreferences.personaStyle(context)) }
    var wallpaperActive by remember { mutableStateOf(WallpaperSetup.isActive(context)) }
    var pickerNote by remember { mutableStateOf<String?>(null) }
    var wallpaperStyle by remember { mutableStateOf(WallpaperSetup.style(context)) }
    var hasCustomPhoto by remember { mutableStateOf(WallpaperSetup.hasCustomPhoto(context)) }
    var photoNote by remember { mutableStateOf<String?>(null) }
    var wigglePart by remember { mutableStateOf(WallpaperSetup.wigglePart(context)) }
    var wiggleIntensity by remember {
        mutableStateOf(WallpaperSetup.wiggleIntensity(context))
    }
    var wiggleSpeed by remember { mutableStateOf(WallpaperSetup.wiggleSpeed(context)) }
    var tapReaction by remember { mutableStateOf(WallpaperSetup.tapReaction(context)) }
    var expression by remember { mutableStateOf(WallpaperSetup.expression(context)) }
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            val saved = WallpaperSetup.saveCustomPhoto(context, uri)
            hasCustomPhoto = WallpaperSetup.hasCustomPhoto(context)
            if (saved) {
                wallpaperStyle = WallpaperStyle.LIVE_CHARACTER
                WallpaperSetup.setStyle(context, WallpaperStyle.LIVE_CHARACTER)
                photoNote = "Your character photo is saved on this phone only. " +
                    "Set the live wallpaper below and she will appear full-length."
            } else {
                photoNote = "That photo could not be read. Try another image."
            }
        }
    }

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        CharacterModePrefs.hydrate(context)
        OrbThemePrefs.hydrate(context)
        // The user may set the wallpaper in the system picker and come back;
        // re-check the real state instead of remembering a claim. Poll only
        // while resumed — a background screen must not wake every 2 s.
        lifecycleOwner.lifecycle.repeatOnLifecycle(
            androidx.lifecycle.Lifecycle.State.RESUMED,
        ) {
            while (true) {
                wallpaperActive = WallpaperSetup.isActive(context)
                persona = VoicePreferences.personaStyle(context)
                delay(2000)
            }
        }
    }

    val orbState = when (voiceStatus) {
        AuraStatus.Listening -> AuraOrbState.LISTENING
        AuraStatus.Speaking -> AuraOrbState.SPEAKING
        AuraStatus.Thinking, AuraStatus.Acting, AuraStatus.Verifying -> AuraOrbState.PROCESSING
        AuraStatus.Idle -> AuraOrbState.IDLE
    }

    AuraScreenScaffold(
        title = "Character & Wallpaper",
        subtitle = "Orb character, personas and live wallpaper",
        onBack = onBack,
    ) {
        // Live preview: Orb with the companion beside it, real voice state.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF0B1020), RoundedCornerShape(20.dp))
                .border(1.dp, Color(0xFF26304D), RoundedCornerShape(20.dp))
                .padding(vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(contentAlignment = Alignment.Center) {
                    if (orbTheme == OrbTheme.HUD_REACTOR) {
                        HudReactorRing(state = orbState, level = audioLevel, size = 196.dp)
                    }
                    if (orbTheme == OrbTheme.CHARACTER) {
                        com.aura.aura_ui.presentation.components.IrisOrbCharacter(
                            state = orbState,
                            level = audioLevel,
                            persona = persona,
                            onTap = {},
                            size = 164.dp,
                        )
                    } else {
                        AuraOrb(
                            state = orbState,
                            level = audioLevel,
                            onTap = {},
                            size = 132.dp,
                        )
                    }
                }
                if (orbTheme != OrbTheme.CHARACTER) {
                    Spacer(Modifier.size(6.dp))
                    IrisCharacter(
                        persona = persona,
                        state = orbState,
                        size = 104.dp,
                        voiceLevel = audioLevel,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${PersonaCatalog.info(persona).personaName} · ${PersonaCatalog.displayName(persona)} — " +
                "the companion follows the real voice state: listening, thinking, speaking.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))

        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Character mode",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Show the small companion beside the Classic/HUD Orb on " +
                            "Home. With the Character Orb she is already inside " +
                            "the globe, so no second sprite appears.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AuraSwitch(
                    checked = characterOn,
                    onCheckedChange = { CharacterModePrefs.setEnabled(context, it) },
                    showStateLabel = true,
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        SectionCard {
            Text(
                "Orb theme",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Character is the default: Iris herself inside the glass Orb. " +
                    "Classic is the original Siri-like Orb, and HUD Reactor adds a " +
                    "rotating instrument ring around it. Your choice applies on " +
                    "Home immediately and stays saved.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OrbTheme.entries.forEach { theme ->
                val selected = theme == orbTheme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { OrbThemePrefs.setTheme(context, theme) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(theme.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            theme.blurb,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        Modifier
                            .size(20.dp)
                            .background(
                                if (selected) Color(0xFF2FD68F) else Color.Transparent,
                                CircleShape,
                            )
                            .border(
                                1.5.dp,
                                if (selected) Color(0xFF2FD68F)
                                else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            ),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        SectionCard {
            Text(
                "Persona",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Same choice as Settings → Voice → Conversation mode. You can also say " +
                    "“Butler mode on karo”, “Dark persona on karo” or “Dost mode on karo”.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            PersonaCatalog.all.forEach { info ->
                val selected = info.style == persona
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            persona = info.style
                            VoicePreferences.setPersonaStyle(context, info.style)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IrisCharacter(
                        persona = info.style,
                        state = AuraOrbState.IDLE,
                        size = 44.dp,
                    )
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(info.displayName, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            info.blurb,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        Modifier
                            .size(20.dp)
                            .background(
                                if (selected) Color(0xFF2FD68F) else Color.Transparent,
                                CircleShape,
                            )
                            .border(
                                1.5.dp,
                                if (selected) Color(0xFF2FD68F)
                                else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            ),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        SectionCard {
            Text(
                "Live wallpaper",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            // v23: Siri Orb (flowing colour sphere) or the character face.
            WallpaperStyle.entries.forEach { entry ->
                val selected = entry == wallpaperStyle
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable {
                            wallpaperStyle = entry
                            WallpaperSetup.setStyle(context, entry)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(entry.label, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            entry.blurb,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        Modifier.size(20.dp)
                            .background(
                                if (selected) Color(0xFF2FD68F) else Color.Transparent,
                                CircleShape,
                            )
                            .border(
                                1.5.dp,
                                if (selected) Color(0xFF2FD68F)
                                else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            ),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                if (wallpaperActive) {
                    "Iris is your live wallpaper now — checked with Android. " +
                        when (wallpaperStyle) {
                            WallpaperStyle.LIVE_CHARACTER ->
                                "Your character stands full-length on the home " +
                                    "screen — gentle bob, glow, floating hearts — " +
                                    "and reacts to the real voice state. The photo " +
                                    "is still; the life is the animation around her."
                            WallpaperStyle.ORB_CHARACTER ->
                                "The Orb girl lives in the glass globe — waving, " +
                                    "deep blush, floating hearts."
                            WallpaperStyle.SIRI_ORB ->
                                "The Siri Orb flows slowly at rest and pulses with the " +
                                    "real voice state while listening or speaking."
                            WallpaperStyle.CHARACTER ->
                                "The companion breathes at rest, rings while listening " +
                                    "and arcs while speaking, in the persona's colour."
                        }
                } else {
                    "Iris is not your wallpaper yet. Android only lets you set a live " +
                        "wallpaper from its own picker — the button opens that picker on " +
                        "the Iris wallpaper; tap “Set wallpaper” there to finish."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Battery: frames run only while the home screen is visible, stop when " +
                    "the screen turns off, and stay near 10 fps at rest.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    val opened = WallpaperSetup.openPicker(context)
                    pickerNote = if (opened) {
                        "Picker opened. Choose “Set wallpaper” there — this screen will " +
                            "confirm once Android reports Iris as active."
                    } else {
                        "The wallpaper picker could not be opened on this phone. " +
                            "Long-press the home screen → Wallpaper → Live wallpapers → Iris."
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (wallpaperActive) "Change live wallpaper" else "Set Iris live wallpaper")
            }
            pickerNote?.let { note ->
                Spacer(Modifier.height(6.dp))
                Text(note, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Your own character photo",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (hasCustomPhoto) {
                    "Your photo is the live character now. It stays only on " +
                        "this phone — never uploaded."
                } else {
                    "Give Iris a character photo and she becomes the live " +
                        "wallpaper character in the globe. Stored only on " +
                        "this phone, never uploaded."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { photoPicker.launch("image/*") },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (hasCustomPhoto) "Change character photo" else "Choose character photo")
            }
            if (hasCustomPhoto) {
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = {
                        WallpaperSetup.clearCustomPhoto(context)
                        hasCustomPhoto = false
                        photoNote = "Photo removed — the approved Orb character is back."
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Remove my photo") }
            }
            photoNote?.let { note ->
                Spacer(Modifier.height(6.dp))
                Text(note, style = MaterialTheme.typography.bodySmall)
            }
        }

        Spacer(Modifier.height(12.dp))
        SectionCard {
            Text(
                "Wiggle customize",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                "Pick a part of the live character to wiggle, like Vivo's " +
                    "customize. Regions are approximate bands of the photo.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            WigglePart.entries.forEach { part ->
                val selected = part == wigglePart
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable {
                            wigglePart = part
                            WallpaperSetup.setWigglePart(context, part)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        part.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.size(20.dp)
                            .background(
                                if (selected) Color(0xFF2FD68F) else Color.Transparent,
                                CircleShape,
                            )
                            .border(
                                1.5.dp,
                                if (selected) Color(0xFF2FD68F)
                                else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            ),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("Expression", style = MaterialTheme.typography.bodyMedium)
            CharacterExpression.entries.forEach { entry ->
                val selected = entry == expression
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clickable {
                            expression = entry
                            WallpaperSetup.setExpression(context, entry)
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        entry.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Box(
                        Modifier.size(20.dp)
                            .background(
                                if (selected) Color(0xFF2FD68F) else Color.Transparent,
                                CircleShape,
                            )
                            .border(
                                1.5.dp,
                                if (selected) Color(0xFF2FD68F)
                                else MaterialTheme.colorScheme.outline,
                                CircleShape,
                            ),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Wiggle intensity",
                style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
                value = wiggleIntensity,
                onValueChange = {
                    wiggleIntensity = it
                    WallpaperSetup.setWiggleIntensity(context, it)
                },
                valueRange = 0f..1f,
            )
            Text(
                "Wiggle speed",
                style = MaterialTheme.typography.bodyMedium,
            )
            Slider(
                value = wiggleSpeed,
                onValueChange = {
                    wiggleSpeed = it
                    WallpaperSetup.setWiggleSpeed(context, it)
                },
                valueRange = 0.5f..2f,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "Tap reaction",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Tap the wallpaper: she wiggles with a heart burst.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AuraSwitch(
                    checked = tapReaction,
                    onCheckedChange = {
                        tapReaction = it
                        WallpaperSetup.setTapReaction(context, it)
                    },
                    showStateLabel = true,
                )
            }
        }

        if (onOpenMemoryGraph != null) {
            Spacer(Modifier.height(12.dp))
            SectionCard {
                Text(
                    "Memory Graph",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "Your memories, reminders and documents as a network — confirmed " +
                        "by you in green, Iris's own links in violet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Button(onClick = onOpenMemoryGraph, modifier = Modifier.fillMaxWidth()) {
                    Text("Open Memory Graph")
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) { content() }
}
