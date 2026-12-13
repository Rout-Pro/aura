package com.aura.aura_ui.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceTtsPipelineTest {

    /** Fake engine: records sentences, completes only when the test says so. */
    private class FakeSpeaker {
        val spoken = mutableListOf<String>()
        val prefetched = mutableListOf<String>()
        var stopped = false
        private var pendingDone: (() -> Unit)? = null

        fun speak(sentence: String, onDone: () -> Unit) {
            spoken += sentence
            pendingDone = onDone
        }

        fun completeCurrent() {
            val done = pendingDone
            pendingDone = null
            done?.invoke()
        }
    }

    private fun pipeline(
        fake: FakeSpeaker,
        onComplete: () -> Unit = {},
    ) = SentenceTtsPipeline(
        speakOne = fake::speak,
        stopCurrent = { fake.stopped = true },
        prefetch = { fake.prefetched += it },
        onComplete = onComplete,
    )

    @Test
    fun `sentences speak in order, one at a time, next prefetched while current plays`() {
        val fake = FakeSpeaker()
        var completed = false
        val pipe = pipeline(fake) { completed = true }

        pipe.enqueue("Pehla vakya.")
        // First sentence starts immediately, before the stream finishes.
        assertEquals(listOf("Pehla vakya."), fake.spoken)

        pipe.enqueue("Doosra vakya.")
        pipe.enqueue("Teesra vakya.")
        pipe.finish()
        // Still only the first speaking; the next is warmed up behind it.
        assertEquals(listOf("Pehla vakya."), fake.spoken)
        assertTrue("Doosra vakya." in fake.prefetched)
        assertTrue(!completed)

        fake.completeCurrent()
        assertEquals(listOf("Pehla vakya.", "Doosra vakya."), fake.spoken)
        fake.completeCurrent()
        assertEquals(
            listOf("Pehla vakya.", "Doosra vakya.", "Teesra vakya."),
            fake.spoken,
        )
        assertTrue(!completed)
        fake.completeCurrent()
        assertTrue(completed)
    }

    @Test
    fun `completion waits for finish even when the queue drains`() {
        val fake = FakeSpeaker()
        var completions = 0
        val pipe = pipeline(fake) { completions++ }
        pipe.enqueue("Ek hi vakya.")
        fake.completeCurrent()
        assertEquals(0, completions)
        pipe.finish()
        assertEquals(1, completions)
        // finish is idempotent.
        pipe.finish()
        assertEquals(1, completions)
    }

    @Test
    fun `empty stream completes on finish`() {
        var completed = false
        val pipe = pipeline(FakeSpeaker()) { completed = true }
        pipe.finish()
        assertTrue(completed)
    }

    @Test
    fun `cancel cuts current, drops queue, suppresses completion`() {
        val fake = FakeSpeaker()
        var completed = false
        val pipe = pipeline(fake) { completed = true }
        pipe.enqueue("Bol raha hoon.")
        pipe.enqueue("Ye kabhi nahi bolega.")
        pipe.cancel()
        assertTrue(fake.stopped)
        // A late engine callback after cancel must not advance the queue.
        fake.completeCurrent()
        assertEquals(listOf("Bol raha hoon."), fake.spoken)
        pipe.finish()
        assertTrue(!completed)
        // Enqueue after cancel is ignored.
        pipe.enqueue("Aur ye bhi nahi.")
        assertEquals(listOf("Bol raha hoon."), fake.spoken)
    }

    @Test
    fun `blank sentences are skipped`() {
        val fake = FakeSpeaker()
        var completed = false
        val pipe = pipeline(fake) { completed = true }
        pipe.enqueue("   ")
        pipe.enqueue("")
        pipe.finish()
        assertEquals(emptyList<String>(), fake.spoken)
        assertTrue(completed)
    }
}
