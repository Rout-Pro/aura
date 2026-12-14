package com.aura.aura_ui.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.aura.aura_ui.agent.conversation.CaptionReveal
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.services.pcmLevelRms
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * On-device neural TTS (Piper / VITS medium via sherpa-onnx), pipelined: chunk N+1 is synthesized
 * while chunk N plays, and the status-strip caption follows the playback head word by word.
 *
 * - Contract: at most one voice loaded at a time (~64 MB model); picking another voice swaps it on
 *   the next [speak]. A new [speak] or [stop] cancels whatever is playing. `onStart` fires on the
 *   player thread when the first audio reaches the speaker; `onDone` fires only for an utterance
 *   that played to the end. Publishes captions via `AgentStatusRegistry.setSpoken`.
 * - Threading: the engine is created, used and released only on the [synth] thread. Releasing it
 *   from anywhere else while a `generate` runs crashes in native code.
 * - Fails: [speak] returns false when the voice isn't downloaded; a load or synthesis error ends
 *   the utterance early (logged), `onDone` does not fire, and `onError` fires instead so the
 *   caller can fall back to the next voice. An unreadable cache file is re-synthesized.
 * - Reads: the voice's `LocalVoiceModels.piper` files. Reads/Writes: `filesDir/tts-cache/` when `cache` is set.
 * - Why Piper: on phone CPUs it synthesizes at roughly 0.1–0.2× real time, so it keeps ahead of
 *   playback even on low-end chips; larger neural voices (82M-param Kokoro) run slower than real time there.
 * - Why `USAGE_MEDIA`: speaker output at media volume, full band. Call audio is quiet, narrowband
 *   and follows the call volume. Must match `AuraTTSManager.applyAudioRouting`.
 */
object PiperSpeaker {
    private const val TAG = "PiperSpeaker"
    private const val SLICE_MS = 100
    private const val DRAIN_SLACK_MS = 500L

    /** Two, not four: on big.LITTLE chips extra threads land on the slow cores and add sync cost. */
    private const val NUM_THREADS = 2

    private class Chunk(val text: String, val samples: FloatArray, val sampleRate: Int)
    private val END = Chunk("", FloatArray(0), 0)

    private class Loaded(val dirName: String, val tts: OfflineTts)

    private val synth = Executors.newSingleThreadExecutor { Thread(it, "piper-synth") }
    private val player = Executors.newSingleThreadExecutor { Thread(it, "piper-play") }
    private val generation = AtomicInteger()
    /** Touched only on [synth]. */
    private var loaded: Loaded? = null
    @Volatile private var track: AudioTrack? = null

    fun isAvailable(context: Context, voice: LocalVoices.Voice): Boolean =
        LocalVoiceModels.isReady(context, voice.model)

    /** Load [voice] ahead of the first reply. Queued on [synth]; Piper loads in well under a second. */
    fun preload(context: Context, voice: LocalVoices.Voice) {
        if (!isAvailable(context, voice)) return
        val app = context.applicationContext
        synth.execute {
            runCatching { engine(app, voice.model) }.onFailure { Log.e(TAG, "Piper preload failed", it) }
        }
    }

