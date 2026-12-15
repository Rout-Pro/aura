package com.aura.aura_ui.personal

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.agent.conversation.PersonaOwner
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.automation.registry.AppCapabilityRegistry
import com.aura.aura_ui.automation.registry.AppCategory
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoChip
import com.aura.aura_ui.ecosystem.EcoInfoChip
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoSectionLabel
import com.aura.aura_ui.ecosystem.EcoStatusPill
import com.aura.aura_ui.ecosystem.EcoTextField
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.permissions.AuraPermission
import com.aura.aura_ui.presentation.permissions.PermissionKind
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.PermissionRequestStore
import com.aura.aura_ui.presentation.permissions.openAppPermissionSettings
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.presentation.permissions.permanentlyDeniedIds
import com.aura.aura_ui.presentation.permissions.rememberPermissionStatuses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ============================================================================
// GUIDED SETUP / CALIBRATION (v18) — the first-run "let me understand your
// phone" step, and the same screen again from Settings → Guided setup.
//
// Everything shown is read live: the real launchable-app count from
// AppCapabilityRegistry, the real permission states from PermissionRegistry,
// the saved owner/assistant names. No invented numbers, no fake "all set".
// Permissions are explained one by one with their reason BEFORE any system
// page opens, and each row routes through the existing crash-fixed flow
// (runtime launcher / openPermissionSystemPage supplied by the caller in
// onboarding; the same pattern standalone). This step never blocks: every
// part is skippable and changeable later in Settings.
// ============================================================================

