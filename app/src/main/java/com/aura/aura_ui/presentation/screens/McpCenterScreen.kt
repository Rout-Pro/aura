package com.aura.aura_ui.presentation.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.presentation.components.GlassDivider
import com.aura.aura_ui.presentation.components.GlassIconWell
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.components.CharcoalCard
import com.aura.aura_ui.data.preferences.DeveloperModeStore
import com.aura.aura_ui.mcp.McpConnectionRegistry
import com.aura.aura_ui.mcp.McpHealthRegistry
import com.aura.aura_ui.mcpguide.McpGuideCard
import com.aura.aura_ui.ui.theme.Capsule
import com.aura.aura_ui.ui.theme.CapsuleScheme
import com.aura.mcp.McpServerHealth
import java.text.DateFormat
import java.util.Date

/**
 * The MCP Center — one screen with everything related to the on-device MCP
 * server, in the frosted liquid-glass system (v5/v6): glass cards with
 * hairline borders and specular top edge, pill actions, glass dialogs.
 *
 *   1. Status banner: the page's strong-glass hero card — same treatment
 *      (accent circle, eyebrow + bold title) as the Agent hub's Brain card —
 *      state mirrors [McpServerHealth].
 *   2. Server card: pairing steps while listening, plain explanation while
 *      stopped, the crash reason when crashed.
 *   3. Actions: Start (primary) / Stop (danger) + Restart (glass).
 *   4. Keep-Alive toggle in its own row.
 *   5. Connected Clients section: live list of sessions with a per-row
 *      Disconnect action. Empty state when nothing is connected.
 *   6. Developer mode toggle — reveals the `aura-adb` notes. Disclosure only;
 *      the tool is armed on the computer running the daemon, not here.
 *   7. Sub-rows for Trusted Devices, Restricted Apps, Activity Log, Retention.
 *
 * Back navigation lives in the shell's capsule strip, so [onNavigateBack] is
 * accepted for call-site compatibility but not rendered here.
 */
