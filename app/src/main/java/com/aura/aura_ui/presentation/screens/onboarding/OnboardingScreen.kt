package com.aura.aura_ui.presentation.screens.onboarding

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aura.aura_ui.R
import com.aura.aura_ui.agent.conversation.PersonaOwner
import com.aura.aura_ui.data.preferences.VoiceLanguage
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.data.preferences.VoiceProfile
import com.aura.aura_ui.remote.AuraSignIn
import com.aura.aura_ui.remote.AuthState
import com.aura.aura_ui.remote.SignInOutcome
import com.aura.aura_ui.agent.conversation.CompanionConfig
import com.aura.aura_ui.agent.conversation.LiveModelResolver
import com.aura.aura_ui.agent.llm.LlmEndpointCatalog
import com.aura.aura_ui.agent.llm.ModelCatalog
import com.aura.aura_ui.agent.llm.RestrictedAppClassifier
import com.aura.aura_ui.mcp.AppRestrictedApps
import com.aura.aura_ui.mcp.bridge.ProviderKeyStore
import com.aura.aura_ui.presentation.components.AiDisclaimer
import com.aura.aura_ui.presentation.components.AuraLogoBubble
import com.aura.aura_ui.presentation.components.AuraWordmark
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.ambientGlow
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.permissionIcon
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import com.aura.aura_ui.presentation.permissions.AuraPermission
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.PermissionRequestStore
import com.aura.aura_ui.presentation.permissions.PermissionStatus
import com.aura.aura_ui.presentation.permissions.isPermanentlyDenied
import com.aura.aura_ui.presentation.permissions.openAppPermissionSettings
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.presentation.permissions.permissionStatus
import com.aura.aura_ui.presentation.permissions.permissionStatusLine
import com.aura.aura_ui.ui.theme.Mono
import com.aura.aura_ui.utils.AppInventoryScanner
import com.aura.aura_ui.utils.isLaunchable
import com.aura.aura_ui.presentation.utils.HapticUtils
import com.aura.mcp.bridge.RestrictedAppEntry
import com.aura.mcp.bridge.RestrictedTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ============================================================================
// ONBOARDING — 10-step wizard with Natural Water Droplet Ripples & Crimson Canvas:
// 0: Cinematic Landing (Intro Text -> Natural Water Droplet Ripples + Meet AURA)
// 1: How AURA Works (Crimson Bloom Canvas with Capabilities & Disclosure)
// 2: Personalize & Google OAuth
// 3: Restricted Settings (Android 13+)
// 4: Accessibility Service (anim_accessibility.html)
// 5: Voice & Assistant Overlay (anim_microphone.html)
// 6: AURA Virtual Keyboard (anim_keyboard.html)
// 7: Notifications & Live Alerts (anim_notifications.html)
// 8: Gemini API Key Verification
// 9: Restricted Apps Scanner
// 10: Guided setup / calibration (v18) — real app count, names, voice, permissions explained
// ============================================================================

private const val STEP_COUNT = 11

