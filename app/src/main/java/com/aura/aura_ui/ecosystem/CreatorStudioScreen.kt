package com.aura.aura_ui.ecosystem

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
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
import com.aura.aura_ui.creatorpost.CreationSharer
import com.aura.aura_ui.creatorpost.PostGate
import com.aura.aura_ui.presentation.components.GlassDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class CreatorMode(val label: String, val kind: EcoCreativeKind) {
    IMAGE("Image", EcoCreativeKind.IMAGE),
    CAPTION("Caption", EcoCreativeKind.CAPTION),
    SCRIPT("Script", EcoCreativeKind.SCRIPT),
    TITLE("Titles", EcoCreativeKind.TITLE),
    HASHTAGS("Hashtags", EcoCreativeKind.HASHTAGS),
    VIDEO_PLAN("Video plan", EcoCreativeKind.VIDEO_PLAN),
    POST_PACK("Post pack", EcoCreativeKind.CAPTION),
}

/**
 * AI Creator Studio. Images come from the real Pollinations free endpoint —
 * failure is shown honestly, a fake image is never produced. Video
 * generation is NOT CONFIGURED (no working free provider); instead AURA
 * writes the script, scene plan and generation prompt as text.
 * Posting is never automatic: sharing opens the system share sheet only
 * after the user taps and confirms.
 */
