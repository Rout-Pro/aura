package com.aura.aura_ui.ecosystem

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.R
import com.aura.aura_ui.audio.AuraTTSManager
import com.aura.aura_ui.creatorpost.CreationSharer
import com.aura.aura_ui.creatorpost.PostGate
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ============================================================================
// VISUAL HUB (v28) — original Iris feature inspired by the "ask out
// loud, see it drawn while it is explained" idea. No copied design,
// avatar art or code. Real providers only: Pollinations image
// generation (same as Creator Studio), the configured brain for the
// explanation, AuraTTSManager sentence-wise speech. The image is
// AI-generated first, then progressively revealed in step with the
// spoken sentences — the UI says so honestly; it is not fake
// hand-drawing. No brain key = honest NOT CONFIGURED explanation
// state, never an invented explanation.
// ============================================================================

/** Pure Visual Hub logic, unit-tested. */
object VisualHubLogic {

    val EXAMPLES: List<String> = listOf(
        "Draw a rocket blueprint",
        "Show how a black hole bends light",
        "Look inside a fusion reactor",
        "Show the human heart and how it pumps",
        "Show our solar system",
        "How does a rainbow form?",
    )

    /** Image-generation prompt: clear labelled educational visual. */
    fun imagePrompt(topic: String): String =
        "Clear educational illustration of: ${topic.trim()}. " +
            "Detailed, labelled diagram style, dark background, glowing accents, " +
            "high quality, no watermark"

    /** Explanation prompt for the configured brain. */
    fun explanationPrompt(topic: String): String =
        "Explain this topic in simple Roman Hinglish (Hindi written in English letters), " +
            "the way a friendly teacher explains while showing a picture: ${topic.trim()}. " +
            "Write exactly 6 short sentences, one idea per sentence, no bullet points, " +
            "no headings, no markdown. Start directly with the explanation."

    /** Split an explanation into speakable sentences. */
    fun sentences(text: String): List<String> =
        text.replace("\n", " ")
            .split(Regex("""(?<=[.!?।])\s+"""))
            .map { it.trim() }
            .filter { it.length > 2 }

    /** Reveal fraction after [spoken] of [total] sentences (0..1). */
    fun revealFraction(spoken: Int, total: Int): Float =
        if (total <= 0) 1f else (spoken.toFloat() / total.toFloat()).coerceIn(0f, 1f)

    /** Voice/text phrases that mean "open Visual Hub". */
    fun isVisualHubRequest(text: String): Boolean {
        val lower = text.lowercase()
        return listOf(
            "visual hub", "tasveer bana kar samjhao", "tasveer bana ke samjhao",
            "drawing bana kar samjhao", "bana kar samjhao", "draw karke samjhao",
            "dikhakar samjhao", "dikha kar samjhao",
        ).any { it in lower }
    }
}

private enum class VisualState { IDLE, GENERATING, READY, ERROR }

