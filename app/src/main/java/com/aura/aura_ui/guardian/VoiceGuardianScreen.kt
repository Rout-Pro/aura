package com.aura.aura_ui.guardian

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Fingerprint
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoDivider
import com.aura.aura_ui.presentation.components.MonoRow
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import kotlinx.coroutines.launch

// ============================================================================
// VOICE GUARDIAN SETTINGS (v18) — enrol your voice, test it, switch the
// guard on/off, delete the voiceprint. Professional English UI; spoken
// replies stay Hinglish. The honest limits are on this screen, not buried:
// this is a convenience lock, not bank-grade security.
// ============================================================================

private val ENROLL_PHRASES = listOf(
    "Main Gyan hoon, Iris meri awaaz pehchano.",
    "Aaj ka din achha hai, kaam shuru karte hain.",
    "Meri awaaz hi meri pehchan hai, Boss.",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceGuardianScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { VoiceGuardianStore.create(context) }

    var refresh by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    // -1 = idle, 0..2 = enrolment sample, 3 = verification sample.
    var recording by remember { mutableIntStateOf(-1) }
    var showDelete by remember { mutableStateOf(false) }
    val samples = remember { mutableStateListOf<FloatArray?>().apply { repeat(3) { add(null) } } }

    val enrolled = remember(refresh) { store.enrolled }
    val guardOn = remember(refresh) { store.enabled }
    var sensitivity by remember(refresh) { mutableStateOf(store.sensitivity) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (!granted) {
            status = "Microphone permission ke bina awaaz enroll nahi hogi, Boss."
        }
    }

    fun recordSample(index: Int) {
        if (!VoiceSampleRecorder.hasMicPermission(context)) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        scope.launch {
            recording = index
            status = "Sun rahi hoon… vaakya bolo."
            when (val result = VoiceSampleRecorder.record(context, seconds = 4)) {
                is RecordResult.Ok -> {
                    if (index == 3) {
                        val outcome = VoiceGuardianManager.verify(context, result.pcm)
                        status = outcome.message +
                            if (outcome.verdict != null) {
                                " (match ${(outcome.score * 100).toInt()}%)"
                            } else {
                                ""
                            }
                    } else {
                        when (VoiceFingerprint.extract(result.pcm)) {
                            is FingerprintResult.Ok -> {
                                samples[index] = result.pcm
                                status = "Sample ${index + 1} mil gaya. " +
                                    if (samples.count { it != null } >= 2) {
                                        "Ab \"Save voiceprint\" dabao."
                                    } else {
                                        "Ek aur sample bolo."
                                    }
                            }
                            else -> status = "Awaaz saaf nahi mili — shaant jagah par, " +
                                "phone paas rakhkar dobara bolo."
                        }
                    }
                }
                RecordResult.PermissionMissing ->
                    status = "Microphone permission chahiye, Boss."
                is RecordResult.Failed ->
                    status = "Recording nahi hui: ${result.reason}"
            }
            recording = -1
            refresh++
        }
    }

    AuraScreenScaffold(
        title = "Voice Guardian",
        subtitle = "Big actions only on your voice.",
        onBack = onNavigateBack,
        modifier = modifier,
    ) {
        MonoSectionLabel("Status", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Fingerprint,
                title = if (enrolled) "Voice enrolled" else "No voice enrolled yet",
                subtitle = when {
                    !store.isEncrypted ->
                        "Encrypted storage unavailable on this phone — enrolment is refused."
                    enrolled ->
                        "Saved from ${store.sampleCount} samples. Raw recordings are never stored."
                    else -> "Record 2–3 short sentences below to enrol."
                },
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Security,
                title = "Voice Guardian",
                subtitle = "Messages, public send/post and calls need your voice.",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = guardOn,
                        onCheckedChange = { on ->
                            if (on && !enrolled) {
                                status = "Pehle awaaz enroll karo, Boss — phir guard on hoga."
                            } else {
                                store.enabled = on
                                if (!on) VoiceGuardianManager.clearSession()
                                refresh++
                            }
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

        MonoSectionLabel("Enrol your voice", scheme)
        MonoCardGroup(scheme) {
            ENROLL_PHRASES.forEachIndexed { index, phrase ->
                if (index > 0) MonoDivider()
                MonoRow(
                    icon = Icons.Outlined.Mic,
                    title = "Sample ${index + 1}" +
                        if (samples[index] != null) " — recorded" else "",
                    subtitle = "\"$phrase\"",
                    onClick = if (recording < 0) {
                        { recordSample(index) }
                    } else {
                        null
                    },
                    trailing = {
                        Text(
                            text = when {
                                recording == index -> "Listening…"
                                samples[index] != null -> "Redo"
                                else -> "Record"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.textPrimary,
                        )
                    },
                )
            }
            MonoDivider()
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Each sample records 4 seconds, on this phone only. " +
                        "Only a small voice fingerprint is kept, encrypted — " +
                        "the recording itself is never saved or sent anywhere.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        enabled = recording < 0 && samples.count { it != null } >= 2,
                        onClick = {
                            status = VoiceGuardianManager.enroll(
                                context,
                                samples.filterNotNull(),
                            )
                            refresh++
                        },
                    ) { Text("Save voiceprint") }
                    TextButton(
                        enabled = recording < 0 && enrolled,
                        onClick = { recordSample(3) },
                    ) {
                        Text(if (recording == 3) "Listening…" else "Verify my voice")
                    }
                }
            }
        }

        MonoSectionLabel("Sensitivity", scheme)
        MonoCardGroup(scheme) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GuardSensitivity.entries.forEach { option ->
                        FilterChip(
                            selected = sensitivity == option,
                            onClick = {
                                sensitivity = option
                                store.sensitivity = option
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
                Text(
                    text = "Strict rejects more strangers but may also reject you " +
                        "in noise or with a cold. Balanced is the default.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }

        MonoSectionLabel("Honest limits", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.RecordVoiceOver,
                title = "A convenience lock, not bank security",
                subtitle = "A similar voice or a recording of you may pass; " +
                    "your own voice in noise may fail. Keep your phone lock on.",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.VerifiedUser,
                title = "How checking works",
                subtitle = "One good verification covers big actions for " +
                    "3 minutes. Everyday chat and app opening are never blocked.",
            )
        }

        if (enrolled) {
            MonoSectionLabel("Remove", scheme)
            MonoCardGroup(scheme) {
                MonoRow(
                    icon = Icons.Outlined.Delete,
                    title = "Delete voiceprint",
                    subtitle = "Removes the fingerprint and turns the guard off.",
                    destructive = true,
                    onClick = { showDelete = true },
                )
            }
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Delete voiceprint?") },
            text = {
                Text(
                    "Your voice fingerprint will be removed from this phone " +
                        "and Voice Guardian will turn off. You can enrol again anytime.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.clearEnrollment()
                    VoiceGuardianManager.clearSession()
                    samples.indices.forEach { samples[it] = null }
                    status = "Voiceprint delete ho gaya, Boss. Guard band hai."
                    showDelete = false
                    refresh++
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Cancel") }
            },
        )
    }
}