@Composable
fun CreatorStudioScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val creative by EcosystemStore.creative.collectAsStateWithLifecycle()
    val projects by EcosystemStore.projects.collectAsStateWithLifecycle()

    var mode by remember { mutableStateOf(CreatorMode.IMAGE) }
    var prompt by remember { mutableStateOf("") }
    var aspect by remember { mutableStateOf("Square 1:1") }
    var projectId by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var shareItem by remember { mutableStateOf<EcoCreative?>(null) }
    // v18 post flow: target choice first, then PostGate confirmation.
    var shareTarget by remember { mutableStateOf(PostGate.Target.INSTAGRAM) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    val now = System.currentTimeMillis()

    EcoScreen(
        title = "Creator Studio",
        subtitle = "Images, captions, scripts — real providers, honest labels.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EcoChip("Image", mode == CreatorMode.IMAGE) { mode = CreatorMode.IMAGE }
                        EcoChip("Caption", mode == CreatorMode.CAPTION) { mode = CreatorMode.CAPTION }
                        EcoChip("Script", mode == CreatorMode.SCRIPT) { mode = CreatorMode.SCRIPT }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EcoChip("Titles", mode == CreatorMode.TITLE) { mode = CreatorMode.TITLE }
                        EcoChip("Hashtags", mode == CreatorMode.HASHTAGS) { mode = CreatorMode.HASHTAGS }
                        EcoChip("Video plan", mode == CreatorMode.VIDEO_PLAN) { mode = CreatorMode.VIDEO_PLAN }
                        EcoChip("Post pack", mode == CreatorMode.POST_PACK) { mode = CreatorMode.POST_PACK }
                    }
                    Spacer(Modifier.height(12.dp))
                    EcoTextField(
                        prompt,
                        { prompt = it },
                        when (mode) {
                            CreatorMode.IMAGE -> "Describe the image…"
                            CreatorMode.VIDEO_PLAN -> "Describe your video idea…"
                            else -> "What is the post about?"
                        },
                        singleLine = false,
                        minLines = 2,
                    )
                    if (mode == CreatorMode.IMAGE) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                            listOf("Square 1:1", "Portrait 9:16", "Wide 16:9").forEach { label ->
                                EcoChip(label, aspect == label) { aspect = label }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        EcoBody(
                            "Provider: Pollinations (free, no key). If the service is down, " +
                                "you will see the real error — never a fake image.",
                            dim = true,
                        )
                    }
                    if (mode == CreatorMode.VIDEO_PLAN) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            EcoStatusPill("VIDEO GENERATION: NOT CONFIGURED", ready = false)
                        }
                        Spacer(Modifier.height(6.dp))
                        EcoBody(
                            "No working free text-to-video provider is configured, so Iris " +
                                "will not pretend to render video. Instead you get a full " +
                                "script, scene-by-scene plan and a ready generation prompt.",
                            dim = true,
                        )
                    }
                    if (mode == CreatorMode.POST_PACK) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody(
                            "Cross-app flow: caption + hashtags first, then a matching image, " +
                                "both saved to the project. You preview everything below and " +
                                "Iris asks before any sharing — it never auto-posts.",
                            dim = true,
                        )
                    }
                    if (projects.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        EcoBody("Save into project:", dim = true)
                        Spacer(Modifier.height(6.dp))
                        Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                            EcoChip("None", projectId.isEmpty()) { projectId = "" }
                            projects.forEach { project ->
                                EcoChip(project.name.take(16), projectId == project.id) {
                                    projectId = project.id
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    EcoPrimaryButton(
                        text = if (busy) "Creating…" else "Create",
                        enabled = !busy && prompt.isNotBlank(),
                    ) {
                        busy = true
                        status = ""
                        scope.launch {
                            // finally: a thrown provider error must never
                            // leave the button stuck on "Creating…".
                            try {
                                status = create(context, mode, prompt.trim(), aspect, projectId)
                            } catch (t: Throwable) {
                                if (t is kotlinx.coroutines.CancellationException) throw t
                                status = "Creation failed: ${t.message ?: "unknown error"}"
                            } finally {
                                busy = false
                            }
                        }
                    }
                    if (status.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        EcoBody(status)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        item { EcoSectionLabel("Generation history (${creative.size})") }
        if (creative.isEmpty()) {
            item {
                EcoEmptyState(
                    Icons.Outlined.Palette,
                    "Nothing created yet",
                    "Your images, captions and scripts will be saved here with their prompts.",
                )
            }
        }
        items(creative, key = { it.id }) { item ->
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle(item.kind.lowercase().replaceFirstChar { it.uppercase() })
                            EcoBody(
                                "${item.providerLabel} · ${EcosystemLogic.relativeTime(item.createdAtEpochMs, now)}",
                                dim = true,
                            )
                        }
                        EcoDeleteIcon { deleteId = item.id }
                    }
                    Spacer(Modifier.height(6.dp))
                    EcoBody("Prompt: ${item.prompt}", dim = true)
                    if (item.filePath.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        EcoLocalImage(
                            path = item.filePath,
                            modifier = Modifier.fillMaxWidth().height(260.dp),
                        )
                    }
                    if (item.output.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody(item.output)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoButton("Share / post…") { shareItem = item }
                        EcoButton("Save as note") {
                            EcosystemStore.addNote(
                                context,
                                projectId = item.projectId,
                                title = item.prompt.take(48),
                                body = item.output.ifBlank { "Image prompt: ${item.prompt}" },
                                sourceLabel = "Saved from Creator Studio",
                            )
                            status = "Saved as a workspace note."
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    shareItem?.let { item ->
        // Caption pairing: a Post pack saves caption + image as siblings in
        // the same project; share them together instead of photo-only.
        val caption = item.output.ifBlank {
            // Pair with the caption written for THIS prompt (post pack
            // siblings share it); an unrelated older caption from the same
            // project must never ride along on a post unnoticed. The
            // confirmation dialog previews it either way.
            creative.firstOrNull {
                it.kind == EcoCreativeKind.CAPTION.name &&
                    it.prompt == item.prompt &&
                    (item.projectId.isBlank() || it.projectId == item.projectId)
            }?.output.orEmpty()
        }
        val draft = CreationSharer.draft(context, item.filePath, caption, shareTarget)
        val verdict = PostGate.evaluate(draft, userConfirmed = false)
        GlassDialog(
            title = "Post / share this creation?",
            confirmText = when (verdict) {
                is PostGate.Verdict.Blocked -> "Use ${verdict.fallback.label}"
                else -> "Yes, continue"
            },
            onConfirm = {
                // Blocked target (e.g. app not installed): switch to the
                // working fallback and let the user confirm that instead —
                // never silently reroute a post.
                if (verdict is PostGate.Verdict.Blocked) {
                    shareTarget = verdict.fallback
                } else {
                    scope.launch {
                        val outcome = try {
                            withContext(Dispatchers.IO) {
                                CreationSharer.execute(context, draft, userConfirmed = true)
                            }
                        } catch (t: Throwable) {
                            if (t is kotlinx.coroutines.CancellationException) throw t
                            CreationSharer.Outcome(
                                false, "Share failed: ${t.message ?: "unknown error"}",
                            )
                        }
                        status = outcome.message
                        EcosystemStore.audit(
                            context, "Creator Studio",
                            "Share to ${shareTarget.label}",
                            item.prompt.take(60),
                            outcome = if (outcome.ok) "ok" else "failed",
                        )
                    }
                    shareItem = null
                }
            },
            onDismiss = { shareItem = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EcoBody(
                    "Iris never posts automatically. Choose where it goes — " +
                        "the final Post/Send tap inside that app stays yours.",
                    dim = true,
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PostGate.Target.entries.forEach { target ->
                        EcoChip(target.label, shareTarget == target) {
                            shareTarget = target
                        }
                    }
                }
                when (verdict) {
                    is PostGate.Verdict.NeedsConfirmation -> EcoBody(verdict.question)
                    is PostGate.Verdict.Blocked -> EcoBody(verdict.reason)
                    PostGate.Verdict.Ready -> EcoBody("Ready.")
                }
            }
        }
    }
    deleteId?.let { id ->
        EcoConfirmDialog(
            title = "Delete creation?",
            message = "This removes it from history and deletes the generated image file, if any.",
            confirmText = "Delete",
            danger = true,
            onConfirm = {
                EcosystemStore.deleteCreative(context, id)
                deleteId = null
            },
            onDismiss = { deleteId = null },
        )
    }
}

private suspend fun create(
    context: android.content.Context,
    mode: CreatorMode,
    prompt: String,
    aspect: String,
    projectId: String,
): String {
    if (mode == CreatorMode.IMAGE) {
        val (width, height) = when (aspect) {
            "Portrait 9:16" -> 720 to 1_280
            "Wide 16:9" -> 1_280 to 720
            else -> 1_024 to 1_024
        }
        val file = File(EcosystemStore.filesDir(context), "creative-${System.currentTimeMillis()}.jpg")
        return EcosystemAi.fetchPollinationsImage(prompt, width, height, file).fold(
            onSuccess = {
                EcosystemStore.addCreative(
                    context,
                    EcoCreative(
                        id = EcosystemStore.newId(),
                        projectId = projectId,
                        kind = EcoCreativeKind.IMAGE.name,
                        prompt = prompt,
                        filePath = it.absolutePath,
                        providerLabel = "Pollinations (free)",
                        createdAtEpochMs = System.currentTimeMillis(),
                    ),
                )
                EcosystemStore.audit(context, "Creator Studio", "Image created", prompt.take(60))
                "Image created and saved below."
            },
            onFailure = { "Image generation failed: ${it.message}" },
        )
    }

    if (mode == CreatorMode.POST_PACK) {
        // Project → caption/hashtags → image → preview → ask before posting.
        val textResult = EcosystemAi.completeText(
            context,
            "Write a caption, a title and 12 hashtags for a social post about: $prompt. " +
                "Separate them clearly.",
            temperature = 0.7,
        )
        val caption = when (textResult) {
            is EcosystemAi.TextResult.Ok -> textResult.text
            is EcosystemAi.TextResult.NotConfigured -> return textResult.message
            is EcosystemAi.TextResult.Failed -> return textResult.message
        }
        EcosystemStore.addCreative(
            context,
            EcoCreative(
                id = EcosystemStore.newId(),
                projectId = projectId,
                kind = EcoCreativeKind.CAPTION.name,
                prompt = prompt,
                output = caption,
                providerLabel = (textResult as EcosystemAi.TextResult.Ok).providerLabel,
                createdAtEpochMs = System.currentTimeMillis(),
            ),
        )
        val file = File(EcosystemStore.filesDir(context), "creative-${System.currentTimeMillis()}.jpg")
        return EcosystemAi.fetchPollinationsImage(prompt, 1_024, 1_024, file).fold(
            onSuccess = {
                EcosystemStore.addCreative(
                    context,
                    EcoCreative(
                        id = EcosystemStore.newId(),
                        projectId = projectId,
                        kind = EcoCreativeKind.IMAGE.name,
                        prompt = prompt,
                        filePath = it.absolutePath,
                        providerLabel = "Pollinations (free)",
                        createdAtEpochMs = System.currentTimeMillis(),
                    ),
                )
                EcosystemStore.audit(context, "Creator Studio", "Post pack created", prompt.take(60))
                "Post pack ready below — preview it, then tap Share / post. Iris will ask first."
            },
            onFailure = {
                "Caption and hashtags saved below, but the image failed: ${it.message}"
            },
        )
    }

    val instruction = when (mode) {
        CreatorMode.CAPTION ->
            "Write 3 caption options for a social post about: $prompt. " +
                "Keep each under 40 words, natural and human."
        CreatorMode.SCRIPT ->
            "Write a short video script (hook, scenes with dialogue, ending) for: $prompt. " +
                "Keep it under 60 seconds when spoken."
        CreatorMode.TITLE ->
            "Write 8 catchy, honest titles for: $prompt. No clickbait lies."
        CreatorMode.HASHTAGS ->
            "Write 15 relevant hashtags for: $prompt. Mix broad and niche."
        CreatorMode.VIDEO_PLAN ->
            "Create a video production plan for: $prompt. Include: 1) full script, " +
                "2) scene-by-scene shot list with timing, 3) one ready-to-paste " +
                "text-to-video generation prompt per scene, 4) caption and hashtags. " +
                "Note clearly that actual video rendering is NOT CONFIGURED in Iris."
        CreatorMode.IMAGE, CreatorMode.POST_PACK -> prompt
    }
    return when (val result = EcosystemAi.completeText(context, instruction, temperature = 0.7)) {
        is EcosystemAi.TextResult.Ok -> {
            EcosystemStore.addCreative(
                context,
                EcoCreative(
                    id = EcosystemStore.newId(),
                    projectId = projectId,
                    kind = mode.kind.name,
                    prompt = prompt,
                    output = result.text,
                    providerLabel = result.providerLabel,
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            EcosystemStore.audit(context, "Creator Studio", "${mode.label} created", prompt.take(60))
            "${mode.label} created and saved below."
        }
        is EcosystemAi.TextResult.NotConfigured -> result.message
        is EcosystemAi.TextResult.Failed -> result.message
    }
}

