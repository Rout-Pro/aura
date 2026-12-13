package com.aura.aura_ui.marketplace

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.AuraSwitch
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import com.aura.aura_ui.mcp.bridge.CustomEndpointStore
import com.aura.aura_ui.mcp.bridge.ProviderKeyStore
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import com.aura.aura_ui.sms.SmsConfig
import com.aura.aura_ui.voice.ElevenLabsSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ============================================================================
// AURA 7.0 marketplace UI — same liquid-glass language as the rest of AURA,
// professional English, nothing oversized. One hub screen with sections:
// Agents · Integrations · Templates · Routines · Activity.
//
// Honesty in the UI: limits are stated on screen, integration status comes
// from IntegrationHub (never Working without a recorded test), and actions
// whose engine wiring is the coordinator's job are explicit callbacks —
// when a callback is absent the UI says so instead of faking a result.
// ============================================================================

private enum class MarketSection(val label: String) {
    Agents("Agents"), Integrations("Integrations"), Templates("Templates"),
    Routines("Routines"), Activity("Activity"),
}

/**
 * Hub entry point for navigation wiring.
 *
 * [onTestIntegration] runs a REAL connection test for the integration and
 * reports (success, detail); the result is recorded via
 * [IntegrationHub.recordTest]. When null, no test button is offered and
 * statuses honestly stay Untested.
 * [onRunRoutine] starts a real routine run; when null, routines can be
 * configured/paused but not run from here, and the UI says so.
 */
@Composable
fun MarketplaceScreen(
    onBack: () -> Unit,
    onTestIntegration: ((IntegrationDef, (Boolean, String) -> Unit) -> Unit)? = null,
    onRunRoutine: ((AutomationRoutineDef) -> Unit)? = null,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { MarketplaceStore.hydrate(context) }
    }
    var section by remember { mutableStateOf(MarketSection.Agents) }

    AuraScreenScaffold(
        title = "Agent Marketplace",
        subtitle = "Iris 7.0 — agents, integrations, templates and routines.",
        onBack = onBack,
        scrollable = false,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MarketSection.entries.forEach { entry ->
                MarketChip(entry.label, selected = section == entry) { section = entry }
            }
        }
        Spacer(Modifier.height(12.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (section) {
                MarketSection.Agents -> agentsSection()
                MarketSection.Integrations -> integrationsSection(onTestIntegration)
                MarketSection.Templates -> templatesSection()
                MarketSection.Routines -> routinesSection(onRunRoutine)
                MarketSection.Activity -> activitySection()
            }
            item { Spacer(Modifier.height(28.dp)) }
        }
    }
}

// ── Agents ───────────────────────────────────────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.agentsSection() {
    item {
        MarketCard {
            MarketTitle("Internal catalog")
            MarketBody(MarketplaceLimits.INTERNAL_ONLY)
            Spacer(Modifier.height(6.dp))
            MarketBody(MarketplaceLimits.CUSTOM_AGENT_PROFILE_ONLY, dim = true)
            Spacer(Modifier.height(6.dp))
            MarketBody(
                "Enable switches only save the profile and its scopes on this " +
                    "phone. No agent starts running by itself — work happens " +
                    "when you ask Iris in chat.",
                dim = true,
            )
            if (!MarketplaceStore.isEncrypted) {
                Spacer(Modifier.height(6.dp))
                MarketBody(
                    "Warning: this phone's keystore is unavailable, so marketplace " +
                        "settings are stored without encryption.",
                )
            }
        }
    }
    item { CustomAgentForm() }
    item { CustomAgentList() }
    AgentCatalog.populatedCategories().forEach { category ->
        item { MonoSectionLabel(category.label, rememberMonoScheme()) }
        items(AgentCatalog.byCategory(category), key = { it.id }) { agent ->
            BuiltInAgentCard(agent)
        }
    }
}

