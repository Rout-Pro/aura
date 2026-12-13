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
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Storefront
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
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.presentation.components.GlassIconWell

// ============================================================================
// AGENT MARKETPLACE (AURA 7.0) — browse agents by category, see exactly
// which permission scopes each one asks for, enable/disable with a
// confirmation that lists those scopes.
//
// Custom agents are PROFILES ONLY: a name, a description and chosen scopes.
// They do not run code, install anything, or execute on their own — that
// limit is stated in the UI wherever a custom profile is created or shown.
// State in via parameters, actions out via callbacks; empty by default.
// ============================================================================

@Composable
fun AgentMarketplaceScreen(
    state: AgentMarketplaceState = AgentMarketplaceState(),
    onBack: () -> Unit = {},
    onAgentToggle: (String, Boolean) -> Unit = { _, _ -> },
    onAddCustomAgent: (name: String, description: String, scopes: List<String>) -> Unit =
        { _, _, _ -> },
    modifier: Modifier = Modifier,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by remember { mutableStateOf<String?>(null) } // null = All
    var enableToConfirm by remember { mutableStateOf<MarketplaceAgent?>(null) }
    var showAddCustom by remember { mutableStateOf(false) }

    val categories = remember(state.agents) {
        state.agents.map { it.category }.distinct().sorted()
    }
    val visible = state.agents.filter { agent ->
        (category == null || agent.category == category) &&
            (query.isBlank() ||
                agent.name.contains(query.trim(), ignoreCase = true) ||
                agent.description.contains(query.trim(), ignoreCase = true))
    }

    AuraScreenScaffold(
        title = "Agent Marketplace",
        subtitle = "Agents you can enable, with their permissions up front.",
        onBack = onBack,
        modifier = modifier,
    ) {
        Spacer(Modifier.height(6.dp))
        AmbientSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = "Search agents",
        )
        if (categories.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AmbientChip(
                    label = "All",
                    selected = category == null,
                    onClick = { category = null },
                )
                categories.forEach { option ->
                    AmbientChip(
                        label = option,
                        selected = category == option,
                        onClick = { category = option },
                    )
                }
            }
        }

        AmbientSection("Agents") {
            Column {
                when {
                    state.agents.isEmpty() -> AmbientEmptyState(
                        icon = Icons.Outlined.Storefront,
                        title = "No agents available yet",
                        message = "Agents will appear here with their category " +
                            "and the exact permissions they ask for.",
                    )
                    visible.isEmpty() -> AmbientEmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = "No agents match",
                        message = "Try a different search or category.",
                    )
                    else -> visible.forEachIndexed { index, agent ->
                        if (index > 0) AmbientRowDivider()
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                GlassIconWell(
                                    icon = if (agent.isCustomProfile) {
                                        Icons.Outlined.PersonOutline
                                    } else {
                                        Icons.Outlined.SmartToy
                                    },
                                )
                                Spacer(Modifier.size(13.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AmbientTitle(agent.name)
                                    AmbientBody(agent.category, dim = true)
                                }
                                Spacer(Modifier.size(10.dp))
                                AuraSwitch(
                                    checked = agent.enabled,
                                    onCheckedChange = { enable ->
                                        if (enable && agent.permissionScopes.isNotEmpty()) {
                                            enableToConfirm = agent
                                        } else {
                                            onAgentToggle(agent.id, enable)
                                        }
                                    },
                                    showStateLabel = true,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            AmbientBody(agent.description)
                            if (agent.isCustomProfile) {
                                Spacer(Modifier.height(6.dp))
                                AmbientBody(
                                    "Custom profile only — it does not run code " +
                                        "or act on its own.",
                                    dim = true,
                                )
                            }
                            if (agent.permissionScopes.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlassIconWell(icon = Icons.Outlined.Shield)
                                    Spacer(Modifier.size(10.dp))
                                    AmbientBody("Permissions it asks for:", dim = true)
                                }
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    agent.permissionScopes.forEach { scope ->
                                        AmbientStatusPill(scope.uppercase(), AmbientTone.NEUTRAL)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AmbientSection("Custom Agent") {
            Column {
                AmbientBody(
                    "Create a custom agent profile: a name, what it is for, and " +
                        "the permissions you allow it. A profile is a saved " +
                        "configuration only — it cannot run code, install " +
                        "anything, or act without you.",
                )
                Spacer(Modifier.height(12.dp))
                GlassActionButton(
                    text = "Add custom agent profile",
                    icon = Icons.Outlined.Add,
                    onClick = { showAddCustom = true },
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(Modifier.height(28.dp))
    }

    enableToConfirm?.let { agent ->
        GlassDialog(
            title = "Enable ${agent.name}?",
            confirmText = "Enable",
            onConfirm = {
                enableToConfirm = null
                onAgentToggle(agent.id, true)
            },
            onDismiss = { enableToConfirm = null },
        ) {
            Column {
                AmbientBody("This agent will be allowed to:")
                Spacer(Modifier.height(8.dp))
                agent.permissionScopes.forEach { scope ->
                    AmbientBody("•  $scope")
                }
                Spacer(Modifier.height(8.dp))
                AmbientBody(
                    "You can disable it any time. Consequential actions still " +
                        "ask for your approval first.",
                    dim = true,
                )
            }
        }
    }

    if (showAddCustom) {
        AddCustomAgentDialog(
            availableScopes = state.availableScopes,
            onDismiss = { showAddCustom = false },
            onAdd = { name, description, scopes ->
                showAddCustom = false
                onAddCustomAgent(name, description, scopes)
            },
        )
    }
}

@Composable
private fun AddCustomAgentDialog(
    availableScopes: List<String>,
    onDismiss: () -> Unit,
    onAdd: (String, String, List<String>) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var selectedScopes by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showNameError by remember { mutableStateOf(false) }

    GlassDialog(
        title = "Custom agent profile",
        confirmText = "Save profile",
        onConfirm = {
            if (name.isBlank()) {
                showNameError = true
            } else {
                onAdd(name.trim(), description.trim(), selectedScopes.toList())
            }
        },
        onDismiss = onDismiss,
    ) {
        Column {
            AmbientBody(
                "A profile only — name, purpose and allowed permissions. " +
                    "It does not run code or act on its own.",
                dim = true,
            )
            Spacer(Modifier.height(14.dp))
            AmbientTextField(
                value = name,
                onValueChange = {
                    name = it
                    showNameError = false
                },
                placeholder = "Agent name",
            )
            if (showNameError) {
                Spacer(Modifier.height(6.dp))
                AmbientBody("Please give the profile a name first.")
            }
            Spacer(Modifier.height(10.dp))
            AmbientTextField(
                value = description,
                onValueChange = { description = it },
                placeholder = "What is this agent for?",
                singleLine = false,
                minLines = 2,
            )
            if (availableScopes.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                AmbientTitle("Allowed permissions")
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    availableScopes.forEach { scope ->
                        AmbientChip(
                            label = scope,
                            selected = scope in selectedScopes,
                            onClick = {
                                selectedScopes = if (scope in selectedScopes) {
                                    selectedScopes - scope
                                } else {
                                    selectedScopes + scope
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun AgentMarketplacePreview() {
    AgentMarketplaceScreen()
}