@Composable
fun OnboardingScreen(
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context0 = LocalContext.current
    // The step survives process death. OEM battery managers routinely kill
    // the process while the user is away in system settings granting a
    // permission; a bare `remember` then restarted the wizard at the landing
    // step (or, with the return transition racing a cold start, looked like
    // a crash) and the user never reached the next permission. Persisted in
    // prefs so a launcher relaunch also resumes mid-flow; cleared onDone.
    var step by rememberSaveable {
        mutableIntStateOf(
            runCatching {
                context0.getSharedPreferences("aura_onboarding", android.content.Context.MODE_PRIVATE)
                    .getInt("step", 0)
            }.getOrDefault(0).coerceIn(0, STEP_COUNT - 1),
        )
    }
    LaunchedEffect(step) {
        runCatching {
            context0.getSharedPreferences("aura_onboarding", android.content.Context.MODE_PRIVATE)
                .edit().putInt("step", step).apply()
        }
    }
    var keyVerified by remember { mutableStateOf(false) }
    var policyAccepted by remember { mutableStateOf(false) }
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    // The funnel: which step people reach, to see where onboarding loses them (no inputs sent).
    LaunchedEffect(step) { com.aura.aura_ui.telemetry.AuraAnalytics.onboardingStep(context, step) }
    // Seeded from — and written straight back to — the SAME store Settings' "What should AURA
    // call you?" field uses. It used to be a bare `remember { mutableStateOf("") }`: onboarding
    // asked for your name, dropped it the moment the step scrolled past, and Settings then asked
    // for it again. Persisting per keystroke (exactly as CompanionScreen does) also means the
    // name survives backing out of onboarding or the process dying mid-flow.
    var userName by remember { mutableStateOf(PersonaOwner.get(context).orEmpty()) }
    // Firebase Auth persists its session, so this is already true on every launch after the
    // first — the sign-in step then renders as "signed in as …" rather than asking again.
    var signedInEmail by remember { mutableStateOf(AuthState.email()) }
    // AuthState is backed by Firebase, not a Compose observable. Keep a local UI state as well
    // so the Next button is invalidated immediately when Credential Manager returns.
    var isSignedIn by remember { mutableStateOf(AuthState.isSignedIn()) }
    var signingIn by remember { mutableStateOf(false) }
    var signInError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Auto-refresh permissions on return from system settings. Held as a State
    // and read only inside the permission steps: bumping it must not recompose
    // the whole wizard (pager, AnimatedContent, WebView card) on every resume.
    val refreshPermissions = remember { mutableIntStateOf(0) }
    // Runtime permissions Android will no longer show a dialog for, by id.
    // Their row then routes to the app's system page instead of re-requesting
    // a dialog that silently never appears.
    // Seeded from the persisted "asked before" store, not empty: after
    // process death mid-onboarding (common while away in system settings) a
    // permanently denied microphone/notifications must route straight to App
    // Info — starting empty made the first tap launch a dialog Android
    // silently never shows, which reads as a frozen row.
    var permanentlyDenied by remember {
        mutableStateOf(
            runCatching {
                com.aura.aura_ui.presentation.permissions.permanentlyDeniedIds(
                    context,
                    onlyIds = setOf("microphone", "notifications"),
                )
            }.getOrDefault(emptySet()),
        )
    }
    val currentStep by rememberUpdatedState(step)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissions.intValue++
                // Auth state only matters on the sign-in step; checking Firebase
                // on every return from a permission settings page is wasted work.
                if (currentStep == 2) {
                    isSignedIn = AuthState.isSignedIn()
                    AuthState.email()?.let { signedInEmail = it }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val runtimeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
      runCatching {
        refreshPermissions.intValue++
        val activity = context.findActivity()
        // Only the permissions this dialog actually asked about can have
        // changed denial state. Scanning the whole registry (plus a
        // SharedPreferences read per entry) on the main thread, in the same
        // frame the dialog dismisses, was wasted work on the return path.
        val asked = PermissionRegistry.all
            .filter { perm -> perm.runtimePermissions.any { it in results } }
        val newlyDenied = asked
            .filter { perm ->
                val granted = perm.runtimePermissions.all { results[it] == true }
                !granted && activity != null && perm.runtimePermissions.any { runtime ->
                    results[runtime] == false && isPermanentlyDenied(
                        granted = false,
                        hasRequestedBefore = PermissionRequestStore.hasRequested(context, perm.id),
                        shouldShowRationale =
                            activity.shouldShowRequestPermissionRationale(runtime),
                    )
                }
            }
            .map { it.id }
            .toSet()
        // Keep earlier denials this dialog did not ask about; drop any the
        // user just granted.
        val justGranted = asked
            .filter { perm -> perm.runtimePermissions.all { results[it] == true } }
            .map { it.id }
            .toSet()
        permanentlyDenied = (permanentlyDenied - justGranted) + newlyDenied
      }.onFailure {
        android.util.Log.e("Onboarding", "Runtime permission result handling failed", it)
        refreshPermissions.intValue++
      }
    }

    // Ask for a runtime permission, or — when Android has stopped showing the
    // dialog — open the app's system page where it can still be allowed.
    fun requestRuntime(perm: AuraPermission) {
        // Launching a permission dialog can throw if the activity is mid-
        // transition (returning from system settings); fall back to the
        // app's system page instead of crashing the wizard.
        val launched = runCatching {
            if (perm.id in permanentlyDenied) {
                openAppPermissionSettings(context)
            } else {
                PermissionRequestStore.markRequested(context, perm.id)
                runtimeLauncher.launch(perm.runtimePermissions.toTypedArray())
            }
        }
        if (launched.isFailure) {
            android.util.Log.e("Onboarding", "Permission request launch failed", launched.exceptionOrNull())
            runCatching { openAppPermissionSettings(context) }
        }
    }

    // Sign-in is always skippable: builds without a real Firebase project (placeholder
    // google-services.json) can never complete Google sign-in, and gating onboarding on it
    // left users permanently stuck on this step. Skipping continues in guest/local mode;
    // the Google button stays for builds with real Firebase config.

    // The caring persona addresses the user by name; keep the saved persona
    // prompt in sync with the name, debounced so typing does not rebuild and
    // re-persist the prompt on every keystroke. Root-scoped, so it still runs
    // if the user moves to the next step within the debounce window.
    LaunchedEffect(userName) {
        delay(400)
        runCatching { VoicePreferences.refreshPersonaPrompt(context) }
    }

    val signInSkippable = !isSignedIn
    val canProceed = (step != 1 || policyAccepted) &&
        (step != 2 || isSignedIn || signInSkippable) &&
        (step != 8 || keyVerified)

    // Standard Ink / TextOnInk button colors matching AURA
    val buttonBg = if (scheme.isDark) Color.White else Mono.Ink
    val buttonFg = if (scheme.isDark) Mono.Ink else Mono.TextOnInk
    // Ambient liquid-glass backdrop (preview blobs) behind every step.

    Column(
        modifier = modifier
            .fillMaxSize()
            .ambientGlow()
            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
            .padding(horizontal = if (step == 0) 0.dp else 20.dp),
    ) {
        val isPermissionStep = step in 4..7

        if (step > 0) {
            Spacer(modifier = Modifier.height(10.dp))

            // Step pager row (with Back button when on auto-advancing permission steps)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (isPermissionStep) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0x1CFFFFFF),
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { step-- },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color(0xFFF5F5F7),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                } else {
                    Spacer(modifier = Modifier.size(32.dp))
                }

                // Step pager pills (Monochrome style)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Static pills, deliberately unanimated: per-pill width/
                    // color animations relayout this Row every frame during
                    // the page transition — exactly when frames are scarcest.
                    repeat(STEP_COUNT) { i ->
                        Surface(
                            shape = CircleShape,
                            color = if (i == step) buttonBg else scheme.outline.copy(alpha = 0.5f),
                            modifier = Modifier
                                .height(4.dp)
                                .width(if (i == step) 18.dp else 5.dp),
                        ) {}
                    }
                }

                Spacer(modifier = Modifier.size(32.dp))
            }

            Spacer(modifier = Modifier.height(8.dp))
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = {
                // Permission steps (4..7) each carry a full-size hardware-layer
                // WebView animation. Sliding keeps BOTH steps' WebViews alive
                // and compositing while they move — the visible freeze when
                // returning from "Display over other apps" and auto-advancing.
                // A short fade shows the next page immediately; its WebView is
                // created only after the fade settles (see
                // OnboardingAnimationCard's deferral).
                if (targetState in 4..7 || initialState in 4..7) {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                } else if (targetState > initialState) {
                    (slideInHorizontally(tween(200)) { it / 4 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(200)) { -it / 4 } + fadeOut(tween(160)))
                } else {
                    (slideInHorizontally(tween(200)) { -it / 4 } + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(tween(200)) { it / 4 } + fadeOut(tween(160)))
                }
            },
            label = "onboardingStep",
            modifier = Modifier.weight(1f),
        ) { s ->
            when (s) {
                0 -> LandingStep(onAdvance = { if (step == 0) step = 1 })
                1 -> HowAuraWorksStep(
                    accepted = policyAccepted,
                    onAcceptedChanged = { policyAccepted = it },
                )
                2 -> UserProfileAndOAuthStep(
                    name = userName,
                    onNameChanged = {
                        userName = it
                        PersonaOwner.set(context, it)
                    },
                    signedInEmail = signedInEmail,
                    signedIn = isSignedIn,
                    signingIn = signingIn,
                    error = signInError,
                    onSignIn = {
                        signingIn = true
                        signInError = null
                        scope.launch {
                            when (val out = AuraSignIn(context).signIn(context)) {
                                is SignInOutcome.Success -> {
                                    signedInEmail = out.email ?: AuthState.email()
                                    isSignedIn = true
                                }
                                // Backing out of the picker is a choice, not a fault — saying
                                // "sign-in failed" for it reads as a bug in AURA.
                                SignInOutcome.Cancelled -> Unit
                                SignInOutcome.NoGoogleAccount -> signInError =
                                    "No Google account on this phone. Add one in Android " +
                                        "Settings, then try again."
                                is SignInOutcome.Misconfigured -> signInError = out.message
                                is SignInOutcome.Failed -> signInError = out.message
                            }
                            signingIn = false
                        }
                    },
                )
                3 -> RestrictedSettingsStep()
                4 -> AccessibilityPermissionStep(
                    refreshTrigger = refreshPermissions,
                    onOpenSystem = { perm -> runCatching { openPermissionSystemPage(context, perm, onScreenCapture = {}) } },
                    onAutoAdvance = { if (step == 4) step = 5 },
                )
                5 -> VoiceAndOverlayPermissionStep(
                    refreshTrigger = refreshPermissions,
                    permanentlyDenied = permanentlyDenied,
                    onRequestRuntime = { requestRuntime(it) },
                    onOpenSystem = { perm -> runCatching { openPermissionSystemPage(context, perm, onScreenCapture = {}) } },
                    onAutoAdvance = { if (step == 5) step = 6 },
                )
                6 -> KeyboardPermissionStep(
                    refreshTrigger = refreshPermissions,
                    onOpenSystem = { perm -> runCatching { openPermissionSystemPage(context, perm, onScreenCapture = {}) } },
                    onAutoAdvance = { if (step == 6) step = 7 },
                )
                7 -> NotificationsPermissionStep(
                    refreshTrigger = refreshPermissions,
                    permanentlyDenied = permanentlyDenied,
                    onRequestRuntime = { requestRuntime(it) },
                    onOpenSystem = { perm -> runCatching { openPermissionSystemPage(context, perm, onScreenCapture = {}) } },
                    onAutoAdvance = { if (step == 7) step = 8 },
                )
                8 -> GeminiKeyStep(onVerifiedChanged = { keyVerified = it })
                9 -> RestrictedAppsStep()
                // v18 calibration: reuses this wizard's own crash-fixed
                // permission launchers (requestRuntime / system pages) and
                // the resume refresh — no second permission flow.
                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    com.aura.aura_ui.personal.GuidedSetupContent(
                        refreshTrigger = refreshPermissions,
                        onRequestRuntime = { requestRuntime(it) },
                        onOpenSystem = { perm ->
                            runCatching {
                                openPermissionSystemPage(context, perm, onScreenCapture = {})
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }

        if (step > 0 && !isPermissionStep) {
            Spacer(modifier = Modifier.height(10.dp))

            // Unified Rounded Pill Navbar (Exact size as inside app settings, clean text only, no arrow marks)
            Surface(
                shape = CircleShape,
                color = if (canProceed) buttonBg else buttonBg.copy(alpha = 0.4f),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(bottom = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFF1C1C20),
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { step-- },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .clickable(enabled = canProceed) {
                                if (step < STEP_COUNT - 1) {
                                    step++
                                } else {
                                    com.aura.aura_ui.telemetry.AuraAnalytics.onboardingComplete(context)
                                    onDone()
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = when (step) {
                                1 -> if (policyAccepted) "I Understand" else "Accept Terms"
                                2 -> when {
                                    isSignedIn -> "Next"
                                    signInSkippable -> "Skip for now"
                                    else -> "Sign in to continue"
                                }
                                3 -> "Next"
                                4 -> "Next"
                                5 -> "Next"
                                6 -> "Next"
                                7 -> "Next"
                                8 -> if (keyVerified) "Next" else "Verify Key"
                                else -> "Launch " +
                                    com.aura.aura_ui.personal.AssistantIdentity.current(context)
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                            ),
                            color = buttonFg,
                        )
                    }

                    // Balance spacing on the right
                    Spacer(modifier = Modifier.size(44.dp))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

/**
 * Granted state for one onboarding permission.
 *
 * The first value is read once when the step enters composition so the switch
 * never flashes the wrong state. Every later refresh — i.e. returning from a
 * system settings page — is checked on a background dispatcher:
 * `Settings.canDrawOverlays`, the `Settings.Secure` reads behind the
 * accessibility/keyboard checks and the notification-listener parse are all
 * binder/provider IPC, and running them in composition put them on the main
 * thread in the exact frame the return transition was trying to draw. There
 * is no polling: one check per resume, nothing on a timer.
 */
@Composable
private fun rememberPermissionGranted(
    perm: AuraPermission,
    refreshTrigger: State<Int>,
): Boolean {
    val context = LocalContext.current
    var granted by remember(perm.id) {
        mutableStateOf(PermissionRegistry.isGrantedSafe(perm, context))
    }
    val refresh = refreshTrigger.value
    var firstRefresh by remember(perm.id) { mutableStateOf(true) }
    LaunchedEffect(refresh) {
        if (firstRefresh) {
            // The synchronous first read above already covers this value.
            firstRefresh = false
            return@LaunchedEffect
        }
        val now = withContext(Dispatchers.IO) { PermissionRegistry.isGrantedSafe(perm, context) }
        if (now != granted) granted = now
    }
    return granted
}

/**
 * Standardized Embedded HTML Animation Card.
 *
 * [deferMillis]: the WebView is created only after this delay, so the page
 * itself (permission row, reason cards) draws first and the expensive part —
 * WebView construction, HTML/CSS/JS parse, hardware layer — never lands in
 * the middle of the step transition. The landing step passes 0 because its
 * intro timing is choreographed around the animation.
 *
 * [freeze]: pause the animation immediately (used once the step's permissions
 * are granted and auto-advance is imminent — there is no point resuming the
 * JS loop only to destroy it 400 ms later during the next transition).
 */
@Composable
fun OnboardingAnimationCard(
    assetFileName: String,
    modifier: Modifier = Modifier,
    onWebViewCreated: ((WebView) -> Unit)? = null,
    deferMillis: Long = 200,
    freeze: Boolean = false,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var created by remember { mutableStateOf(deferMillis <= 0) }
    val frozen by rememberUpdatedState(freeze)
    // Create after the transition settles — and not at all if the step is
    // already granted and about to auto-advance past this card.
    LaunchedEffect(freeze) {
        if (!created && !freeze) {
            delay(deferMillis)
            created = true
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    // Pause the animation while the user is away in system settings granting a
    // permission: an unpaused WebView keeps its JS timers and rendering running
    // in the background, competing for CPU with the settings app and with the
    // return transition — a direct cause of the permission-grant lag.
    // On return, resume is delayed until the return transition has settled,
    // and skipped entirely when the step is about to auto-advance ([freeze]).
    var resumed by remember {
        mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
        )
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> resumed = false
                Lifecycle.Event.ON_RESUME -> resumed = true
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumed, webView, freeze) {
        val view = webView ?: return@LaunchedEffect
        // Guarded: onPause/onResume on a WebView that is being destroyed by
        // the step transition (auto-advance right after a permission grant)
        // can throw on some WebView providers, and an uncaught throw here
        // crashed the app instead of showing the next permission step.
        if (!resumed || frozen) {
            runCatching { view.onPause() }
        } else {
            delay(300)
            if (!frozen) runCatching { view.onResume() }
        }
    }
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = Color.Transparent,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (created) {
            AndroidView(
                factory = { context ->
                    // WebView construction itself can throw when the WebView
                    // provider is updating/disabled; the animation is
                    // decorative, so degrade to an empty view and keep the
                    // permission flow alive.
                    val createdView = runCatching { WebView(context) }.getOrElse {
                        android.util.Log.e("Onboarding", "WebView unavailable", it)
                        return@AndroidView View(context)
                    }
                    createdView.apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(0x00000000)
                        isVerticalScrollBarEnabled = false
                        isHorizontalScrollBarEnabled = false
                        // No explicit hardware layer: a full-screen hardware
                        // layer per permission step, stacked on the glass
                        // backdrop during the return transition, is what
                        // froze/killed the flow on low-memory phones.
                        webViewClient = object : WebViewClient() {
                            // CRITICAL: if the WebView renderer process dies
                            // (OOM while returning from system settings),
                            // Android kills the whole app unless this returns
                            // true. The animation is decorative — swallow the
                            // renderer death, drop the view, keep onboarding
                            // (and the next permission step) alive.
                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?,
                            ): Boolean {
                                android.util.Log.e(
                                    "Onboarding",
                                    "Animation WebView renderer gone (crash=" +
                                        (detail?.didCrash()) + "); continuing without it",
                                )
                                if (webView === view) webView = null
                                runCatching { view?.destroy() }
                                return true
                            }
                        }
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            allowFileAccess = true
                            allowContentAccess = true
                            useWideViewPort = true
                            loadWithOverviewMode = true
                        }
                        loadUrl("file:///android_asset/onboarding/$assetFileName")
                        webView = this
                        onWebViewCreated?.invoke(this)
                    }
                },
                // Destroy instead of leaking: previously every step's WebView (and
                // its running animation) stayed alive for the rest of onboarding.
                onRelease = { view ->
                    if (webView === view) webView = null
                    if (view is WebView) {
                        runCatching { view.stopLoading() }
                        runCatching { view.onPause() }
                        runCatching { (view.parent as? ViewGroup)?.removeView(view) }
                        runCatching { view.removeAllViews() }
                        runCatching { view.destroy() }
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * Compact glass permission row: icon, name, one-line reason, honest status
 * line, and the shared AuraSwitch (ON green / OFF dark grey, with ON/OFF pill).
 */
@Composable
private fun PermissionItemRow(
    title: String,
    granted: Boolean,
    icon: ImageVector,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    reason: String? = null,
    status: PermissionStatus? = null,
) {
    val scheme = rememberMonoScheme()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable { onToggle() }
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(scheme.chip),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = scheme.chipContent,
                    modifier = Modifier.size(17.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = scheme.textPrimary,
                )
                if (reason != null) {
                    Text(
                        reason,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 14.sp),
                        color = scheme.textSecondary,
                        maxLines = 2,
                    )
                }
                if (status != null) {
                    Text(
                        permissionStatusLine(status),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                        ),
                        color = if (status == PermissionStatus.GRANTED) {
                            Color(0xFF34C759)
                        } else {
                            scheme.textSecondary
                        },
                    )
                }
            }
        }
        AuraSwitch(
            checked = granted,
            onCheckedChange = { onToggle() },
            showStateLabel = true,
        )
    }
}

/**
 * "Skip for now" for permission steps. A denied permission must never trap the
 * user in onboarding: every core permission can be allowed later from Settings
 * and the Home health banner, so the step always offers a way forward.
 */
@Composable
private fun SkipPermissionRow(onSkip: () -> Unit) {
    val scheme = rememberMonoScheme()
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Skip for now",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { onSkip() }
                .padding(horizontal = 16.dp, vertical = 8.dp),
        )
    }
}

/** Unwrap a Compose context to its Activity, for rationale checks. */
private fun android.content.Context.findActivity(): android.app.Activity? {
    var ctx: android.content.Context? = this
    while (ctx is android.content.ContextWrapper) {
        if (ctx is android.app.Activity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? android.app.Activity
}

/** Floating Meaningful Reason Card: Black BG + Red Icon + Crisp White Text + Muted Subtitle */
@Composable
private fun FloatingReasonCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(24.dp)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color(0x1CFFFFFF)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = Color(0xFFF5F5F7),
                    modifier = Modifier.size(17.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = (-0.2).sp,
                    ),
                    color = Color(0xFFF5F5F7),
                    maxLines = 1,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                    ),
                    color = Color(0xFF98989F),
                    maxLines = 2,
                )
            }
        }
    }
}

