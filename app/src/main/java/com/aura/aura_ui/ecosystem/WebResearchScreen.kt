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
import com.aura.aura_ui.agent.research.ResearchReportPdf
import com.aura.aura_ui.collective.ClaimLabel
import com.aura.aura_ui.collective.ResearchClaim
import com.aura.aura_ui.collective.ResearchEvidence
import com.aura.aura_ui.collective.ResearchProject
import com.aura.aura_ui.collective.ResearchSource
import com.aura.aura_ui.collective.ResearchStage
import com.aura.aura_ui.collective.SourceKind
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    // The question/time the visible answer actually belongs to (the query
    // field may be edited afterwards) — the PDF must name the real one.
    var answerQuery by remember { mutableStateOf("") }
    var answerAtMs by remember { mutableStateOf(0L) }
    var saveConfirm by remember { mutableStateOf(false) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var pdfBusyId by remember { mutableStateOf<String?>(null) }
    var pdfError by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()

    // v19: export this research report as a real PDF and open the system
    // share sheet. Rendering happens off the main thread; sharing is the
    // user's tap and the user picks where it goes.
    fun sendPdf(item: EcoResearch) {
        if (pdfBusyId != null) return
        pdfBusyId = item.id
        pdfError = null
        scope.launch {
            val file = try {
                withContext(Dispatchers.IO) {
                    ResearchReportPdf.exportToCache(
                        context,
                        ResearchReportPdf.fromProject(ecoResearchProject(item)),
                    )
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                pdfError = "Could not create the PDF. ${t.message ?: "Try again."}"
                pdfBusyId = null
                return@launch
            }
            try {
                ResearchReportPdf.share(context, file)
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                pdfError = "The PDF was created, but no app could open the share sheet."
            } finally {
                pdfBusyId = null
            }
        }
    }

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
                                try {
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
                                    answerQuery = query.trim()
                                    answerAtMs = System.currentTimeMillis()
                                } catch (t: Throwable) {
                                    if (t is kotlinx.coroutines.CancellationException) throw t
                                    answer = "Research failed: ${t.message ?: "unknown error"}"
                                } finally {
                                    busy = false
                                }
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
                        Spacer(Modifier.height(8.dp))
                        EcoButton(
                            text = if (pdfBusyId == "current") {
                                "Making PDF…"
                            } else {
                                "Send PDF"
                            },
                            enabled = pdfBusyId == null,
                        ) {
                            sendPdf(
                                EcoResearch(
                                    id = "current",
                                    query = answerQuery.ifBlank { query.trim() },
                                    answer = answer,
                                    sources = sources,
                                    providerLabel = "Tavily web search",
                                    createdAtEpochMs = answerAtMs
                                        .takeIf { it > 0L } ?: now,
                                ),
                            )
                        }
                    }
                }
            }
        }

        pdfError?.let { message ->
            item {
                EcoCard {
                    EcoBody(message)
                }
                Spacer(Modifier.height(10.dp))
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
                    Spacer(Modifier.height(10.dp))
                    EcoButton(
                        text = if (pdfBusyId == item.id) "Making PDF…" else "Send PDF",
                        enabled = pdfBusyId == null && item.answer.isNotBlank(),
                    ) { sendPdf(item) }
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

/**
 * Saved web research as a Research Lab project, for PDF export.
 *
 * Honest mapping, nothing upgraded: the whole answer is ONE claim labelled
 * UNVERIFIED (it was never checked claim-by-claim), and each source keeps
 * only what the search actually returned — title and URL, retrieved when
 * the search ran. A source line with no real URL gets no retrieval time,
 * so the PDF prints it as not retrieved and never as a citation. Source
 * kind stays UNKNOWN rather than guessed from the domain.
 */
internal fun ecoResearchProject(item: EcoResearch): ResearchProject {
    val sources = item.sources.mapIndexed { index, line ->
        parseResearchSourceLine(line, item.createdAtEpochMs, "${item.id}-source-$index")
    }
    val evidence = sources.mapIndexed { index, source ->
        ResearchEvidence(
            id = "${item.id}-evidence-$index",
            sourceId = source.id,
            excerptSummary = "Search result retrieved via ${item.providerLabel}; " +
                "the snippet itself was not stored.",
            supportsClaimIds = setOf("${item.id}-claim"),
        )
    }
    return ResearchProject(
        id = item.id,
        question = item.query,
        stage = ResearchStage.REPORT,
        planSummary = null,
        sources = sources.toMutableList(),
        evidence = evidence.toMutableList(),
        claims = if (item.answer.isBlank()) {
            mutableListOf()
        } else {
            mutableListOf(
                ResearchClaim(
                    id = "${item.id}-claim",
                    text = item.answer,
                    label = ClaimLabel.UNVERIFIED,
                    evidenceIds = evidence.map { it.id }.toSet(),
                ),
            )
        },
        reportGenerated = true,
    )
}

/**
 * One stored "Title — https://…" source line. The URL is taken only from
 * after the LAST separator and only when it really looks like a URL;
 * anything else stays a title with no URL and no retrieval time.
 */
internal fun parseResearchSourceLine(
    line: String,
    retrievedAtMs: Long,
    id: String,
): ResearchSource {
    val candidate = line.substringAfterLast(" — ").trim()
    val hasUrl = (candidate.startsWith("https://") || candidate.startsWith("http://")) &&
        candidate.none { it.isWhitespace() }
    return if (hasUrl) {
        ResearchSource(
            id = id,
            title = line.substringBeforeLast(" — ").trim().ifBlank { candidate },
            url = candidate,
            kind = SourceKind.UNKNOWN,
            retrievedAtMs = retrievedAtMs.takeIf { it > 0L },
        )
    } else {
        ResearchSource(
            id = id,
            title = line.trim(),
            url = null,
            kind = SourceKind.UNKNOWN,
            retrievedAtMs = null,
        )
    }
}