@Composable
fun McpCenterScreen(
    onNavigateBack: () -> Unit,
    onOpenActivityLog: () -> Unit,
    onOpenRetention: () -> Unit,
    onOpenTrustedDevices: () -> Unit,
    onOpenRestrictedApps: () -> Unit,
) {
    val context = LocalContext.current
    val cs = Capsule.scheme()
    val health by McpHealthRegistry.health.collectAsStateWithLifecycle()
    val clients by McpConnectionRegistry.clients.collectAsStateWithLifecycle()
    val webRtcApprovalRequest by McpHealthRegistry.webRtcApprovalRequest.collectAsStateWithLifecycle()

    remember(context) { DeveloperModeStore.hydrate(context) }
    val developerMode by DeveloperModeStore.enabled.collectAsStateWithLifecycle()

    val servicePrefs = remember {
        context.getSharedPreferences("aura_prefs", android.content.Context.MODE_PRIVATE)
    }
    var keepAlive by remember {
        mutableStateOf(servicePrefs.getBoolean("keep_alive_background", false))
    }

    AuraScreenScaffold(title = "MCP", subtitle = "The on-device tool server.") {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {

            webRtcApprovalRequest?.let { request ->
                val origin = listOfNotNull(
                    request.host?.takeIf { it.isNotBlank() },
                    request.platform?.takeIf { it.isNotBlank() },
                ).joinToString("  ·  ")
                GlassDialog(
                    title = "Approve this computer?",
                    confirmText = "Approve",
                    dismissText = "Deny",
                    onConfirm = { request.onApprove() },
                    onDismiss = { request.onDeny() },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "${request.clientName} v${request.version} wants to see and control this phone from your computer.",
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                            color = LiquidGlass.InkDim,
                        )
                        // Verification code in its own glass well — the one
                        // thing the user must compare, so it gets the stage.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidGlass(LiquidGlass.ShapeWell, strong = true)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                request.verificationCode.chunked(3).joinToString(" "),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 2.sp,
                                ),
                                color = LiquidGlass.Ink,
                            )
                        }
                        Text(
                            "Your computer shows a code too. Approve only if both codes match. If they differ, someone may be intercepting the connection: tap Deny.",
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = LiquidGlass.InkDim,
                        )
                        if (origin.isNotBlank()) {
                            Text(
                                origin,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = LiquidGlass.InkFaint,
                            )
                        }
                        Text(
                            "Approve only if you started this connection. It will be remembered and can reconnect silently until you revoke it in Trusted Devices.",
                            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                            color = LiquidGlass.InkFaint,
                        )
                    }
                }
            }

            StatusBanner(health, cs, remember(health) { McpHealthRegistry.hasLanAddress(context) })

            // v18: one honest "where am I stuck?" diagnosis + checklist.
            McpGuideCard(
                health = health,
                hasLanAddress = remember(health) { McpHealthRegistry.hasLanAddress(context) },
                connectedClients = clients.size,
            )

            ServerCard(
                health = health,
                cs = cs,
                // Stopped health carries no addresses, so ask the registry directly —
                // the Wi-Fi warning must show before Start, not only after. Recomputed
                // whenever health changes; while Listening the transport's own
                // reachableAddresses are authoritative and this is unused.
                hasLanAddress = remember(health) { McpHealthRegistry.hasLanAddress(context) },
                onStartWebRtc = { McpHealthRegistry.requestStartWebRtc(context) },
                onStop = { McpHealthRegistry.requestStop(context) },
                onRestart = { McpHealthRegistry.requestRestart(context) },
                onNewPin = { McpHealthRegistry.requestNewPin(context) },
            )

            KeepAliveCard(
                enabled = keepAlive,
                onToggle = { v ->
                    keepAlive = v
                    servicePrefs.edit().putBoolean("keep_alive_background", v).apply()
                },
            )

            ConnectedClientsSection(
                clients = clients,
                onDisconnect = { key -> McpConnectionRegistry.requestDisconnect(context, key) },
            )

            SectionHeader("Developer")
            DeveloperModeCard(
                enabled = developerMode,
                onToggle = { v -> DeveloperModeStore.setEnabled(context, v) },
            )
            AnimatedVisibility(visible = developerMode) {
                AdbToolCard(cs)
            }

            SectionHeader("More")
            Surface(
                shape = LiquidGlass.ShapeCard,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth().liquidGlass(LiquidGlass.ShapeCard),
            ) {
                Column {
                    NavRow(
                        icon = Icons.Filled.Security,
                        title = "Trusted Devices",
                        subtitle = "Computers allowed to connect — revoke access.",
                        onClick = onOpenTrustedDevices,
                    )
                    GlassDivider()
                    NavRow(
                        icon = Icons.Filled.Block,
                        title = "Restricted Apps",
                        subtitle = "Apps Iris declines to act in — banking, payments, auth.",
                        onClick = onOpenRestrictedApps,
                    )
                    GlassDivider()
                    NavRow(
                        icon = Icons.Filled.History,
                        title = "Activity Log",
                        subtitle = "Tool calls, connections, screenshots.",
                        onClick = onOpenActivityLog,
                    )
                    GlassDivider()
                    NavRow(
                        icon = Icons.Filled.Schedule,
                        title = "Log Retention",
                        subtitle = "How long to keep session logs.",
                        onClick = onOpenRetention,
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

// ── Status banner ─────────────────────────────────────────────────────────

/**
 * The MCP page's strong-glass hero card — the SAME focal-object treatment as
 * the Agent hub's Brain ("Model & provider") card: 40dp accent circle icon,
 * eyebrow + bold title, dim description. State reads at a glance: green live
 * dot while listening, a small spinner while starting, red icon well when
 * crashed.
 */
@Composable
private fun StatusBanner(health: McpServerHealth, cs: CapsuleScheme, hasLanAddress: Boolean) {
    val (icon, label, sub) = when (health) {
        is McpServerHealth.Listening -> StatusSpec(
            Icons.Filled.Bolt,
            "Running",
            // Honest: listening alone does not mean reachable — without a LAN
            // address no computer can connect, whatever the socket says.
            if (hasLanAddress) "Your AI app can connect now."
            else "Listening, but no Wi-Fi / local network — a computer can't reach this phone yet.",
        )
        McpServerHealth.Starting -> StatusSpec(
            Icons.Filled.Schedule,
            "Starting…", "Getting ready — this takes a second.",
        )
        McpServerHealth.Stopped -> StatusSpec(
            Icons.Filled.Stop,
            "Stopped", "AI apps on your computer can't reach this phone.",
        )
        is McpServerHealth.Crashed -> StatusSpec(
            Icons.Filled.Warning,
            "Crashed", health.reason.take(80),
        )
    }
    val crashed = health is McpServerHealth.Crashed
    CharcoalCard(cs = cs) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (crashed) LiquidGlass.DangerSoft else cs.accent)
                        .border(
                            1.dp,
                            if (crashed) LiquidGlass.DangerStroke else Color.Transparent,
                            CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (crashed) LiquidGlass.Danger else cs.onAccent,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Spacer(Modifier.size(13.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "THE SERVER",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.8.sp,
                        ),
                        color = LiquidGlass.InkFaint,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = cs.onChar,
                        maxLines = 1,
                    )
                }
                when (health) {
                    is McpServerHealth.Listening -> Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(LiquidGlass.AccentGreen),
                    )
                    McpServerHealth.Starting -> CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        color = LiquidGlass.InkDim,
                        trackColor = LiquidGlass.FillStrong,
                        strokeWidth = 2.dp,
                    )
                    else -> Unit
                }
            }
            Spacer(Modifier.height(11.dp))
            Text(
                sub,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = if (crashed) LiquidGlass.Danger else cs.onCharDim,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private data class StatusSpec(
    val icon: ImageVector,
    val label: String,
    val sub: String,
)

// ── Server card ───────────────────────────────────────────────────────────

@Composable
private fun ServerCard(
    health: McpServerHealth,
    cs: CapsuleScheme,
    hasLanAddress: Boolean,
    onStartWebRtc: () -> Unit,
    onStop: () -> Unit,
    onRestart: () -> Unit,
    onNewPin: () -> Unit,
) {
    val isListening = health is McpServerHealth.Listening
    val isStarting = health is McpServerHealth.Starting

    Surface(
        shape = LiquidGlass.ShapeCard,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().liquidGlass(LiquidGlass.ShapeCard),
    ) {
        Column(
            Modifier.padding(horizontal = 18.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {

            if (health is McpServerHealth.Listening) {
                val address = health.reachableAddresses.firstOrNull()
                val pin = health.webRtcPin?.takeIf { it.isNotBlank() }

                // No LAN address = pairing cannot work at all, so the warning goes
                // above the steps, not buried under them.
                if (address == null) {
                    ErrorNote(
                        "No Wi-Fi / local network: this phone has no local address, so your " +
                            "computer can't reach it and pairing won't work yet. Connect this " +
                            "phone to Wi-Fi (or turn on its hotspot and join it from your " +
                            "computer), then come back — the steps below will work once " +
                            "both are on the same network.",
                    )
                }

                StepText(
                    "Connect an AI app on your computer — Claude Desktop, Claude Code, " +
                        "Cursor or VS Code — so it can see and control this phone. " +
                        "Do these steps on your computer. Tap any box below to copy it.",
                    cs,
                )
                StepText(
                    "Done this before on this computer? Every step below is one-time. " +
                        "Just open your AI app and it reconnects by itself.",
                    cs,
                )

                if (address != null) {
                    DetailRow(Icons.Filled.Lan, "This phone", health.reachableAddresses.joinToString("  ·  "), mono = true)
                    Text(
                        "Your computer must be on the same Wi-Fi as this phone (or on its hotspot). " +
                            "Nothing is reachable from the internet. For access from elsewhere, " +
                            "install Tailscale on both devices.",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                        color = cs.sub,
                    )
                }

                Spacer(Modifier.height(8.dp))
                StepLabel("STEP 1 · INSTALL THE CONNECTOR (ONE TIME)", cs)
                StepText(
                    "You need Node.js 18 or newer — download it free from nodejs.org. " +
                        "Then open a terminal (Windows: PowerShell · Mac: Terminal) and run:",
                    cs,
                )
                CopyableCode(
                    text = "npm install -g aura-mcp-connect@latest",
                    clipLabel = "Iris Install Command",
                    cs = cs,
                )
                StepText("It takes about a minute — it downloads around 50 MB.", cs)

                Spacer(Modifier.height(8.dp))
                StepLabel("STEP 2 · PAIR THIS PHONE (ONE TIME)", cs)
                // Why the approve step lives here: the "Approve this computer?" dialog opens
                // during `aura-mcp pair`, and `pairPhone` (aura-mcp-connect/src/pair.js) saves
                // the pairing only after the phone approves.
                StepText(
                    "In the same terminal, run this. The number is your pairing code. " +
                        "This phone then asks \"Approve this computer?\" and shows a code — " +
                        "tap Approve only if your computer shows the same code.",
                    cs,
                )
                PairingCodeBlock(pin = pin, onNewPin = onNewPin)
                if (pin == null) {
                    // Never offer a copyable `aura-mcp pair ` with nothing after it.
                    ErrorNote(
                        "No pairing code right now, so there's no pair command to copy. " +
                            "Tap New Code above to make one — if that doesn't help, tap Restart.",
                    )
                } else {
                    CopyableCode(
                        text = "aura-mcp pair $pin",
                        clipLabel = "Iris Pair Command",
                        cs = cs,
                        caption = if (address != null) {
                            "The code works once and changes after each pairing"
                        } else {
                            "Won't work until this phone is on Wi-Fi / a local network — copying is off until then"
                        },
                        enabled = address != null,
                    )
                    if (address != null) {
                        CopyableCode(
                            text = "aura-mcp pair $pin --host=$address",
                            clipLabel = "Iris Pair Command",
                            cs = cs,
                            caption = "If your computer can't find the phone, name its address",
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                StepLabel("STEP 3 · ADD Iris TO YOUR AI APP (ONE TIME)", cs)
                StepText(
                    "Open your AI app's MCP settings and paste this in " +
                        "(Claude Desktop: Settings → Developer → Edit Config). " +
                        "Several apps can use this phone at the same time.",
                    cs,
                )
                val config = """
{
  "mcpServers": {
    "aura": { "command": "aura-mcp", "args": [] }
  }
}
                """.trimIndent()
                CopyableCode(
                    text = config,
                    clipLabel = "Iris MCP Config",
                    cs = cs,
                )
                StepText(
                    "Windows: if Iris doesn't show up in your app, change the aura line to " +
                        "\"command\": \"cmd\", \"args\": [\"/c\", \"aura-mcp\"]",
                    cs,
                )
                // The URL route only works while a daemon is up, and nothing restarts
                // it after a reboot — so it's the advanced option, said plainly.
                CopyableCode(
                    text = "http://127.0.0.1:4816/mcp",
                    clipLabel = "Iris Daemon URL",
                    cs = cs,
                    caption = "Advanced — connect by URL instead. Only works while " +
                        "`aura-mcp daemon` is running in a terminal; start it again " +
                        "after restarting your computer.",
                )

                Spacer(Modifier.height(8.dp))
                StepLabel("STEP 4 · CHECK IT WORKS", cs)
                StepText(
                    "Restart your AI app and ask it: \"What's on my phone screen?\" " +
                        "Your computer then appears under Connected below.",
                    cs,
                )
            } else if (health is McpServerHealth.Crashed) {
                ErrorNote(health.reason)
                Text(
                    "Tap Restart to try again. If it keeps crashing, check the Activity Log for the cause.",
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = cs.sub,
                )
            } else {
                // Warn before Start, not after: with no local address the server can
                // run but no computer can ever reach it to pair.
                if (health is McpServerHealth.Stopped && !hasLanAddress) {
                    ErrorNote(
                        "No Wi-Fi / local network: this phone has no local address, so a " +
                            "computer can't reach it to pair. Connect this phone to Wi-Fi " +
                            "(or turn on its hotspot and join it from your computer) first.",
                    )
                }
                Text(
                    when (health) {
                        McpServerHealth.Starting -> "The server is binding to its port. This usually takes under a second."
                        McpServerHealth.Stopped ->
                            "This lets an AI app on your computer — like Claude or Cursor — " +
                                "see and control this phone. Nothing can connect while it's off.\n\n" +
                                "Tap Start server to get a pairing code and step-by-step setup."
                        else -> ""
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = LiquidGlass.InkDim,
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                when {
                    isListening -> GlassActionButton(
                        text = "Stop server",
                        icon = Icons.Filled.Stop,
                        danger = true,
                        onClick = onStop,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    isStarting -> GlassActionButton(
                        text = "Starting…",
                        icon = Icons.Filled.Schedule,
                        primary = true,
                        enabled = false,
                        onClick = {},
                        modifier = Modifier.fillMaxWidth(),
                    )
                    else -> GlassActionButton(
                        text = "Start server",
                        icon = Icons.Filled.Bolt,
                        primary = true,
                        onClick = onStartWebRtc,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                GlassActionButton(
                    text = "Restart",
                    icon = Icons.Filled.Refresh,
                    enabled = !isStarting,
                    onClick = onRestart,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/** Eyebrow step label — same treatment as Provider Settings' EyebrowLabel. */
@Composable
private fun StepLabel(text: String, cs: CapsuleScheme) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 10.sp,
            letterSpacing = 1.5.sp,
            fontWeight = FontWeight.ExtraBold,
        ),
        color = LiquidGlass.InkFaint,
    )
}

/** Plain-language body text under a [StepLabel]. */
@Composable
private fun StepText(text: String, cs: CapsuleScheme) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
        color = cs.sub,
    )
}

/** Error state: red-tinted glass well with a warning icon, never bare red text. */
@Composable
private fun ErrorNote(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(LiquidGlass.ShapeWell)
            .background(LiquidGlass.DangerSoft)
            .border(1.dp, LiquidGlass.DangerStroke, LiquidGlass.ShapeWell)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Filled.Warning,
            contentDescription = null,
            tint = LiquidGlass.Danger,
            modifier = Modifier.size(18.dp).padding(top = 1.dp),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = LiquidGlass.Ink,
            modifier = Modifier.weight(1f),
        )
    }
}

/**
 * The pairing code on its own stage: large mono digits in a strong-glass well (same
 * treatment as the approval dialog's verification code), with explicit Copy and
 * New Code buttons under it. New Code rotates the real PIN in the transport — the
 * caption says plainly that a pair command copied earlier stops working, because
 * that is exactly what rotation does. With no [pin] there is nothing to copy, so
 * only New Code (the recovery) is offered.
 */
@Composable
private fun PairingCodeBlock(pin: String?, onNewPin: () -> Unit) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "PAIRING CODE",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 1.5.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = LiquidGlass.InkFaint,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlass(LiquidGlass.ShapeWell, strong = true)
                .padding(horizontal = 16.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                pin?.chunked(3)?.joinToString(" ") ?: "— — —",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 3.sp,
                ),
                color = if (pin != null) LiquidGlass.Ink else LiquidGlass.InkFaint,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (pin != null) {
                GlassActionButton(
                    text = "Copy code",
                    icon = Icons.Filled.ContentCopy,
                    onClick = {
                        copyToClipboard(context, "Iris Pairing Code", pin)
                        android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            GlassActionButton(
                text = "New Code",
                icon = Icons.Filled.Refresh,
                onClick = onNewPin,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "New Code makes a fresh code — any pair command you copied earlier will " +
                "stop working, so copy the new one after tapping it.",
            style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
            color = LiquidGlass.InkFaint,
        )
    }
}

/** Tap-to-copy monospace block in a glass well with a hairline border. */
@Composable
private fun CopyableCode(
    text: String,
    clipLabel: String,
    cs: CapsuleScheme,
    caption: String? = null,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    val interaction = remember { MutableInteractionSource() }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (caption != null) {
            Text(
                caption,
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 16.sp),
                color = LiquidGlass.InkFaint,
            )
        }
        Surface(
            color = Color.Transparent,
            shape = LiquidGlass.ShapeWell,
            modifier = Modifier
                .fillMaxWidth()
                .auraPressScale(interaction, pressedScale = 0.985f)
                .liquidGlass(LiquidGlass.ShapeWell, strong = true)
                .clickable(interactionSource = interaction, indication = null, enabled = enabled) {
                    copyToClipboard(context, clipLabel, text)
                    android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                    ),
                    color = if (enabled) cs.ink else LiquidGlass.InkFaint,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = if (enabled) "Copy" else "Copy unavailable",
                    modifier = Modifier.size(15.dp),
                    tint = LiquidGlass.InkFaint,
                )
            }
        }
    }
}

@Composable
private fun DetailRow(icon: ImageVector, label: String, value: String, mono: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Icon(
            icon,
            null,
            modifier = Modifier.size(17.dp),
            tint = LiquidGlass.InkFaint,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = LiquidGlass.InkFaint,
            modifier = Modifier.width(84.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = if (mono) FontFamily.Monospace else null,
            fontSize = if (mono) 12.sp else MaterialTheme.typography.bodyMedium.fontSize,
            color = LiquidGlass.Ink,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun copyToClipboard(context: android.content.Context, label: String, text: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(label, text))
}

// ── Toggle cards ──────────────────────────────────────────────────────────

/**
 * One glass toggle card in the MonoRow language: 40dp icon well, bold 15sp
 * title, dim subtitle, AuraSwitch with ON/OFF pill.
 */
@Composable
private fun GlassToggleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Surface(
        shape = LiquidGlass.ShapeCard,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().liquidGlass(LiquidGlass.ShapeCard),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            GlassIconWell(icon)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = LiquidGlass.InkDim,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            AuraSwitch(checked = enabled, onCheckedChange = onToggle, showStateLabel = true)
        }
    }
}

@Composable
private fun KeepAliveCard(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    GlassToggleCard(
        icon = Icons.Filled.Bolt,
        title = "Keep Alive",
        subtitle = if (enabled) "Stays connected when you leave the Iris app."
        else "Turn on to stay connected when you leave the Iris app.",
        enabled = enabled,
        onToggle = onToggle,
    )
}

/**
 * Reveals developer-facing documentation. Named honestly in the subtitle: this
 * shows information, it does not grant a capability. See [DeveloperModeStore].
 */
@Composable
private fun DeveloperModeCard(enabled: Boolean, onToggle: (Boolean) -> Unit) {
    GlassToggleCard(
        icon = Icons.Filled.DeveloperMode,
        title = "Developer mode",
        subtitle = if (enabled) "Showing developer tools and setup notes."
        else "Show developer tools and setup notes.",
        enabled = enabled,
        onToggle = onToggle,
    )
}

/**
 * Explains `aura-adb`. The copy is careful to put the enable switch where it
 * actually lives — on the computer running the daemon — because this phone has
 * no part in the call path and cannot gate it.
 */
@Composable
private fun AdbToolCard(cs: CapsuleScheme) {
    Surface(
        shape = LiquidGlass.ShapeCard,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().liquidGlass(LiquidGlass.ShapeCard),
    ) {
        Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                GlassIconWell(Icons.Filled.Terminal)
                Text(
                    "Run ADB commands over MCP",
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "The aura-mcp-connect daemon can expose one extra tool, aura-adb, " +
                    "to any MCP client connected to it. Your assistant can then " +
                    "install APKs, pull logcat, or run shell commands while you work.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = LiquidGlass.InkDim,
            )
            Spacer(Modifier.height(12.dp))
            // Shell-neutral on purpose: `VAR=1 cmd` is bash-only and fails when
            // pasted into PowerShell or cmd, which is where most people will
            // paste it. The flag form works identically in every shell.
            CopyableCode(
                text = "aura-mcp daemon --enable-adb",
                clipLabel = "aura-adb",
                cs = cs,
                caption = "Run this on your computer (any shell)",
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "To arm it every time your editor starts Iris instead, add this " +
                    "to that client's MCP config for the aura server:",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = LiquidGlass.InkDim,
            )
            Spacer(Modifier.height(8.dp))
            CopyableCode(
                text = "\"env\": { \"AURA_MCP_ENABLE_ADB\": \"1\" }",
                clipLabel = "aura-adb env",
                cs = cs,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Needs aura-mcp-connect 0.9.0 or newer — run npm install -g " +
                    "aura-mcp-connect@latest first. An already-running daemon " +
                    "can't be armed, so stop it before starting the new one.\n\n" +
                    "Runs on your computer, not this phone. It uses your computer's own " +
                    "adb against a device already paired there over USB or Wireless " +
                    "debugging — separate from Iris's PIN pairing. Because the phone " +
                    "is not in that path, this switch only shows these notes; the " +
                    "tool is armed on the computer.",
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                color = LiquidGlass.InkDim,
            )
        }
    }
}

// ── Connected clients ─────────────────────────────────────────────────────

@Composable
private fun ConnectedClientsSection(
    clients: List<McpConnectionRegistry.Client>,
    onDisconnect: (String) -> Unit,
) {
    SectionHeader("Connected · ${clients.size}")
    Surface(
        shape = LiquidGlass.ShapeCard,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().liquidGlass(LiquidGlass.ShapeCard),
    ) {
        if (clients.isEmpty()) {
            // Empty state: quiet icon well + two-line explanation, same row
            // rhythm as a connected client so the card doesn't jump in size.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) {
                GlassIconWell(Icons.Filled.Computer, tint = LiquidGlass.InkFaint)
                Column(Modifier.weight(1f)) {
                    Text(
                        "Nothing connected yet",
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        color = LiquidGlass.Ink,
                    )
                    Text(
                        "When your AI app connects, it shows up here with the " +
                            "computer's name — you can disconnect it anytime.",
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                        color = LiquidGlass.InkDim,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
        } else {
            Column {
                clients.forEachIndexed { i, c ->
                    ClientRow(c, onDisconnect)
                    if (i < clients.lastIndex) {
                        GlassDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun ClientRow(
    client: McpConnectionRegistry.Client,
    onDisconnect: (String) -> Unit,
) {
    var confirm by remember(client.sessionKey) { mutableStateOf(false) }
    val df = remember { DateFormat.getTimeInstance(DateFormat.SHORT) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        // Icon well with a green live dot — connected means healthy, same
        // green as the status banner and the ON switch track.
        Box {
            GlassIconWell(Icons.Filled.Computer)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(LiquidGlass.AccentGreen)
                    .border(1.5.dp, LiquidGlass.Bg, CircleShape),
            )
        }
        Column(Modifier.weight(1f)) {
            // Who: the client's reported name + version.
            Text(
                buildString {
                    append(client.agentLabel)
                    client.clientVersion?.takeIf { it.isNotBlank() }?.let { append("  ·  v$it") }
                },
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = LiquidGlass.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Where: host machine + OS.
            val origin = listOfNotNull(
                client.host?.takeIf { it.isNotBlank() },
                client.platform?.takeIf { it.isNotBlank() },
            ).joinToString("  ·  ")
            if (origin.isNotBlank()) {
                Text(
                    origin,
                    style = MaterialTheme.typography.bodySmall,
                    color = LiquidGlass.InkDim,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            // How + when + which: transport, connect time, stable client id.
            Text(
                buildString {
                    append(client.transport)
                    append("  ·  since ")
                    append(df.format(Date(client.connectedAtMillis)))
                    append("  ·  id ")
                    append(client.tokenId)
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                fontFamily = FontFamily.Monospace,
                color = LiquidGlass.InkFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        // Compact danger pill — same glass language, sized to the row.
        val disconnectInteraction = remember { MutableInteractionSource() }
        Surface(
            onClick = { confirm = true },
            shape = LiquidGlass.ShapePill,
            color = Color.Transparent,
            interactionSource = disconnectInteraction,
            modifier = Modifier
                .clip(LiquidGlass.ShapePill)
                .background(LiquidGlass.DangerSoft)
                .border(1.dp, LiquidGlass.DangerStroke, LiquidGlass.ShapePill)
                .auraPressScale(disconnectInteraction, pressedScale = 0.95f),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.LinkOff,
                    contentDescription = null,
                    tint = LiquidGlass.Danger,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    "Disconnect",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = LiquidGlass.Danger,
                    maxLines = 1,
                )
            }
        }
    }

    if (confirm) {
        GlassDialog(
            title = "Disconnect ${client.agentLabel}?",
            confirmText = "Disconnect",
            confirmDanger = true,
            onConfirm = {
                confirm = false
                onDisconnect(client.sessionKey)
            },
            onDismiss = { confirm = false },
        ) {
            Text(
                "Closes this client's session and stops the server. " +
                    "Tap Start server to accept connections again — a previously " +
                    "trusted client reconnects automatically.",
                style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                color = LiquidGlass.InkDim,
            )
        }
    }
}

// ── Section header + nav row ──────────────────────────────────────────────

/** Same label language as MonoSectionLabel: 11sp extra-bold, tracked, faint. */
@Composable
private fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.padding(start = 4.dp, top = 8.dp),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.5.sp,
        ),
        color = LiquidGlass.InkFaint,
    )
}

/** Nav row matching MonoRow exactly: icon well, bold title, dim subtitle, chevron. */
@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        color = Color.Transparent,
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .auraPressScale(interaction, pressedScale = 0.985f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            GlassIconWell(icon)
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = LiquidGlass.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 17.sp),
                    color = LiquidGlass.InkDim,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = LiquidGlass.InkFaint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