// ── Step 0: Landing Step (Full-screen Cinematic Intro -> Meet AURA with Red Rings & Compact Pill Button)
@Composable
private fun LandingStep(onAdvance: () -> Unit) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isMeetAuraScene by remember { mutableStateOf(false) }
    var isRetracting by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(Unit) {
        delay(4400) // matches the extended cinematic intro animation timing
        isMeetAuraScene = true
        HapticUtils.performOverlayChimeHaptic(context)
    }

    val buttonBg = if (scheme.isDark) Color.White else Mono.Ink
    val buttonFg = if (scheme.isDark) Mono.Ink else Mono.TextOnInk

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        OnboardingAnimationCard(
            assetFileName = "anim_landing.html",
            modifier = Modifier.fillMaxSize(),
            onWebViewCreated = { webViewRef = it },
            deferMillis = 0,
        )

        AnimatedVisibility(
            visible = isMeetAuraScene && !isRetracting,
            enter = fadeIn(tween(420)) + slideInVertically(tween(420)) { it / 2 },
            exit = fadeOut(tween(250)) + slideOutVertically(tween(250)) { it / 2 },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 28.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = buttonBg,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (!isRetracting) {
                                isRetracting = true
                                HapticUtils.performSuccessHaptic(context)
                                webViewRef?.evaluateJavascript("window.retractHero && window.retractHero();", null)
                                scope.launch {
                                    delay(200)
                                    onAdvance()
                                }
                            }
                        },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 34.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "Get Started",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.3).sp,
                            ),
                            color = buttonFg,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureBadge(text: String) {
    val scheme = rememberMonoScheme()
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = scheme.chip,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.textPrimary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

// ── Step 1: How AURA Works (Clean Mono Settings Screen Language) ────────────
@Composable
private fun HowAuraWorksStep(
    accepted: Boolean,
    onAcceptedChanged: (Boolean) -> Unit,
) {
    val scheme = rememberMonoScheme()
    val uriHandler = LocalUriHandler.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 12.dp),
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        // Brand header — same logo + serif wordmark as Home.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AuraLogoBubble(size = 38.dp)
            AuraWordmark(color = scheme.textPrimary, fontSize = 23.sp)
        }
        Spacer(modifier = Modifier.height(18.dp))

        // Header
        Text(
            text = "How Iris Works",
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
            ),
            color = scheme.textPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Autonomous execution with on-device safety guard rails.",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.textSecondary,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Grouped Capabilities (Exact Settings Page MonoCardGroup UI)
        MonoSectionLabel("Capabilities", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Filled.Visibility,
                title = "Sees your screen",
                subtitle = "Reads UI elements only while executing your tasks",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Mic,
                title = "Speaks like a person",
                subtitle = "Natural conversation powered by Gemini Live",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Filled.TouchApp,
                title = "Acts on its own",
                subtitle = "Performs taps, swipes, and typing securely",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Filled.Shield,
                title = "Stays on your phone",
                subtitle = "Private keys; sensitive banking apps permanently off-limits",
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Grouped Agreement Card
        MonoSectionLabel("Agreement", scheme)
        Surface(
            shape = Mono.ShapeCard,
            color = scheme.card,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onAcceptedChanged(!accepted) },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (accepted) scheme.textPrimary else Color.Transparent,
                    border = BorderStroke(1.5.dp, if (accepted) scheme.textPrimary else scheme.outline),
                    modifier = Modifier.size(22.dp),
                ) {
                    AnimatedVisibility(
                        visible = accepted,
                        enter = scaleIn(),
                        exit = scaleOut(),
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = scheme.canvas,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "I agree to the Privacy Policy & Terms of Service.",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Privacy Policy",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.textPrimary,
                            modifier = Modifier.clickable { uriHandler.openUri(com.aura.aura_ui.presentation.screens.legal.LegalCopy.PRIVACY_URL) },
                        )
                        Text("  ·  ", style = MaterialTheme.typography.labelSmall, color = scheme.textSecondary)
                        Text(
                            text = "Terms of Service",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.textPrimary,
                            modifier = Modifier.clickable { uriHandler.openUri(com.aura.aura_ui.presentation.screens.legal.LegalCopy.TERMS_URL) },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
        AiDisclaimer()
    }
}

