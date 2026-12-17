package com.aura.aura_ui.presentation.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.runtime.rememberCoroutineScope
import com.aura.aura_ui.agent.conversation.PersonaOwner
import com.aura.aura_ui.remote.AuraSignIn
import com.aura.aura_ui.remote.AuthState
import com.aura.aura_ui.remote.SignInOutcome
import kotlinx.coroutines.launch
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BlurOn
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Hearing
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Vibration
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.accessibility.AccessibilityCapturePolicy
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.data.preferences.DiagnosticsStore
import com.aura.aura_ui.data.preferences.ScreenVisionStore
import com.aura.aura_ui.data.preferences.ThemeManager
import com.aura.aura_ui.presentation.components.AuraLogoBubble
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraWordmark
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.dockIceGlass
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.PermissionToggleRow
import com.aura.aura_ui.presentation.components.permissionIcon
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.PermissionRequestStore
import com.aura.aura_ui.presentation.permissions.openAppPermissionSettings
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.presentation.permissions.readyCount
import com.aura.aura_ui.presentation.permissions.rememberPermissionStatuses
import com.aura.aura_ui.services.WakeWordListeningService
import com.aura.aura_ui.ui.theme.Mono
import com.aura.aura_ui.ui.theme.MonoScheme

// ============================================================================
// SETTINGS — app plumbing only (spec rule: agent-behavior lives in the Agent
// tab). Built on the shared AuraScreenScaffold + grouped frosted-glass cards
// so it is visibly the same system as every other screen. Top-to-bottom:
//   Profile → Access (uniform permission toggles) → Safety → Integrations →
//   Preferences → Privacy & Data → Community → About.
// Every permission and preference uses the single AuraSwitch.
// ============================================================================

