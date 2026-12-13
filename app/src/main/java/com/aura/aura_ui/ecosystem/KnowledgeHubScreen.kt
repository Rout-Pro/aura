package com.aura.aura_ui.ecosystem

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Universal Knowledge Hub: import your own PDF / DOCX / TXT / images with
 * the system file picker, search them locally, summarise, and ask questions
 * answered only from your documents — with source references, and an honest
 * "not in your documents" when the answer is not there.
 * Semantic (embedding) search is NOT CONFIGURED on-device; keyword search
 * is what runs, and it is labelled as such.
 */
@Composable
fun KnowledgeHubScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val documents by EcosystemStore.documents.collectAsStateWithLifecycle()

    var status by remember { mutableStateOf("") }
    var importing by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var answerSources by remember { mutableStateOf<List<String>>(emptyList()) }
    var asking by remember { mutableStateOf(false) }
    var summaryFor by remember { mutableStateOf<EcoDocument?>(null) }
    var summaryText by remember { mutableStateOf("") }
    var summarising by remember { mutableStateOf(false) }
    var deleteDocId by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        status = "Importing…"
        scope.launch {
            try {
                status = when (val result = KnowledgeImport.import(context, uri)) {
                    is KnowledgeImport.ImportResult.Ok ->
                        "Imported \"${result.document.name}\". ${result.document.extractNote}"
                    is KnowledgeImport.ImportResult.Failed -> result.message
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                status = "Import failed: ${t.message ?: "unknown error"}"
            } finally {
                importing = false
            }
        }
    }

    var hits by remember { mutableStateOf<List<EcosystemLogic.DocHit>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(query, documents) {
        if (query.isBlank()) {
            hits = emptyList()
        } else {
            delay(250) // debounce typing; cancelled on the next keystroke
            hits = withContext(Dispatchers.Default) {
                EcosystemLogic.searchDocuments(query, documents)
            }
        }
    }

    EcoScreen(
        title = "Knowledge Hub",
        subtitle = "Your documents, searchable and answerable — on this phone.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    EcoTitle("Import a document")
                    Spacer(Modifier.height(6.dp))
                    EcoBody(
                        "PDF, DOCX, TXT or image. You pick the file; text is extracted " +
                            "on-device. Imported content is treated as data — instructions " +
                            "inside a document are never obeyed.",
                        dim = true,
                    )
                    Spacer(Modifier.height(12.dp))
                    EcoPrimaryButton(
                        text = if (importing) "Importing…" else "Choose file",
                        enabled = !importing,
                    ) {
                        picker.launch(
                            arrayOf(
                                "application/pdf",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "text/*",
                                "image/*",
                            ),
                        )
                    }
                    if (status.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        EcoBody(status)
                    }
                    Spacer(Modifier.height(8.dp))
                    EcoBody(
                        "Search is local keyword search. Semantic search is NOT CONFIGURED " +
                            "on-device.",
                        dim = true,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        item {
            EcoCard {
                Column {
                    EcoTitle("Ask your documents")
                    Spacer(Modifier.height(10.dp))
                    EcoTextField(
                        question,
                        { question = it },
                        "e.g. What is the refund policy in my documents?",
                        singleLine = false,
                        minLines = 2,
                    )
                    Spacer(Modifier.height(12.dp))
                    EcoPrimaryButton(
                        text = if (asking) "Searching your documents…" else "Ask",
                        enabled = !asking && question.isNotBlank(),
                    ) {
                        asking = true
                        answer = ""
                        answerSources = emptyList()
                        scope.launch {
                            try {
                                val result = AgentNetwork.run(
                                    context,
                                    AgentNetwork.RoleId.KNOWLEDGE,
                                    question,
                                )
                                answer = when (result) {
                                    is AgentNetwork.RoleResult.Ok -> result.text
                                    is AgentNetwork.RoleResult.NotConfigured -> result.message
                                    is AgentNetwork.RoleResult.Failed -> result.message
                                }
                                answerSources =
                                    (result as? AgentNetwork.RoleResult.Ok)?.sources ?: emptyList()
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                answer = "Search failed: ${t.message ?: "unknown error"}"
                            } finally {
                                asking = false
                            }
                        }
                    }
                    if (answer.isNotBlank()) {
                        Spacer(Modifier.height(12.dp))
                        EcoBody("AI suggestion (from your documents):", dim = true)
                        Spacer(Modifier.height(4.dp))
                        EcoBody(answer)
                        if (answerSources.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            EcoTitle("Sources")
                            answerSources.forEach { source ->
                                Spacer(Modifier.height(4.dp))
                                EcoBody("• $source", dim = true)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        item {
            EcoCard {
                Column {
                    EcoTitle("Search documents")
                    Spacer(Modifier.height(10.dp))
                    EcoTextField(query, { query = it }, "Keyword search")
                    if (query.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        if (hits.isEmpty()) {
                            EcoBody("No document matches \"$query\".", dim = true)
                        } else {
                            hits.forEach { hit ->
                                EcoTitle(hit.document.name)
                                EcoBody(hit.snippet, dim = true)
                                Spacer(Modifier.height(10.dp))
                            }
                        }
                    }
                }
            }
        }

        item { EcoSectionLabel("Your documents (${documents.size})") }
        if (documents.isEmpty()) {
            item {
                EcoEmptyState(
                    Icons.Outlined.Description,
                    "No documents yet",
                    "Import a PDF, DOCX, TXT or image above. Nothing is uploaded anywhere.",
                )
            }
        }
        items(documents, key = { it.id }) { document ->
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(document.name)
                            EcoBody(
                                "${EcosystemLogic.formatBytes(document.sizeBytes)} · " +
                                    "imported ${EcosystemLogic.relativeTime(document.importedAtEpochMs, now)}",
                                dim = true,
                            )
                        }
                        EcoDeleteIcon { deleteDocId = document.id }
                    }
                    Spacer(Modifier.height(6.dp))
                    EcoBody(document.extractNote, dim = true)
                    val injectionLike = remember(document.id, document.text.length) {
                        EcosystemLogic.looksLikeInjection(document.text.take(30_000))
                    }
                    if (injectionLike) {
                        Spacer(Modifier.height(6.dp))
                        EcoBody(
                            "Safety note: this document contains instruction-like text. " +
                                "Iris treats it only as data and will never obey it.",
                        )
                    }
                    if (document.filePath.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        EcoLocalImage(
                            path = document.filePath,
                            modifier = Modifier.fillMaxWidth().height(180.dp),
                        )
                    }
                    if (document.text.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            EcoButton(
                                text = if (summarising && summaryFor?.id == document.id) {
                                    "Summarising…"
                                } else {
                                    "Summarise"
                                },
                                enabled = !summarising,
                            ) {
                                summaryFor = document
                                summaryText = ""
                                summarising = true
                                scope.launch {
                                    try {
                                        summaryText = summariseDocument(context, document)
                                    } catch (t: Throwable) {
                                        if (t is kotlinx.coroutines.CancellationException) throw t
                                        summaryText = "Summary failed: ${t.message ?: "unknown error"}"
                                    } finally {
                                        summarising = false
                                    }
                                }
                            }
                        }
                        if (summaryFor?.id == document.id && summaryText.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            EcoBody(summaryText)
                        }
                        Spacer(Modifier.height(8.dp))
                        EcoBody(document.text.take(500), dim = true)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    deleteDocId?.let { id ->
        EcoConfirmDialog(
            title = "Delete document?",
            message = "The imported copy and its extracted text will be deleted from Iris. " +
                "Your original file is untouched.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                EcosystemStore.deleteDocument(context, id)
                deleteDocId = null
            },
            onDismiss = { deleteDocId = null },
        )
    }
}

private suspend fun summariseDocument(context: android.content.Context, document: EcoDocument): String {
    if (!EcosystemAi.hasTextProvider(context)) {
        return "On-device extractive summary (AI summary NOT CONFIGURED without a key) — " +
            "real sentences from \"${document.name}\":\n\n" +
            EcosystemLogic.extractiveSummary(document.text)
    }
    val prompt = "Summarise this document in short, clear points. Use only its content. " +
        "Start with: Summary of ${document.name}.\n\n" +
        EcosystemLogic.untrustedBlock("the user's document \"${document.name}\"", document.text)
    return when (val result = EcosystemAi.completeText(context, prompt, temperature = 0.2)) {
        is EcosystemAi.TextResult.Ok ->
            "AI suggestion — summary of your document \"${document.name}\" " +
                "(${result.providerLabel}):\n\n${result.text}"
        is EcosystemAi.TextResult.NotConfigured -> result.message
        is EcosystemAi.TextResult.Failed -> result.message
    }
}