/** Standalone screen (Settings → Guided setup). */
@Composable
fun GuidedSetupScreen(onBack: () -> Unit, onOpenApiKeys: () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val refresh = remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh.intValue++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refresh.intValue++ }

    AuraScreenScaffold(
        title = "Guided setup",
        subtitle = "Let your assistant understand this phone.",
        onBack = onBack,
        scrollable = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            // v29: keys are the first thing setup needs — link straight
            // to the one API Keys hub.
            EcoSectionLabel("API Keys")
            EcoCard {
                Column {
                    EcoTitle("Model keys yahan daalo")
                    Spacer(Modifier.height(4.dp))
                    EcoBody(
                        "Gemini, Groq, OpenRouter, ElevenLabs, Tavily — sab keys " +
                            "ek hi jagah. Tap karke provider chuno aur key daal do.",
                        dim = true,
                    )
                    Spacer(Modifier.height(10.dp))
                    EcoPrimaryButton("Open API Keys") { onOpenApiKeys() }
                }
            }
            Spacer(Modifier.height(12.dp))
            GuidedSetupContent(
                refreshTrigger = refresh,
                onRequestRuntime = { perm ->
                    val denied = runCatching {
                        permanentlyDeniedIds(context, onlyIds = setOf(perm.id))
                    }.getOrDefault(emptySet())
                    if (perm.id in denied) {
                        openAppPermissionSettings(context)
                    } else {
                        PermissionRequestStore.markRequested(context, perm.id)
                        runCatching {
                            runtimeLauncher.launch(perm.runtimePermissions.toTypedArray())
                        }.onFailure { openAppPermissionSettings(context) }
                    }
                },
                onOpenSystem = { perm ->
                    runCatching {
                        openPermissionSystemPage(context, perm, onScreenCapture = {})
                    }
                },
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * The calibration content. In onboarding it is the final step; the caller
 * supplies the permission launchers so the crash-fixed onboarding flow
 * (settle, persistence, renderer guard) is reused exactly, not copied.
 */
@Composable
fun GuidedSetupContent(
    refreshTrigger: State<Int>,
    onRequestRuntime: (AuraPermission) -> Unit,
    onOpenSystem: (AuraPermission) -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AssistantIdentity.hydrate(context) }
    val assistantName by AssistantIdentity.name.collectAsStateWithLifecycle()

    // ── Real app inventory ────────────────────────────────────────────
    var appCount by remember { mutableStateOf<Int?>(null) }
    var topCategories by remember { mutableStateOf<List<Pair<AppCategory, Int>>>(emptyList()) }
    var knownApps by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        val apps = withContext(Dispatchers.IO) {
            runCatching { AppCapabilityRegistry.shared(context).apps() }
                .getOrDefault(emptyList())
        }
        appCount = apps.size
        knownApps = apps.count { it.knownActions.isNotEmpty() }
        topCategories = apps.groupingBy { it.category }.eachCount()
            .entries.sortedByDescending { it.value }
            .take(4)
            .map { it.key to it.value }
    }

    EcoSectionLabel("Your phone, understood")
    EcoCard {
        Column {
            EcoTitle(
                when (val count = appCount) {
                    null -> "Counting your apps…"
                    0 -> "No launchable apps found yet"
                    else -> "$assistantName found $count apps on this phone"
                },
            )
            Spacer(Modifier.height(4.dp))
            EcoBody(
                when {
                    appCount == null ->
                        "Reading the real app list — nothing is guessed."
                    (appCount ?: 0) == 0 ->
                        "The scan came back empty, so $assistantName will not " +
                            "claim to know your apps. It re-scans when you ask " +
                            "to open something."
                    else ->
                        "These are the apps $assistantName can open by name. " +
                            if (knownApps > 0) {
                                "$knownApps of them also have known in-app actions " +
                                    "(like opening Reels) that work deterministically."
                            } else {
                                "In-app actions are learned per app; opening by " +
                                    "name works for all of them."
                            }
                },
                dim = true,
            )
            if (topCategories.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    topCategories.forEach { (category, count) ->
                        EcoInfoChip("${categoryLabel(category)} · $count")
                    }
                }
            }
        }
    }

    // ── Names ─────────────────────────────────────────────────────────
    var ownerName by remember { mutableStateOf(PersonaOwner.get(context).orEmpty()) }
    var assistantInput by remember { mutableStateOf("") }
    var nameStatus by remember { mutableStateOf<String?>(null) }

    EcoSectionLabel("Names")
    EcoCard {
        Column {
            EcoBody("What should $assistantName call you?", dim = true)
            Spacer(Modifier.height(8.dp))
            EcoTextField(
                value = ownerName,
                onValueChange = {
                    ownerName = it
                    PersonaOwner.set(context, it)
                },
                placeholder = "Your name",
            )
            Spacer(Modifier.height(12.dp))
            EcoBody(
                "Assistant's name — currently $assistantName. " +
                    "Leave blank to keep it.",
                dim = true,
            )
            Spacer(Modifier.height(8.dp))
            EcoTextField(
                value = assistantInput,
                onValueChange = { assistantInput = it },
                placeholder = "e.g. Zoya",
            )
            Spacer(Modifier.height(10.dp))
            EcoPrimaryButton(
                text = "Save assistant name",
                enabled = assistantInput.isNotBlank(),
            ) {
                nameStatus = MacroCommands.renameAssistant(context, assistantInput)
                assistantInput = ""
            }
            nameStatus?.let { line ->
                Spacer(Modifier.height(8.dp))
                EcoBody(line)
            }
        }
    }

    // ── Voice & persona ───────────────────────────────────────────────
    var profile by remember { mutableStateOf(VoicePreferences.profile(context)) }
    var style by remember { mutableStateOf(VoicePreferences.personaStyle(context)) }

    EcoSectionLabel("Voice & personality")
    EcoCard {
        Column {
            EcoBody("Voice", dim = true)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VoiceProfile.entries.forEach { option ->
                    EcoChip(
                        label = option.displayLabel,
                        selected = profile == option,
                        onClick = {
                            profile = option
                            VoicePreferences.setProfile(context, option)
                        },
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            EcoBody("Conversation mode", dim = true)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    PersonaStyle.STANDARD to "Standard",
                    PersonaStyle.PROFESSIONAL to "Professional",
                    PersonaStyle.GF to "Ruby (GF)",
                ).forEach { (option, label) ->
                    EcoChip(
                        label = label,
                        selected = style == option,
                        onClick = {
                            style = option
                            VoicePreferences.setPersonaStyle(context, option)
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            EcoBody(
                "Professional is the sharp, warm default with the female " +
                    "voice. You can change voice, language and mode any time " +
                    "in Settings → Voice.",
                dim = true,
            )
        }
    }

    // ── Permissions, one by one, with reasons ─────────────────────────
    val statuses = rememberPermissionStatuses(
        refreshTrigger.value,
        onlyIds = remember { PermissionRegistry.tier1.map { it.id }.toSet() },
    )
    EcoSectionLabel("Permissions — why each one")
    EcoCard {
        Column {
            EcoBody(
                "Only what $assistantName needs to work. Each one is your " +
                    "choice, and skipping is fine — features that need a " +
                    "missing permission will say so honestly instead of " +
                    "pretending.",
                dim = true,
            )
            PermissionRegistry.tier1.forEach { perm ->
                Spacer(Modifier.height(12.dp))
                PermissionCalibrationRow(
                    permission = perm,
                    granted = statuses.isGranted(perm.id),
                    onAllow = {
                        if (perm.kind == PermissionKind.RUNTIME) {
                            onRequestRuntime(perm)
                        } else {
                            onOpenSystem(perm)
                        }
                    },
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    EcoBody(
        "That is the whole setup. Everything here can be changed later — " +
            "Settings → Check Permissions, Settings → Voice, " +
            "Settings → Assistant name.",
        dim = true,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

@Composable
private fun PermissionCalibrationRow(
    permission: AuraPermission,
    granted: Boolean,
    onAllow: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            EcoTitle(permission.title)
            EcoBody(permission.why, dim = true)
        }
        Spacer(Modifier.padding(horizontal = 6.dp))
        if (granted) {
            EcoStatusPill(label = "ON", ready = true)
        } else {
            EcoButton(text = "Allow", onClick = onAllow)
        }
    }
}

private fun categoryLabel(category: AppCategory): String = when (category) {
    AppCategory.SOCIAL -> "Social"
    AppCategory.VIDEO -> "Video"
    AppCategory.MESSAGING -> "Messaging"
    AppCategory.BROWSER -> "Browser"
    AppCategory.AI -> "AI"
    AppCategory.MUSIC -> "Music"
    AppCategory.PHOTOS -> "Photos"
    AppCategory.SHOPPING -> "Shopping"
    AppCategory.FINANCE -> "Finance"
    AppCategory.MAPS -> "Maps"
    AppCategory.PRODUCTIVITY -> "Productivity"
    AppCategory.SYSTEM -> "System"
    AppCategory.OTHER -> "Other"
}