@Composable
private fun BuiltInAgentCard(agent: BuiltInAgent) {
    val context = LocalContext.current
    val states by MarketplaceStore.agentStates.collectAsStateWithLifecycle()
    val state = AgentCatalog.effectiveState(
        agent, states.firstOrNull { it.agentId == agent.id },
    )
    var expanded by remember(agent.id) { mutableStateOf(false) }

    MarketCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MarketTitle(agent.name)
                MarketBody(agent.summary, dim = true)
            }
            Spacer(Modifier.width(10.dp))
            AuraSwitch(
                checked = state.enabled,
                onCheckedChange = { enabled ->
                    MarketplaceStore.setAgentEnabled(context, agent, enabled)
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        MarketBody(
            if (state.enabled) {
                "Saved as enabled (profile only, not running) · scopes: " +
                    state.grantedScopes.joinToString(", ") { it.label }.ifBlank { "none" }
            } else {
                "Disabled · its scopes are inactive."
            },
            dim = true,
        )
        Spacer(Modifier.height(8.dp))
        GlassActionButton(
            text = if (expanded) "Hide capabilities & scopes" else "Capabilities & scopes",
            onClick = { expanded = !expanded },
        )
        if (expanded) {
            Spacer(Modifier.height(10.dp))
            agent.capabilities.forEach { capability ->
                MarketBody("• ${capability.title} — ${capability.detail} (needs: ${capability.needs})")
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(6.dp))
            MonoSectionLabel("Permission scopes", rememberMonoScheme())
            Spacer(Modifier.height(6.dp))
            agent.allowedScopes.forEach { scope ->
                val granted = scope in state.grantedScopes
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        MarketBody(scope.label + if (scope.consequential) " (asks first)" else "")
                        MarketBody(scope.description, dim = true)
                    }
                    Spacer(Modifier.width(10.dp))
                    AuraSwitch(
                        checked = granted,
                        onCheckedChange = { on ->
                            val next = if (on) state.grantedScopes + scope
                            else state.grantedScopes - scope
                            MarketplaceStore.setAgentScopes(context, agent, next)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomAgentForm() {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }
    var prompt by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(AgentCategory.Productivity) }
    var scopes by remember { mutableStateOf<List<PermissionScope>>(emptyList()) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var saved by remember { mutableStateOf(false) }

    MarketCard {
        MarketTitle("Add a custom agent")
        MarketBody(MarketplaceLimits.CUSTOM_AGENT_PROFILE_ONLY, dim = true)
        Spacer(Modifier.height(8.dp))
        GlassActionButton(
            text = if (open) "Close form" else "New custom agent",
            onClick = { open = !open; saved = false },
        )
        if (open) {
            Spacer(Modifier.height(10.dp))
            MarketTextField(name, { name = it }, "Name")
            Spacer(Modifier.height(8.dp))
            MarketTextField(role, { role = it }, "Role in one line")
            Spacer(Modifier.height(8.dp))
            MarketTextField(prompt, { prompt = it }, "Instruction prompt", singleLine = false)
            Spacer(Modifier.height(10.dp))
            MonoSectionLabel("Category", rememberMonoScheme())
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AgentCategory.entries.forEach { entry ->
                    MarketChip(entry.label, selected = category == entry) { category = entry }
                }
            }
            Spacer(Modifier.height(10.dp))
            MonoSectionLabel("Permission scopes", rememberMonoScheme())
            Spacer(Modifier.height(6.dp))
            AgentCatalog.customAgentScopeCeiling.forEach { scope ->
                val granted = scope in scopes
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        MarketBody(scope.label)
                        MarketBody(scope.description, dim = true)
                    }
                    Spacer(Modifier.width(10.dp))
                    AuraSwitch(
                        checked = granted,
                        onCheckedChange = { on ->
                            scopes = if (on) scopes + scope else scopes - scope
                        },
                    )
                }
            }
            MarketBody(
                "Send / delete / integration scopes are not available to custom " +
                    "profile agents.",
                dim = true,
            )
            errors.forEach { error ->
                Spacer(Modifier.height(4.dp))
                MarketBody(error)
            }
            if (saved) {
                Spacer(Modifier.height(4.dp))
                MarketBody("Saved. It appears under Your custom agents below.")
            }
            Spacer(Modifier.height(10.dp))
            GlassActionButton(
                text = "Save custom agent",
                primary = true,
                onClick = {
                    val result = MarketplaceStore.saveCustomAgent(
                        context, null, name, role, prompt, category, scopes,
                    )
                    errors = result.errors
                    saved = result.isValid
                    if (result.isValid) {
                        name = ""; role = ""; prompt = ""; scopes = emptyList()
                    }
                },
            )
        }
    }
}

@Composable
private fun CustomAgentList() {
    val context = LocalContext.current
    val customs by MarketplaceStore.customAgents.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MonoSectionLabel("Your custom agents", rememberMonoScheme())
        if (customs.isEmpty()) {
            MarketCard { MarketBody("None yet. Add a profile above.", dim = true) }
        }
        customs.forEach { profile ->
            MarketCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MarketTitle(profile.name)
                        MarketBody("${profile.category.label} · ${profile.role}", dim = true)
                    }
                    Spacer(Modifier.width(10.dp))
                    AuraSwitch(
                        checked = profile.enabled,
                        onCheckedChange = { enabled ->
                            MarketplaceStore.setCustomAgentEnabled(context, profile.id, enabled)
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))
                MarketBody(
                    (if (profile.enabled) {
                        "Saved as enabled (profile only, not running) · "
                    } else {
                        "Disabled · "
                    }) + "Scopes: " +
                        profile.grantedScopes.joinToString(", ") { it.label }
                            .ifBlank { "none" },
                    dim = true,
                )
                Spacer(Modifier.height(8.dp))
                GlassActionButton(
                    text = "Delete profile",
                    danger = true,
                    onClick = { MarketplaceStore.deleteCustomAgent(context, profile.id) },
                )
            }
        }
    }
}