// ── Step 2: User Profile & Google OAuth (Personalization) ────────────────────
@Composable
private fun UserProfileAndOAuthStep(
    name: String,
    onNameChanged: (String) -> Unit,
    signedInEmail: String?,
    signedIn: Boolean,
    signingIn: Boolean,
    error: String?,
    onSignIn: () -> Unit,
) {
    val scheme = rememberMonoScheme()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Personalize your Iris",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
            ),
            color = scheme.textPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Tell Iris what to call you. Google sign-in is optional — you can skip it for now.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.textSecondary,
        )
        Spacer(modifier = Modifier.height(14.dp))

        // Profile Input Card
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = scheme.card,
            border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(scheme.chip),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = null, tint = scheme.chipContent, modifier = Modifier.size(18.dp))
                    }
                    Column {
                        Text(
                            text = "Assistant Identity",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.textPrimary,
                        )
                        Text(
                            text = "What should Iris call you?",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.textSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChanged,
                    placeholder = { Text("Your name (e.g. Alex)") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Voice quick setup — language + voice profile in two taps (name is the field
        // above). Saved immediately through VoicePreferences, same store Settings → Voice
        // edits later, so skipping the rest of onboarding never loses the choice.
        VoiceQuickSetupCard(scheme)

        Spacer(modifier = Modifier.height(12.dp))

        // Google OAuth Card
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = scheme.card,
            border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0x1CFFFFFF),
                        border = BorderStroke(1.dp, Color(0x24FFFFFF)),
                        modifier = Modifier.size(34.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_google_g),
                                contentDescription = "Google",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Google account",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = scheme.textPrimary,
                        )
                        Text(
                            text = if (signedIn) "Connected to Iris" else "Optional — skip for now if you like",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.textSecondary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    // Says what it is FOR. The card this replaced promised "Gmail, Calendar &
                    // Contacts access" behind a button whose onClick was an empty comment — a
                    // capability claim with nothing behind it. AURA reads mail and contacts on
                    // the phone itself, through the accessibility service, and asks for none of
                    // those scopes.
                    text = "Use your Google account to secure your Iris profile. Iris does not get " +
                        "access to your Gmail, Drive or Calendar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (signedIn) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Filled.MarkEmailRead,
                            contentDescription = null,
                            tint = scheme.textPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = signedInEmail ?: "Google account connected",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = scheme.textPrimary,
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onSignIn,
                        enabled = !signingIn,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, Color(0x24FFFFFF)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_google_g),
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = if (signingIn) "Signing in…" else "Continue with Google",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        )
                    }
                }

                // Shown in place rather than as a toast: the fix for two of the four outcomes
                // (no account on the phone, provider not enabled) is not "tap it again", and a
                // message that disappears cannot say so.
                if (error != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = error + "\nYou can tap \"Skip for now\" below to continue without signing in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Mono.Blood,
                    )
                }
            }
        }
    }
}


