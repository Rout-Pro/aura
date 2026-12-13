package com.aura.aura_ui.agent.conversation

/**
 * Pure deadlines/caps for the "voice/chat atak gaya" fixes (v15 slice A).
 *
 * Every wait that used to be unbounded — Live setup, a TTS callback, the
 * SpeechRecognizer, a legacy backend reply — gets its number from here so the
 * arithmetic is unit-testable without Android, and so the call sites read as
 * policy rather than magic numbers. Nothing here touches state; callers own
 * the timers.
 */
object VoiceStallPolicy {

    /** First Live connect: SetupComplete must land within this or we surface + reconnect. */
    const val LIVE_SETUP_WATCHDOG_MS = 12_000L

    /** SpeechRecognizer: no result/error within this → cancel/destroy, back to IDLE. */
    const val SPEECH_RECOGNIZER_WATCHDOG_MS = 15_000L

    /** Legacy backend text turn: no reply activity within this → honest error, not THINKING forever. */
    const val BACKEND_REPLY_WATCHDOG_MS = 30_000L

    /** Typed commands queued behind a running agent run; beyond this we say so instead of dropping. */
    const val MAX_QUEUED_AGENT_COMMANDS = 5

    /**
     * Live playback queue cap (chunks). Chunks arrive faster than realtime, but a
     * healthy turn is seconds of audio; an unbounded queue on a stalled drain is
     * minutes of stale speech waiting to ambush the user. ~600 chunks is far
     * beyond one reply's burst, so hitting it means the drain is wedged and the
     * oldest audio is worthless.
     */
    const val MAX_LIVE_AUDIO_CHUNKS = 600

    /**
     * How long a TTS utterance may run before its completion callback is
     * declared lost. Scales with text length (a long reply legitimately speaks
     * for a while) with a floor for synthesis/network latency and a hard cap so
     * THINKING/RESPONDING can never wedge forever.
     *
     * ~70 ms/char ≈ 14 chars/s, slower than any engine here actually speaks, so
     * a healthy utterance always finishes well inside its deadline.
     */
    fun ttsWatchdogMs(textLength: Int): Long =
        (TTS_BASE_MS + textLength.coerceAtLeast(0) * TTS_MS_PER_CHAR)
            .coerceIn(TTS_MIN_MS, TTS_MAX_MS)

    /**
     * ElevenLabs per-chunk playback cap: the MediaPlayer completion latch must
     * not wait forever on a player that never completes. Same scale as
     * [ttsWatchdogMs] but per downloaded chunk, with its own ceiling.
     */
    fun elevenLabsChunkCapMs(chunkLength: Int): Long =
        (TTS_BASE_MS + chunkLength.coerceAtLeast(0) * TTS_MS_PER_CHAR)
            .coerceIn(TTS_MIN_MS, ELEVENLABS_CHUNK_MAX_MS)

    /**
     * Piper player synth-stall deadline: if no synthesized chunk (and no END)
     * arrives for this long, synthesis is wedged and the player must end the
     * utterance honestly instead of polling the queue forever. Piper synth runs
     * at 0.1–0.2× realtime, so even a long chunk lands in a few seconds; 20 s of
     * silence is a stall, not slowness.
     */
    const val PIPER_SYNTH_STALL_MS = 20_000L

    private const val TTS_BASE_MS = 10_000L
    private const val TTS_MS_PER_CHAR = 70L
    private const val TTS_MIN_MS = 15_000L
    private const val TTS_MAX_MS = 180_000L
    private const val ELEVENLABS_CHUNK_MAX_MS = 120_000L
}
