package com.aura.aura_ui.hud

import android.content.Context
import android.content.Intent
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.ecosystem.EcosystemAi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

// ============================================================================
// MEETING NOTES (Iris v36) — the user starts it, a visible REC indicator
// runs the whole time, nothing records in the background or in secret.
// Live transcript comes from on-device/system speech recognition; an audio
// file is recorded alongside when the device allows both (labelled
// honestly when it cannot). Summary + action items use the user's brain
// key via EcosystemAi; without a key the transcript is saved as-is and
// labelled transcript-only. Notes stay on this phone; share is explicit.
// ============================================================================

data class MeetingNote(
    val id: String,
    val title: String,
    val startedAtMs: Long,
    val durationMs: Long,
    val transcript: String,
    val summary: String?,
    val audioPath: String?,
) {
    fun dateLine(): String =
        SimpleDateFormat("d MMM, h:mm a", Locale.US).format(startedAtMs)

    fun shareText(): String = buildString {
        appendLine(title)
        appendLine(dateLine())
        if (!summary.isNullOrBlank()) {
            appendLine()
            appendLine(summary)
        }
        appendLine()
        appendLine("Transcript:")
        append(transcript)
    }
}

object MeetingNotesStore {
    private const val PREFS = "iris_hud"
    private const val KEY = "meeting_notes_json"
    const val MAX = 30

    private val _notes = MutableStateFlow<List<MeetingNote>>(emptyList())
    val notes: StateFlow<List<MeetingNote>> = _notes.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val raw = prefs(context).getString(KEY, null)
        _notes.value = raw?.let { decode(it) } ?: emptyList()
        hydrated = true
    }

    @Synchronized
    fun save(context: Context, note: MeetingNote) {
        hydrate(context)
        val updated = (listOf(note) + _notes.value.filter { it.id != note.id })
            .take(MAX)
        persist(context, updated)
    }

    @Synchronized
    fun delete(context: Context, id: String) {
        hydrate(context)
        val removed = _notes.value.firstOrNull { it.id == id }
        removed?.audioPath?.let { runCatching { File(it).delete() } }
        persist(context, _notes.value.filter { it.id != id })
    }

    private fun persist(context: Context, notes: List<MeetingNote>) {
        _notes.value = notes
        val array = JSONArray()
        notes.forEach { n ->
            array.put(
                JSONObject()
                    .put("id", n.id)
                    .put("title", n.title)
                    .put("startedAtMs", n.startedAtMs)
                    .put("durationMs", n.durationMs)
                    .put("transcript", n.transcript.take(60_000))
                    .put("summary", n.summary ?: JSONObject.NULL)
                    .put("audioPath", n.audioPath ?: JSONObject.NULL),
            )
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    private fun decode(raw: String): List<MeetingNote> = runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            MeetingNote(
                id = o.optString("id"),
                title = o.optString("title", "Meeting"),
                startedAtMs = o.optLong("startedAtMs"),
                durationMs = o.optLong("durationMs"),
                transcript = o.optString("transcript"),
                summary = o.optString("summary").takeIf {
                    it.isNotBlank() && it != "null"
                },
                audioPath = o.optString("audioPath").takeIf {
                    it.isNotBlank() && it != "null"
                },
            )
        }
    }.getOrDefault(emptyList())

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/**
 * One live meeting session. Main-thread only (SpeechRecognizer rule).
 * [onUpdate] fires with (transcriptSoFar, livePartial, audioRecording).
 */