    /**
     * Speak [text] in [voice]. With [cache], each chunk's audio is kept on disk and replayed without
     * loading the model, so fixed phrases (the greeting) start instantly. Only pass it for a small fixed set.
     */
    fun speak(
        context: Context,
        text: String,
        voice: LocalVoices.Voice,
        cache: Boolean = false,
        /** Speaking-rate multiplier (profile pace × user speed slider); 1.0 = model default. */
        speed: Float = 1.0f,
        /** Alarm-stream playback for the remote SAY command; normal replies play as media. */
        loud: Boolean = false,
        /** Output gain 0..1 applied to the samples (clipping-guarded); 1.0 = as synthesized. */
        volume: Float = 1.0f,
        /** Real silence inserted between chunks, in milliseconds; 0 = chunks play back to back. */
        pauseMs: Int = 0,
        onStart: () -> Unit = {},
        /** Fires instead of [onDone] when synthesis/playback failed before finishing. */
        onError: () -> Unit = {},
        onDone: () -> Unit,
    ): Boolean {
        if (!isAvailable(context, voice)) return false
        val gen = generation.incrementAndGet()
        val app = context.applicationContext
        val model = voice.model
        val chunks = SpeechChunker.split(text)
        val full = chunks.joinToString(" ")
        val offsets = PlaybackCaption.offsets(chunks)
        // Bounded: synth ran the whole long text ahead into memory; a plain
        // put() on a full queue would wedge synth after stop(), so offer
        // with a generation check instead.
        val queue = LinkedBlockingQueue<Chunk>(4)
        synth.execute {
            try {
                for (chunk in chunks) {
                    if (gen != generation.get()) break
                    // Cached audio is speed-specific: a phrase cached at one pace must not
                    // replay at that pace after the user changes the speed slider.
                    val file = if (cache) cacheFile(app, model, chunk, speed) else null
                    val raw = file?.let { readCached(it, chunk) }
                        ?: synthesize(app, chunk, model, speed).also { c ->
                            file?.let { writeCached(it, c) }
                        }
                    // Volume is applied after the cache read/write, so cached audio stays at
                    // full level and a volume change never replays at the old gain.
                    val produced = if (volume == 1.0f) raw
                    else Chunk(raw.text, scaleSamples(raw.samples, volume), raw.sampleRate)
                    while (gen == generation.get() &&
                        !queue.offer(produced, 100, java.util.concurrent.TimeUnit.MILLISECONDS)
                    ) {
                        // Player is behind; wait, but abandon promptly on stop.
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Piper synthesis failed: ${t.message}", t)
            } finally {
                val endDeadline = System.currentTimeMillis() + 5_000
                while (!queue.offer(END, 100, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    if (System.currentTimeMillis() > endDeadline) break
                    if (gen != generation.get() && queue.isNotEmpty()) break
                }
            }
        }
        player.execute {
            val finished = runCatching { play(app, queue, gen, full, offsets, loud, pauseMs, onStart) }
                .onFailure { Log.e(TAG, "Piper playback failed: ${it.message}", it) }
                .getOrDefault(false)
            if (gen == generation.get()) {
                if (finished) onDone() else onError()
            }
        }
        return true
    }

    fun stop() {
        generation.incrementAndGet()
        track?.let { runCatching { it.pause(); it.flush() } }
    }

    /** True when every chunk played; false when cancelled by a newer speak/stop or nothing was produced. */
    private fun play(
        context: Context,
        queue: LinkedBlockingQueue<Chunk>,
        gen: Int,
        full: String,
        offsets: IntArray,
        loud: Boolean,
        pauseMs: Int,
        onStart: () -> Unit,
    ): Boolean {
        var out: AudioTrack? = null
        var written = 0 // frames handed to the track so far
        // Synth-stall deadline: poll() returning null forever (synth thread
        // wedged in native code) used to loop here indefinitely and onDone/
        // onError never fired, wedging the caller in THINKING.
        var lastChunkAtMs = System.currentTimeMillis()
        val segments = ArrayList<PlaybackCaption.Segment>()
        // (startFrame, samples) per chunk, for the lip-sync level: the
        // RMS is read at the playback head, so the character Orb's
        // mouth follows the audio actually leaving the speaker, not
        // the audio merely buffered ahead of it.
        val playedChunks = ArrayList<Pair<Int, FloatArray>>()
        fun follow(t: AudioTrack) {
            publish(PlaybackCaption.at(full, segments, t.playbackHeadPosition))
            val head = t.playbackHeadPosition
            val chunk = playedChunks.lastOrNull { head >= it.first }
            if (chunk != null) {
                val window = (t.sampleRate / 20).coerceAtLeast(256) // ~50ms
                VoiceStatusRegistry.setAudioLevel(
                    pcmLevelRms(chunk.second, head - chunk.first, window),
                )
            }
        }
        try {
            while (gen == generation.get()) {
                val chunk = queue.poll(50, TimeUnit.MILLISECONDS)
                if (chunk == null) {
                    if (System.currentTimeMillis() - lastChunkAtMs >
                        com.aura.aura_ui.agent.conversation.VoiceStallPolicy.PIPER_SYNTH_STALL_MS
                    ) {
                        Log.e(TAG, "Piper synth stalled — ending utterance honestly")
                        return false
                    }
                    // The next chunk is still being synthesized; buffered audio keeps playing.
                    out?.let(::follow)
                    continue
                }
                lastChunkAtMs = System.currentTimeMillis()
                if (chunk === END) {
                    val t = out ?: break
                    drain(t, written, gen) { follow(t) }
                    if (gen == generation.get()) publish(CaptionReveal.sentence(full, full.length))
                    break
                }
                val t = out ?: newTrack(context, chunk.sampleRate, loud).also { out = it; track = it; it.play(); onStart() }
                if (pauseMs > 0 && segments.isNotEmpty()) {
                    // Actual silence samples between chunks (not a sleep: buffered audio would
                    // keep playing through a sleep and the gap would land in the wrong place).
                    // Counted in `written`, so caption segments after the gap stay aligned.
                    val silence = silenceSamples(chunk.sampleRate, pauseMs)
                    var sOffset = 0
                    val sSlice = chunk.sampleRate * SLICE_MS / 1000
                    while (sOffset < silence.size && gen == generation.get()) {
                        val n = minOf(sSlice, silence.size - sOffset)
                        t.write(silence, sOffset, n, AudioTrack.WRITE_BLOCKING)
                        sOffset += n
                        written += n
                        follow(t)
                    }
                }
                segments += PlaybackCaption.Segment(written, chunk.samples.size, offsets[segments.size], chunk.text.length)
                playedChunks += written to chunk.samples
                val slice = chunk.sampleRate * SLICE_MS / 1000
                var offset = 0
                while (offset < chunk.samples.size && gen == generation.get()) {
                    val n = minOf(slice, chunk.samples.size - offset)
                    t.write(chunk.samples, offset, n, AudioTrack.WRITE_BLOCKING)
                    offset += n
                    written += n
                    follow(t)
                }
            }
            return segments.isNotEmpty() && gen == generation.get()
        } finally {
            // Speaking level back to silence: the Orb's mouth closes.
            VoiceStatusRegistry.setAudioLevel(0f)
            out?.let {
                if (track === it) track = null
                runCatching { it.stop() }
                it.release()
            }
        }
    }

    /**
     * Wait for the buffered tail to play: write() returns once audio is buffered, not played.
     *
     * - Why the deadline: on some devices a stream track's playback head stops a few frames short
     *   of what was written, which would wait forever and never fire `onDone`.
     */
    private fun drain(t: AudioTrack, written: Int, gen: Int, onTick: () -> Unit) {
        val remainingMs = (written - t.playbackHeadPosition).coerceAtLeast(0).toLong() * 1000 / t.sampleRate
        val deadline = System.currentTimeMillis() + remainingMs + DRAIN_SLACK_MS
        while (gen == generation.get() && t.playbackHeadPosition < written && System.currentTimeMillis() < deadline) {
            onTick()
            Thread.sleep(30)
        }
    }

    /** [samples] scaled by [volume] (clamped 0..1), each result clamped to [-1, 1] so a hot
     *  synthesis can never clip the float track. Returns a copy; the input is left untouched. */
    internal fun scaleSamples(samples: FloatArray, volume: Float): FloatArray {
        val gain = volume.coerceIn(0f, 1f)
        return FloatArray(samples.size) { (samples[it] * gain).coerceIn(-1f, 1f) }
    }

    /** [pauseMs] of digital silence at [sampleRate]; pause clamped to 0..10 s. */
    internal fun silenceSamples(sampleRate: Int, pauseMs: Int): FloatArray =
        FloatArray(sampleRate * pauseMs.coerceIn(0, 10_000) / 1000)

    private fun publish(words: String) {
        if (words.isNotBlank()) AgentStatusRegistry.setSpoken(words)
    }

    private fun synthesize(
        context: Context,
        text: String,
        model: LocalVoiceModels.Model,
        speed: Float = 1.0f,
    ): Chunk {
        val tts = engine(context, model)
        val started = System.currentTimeMillis()
        val audio = tts.generate(text, 0, speed.coerceIn(0.5f, 2.0f))
        // The real-time factor on this device: < 1 keeps ahead of playback. Read this on a low-end phone.
        val seconds = audio.samples.size / audio.sampleRate.toFloat()
        val ms = System.currentTimeMillis() - started
        Log.d(TAG, "synth $ms ms for ${"%.1f".format(seconds)} s (RTF ${"%.2f".format(ms / 1000f / seconds)}): ${text.take(40)}")
        return Chunk(text, audio.samples, audio.sampleRate)
    }

    /** Keyed by voice: every Piper voice is speaker 0, so a speaker id alone would replay the old voice. */
    private fun cacheFile(
        context: Context,
        model: LocalVoiceModels.Model,
        text: String,
        speed: Float = 1.0f,
    ): File =
        File(
            context.filesDir,
            "tts-cache/${model.dirName}-${text.hashCode().toUInt()}-${(speed * 100).toInt()}.pcm",
        )

    /** File layout: sample rate (int), sample count (int), float samples. Null when missing or corrupt. */
    private fun readCached(file: File, text: String): Chunk? = runCatching {
        DataInputStream(file.inputStream().buffered()).use { input ->
            val rate = input.readInt()
            Chunk(text, FloatArray(input.readInt()) { input.readFloat() }, rate)
        }
    }.getOrNull()

    private fun writeCached(file: File, chunk: Chunk) {
        runCatching {
            file.parentFile?.mkdirs()
            val part = File(file.path + ".part")
            DataOutputStream(part.outputStream().buffered()).use { out ->
                out.writeInt(chunk.sampleRate)
                out.writeInt(chunk.samples.size)
                chunk.samples.forEach(out::writeFloat)
            }
            part.renameTo(file)
        }.onFailure { Log.w(TAG, "TTS cache write failed: ${it.message}") }
    }

    /** The engine for [model], swapping out any other voice first. [synth] thread only. */
    private fun engine(context: Context, model: LocalVoiceModels.Model): OfflineTts {
        loaded?.takeIf { it.dirName == model.dirName }?.let { return it.tts }
        loaded?.tts?.release()
        loaded = null
        return load(context, model).also { loaded = Loaded(model.dirName, it) }
    }

    private fun load(context: Context, model: LocalVoiceModels.Model): OfflineTts {
        val d = LocalVoiceModels.dir(context, model).absolutePath
        val started = System.currentTimeMillis()
        val config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(
                    model = "$d/${model.files.first()}",
                    tokens = "$d/tokens.txt",
                    dataDir = "$d/espeak-ng-data",
                ),
                numThreads = NUM_THREADS,
            ),
        )
        // assetManager = null → paths are plain files, not APK assets.
        return OfflineTts(assetManager = null, config = config).also {
            Log.i(TAG, "${model.dirName} loaded in ${System.currentTimeMillis() - started} ms, ${it.sampleRate()} Hz")
        }
    }

    private fun newTrack(context: Context, sampleRate: Int, loud: Boolean = false): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT,
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    // Media normally; voice-communication while a Live session owns the
                    // route, so this line rides the session's SCO device instead of
                    // forcing an A2DP profile switch on the earbuds mid-conversation.
                    .setUsage(
                        if (loud) AudioAttributes.USAGE_ALARM
                        else com.aura.aura_ui.audio.AudioOutputRouter.speechUsage()
                    )
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setBufferSizeInBytes(minBuf * 4)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        // USAGE_MEDIA already follows the media route (Bluetooth A2DP when connected), which
        // is what Auto wants. Only an explicit Phone-speaker choice pins the loudspeaker.
        if (!loud && !com.aura.aura_ui.audio.AudioOutputRouter.isCommSessionActive() &&
            com.aura.aura_ui.data.preferences.VoicePreferences.audioOutputMode(context) ==
            com.aura.aura_ui.data.preferences.AudioOutputMode.PHONE_SPEAKER
        ) {
            runCatching {
                val am = context.getSystemService(Context.AUDIO_SERVICE)
                    as android.media.AudioManager
                val speaker = am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)
                    .firstOrNull { it.type == android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                if (speaker != null) track.setPreferredDevice(speaker)
            }
        }
        return track
    }
}
