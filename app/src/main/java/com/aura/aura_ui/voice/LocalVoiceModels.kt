package com.aura.aura_ui.voice

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

/**
 * The on-device speech models (Piper voices, Moonshine STT): what to fetch, where it lives, whether it is ready.
 *
 * - Contract: a model is usable only once [isReady]. [startDownload] runs in a process scope (survives
 *   leaving the screen), is resumable per file (a leftover `.part` continues with an HTTP Range request
 *   where the server honours it), and is a no-op while one is already running.
 * - Integrity: every downloaded file passes a size sanity check (Piper `.onnx` > 10 MB, `tokens.txt`
 *   and everything else non-empty), and the `.complete` marker records each file's size; [isReady]
 *   re-verifies existence, sanity and recorded sizes, so a truncated or corrupted file reads as
 *   not-ready instead of crashing the engine at load. Markers written by older builds (empty file,
 *   no sizes) are still honoured when every file exists and passes the sanity check.
 * - Fails: an HTTP/IO error ends in [State.Failed]; finished files are kept so a retry only fetches the rest.
 * - Reads/Writes: `huggingface.co/{repo}/resolve/main/{file}` → `filesDir/voice-models/{dirName}/`.
 * - Why Hugging Face and not the sherpa-onnx GitHub release: releases are `.tar.bz2`, and Android has no
 *   bzip2 decoder; the HF mirrors serve the same files unpacked.
 */
object LocalVoiceModels {

    sealed interface State {
        data object Missing : State
        data class Downloading(val progress: Float) : State
        data object Ready : State
        data class Failed(val message: String) : State
    }

    data class Model(val dirName: String, val repo: String, val files: List<String>, val approxMb: Int)

    /**
     * The English subset of espeak-ng that Piper phonemizes with. All three `lang/gmw` files are
     * included because each voice export names its own espeak voice (`en-us`, `en-gb-x-rp` or `en`)
     * and fails to load when that voice's file is missing.
     */
    internal val ESPEAK_EN: List<String> = listOf(
        "phondata", "phondata-manifest", "phonindex", "phontab", "intonations", "en_dict",
        "lang/gmw/en", "lang/gmw/en-US", "lang/gmw/en-GB-x-rp",
    ).map { "espeak-ng-data/$it" }

    /**
     * The extra espeak-ng files a Hindi Piper voice needs on top of [ESPEAK_EN]: the compiled Hindi
     * dictionary and the Hindi voice definition (`lang/inc/hi`, whose `dictsource hi` points at
     * `hi_dict`). The English subset stays in Hindi models because replies mix English words into
     * Hindi sentences and espeak falls back to the English voice/dictionary for those spans.
     * Not yet verified on a device: if the HF mirror's espeak tree names these differently, the
     * download fails honestly with the HTTP status instead of producing a broken voice.
     */
    internal val ESPEAK_HI_EXTRA: List<String> = listOf(
        "hi_dict", "lang/inc/hi",
    ).map { "espeak-ng-data/$it" }

    /**
     * One Piper (VITS, medium quality, 22 kHz) voice, e.g. `en_US-lessac-medium`. Each voice is its own
     * self-contained model; the ~0.9 MB espeak subset is duplicated per voice rather than shared.
     * [language] picks the espeak subset: Hindi voices (`hi`, or a `hi_…` voice name) also fetch
     * [ESPEAK_HI_EXTRA]; English voices are unchanged.
     * Contract: `files.first()` is the `.onnx` model (read by `PiperSpeaker`).
     */
    fun piper(voice: String, language: String = "en"): Model {
        val hindi = language.startsWith("hi") || voice.startsWith("hi_")
        return Model(
            dirName = "vits-piper-$voice",
            repo = "csukuangfj/vits-piper-$voice",
            files = listOf("$voice.onnx", "tokens.txt") + ESPEAK_EN +
                if (hindi) ESPEAK_HI_EXTRA else emptyList(),
            approxMb = if (hindi) 65 else 64,
        )
    }

