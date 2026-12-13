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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.aura.aura_ui.sms.AutoReplyRule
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
    // Auto-reply rules: real SmsConfig rules the engine matches on.
    var rules by remember {
        mutableStateOf(runCatching { SmsConfig.rules().toList() }.getOrDefault(emptyList()))
    }
    var ruleKeyword by rememberSaveable { mutableStateOf("") }
    var ruleReply by rememberSaveable { mutableStateOf("") }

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
                    onValueChange = { owner = it; savedTick = 0 },
                    label = "Owner number",
                    placeholder = "Owner mobile number",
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
                subtitle = "Forward incoming SMS to a webhook / Telegram (default OFF)",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = forwarding,
                        onCheckedChange = { enabled ->
                            forwarding = enabled
                            // Only this toggle is saved — half-typed
                            // owner/token fields above are NOT persisted.
                            runCatching { SmsConfig.forwardingEnabled = enabled }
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
                    onValueChange = { webhook = it; savedTick = 0 },
                    label = "Webhook URL",
                    placeholder = "https://your.server/sms",
                    keyboardType = KeyboardType.Uri,
                )
                SmsField(
                    scheme = scheme,
                    value = telegramToken,
                    onValueChange = { telegramToken = it; savedTick = 0 },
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
                    onValueChange = { telegramChatId = it; savedTick = 0 },
                    label = "Telegram chat ID",
                    placeholder = "Chat ID (optional)",
                    keyboardType = KeyboardType.Text,
                )
                Text(
                    text = "OTP / verification-code messages are never forwarded.",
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
                subtitle = "Send commands like STATUS / RING to the bot; replies arrive " +
                    "in the same chat (default OFF)",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = telegramCommands,
                        onCheckedChange = { enabled ->
                            telegramCommands = enabled
                            // Only this toggle is saved; the token/chat-id
                            // fields persist only via the Save button.
                            runCatching {
                                SmsConfig.telegramCommandsEnabled = enabled
                                com.aura.aura_ui.sms.TelegramCommandService
                                    .syncState(context)
                            }
                            if (enabled &&
                                (runCatching { SmsConfig.telegramBotToken }.getOrDefault("")
                                    .isBlank() ||
                                    runCatching { SmsConfig.telegramChatId }
                                        .getOrDefault("").isBlank())
                            ) {
                                Toast.makeText(
                                    context,
                                    "Enter the bot token and chat ID above, then tap Save",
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
                    text = "The bot token and chat ID above are used. Only commands " +
                        "from that chat ID are accepted — messages from any other chat " +
                        "are ignored and never answered. The chat ID must be numeric " +
                        "(use your private chat ID, not a group — every group member " +
                        "could send commands).",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                Text(
                    text = "Polling uses extra battery — the app stays online " +
                        "continuously to receive bot messages.",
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
                subtitle = "Automatic reply when a keyword matches (default OFF, per-sender cooldown)",
                trailing = {
                    AuraSwitch(
                        showStateLabel = true,
                        checked = autoReply,
                        onCheckedChange = { enabled ->
                            autoReply = enabled
                            runCatching { SmsConfig.autoReplyEnabled = enabled }
                            if (enabled && rules.none { it.enabled }) {
                                Toast.makeText(
                                    context,
                                    "Add a keyword rule below — with no rules, nothing replies",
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
                    text = if (rules.isEmpty()) {
                        "No rules yet. A rule replies automatically when an " +
                            "incoming SMS contains its keyword (per-sender cooldown applies)."
                    } else {
                        "Rules the auto-reply engine matches, in order:"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
                rules.forEachIndexed { index, rule ->
                    MonoRow(
                        icon = Icons.Outlined.Forum,
                        title = "\"${rule.keyword}\"",
                        subtitle = rule.reply,
                        trailing = {
                            AuraSwitch(
                                showStateLabel = true,
                                checked = rule.enabled,
                                onCheckedChange = { enabled ->
                                    val updated = rules.mapIndexed { i, r ->
                                        if (i == index) r.copy(enabled = enabled) else r
                                    }
                                    rules = updated
                                    runCatching { SmsConfig.saveRules(updated) }
                                },
                            )
                        },
                    )
                    Surface(
                        onClick = {
                            val updated = rules.filterIndexed { i, _ -> i != index }
                            rules = updated
                            runCatching { SmsConfig.saveRules(updated) }
                        },
                        shape = Mono.ShapePill,
                        color = scheme.card,
                        border = BorderStroke(1.dp, scheme.divider),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "Delete rule \"${rule.keyword}\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.textPrimary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
                SmsField(
                    scheme = scheme,
                    value = ruleKeyword,
                    onValueChange = { ruleKeyword = it },
                    label = "Keyword",
                    placeholder = "e.g. price",
                    keyboardType = KeyboardType.Text,
                )
                SmsField(
                    scheme = scheme,
                    value = ruleReply,
                    onValueChange = { ruleReply = it },
                    label = "Reply text",
                    placeholder = "Automatic reply sent when the keyword matches",
                    keyboardType = KeyboardType.Text,
                )
                Surface(
                    onClick = {
                        if (ruleKeyword.isBlank() || ruleReply.isBlank()) {
                            Toast.makeText(
                                context,
                                "Keyword and reply dono chahiye",
                                Toast.LENGTH_SHORT,
                            ).show()
                        } else {
                            val updated = rules + AutoReplyRule(
                                keyword = ruleKeyword.trim(),
                                reply = ruleReply.trim(),
                                enabled = true,
                            )
                            rules = updated
                            val ok = runCatching { SmsConfig.saveRules(updated) }.isSuccess
                            if (ok) {
                                ruleKeyword = ""
                                ruleReply = ""
                                Toast.makeText(context, "Rule saved", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Rule save failed", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    shape = Mono.ShapePill,
                    color = scheme.textPrimary,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "Add rule",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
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
                                "Permissions cannot be requested from here",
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
                subtitle = "Battery, forwarding state and the command list",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Forum,
                title = "SEND number|text",
                subtitle = "Send an SMS from this phone, e.g. SEND 9876543210|hello",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "FORWARD ON / OFF · LIST 5",
                subtitle = "Forwarding toggle and the last received SMS",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "RING 30 · BANNER text · VIBRATE 2",
                subtitle = "If the phone is lost: full-volume ring, lock-screen notice, vibrate",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BLINK 3 · FLASHLIGHT ON/OFF",
                subtitle = "Blink the torch, or turn it on/off (no argument = toggle)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BATTERY · TIME · STORAGE · NET",
                subtitle = "Battery %, phone time, free storage, network type",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "SILENT · NORMAL · VOLUME+ / VOLUME-",
                subtitle = "Ringer mode and media volume control",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "OPEN WhatsApp",
                subtitle = "Open an app by name (matched against installed app labels)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BACK · RECENT · SCROLL · SWIPE DOWN/LEFT/RIGHT",
                subtitle = "Navigation gestures — the Iris accessibility service must be ON",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "TAP · DOUBLE TAP",
                subtitle = "Tap the centre of the screen (accessibility service must be ON)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "HOME · NOTIFICATIONS · QUICKSETTINGS · LOCK",
                subtitle = "Navigation and screen lock (accessibility service must be ON)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "WAKE · SAY text",
                subtitle = "Wake the screen, or make the phone speak aloud (Hindi/English)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "ALARM 07:30 label · TIMER 10",
                subtitle = "Set an alarm or timer in the Clock app",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "CALLBACK",
                subtitle = "Opens the dialer for the owner number — place the call on the phone",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "BRIGHTNESS 70 · DND ON/OFF",
                subtitle = "Brightness (modify-settings permission) and Do Not Disturb (DND access)",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "MUSIC PLAY/PAUSE/NEXT/PREV",
                subtitle = "Control the music app that is playing",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "YOUTUBE search · SEARCH text · NOTE text",
                subtitle = "Open a YouTube/browser search, or save a note and show a notification",
            )
            MonoDivider()
            MonoRow(
                icon = Icons.Outlined.Info,
                title = "APPS · UPTIME · CHARGING · SIM",
                subtitle = "Installed apps, phone uptime, charging state, SIM operator",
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
        shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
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