@Composable
fun VisualHubScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val creative by EcosystemStore.creative.collectAsStateWithLifecycle()
    val history = creative.filter { it.kind == EcoCreativeKind.VISUAL.name }

    var prompt by remember { mutableStateOf("") }
    var state by remember { mutableStateOf(VisualState.IDLE) }
    var status by remember { mutableStateOf("") }
    var imagePath by remember { mutableStateOf("") }
    var explanation by remember { mutableStateOf("") }
    var explanationNote by remember { mutableStateOf("") }
    var speaking by remember { mutableStateOf(false) }
    var spokenCount by remember { mutableIntStateOf(0) }
    var sentenceTotal by remember { mutableIntStateOf(0) }
    var fullscreen by remember { mutableStateOf(false) }
    var clearConfirm by remember { mutableStateOf(false) }
    var classicOrb by remember {
        mutableStateOf(
            context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
                .getBoolean("visual_hub_classic_orb", false),
        )
    }
    var generationJob by remember { mutableStateOf<Job?>(null) }
    val tts = remember { AuraTTSManager(context) }
    DisposableEffect(Unit) {
        onDispose {
            generationJob?.cancel()
            tts.stop()
            tts.release()
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val heard = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!heard.isNullOrBlank()) {
                prompt = heard
                generateVisual(
                    context, scope, heard,
                    onState = { state = it },
                    onStatus = { status = it },
                    onImage = { imagePath = it },
                    onExplanation = { text, note ->
                        explanation = text
                        explanationNote = note
                    },
                    onJob = { generationJob = it },
                    speak = { text ->
                        speakExplanation(
                            context, tts, text,
                            onSpeaking = { speaking = it },
                            onProgress = { spoken, total ->
                                spokenCount = spoken
                                sentenceTotal = total
                            },
                        )
                    },
                    onResetProgress = { spokenCount = 0; sentenceTotal = 0 },
                )
            }
        }
    }

    fun ask(topic: String) {
        if (topic.isBlank()) return
        prompt = topic
        generateVisual(
            context, scope, topic,
            onState = { state = it },
            onStatus = { status = it },
            onImage = { imagePath = it },
            onExplanation = { text, note ->
                explanation = text
                explanationNote = note
            },
            onJob = { generationJob = it },
            speak = { text ->
                speakExplanation(
                    context, tts, text,
                    onSpeaking = { speaking = it },
                    onProgress = { spoken, total ->
                        spokenCount = spoken
                        sentenceTotal = total
                    },
                )
            },
            onResetProgress = { spokenCount = 0; sentenceTotal = 0 },
        )
    }

    EcoScreen(
        title = "Visual Hub",
        subtitle = "Ask out loud — Sora generates a visual and explains it.",
        onBack = onBack,
    ) {
        item {
            EcoCard {
                Column {
                    // Iris Orb header with real speaking glow + style toggle.
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .border(
                                    2.dp,
                                    if (speaking) Color(0xFF2EE66B) else LiquidGlass.StrokeSoft,
                                    CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (classicOrb) {
                                Box(
                                    Modifier.fillMaxSize().background(
                                        Brush.sweepGradient(
                                            listOf(
                                                Color(0xFF57C7E8), Color(0xFFB79CFF),
                                                Color(0xFFFF7AC3), Color(0xFF57C7E8),
                                            ),
                                        ),
                                    ),
                                )
                            } else {
                                Image(
                                    painter = painterResource(R.drawable.iris_orb_character),
                                    contentDescription = "Sora",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                        Spacer(Modifier.size(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            EcoTitle("What do you want to see?")
                            EcoBody(
                                when {
                                    speaking -> "Sora is speaking…"
                                    state == VisualState.GENERATING ->
                                        "Generating your visual…"
                                    else -> "Ask by voice or text. Sora draws it here " +
                                        "as she explains."
                                },
                                dim = true,
                            )
                        }
                        EcoChip(if (classicOrb) "Classic" else "Character", classicOrb) {
                            classicOrb = !classicOrb
                            context.getSharedPreferences("aura_settings", Context.MODE_PRIVATE)
                                .edit()
                                .putBoolean("visual_hub_classic_orb", classicOrb)
                                .apply()
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    EcoTextField(
                        prompt,
                        { prompt = it },
                        "What do you want to see?",
                        singleLine = false,
                        minLines = 2,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EcoPrimaryButton(
                            text = if (state == VisualState.GENERATING) {
                                "Generating…"
                            } else {
                                "Draw & explain"
                            },
                            enabled = state != VisualState.GENERATING && prompt.isNotBlank(),
                        ) { ask(prompt.trim()) }
                        EcoButton("🎤 Ask by voice") {
                            runCatching {
                                micLauncher.launch(
                                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                        putExtra(
                                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                        )
                                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                                        putExtra(
                                            RecognizerIntent.EXTRA_PROMPT,
                                            "What do you want to see?",
                                        )
                                    },
                                )
                            }.onFailure {
                                status = "Voice input is not available on this phone."
                            }
                        }
                        if (state == VisualState.GENERATING) {
                            EcoButton("Cancel") {
                                generationJob?.cancel()
                                state = VisualState.IDLE
                                status = "Generation cancelled."
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VisualHubLogic.EXAMPLES.forEach { example ->
                            EcoChip(example, prompt == example) { ask(example) }
                        }
                    }
                    if (status.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        EcoBody(status)
                        if (state == VisualState.ERROR && prompt.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            EcoButton("Retry") { ask(prompt.trim()) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (imagePath.isNotBlank()) {
            item {
                EcoCard {
                    Column {
                        val reveal by animateFloatAsState(
                            targetValue = if (sentenceTotal == 0) {
                                1f
                            } else {
                                VisualHubLogic.revealFraction(spokenCount, sentenceTotal)
                                    .coerceAtLeast(0.18f)
                            },
                            animationSpec = tween(durationMillis = 900),
                            label = "visualReveal",
                        )
                        VisualCanvas(
                            path = imagePath,
                            reveal = reveal,
                            modifier = Modifier.fillMaxWidth().height(320.dp),
                        )
                        Spacer(Modifier.height(8.dp))
                        EcoBody(
                            "AI-generated image (Pollinations), revealed as Sora explains. " +
                                "Pinch to zoom, drag to pan, double-tap to reset.",
                            dim = true,
                        )
                        if (explanationNote.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            EcoBody(explanationNote)
                        }
                        if (explanation.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            EcoBody(explanation)
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (speaking) {
                                EcoButton("Stop speaking") {
                                    tts.stop()
                                    speaking = false
                                    spokenCount = sentenceTotal
                                }
                            } else if (explanation.isNotBlank()) {
                                EcoButton("Explain again") {
                                    speakExplanation(
                                        context, tts, explanation,
                                        onSpeaking = { speaking = it },
                                        onProgress = { spoken, total ->
                                            spokenCount = spoken
                                            sentenceTotal = total
                                        },
                                    )
                                }
                            }
                            EcoButton("Regenerate") { ask(prompt.trim()) }
                            EcoButton("Fullscreen") { fullscreen = true }
                            EcoButton("Save to gallery") {
                                scope.launch {
                                    val outcome = withContext(Dispatchers.IO) {
                                        CreationSharer.execute(
                                            context,
                                            CreationSharer.draft(
                                                context, imagePath, prompt,
                                                PostGate.Target.SAVE_GALLERY,
                                            ),
                                            userConfirmed = true,
                                        )
                                    }
                                    status = outcome.message
                                }
                            }
                            EcoButton("Share") {
                                scope.launch {
                                    val outcome = withContext(Dispatchers.IO) {
                                        CreationSharer.execute(
                                            context,
                                            CreationSharer.draft(
                                                context, imagePath, prompt,
                                                PostGate.Target.SYSTEM_SHARE,
                                            ),
                                            userConfirmed = true,
                                        )
                                    }
                                    status = outcome.message
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    EcoSectionLabel("Past visuals (${history.size})")
                }
                if (history.isNotEmpty()) {
                    EcoButton("Clear history") { clearConfirm = true }
                }
            }
        }
        if (history.isEmpty()) {
            item {
                EcoEmptyState(
                    Icons.Outlined.AutoAwesome,
                    "No visuals yet",
                    "Ask for a rocket blueprint, a black hole, the human heart — " +
                        "your visuals will be saved here on this phone.",
                )
            }
        }
        items(history, key = { it.id }) { item ->
            EcoCard {
                Column {
                    EcoTitle(item.prompt)
                    EcoBody(item.providerLabel, dim = true)
                    if (item.filePath.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Box(
                            Modifier.clickable {
                                prompt = item.prompt
                                imagePath = item.filePath
                                explanation = item.output
                                explanationNote = ""
                                spokenCount = 0
                                sentenceTotal = 0
                                state = VisualState.READY
                            },
                        ) {
                            EcoLocalImage(
                                path = item.filePath,
                                modifier = Modifier.fillMaxWidth().height(180.dp),
                            )
                        }
                    }
                    if (item.output.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        EcoBody(item.output, dim = true)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }

    if (fullscreen && imagePath.isNotBlank()) {
        Dialog(onDismissRequest = { fullscreen = false }) {
            Box(
                Modifier.fillMaxSize().background(Color.Black)
                    .clickable { fullscreen = false },
                contentAlignment = Alignment.Center,
            ) {
                VisualCanvas(
                    path = imagePath,
                    reveal = 1f,
                    modifier = Modifier.fillMaxWidth().height(520.dp),
                )
            }
        }
    }
    if (clearConfirm) {
        EcoConfirmDialog(
            title = "Clear visual history?",
            message = "This deletes ${history.size} saved visual(s) and their image files " +
                "from this phone. This cannot be undone.",
            confirmText = "Clear history",
            danger = true,
            onConfirm = {
                history.forEach { EcosystemStore.deleteCreative(context, it.id) }
                clearConfirm = false
                status = "Visual history cleared."
            },
            onDismiss = { clearConfirm = false },
        )
    }
}

/** Image with progressive reveal + pinch zoom / pan / double-tap reset. */
@Composable
private fun VisualCanvas(path: String, reveal: Float, modifier: Modifier = Modifier) {
    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        scale = (scale * zoomChange).coerceIn(1f, 4f)
        offset = if (scale <= 1f) Offset.Zero else offset + panChange
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clipToBounds()
            .background(LiquidGlass.Fill)
            .pointerInput(path) {
                detectTapGestures(onDoubleTap = {
                    scale = 1f
                    offset = Offset.Zero
                })
            }
            .transformable(transformState),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale * (1.08f - 0.08f * reveal)
                    scaleY = scale * (1.08f - 0.08f * reveal)
                    translationX = offset.x
                    translationY = offset.y
                },
        ) {
            EcoLocalImage(path = path, modifier = Modifier.fillMaxSize())
        }
        // Reveal mask: the not-yet-explained part stays veiled.
        if (reveal < 1f) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(320.dp * (1f - reveal))
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.72f)),
            )
        }
    }
}

private fun generateVisual(
    context: Context,
    scope: kotlinx.coroutines.CoroutineScope,
    topic: String,
    onState: (VisualState) -> Unit,
    onStatus: (String) -> Unit,
    onImage: (String) -> Unit,
    onExplanation: (String, String) -> Unit,
    onJob: (Job?) -> Unit,
    speak: (String) -> Unit,
    onResetProgress: () -> Unit,
) {
    onState(VisualState.GENERATING)
    onStatus("Generating your visual and explanation…")
    onResetProgress()
    val job = scope.launch {
        try {
            val file = File(
                EcosystemStore.filesDir(context),
                "visual-${System.currentTimeMillis()}.jpg",
            )
            val (imageResult, textResult) = coroutineScope {
                val image = async(Dispatchers.IO) {
                    EcosystemAi.fetchPollinationsImage(
                        VisualHubLogic.imagePrompt(topic), 1_024, 1_024, file,
                    )
                }
                val text = async {
                    EcosystemAi.completeText(
                        context, VisualHubLogic.explanationPrompt(topic), temperature = 0.5,
                    )
                }
                image.await() to text.await()
            }
            val imageFile = imageResult.getOrElse { error ->
                onState(VisualState.ERROR)
                onStatus(
                    "Visual generation failed: ${error.message ?: "provider unavailable"}. " +
                        "Check your connection and retry — no fake image was made.",
                )
                return@launch
            }
            onImage(imageFile.absolutePath)
            val (explanation, note, provider) = when (textResult) {
                is EcosystemAi.TextResult.Ok ->
                    Triple(textResult.text, "", textResult.providerLabel)
                is EcosystemAi.TextResult.NotConfigured -> Triple(
                    "",
                    "Explanation NOT CONFIGURED — add your AI key in Agent → Brain " +
                        "and Sora will explain while speaking. The visual above is real.",
                    "Pollinations (free)",
                )
                is EcosystemAi.TextResult.Failed -> Triple(
                    "",
                    "The explanation provider did not answer. The visual above is " +
                        "real; tap Regenerate to try the explanation again.",
                    "Pollinations (free)",
                )
            }
            onExplanation(explanation, note)
            EcosystemStore.addCreative(
                context,
                EcoCreative(
                    id = EcosystemStore.newId(),
                    kind = EcoCreativeKind.VISUAL.name,
                    prompt = topic,
                    output = explanation,
                    filePath = imageFile.absolutePath,
                    providerLabel = "Pollinations (free) · $provider",
                    createdAtEpochMs = System.currentTimeMillis(),
                ),
            )
            EcosystemStore.audit(context, "Visual Hub", "Visual created", topic.take(60))
            onState(VisualState.READY)
            onStatus("Visual ready.")
            if (explanation.isNotBlank()) speak(explanation)
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            onState(VisualState.ERROR)
            onStatus("Visual generation failed: ${t.message ?: "unknown error"}. Retry?")
        }
    }
    onJob(job)
}

/** Speak sentence by sentence; progress drives the reveal + indicator. */
private fun speakExplanation(
    context: Context,
    tts: AuraTTSManager,
    text: String,
    onSpeaking: (Boolean) -> Unit,
    onProgress: (Int, Int) -> Unit,
) {
    val sentences = VisualHubLogic.sentences(text)
    if (sentences.isEmpty()) return
    val voiceId = context
        .getSharedPreferences("aura_voice_settings", Context.MODE_PRIVATE)
        .getString("selected_voice_id", null) ?: "en-US-AriaNeural"
    onSpeaking(true)
    onProgress(0, sentences.size)
    fun speakAt(index: Int) {
        if (index >= sentences.size) {
            onSpeaking(false)
            onProgress(sentences.size, sentences.size)
            return
        }
        tts.speak(
            sentences[index],
            voiceId,
            bypassAutoSpeak = true,
            onComplete = {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    onProgress(index + 1, sentences.size)
                    speakAt(index + 1)
                }
            },
        )
    }
    speakAt(0)
}