/**
 * Onboarding voice quick setup: one tap for language, one for voice profile. The name
 * field above completes the three-tap setup; the persona prompt is rebuilt with that name
 * whenever it changes (see PersonaOwner writes in the parent step + refresh below).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VoiceQuickSetupCard(scheme: com.aura.aura_ui.ui.theme.MonoScheme) {
    val context = LocalContext.current
    var language by remember { mutableStateOf(VoicePreferences.language(context)) }
    var profile by remember { mutableStateOf(VoicePreferences.profile(context)) }

    Surface(
        shape = RoundedCornerShape(26.dp),
        color = scheme.card,
        border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.4f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(scheme.chip),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.RecordVoiceOver,
                        contentDescription = null,
                        tint = scheme.chipContent,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column {
                    Text(
                        text = "Voice quick setup",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = scheme.textPrimary,
                    )
                    Text(
                        text = "Language and voice — you can change these later in Settings",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Language",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.textSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = lang == language,
                        onClick = {
                            language = lang
                            VoicePreferences.setLanguage(context, lang)
                        },
                        label = { Text(lang.label) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Voice",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = scheme.textSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VoiceProfile.entries.forEach { prof ->
                    FilterChip(
                        selected = prof == profile,
                        onClick = {
                            profile = prof
                            VoicePreferences.setProfile(context, prof)
                        },
                        label = { Text(prof.label) },
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = profile.blurb + " · " + language.blurb,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.textSecondary,
            )
        }
    }
}

// ── Step 3: Restricted Settings (Android 13+) ────────────────────────────────
@Composable
private fun RestrictedSettingsStep() {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "One Android security step",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
            ),
            color = scheme.textPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (Build.VERSION.SDK_INT >= 33) {
                "Because Iris isn't installed from the Play Store, Android hides the Accessibility " +
                    "toggle behind an extra confirmation. You only need to do this once."
            } else {
                "Your Android version doesn't have this extra step — you can continue straight to permissions."
            },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.textSecondary,
        )
        Spacer(modifier = Modifier.height(14.dp))

        if (Build.VERSION.SDK_INT >= 33) {
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = scheme.card,
                border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    listOf(
                        "Tap \"Open app info\" below",
                        "Scroll down or tap the ⋮ three-dot menu, top-right",
                        "Tap \"Allow restricted settings\"",
                        "Confirm with your fingerprint or PIN",
                    ).forEachIndexed { i, instruction ->
                        Row(
                            modifier = Modifier.padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = scheme.chip,
                                modifier = Modifier.size(22.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "${i + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = scheme.chipContent,
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = instruction,
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.textPrimary,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:${context.packageName}"),
                    )
                    context.startActivity(intent)
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Open App Info")
            }
        }
    }
}

/**
 * Auto-advance once [ready], but only while the activity is actually
 * RESUMED and after a short settle. Firing the step change while the
 * activity was still returning from a system permission screen (transition
 * running, WebViews being created/destroyed) is the path that crashed /
 * froze right after "Display over other apps" was granted — the next
 * permission step never appeared. Retries briefly; Skip always remains.
 */
