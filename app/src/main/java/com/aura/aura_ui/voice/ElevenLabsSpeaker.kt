package com.aura.aura_ui.voice

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aura.aura_ui.audio.AudioOutputRouter
import com.aura.aura_ui.services.AgentStatusRegistry
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Optional ElevenLabs voice (user's own API key, entered in Settings → Voice).
 *
 * - Where it sits: Gemini Live still owns live conversation. For everything spoken through
 *   `AuraTTSManager` (replies, previews, offline lines, remote SAY), an enabled ElevenLabs
 *   voice speaks first; any failure falls back to the on-device Piper voice, and only then
 *   to the phone's system voice. Nothing here ever runs without a key the user typed in.
 * - Key storage: [EncryptedSharedPreferences] in the shared `aura_secure_keys` file
 *   (AES-256, Keystore master key), fail-closed — if the Keystore is unavailable the key is
 *   NOT saved in plaintext and Settings says so. The key is never logged.
 * - Model: `eleven_multilingual_v2`, which speaks Hindi (Devanagari), Hinglish and English,
 *   so Hindi replies get a natural voice here instead of the system fallback.
 */
object ElevenLabsSettings {

    /** One preset voice offered in Settings. [id] is the public ElevenLabs premade voice id. */
    data class Preset(val id: String, val name: String, val note: String)

    val presets = listOf(
        Preset("21m00Tcm4TlvDq8ikWAM", "Rachel", "Female · calm"),
        Preset("EXAVITQu4vr4xnSDxMaL", "Bella", "Female · soft"),
        Preset("MF3mGyEYCl7XYWbV9V6O", "Elli", "Female · bright"),
        Preset("AZnzlk1XvdvUeBnXmlld", "Domi", "Female · strong"),
        Preset("pNInz6obpgDQGcFmaJgB", "Adam", "Male · deep"),
        Preset("ErXwobaYiN019PkySvjV", "Antoni", "Male · warm"),
        Preset("TxGEqnHWrfWFTfGW9XjX", "Josh", "Male · young"),
        Preset("yoZ06aMxZJJ28mfd3POQ", "Sam", "Male · relaxed"),
    )

    private const val PREFS = "aura_voice_settings"
    private const val KEY_ENABLED = "elevenlabs_enabled"
    private const val KEY_PRESET = "elevenlabs_voice_id"
    private const val KEY_CUSTOM = "elevenlabs_custom_voice_id"
    private const val SECURE_PREFS = "aura_secure_keys"
    private const val KEY_API_KEY = "elevenlabs_api_key"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun presetId(context: Context): String =
        prefs(context).getString(KEY_PRESET, null)
            ?.takeIf { id -> presets.any { it.id == id } }
            ?: presets.first().id

    fun setPresetId(context: Context, id: String) {
        prefs(context).edit().putString(KEY_PRESET, id).apply()
    }

    fun customVoiceId(context: Context): String =
        prefs(context).getString(KEY_CUSTOM, null)?.trim().orEmpty()

    fun setCustomVoiceId(context: Context, id: String) {
        prefs(context).edit().putString(KEY_CUSTOM, id.trim()).apply()
    }

    /** The voice that will actually be used: a custom id wins over the preset pick. */
    fun voiceId(context: Context): String = customVoiceId(context).ifBlank { presetId(context) }

    fun hasKey(context: Context): Boolean = apiKey(context) != null

    /** True only when the user both saved a key and switched ElevenLabs on. */
    fun isActive(context: Context): Boolean = enabled(context) && hasKey(context)

    /**
     * Save [key] encrypted. Returns false when secure storage is unavailable — the key is
     * then not stored at all (never plaintext), and the caller must tell the user.
     */
    fun saveKey(context: Context, key: String): Boolean {
        val store = securePrefs(context) ?: return false
        // Synchronous commit: a saved key must survive an immediate process kill.
        return store.edit().putString(KEY_API_KEY, key.trim()).commit()
    }

    fun clearKey(context: Context) {
        securePrefs(context)?.edit()?.remove(KEY_API_KEY)?.commit()
    }

    internal fun apiKey(context: Context): String? =
        securePrefs(context)?.getString(KEY_API_KEY, null)?.trim()?.takeIf { it.isNotBlank() }

    @Volatile private var secure: SharedPreferences? = null
    @Volatile private var secureTried = false

    private fun securePrefs(context: Context): SharedPreferences? {
        secure?.let { return it }
        if (secureTried) return null
        synchronized(this) {
            secure?.let { return it }
            if (secureTried) return null
            secureTried = true
            secure = runCatching {
                val app = context.applicationContext
                val master = MasterKey.Builder(app)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    app, SECURE_PREFS, master,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }.onFailure {
                // No key material in the message; just that secure storage failed.
                Log.w("ElevenLabs", "Secure storage unavailable; API key will not be saved")
            }.getOrNull()
            return secure
        }
    }
}

/**
 * Speaks through the ElevenLabs text-to-speech API and plays the returned MP3.
 *
 * - Contract: [speak] returns false immediately when ElevenLabs is not active (no key or
 *   toggle off) so the caller can move to the next voice. When it returns true, exactly one
 *   of `onDone` / `onFailure` fires — `onFailure` only when no audio played at all, so the
 *   caller can safely re-speak the same text with Piper/system without repeating words.
 *   A failure after some audio played ends the utterance via `onDone` (logged, honest).
 * - A new [speak] or [stop] cancels whatever is fetching/playing; cancelled utterances fire
 *   neither callback. Callbacks run off the main thread.
 * - Long text is split into chunks; the next chunk downloads while the current one plays.
 * - Fails: no network, bad key, voice not on the user's plan, quota — all surface as
 *   `onFailure` with a short human reason. The API key is never logged.
 */
object ElevenLabsSpeaker {
    private const val TAG = "ElevenLabsSpeaker"
    private const val MODEL = "eleven_multilingual_v2"
    private const val MAX_CHUNK_CHARS = 1500
    /** Prefetched sentence downloads kept warm; beyond this, prefetch is skipped. */
    private const val MAX_PREFETCH = 4
    private const val MAX_AUDIO_BYTES = 25 * 1024 * 1024
    /** ~30k chars of speech; beyond this the caller is not a reply. */
    private const val MAX_CHUNKS = 20

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
    private val fetch = Executors.newSingleThreadExecutor { Thread(it, "elevenlabs-fetch") }
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "elevenlabs-play") }
    private val generation = AtomicInteger()
    @Volatile private var player: MediaPlayer? = null

    /**
     * Sentence downloads warmed by [prefetch] while the previous sentence
     * plays (streaming-reply pipeline). Keyed by voice+speed+text; [speak]
     * consumes an entry instead of downloading again, [stop] discards all.
     */
    private val prefetched =
        java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.Future<File>>()

    fun speak(
        context: Context,
        text: String,
        /** Alarm-stream playback for the remote SAY command; normal replies play as media. */
        loud: Boolean = false,
        /** Speaking-rate multiplier; the API accepts 0.7–1.2. */
        speed: Float = 1.0f,
        /**
         * Voice for this utterance only (Settings profile preview: hear the profile being
         * previewed, not the one currently saved). Null = the saved custom/preset voice.
         */
        voiceIdOverride: String? = null,
        onStart: () -> Unit = {},
        onDone: () -> Unit,
        onFailure: (reason: String) -> Unit,
    ): Boolean {
        val app = context.applicationContext
        if (!ElevenLabsSettings.isActive(app)) return false
        val apiKey = ElevenLabsSettings.apiKey(app) ?: return false
        val voiceId = voiceIdOverride?.takeIf { it.isNotBlank() }
            ?: ElevenLabsSettings.voiceId(app)
        // The id goes into the URL path: a custom id with '/' or '..' must
        // not reshape the request.
        if (!voiceId.matches(Regex("[A-Za-z0-9_-]+"))) return false
        val chunks = chunk(text)
        if (chunks.isEmpty()) return false
        val gen = generation.incrementAndGet()
        stopPlayer()
        if (!hasNetwork(app)) {
            // Offline reply path: fail at once so Piper speaks without a network wait.
            worker.execute { if (gen == generation.get()) onFailure("No network for ElevenLabs") }
            return true
        }
        worker.execute {
            var playedAny = false
            var failure: String? = null
            // Stale queued utterance: do not even download (wasted quota +
            // leaked temp file) for speech nobody will hear.
            if (gen != generation.get()) return@execute
            try {
                var next = obtain(app, chunks[0], voiceId, apiKey, speed)
                for (i in chunks.indices) {
                    if (gen != generation.get()) return@execute
                    val file = try {
                        next.get(60, TimeUnit.SECONDS)
                    } catch (t: Throwable) {
                        failure = reasonOf(t)
                        break
                    }
                    if (i + 1 < chunks.size) {
                        val upcoming = chunks[i + 1]
                        next = obtain(app, upcoming, voiceId, apiKey, speed)
                    }
                    if (gen != generation.get()) {
                        file.delete()
                        return@execute
                    }
                    val ok = play(file, loud, gen, chunks[i].length) {
                        if (!playedAny) {
                            playedAny = true
                            AgentStatusRegistry.setSpoken(text)
                            onStart()
                        }
                    }
                    file.delete()
                    if (!ok) {
                        if (gen != generation.get()) {
                            discard(next)
                            return@execute
                        }
                        failure = "ElevenLabs audio could not be played"
                        break
                    }
                    if (i == chunks.lastIndex) break
                }
                // Prefetched-but-unplayed chunk (failure path): delete its file.
                if (failure != null) discard(next)
            } catch (t: Throwable) {
                failure = reasonOf(t)
            }
            if (gen != generation.get()) return@execute
            val reason = failure
            when {
                reason == null -> onDone()
                playedAny -> {
                    Log.w(TAG, "ElevenLabs stopped mid-utterance: $reason")
                    onDone()
                }
                else -> {
                    Log.w(TAG, "ElevenLabs failed, falling back: $reason")
                    onFailure(reason)
                }
            }
        }
        return true
    }

    fun stop() {
        generation.incrementAndGet()
        stopPlayer()
        // Warmed downloads belong to the utterance just cancelled; delete the
        // files instead of leaking them in cacheDir.
        prefetched.values.forEach { discard(it) }
        prefetched.clear()
    }

    /**
     * Warm the download for [text] (one sentence) ahead of its turn, so the
     * sentence pipeline has audio ready when the previous sentence ends.
     * Best-effort and silent: no key / offline / cache full simply means
     * [speak] downloads it in its turn, exactly as before.
     */
    fun prefetch(
        context: Context,
        text: String,
        speed: Float = 1.0f,
        voiceIdOverride: String? = null,
    ) {
        val app = context.applicationContext
        if (!ElevenLabsSettings.isActive(app) || !hasNetwork(app)) return
        val apiKey = ElevenLabsSettings.apiKey(app) ?: return
        val voiceId = voiceIdOverride?.takeIf { it.isNotBlank() }
            ?: ElevenLabsSettings.voiceId(app)
        if (!voiceId.matches(Regex("[A-Za-z0-9_-]+"))) return
        val clean = chunk(text).singleOrNull() ?: return
        if (prefetched.size >= MAX_PREFETCH) return
        prefetched.putIfAbsent(prefetchKey(voiceId, speed, clean), fetch.submit<File> {
            download(app, clean, voiceId, apiKey, speed)
        })
    }

    private fun prefetchKey(voiceId: String, speed: Float, text: String): String =
        "$voiceId|$speed|${text.length}|${text.hashCode()}"

    /** Prefetched download for [chunk] if one was warmed, else a fresh download. */
    private fun obtain(
        app: Context,
        chunk: String,
        voiceId: String,
        apiKey: String,
        speed: Float,
    ): java.util.concurrent.Future<File> =
        prefetched.remove(prefetchKey(voiceId, speed, chunk))
            ?: fetch.submit<File> { download(app, chunk, voiceId, apiKey, speed) }

    /** Delete a prefetched chunk file we will never play. */
    private fun discard(future: java.util.concurrent.Future<File>) {
        fetch.execute {
            runCatching { future.get(65, TimeUnit.SECONDS).delete() }
        }
    }

    private fun hasNetwork(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? android.net.ConnectivityManager ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun stopPlayer() {
        player?.let { p ->
            player = null
            runCatching { p.stop() }
            runCatching { p.release() }
        }
    }

    /**
     * Blocking playback of one MP3 chunk; true when it played to the end.
     * Bounded by a per-chunk cap: a MediaPlayer that never fires completion
     * used to hang this latch (and the single playback worker, so every later
     * utterance) forever.
     */
    private fun play(
        file: File,
        loud: Boolean,
        gen: Int,
        chunkLength: Int,
        onFirstAudio: () -> Unit,
    ): Boolean {
        val done = CountDownLatch(1)
        val errored = AtomicBoolean(false)
        val mp = MediaPlayer()
        return try {
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(
                        if (loud) AudioAttributes.USAGE_ALARM
                        else AudioOutputRouter.speechUsage()
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener { done.countDown() }
            mp.setOnErrorListener { _, _, _ -> errored.set(true); done.countDown(); true }
            mp.prepare()
            if (gen != generation.get()) return false
            player = mp
            mp.start()
            onFirstAudio()
            val capMs = com.aura.aura_ui.agent.conversation.VoiceStallPolicy
                .elevenLabsChunkCapMs(chunkLength)
            val deadline = System.currentTimeMillis() + capMs
            while (gen == generation.get() && !done.await(100, TimeUnit.MILLISECONDS)) {
                // Poll so stop()/a newer utterance can cut playback promptly.
                if (System.currentTimeMillis() >= deadline) {
                    Log.w(TAG, "ElevenLabs chunk exceeded ${capMs}ms cap — ending playback")
                    errored.set(true)
                    break
                }
            }
            gen == generation.get() && !errored.get()
        } catch (t: Throwable) {
            Log.w(TAG, "ElevenLabs playback error: ${t.message}")
            false
        } finally {
            if (player === mp) player = null
            runCatching { mp.release() }
        }
    }

    /** One TTS request → MP3 in cacheDir. Throws with a human reason on any failure. */
    private fun download(
        context: Context,
        text: String,
        voiceId: String,
        apiKey: String,
        speed: Float,
    ): File {
        val body = JSONObject()
            .put("text", text)
            .put("model_id", MODEL)
            .put(
                "voice_settings", JSONObject()
                    .put("stability", 0.5)
                    .put("similarity_boost", 0.75)
                    .put("style", 0.0)
                    .put("use_speaker_boost", true)
                    .put("speed", speed.coerceIn(0.7f, 1.2f).toDouble())
            )
            .toString()
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(
                "https://api.elevenlabs.io/v1/text-to-speech/$voiceId" +
                    "?output_format=mp3_44100_128"
            )
            .header("xi-api-key", apiKey)
            .header("Accept", "audio/mpeg")
            .post(body)
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                // Status only — never log the key, headers, or response body.
                throw IllegalStateException(
                    when (response.code) {
                        401 -> "ElevenLabs rejected the API key (401)"
                        404 -> "ElevenLabs voice not found (404) — check the voice id"
                        422 -> "ElevenLabs could not speak this text (422)"
                        429 -> "ElevenLabs quota or rate limit reached (429)"
                        else -> "ElevenLabs request failed (${response.code})"
                    }
                )
            }
            val body = response.body
                ?: throw IllegalStateException("ElevenLabs returned no audio")
            if (body.contentLength() > MAX_AUDIO_BYTES) {
                throw IllegalStateException("ElevenLabs audio too large")
            }
            val bytes = body.bytes()
            if (bytes.size > MAX_AUDIO_BYTES) {
                throw IllegalStateException("ElevenLabs audio too large")
            }
            if (bytes.isEmpty()) throw IllegalStateException("ElevenLabs returned empty audio")
            val file = File.createTempFile("elevenlabs-", ".mp3", context.cacheDir)
            file.writeBytes(bytes)
            return file
        }
    }

    private fun reasonOf(t: Throwable): String {
        var cur: Throwable? = t
        while (cur != null) {
            val msg = cur.message
            if (!msg.isNullOrBlank() && cur !is java.util.concurrent.ExecutionException) {
                return when {
                    "Unable to resolve host" in msg || "Failed to connect" in msg ->
                        "No network for ElevenLabs"
                    "timeout" in msg.lowercase() -> "ElevenLabs timed out"
                    else -> msg
                }
            }
            cur = cur.cause
        }
        return "ElevenLabs unavailable"
    }

    /**
     * Sentence-packed chunks under the API's per-request limit; markdown stripped.
     * The first chunk is the first sentence alone, so speech starts after
     * one short download while [speak] prefetches the rest behind playback
     * — a long reply no longer waits for one giant download before making
     * a sound.
     */
    internal fun chunk(text: String): List<String> {
        val sentences = SentenceSplitter.splitAll(text)
        if (sentences.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        var current = StringBuilder()
        fun flushCurrent() {
            if (current.isNotEmpty()) {
                out += current.toString()
                current = StringBuilder()
            }
        }
        for ((index, sentence) in sentences.withIndex()) {
            // A single sentence over the hard cap is cut at clause/word breaks.
            var rest = sentence
            while (rest.length > MAX_CHUNK_CHARS) {
                flushCurrent()
                val window = rest.substring(0, MAX_CHUNK_CHARS)
                val cut = maxOf(
                    window.lastIndexOf(". "), window.lastIndexOf("! "),
                    window.lastIndexOf("? "), window.lastIndexOf("। "),
                    window.lastIndexOf(' '),
                ).takeIf { it > MAX_CHUNK_CHARS / 2 } ?: MAX_CHUNK_CHARS
                out += rest.substring(0, cut).trim()
                rest = rest.substring(cut).trim()
            }
            if (current.isNotEmpty() && current.length + 1 + rest.length > MAX_CHUNK_CHARS) {
                flushCurrent()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(rest)
            // The first chunk is the first sentence alone, so speech
            // starts after one short download; packing more sentences
            // into it only delays the start.
            if (index == 0 && sentences.size > 1) flushCurrent()
        }
        flushCurrent()
        if (out.size > MAX_CHUNKS) {
            Log.w(TAG, "text truncated to $MAX_CHUNKS chunks for speech")
        }
        return out.take(MAX_CHUNKS)
    }
}