// ── Integrations ─────────────────────────────────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.integrationsSection(
    onTestIntegration: ((IntegrationDef, (Boolean, String) -> Unit) -> Unit)?,
) {
    item {
        MarketCard {
            MarketTitle("Integration Hub")
            MarketBody(
                "Status is checked against the real key stores: no key saved " +
                    "means NOT CONFIGURED, whatever was marked before. Working " +
                    "appears only after a real connection test passes. Keys stay " +
                    "in Iris's encrypted key stores and are never shown here.",
            )
            if (onTestIntegration == null) {
                Spacer(Modifier.height(6.dp))
                MarketBody(
                    "Connection-test wiring is not connected on this screen yet, " +
                        "so nothing can be marked Working from here.",
                    dim = true,
                )
            }
        }
    }
    items(IntegrationHub.catalog, key = { it.id }) { def ->
        IntegrationCard(def, onTestIntegration)
    }
}

@Composable
private fun IntegrationCard(
    def: IntegrationDef,
    onTestIntegration: ((IntegrationDef, (Boolean, String) -> Unit) -> Unit)?,
) {
    val context = LocalContext.current
    val states by MarketplaceStore.integrations.collectAsStateWithLifecycle()
    val state = states.firstOrNull { it.integrationId == def.id }
        ?.let { IntegrationHub.sanitise(it) }
        ?: IntegrationHub.initialState(def.id)
    var testing by remember(def.id) { mutableStateOf(false) }
    // Token guards the test callback: a late reply after the timeout (or a
    // second tap) must not record a result for a test already given up on.
    var testToken by remember(def.id) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    var message by remember(def.id) { mutableStateOf("") }
    val savedState = state

    MarketCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                MarketTitle(def.name)
                MarketBody(def.summary, dim = true)
            }
            Spacer(Modifier.width(10.dp))
            StatusPill(state.status)
        }
        Spacer(Modifier.height(6.dp))
        MarketBody(IntegrationHub.statusLine(state), dim = true)
        MarketBody("Capabilities: ${def.capabilities.joinToString(", ")}", dim = true)
        MarketBody("Permissions: ${def.permissions.joinToString(", ")}", dim = true)
        if (state.lastConnectionEpochMs > 0) {
            MarketBody("Last connected: ${formatTime(state.lastConnectionEpochMs)}", dim = true)
        }
        state.lastTest?.let { test ->
            MarketBody(
                "Last test: ${formatTime(test.atEpochMs)} — " +
                    (if (test.success) "passed" else "failed") + ". ${test.detail}",
                dim = true,
            )
        }
        if (state.lastError.isNotBlank()) {
            MarketBody("Last error: ${state.lastError}")
        }
        if (message.isNotBlank()) {
            MarketBody(message)
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.status == IntegrationStatus.NotConfigured ||
                state.status == IntegrationStatus.Disconnected
            ) {
                GlassActionButton(
                    text = if (def.needsUserKey) "I saved my key — check" else "Check setup",
                    onClick = {
                        scope.launch {
                            val configuredNow = withContext(Dispatchers.IO) {
                                integrationStoreConfigured(context, def.id)
                            }
                            if (configuredNow == true) {
                                val now = System.currentTimeMillis()
                                val configured = IntegrationHub.markUntested(
                                    IntegrationHub.markConfigured(savedState, now),
                                )
                                MarketplaceStore.saveIntegrationState(
                                    context, configured, "Configuration verified in store.",
                                )
                                message = "Checked: setup found. Status is Untested " +
                                    "until a connection test passes."
                            } else {
                                message = "Checked the real store: nothing is saved " +
                                    "for ${def.name} yet, so it stays NOT CONFIGURED. " +
                                    "Save it in its own settings screen first."
                            }
                        }
                    },
                )
            }
            if (onTestIntegration != null &&
                state.status != IntegrationStatus.NotConfigured &&
                state.status != IntegrationStatus.Disconnected
            ) {
                GlassActionButton(
                    text = if (testing) "Testing…" else "Test connection",
                    enabled = !testing,
                    onClick = {
                        testing = true
                        val token = ++testToken
                        // A test whose callback never fires must not leave
                        // the button stuck on "Testing…" forever.
                        scope.launch {
                            delay(30_000)
                            if (testing && testToken == token) {
                                testing = false
                                message = "Connection test timed out after 30 seconds. " +
                                    "Status was left unchanged — nothing was marked connected."
                            }
                        }
                        onTestIntegration(def) { success, detail ->
                          if (testToken == token && testing) {
                            testing = false
                            val result = ConnectionTestResult(
                                atEpochMs = System.currentTimeMillis(),
                                success = success,
                                detail = detail,
                            )
                            IntegrationHub.recordTest(
                                MarketplaceStore.integrationState(def.id), result,
                            )?.let { updated ->
                                MarketplaceStore.saveIntegrationState(
                                    context, updated,
                                    if (success) "Connection test passed."
                                    else "Connection test failed.",
                                )
                            }
                          }
                        }
                    },
                )
            }
            if (state.status != IntegrationStatus.NotConfigured &&
                state.status != IntegrationStatus.Disconnected
            ) {
                GlassActionButton(
                    text = "Mark disconnected",
                    danger = true,
                    onClick = {
                        MarketplaceStore.saveIntegrationState(
                            context,
                            IntegrationHub.disconnect(savedState, System.currentTimeMillis()),
                            "Marked disconnected by you (saved key was kept).",
                        )
                        message = "Marked disconnected here. The saved key itself " +
                            "was not deleted — remove it in its own settings screen."
                    },
                )
            }
        }
    }
}

