package com.aura.aura_ui.presentation.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import com.aura.aura_ui.sms.RemoteSmsManager
import com.aura.aura_ui.sms.SmsConfig
import com.aura.aura_ui.sms.SmsPermissions
import com.aura.aura_ui.ui.theme.Mono
import com.aura.aura_ui.ui.theme.MonoScheme

// ============================================================================
// REMOTE SMS SETTINGS — owner number, webhook / Telegram forwarding and
// keyword auto-reply for the com.aura.aura_ui.sms module, in the same black
// minimal glass Mono language as MonoSettingsScreen.
//
// Safety defaults (deliberate, do not relax here):
//   * No owner number / webhook / token is hardcoded anywhere — every value
//     below starts empty and only ever comes from this screen (SmsConfig).
//   * SMS forwarding, auto-reply and Telegram commands are OFF until the
//     user turns them on; Telegram polling also needs token + chat id saved.
//   * OTP / verification-code SMS are never forwarded: SmsConfig
//     .forwardOtpMessages defaults to false and this screen intentionally
//     offers no toggle to enable it.
// ============================================================================

@Composable
fun RemoteSmsSettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = rememberMonoScheme()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Application.onCreate already inits the module (runCatching-guarded); this
    // is a belt-and-braces retry so the screen still works if that ever failed.
    remember(context) { runCatching { RemoteSmsManager.init(context) } }

    var owner by remember { mutableStateOf(runCatching { SmsConfig.ownerNumber }.getOrDefault("")) }
    var webhook by remember { mutableStateOf(runCatching { SmsConfig.webhookUrl }.getOrDefault("")) }
    var telegramToken by remember {
        mutableStateOf(runCatching { SmsConfig.telegramBotToken }.getOrDefault(""))
    }
    var telegramChatId by remember {
        mutableStateOf(runCatching { SmsConfig.telegramChatId }.getOrDefault(""))
    }
    var forwarding by remember {
        mutableStateOf(runCatching { SmsConfig.forwardingEnabled }.getOrDefault(false))
    }
    var autoReply by remember {
        mutableStateOf(runCatching { SmsConfig.autoReplyEnabled }.getOrDefault(false))
    }
    var telegramCommands by remember {
        mutableStateOf(runCatching { SmsConfig.telegramCommandsEnabled }.getOrDefault(false))
    }
    var tokenRevealed by remember { mutableStateOf(false) }
    var savedTick by remember { mutableIntStateOf(0) }

    // Permission status re-reads on every resume (e.g. back from the system dialog).
    var refresh by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionStatus = remember(refresh) {
        runCatching { SmsPermissions.describe(context) }.getOrDefault("Unknown")
    }

    fun saveAll(showToast: Boolean) {
        val ok = runCatching {
            SmsConfig.ownerNumber = owner
            SmsConfig.webhookUrl = webhook
            SmsConfig.telegramBotToken = telegramToken
            SmsConfig.telegramChatId = telegramChatId
            SmsConfig.forwardingEnabled = forwarding
            SmsConfig.autoReplyEnabled = autoReply
            SmsConfig.telegramCommandsEnabled = telegramCommands
            // Show the normalized owner number exactly as stored.
            owner = SmsConfig.ownerNumber
            // Start/stop Telegram polling to match the just-saved settings.
            com.aura.aura_ui.sms.TelegramCommandService.syncState(context)
        }.isSuccess
        if (ok) {
            savedTick++
            if (showToast) {
                Toast.makeText(context, "Remote SMS settings saved", Toast.LENGTH_SHORT).show()
            }
        } else if (showToast) {
            Toast.makeText(context, "Save failed — try again", Toast.LENGTH_SHORT).show()
        }
    }

    AuraScreenScaffold(
        title = "Remote SMS",
        subtitle = "Owner commands, forwarding and auto-reply by SMS",
        onBack = onNavigateBack,
        modifier = modifier,
    ) {
        // ── Owner ────────────────────────────────────────────────────────────
        MonoSectionLabel("Owner", scheme)
        MonoCardGroup(scheme) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Only this number can send commands (STATUS, SEND, FORWARD, " +
                        "LIST, PING, HELP) to this phone. Leave empty to disable commands.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                SmsField(
                    scheme = scheme,
                    value = owner,
                    onValueChange = { owner = it },
                    label = "Owner number",
                    placeholder = "Owner ka mobile number",
                    keyboardType = KeyboardType.Phone,
                )
            }
        }

        // ── Forwarding ───────────────────────────────────────────────────────
        MonoSectionLabel("Forwarding", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Forum,
                title = "SMS forwarding",
                subtitle = "Incoming SMS webhook / Telegram par bhejo (default OFF)",
                trailing = {
                    AuraSwitch(
                        checked = forwarding,
                        onCheckedChange = { enabled ->
                            forwarding = enabled
                            saveAll(showToast = false)
                        },
                    )
                },
            )
            MonoDivider()
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SmsField(
                    scheme = scheme,
                    value = webhook,
                    onValueChange = { webhook = it },
                    label = "Webhook URL",
                    placeholder = "https://your.server/sms",
                    keyboardType = KeyboardType.Uri,
                )
                SmsField(
                    scheme = scheme,
                    value = telegramToken,
                    onValueChange = { telegramToken = it },
                    label = "Telegram bot token",
                    placeholder = "Bot token (optional)",
                    keyboardType = KeyboardType.Password,
                    visualTransformation = if (tokenRevealed) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        IconButton(onClick = { tokenRevealed = !tokenRevealed }) {
                            Icon(
                                imageVector = if (tokenRevealed) {
                                    Icons.Filled.VisibilityOff
                                } else {
                                    Icons.Filled.Visibility
                                },
                                contentDescription = if (tokenRevealed) {
                                    "Hide token"
                                } else {
                                    "Show token"
                                },
                                tint = scheme.textSecondary,
                            )
                        }
                    },
                )
                SmsField(
                    scheme = scheme,
                    value = telegramChatId,
                    onValueChange = { telegramChatId = it },
                    label = "Telegram chat ID",
                    placeholder = "Chat ID (optional)",
                    keyboardType = KeyboardType.Text,
                )
                Text(
                    text = "OTP / verification-code SMS kabhi forward nahi hote.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }

        // ── Telegram commands ────────────────────────────────────────────────
        MonoSectionLabel("Telegram commands", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Forum,
                title = "Telegram commands",
                subtitle = "Bot ko STATUS / RING jaise commands bhejo, reply wahi chat me " +
                    "aayega (default OFF)",
                trailing = {
                    AuraSwitch(
                        checked = telegramCommands,
                        onCheckedChange = { enabled ->
                            telegramCommands = enabled
                            saveAll(showToast = false)
                            if (enabled &&
                                (telegramToken.isBlank() || telegramChatId.isBlank())
                            ) {
                                Toast.makeText(
                                    context,
                                    "Pehle upar bot token aur chat ID bhar ke Save karo",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        },
                    )
                },
            )
            MonoDivider()
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Upar wala bot token + chat ID hi use hoga. Sirf usi chat ID " +
                        "se aaye commands chalenge — dusri chat ke messages ignore " +
                        "honge, reply bhi nahi jayega. Chat ID numeric honi chahiye " +
                        "(apni private chat ki ID use karo, group ki nahi — group me " +
                        "har member command bhej sakta hai).",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Text(
                    text = "Polling on rehne se battery zyada lagegi — app bot ke " +
                        "messages ke liye lagatar online rehta hai.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }

        // ── Auto-reply ───────────────────────────────────────────────────────
        MonoSectionLabel("Auto-reply", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Notifications,
                title = "Keyword auto-reply",
                subtitle = "Keyword milne par automatic reply (default OFF, per-sender cooldown)",
                trailing = {
                    AuraSwitch(
                        checked = autoReply,
                        onCheckedChange = { enabled ->
                            autoReply = enabled
                            saveAll(showToast = false)
                        },
                    )
                },
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        // ── Save ─────────────────────────────────────────────────────────────
        Surface(
            onClick = { saveAll(showToast = true) },
            shape = Mono.ShapePill,
            color = scheme.textPrimary,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = if (savedTick > 0) "Saved — tap to save again" else "Save",
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = Color.Black,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            )
        }

        // ── Permissions ──────────────────────────────────────────────────────
        MonoSectionLabel("Permissions", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Security,
                title = "SMS permissions",
                subtitle = permissionStatus,
            )
            MonoDivider()
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Surface(
                    onClick = {
                        val activity = context.findActivity()
                        if (activity != null) {
                            runCatching { SmsPermissions.request(activity) }
                        } else {
                            Toast.makeText(
                                context,
                                "Permissions yahan se nahi maangi ja sakti",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    },
                    shape = Mono.ShapePill,
                    color = scheme.card,
                    border = BorderStroke(1.dp, scheme.divider),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Grant SMS permissions",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = scheme.textPrimary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        }

        // ── Commands help ────────────────────────────────────────────────────
        MonoSectionLabel("Owner commands", scheme)
        MonoCardGroup(scheme) {
            MonoRow(
                icon = Icons.Outlined.Person,
                title = "STATUS / PING / HELP",
                subtitle = "Battery, forwarding state aur command list",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Forum,
                title = "SEND number|text",
                subtitle = "Is phone se SMS bhejo, e.g. SEND 9876543210|hello",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "FORWARD ON / OFF · LIST 5",
                subtitle = "Forwarding toggle aur last received SMS",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "RING 30 · BANNER text · VIBRATE 2",
                subtitle = "Phone kho jaye to: full-volume ring, lock-screen notice, vibrate",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BLINK 3 · FLASHLIGHT ON/OFF",
                subtitle = "Torch blink ya on/off (bina argument = toggle)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BATTERY · TIME · STORAGE · NET",
                subtitle = "Battery %, phone ka time, free storage, network type",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "SILENT · NORMAL · VOLUME+ / VOLUME-",
                subtitle = "Ringer mode aur media volume control",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "OPEN WhatsApp",
                subtitle = "Naam se app kholo (installed apps ke label se match)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BACK · RECENT · SCROLL · SWIPE DOWN/LEFT/RIGHT",
                subtitle = "Navigation gestures — Aura accessibility service ON honi chahiye",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "TAP · DOUBLE TAP",
                subtitle = "Screen ke center par tap (accessibility service ON honi chahiye)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "HOME · NOTIFICATIONS · QUICKSETTINGS · LOCK",
                subtitle = "Navigation aur screen lock (accessibility service ON honi chahiye)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "WAKE · SAY text",
                subtitle = "Screen on karo, ya phone se zor se bulwao (Hindi/English)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "ALARM 07:30 label · TIMER 10",
                subtitle = "Clock app me alarm ya timer set karo",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "CALLBACK",
                subtitle = "Owner number ka dialer khulta hai — call phone se lagani hogi",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BRIGHTNESS 70 · DND ON/OFF",
                subtitle = "Brightness (modify-settings permission) aur Do Not Disturb (DND access)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "MUSIC PLAY/PAUSE/NEXT/PREV",
                subtitle = "Chal rahe music app ko control karo",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "YOUTUBE search · SEARCH text · NOTE text",
                subtitle = "YouTube/browser search kholo, ya note save karke notification dikhao",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "APPS · UPTIME · CHARGING · SIM",
                subtitle = "Installed apps, phone kab se on hai, charging state, SIM operator",
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
    }
}

/** One black-glass text field, matching the Mono card surfaces. */
@Composable
private fun SmsField(
    scheme: MonoScheme,
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    keyboardType: KeyboardType,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        trailingIcon = trailingIcon,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = scheme.chip,
            unfocusedContainerColor = scheme.chip,
            focusedBorderColor = scheme.textPrimary,
            unfocusedBorderColor = scheme.outline,
            focusedLabelColor = scheme.textSecondary,
            unfocusedLabelColor = scheme.textSecondary,
            focusedTextColor = scheme.textPrimary,
            unfocusedTextColor = scheme.textPrimary,
            cursorColor = scheme.textPrimary,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Unwraps the hosting Activity (needed for the runtime-permission request). */
private fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return ctx as? Activity
}