@Composable
private fun AutoAdvanceWhenReady(ready: Boolean, onAutoAdvance: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val advance by rememberUpdatedState(onAutoAdvance)
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        repeat(20) {
            delay(300)
            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                runCatching { advance() }
                return@LaunchedEffect
            }
        }
        // Still not resumed after ~6 s: advance anyway so the flow can
        // never trap the user on a granted step.
        runCatching { advance() }
    }
}

// ── Step 4: Accessibility Service (anim_accessibility.html) ──────────────────
@Composable
private fun AccessibilityPermissionStep(
    refreshTrigger: State<Int>,
    onOpenSystem: (AuraPermission) -> Unit,
    onAutoAdvance: () -> Unit,
) {
    val scheme = rememberMonoScheme()
    val perm = remember { PermissionRegistry.byId("accessibility")!! }
    val granted = rememberPermissionGranted(perm, refreshTrigger)

    AutoAdvanceWhenReady(granted, onAutoAdvance)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Top Card with Clean Permission Row
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color.Transparent,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp)),
        ) {
            PermissionItemRow(
                title = "Accessibility Service",
                granted = granted,
                icon = permissionIcon(perm.id),
                onToggle = { onOpenSystem(perm) },
                reason = perm.why,
                status = permissionStatus(perm, granted),
            )
        }

        // 2. Middle: Animation Preview (fills available space with ZERO overlap)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            OnboardingAnimationCard(
                assetFileName = "anim_accessibility.html",
                modifier = Modifier.fillMaxSize(),
                freeze = granted,
            )
        }

        // 3. Bottom: 2 Clean Reason Cards side-by-side (outside the animation)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FloatingReasonCard(
                icon = Icons.Filled.Visibility,
                title = "Reads Screen Context",
                subtitle = "Identifies UI buttons & active forms",
                modifier = Modifier.weight(1f),
            )
            FloatingReasonCard(
                icon = Icons.Filled.TouchApp,
                title = "Automated Clicks",
                subtitle = "Taps & completes tasks for you",
                modifier = Modifier.weight(1f),
            )
        }

        SkipPermissionRow(onSkip = onAutoAdvance)
    }
}

// ── Step 5: Voice & Overlay (anim_microphone.html) ───────────────────────────
@Composable
private fun VoiceAndOverlayPermissionStep(
    refreshTrigger: State<Int>,
    permanentlyDenied: Set<String>,
    onRequestRuntime: (AuraPermission) -> Unit,
    onOpenSystem: (AuraPermission) -> Unit,
    onAutoAdvance: () -> Unit,
) {
    val scheme = rememberMonoScheme()
    val micPerm = remember { PermissionRegistry.byId("microphone")!! }
    val overlayPerm = remember { PermissionRegistry.byId("overlay")!! }

    val micGranted = rememberPermissionGranted(micPerm, refreshTrigger)
    val overlayGranted = rememberPermissionGranted(overlayPerm, refreshTrigger)

    // Strictly auto-advance only when BOTH are granted
    AutoAdvanceWhenReady(micGranted && overlayGranted, onAutoAdvance)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Top Card that Morphs: First Mic -> Then Overlay once granted
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color.Transparent,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp)),
        ) {
            AnimatedContent(
                targetState = if (!micGranted) 0 else 1,
                transitionSpec = {
                    fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                },
                label = "permMorphStep5",
            ) { stage ->
                if (stage == 0) {
                    PermissionItemRow(
                        title = "1/2: Microphone Access",
                        granted = micGranted,
                        icon = permissionIcon(micPerm.id),
                        onToggle = { if (!micGranted) onRequestRuntime(micPerm) },
                        reason = micPerm.why,
                        status = permissionStatus(
                            micPerm,
                            micGranted,
                            permanentlyDenied = micPerm.id in permanentlyDenied,
                        ),
                    )
                } else {
                    PermissionItemRow(
                        title = "2/2: Display Over Other Apps",
                        granted = overlayGranted,
                        icon = permissionIcon(overlayPerm.id),
                        onToggle = { onOpenSystem(overlayPerm) },
                        reason = overlayPerm.why,
                        status = permissionStatus(overlayPerm, overlayGranted),
                    )
                }
            }
        }

        // 2. Middle: Animation Preview (fills available space with ZERO overlap)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            OnboardingAnimationCard(
                assetFileName = "anim_microphone.html",
                modifier = Modifier.fillMaxSize(),
                freeze = micGranted && overlayGranted,
            )
        }

        // 3. Bottom: 2 Clean Reason Cards side-by-side (outside the animation)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FloatingReasonCard(
                icon = Icons.Filled.Mic,
                title = "Real-Time Voice",
                subtitle = "Natural speech-to-intent reasoning",
                modifier = Modifier.weight(1f),
            )
            FloatingReasonCard(
                icon = Icons.Filled.Layers,
                title = "Always-On Overlay",
                subtitle = "Floats seamlessly over any active app",
                modifier = Modifier.weight(1f),
            )
        }

        SkipPermissionRow(onSkip = onAutoAdvance)
    }
}

