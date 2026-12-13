package com.aura.aura_ui.callcontrol

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.CallEnd
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Summarize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import kotlinx.coroutines.launch

// ============================================================================
// CALL CONTROL SETTINGS (v18) — voice answer/hang-up, caller announcement,
// post-call summary, with plain guidance when permissions are missing.
// No call recording exists here and none is offered.
// ============================================================================

@Composable
fun CallControlScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var refresh by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { refresh++ }

    val enabled = remember(refresh) { CallControlPrefs.enabled(context) }
    val announceCaller = remember(refresh) { CallControlPrefs.announceCaller(context) }
    val speakNumber = remember(refresh) { CallControlPrefs.speakUnknownNumber(context) }
    val announceSummary = remember(refresh) { CallControlPrefs.announceSummary(context) }
    val canAnswer = remember(refresh) { CallControlManager.canAnswerOrEnd(context) }
    val canPhoneState = remember(refresh) { CallControlManager.canSeePhoneState(context) }
    val canNumber = remember(refresh) { CallControlManager.canSeeIncomingNumber(context) }
    val canContacts = remember(refresh) { CallControlManager.canResolveContacts(context) }
    val lastSummary = remember(refresh) { CallControlPrefs.lastSummary(context) }

    AuraScreenScaffold(
        title = "Call Control",
        subtitle = "Answer and end calls by voice.",
        onBack = onNavigateBack,
        modifier = modifier,
    ) {
        MonoSectionLabel("Call Control", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.PhoneInTalk,
                title = "Call Control",
                subtitle = "\"Call uthao\" / \"Call kaato\" — plus caller announcement.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = enabled,
                        onCheckedChange = { on ->
                            CallControlPrefs.setEnabled(context, on)
                            refresh++
                            if (on && !canAnswer) {
                                status = "Permission bhi do, Boss — neeche \"Give " +
                                    "permissions\" dabao, warna Android call " +
                                    "uthane nahi dega."
                            }
                        },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "Announce caller",
                subtitle = "Speak \"Boss, <name> ka call aa raha hai\" when it rings.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = announceCaller,
                        onCheckedChange = { on ->
                            CallControlPrefs.setAnnounceCaller(context, on)
                            refresh++
                        },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Contacts,
                title = "Speak unknown numbers",
                subtitle = "OFF by default: unknown numbers stay private, " +
                    "only \"unknown number\" is spoken.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = speakNumber,
                        onCheckedChange = { on ->
                            CallControlPrefs.setSpeakUnknownNumber(context, on)
                            refresh++
                        },
                    )
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Summarize,
                title = "Summary after call",
                subtitle = "Who called and how long you talked — real state only.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = announceSummary,
                        onCheckedChange = { on ->
                            CallControlPrefs.setAnnounceSummary(context, on)
                            refresh++
                        },
                    )
                },
            )
            if (status != null) {
                MonoDivider()
                Text(
                    text = status.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.textPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
        }

        MonoSectionLabel("Permissions", scheme)
        MonoCardGroup(scheme) {
            PermissionLine(
                title = "Answer phone calls",
                subtitle = "Lets Iris answer and end calls (Telecom).",
                granted = canAnswer,
            )
            MonoDivider()
            PermissionLine(
                title = "Phone state",
                subtitle = "Lets Iris know the phone is ringing / in a call.",
                granted = canPhoneState,
            )
            MonoDivider()
            PermissionLine(
                title = "Call log (incoming number)",
                subtitle = "Android 10+ hides the ringing number without this. " +
                    "Iris never reads your call history list.",
                granted = canNumber,
            )
            MonoDivider()
            PermissionLine(
                title = "Contacts",
                subtitle = "Turns the number into a name to announce.",
                granted = canContacts,
            )
            MonoDivider()
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Without these, Android blocks call control — Iris " +
                        "will say so plainly instead of pretending. Iris does " +
                        "not need to be your default dialer, and calls are " +
                        "never recorded.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            permissionLauncher.launch(
                                CallControlManager.runtimePermissions.toTypedArray(),
                            )
                        },
                    ) { Text("Give permissions") }
                    TextButton(
                        onClick = {
                            CallControlManager.speak(
                                context,
                                "Boss, ye Call Control ka test hai. " +
                                    "Asli call par main caller ka naam bolungi.",
                            )
                        },
                    ) { Text("Test announcement") }
                }
            }
        }

        MonoSectionLabel("Try it", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Call,
                title = "Answer call",
                subtitle = "Same as saying \"call uthao\".",
                onClick = {
                    scope.launch { status = CallControlManager.answerCall(context) }
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.CallEnd,
                title = "End / reject call",
                subtitle = "Same as saying \"call kaato\".",
                onClick = {
                    scope.launch { status = CallControlManager.hangUpCall(context) }
                },
            )
            if (lastSummary != null) {
                MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Info,
                    title = "Last call summary",
                    subtitle = lastSummary,
                )
            }
        }

        MonoSectionLabel("Voice commands", scheme)
        MonoCardGroup(scheme) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "\"Call uthao\" · \"Phone uthao\" · \"कॉल उठाओ\" — answer",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.textPrimary,
                )
                Text(
                    text = "\"Call kaato\" · \"Call kaat do\" · \"कॉल काटो\" — end / reject",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.textPrimary,
                )
                Text(
                    text = "If Voice Guardian is on, these need your verified voice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun PermissionLine(title: String, subtitle: String, granted: Boolean) {
    val scheme = rememberMonoScheme()
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = scheme.textPrimary,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.textSecondary,
            )
        }
        Text(
            text = if (granted) "ON" else "OFF",
            style = MaterialTheme.typography.labelLarge,
            color = scheme.textPrimary,
        )
    }
}