// ── Templates ────────────────────────────────────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.templatesSection() {
    item { TemplateImportExport() }
    item { MonoSectionLabel("Built-in templates", rememberMonoScheme()) }
    items(WorkflowTemplates.builtIns, key = { it.id }) { template ->
        TemplateCard(template, deletable = false)
    }
    item { SavedTemplates() }
}

@Composable
private fun SavedTemplates() {
    val templates by MarketplaceStore.templates.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        MonoSectionLabel("Your templates", rememberMonoScheme())
        if (templates.isEmpty()) {
            MarketCard {
                MarketBody("None yet. Import a template JSON above.", dim = true)
            }
        }
        templates.forEach { template -> TemplateCard(template, deletable = true) }
    }
}

@Composable
private fun TemplateCard(template: WorkflowTemplate, deletable: Boolean) {
    val context = LocalContext.current
    var exported by remember(template.id) { mutableStateOf("") }
    MarketCard {
        MarketTitle(template.name)
        MarketBody(template.description, dim = true)
        Spacer(Modifier.height(6.dp))
        if (template.variables.isNotEmpty()) {
            MarketBody(
                "Variables: " + template.variables.joinToString(", ") {
                    it.label + if (it.required) "" else " (optional)"
                },
                dim = true,
            )
        }
        template.steps.forEachIndexed { index, step ->
            MarketBody(
                "${index + 1}. [${step.kind.name}] ${step.title}" +
                    if (step.consequential) " — asks first" else "",
                dim = true,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassActionButton(
                text = "Export JSON",
                onClick = {
                    exported = WorkflowTemplates.exportJson(
                        template, System.currentTimeMillis(),
                    )
                },
            )
            if (deletable) {
                GlassActionButton(
                    text = "Delete",
                    danger = true,
                    onClick = { MarketplaceStore.deleteTemplate(context, template.id) },
                )
            }
        }
        if (exported.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            SelectionContainer { MarketBody(exported, dim = true) }
        }
    }
}

@Composable
private fun TemplateImportExport() {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    MarketCard {
        MarketTitle("Import a workflow template")
        MarketBody(
            "Paste an Iris workflow-template JSON. It is validated before " +
                "saving; a consequential step without an approval step is rejected.",
            dim = true,
        )
        Spacer(Modifier.height(8.dp))
        MarketTextField(text, { text = it }, "Paste template JSON", singleLine = false)
        if (message.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            MarketBody(message)
        }
        Spacer(Modifier.height(8.dp))
        GlassActionButton(
            text = "Validate & import",
            primary = true,
            enabled = text.isNotBlank(),
            onClick = {
                val (template, validation) = WorkflowTemplates.importJson(text)
                message = when {
                    template == null -> validation.errors.joinToString("\n")
                    else -> {
                        val saved = MarketplaceStore.saveTemplate(context, template)
                        if (saved.isValid) {
                            text = ""
                            "Imported '${template.name}'."
                        } else {
                            saved.errors.joinToString("\n")
                        }
                    }
                }
            },
        )
    }
}

// ── Routines ─────────────────────────────────────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.routinesSection(
    onRunRoutine: ((AutomationRoutineDef) -> Unit)?,
) {
    item {
        MarketCard {
            MarketTitle("Advanced automation routines")
            MarketBody(
                "Each routine lists only the triggers it honestly supports. " +
                    "Verified means a run is not counted as done until its " +
                    "result is checked. " + MarketplaceLimits.NO_AUTO_SEND,
            )
            Spacer(Modifier.height(6.dp))
            MarketBody(
                "Enabling a routine here only saves it — scheduled auto-run " +
                    "is not wired for marketplace routines yet, so nothing " +
                    "runs by itself. Use Run now (chat) or Intelligence " +
                    "routines for a real schedule.",
                dim = true,
            )
        }
    }
    items(AutomationRoutines.catalog, key = { it.id }) { def ->
        RoutineCard(def, onRunRoutine)
    }
}