// ── Step 6: AURA Virtual Keyboard (anim_keyboard.html) ───────────────────────
@Composable
private fun KeyboardPermissionStep(
    refreshTrigger: State<Int>,
    onOpenSystem: (AuraPermission) -> Unit,
    onAutoAdvance: () -> Unit,
) {
    val scheme = rememberMonoScheme()
    val perm = remember { PermissionRegistry.byId("aura_keyboard")!! }
    val granted = rememberPermissionGranted(perm, refreshTrigger)

    AutoAdvanceWhenReady(granted, onAutoAdvance)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Top Card with Clean Permission Row
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color.Transparent,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp)),
        ) {
            PermissionItemRow(
                title = "Iris Virtual Keyboard",
                granted = granted,
                icon = permissionIcon(perm.id),
                onToggle = { onOpenSystem(perm) },
                reason = perm.why,
                status = permissionStatus(perm, granted),
            )
        }

        // 2. Middle: Animation Preview (fills available space with ZERO overlap)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            OnboardingAnimationCard(
                assetFileName = "anim_keyboard.html",
                modifier = Modifier.fillMaxSize(),
                freeze = granted,
            )
        }

        // 3. Bottom: 2 Clean Reason Cards side-by-side (outside the animation)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FloatingReasonCard(
                icon = Icons.Outlined.Keyboard,
                title = "Automated Typing",
                subtitle = "Fills inputs, forms & searches in apps",
                modifier = Modifier.weight(1f),
            )
            FloatingReasonCard(
                icon = Icons.Filled.Bolt,
                title = "Instant Key Dispatch",
                subtitle = "Submits Enter & action keys directly",
                modifier = Modifier.weight(1f),
            )
        }

        SkipPermissionRow(onSkip = onAutoAdvance)
    }
}

// ── Step 7: Notifications & Live Alerts (anim_notifications.html) ────────────
@Composable
private fun NotificationsPermissionStep(
    refreshTrigger: State<Int>,
    permanentlyDenied: Set<String>,
    onRequestRuntime: (AuraPermission) -> Unit,
    onOpenSystem: (AuraPermission) -> Unit,
    onAutoAdvance: () -> Unit,
) {
    val scheme = rememberMonoScheme()
    val notifPerm = remember { PermissionRegistry.byId("notifications")!! }
    val notifAccessPerm = remember { PermissionRegistry.byId("notification_access")!! }

    val notifGranted = rememberPermissionGranted(notifPerm, refreshTrigger)
    val accessGranted = rememberPermissionGranted(notifAccessPerm, refreshTrigger)

    // Auto-advance only when notifications permissions are granted
    AutoAdvanceWhenReady(notifGranted && accessGranted, onAutoAdvance)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Top Card that Morphs: First Push -> Then Live Alerts once granted
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = Color.Transparent,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth().liquidGlass(RoundedCornerShape(26.dp)),
        ) {
            AnimatedContent(
                targetState = if (!notifGranted) 0 else 1,
                transitionSpec = {
                    fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                },
                label = "permMorphStep7",
            ) { stage ->
                if (stage == 0) {
                    PermissionItemRow(
                        title = "1/2: Push Notifications",
                        granted = notifGranted,
                        icon = permissionIcon(notifPerm.id),
                        onToggle = { if (!notifGranted) onRequestRuntime(notifPerm) },
                        reason = notifPerm.why,
                        status = permissionStatus(
                            notifPerm,
                            notifGranted,
                            permanentlyDenied = notifPerm.id in permanentlyDenied,
                        ),
                    )
                } else {
                    PermissionItemRow(
                        title = "2/2: Live Alerts & Listener",
                        granted = accessGranted,
                        icon = permissionIcon(notifAccessPerm.id),
                        onToggle = { onOpenSystem(notifAccessPerm) },
                        reason = notifAccessPerm.why,
                        status = permissionStatus(notifAccessPerm, accessGranted),
                    )
                }
            }
        }

        // 2. Middle: Animation Preview (fills available space with ZERO overlap)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            OnboardingAnimationCard(
                assetFileName = "anim_notifications.html",
                modifier = Modifier.fillMaxSize(),
                freeze = notifGranted && accessGranted,
            )
        }

        // 3. Bottom: 2 Clean Reason Cards side-by-side (outside the animation)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FloatingReasonCard(
                icon = Icons.Outlined.NotificationsActive,
                title = "Live Alerts Dynamic Pill",
                subtitle = "Dynamic Island status on Android",
                modifier = Modifier.weight(1f),
            )
            FloatingReasonCard(
                icon = Icons.Filled.CheckCircle,
                title = "Direct Quick Actions",
                subtitle = "Replies and dismisses alerts on command",
                modifier = Modifier.weight(1f),
            )
        }

        SkipPermissionRow(onSkip = onAutoAdvance)
    }
}