    // ponytail: base (287 MB) for accuracy; csukuangfj/sherpa-onnx-moonshine-tiny-en-int8 is 124 MB if size matters.
    val MOONSHINE = Model(
        dirName = "moonshine-base-en-int8",
        repo = "csukuangfj/sherpa-onnx-moonshine-base-en-int8",
        files = listOf(
            "preprocess.onnx", "encode.int8.onnx", "uncached_decode.int8.onnx",
            "cached_decode.int8.onnx", "tokens.txt",
        ),
        approxMb = 287,
    )

    private const val COMPLETE_MARKER = ".complete"
    private const val TAG = "LocalVoiceModels"

    /** A medium Piper voice is ~60 MB; anything at or under this is a truncated/error-page download. */
    internal const val MIN_PIPER_ONNX_BYTES = 10_000_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val states = ConcurrentHashMap<String, MutableStateFlow<State>>()

    fun state(context: Context, model: Model): StateFlow<State> =
        states.getOrPut(model.dirName) {
            MutableStateFlow(if (isReady(context, model)) State.Ready else State.Missing)
        }

    fun startDownload(context: Context, model: Model) {
        val flow = state(context, model) as MutableStateFlow
        if (flow.value is State.Downloading) return
        // Ready is only a no-op while the files still verify; a model corrupted after its
        // download must be fetchable again without a manual delete first.
        if (flow.value == State.Ready && isReady(context, model)) return
        flow.value = State.Downloading(0f)
        val appContext = context.applicationContext
        scope.launch {
            flow.value = try {
                download(appContext, model) { flow.value = State.Downloading(it) }
                State.Ready
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Download of ${model.dirName} failed", t)
                State.Failed(t.message ?: "Download failed")
            }
        }
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun dir(context: Context, model: Model): File =
        File(context.filesDir, "voice-models/${model.dirName}")

    fun isReady(context: Context, model: Model): Boolean = isReadyDir(dir(context, model), model)

    /**
     * Size sanity for one model file. The >10 MB floor applies to Piper voice models only:
     * Moonshine's `preprocess.onnx` is a small graph, so its files just have to be non-empty.
     */
    internal fun isSaneSize(model: Model, name: String, size: Long): Boolean = when {
        size <= 0 -> false
        name.endsWith(".onnx") && model.dirName.startsWith("vits-piper-") -> size > MIN_PIPER_ONNX_BYTES
        else -> true
    }

    /** Marker body: one `name<TAB>size` line per file. */
    internal fun markerText(sizes: Map<String, Long>): String =
        sizes.entries.joinToString("\n") { "${it.key}\t${it.value}" }

    /** Sizes recorded in a marker body; empty for the old empty-marker format (or unreadable lines). */
    internal fun parseMarker(text: String): Map<String, Long> =
        text.lineSequence().mapNotNull { line ->
            val tab = line.lastIndexOf('\t')
            if (tab <= 0) null
            else line.substring(tab + 1).trim().toLongOrNull()?.let { line.substring(0, tab) to it }
        }.toMap()

    internal fun isReadyDir(root: File, model: Model): Boolean {
        val marker = File(root, COMPLETE_MARKER)
        if (!marker.exists()) return false
        val recorded = runCatching { parseMarker(marker.readText()) }.getOrDefault(emptyMap())
        return model.files.all { name ->
            val file = File(root, name)
            file.exists() && isSaneSize(model, name, file.length()) &&
                // Old markers recorded no sizes: existence + sanity is all that can be checked.
                (recorded.isEmpty() || recorded[name] == file.length())
        }
    }

    /** Fetch every missing file. [onProgress] gets 0..1, estimated from [Model.approxMb]. */
    private suspend fun download(context: Context, model: Model, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val root = dir(context, model)
            val expected = model.approxMb * 1_000_000f
            var done = 0L
            for (name in model.files) {
                val target = File(root, name)
                if (target.exists()) {
                    if (isSaneSize(model, name, target.length())) { done += target.length(); continue }
                    // Truncated/corrupt leftover: fetch it again instead of trusting it.
                    Log.w(TAG, "Re-downloading ${model.dirName}/$name (${target.length()} bytes, failed size check)")
                    target.delete()
                }
                target.parentFile?.mkdirs()
                done += fetchFile(model, name, target) { bytes ->
                    onProgress(((done + bytes) / expected).coerceAtMost(0.99f))
                }
            }
            val sizes = model.files.associateWith { name ->
                val size = File(root, name).length()
                if (!isSaneSize(model, name, size)) {
                    error("Downloaded $name failed its size check ($size bytes)")
                }
                size
            }
            File(root, COMPLETE_MARKER).writeText(markerText(sizes))
            onProgress(1f)
        }

    /**
     * Download one file into [target] via its `.part` sibling, resuming from a leftover `.part`
     * with a Range request when there is one. Returns the finished file's size; [onBytes] reports
     * bytes on disk for this file so far (including the resumed prefix).
     * Fails: HTTP/IO errors propagate and the `.part` stays for the next attempt to resume from;
     * a completed-but-implausible file (e.g. an HTML error page served with 200) is deleted instead.
     */
    private suspend fun fetchFile(
        model: Model,
        name: String,
        target: File,
        onBytes: (Long) -> Unit,
    ): Long {
        val part = File(target.path + ".part")
        var resumeFrom = if (part.exists()) part.length() else 0L
        // A `.part` that already passes sanity may be a finished file whose rename never ran;
        // the Range request below settles it (416 = nothing left to fetch).
        val request = Request.Builder()
            .url("https://huggingface.co/${model.repo}/resolve/main/$name")
            .apply { if (resumeFrom > 0) header("Range", "bytes=$resumeFrom-") }
            .build()
        http.newCall(request).execute().use { resp ->
            if (resp.code == 416 && resumeFrom > 0) {
                // Range start at/past the end: the `.part` already holds the whole file
                // (or more than the whole file, which the size check + marker will not bless
                // if it is implausible; an oversized-but-plausible part is re-fetched below).
                val total = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
                if (total == resumeFrom && isSaneSize(model, name, resumeFrom)) {
                    if (!part.renameTo(target)) error("Couldn't save $name")
                    onBytes(resumeFrom)
                    return resumeFrom
                }
                part.delete()
                return fetchFile(model, name, target, onBytes)
            }
            if (!resp.isSuccessful) error("Download failed for $name (HTTP ${resp.code})")
            val body = resp.body ?: error("Empty response for $name")
            // 206 = server honoured the Range, append; 200 = it ignored it, start over.
            val append = resumeFrom > 0 && resp.code == 206
            if (!append) resumeFrom = 0
            val expectedTotal = body.contentLength().takeIf { it >= 0 }?.plus(resumeFrom)
            var written = resumeFrom
            onBytes(written)
            FileOutputStream(part, append).use { out ->
                body.byteStream().use { input ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        written += n
                        onBytes(written)
                    }
                }
            }
            if (expectedTotal != null && written != expectedTotal) {
                // Short read: keep the `.part` so the retry resumes instead of restarting.
                error("Download of $name stopped at $written of $expectedTotal bytes")
            }
            if (!isSaneSize(model, name, written)) {
                part.delete()
                error("Downloaded $name failed its size check ($written bytes)")
            }
            if (!part.renameTo(target)) error("Couldn't save $name")
            return written
        }
    }

    fun delete(context: Context, model: Model) {
        val flow = state(context, model) as MutableStateFlow
        if (flow.value is State.Downloading) return
        dir(context, model).deleteRecursively()
        flow.value = State.Missing
    }

    /**
     * Free the ~360 MB of the retired Kokoro voice, plus its `tts-cache/` clips (keyed by Kokoro
     * speaker ids, so they would replay in the wrong voice). Cheap no-op once gone.
     */
    fun deleteRetired(context: Context) {
        val kokoro = File(context.filesDir, "voice-models/kokoro-multi-lang-v1_0")
        if (!kokoro.exists()) return
        kokoro.deleteRecursively()
        File(context.filesDir, "tts-cache").deleteRecursively()
        Log.i(TAG, "Deleted retired Kokoro model and its TTS cache")
    }
}
