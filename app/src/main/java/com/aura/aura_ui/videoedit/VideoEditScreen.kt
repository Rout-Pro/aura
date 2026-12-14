package com.aura.aura_ui.videoedit

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.creatorpost.PostGate
import com.aura.aura_ui.creatorpost.VideoSharer
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoConfirmDialog
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoScreen
import com.aura.aura_ui.ecosystem.EcoSectionLabel
import com.aura.aura_ui.ecosystem.EcoStatusPill
import com.aura.aura_ui.ecosystem.EcoTextField
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.presentation.components.LiquidGlass
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Video Auto-Edit (Iris v19): pick a video, Iris cuts the silence,
 * crops to 9:16 Shorts, burns captions (on-device speech model when
 * downloaded, otherwise the user's own text — labelled honestly),
 * suggests a title/hashtags, and exports a real MP4 to the place the
 * user chooses. Sharing afterwards goes through the same confirmation
 * gate as photo posting; nothing is posted without a yes.
 */
private enum class CaptionMode { AUTO, MANUAL, NONE }

@Composable
fun VideoEditScreen(onBack: () -> Unit, initialUri: Uri? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceUri by remember { mutableStateOf(initialUri) }
    var info by remember { mutableStateOf<VideoInfo?>(null) }
    var message by remember { mutableStateOf("") }

    var silenceCut by remember { mutableStateOf(true) }
    var shortsCrop by remember { mutableStateOf(true) }
    var captionMode by remember { mutableStateOf(CaptionMode.AUTO) }
    var manualCaption by remember { mutableStateOf("") }

    var busyLabel by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val cancelFlag = remember { AtomicBoolean(false) }

    var segments by remember { mutableStateOf<List<KeepSegment>?>(null) }
    var cues by remember { mutableStateOf<List<CaptionCue>>(emptyList()) }
    var captionSource by remember { mutableStateOf(CaptionSource.NONE) }
    var planSummary by remember { mutableStateOf("") }
    var suggestion by remember { mutableStateOf<TitleSuggester.Suggestion?>(null) }
    var shareCaption by remember { mutableStateOf("") }

    var exportedUri by remember { mutableStateOf<Uri?>(null) }
    var exportSummary by remember { mutableStateOf("") }
    var shareTarget by remember { mutableStateOf<PostGate.Target?>(null) }

    // v26 Chat Hub: a video handed over from chat is probed at once.
    androidx.compose.runtime.LaunchedEffect(initialUri) {
        val uri = initialUri ?: return@LaunchedEffect
        message = "Video padh rahi hoon…"
        when (val result = withContext(Dispatchers.IO) { VideoProbe.probe(context, uri) }) {
            is VideoProbe.Result.Ok -> { info = result.info; message = "" }
            is VideoProbe.Result.Failed -> message = result.reason
        }
    }

    val pickVideo = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        sourceUri = uri
        info = null
        segments = null
        exportedUri = null
        exportSummary = ""
        message = "Video padh rahi hoon…"
        scope.launch {
            when (val result = withContext(Dispatchers.IO) { VideoProbe.probe(context, uri) }) {
                is VideoProbe.Result.Ok -> {
                    info = result.info
                    message = ""
                }
                is VideoProbe.Result.Failed -> message = result.reason
            }
        }
    }

    fun analyze() {
        val uri = sourceUri ?: return
        val video = info ?: return
        cancelFlag.set(false)
        busyLabel = "Video samajh rahi hoon (silence + caption)…"
        progress = 0f
        segments = null
        exportedUri = null
        scope.launch {
            val outcome = withContext(Dispatchers.Default) {
                // 1) Silence plan.
                val kept: List<KeepSegment>
                var note = ""
                if (silenceCut && video.hasAudio) {
                    when (val r = SilenceAnalyzer.analyze(
                        context, uri, video.durationMs, cancelFlag,
                    ) { p -> progress = p * 0.5f }) {
                        is SilenceAnalyzer.Result.Done -> kept = r.segments
                        is SilenceAnalyzer.Result.NoAudio -> {
                            kept = r.segments
                            note = "Awaaz nahi hai, silence cut nahi hoga. "
                        }
                        SilenceAnalyzer.Result.Cancelled -> return@withContext "cancelled"
                        is SilenceAnalyzer.Result.Failed -> return@withContext r.reason
                    }
                } else {
                    kept = listOf(KeepSegment(0, video.durationMs))
                    if (silenceCut && !video.hasAudio) {
                        note = "Is video mein awaaz nahi hai, silence cut nahi hoga. "
                    }
                }
                val timeline = TimelineMap(kept)

                // 2) Captions.
                var foundCues: List<CaptionCue> = emptyList()
                var source = CaptionSource.NONE
                var transcript = ""
                when (captionMode) {
                    CaptionMode.AUTO -> {
                        when (val r = CaptionTranscriber.transcribe(
                            context, uri, kept, cancelFlag,
                        ) { p -> progress = 0.5f + p * 0.5f }) {
                            is CaptionTranscriber.Result.Done -> {
                                foundCues = CaptionPlanner.remapCues(r.cues, timeline)
                                source = CaptionSource.ON_DEVICE_SPEECH
                                transcript = r.transcript
                            }
                            is CaptionTranscriber.Result.NotConfigured -> {
                                note += r.reason + " "
                            }
                            CaptionTranscriber.Result.Cancelled ->
                                return@withContext "cancelled"
                            is CaptionTranscriber.Result.Failed -> note += r.reason + " "
                        }
                    }
                    CaptionMode.MANUAL -> {
                        foundCues = CaptionPlanner.manualCues(
                            manualCaption, timeline.outputDurationMs,
                        )
                        if (foundCues.isNotEmpty()) source = CaptionSource.MANUAL
                        transcript = manualCaption
                    }
                    CaptionMode.NONE -> Unit
                }

                val titles = TitleSuggester.suggest(
                    video.displayName, transcript, shortsCrop,
                )
                segments = kept
                cues = foundCues
                captionSource = source
                suggestion = titles
                shareCaption = (titles.titles.firstOrNull().orEmpty() + "\n" +
                    titles.hashtags.joinToString(" ")).trim()
                val cutSec = timeline.cutMs / 1000
                planSummary = buildString {
                    append(note)
                    append(
                        "Video ${formatDuration(video.durationMs)} → edit ke baad " +
                            "${formatDuration(timeline.outputDurationMs)}",
                    )
                    if (cutSec > 0) append(" (silence se ${cutSec}s kata)")
                    append(". ")
                    append(
                        when (source) {
                            CaptionSource.ON_DEVICE_SPEECH ->
                                "Caption: on-device speech model se ${foundCues.size} lines. " +
                                    CaptionTranscriber.MODEL_LIMIT_LINE
                            CaptionSource.MANUAL ->
                                "Caption: tumhara likha text, ${foundCues.size} lines " +
                                    "(timing lambai ke hisaab se, boli sunkar nahi)."
                            CaptionSource.NONE -> "Caption: nahi lagega."
                        },
                    )
                }
                "ok"
            }
            busyLabel = null
            message = when (outcome) {
                "ok" -> ""
                "cancelled" -> "Analysis rok diya — kuch change nahi hua."
                else -> outcome
            }
        }
    }

    val createOutput = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("video/mp4"),
    ) { uri ->
        val src = sourceUri
        val video = info
        val kept = segments
        if (uri == null || src == null || video == null || kept == null) {
            if (uri == null) message = "Export ki jagah nahi chuni — kuch export nahi hua."
            return@rememberLauncherForActivityResult
        }
        cancelFlag.set(false)
        busyLabel = "Export ho raha hai… phone garam ho sakta hai, app band mat karna."
        progress = 0f
        exportedUri = null
        exportSummary = ""
        scope.launch {
            val plan = if (shortsCrop) {
                CropMath.shortsPlan(video.displayWidth, video.displayHeight)
            } else {
                CropMath.originalPlan(video.displayWidth, video.displayHeight)
            }
            val result = withContext(Dispatchers.Default) {
                VideoExporter.export(
                    context, src, uri, video, kept, plan, cues, cancelFlag,
                ) { p -> progress = p }
            }
            busyLabel = null
            when (result) {
                is VideoExporter.Result.Success -> {
                    exportedUri = uri
                    exportSummary = buildString {
                        append(
                            "Export ho gaya — ${formatDuration(result.outputDurationMs)} " +
                                "ki video tumhari chuni jagah par save hai",
                        )
                        if (result.cutMs > 0) append(", ${result.cutMs / 1000}s silence kata")
                        append(".")
                        result.audioNote?.let { append(" $it") }
                    }
                    message = ""
                }
                VideoExporter.Result.Cancelled -> {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    message = "Export rok diya — aadhi file delete kar di, kuch save nahi hua."
                }
                is VideoExporter.Result.Failed -> {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    message = result.reason + " Aadhi file delete kar di."
                }
            }
        }
    }

    EcoScreen(
        title = "Video Auto-Edit",
        subtitle = "Silence cut, Shorts crop and captions — on this phone.",
        onBack = onBack,
    ) {
        item { EcoSectionLabel("1 · Video chuno") }
        item {
            EcoCard {
                Column {
                    val video = info
                    if (video == null) {
                        EcoBody(
                            "Apni video chuno — Iris silence kaategi, 9:16 Shorts " +
                                "crop karegi aur caption lagayegi. Sab kaam phone " +
                                "ke andar hota hai, video kahin upload nahi hoti.",
                        )
                    } else {
                        EcoTitle(video.displayName)
                        Spacer(Modifier.height(6.dp))
                        EcoBody(
                            "${formatDuration(video.durationMs)} · " +
                                "${video.displayWidth}×${video.displayHeight} · " +
                                if (video.hasAudio) "awaaz hai" else "awaaz nahi hai",
                            dim = true,
                        )
                        if (video.durationMs > 10 * 60_000L) {
                            Spacer(Modifier.height(6.dp))
                            EcoBody(
                                "Ye lambi video hai — analysis aur export mein " +
                                    "time aur battery lagegi. Charger laga lo to behtar.",
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    EcoPrimaryButton(
                        if (video == null) "Video chuno" else "Doosri video chuno",
                        enabled = busyLabel == null,
                    ) {
                        pickVideo.launch(arrayOf("video/*"))
                    }
                }
            }
        }

        if (info != null) {
            item { EcoSectionLabel("2 · Edit options") }
            item {
                EcoCard {
                    Column {
                        ToggleRow(
                            title = "Silence kaato",
                            body = "Jahan boli nahi hai woh hissa kat jayega.",
                            checked = silenceCut,
                            enabled = busyLabel == null,
                        ) { silenceCut = it; segments = null }
                        Spacer(Modifier.height(12.dp))
                        ToggleRow(
                            title = "Shorts 9:16 crop",
                            body = "Beech se vertical crop — Shorts/Reels ke liye.",
                            checked = shortsCrop,
                            enabled = busyLabel == null,
                        ) { shortsCrop = it }
                        Spacer(Modifier.height(14.dp))
                        EcoTitle("Caption")
                        Spacer(Modifier.height(8.dp))
                        Row {
                            EcoButton(
                                "Auto (speech)",
                                enabled = busyLabel == null,
                            ) { captionMode = CaptionMode.AUTO; segments = null }
                            Spacer(Modifier.width(8.dp))
                            EcoButton(
                                "Mera text",
                                enabled = busyLabel == null,
                            ) { captionMode = CaptionMode.MANUAL; segments = null }
                            Spacer(Modifier.width(8.dp))
                            EcoButton(
                                "Nahi",
                                enabled = busyLabel == null,
                            ) { captionMode = CaptionMode.NONE; segments = null }
                        }
                        Spacer(Modifier.height(8.dp))
                        EcoBody(
                            when (captionMode) {
                                CaptionMode.AUTO ->
                                    if (CaptionTranscriber.isConfigured(context)) {
                                        CaptionTranscriber.MODEL_LIMIT_LINE
                                    } else {
                                        CaptionTranscriber.NOT_CONFIGURED_LINE
                                    }
                                CaptionMode.MANUAL ->
                                    "Neeche jo likhoge wohi caption banega. Timing " +
                                        "text ki lambai se lagegi — Iris boli sunkar " +
                                        "timing nahi milati, isliye ise manual " +
                                        "caption kaha jata hai."
                                CaptionMode.NONE -> "Video par koi caption nahi lagega."
                            },
                            dim = true,
                        )
                        if (captionMode == CaptionMode.MANUAL) {
                            Spacer(Modifier.height(10.dp))
                            EcoTextField(
                                value = manualCaption,
                                onValueChange = { manualCaption = it; segments = null },
                                placeholder = "Caption text yahan likho…",
                                singleLine = false,
                                minLines = 3,
                            )
                        }
                    }
                }
            }

            item { EcoSectionLabel("3 · Plan aur export") }
            item {
                EcoCard {
                    Column {
                        if (busyLabel != null) {
                            EcoBody(busyLabel!!)
                            Spacer(Modifier.height(10.dp))
                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                                color = LiquidGlass.AccentGreen,
                            )
                            Spacer(Modifier.height(12.dp))
                            EcoButton("Roko (Cancel)") { cancelFlag.set(true) }
                        } else if (segments == null) {
                            EcoBody(
                                "Pehle Iris video ko samjhegi aur edit plan " +
                                    "dikhayegi — export uske baad, tumhari marzi se.",
                            )
                            Spacer(Modifier.height(12.dp))
                            EcoPrimaryButton("Edit plan banao") { analyze() }
                        } else {
                            EcoBody(planSummary)
                            if (cues.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                EcoBody(
                                    "Caption preview: " +
                                        cues.take(3).joinToString(" · ") { "\"${it.text}\"" },
                                    dim = true,
                                )
                            }
                            suggestion?.let { s ->
                                Spacer(Modifier.height(10.dp))
                                EcoTitle("Title / hashtag sujhaav")
                                Spacer(Modifier.height(4.dp))
                                EcoBody(
                                    s.titles.joinToString("\n") { "• $it" } +
                                        "\n" + s.hashtags.joinToString(" "),
                                    dim = true,
                                )
                                EcoBody(
                                    "Ye sujhaav shabdon se bana hai — Iris ne video " +
                                        "dekhkar samjha nahi hai.",
                                    dim = true,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            EcoPrimaryButton("Export karo (jagah chuno)") {
                                val base = info?.displayName
                                    ?.substringBeforeLast('.')?.ifBlank { "iris-video" }
                                    ?: "iris-video"
                                createOutput.launch("$base-iris-edit.mp4")
                            }
                            Spacer(Modifier.height(8.dp))
                            EcoButton("Plan dobara banao") { analyze() }
                        }
                        if (exportSummary.isNotBlank()) {
                            Spacer(Modifier.height(12.dp))
                            EcoStatusPill("EXPORT DONE", ready = true)
                            Spacer(Modifier.height(8.dp))
                            EcoBody(exportSummary)
                        }
                    }
                }
            }

            if (exportedUri != null) {
                item { EcoSectionLabel("4 · Share (tumhari marzi se)") }
                item {
                    EcoCard {
                        Column {
                            EcoBody(
                                "Caption check karke bhejo. Iris app kholkar video " +
                                    "taiyaar karegi — aakhri Post/Send tum daboge. " +
                                    "Bina tumhare haan kahe kuch post nahi hota.",
                            )
                            Spacer(Modifier.height(10.dp))
                            EcoTextField(
                                value = shareCaption,
                                onValueChange = { shareCaption = it },
                                placeholder = "Caption / title + hashtags",
                                singleLine = false,
                                minLines = 2,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row {
                                EcoButton("Instagram") {
                                    shareTarget = PostGate.Target.INSTAGRAM
                                }
                                Spacer(Modifier.width(8.dp))
                                EcoButton("WhatsApp") {
                                    shareTarget = PostGate.Target.WHATSAPP
                                }
                                Spacer(Modifier.width(8.dp))
                                EcoButton("Share sheet") {
                                    shareTarget = PostGate.Target.SYSTEM_SHARE
                                }
                            }
                        }
                    }
                }
            }
        }

        if (message.isNotBlank()) {
            item {
                EcoCard { EcoBody(message) }
            }
        }
    }

    shareTarget?.let { target ->
        EcoConfirmDialog(
            title = "${target.label} par bhejoon?",
            message = "Video aur caption ke saath ${target.label} khulega. " +
                "Aakhri Post/Send wala button wahan tumhe khud dabana hoga.\n\n" +
                "Caption: \"${shareCaption.take(160)}\"",
            confirmText = "Haan, kholo",
            onConfirm = {
                val uri = exportedUri
                shareTarget = null
                if (uri != null) {
                    message = VideoSharer.share(
                        context, uri, shareCaption, target, userConfirmed = true,
                    ).message
                }
            },
            onDismiss = { shareTarget = null },
        )
    }
}

@Composable
private fun ToggleRow(
    title: String,
    body: String,
    checked: Boolean,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            EcoTitle(title)
            Spacer(Modifier.height(2.dp))
            EcoBody(body, dim = true)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val min = totalSec / 60
    val sec = totalSec % 60
    return if (min > 0) "${min}m ${sec}s" else "${sec}s"
}
