package com.aura.aura_ui.voice

/**
 * Incremental sentence splitter for streaming replies: text deltas in,
 * complete sentences out — so TTS can start on the first sentence while the
 * rest of the reply is still being generated.
 *
 * - Contract: [feed] returns only sentences that are certainly finished (a
 *   terminator followed by whitespace and more text, or a newline). A
 *   terminator at the very end of the buffer is held — the next delta might
 *   turn "3." into "3.5" or "Dr." into "Dr. Sharma" — and released by the
 *   next delta or by [flush]. Half a sentence is never emitted.
 * - Hindi/Hinglish aware: Devanagari danda (।) and double danda (॥) end
 *   sentences exactly like `.`/`!`/`?`.
 * - Not fooled by decimals (3.5), common abbreviations (Dr., Mr., e.g., i.e.,
 *   vs., approx.), initials (A. P. J.), or ellipses (wait… / wait...).
 * - Markdown is stripped the same way [SpeechChunker] strips it, so a
 *   streamed reply is spoken, not read out as asterisks.
 * - Pure and single-threaded by design: one splitter per reply stream,
 *   fed from one thread.
 */
class SentenceSplitter {

    private val buffer = StringBuilder()

    /** Feed one streamed delta; returns the sentences it completed (possibly none). */
    fun feed(delta: String): List<String> {
        if (delta.isEmpty()) return emptyList()
        buffer.append(delta)
        return drain(final = false)
    }

    /** End of stream: returns whatever remains as the last sentence(s). */
    fun flush(): List<String> = drain(final = true)

    /** Drop buffered text without emitting (cancel). */
    fun reset() = buffer.setLength(0)

    private fun drain(final: Boolean): List<String> {
        val out = mutableListOf<String>()
        while (true) {
            val cut = findBoundary(final) ?: break
            val sentence = clean(buffer.substring(0, cut))
            buffer.delete(0, cut)
            // Swallow the whitespace/newlines that separated the sentences.
            var skip = 0
            while (skip < buffer.length && buffer[skip].isWhitespace()) skip++
            buffer.delete(0, skip)
            if (sentence.isNotEmpty()) out += sentence
        }
        if (final && buffer.isNotEmpty()) {
            val rest = clean(buffer.toString())
            buffer.setLength(0)
            if (rest.isNotEmpty()) out += rest
        }
        return out
    }

    /**
     * Index just past the first complete sentence in the buffer, or null when
     * no sentence is certainly finished yet. A boundary needs the terminator
     * (plus any closing quotes/brackets) followed by whitespace and then a
     * non-whitespace character — proof the sentence really ended — unless
     * [final], where end-of-buffer is proof enough. A newline always ends a
     * sentence (list items, paragraph breaks in streamed replies).
     */
    private fun findBoundary(final: Boolean): Int? {
        val s = buffer
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\n') {
                // Blank leading lines are not a sentence; drain() skips them.
                if (s.substring(0, i).isBlank()) return i + 1
                return i
            }
            if (c in TERMINATORS) {
                // Ellipsis: "..." or "…" is a pause, not a full stop, unless
                // what follows clearly starts a new sentence (capital/digit
                // after whitespace) — handled by the generic check below with
                // the whole run consumed.
                var end = i + 1
                if (c == '.') while (end < s.length && s[end] == '.') end++
                val isEllipsis = end - i > 1 || c == '…'
                if (!isEllipsis && c == '.' && isAbbreviationOrNumber(s, i)) {
                    i = end
                    continue
                }
                // Closing quotes/brackets belong to the sentence: `…done." Next`
                var after = end
                while (after < s.length && s[after] in CLOSERS) after++
                if (after >= s.length) {
                    // Terminator is the last thing we have: hold it (the next
                    // delta may continue the sentence) unless the stream ended.
                    return if (final) after else null
                }
                if (!s[after].isWhitespace()) {
                    // "hello.world" / "3.5" style: not a boundary.
                    i = end
                    continue
                }
                var next = after
                while (next < s.length && s[next].isWhitespace()) next++
                if (next >= s.length) {
                    // Only whitespace after the terminator so far: same hold.
                    return if (final) after else null
                }
                if (isEllipsis && !s[next].isUpperCase() && !s[next].isDigit() &&
                    s[next] !in DEVANAGARI_RANGE
                ) {
                    // "wait... phir kya hua" — same sentence continues.
                    i = end
                    continue
                }
                return after
            }
            i++
        }
        return null
    }

    /** True when the '.' at [dot] belongs to a decimal, abbreviation, or initial. */
    private fun isAbbreviationOrNumber(s: CharSequence, dot: Int): Boolean {
        // Decimal: digit '.' digit (the digit-after case is also caught by the
        // no-whitespace rule, but "Rs. 500" style needs the abbreviation list).
        if (dot > 0 && s[dot - 1].isDigit()) {
            // "3." at a real sentence end ("It costs 3. Done.") still splits:
            // only treat as number when a digit follows immediately.
            if (dot + 1 < s.length && s[dot + 1].isDigit()) return true
        }
        // Word immediately before the dot.
        var start = dot
        while (start > 0 && (s[start - 1].isLetter() || s[start - 1] == '.')) start--
        val word = s.substring(start, dot).lowercase()
        if (word in ALWAYS_HOLD) return true
        if (word in ABBREVIATIONS) {
            // "etc. Next sentence" really ended; "Rs. 500" / "approx. five" did not.
            var next = dot + 1
            while (next < s.length && s[next].isWhitespace()) next++
            return next >= s.length || !s[next].isUpperCase()
        }
        // Single-letter initial: "A. P. J. Abdul Kalam" — but a lone letter
        // ending a real sentence ("Option A. Next…") is rare in replies and
        // holding it only merges two sentences into one utterance, never
        // speaks half a sentence.
        if (word.length == 1 && word[0].isLetter()) return true
        return false
    }

    private fun clean(raw: String): String =
        MARKDOWN.replace(raw) { it.groupValues[1] }
            .replace(WHITESPACE, " ")
            .trim()

    companion object {
        private val TERMINATORS = setOf('.', '!', '?', '।', '॥', '…')
        private val CLOSERS = setOf('"', '\'', '”', '’', ')', ']', '}')
        private val DEVANAGARI_RANGE = 'ऀ'..'ॿ'
        private val MARKDOWN = Regex("[*_#`>|]+|\\[([^\\]]*)]\\([^)]*\\)")
        private val WHITESPACE = Regex("\\s+")
        /** Titles / Latin abbreviations: a capital after them is still the same sentence. */
        private val ALWAYS_HOLD = setOf(
            "dr", "mr", "mrs", "ms", "prof", "sr", "jr", "st", "e.g", "i.e",
        )
        private val ABBREVIATIONS = setOf(
            "vs", "etc", "approx", "rs", "no", "fig", "dept", "govt", "min",
            "max", "sec", "hr", "km", "cm", "mm", "kg", "gm", "ml", "lt",
        )

        /** Split a complete (non-streaming) reply into sentences. */
        fun splitAll(text: String): List<String> {
            val splitter = SentenceSplitter()
            return splitter.feed(text) + splitter.flush()
        }
    }
}
