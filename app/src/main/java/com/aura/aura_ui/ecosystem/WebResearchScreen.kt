package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import kotlinx.coroutines.launch

/**
 * Web Intelligence: research through the existing Tavily search bridge,
 * with sources and citations shown, verified vs uncertain kept apart, and
 * old information never presented as current. Without a key it is honestly
 * NOT CONFIGURED — AURA does not invent live facts.
 * Cross-app flow: research → summary → save to notes (after confirmation).
 */
@Composable
fun WebResearchScreen(onBack: () -> Unit, onOpenSearchKeySettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val research by EcosystemStore.research.collectAsStateWithLifecycle()
    val configured by produceStateOnResume(initial = false) {
        TavilyKeyStore(context).isConfigured()
    }

    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf("") }
    var sources by remember { mutableStateOf<List<String>>(emptyList()) }
    var saveConfirm by remember { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()

    EcoScreen(
        title = "Web Intelligence",
        subtitle = "Research with sources — verified and uncertain, kept apart.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoStatusPill(
                            label = if (configured) "TAVILY READY" else "NOT CONFIGURED",
                            ready = configured,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    if (!configured) {
                        EcoBody(
                            "Web research needs your Tavily key. Without it Iris will not " +
                                "guess current information from memory.",
                        )
                        Spacer(Modifier.height(12.dp))
                        EcoButton("Add search key", onClick = onOpenSearchKeySettings)
                    } else {
                        EcoTextField(
                            query,
                            { query = it },
                            "What do you want to research?",
                            singleLine = false,
                            minLines = 2,
                        )
                        Spacer(Modifier.height(12.dp))
                        EcoPrimaryButton(
                            text = if (busy) "Researching…" else "Research",
                            enabled = !busy && query.isNotBlank(),
                        ) {
                            busy = true
                            answer = ""
                            sources = emptyList()
                            scope.launch {
                                val result = AgentNetwork.run(
                                    context,
                                    AgentNetwork.RoleId.RESEARCH,
                                    query.trim(),
                                )
                                answer = when (result) {
                                    is AgentNetwork.RoleResult.Ok -> result.text
                                    is AgentNetwork.RoleResult.NotConfigured -> result.message
                                    is AgentNetwork.RoleResult.Failed -> result.message
                                }
                                sources = (result as? AgentNetwork.RoleResult.Ok)?.sources
                                    ?: emptyList()
                                busy = false
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (answer.isNotBlank()) {
            item { EcoSectionLabel("Research result") }
            item {
                EcoCard {
                    Column {
                        EcoBody(answer)
                        if (sources.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            EcoTitle("Sources & citations")
                            sources.forEach { source ->
                                Spacer(Modifier.height(4.dp))
                                EcoBody("• $source", dim = true)
                            }
                            Spacer(Modifier.height(8.dp))
                            EcoBody(
                                "Verified = stated by a source above. Anything else is " +
                                    "uncertain until you open the source. Check dates on " +
                                    "the source pages for time-sensitive facts.",
                                dim = true,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        EcoButton("Save summary to notes") { saveConfirm = true }
                    }
                }
            }
        }

        item { EcoSectionLabel("Saved research (${research.size})") }
        if (research.isEmpty()) {
            item {
                EcoEmptyState(
                    Icons.Outlined.Search,
                    "No saved research yet",
                    "Research results are saved here automatically with their sources.",
                )
            }
        }
        items(research, key = { it.id }) { item ->
            EcoCard {
                Column {
                    Row {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(item.query)
                            EcoBody(
                                "${item.providerLabel} · ${EcosystemLogic.relativeTime(item.createdAtEpochMs, now)}",
                                dim = true,
                            )
                        }
                        EcoDeleteIcon { deleteId = item.id }
                    }
                    Spacer(Modifier.height(6.dp))
                    EcoBody(item.answer.take(500))
                    if (item.sources.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        item.sources.take(5).forEach { source ->
                            EcoBody("• $source", dim = true)
                            Spacer(Modifier.height(3.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (saveConfirm) {
        EcoConfirmDialog(
            title = "Save to notes?",
            message = "Save this research summary as a workspace note and a quick note?",
            confirmText = "Save",
            onConfirm = {
                val body = answer + if (sources.isNotEmpty()) {
                    "\n\nSources:\n" + sources.joinToString("\n")
                } else {
                    ""
                }
                EcosystemStore.addNote(
                    context,
                    projectId = "",
                    title = query.take(48).ifBlank { "Research" },
                    body = body,
                    sourceLabel = "Saved from Web Intelligence",
                )
                QuickNotesStore.add(context, answer.take(500))
                saveConfirm = false
            },
            onDismiss = { saveConfirm = false },
        )
    }
    deleteId?.let { id ->
        EcoConfirmDialog(
            title = "Delete saved research?",
            message = "This saved research and its source list will be deleted.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                EcosystemStore.deleteResearch(context, id)
                deleteId = null
            },
            onDismiss = { deleteId = null },
        )
    }
}