class MeetingSession(
    private val context: Context,
    private val onUpdate: (String, String, Boolean) -> Unit,
) {
    private var recognizer: SpeechRecognizer? = null
    private var recorder: MediaRecorder? = null
    private var audioFile: File? = null
    private val transcript = StringBuilder()
    private var partial: String = ""
    private var running = false
    private var restartFailures = 0

    var startedAtMs: Long = 0L
        private set
    var audioRecording: Boolean = false
        private set

    fun start(): String? {
        if (running) return null
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            return "Speech recognition is not available on this phone, " +
                "so meeting transcription cannot run."
        }
        startedAtMs = System.currentTimeMillis()
        running = true
        startAudioFile()
        startRecognizer()
        publish()
        return null
    }

    /** Stop and return (transcript, audioPath, durationMs). */
    fun stop(): Triple<String, String?, Long> {
        running = false
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        val audioPath = stopAudioFile()
        if (partial.isNotBlank()) appendLine(partial)
        partial = ""
        val duration = System.currentTimeMillis() - startedAtMs
        return Triple(transcript.toString().trim(), audioPath, duration)
    }

    private fun publish() {
        onUpdate(transcript.toString(), partial, audioRecording)
    }

    private fun appendLine(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (transcript.isNotEmpty()) transcript.append('\n')
        transcript.append(clean)
    }

    private fun startAudioFile() {
        runCatching {
            val dir = File(context.filesDir, "meetings").apply { mkdirs() }
            val file = File(dir, "meeting-$startedAtMs.m4a")
            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioSamplingRate(44_100)
            rec.setAudioEncodingBitRate(96_000)
            rec.setOutputFile(file.absolutePath)
            rec.prepare()
            rec.start()
            recorder = rec
            audioFile = file
            audioRecording = true
        }.onFailure {
            // Many phones give the mic to one client only; the transcript
            // is the priority and the UI labels audio honestly.
            audioRecording = false
            recorder = null
            audioFile = null
        }
    }

    private fun stopAudioFile(): String? {
        val rec = recorder ?: return null
        recorder = null
        val file = audioFile
        audioFile = null
        audioRecording = false
        return runCatching {
            rec.stop()
            rec.release()
            file?.takeIf { it.exists() && it.length() > 0 }?.absolutePath
        }.getOrElse {
            runCatching { rec.release() }
            file?.let { runCatching { it.delete() } }
            null
        }
    }

    private fun startRecognizer() {
        if (!running) return
        runCatching { recognizer?.destroy() }
        val sr = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                if (text.isNotBlank()) {
                    appendLine(text)
                    restartFailures = 0
                }
                partial = ""
                publish()
                restart()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty()
                publish()
            }

            override fun onError(error: Int) {
                // NO_MATCH / SPEECH_TIMEOUT are normal pauses in a meeting:
                // keep listening. Repeated hard failures stop the loop so
                // the session never spins silently.
                if (!running) return
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    running = false
                    publish()
                    return
                }
                restartFailures++
                if (restartFailures > 12) {
                    running = false
                    publish()
                    return
                }
                restart(delayMs = 350)
            }

            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            VoicePreferences.sttLanguageTag(context)?.let {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, it)
            }
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        runCatching { sr.startListening(intent) }
            .onFailure { if (running) restart(delayMs = 500) }
    }

    private fun restart(delayMs: Long = 150) {
        if (!running) return
        android.os.Handler(android.os.Looper.getMainLooper())
            .postDelayed({ if (running) startRecognizer() }, delayMs)
    }
}

object MeetingSummarizer {

    /**
     * Summary + action items via the user's brain key. Returns null with an
     * honest reason when no provider is configured (transcript-only mode).
     */
    suspend fun summarize(
        context: Context,
        transcript: String,
    ): Pair<String?, String?> {
        if (transcript.isBlank()) return null to "Transcript is empty."
        val prompt = """
            You are Sora, summarising a meeting transcript for the owner.
            Reply in clean professional English with exactly these sections:
            Summary (3-5 short lines), Key points (bullets), Action items
            (bullets with owner if named, else "Owner: not named"), Decisions.
            Use ONLY what the transcript says. Never invent names, dates or
            numbers. If a section has nothing, write "None mentioned."

            TRANSCRIPT:
            ${transcript.take(24_000)}
        """.trimIndent()
        return when (val result = EcosystemAi.completeText(context, prompt, 0.3)) {
            is EcosystemAi.TextResult.Ok -> result.text to null
            is EcosystemAi.TextResult.NotConfigured -> null to
                "Summary NOT CONFIGURED — no brain API key saved. " +
                "Transcript saved as-is; add a key in Agent → Brain to " +
                "get summary + action items next time."
            is EcosystemAi.TextResult.Failed -> null to
                "Summary could not be generated (${result.message}) " +
                "Transcript saved as-is."
        }
    }
}
