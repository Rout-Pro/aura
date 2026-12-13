package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.presentation.components.GlassIconWell

// ============================================================================
// INTEGRATION HUB (AURA 7.0) — every integration with its real status,
// permissions, capabilities, last connection and last error.
//
// Honesty rule: an integration is only ever shown as CONNECTED when the
// coordinator passes that tested status in. Untested ones say UNTESTED and
// offer "Test connection" — the UI never claims something works before a
// test has actually run. Disconnect asks for confirmation first.
// ============================================================================

private fun statusLabel(status: IntegrationStatus): String = when (status) {
    IntegrationStatus.CONNECTED -> "CONNECTED"
    IntegrationStatus.NOT_CONNECTED -> "NOT CONNECTED"
    IntegrationStatus.ERROR -> "ERROR"
    IntegrationStatus.NOT_CONFIGURED -> "NOT CONFIGURED"
    IntegrationStatus.UNTESTED -> "UNTESTED"
}

private fun statusTone(status: IntegrationStatus): AmbientTone = when (status) {
    IntegrationStatus.CONNECTED -> AmbientTone.POSITIVE
    IntegrationStatus.ERROR -> AmbientTone.DANGER
    IntegrationStatus.NOT_CONFIGURED, IntegrationStatus.UNTESTED -> AmbientTone.WARNING
    IntegrationStatus.NOT_CONNECTED -> AmbientTone.NEUTRAL
}

@Composable
fun IntegrationHubScreen(
    state: IntegrationHubState = IntegrationHubState(),
    onBack: () -> Unit = {},
    onTestConnection: (String) -> Unit = {},
    onDisconnect: (String) -> Unit = {},
    onConnect: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var disconnectToConfirm by remember { mutableStateOf<IntegrationItem?>(null) }

    val visible = state.integrations.filter { integration ->
        query.isBlank() ||
            integration.name.contains(query.trim(), ignoreCase = true) ||
            integration.detail.contains(query.trim(), ignoreCase = true)
    }

    AuraScreenScaffold(
        title = "Integration Hub",
        subtitle = "Connected services, tested — never assumed working.",
        onBack = onBack,
        modifier = modifier,
    ) {
        Spacer(Modifier.height(6.dp))
        AmbientSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search integrations",
        )

        AmbientSection("Integrations") {
            Column {
                when {
                    state.integrations.isEmpty() -> AmbientEmptyState(
                        icon = Icons.Outlined.Extension,
                        title = "No integrations yet",
                        message = "Services you connect will appear here with " +
                            "their permissions, capabilities and tested status.",
                    )
                    visible.isEmpty() -> AmbientEmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = "No integrations match",
                        message = "Try a different search.",
                    )
                    else -> visible.forEachIndexed { index, integration ->
                        if (index > 0) AmbientRowDivider()
                        IntegrationCard(
                            integration = integration,
                            onTest = { onTestConnection(integration.id) },
                            onConnect = { onConnect(integration.id) },
                            onDisconnect = { disconnectToConfirm = integration },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(28.dp))
    }

    disconnectToConfirm?.let { integration ->
        GlassDialog(
            title = "Disconnect ${integration.name}?",
            confirmText = "Disconnect",
            confirmDanger = true,
            onConfirm = {
                disconnectToConfirm = null
                onDisconnect(integration.id)
            },
            onDismiss = { disconnectToConfirm = null },
        ) {
            AmbientBody(
                "Iris will lose access to this integration until you connect " +
                    "it again. Nothing already saved on this phone is deleted.",
            )
        }
    }
}

@Composable
private fun IntegrationCard(
    integration: IntegrationItem,
    onTest: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassIconWell(
                icon = Icons.Outlined.Extension,
                danger = integration.status == IntegrationStatus.ERROR,
            )
            Spacer(Modifier.size(13.dp))
            Column(modifier = Modifier.weight(1f)) {
                AmbientTitle(integration.name)
                AmbientBody(integration.detail, dim = true)
            }
            Spacer(Modifier.size(10.dp))
            AmbientStatusPill(
                label = statusLabel(integration.status),
                tone = statusTone(integration.status),
            )
        }

        Spacer(Modifier.height(10.dp))
        AmbientBody(
            when {
                integration.status == IntegrationStatus.UNTESTED ->
                    "Not tested yet — Iris cannot say this works until a test runs."
                integration.lastTestedLabel != null ->
                    "Last tested ${integration.lastTestedLabel}."
                integration.status == IntegrationStatus.CONNECTED ->
                    "Connected."
                else -> "Not connected."
            },
            dim = true,
        )
        integration.lastConnectionLabel?.let {
            AmbientBody("Last connection: $it", dim = true)
        }
        integration.errorLabel?.let { error ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconWell(icon = Icons.Outlined.ErrorOutline, danger = true)
                Spacer(Modifier.size(10.dp))
                AmbientBody(error, modifier = Modifier.weight(1f))
            }
        }

        if (integration.permissions.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconWell(icon = Icons.Outlined.Shield)
                Spacer(Modifier.size(10.dp))
                AmbientBody("Permissions:", dim = true)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                integration.permissions.forEach { permission ->
                    AmbientStatusPill(permission.uppercase(), AmbientTone.NEUTRAL)
                }
            }
        }

        if (integration.capabilities.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconWell(icon = Icons.Outlined.Speed)
                Spacer(Modifier.size(10.dp))
                AmbientBody("Capabilities:", dim = true)
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                integration.capabilities.forEach { capability ->
                    AmbientStatusPill(capability.uppercase(), AmbientTone.NEUTRAL)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        when (integration.status) {
            IntegrationStatus.NOT_CONFIGURED, IntegrationStatus.NOT_CONNECTED ->
                GlassActionButton(
                    text = "Connect",
                    onClick = onConnect,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            IntegrationStatus.UNTESTED, IntegrationStatus.ERROR -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassActionButton(
                        text = "Test connection",
                        onClick = onTest,
                        primary = true,
                        modifier = Modifier.weight(1f),
                    )
                    GlassActionButton(
                        text = "Disconnect",
                        icon = Icons.Outlined.LinkOff,
                        onClick = onDisconnect,
                        danger = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            IntegrationStatus.CONNECTED -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassActionButton(
                        text = "Test again",
                        onClick = onTest,
                        modifier = Modifier.weight(1f),
                    )
                    GlassActionButton(
                        text = "Disconnect",
                        icon = Icons.Outlined.LinkOff,
                        onClick = onDisconnect,
                        danger = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun IntegrationHubPreview() {
    IntegrationHubScreen()
}
