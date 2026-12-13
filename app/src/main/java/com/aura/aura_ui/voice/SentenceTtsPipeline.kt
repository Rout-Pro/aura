package com.aura.aura_ui.voice

import java.util.ArrayDeque

/**
 * Sentence-by-sentence speech queue for a streaming reply: the first complete
 * sentence starts speaking immediately, later sentences queue behind it in
 * order, and [prefetch] is offered the next sentence while the current one
 * plays so synthesis/download overlaps playback instead of leaving a gap.
 *
 * - Contract: sentences speak strictly in enqueue order, one at a time.
 *   [finish] marks end-of-stream; [onComplete] fires exactly once, after the
 *   last queued sentence finishes (or immediately if none was queued).
 *   [cancel] drops everything queued, stops the current sentence via
 *   [stopCurrent], and suppresses [onComplete] — the same "no callbacks after
 *   stop" rule `AuraTTSManager.speak` documents.
 * - [speakOne] must call its `onDone` exactly once per sentence (the manager's
 *   watchdog guarantees this); a sentence whose engine failed still counts as
 *   done so the queue never wedges.
 * - Threading: [enqueue]/[finish]/[cancel] may come from any thread (stream
 *   collector, UI); `onDone` may arrive on an engine thread. All state moves
 *   under one lock; callbacks run outside it.
 */
class SentenceTtsPipeline(
    private val speakOne: (sentence: String, onDone: () -> Unit) -> Unit,
    private val stopCurrent: () -> Unit,
    /** Warm up synthesis for [sentence] while the previous one plays. Best-effort. */
    private val prefetch: (sentence: String) -> Unit = {},
    private val onFirstStart: () -> Unit = {},
    private val onComplete: () -> Unit = {},
) {
    private val lock = Any()
    private val queue = ArrayDeque<String>()
    private var speaking = false
    private var finished = false
    private var cancelled = false
    private var completed = false
    private var startedAny = false
    /** Generation so a stale onDone (after cancel) cannot advance a dead queue. */
    private var generation = 0

    fun enqueue(sentence: String) {
        val trimmed = sentence.trim()
        if (trimmed.isEmpty()) return
        val toSpeak: String?
        val toPrefetch: String?
        synchronized(lock) {
            if (cancelled || completed) return
            queue.addLast(trimmed)
            toSpeak = if (!speaking) nextLocked() else null
            toPrefetch = if (toSpeak == null) trimmed else queue.peekFirst()
        }
        // Already speaking: warm this sentence up behind the current one.
        if (toSpeak == null) toPrefetch?.let { runCatching { prefetch(it) } }
        toSpeak?.let { start(it) }
    }

    fun enqueueAll(sentences: List<String>) = sentences.forEach(::enqueue)

    /** No more sentences are coming. Completion fires when the queue drains. */
    fun finish() {
        val completeNow: Boolean
        synchronized(lock) {
            finished = true
            completeNow = !speaking && queue.isEmpty() && !cancelled && !completed
            if (completeNow) completed = true
        }
        if (completeNow) onComplete()
    }

    /** Stop everything: queued sentences never speak, current one is cut. */
    fun cancel() {
        val wasSpeaking: Boolean
        synchronized(lock) {
            if (cancelled || completed) return
            cancelled = true
            generation++
            queue.clear()
            wasSpeaking = speaking
            speaking = false
        }
        if (wasSpeaking) runCatching { stopCurrent() }
    }

    val isCancelled: Boolean get() = synchronized(lock) { cancelled }
    val isCompleted: Boolean get() = synchronized(lock) { completed }

    /** Caller holds [lock] and nothing is speaking. */
    private fun nextLocked(): String? {
        val next = queue.pollFirst() ?: return null
        speaking = true
        return next
    }

    private fun start(sentence: String) {
        val gen: Int
        val first: Boolean
        val upcoming: String?
        synchronized(lock) {
            gen = generation
            first = !startedAny
            startedAny = true
            upcoming = queue.peekFirst()
        }
        if (first) runCatching { onFirstStart() }
        upcoming?.let { runCatching { prefetch(it) } }
        speakOne(sentence) { onSentenceDone(gen) }
    }

    private fun onSentenceDone(gen: Int) {
        var toSpeak: String? = null
        var completeNow = false
        synchronized(lock) {
            if (cancelled || completed || gen != generation) return
            speaking = false
            toSpeak = nextLocked()
            if (toSpeak == null && finished) {
                completed = true
                completeNow = true
            }
        }
        toSpeak?.let { start(it) }
        if (completeNow) onComplete()
    }
}