@Composable
private fun RoutineCard(
    def: AutomationRoutineDef,
    onRunRoutine: ((AutomationRoutineDef) -> Unit)?,
) {
    val context = LocalContext.current
    val states by MarketplaceStore.routines.collectAsStateWithLifecycle()
    val state = states.firstOrNull { it.routineId == def.id }
        ?: AutomationRoutines.initialState(def.id)
    var trigger by remember(def.id) { mutableStateOf(state.trigger) }
    var schedule by remember(def.id) { mutableStateOf(state.scheduleLabel) }
    var error by remember(def.id) { mutableStateOf("") }

    MarketCard {
        MarketTitle(def.name)
        MarketBody(def.summary, dim = true)
        Spacer(Modifier.height(6.dp))
        val flags = buildList {
            if (def.verificationRequired) add("verified")
            if (def.confirmationRequired) add("asks first")
            if (def.userSelectedFolderOnly) add("your selected folder only")
            if (def.draftOnly) add("draft only — never sends")
        }
        MarketBody(
            "Needs: ${def.needs} · Triggers: " +
                def.supportedTriggers.joinToString(", ") { it.label } +
                if (flags.isNotEmpty()) " · " + flags.joinToString(", ") else "",
            dim = true,
        )
        MarketBody(
            "Status: ${state.status.name}" +
                if (state.enabled) {
                    " · saved as enabled (${state.trigger.label}) — does not auto-run"
                } else {
                    " · off"
                },
            dim = true,
        )
        if (state.lastRunEpochMs > 0) {
            MarketBody("Last run: ${formatTime(state.lastRunEpochMs)}", dim = true)
        }
        if (state.lastResult.isNotBlank()) {
            MarketBody("Last result: ${state.lastResult}", dim = true)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            def.supportedTriggers.forEach { entry ->
                MarketChip(entry.label, selected = trigger == entry) { trigger = entry }
            }
        }
        if (trigger == RoutineTriggerType.Scheduled) {
            Spacer(Modifier.height(8.dp))
            MarketTextField(schedule, { schedule = it }, "Time, e.g. 09:00")
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            MarketBody(error)
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!state.enabled) {
                GlassActionButton(
                    text = "Save as enabled",
                    primary = true,
                    onClick = {
                        val now = System.currentTimeMillis()
                        val enabled = AutomationRoutines.enable(
                            def, state, trigger, schedule, now,
                        )
                        if (enabled == null) {
                            error = "That trigger needs a schedule time, or is not supported."
                        } else {
                            error = ""
                            MarketplaceStore.saveRoutineState(
                                context, enabled, "Routine saved as enabled (does not auto-run).",
                            )
                        }
                    },
                )
            } else {
                GlassActionButton(
                    text = "Disable",
                    danger = true,
                    onClick = {
                        MarketplaceStore.saveRoutineState(
                            context,
                            AutomationRoutines.disable(state, System.currentTimeMillis()),
                            "Routine disabled.",
                        )
                    },
                )
                if (state.status == RoutineRunStatus.Paused) {
                    GlassActionButton(
                        text = "Resume",
                        onClick = {
                            AutomationRoutines.resume(state, System.currentTimeMillis())
                                ?.let {
                                    MarketplaceStore.saveRoutineState(
                                        context, it, "Routine resumed.",
                                    )
                                }
                        },
                    )
                } else {
                    GlassActionButton(
                        text = "Pause",
                        onClick = {
                            AutomationRoutines.pause(state, System.currentTimeMillis())
                                ?.let {
                                    MarketplaceStore.saveRoutineState(
                                        context, it, "Routine paused.",
                                    )
                                }
                        },
                    )
                }
                if (state.status == RoutineRunStatus.Running ||
                    state.status == RoutineRunStatus.AwaitingConfirmation
                ) {
                    GlassActionButton(
                        text = "Cancel run",
                        danger = true,
                        onClick = {
                            AutomationRoutines.cancelRun(state, System.currentTimeMillis())
                                ?.let {
                                    MarketplaceStore.saveRoutineState(
                                        context, it, "Run cancelled.",
                                    )
                                }
                        },
                    )
                }
                if (onRunRoutine != null) {
                    GlassActionButton(
                        text = "Run now",
                        onClick = { onRunRoutine(def) },
                    )
                }
            }
        }
        if (state.log.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            MonoSectionLabel("Log", rememberMonoScheme())
            state.log.take(5).forEach { entry ->
                MarketBody("${formatTime(entry.atEpochMs)} — ${entry.line}", dim = true)
            }
        }
    }
}