// ── Step 8: Gemini Key ───────────────────────────────────────────────────────
@Composable
private fun GeminiKeyStep(onVerifiedChanged: (Boolean) -> Unit) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val keyStore = remember { ProviderKeyStore(context.applicationContext) }
    val gemini = remember { LlmEndpointCatalog.builtinById(LlmEndpointCatalog.GEMINI_ID)!! }

    var keyText by remember { mutableStateOf(keyStore.getKey(LlmEndpointCatalog.GEMINI_ID).orEmpty()) }
    var revealed by remember { mutableStateOf(false) }
    var brainModel by remember { mutableStateOf(LlmEndpointCatalog.GEMINI_DEFAULT_MODEL_ID) }
    var liveModel by remember { mutableStateOf(CompanionConfig.LIVE_MODEL) }
    var brainModels by remember { mutableStateOf<List<String>>(listOf(LlmEndpointCatalog.GEMINI_DEFAULT_MODEL_ID)) }
    var liveModels by remember { mutableStateOf<List<String>>(listOf(CompanionConfig.LIVE_MODEL)) }
    var verifying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var verified by remember { mutableStateOf(keyStore.isConfigured(LlmEndpointCatalog.GEMINI_ID)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "Bring your own Gemini key",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.6).sp,
            ),
            color = scheme.textPrimary,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Required — drives both Agent Brain reasoning and natural Gemini Live voice mode.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.textSecondary,
        )
        Spacer(modifier = Modifier.height(12.dp))
        // Change together: GEMINI_PRESET_NOTE in ProviderSettingsScreen says the same thing.
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = scheme.chip,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Filled.Info, contentDescription = null, tint = scheme.chipContent, modifier = Modifier.size(18.dp))
                Text(
                    text = "Gemini is just the starting preset. How well Iris completes tasks depends on " +
                        "the model you use, and you can switch to any provider later in Settings → Brain. " +
                        "We start with Gemini because one free key also gives you Gemini Live, a natural " +
                        "voice assistant at no cost.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textPrimary,
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = scheme.card,
            border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { uriHandler.openUri(gemini.keyUrl ?: "https://aistudio.google.com/apikey") },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(scheme.chip),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null, tint = scheme.chipContent, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Get a free key at aistudio.google.com/apikey",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = scheme.textPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = "Open",
                        tint = scheme.textSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it; verified = false; onVerifiedChanged(false) },
                    label = { Text("Gemini API key") },
                    placeholder = { Text(gemini.keyHint ?: "AIza...") },
                    singleLine = true,
                    isError = error != null,
                    shape = RoundedCornerShape(12.dp),
                    visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { revealed = !revealed }) {
                            Icon(if (revealed) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, null)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(12.dp))

                ModelDropdown(
                    label = "Agent Brain Model",
                    selected = brainModel,
                    options = brainModels,
                    stripPrefix = false,
                    onSelect = { brainModel = it },
                )
                Spacer(modifier = Modifier.height(10.dp))
                ModelDropdown(
                    label = "Gemini Live Voice Model",
                    selected = liveModel,
                    options = liveModels,
                    stripPrefix = true,
                    onSelect = { liveModel = it },
                )
                Spacer(modifier = Modifier.height(14.dp))

                OutlinedButton(
                    enabled = !verifying && keyText.isNotBlank(),
                    onClick = {
                        scope.launch {
                            verifying = true
                            error = null
                            val trimmed = keyText.trim()
                            val brainResult = ModelCatalog.fetch(gemini, trimmed)
                            val liveResult = LiveModelResolver.listLiveModels(trimmed)
                            val brainOk = brainResult.isSuccess && brainResult.getOrNull()?.isNotEmpty() == true
                            if (!brainOk) {
                                error = brainResult.exceptionOrNull()?.message ?: "Key rejected — check it and try again."
                                verified = false
                                onVerifiedChanged(false)
                            } else {
                                brainModels = brainResult.getOrNull().orEmpty().map { it.id }
                                    .let { if (it.contains(brainModel)) it else listOf(brainModel) + it }
                                liveModels = liveResult.ifEmpty { listOf(liveModel) }
                                    .let { if (it.contains(liveModel)) it else listOf(liveModel) + it }

                                keyStore.setKey(LlmEndpointCatalog.GEMINI_ID, trimmed)
                                keyStore.setSelectedEndpointId(LlmEndpointCatalog.GEMINI_ID)
                                keyStore.setSelectedModel(LlmEndpointCatalog.GEMINI_ID, brainModel)
                                val brainInfo = brainResult.getOrNull()?.firstOrNull { it.id == brainModel }
                                keyStore.setSelectedModelContextWindow(
                                    LlmEndpointCatalog.GEMINI_ID,
                                    brainInfo?.contextWindow,
                                )
                                keyStore.setSelectedModelVisionCapable(
                                    LlmEndpointCatalog.GEMINI_ID,
                                    brainInfo?.visionCapable,
                                )
                                val companion = CompanionConfig(context)
                                companion.liveModel = liveModel
                                companion.enabled = true
                                companion.useGeminiLive = true

                                verified = true
                                onVerifiedChanged(true)
                            }
                            verifying = false
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (verifying) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = scheme.textSecondary)
                        Spacer(Modifier.width(8.dp))
                        Text("Verifying Key...")
                    } else if (verified) {
                        Icon(Icons.Filled.CheckCircle, null, tint = scheme.textPrimary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Key Verified")
                    } else {
                        Text("Verify API Key")
                    }
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = Mono.Blood)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelDropdown(
    label: String,
    selected: String,
    options: List<String>,
    stripPrefix: Boolean,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    fun display(id: String) = if (stripPrefix) id.removePrefix("models/") else id

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = display(selected),
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            shape = RoundedCornerShape(12.dp),
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { id ->
                DropdownMenuItem(
                    text = {
                        Text(
                            display(id),
                            fontWeight = if (id == selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = { onSelect(id); expanded = false },
                )
            }
        }
    }
}

// ── Step 9: Restricted Apps ──────────────────────────────────────────────────
@Composable
private fun RestrictedAppsStep() {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val store = remember { AppRestrictedApps.get(context) }
    val entries by store.entries.collectAsStateWithLifecycle()

    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    var hasScanned by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (entries.isEmpty() && !hasScanned) {
            scanning = true
            scanError = null
            try {
                val apps = AppInventoryScanner(context).scanInstalledApps().filter { it.isLaunchable() }
                val suggestions = RestrictedAppClassifier(context).classify(apps)
                store.mergeSuggestions(suggestions)
                hasScanned = true
            } catch (t: Throwable) {
                scanError = t.message ?: "Scan failed"
            } finally {
                scanning = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(scheme.chip),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Shield, contentDescription = null, tint = scheme.chipContent, modifier = Modifier.size(20.dp))
            }
            Text(
                text = "Banking & Sensitive Guard",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.6).sp,
                ),
                color = scheme.textPrimary,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Iris scans installed apps to automatically decline actions in financial and authenticator apps.",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.textSecondary,
        )
        Spacer(modifier = Modifier.height(18.dp))

        if (scanning) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = scheme.textSecondary)
                Spacer(Modifier.width(12.dp))
                Text("Scanning apps...", style = MaterialTheme.typography.bodyMedium, color = scheme.textSecondary)
            }
        } else if (scanError != null) {
            Text("Couldn't scan: $scanError", style = MaterialTheme.typography.bodySmall, color = Mono.Blood)
        } else {
            when {
                entries.isEmpty() -> Text(
                    "No sensitive apps found on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.textSecondary,
                )
                else -> MonoCardGroup(scheme) {
                    val sorted = entries.sortedBy { it.appName }
                    sorted.forEachIndexed { i, entry ->
                        if (i > 0) HorizontalDivider(color = scheme.divider, thickness = 1.dp)
                        RestrictedAppOnboardingRow(
                            entry = entry,
                            scheme = scheme,
                            onTierChange = { tier -> store.updateTier(entry.packageName, tier) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RestrictedAppOnboardingRow(
    entry: RestrictedAppEntry,
    scheme: com.aura.aura_ui.ui.theme.MonoScheme,
    onTierChange: (RestrictedTier) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            text = entry.appName,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.textPrimary,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = entry.tier == RestrictedTier.DECLINE_ONLY,
                onClick = { onTierChange(RestrictedTier.DECLINE_ONLY) },
                label = { Text("Decline only") },
            )
            FilterChip(
                selected = entry.tier == RestrictedTier.DISABLE_ACCESSIBILITY,
                onClick = { onTierChange(RestrictedTier.DISABLE_ACCESSIBILITY) },
                label = { Text("Disable Accessibility") },
            )
        }
    }
}