@Composable
fun MonoSettingsScreen(
    onOpenPermissions: () -> Unit,
    onOpenTavilyKey: () -> Unit,
    onRequestScreenCapture: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenRestrictedApps: () -> Unit = {},
    onOpenEdgeLight: () -> Unit = {},
    onOpenRemoteSms: () -> Unit = {},
    onOpenVoiceGuardian: () -> Unit = {},
    onOpenCallControl: () -> Unit = {},
    onOpenNotes: () -> Unit = {},
    onOpenIntelligence: () -> Unit = {},
    onOpenAssistantName: () -> Unit = {},
    onOpenRoutinesTools: () -> Unit = {},
    onOpenGuidedSetup: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
    onOpenApiKeys: () -> Unit = {},
    onOpenOrbReactions: () -> Unit = {},
    onOpenIrisOs: () -> Unit = {},
    onOpenCharacter: () -> Unit = {},
    /**
     * Debug builds only. Null in release, which is what keeps the eval cockpit out of a shipped
     * app: the row cannot render if the callback does not exist, so there is no way to reach the
     * screen even if the route were somehow registered.
     */
    onOpenEvalSuite: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context) { DiagnosticsStore.hydrate(context) }
    val diagnosticsEnabled by DiagnosticsStore.enabled.collectAsStateWithLifecycle()
    remember(context) { ScreenVisionStore.hydrate(context) }
    val screenVisionEnabled by ScreenVisionStore.enabled.collectAsStateWithLifecycle()
    val wakeWordEnabled by ThemeManager.enableWakeWord.collectAsStateWithLifecycle()
    val haptics by ThemeManager.enableHapticFeedback.collectAsStateWithLifecycle()
    val edgeGlow by ThemeManager.enableEdgeGlow.collectAsStateWithLifecycle()
    val notifications by ThemeManager.enableNotifications.collectAsStateWithLifecycle()
    val screenCaptureAvailable by AuraAccessibilityService.screenCaptureAvailable.collectAsStateWithLifecycle()

    // Re-evaluate permission statuses whenever the screen resumes (e.g. after the
    // user returns from a system settings page having granted something).
    var refresh by remember { mutableIntStateOf(0) }
    // Bumped when a sign-in completes, so the profile row re-reads without waiting for a resume.
    var signInTick by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refresh++ }

    // Whole-registry permission status refreshed on IO after ON_RESUME,
    // instead of one main-thread IPC per row in composition on the
    // return-from-system-settings frame (see PermissionStatusState).
    val permissionStatuses = rememberPermissionStatuses(
        refresh,
        onlyIds = remember { PermissionRegistry.tier1.map { it.id }.toSet() },
    )

    // v24 Settings search: floating One UI-style bar above the dock,
    // Settings tab only. Results open the real destination, or scroll
    // this list to the section and highlight it.
    var searchQuery by remember { mutableStateOf("") }
    var recentSearchIds by remember {
        mutableStateOf(
            context.getSharedPreferences("settings_search", Context.MODE_PRIVATE)
                .getString("recent_ids", "")!!.split(",").filter { it.isNotBlank() },
        )
    }
    var highlightTarget by remember { mutableStateOf<SettingsSearchTarget?>(null) }
    val settingsScroll = rememberScrollState()
    val sectionOffsets = remember { mutableMapOf<SettingsSearchTarget, Int>() }
    val density = LocalDensity.current
    LaunchedEffect(highlightTarget) {
        val target = highlightTarget ?: return@LaunchedEffect
        val offset = sectionOffsets[target] ?: return@LaunchedEffect
        settingsScroll.animateScrollTo((offset - with(density) { 72.dp.roundToPx() }).coerceAtLeast(0))
    }
    fun openSearchTarget(target: SettingsSearchTarget, entryId: String? = null) {
        if (entryId != null) {
            recentSearchIds = (listOf(entryId) + recentSearchIds).distinct().take(5)
            context.getSharedPreferences("settings_search", Context.MODE_PRIVATE)
                .edit().putString("recent_ids", recentSearchIds.joinToString(",")).apply()
        }
        searchQuery = ""
        when (target) {
            SettingsSearchTarget.PERMISSIONS -> onOpenPermissions()
            SettingsSearchTarget.VOICE -> onOpenVoice()
            SettingsSearchTarget.CHARACTER_WALLPAPER -> onOpenCharacter()
            SettingsSearchTarget.EDGE_LIGHT -> onOpenEdgeLight()
            SettingsSearchTarget.VOICE_GUARDIAN -> onOpenVoiceGuardian()
            SettingsSearchTarget.CALL_CONTROL -> onOpenCallControl()
            SettingsSearchTarget.REMOTE_SMS -> onOpenRemoteSms()
            SettingsSearchTarget.WEB_SEARCH -> onOpenTavilyKey()
            SettingsSearchTarget.API_KEYS -> onOpenApiKeys()
            SettingsSearchTarget.ORB_REACTIONS -> onOpenOrbReactions()
            SettingsSearchTarget.IRIS_OS -> onOpenIrisOs()
            SettingsSearchTarget.NOTES -> onOpenNotes()
            SettingsSearchTarget.INTELLIGENCE -> onOpenIntelligence()
            SettingsSearchTarget.ASSISTANT_NAME -> onOpenAssistantName()
            SettingsSearchTarget.ROUTINES -> onOpenRoutinesTools()
            SettingsSearchTarget.GUIDED_SETUP -> onOpenGuidedSetup()
            SettingsSearchTarget.RESTRICTED_APPS -> onOpenRestrictedApps()
            SettingsSearchTarget.PRIVACY -> onOpenPrivacy()
            else -> highlightTarget = target
        }
    }
    fun sectionModifier(target: SettingsSearchTarget): Modifier =
        Modifier.onGloballyPositioned { coords ->
            sectionOffsets[target] =
                coords.positionInWindow().y.toInt() + settingsScroll.value
        }.then(
            if (highlightTarget == target) {
                Modifier.border(1.5.dp, androidx.compose.ui.graphics.Color(0xFF2FD68F), Mono.ShapeCard)
            } else {
                Modifier
            },
        )

    Box(modifier = modifier.fillMaxSize()) {
    AuraScreenScaffold(
        title = "Settings",
        subtitle = "How the app behaves.",
        // Search bar + suggestion chips float above the dock; reserve
        // BOTH heights (v25: v24 reserved only the bar, so the chips
        // row covered the last cards — user's v24 video). Overlay top
        // sits at navInset + 82 (dock offset) + 54 (bar) + 8 (gap) +
        // ~36 (chips); dock clearance already covers navInset + 94, so
        // 122 extra leaves a calm gap above the chips (v41: bar sits
        // 88 above nav, chips 10 above the bar — last card must clear
        // the whole floating stack, Gyan's overlap screenshot).
        extraBottomClearance = 122.dp,
        externalScrollState = settingsScroll,
    ) {
        // ── Profile — the real account, not a placeholder ────────────────────
        // `refresh` is already bumped on every ON_RESUME by the lifecycle observer above, so
        // returning from the account picker re-reads Firebase Auth without extra plumbing.
        val signedInEmail = remember(refresh, signInTick) { AuthState.email() }
        val displayName = remember(refresh, signInTick) {
            PersonaOwner.get(context) ?: signedInEmail?.substringBefore('@')
        }
        ProfileHeaderCard(
            scheme = scheme,
            name = displayName ?: "Guest",
            subtitle = signedInEmail ?: "Not signed in — tap to sign in with Google",
            signedIn = signedInEmail != null,
        ) {
            if (signedInEmail != null) {
                // Signing out is not offered here. The account is what makes the install
                // usable at all, so a sign-out button in Settings is a one-tap way to lock
                // yourself out of your own phone assistant.
                Toast.makeText(context, "Signed in as $signedInEmail", Toast.LENGTH_SHORT).show()
            } else {
                scope.launch {
                    when (val out = AuraSignIn(context).signIn(context)) {
                        is SignInOutcome.Success -> signInTick++
                        SignInOutcome.Cancelled -> Unit
                        SignInOutcome.NoGoogleAccount -> Toast.makeText(
                            context,
                            "No Google account on this phone. Add one in Android Settings.",
                            Toast.LENGTH_LONG,
                        ).show()
                        is SignInOutcome.Misconfigured ->
                            Toast.makeText(context, out.message, Toast.LENGTH_LONG).show()
                        is SignInOutcome.Failed ->
                            Toast.makeText(context, out.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        // ── API Keys (v29) — one easy place for every model/service key.
        // Prominent, right under the profile: Gyan could not find where
        // keys go. Search ("api key", "model", provider names) and the
        // voice command "API key kahan daalu" land here too.
        MonoSectionLabel("API Keys", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Key,
                title = "API Keys — model keys yahan daalo",
                subtitle = "Gemini, Groq, OpenRouter, ElevenLabs, Tavily — sab keys ek jagah, tap karke daalo.",
                onClick = onOpenApiKeys,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.GridView,
                title = "Iris OS — Now Bar, Spotlight, Glass Studio",
                subtitle = "Emotion Pad, Focus Timer, dock glass apne hisaab se, asal system values.",
                onClick = onOpenIrisOs,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Favorite,
                title = "Orb Reactions — apni photo/video lagao",
                subtitle = "Har reaction mein apni photo (background hata kar) ya video, Orb ke andar.",
                onClick = onOpenOrbReactions,
            )
        }

        // ── Access — uniform permission toggles ──────────────────────────────
        // Ready count from the same statuses the toggles below render, over
        // tier1.size — never a hardcoded denominator, so adding a core
        // permission updates the label on its own. MonoSectionLabel
        // uppercases: "ACCESS — x/5 READY".
        val accessReady = readyCount(PermissionRegistry.tier1, permissionStatuses.granted)
        MonoSectionLabel(
            "Access — $accessReady/${PermissionRegistry.tier1.size} Ready",
            scheme,
            modifier = sectionModifier(SettingsSearchTarget.IN_PAGE_ACCESS),
        )
        MonoCardGroup(scheme) {
            PermissionRegistry.tier1.forEachIndexed { index, permission ->
                if (index > 0) MonoDivider()
                PermissionToggleRow(
                    permission = permission,
                    granted = permissionStatuses.isGranted(permission.id),
                    permanentlyDenied = permissionStatuses.isPermanentlyDenied(permission.id),
                    partiallyGranted = permissionStatuses.isPartiallyGranted(permission.id),
                    icon = permissionIcon(permission.id),
                    onRequestRuntime = {
                        // Permanently denied: the dialog will never show
                        // again, so route to App Info where it can still be
                        // allowed instead of a tap that silently does nothing.
                        if (permissionStatuses.isPermanentlyDenied(permission.id)) {
                            openAppPermissionSettings(context)
                        } else {
                            PermissionRequestStore.markRequested(context, permission.id)
                            runtimeLauncher.launch(it.toTypedArray())
                        }
                    },
                    onOpenSystem = {
                        openPermissionSystemPage(context, permission, onScreenCapture = onRequestScreenCapture)
                    },
                    // Settings-only: OEM extra steps (vivo's 3) collapsed
                    // behind a header, tappable per step. Check Permissions
                    // keeps the plain always-open note.
                    expandableOemNote = true,
                )
            }
            // HIDDEN 2026-08-12 — kept, not deleted, so the screen-mirroring feature can
            // restore it by flipping AccessibilityCapturePolicy.MIRROR_ENABLED.
            //
            // The agent no longer needs MediaProjection to see the screen: perception moved to
            // AccessibilityService.takeScreenshot(), covered by the Accessibility permission
            // already granted above. Showing this switch would ask for a capability nothing
            // consumes — and because the mirror is gated off, it could never turn ON, leaving
            // a switch that visibly refuses to move.
            if (AccessibilityCapturePolicy.MIRROR_ENABLED) {
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Screenshot,
                    title = "Screen capture",
                    subtitle = if (screenCaptureAvailable) "Enabled for this session" else "Let the agent see the screen",
                    trailing = {
                        AuraSwitch(
                            showStateLabel = true,
                            checked = screenCaptureAvailable,
                            onCheckedChange = { enabled ->
                                if (enabled && !screenCaptureAvailable) onRequestScreenCapture()
                            },
                        )
                    },
                )
            }
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Security,
                title = "Check Permissions",
                subtitle = "See what is ON or OFF, and change it.",
                onClick = onOpenPermissions,
            )
        }

        // ── Safety ───────────────────────────────────────────────────────────
        MonoSectionLabel("Safety", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Block,
                title = "Restricted Apps",
                subtitle = "Apps Iris declines to act in — banking, payments, auth.",
                onClick = onOpenRestrictedApps,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Fingerprint,
                title = "Voice Guardian",
                subtitle = "Big actions only on your enrolled voice.",
                onClick = onOpenVoiceGuardian,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.PhoneInTalk,
                title = "Call Control",
                subtitle = "Answer/end calls by voice, caller announcement.",
                onClick = onOpenCallControl,
            )
        }

        // ── Integrations ─────────────────────────────────────────────────────
        MonoSectionLabel("Integrations", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Search,
                title = "Web search (Tavily)",
                subtitle = "API key for live web lookups.",
                onClick = onOpenTavilyKey,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Forum,
                title = "Remote SMS",
                subtitle = "Owner commands, SMS forwarding and auto-reply.",
                onClick = onOpenRemoteSms,
            )
        }

        // ── Preferences ──────────────────────────────────────────────────────
        MonoSectionLabel("Preferences", scheme, modifier = sectionModifier(SettingsSearchTarget.IN_PAGE_PREFERENCES))
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.EditNote,
                title = "Quick Notes",
                subtitle = "Type or dictate notes, stored only on this device.",
                onClick = onOpenNotes,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Insights,
                title = "Intelligence",
                subtitle = "Proactive suggestions, routines & quiet hours.",
                onClick = onOpenIntelligence,
            )
            MonoDivider()
            // v18: rename, one-line routines/tool proposals, guided setup.
            MonoRow(
                icon = Icons.Outlined.Person,
                title = "Assistant name",
                subtitle = "Rename your assistant. \"Wake up Iris\" always works.",
                onClick = onOpenAssistantName,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Routines & Tools",
                subtitle = "One-line routines and tool proposals you approve.",
                onClick = onOpenRoutinesTools,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Verified,
                title = "Guided setup",
                subtitle = "Apps, names, voice and permissions — explained.",
                onClick = onOpenGuidedSetup,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Hearing,
                title = "\"Wake up Iris\" wake word",
                subtitle = "Start listening when you say the wake phrase.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = wakeWordEnabled,
                        onCheckedChange = { enabled ->
                            ThemeManager.updateWakeWord(enabled)
                            if (enabled) {
                                WakeWordListeningService.start(context)
                            } else {
                                WakeWordListeningService.stop(context)
                            }
                        },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Favorite,
                title = "Romantic Ni-Ni Sound",
                subtitle = "A soft \"ni ni~\" sound at the end of romantic reactions.",
                trailing = {
                    val niNiEnabled by com.aura.aura_ui.voice.RomanticNiNiSound.enabled
                        .collectAsStateWithLifecycle()
                    AuraSwitch(
                        showStateLabel = true,
                        checked = niNiEnabled,
                        onCheckedChange = { enabled ->
                            com.aura.aura_ui.voice.RomanticNiNiSound
                                .setEnabled(context, enabled)
                        },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Notifications,
                title = "Notifications",
                subtitle = "Alerts for finished tasks and approvals.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = notifications,
                        onCheckedChange = ThemeManager::updateNotifications,
                    )
                },
            )
            if (android.os.Build.VERSION.SDK_INT >= 36) {
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.NotificationsActive,
                    title = "Live Updates",
                    subtitle = "Manage status bar chip settings.",
                    onClick = {
                        val intent = android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        // Some OEM builds lack this page; a tap must not crash Settings.
                        runCatching { context.startActivity(intent) }
                            .onFailure {
                                Toast.makeText(
                                    context,
                                    "Live Updates settings could not be opened on this phone",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                    }
                )
            }
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Vibration,
                title = "Haptic feedback",
                subtitle = "Light vibration on dock, mic and tap actions.",
                trailing = {
                    val haptic = rememberHapticFeedback()
                    AuraSwitch(
                        showStateLabel = true,
                        checked = haptics,
                        onCheckedChange = { enabled ->
                            ThemeManager.updateHapticFeedback(enabled)
                            // One sample tap so ON is felt, not just seen.
                            if (enabled) haptic(AuraHapticType.LIGHT)
                        },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.BlurOn,
                title = "Edge Light",
                subtitle = "Animated glow effects around the screen edges.",
                onClick = onOpenEdgeLight,
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.AutoAwesome,
                title = "Automation edge glow",
                subtitle = "White glow around the screen while Iris is open or working.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = edgeGlow,
                        onCheckedChange = ThemeManager::updateEdgeGlow,
                    )
                },
            )
        }

        // ── Privacy & Data ───────────────────────────────────────────────────
        MonoSectionLabel("Privacy & Data", scheme, modifier = sectionModifier(SettingsSearchTarget.IN_PAGE_PRIVACY))
        MonoCardGroup(scheme) {
            // Placed first in this group, above the policy links: a control the
            // user can act on outranks documents they can only read.
            MonoRow(
                icon = Icons.Outlined.Insights,
                title = "Share diagnostics",
                subtitle = "Your Google email, phone model, app version, usage counts, crash reports. " +
                    "Never your tasks, screen or messages.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = diagnosticsEnabled,
                        onCheckedChange = { DiagnosticsStore.setEnabled(context, it) },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.BlurOn,
                title = "Screen Vision",
                subtitle = "Lets Iris take an on-demand screenshot to understand photos, games and " +
                    "screens without readable text. Never continuous, never on banking, payment " +
                    "or password screens, and screenshots are not saved.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = screenVisionEnabled,
                        onCheckedChange = {
                            ScreenVisionStore.setEnabled(context, it)
                            // v33: vision off ends any share session/frame.
                            if (!it) {
                                com.aura.aura_ui.overlay.ScreenShareSession.stop(context)
                            }
                        },
                    )
                },
            )
            MonoDivider()
            MonoRow(icon = Icons.Outlined.Shield, title = "Privacy Policy", onClick = onOpenPrivacy)
            MonoDivider()
            MonoRow(icon = Icons.Outlined.Description, title = "Terms of Service", onClick = onOpenTerms)
            MonoDivider()
            MonoRow(icon = Icons.Outlined.Code, title = "Open-source licenses", onClick = onOpenLicenses)
        }

        // ── Backup & Restore — encrypted keys/settings export-import ────────
        // Survives uninstall/reinstall: export once, import once on the new
        // install, and no API key ever has to be typed again.
        // Column, NOT Box (v25 fix): SettingsBackupSection emits its
        // section label AND its card group; inside a Box the two stacked
        // on top of each other ("BACKUP & Export backup" merged text in
        // the v24 video). A Column lays them out one below the other.
        Column(modifier = sectionModifier(SettingsSearchTarget.IN_PAGE_BACKUP)) {
            SettingsBackupSection(scheme)
        }

        // ── Developer (debug builds only) ────────────────────────────────────
        // The eval cockpit drives the agent through the whole task suite and spends real provider
        // quota doing it, so it lives behind BuildConfig.DEBUG and is passed in as a nullable
        // callback rather than gated inside this file.
        onOpenEvalSuite?.let { openEval ->
            MonoSectionLabel("Developer", scheme)
            MonoCardGroup(scheme) {
                MonoRow(icon = Icons.Outlined.Science, title = "Eval suite", onClick = openEval)
            }
        }

        // ── Community ────────────────────────────────────────────────────────
        MonoSectionLabel("Community", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Forum,
                title = "Join the Iris Discord",
                subtitle = "Chat with us, leave a review, report bugs.",
                onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(DISCORD_INVITE))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                },
                trailing = {
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = scheme.textSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                },
            )
        }

        // ── About ────────────────────────────────────────────────────────────
        MonoSectionLabel("About", scheme, modifier = sectionModifier(SettingsSearchTarget.IN_PAGE_ABOUT))
        MonoCardGroup(scheme) {
            val (versionName, versionCode) = remember { appVersion(context) }
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                AuraLogoBubble(size = 40.dp)
                Column {
                    AuraWordmark(color = scheme.textPrimary, fontSize = 20.sp)
                    Text(
                        text = "Your phone, hands-free.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "Version",
                trailing = {
                    Text(
                        text = versionName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.textSecondary,
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Build,
                title = "Build",
                trailing = {
                    Text(
                        text = versionCode,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.textSecondary,
                    )
                },
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
    }

    // Floating search bar + results, above the dock (marked area in the
    // user's screenshot). Only this screen composes it, so it never
    // appears on Home/Agent/MCP.
    // v29 keyboard fix: the 82dp dock offset only applies with the
    // keyboard closed. With it open the dock is behind the keyboard, so
    // keeping 82dp left the search pill floating over card text with a
    // black void below (user screenshot). Track the real IME height and
    // sit a small gap above the keyboard instead.
    val imeBottomDp = with(LocalDensity.current) {
        WindowInsets.ime.getBottom(this).toDp()
    }
    Column(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp)
            // v41: dock top edge is nav + 10 + 60 = 70; 88 leaves an
            // 18dp breathing gap so the ice search pill never touches
            // or crowds the ice dock. Keyboard open: sit 12dp above
            // the keyboard (dock is behind it), no floating void.
            .padding(bottom = if (imeBottomDp > 0.dp) 12.dp else 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val results = remember(searchQuery) { SettingsSearchIndex.search(searchQuery) }
        // v41: search chrome wears the dock's Look 10 Clear Ice Rim
        // material (dockIceGlass) with dark dock ink, so bar, chips,
        // results and dock read as one family and nothing behind them
        // is readable. Results/chips rise+fade instead of popping.
        AnimatedVisibility(
            visible = searchQuery.isNotBlank(),
            enter = fadeIn(tween(180)) + expandVertically(tween(240)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (imeBottomDp > 0.dp) 240.dp else 320.dp)
                    .verticalScroll(rememberScrollState())
                    .dockIceGlass(RoundedCornerShape(24.dp))
                    .padding(vertical = 6.dp),
            ) {
                if (results.isEmpty()) {
                    Text(
                        "No setting found for \"$searchQuery\" — try \"voice\", \"wallpaper\" or \"permission\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = LiquidGlass.HomeDockIcon,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
                results.forEach { entry ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openSearchTarget(entry.target, entry.id) }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Search,
                            contentDescription = null,
                            tint = LiquidGlass.HomeDockIcon,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                entry.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = LiquidGlass.HomeDockSelectedBg,
                                maxLines = 1,
                            )
                            Text(
                                entry.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = LiquidGlass.HomeDockIcon,
                                maxLines = 1,
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = LiquidGlass.HomeDockIcon,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(
            visible = searchQuery.isEmpty(),
            enter = fadeIn(tween(180)) + expandVertically(tween(240)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(180)),
        ) {
            val suggestionIds = (recentSearchIds +
                listOf("voice", "wallpaper", "permissions", "backup"))
                .distinct().take(4)
            // Chips scroll sideways (v25): the default set is wider
            // than any phone and used to clip/merge at the right edge.
            Row(
                modifier = Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                suggestionIds.forEach { id ->
                    val entry = SettingsSearchIndex.entries.firstOrNull { it.id == id }
                    if (entry != null) {
                        Box(
                            modifier = Modifier
                                .dockIceGlass(RoundedCornerShape(999.dp))
                                .clickable { openSearchTarget(entry.target, entry.id) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                // v41 short chip labels: full titles
                                // ("Character & Live Wallpaper", "Check
                                // Permissions") clipped mid-word at the
                                // screen edge in Gyan's screenshot.
                                shortChipLabel(entry.id, entry.title),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = LiquidGlass.HomeDockSelectedBg,
                                maxLines = 1,
                            )
                        }
                    }
                }
                // End breathing room so the last chip can scroll fully
                // clear of the edge instead of ending mid-word.
                Spacer(Modifier.size(4.dp))
            }
        }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .dockIceGlass(RoundedCornerShape(999.dp))
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = LiquidGlass.HomeDockIcon,
                modifier = Modifier.size(20.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        "Search settings",
                        style = MaterialTheme.typography.bodyMedium,
                        color = LiquidGlass.HomeDockIcon.copy(alpha = 0.75f),
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = LiquidGlass.HomeDockSelectedBg,
                    ),
                    cursorBrush = SolidColor(LiquidGlass.HomeDockSelectedBg),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (searchQuery.isNotEmpty()) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = "Clear search",
                    tint = LiquidGlass.HomeDockIcon,
                    modifier = Modifier
                        .size(20.dp)
                        .clickable { searchQuery = "" },
                )
            }
        }
    }
    }
}

/** Short suggestion-chip labels (v41): full entry titles clipped at the
 *  screen edge; chips show the short form, search still matches full. */
private fun shortChipLabel(id: String, title: String): String = when (id) {
    "voice" -> "Voice"
    "wallpaper" -> "Wallpaper"
    "permissions" -> "Permissions"
    "backup" -> "Backup"
    "api_keys" -> "API Keys"
    "iris_os" -> "Iris OS"
    "orb_reactions" -> "Reactions"
    "edge_light" -> "Edge Light"
    "web_search" -> "Web Search"
    else -> title.substringBefore(" —").take(18)
}

/**
 * Account card at the top of Settings: strong frosted glass, hairline-ringed
 * avatar well, name + account line, quiet chevron. Tap signs in (guest) or
 * confirms the signed-in account — see the call site.
 */
@Composable
private fun ProfileHeaderCard(
    scheme: MonoScheme,
    name: String,
    subtitle: String,
    signedIn: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = Mono.ShapeCard,
        color = androidx.compose.ui.graphics.Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .liquidGlass(Mono.ShapeCard, strong = true),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(scheme.chip)
                    .border(1.dp, LiquidGlass.StrokeSoft, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (signedIn) Icons.Outlined.Verified else Icons.Outlined.Person,
                    contentDescription = null,
                    tint = scheme.chipContent,
                    modifier = Modifier.size(24.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = scheme.textPrimary,
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = LiquidGlass.InkFaint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** The AURA community server: chat, reviews and bug reports. */
private const val DISCORD_INVITE = "https://discord.com/invite/H66ws9zMPF"

private fun appVersion(context: Context): Pair<String, String> = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    val code = if (android.os.Build.VERSION.SDK_INT >= 28) {
        info.longVersionCode.toString()
    } else {
        @Suppress("DEPRECATION") info.versionCode.toString()
    }
    (info.versionName ?: "—") to code
} catch (e: Exception) {
    "—" to "—"
}