// ── Activity ─────────────────────────────────────────────────────────────────

private fun androidx.compose.foundation.lazy.LazyListScope.activitySection() {
    item {
        MarketCard {
            MarketTitle("Activity log")
            MarketBody(
                "Local only. Records what changed — never keys, prompts or " +
                    "message text.",
                dim = true,
            )
        }
    }
    item { ActivityList() }
}

@Composable
private fun ActivityList() {
    val activity by MarketplaceStore.activity.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (activity.isEmpty()) {
            MarketCard { MarketBody("Nothing yet.", dim = true) }
        }
        activity.forEach { entry ->
            MarketCard {
                MarketTitle(entry.agentName)
                MarketBody("${formatTime(entry.atEpochMs)} · ${entry.kind}", dim = true)
                if (entry.detail.isNotBlank()) MarketBody(entry.detail, dim = true)
            }
        }
    }
}

// ── Shared small components (marketplace-local) ──────────────────────────────

@Composable
private fun MarketCard(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(26.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column { content() }
    }
}

@Composable
private fun MarketTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 15.sp, fontWeight = FontWeight.Bold,
        ),
        color = LiquidGlass.Ink,
    )
}

@Composable
private fun MarketBody(text: String, dim: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
        color = if (dim) LiquidGlass.InkFaint else LiquidGlass.InkDim,
    )
}

