package com.aura.aura_ui.gaming

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Switch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.aura.aura_ui.audio.AuraTTSManager
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.dockBottomClearance
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.ui.theme.Mono
import com.aura.aura_ui.voice.ListeningRangePrefs
import com.aura.aura_ui.voice.neural.NeuralVoiceCatalog
import java.util.Locale

private val Pink = Color(0xFFFF6FAE)
private val Violet = Color(0xFF9A6BFF)
private val Green = Color(0xFF3DDC97)
private val Amber = Color(0xFFFFB84D)

/**
 * Iris v23 — R2 Command / Gaming Companion (approved preview, section 5).
 *
 * While this screen is open Iris listens for the "R2" trigger (echo-locked:
 * mic hard-muted while she speaks + 500 ms cooldown), turns the directive
 * into her own sweet line, and speaks it in the Lovely Sweet voice (Sexy
 * Style optional). Squad chatter without the trigger is ignored; a direct
 * "tu AI hai?" gets the honest AI answer. The text bar sends the same
 * silent command when the mic is not free. Big Mute silences her now.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun R2CompanionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val tts = remember { AuraTTSManager(context) }
    val echoLock = remember { EchoLock() }

    var mood by remember { mutableStateOf(R2Preferences.mood(context)) }
    var voiceStyle by remember { mutableStateOf(R2Preferences.voiceStyle(context)) }
    var sweetness by remember { mutableIntStateOf(R2Preferences.sweetness(context)) }
    var speed by remember { mutableStateOf(R2Preferences.speed(context)) }
    var paused by remember { mutableStateOf(false) }
    var speaking by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var lastLine by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var typed by remember { mutableStateOf("") }
    val ffOn by FfMode.enabled.collectAsState()
    var micGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val recognizerAvailable = remember { SpeechRecognizer.isRecognitionAvailable(context) }

    // Latest values for recognizer callbacks (created once).
    val stateRef = remember { object { var mood = mood; var paused = false } }
    stateRef.mood = mood
    stateRef.paused = paused

    lateinit var startListening: () -> Unit
    lateinit var speakLine: (String) -> Unit

    val recognizer = remember {
        if (recognizerAvailable) {
            runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
        } else {
            null
        }
    }

    fun scheduleRestart(delayMs: Long) {
        mainHandler.postDelayed({
            if (!stateRef.paused && echoLock.canListen(System.currentTimeMillis())) {
                startListening()
            }
        }, delayMs)
    }

    speakLine = { line ->
        val identity = NeuralVoiceCatalog.byId(voiceStyle.identityId)
        echoLock.onSpeakStart()
        speaking = true
        listening = false
        lastLine = line
        // Echo lock: hard-mute STT the moment she starts speaking.
        runCatching { recognizer?.cancel() }
        VoiceStatusRegistry.set(AuraStatus.Speaking)
        tts.speak(
            text = line,
            voiceId = identity.offline ?: "hi-IN-PriyamvadaNeural",
            elevenLabsVoiceId = identity.online,
            rateOverride = R2Core.rateOverride(speed, voiceStyle),
            pitchOverride = R2Core.pitchOverride(sweetness, voiceStyle),
            bypassAutoSpeak = true,
            styleOverride = R2Core.sweetnessStyle(sweetness, voiceStyle),
            onOutcome = { spoken, engine ->
                mainHandler.post {
                    if (!spoken) {
                        note = "Voice could not speak ($engine). Check Settings → Voice " +
                            "→ Neural TTS (key / downloaded voice / system fallback)."
                    }
                }
            },
            onComplete = {
                mainHandler.post {
                    speaking = false
                    VoiceStatusRegistry.set(AuraStatus.Idle)
                    // 500 ms cooldown so she never hears her own tail.
                    echoLock.onSpeakEnd(System.currentTimeMillis())
                    if (!stateRef.paused) scheduleRestart(R2Core.COOLDOWN_MS + 50)
                }
            },
        )
    }

    fun handleHeard(raw: String) {
        if (stateRef.paused || speaking) return
        // FF Mode voice on/off works even before noise filtering.
        if (FfMode.isActivateCommand(raw)) {
            FfMode.setEnabled(context, true)
            voiceStyle = R2VoiceStyle.LOVELY_SWEET
            speakLine("FF Mode active ho gaya — ab squad ke saath casual " +
                "Hinglish mein baat karungi!")
            return
        }
        if (FfMode.isDeactivateCommand(raw)) {
            FfMode.setEnabled(context, false)
            speakLine("FF Mode band kar diya.")
            return
        }
        if (R2Core.isLikelyNoise(raw)) return // game noise: no useless reply
        when {
            R2Core.isIdentityQuestion(raw) ->
                speakLine(R2Core.identityAnswer(stateRef.mood))
            else -> {
                val directive = R2Core.parseTrigger(raw)
                if (directive != null) {
                    speakLine(R2Core.toSpokenLine(directive, stateRef.mood))
                } else if (FfMode.isEnabled(context)) {
                    // FF Mode: reply to friends in their casual style.
                    FfMode.casualReply(raw, stateRef.mood)?.let { speakLine(it) }
                }
                // else squad chatter without trigger: ignored
            }
        }
    }

    startListening = {
        val rec = recognizer
        if (rec != null && micGranted && !stateRef.paused && !speaking &&
            echoLock.canListen(System.currentTimeMillis())
        ) {
            val tag = VoicePreferences.sttLanguageTag(context) ?: "hi-IN"
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                val silenceMs = ListeningRangePrefs.range(context).recognizerSilenceMs
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    silenceMs,
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    silenceMs,
                )
            }
            listening = runCatching { rec.startListening(intent); true }
                .getOrDefault(false)
            if (!listening) scheduleRestart(1_200)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        micGranted = granted
        if (granted) {
            note = null
            scheduleRestart(200)
        } else {
            note = "Mic permission is off — the text bar and cue pads still work."
        }
    }

    LaunchedEffect(Unit) {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { listening = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                listening = false
                if (stateRef.paused || speaking) return
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        note = "Mic permission is off — the text bar and cue pads still work."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> scheduleRestart(1_500)
                    // Silence / no match in a noisy lobby: just listen again.
                    else -> scheduleRestart(600)
                }
            }

            override fun onResults(results: Bundle?) {
                listening = false
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (text.isNotBlank()) handleHeard(text)
                if (!stateRef.paused && !speaking) scheduleRestart(350)
            }

            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        if (!micGranted) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else if (recognizer == null) {
            note = "Speech recognition is not available on this phone — " +
                "the text bar and cue pads still work."
        } else {
            scheduleRestart(300)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            mainHandler.removeCallbacksAndMessages(null)
            runCatching { recognizer?.cancel() }
            runCatching { recognizer?.destroy() }
            tts.stop()
            tts.release()
            VoiceStatusRegistry.set(AuraStatus.Idle)
        }
    }

    fun bigMute() {
        com.aura.aura_ui.voice.RomanticNiNiSound.muted = true
        com.aura.aura_ui.voice.RomanticNiNiSound.cancelPending()
        paused = true
        speaking = false
        listening = false
        tts.stop()
        runCatching { recognizer?.cancel() }
        echoLock.reset()
        VoiceStatusRegistry.set(AuraStatus.Idle)
        note = "Muted. Iris will stay silent until you resume."
    }

    fun sendTyped() {
        val text = typed.trim()
        if (text.isEmpty()) return
        typed = ""
        if (paused) { paused = false; com.aura.aura_ui.voice.RomanticNiNiSound.muted = false }
        when {
            FfMode.isActivateCommand(text) -> {
                FfMode.setEnabled(context, true)
                voiceStyle = R2VoiceStyle.LOVELY_SWEET
                speakLine("FF Mode active ho gaya!")
            }
            FfMode.isDeactivateCommand(text) -> {
                FfMode.setEnabled(context, false)
                speakLine("FF Mode band kar diya.")
            }
            R2Core.isIdentityQuestion(text) -> speakLine(R2Core.identityAnswer(mood))
            FfMode.isEnabled(context) -> {
                // FF text bar: speak his exact typed line immediately.
                speakLine(text)
            }
            else -> {
                val directive = R2Core.parseTrigger(text) ?: text
                speakLine(R2Core.toSpokenLine(directive, mood))
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().imePadding(),
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = Mono.ScreenH),
        ) {
            Spacer(Modifier.height(14.dp))
            Text(
                "R2 Companion",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                ),
                color = LiquidGlass.Ink,
            )
            Text(
                "Gaming companion mode — say “R2, usko bol …” and Iris speaks " +
                    "to the squad in her own sweet words.",
                style = MaterialTheme.typography.bodySmall,
                color = LiquidGlass.InkDim,
            )
            Spacer(Modifier.height(12.dp))

            // Status pill: real state only.
            val (statusLabel, statusColor) = when {
                paused -> "PAUSED" to Amber
                speaking -> "SPEAKING · MIC LOCKED" to Pink
                listening -> "LISTENING" to Green
                !micGranted -> "MIC OFF" to Amber
                else -> "READY" to Green
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.clip(LiquidGlass.ShapePill)
                        .background(Color.White.copy(alpha = 0.07f))
                        .border(1.dp, LiquidGlass.Stroke, LiquidGlass.ShapePill)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(8.dp).clip(CircleShape).background(statusColor),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        statusLabel,
                        fontSize = 11.sp, fontWeight = FontWeight.Bold,
                        color = LiquidGlass.Ink,
                    )
                }
                Spacer(Modifier.size(10.dp))
                Text(
                    "Squad voice chat",
                    fontSize = 12.sp, color = LiquidGlass.InkDim,
                )
                if (paused) {
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Resume",
                        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Green,
                        modifier = Modifier.clip(LiquidGlass.ShapePill)
                            .clickable {
                                paused = false
                                com.aura.aura_ui.voice.RomanticNiNiSound.muted = false
                                note = null
                                scheduleRestart(200)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            // FF Mode toggle (also voice: "FF mode active" / "FF mode band").
            Row(
                modifier = Modifier.fillMaxWidth()
                    .liquidGlass(RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "FF Mode", fontSize = 15.sp,
                        fontWeight = FontWeight.Bold, color = LiquidGlass.Ink,
                    )
                    Text(
                        "Bolo \"FF mode active\" — doston ki baat ka casual " +
                            "Hinglish gaming jawab, aur neeche text bar mein " +
                            "jo likhoge wahi line turant bolegi. \"FF mode " +
                            "band\" se band. Note: awaaz speaker par bajegi — Android " +
                            "game ke mic mein seedha awaaz nahi bhej sakta; " +
                            "speaker on rakho to game mic pakad lega.",
                        fontSize = 11.sp, color = LiquidGlass.InkDim,
                    )
                }
                Switch(
                    checked = ffOn,
                    onCheckedChange = { v ->
                        FfMode.setEnabled(context, v)
                        if (v) voiceStyle = R2VoiceStyle.LOVELY_SWEET
                    },
                )
            }
            Spacer(Modifier.height(16.dp))

            SectionLabel("HER MOOD")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                R2Mood.entries.forEach { entry ->
                    Pill(entry.label, entry == mood) {
                        mood = entry
                        R2Preferences.setMood(context, entry)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            SectionLabel("VOICE — LOVELY SWEET BY DEFAULT")
            Column(
                modifier = Modifier.fillMaxWidth()
                    .liquidGlass(RoundedCornerShape(18.dp))
                    .padding(12.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    R2VoiceStyle.entries.forEach { entry ->
                        val selected = entry == voiceStyle
                        Column(
                            modifier = Modifier.weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (selected) Pink.copy(alpha = 0.16f)
                                    else Color.White.copy(alpha = 0.04f),
                                )
                                .border(
                                    1.dp,
                                    if (selected) Pink.copy(alpha = 0.65f)
                                    else LiquidGlass.Stroke,
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable {
                                    voiceStyle = entry
                                    R2Preferences.setVoiceStyle(context, entry)
                                }
                                .padding(11.dp),
                        ) {
                            Text(
                                entry.label, fontSize = 14.sp,
                                fontWeight = FontWeight.Bold, color = LiquidGlass.Ink,
                            )
                            Text(
                                entry.blurb, fontSize = 11.sp,
                                color = LiquidGlass.InkDim,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SliderRowR2("Sweetness", "$sweetness", sweetness.toFloat(), 0f..100f) { v ->
                    sweetness = v.toInt()
                    R2Preferences.setSweetness(context, sweetness)
                }
                SliderRowR2(
                    "Speed",
                    String.format(Locale.US, "%.2f×", speed),
                    speed, R2Core.SPEED_MIN..R2Core.SPEED_MAX,
                ) { v ->
                    speed = v
                    R2Preferences.setSpeed(context, v)
                }
                Text(
                    "Sweetness changes her speaking style and pitch; speed " +
                        "changes the real speaking rate on every voice engine.",
                    fontSize = 11.sp, color = LiquidGlass.InkFaint,
                )
            }
            Spacer(Modifier.height(16.dp))

            SectionLabel("ONE-TAP CUES")
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                R2Cue.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        pair.forEach { cue ->
                            Box(
                                modifier = Modifier.weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, LiquidGlass.Stroke, RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (paused) { paused = false; com.aura.aura_ui.voice.RomanticNiNiSound.muted = false }
                                        speakLine(R2Core.cueLine(cue, mood))
                                    }
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    cue.label, fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = LiquidGlass.Ink,
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFFF5454).copy(alpha = 0.16f))
                        .border(
                            1.dp, Color(0xFFFF5454).copy(alpha = 0.55f),
                            RoundedCornerShape(14.dp),
                        )
                        .clickable { bigMute() }
                        .padding(vertical = 13.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "BIG MUTE — silence Iris now",
                        fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFB3B3),
                    )
                }
            }

            lastLine?.let { line ->
                Spacer(Modifier.height(14.dp))
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Pink.copy(alpha = 0.20f), Violet.copy(alpha = 0.16f)),
                            ),
                        )
                        .border(1.dp, Pink.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                        .padding(13.dp),
                ) {
                    Text(
                        "IRIS SAYS TO THE SQUAD",
                        fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF8FB8),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(line, fontSize = 14.sp, color = LiquidGlass.Ink)
                }
            }

            note?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, fontSize = 12.sp, color = Amber)
            }

            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Amber.copy(alpha = 0.08f))
                    .border(1.dp, Amber.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .padding(13.dp),
            ) {
                Text(
                    "One honest line",
                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = Color(0xFFFFD9A0),
                )
                Text(
                    "Iris is an AI companion. If anyone in the squad asks " +
                        "whether she is an AI or a recording, she tells the " +
                        "truth — playfully, but truthfully. Echo lock mutes " +
                        "the mic while she speaks, and only an “R2” trigger " +
                        "is acted on, so game noise is ignored.",
                    fontSize = 12.sp, color = LiquidGlass.InkDim,
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        // R2 text bar, pinned above the floating dock.
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = Mono.ScreenH)
                .padding(bottom = dockBottomClearance()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier.weight(1f)
                    .clip(LiquidGlass.ShapePill)
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, LiquidGlass.Stroke, LiquidGlass.ShapePill)
                    .padding(horizontal = 15.dp, vertical = 12.dp),
            ) {
                if (typed.isEmpty()) {
                    Text(
                        if (ffOn) "FF: jo likhoge wahi bolegi…" else "Type what Iris should say…",
                        fontSize = 13.sp, color = LiquidGlass.InkFaint,
                    )
                }
                BasicTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 13.sp, color = LiquidGlass.Ink),
                    cursorBrush = SolidColor(Pink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendTyped() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                modifier = Modifier.clip(LiquidGlass.ShapePill)
                    .background(
                        Brush.linearGradient(listOf(Color(0xFFE83E8C), Color(0xFF7A3CFF))),
                    )
                    .clickable { sendTyped() }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Text(
                    "Send", fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        fontSize = 11.sp, fontWeight = FontWeight.Bold,
        color = LiquidGlass.InkFaint,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun Pill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(LiquidGlass.ShapePill)
            .background(
                if (selected) {
                    Brush.linearGradient(
                        listOf(Pink.copy(alpha = 0.35f), Violet.copy(alpha = 0.35f)),
                    )
                } else {
                    SolidColor(Color.White.copy(alpha = 0.05f))
                },
            )
            .border(
                1.dp,
                if (selected) Pink.copy(alpha = 0.6f) else LiquidGlass.Stroke,
                LiquidGlass.ShapePill,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 15.dp, vertical = 8.dp),
    ) {
        Text(
            label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            color = if (selected) Color.White else LiquidGlass.InkDim,
        )
    }
}

@Composable
private fun SliderRowR2(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = LiquidGlass.InkDim, modifier = Modifier.size(width = 74.dp, height = 20.dp))
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Pink,
                activeTrackColor = Pink,
                inactiveTrackColor = Color.White.copy(alpha = 0.18f),
            ),
            modifier = Modifier.weight(1f),
        )
        Text(
            valueText, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = LiquidGlass.Ink, modifier = Modifier.size(width = 44.dp, height = 20.dp),
        )
    }
}