@Composable
private fun MarketChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(LiquidGlass.ShapePill)
            .background(if (selected) LiquidGlass.Ink else Color(0x14FFFFFF))
            .border(
                1.dp,
                if (selected) LiquidGlass.Ink else LiquidGlass.StrokeSoft,
                LiquidGlass.ShapePill,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp, fontWeight = FontWeight.Bold,
            ),
            color = if (selected) Color.Black else LiquidGlass.InkDim,
            maxLines = 1,
        )
    }
}

@Composable
private fun StatusPill(status: IntegrationStatus) {
    val color = when (status) {
        IntegrationStatus.Working -> LiquidGlass.AccentGreen
        IntegrationStatus.Error -> LiquidGlass.Danger
        IntegrationStatus.NotConfigured, IntegrationStatus.Disconnected -> LiquidGlass.InkFaint
        IntegrationStatus.Configured, IntegrationStatus.Untested -> Color(0xFFFFB340)
    }
    Box(
        modifier = Modifier
            .clip(LiquidGlass.ShapePill)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), LiquidGlass.ShapePill)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = status.label.uppercase(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
            ),
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
private fun MarketTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean = true,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = LiquidGlass.InkFaint,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 3,
            textStyle = TextStyle(
                color = LiquidGlass.Ink, fontSize = 14.sp, lineHeight = 19.sp,
            ),
            cursorBrush = SolidColor(LiquidGlass.Ink),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun formatTime(epochMs: Long): String =
    SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(epochMs))

/**
 * The real credential-store check behind every integration status. Null =
 * no store exists to check (Firebase placeholder, Piper model files), so the
 * saved state stands and nothing is claimed either way. Call on IO:
 * encrypted prefs / keystore work lives here.
 */
private fun integrationStoreConfigured(context: android.content.Context, id: String): Boolean? {
    val app = context.applicationContext
    return runCatching {
        when (id) {
            "gemini", "groq", "openrouter", "openai", "anthropic" ->
                ProviderKeyStore(app).isConfigured(id)
            "custom-endpoint" -> CustomEndpointStore(
                EncryptedJsonStore(app, CustomEndpointStore.STORE_NAME),
            ).list().isNotEmpty()
            "tavily" -> TavilyKeyStore(app).isConfigured()
            "elevenlabs" -> ElevenLabsSettings.hasKey(app)
            "telegram-bot" -> {
                SmsConfig.init(app)
                SmsConfig.telegramBotToken.isNotBlank() &&
                    SmsConfig.telegramChatId.isNotBlank()
            }
            "remote-sms" -> {
                SmsConfig.init(app)
                SmsConfig.hasOwner()
            }
            "mcp-servers" -> com.aura.aura_ui.agent.mcpbridge.client
                .McpServerStore(app).list().any { it.enabled }
            // Firebase ships a placeholder google-services.json and Piper
            // voices are model downloads — neither has a key store to check.
            "firebase" -> false
            else -> null
        }
    }.getOrNull()
}
