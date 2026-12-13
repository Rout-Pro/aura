package com.aura.aura_ui.voice.neural

/**
 * Turns user-facing reply text into text a TTS engine can speak naturally, without changing
 * the meaning: markdown/code/JSON/URLs/emoji are simplified, numbers, dates, times, currency
 * and abbreviations are written the way they are pronounced (English or Hindi words), and
 * pause hints mark where the voice should breathe.
 *
 * Pure Kotlin, no Android dependencies. The original text is never mutated anywhere else;
 * [ProcessedSpeech.spokenText] is only for the speech engines and captions keep the original.
 */

/** Language of a sentence or a whole reply, as routing needs to know it. */
enum class SpeechLanguage {
    /** Hindi written in Devanagari script. Needs a Hindi voice. */
    DEVANAGARI_HINDI,

    /** Hindi/Hinglish written in Latin script ("kaam ho gaya hai"). */
    ROMAN_HINGLISH,

    ENGLISH,

    /** Devanagari and Latin text mixed in the same unit; contains Devanagari, so routing
     *  treats it like Hindi for offline voice selection. */
    MIXED,
}

/** One sentence and the language detected for it. */
data class SentenceLanguage(val sentence: String, val language: SpeechLanguage)

/** A suggested pause in [ProcessedSpeech.spokenText], at character offset [position]. */
data class PauseHint(val position: Int, val pauseMs: Int, val reason: String)

/**
 * Result of [SpeechTextProcessor.process].
 *
 * @property spokenText Text ready for a speech engine. Paragraph breaks are kept as "\n\n"
 *   so engines pause there; everything else is plain speakable text.
 * @property codeBlocksSkipped How many code blocks were replaced by the words "code block"
 *   instead of being read aloud.
 * @property urlsSimplified How many URLs/emails were reduced to their spoken domain.
 */
data class ProcessedSpeech(
    val spokenText: String,
    val language: SpeechLanguage,
    val sentences: List<String>,
    val sentenceLanguages: List<SentenceLanguage>,
    val pauseHints: List<PauseHint>,
    val codeBlocksSkipped: Int,
    val urlsSimplified: Int,
) {
    val isBlank: Boolean get() = spokenText.isBlank()
}

object SpeechTextProcessor {

    // Base pauses; SpeakingStyle.pauseFactor scales them at playback time.
    const val PAUSE_COMMA_MS = 150
    const val PAUSE_SENTENCE_MS = 350
    const val PAUSE_QUESTION_MS = 400
    const val PAUSE_ELLIPSIS_MS = 600
    const val PAUSE_PARAGRAPH_MS = 500

    /**
     * Common Roman-Hinglish words. Deliberately excludes words that are also ordinary
     * English ("main", "band", "par" is kept because assistant replies rarely use it as
     * English and the detector needs two hits anyway).
     */
    private val HINGLISH_WORDS = setOf(
        "hai", "hain", "nahi", "nahin", "kya", "kyun", "kyunki", "kaise", "kab", "kahan",
        "karo", "kar", "karke", "karna", "kiya", "ki", "ka", "ke", "ko", "se", "mein",
        "par", "bhi", "aur", "lekin", "matlab", "abhi", "theek", "accha", "acha", "bahut",
        "chahiye", "batao", "bata", "suno", "dekho", "mera", "meri", "mere", "tum", "tumhara",
        "aap", "aapka", "hum", "humara", "kaam", "gaya", "gayi", "gaye", "hua", "hui",
        "ho", "hoga", "hogi", "raha", "rahi", "rahe", "wala", "wali", "wale", "yeh", "ye",
        "woh", "wo", "is", "us", "ek", "do", "teen", "kal", "aaj", "subah", "shaam",
        "raat", "boss", "namaste", "dhanyavaad", "shukriya", "bilkul", "zaroor", "shayad",
        "phir", "toh", "to", "na", "arre", "dekha", "suna", "samajh", "samjha", "bol",
        "bolo", "bolna", "sunao", "dikhao", "chalao", "khol", "kholo", "bandh", "lagao",
        "bhejo", "bhej", "likho", "padho", "yaad", "bhool", "jaldi", "dheere", "thoda",
        "zyada", "kam", "sab", "kuch", "koi", "kabhi", "hamesha", "ab", "jab", "tab",
    )

    /**
     * Built-in pronunciation fixes for Latin-script text. Respelling is only used where
     * English voices reliably mispronounce the original; words they already say correctly
     * (Iris, Hinglish) are left alone.
     */
    private val BUILT_IN_DICTIONARY = mapOf(
        "WhatsApp" to "Whats App",
        "YouTube" to "You Tube",
        "Wi-Fi" to "Wi Fi",
        "WiFi" to "Wi Fi",
        "kya" to "kyaa",
        "nahi" to "nahee",
        "nahin" to "naheen",
        "accha" to "achha",
        "abhi" to "abhee",
        "chahiye" to "chaahiye",
    )

    /** Acronyms read letter by letter; matched case-sensitively so ordinary words survive. */
    private val ACRONYM_DICTIONARY = mapOf(
        "AI" to "A I",
        "API" to "A P I",
        "OTP" to "O T P",
        "SMS" to "S M S",
        "URL" to "U R L",
        "USB" to "U S B",
        "GPS" to "G P S",
        "PDF" to "P D F",
    )

    // ------------------------------------------------------------------ language detection

    /**
     * Detects the language of [text] as a whole. Any real Devanagari presence next to Latin
     * text yields [SpeechLanguage.MIXED] (unless Devanagari clearly dominates, e.g. a Hindi
     * sentence quoting "WhatsApp"), because routing must not send Devanagari to an English
     * offline voice.
     */
    fun detectLanguage(text: String): SpeechLanguage {
        var devanagari = 0
        var latin = 0
        for (ch in text) {
            when {
                ch in 'ऀ'..'ॿ' -> devanagari++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }
        if (devanagari == 0 && latin == 0) return SpeechLanguage.ENGLISH
        if (latin == 0) return SpeechLanguage.DEVANAGARI_HINDI
        if (devanagari > 0) {
            val devShare = devanagari.toDouble() / (devanagari + latin)
            return if (devShare >= 0.6) SpeechLanguage.DEVANAGARI_HINDI else SpeechLanguage.MIXED
        }
        val words = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return SpeechLanguage.ENGLISH
        val hits = words.count { it in HINGLISH_WORDS }
        return if (hits >= 2 || (hits >= 1 && hits * 3 >= words.size)) {
            SpeechLanguage.ROMAN_HINGLISH
        } else {
            SpeechLanguage.ENGLISH
        }
    }

    /** Splits [text] into sentences and detects the language of each one. */
    fun detectSentences(text: String): List<SentenceLanguage> =
        splitSentences(text).map { SentenceLanguage(it, detectLanguage(it)) }

    /** Sentence split on `. ! ? ।` and paragraph breaks; terminators stay attached. */
    fun splitSentences(text: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            current.append(ch)
            val isTerminator = ch == '.' || ch == '!' || ch == '?' || ch == '।'
            if (isTerminator) {
                // Ellipsis: consume the run of dots as one terminator.
                while (i + 1 < text.length && text[i + 1] == '.') {
                    i++
                    current.append(text[i])
                }
                val next = text.getOrNull(i + 1)
                if (next == null || next.isWhitespace()) {
                    val sentence = current.toString().trim()
                    if (sentence.isNotEmpty()) result += sentence
                    current.clear()
                }
            } else if (ch == '\n' && text.getOrNull(i + 1) == '\n') {
                val sentence = current.toString().trim()
                if (sentence.isNotEmpty()) result += sentence
                current.clear()
                i++ // consume second newline
            }
            i++
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) result += tail
        return result
    }

    // ------------------------------------------------------------------ main pipeline

    /**
     * Prepares [text] for speech. [userDictionary] maps a written word/phrase to how it
     * should be pronounced; user entries override the built-in dictionary and are matched
     * case-insensitively on word boundaries, longest first.
     */
    fun process(
        text: String,
        userDictionary: Map<String, String> = emptyMap(),
    ): ProcessedSpeech {
        val language = detectLanguage(text)
        val hindiWords = language == SpeechLanguage.DEVANAGARI_HINDI ||
            (language == SpeechLanguage.MIXED && text.any { it in 'ऀ'..'ॿ' })

        var codeBlocks = 0
        var urls = 0
        var s = text.replace("\r\n", "\n").replace('\r', '\n')

        // Code fences (closed or running to the end): never read code aloud.
        s = Regex("```[\\s\\S]*?(?:```|$)").replace(s) {
            codeBlocks++
            "\nCode block.\n"
        }
        // JSON objects with quoted keys: summarise instead of spelling out braces and quotes.
        s = Regex("""\{[^{}]*"[A-Za-z0-9_ ]+"\s*:[^{}]*\}""").replace(s, " structured data ")
        s = Regex("""\[\s*\{[^{}]*"[A-Za-z0-9_ ]+"\s*:[^{}]*\}(?:\s*,\s*\{[^{}]*\})*\s*\]""")
            .replace(s, " structured data ")

        // Markdown images/links keep their visible text only.
        s = Regex("""!\[([^\]]*)\]\([^)]*\)""").replace(s) { it.groupValues[1] }
        s = Regex("""\[([^\]]+)\]\([^)]*\)""").replace(s) { it.groupValues[1] }

        // URLs and emails become their spoken domain ("youtube dot com").
        s = Regex("""https?://[^\s)\]]+""").replace(s) { urls++; spokenDomain(it.value) }
        s = Regex("""\bwww\.[^\s)\]]+""").replace(s) { urls++; spokenDomain(it.value) }
        s = Regex("""[\w.+-]+@[\w-]+(?:\.[\w-]+)+""").replace(s) {
            urls++
            val (name, host) = it.value.split("@", limit = 2)
            "$name at ${spokenDomain(host)}"
        }

        // HTML tags carry no speech.
        s = Regex("<[^>]+>").replace(s, " ")

        s = processLines(s)

        // Inline markdown emphasis / code markers: keep the words, drop the markers.
        s = Regex("""\*\*([^*]+)\*\*""").replace(s) { it.groupValues[1] }
        s = Regex("""__([^_]+)__""").replace(s) { it.groupValues[1] }
        s = Regex("""\*([^*\n]+)\*""").replace(s) { it.groupValues[1] }
        s = Regex("""(?<![\w])_([^_\n]+)_(?![\w])""").replace(s) { it.groupValues[1] }
        s = Regex("""~~([^~]+)~~""").replace(s) { it.groupValues[1] }
        s = Regex("""`([^`\n]+)`""").replace(s) { it.groupValues[1] }

        s = stripEmoji(s)

        // Symbols with a spoken form; the rest are dropped in cleanup.
        s = s.replace("→", ", ").replace("->", ", ").replace("•", ", ")
        s = Regex("""\s&\s""").replace(s, " and ")
        s = Regex("""(\d)\s*\+\s*(\d)""").replace(s) {
            "${it.groupValues[1]} ${if (hindiWords) "जमा" else "plus"} ${it.groupValues[2]}"
        }
        s = Regex("""\s=\s""").replace(s, if (hindiWords) " बराबर " else " equals ")
        s = s.replace('_', ' ')

        // Devanagari digits become Latin digits so the number rules below see them; the
        // words they expand to follow the detected language.
        s = s.map { ch -> if (ch in '०'..'९') '0' + (ch - '०') else ch }.joinToString("")

        s = expandDates(s, hindiWords)
        s = expandTimes(s, hindiWords)
        s = expandCurrencyAndPercent(s, hindiWords)
        s = expandPhoneNumbers(s, hindiWords)
        s = expandUnitsAndAbbreviations(s, hindiWords)
        s = expandNumbers(s, hindiWords)

        // Pronunciation dictionary: user entries win over built-ins. Latin respellings are
        // skipped for Devanagari-dominant text (a Hindi voice reads the original better),
        // but explicit user entries always apply.
        val dictionary = LinkedHashMap<String, String>()
        if (language != SpeechLanguage.DEVANAGARI_HINDI) dictionary.putAll(BUILT_IN_DICTIONARY)
        dictionary.putAll(userDictionary)
        s = applyDictionary(s, dictionary, caseInsensitive = true)
        if (language != SpeechLanguage.DEVANAGARI_HINDI) {
            s = applyDictionary(s, ACRONYM_DICTIONARY, caseInsensitive = false)
        }

        s = cleanup(s)
        val sentences = splitSentences(s)
        return ProcessedSpeech(
            spokenText = s,
            language = language,
            sentences = sentences,
            sentenceLanguages = sentences.map { SentenceLanguage(it, detectLanguage(it)) },
            pauseHints = pauseHints(s),
            codeBlocksSkipped = codeBlocks,
            urlsSimplified = urls,
        )
    }

    /** "https://www.youtube.com/watch?v=x" -> "youtube dot com" */
    private fun spokenDomain(raw: String): String {
        var host = raw.trim().trimEnd('.', ',', ';', ':', '!', '?', ')', ']')
        host = host.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        host = host.substringBefore('/').substringBefore('?').substringBefore('#')
        host = host.substringBefore(':') // port
        if (host.isBlank()) return "link"
        return host.split('.').filter { it.isNotEmpty() }.joinToString(" dot ")
    }

    /**
     * Line-level markdown: headings, blockquotes, bullets, numbered items, table rows and
     * horizontal rules. List items and paragraphs become separate sentences so the voice
     * pauses between them instead of running them together.
     */
    private fun processLines(text: String): String {
        val out = StringBuilder()
        var previousWasBlank = true
        for (rawLine in text.split('\n')) {
            var line = rawLine.trim()
            if (line.isEmpty()) {
                if (!previousWasBlank) out.append("\n\n")
                previousWasBlank = true
                continue
            }
            // Table separator row (|---|---|) carries no speech.
            if (line.matches(Regex("""\|?[\s:|-]+\|?""")) && line.contains('-')) continue
            val isTableRow = line.startsWith("|") && line.endsWith("|") && line.length > 1
            if (isTableRow) {
                line = line.trim('|').split('|').map { it.trim() }
                    .filter { it.isNotEmpty() }.joinToString(", ")
            }
            if (line.matches(Regex("""([-*_])(\s*\1){2,}"""))) continue // horizontal rule
            line = line.replace(Regex("""^#{1,6}\s+"""), "")
            line = line.replace(Regex("""^>\s?"""), "")
            val wasListItem = line.matches(Regex("""^([-*+•]|\d{1,3}[.)])\s+.*"""))
            line = line.replace(Regex("""^[-*+•]\s+"""), "")
            line = line.replace(Regex("""^\d{1,3}[.)]\s+"""), "")
            if (line.isEmpty()) continue

            if (out.isNotEmpty() && !out.endsWith("\n\n")) {
                val lastChar = out.lastOrNull { !it.isWhitespace() }
                val endsSentence = lastChar in listOf('.', '!', '?', '।', ':', ';', ',')
                // Wrapped lines of one sentence (next line continues lowercase) join with a
                // space; a new list item or a fresh capitalised line starts a new sentence.
                val startsNew = wasListItem || isTableRow ||
                    line.firstOrNull()?.let { it.isUpperCase() || it.isDigit() } == true
                when {
                    endsSentence -> out.append(' ')
                    startsNew -> out.append(". ")
                    else -> out.append(' ')
                }
            }
            out.append(line)
            if (wasListItem || isTableRow) {
                val lastChar = out.lastOrNull { !it.isWhitespace() }
                if (lastChar !in listOf('.', '!', '?', '।')) out.append('.')
            }
            previousWasBlank = false
        }
        return out.toString()
    }

    private fun stripEmoji(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val isEmoji = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF ||
                cp in 0xFE00..0xFE0F || cp == 0x200D || cp == 0x20E3 ||
                cp in 0x2190..0x21FF && cp != 0x2192 // keep →, handled as a pause earlier order-safe
            if (!isEmoji) out.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    private fun applyDictionary(
        text: String,
        dictionary: Map<String, String>,
        caseInsensitive: Boolean,
    ): String {
        val entries = dictionary.entries
            .filter { it.key.isNotBlank() }
            .sortedByDescending { it.key.length }
        if (entries.isEmpty()) return text
        val pattern = entries.joinToString("|") { Regex.escape(it.key) }
        val options = if (caseInsensitive) setOf(RegexOption.IGNORE_CASE) else emptySet()
        val lookup = entries.associate {
            (if (caseInsensitive) it.key.lowercase() else it.key) to it.value
        }
        return Regex("""(?<![\w-])($pattern)(?![\w-])""", options).replace(text) { match ->
            val key = if (caseInsensitive) match.value.lowercase() else match.value
            val replacement = lookup[key] ?: match.value
            // Preserve sentence-start capitalisation.
            if (match.value.firstOrNull()?.isUpperCase() == true &&
                replacement.firstOrNull()?.isLowerCase() == true
            ) {
                replacement.replaceFirstChar { it.uppercaseChar() }
            } else {
                replacement
            }
        }
    }

    private fun cleanup(text: String): String {
        var s = text
        s = s.replace(Regex("""[*~#^\\|]"""), " ")
        s = s.replace(Regex("""([!?])[!?]+"""), "$1")
        s = s.replace(Regex("""\.{4,}"""), "...")
        s = s.replace(Regex("""[ \t]+"""), " ")
        s = s.replace(Regex(""" +([.,!?;:।])"""), "$1")
        s = s.replace(Regex("""([.,!?;:।])(?=[^\s\d.])"""), "$1 ")
        s = s.replace(Regex("""\n{3,}"""), "\n\n")
        s = s.replace(Regex(""" *\n\n *"""), "\n\n")
        s = s.replace(Regex("""\.\s+\."""), ".")
        return s.trim()
    }

    private fun pauseHints(text: String): List<PauseHint> {
        val hints = mutableListOf<PauseHint>()
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("\n\n", i) -> {
                    hints += PauseHint(i, PAUSE_PARAGRAPH_MS, "paragraph")
                    i += 2
                    continue
                }
                text.startsWith("...", i) -> {
                    hints += PauseHint(i + 3, PAUSE_ELLIPSIS_MS, "ellipsis")
                    i += 3
                    continue
                }
                else -> when (text[i]) {
                    ',', ';', ':' -> hints += PauseHint(i + 1, PAUSE_COMMA_MS, "comma")
                    '.', '।' -> hints += PauseHint(i + 1, PAUSE_SENTENCE_MS, "sentence")
                    '?', '!' -> hints += PauseHint(i + 1, PAUSE_QUESTION_MS, "question")
                    '…' -> hints += PauseHint(i + 1, PAUSE_ELLIPSIS_MS, "ellipsis")
                }
            }
            i++
        }
        return hints
    }

    // ------------------------------------------------- dates, times, money, phones

    private val MONTHS_EN = listOf(
        "January", "February", "March", "April", "May", "June", "July", "August",
        "September", "October", "November", "December",
    )
    private val MONTHS_HI = listOf(
        "जनवरी", "फ़रवरी", "मार्च", "अप्रैल", "मई", "जून", "जुलाई", "अगस्त",
        "सितंबर", "अक्टूबर", "नवंबर", "दिसंबर",
    )

    private fun spokenDate(day: Int, month: Int, year: Int, hindi: Boolean): String =
        if (hindi) {
            "${hindiOrdinal(day)} ${MONTHS_HI[month - 1]} ${hindiNumber(year.toLong())}"
        } else {
            "${englishOrdinal(day)} ${MONTHS_EN[month - 1]} ${englishYear(year)}"
        }

    /** DD/MM/YYYY, DD-MM-YYYY (Indian order) and ISO YYYY-MM-DD. Invalid dates are left alone. */
    private fun expandDates(text: String, hindi: Boolean): String {
        var s = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""").replace(text) { m ->
            val (y, mo, d) = m.groupValues.drop(1).map { it.toInt() }
            if (mo in 1..12 && d in 1..31) spokenDate(d, mo, y, hindi) else m.value
        }
        s = Regex("""\b(\d{1,2})[/-](\d{1,2})[/-](\d{4})\b""").replace(s) { m ->
            val (d, mo, y) = m.groupValues.drop(1).map { it.toInt() }
            if (mo in 1..12 && d in 1..31) spokenDate(d, mo, y, hindi) else m.value
        }
        // "14 December 2026" / "14 Dec 2026": ordinalise the day, expand the year.
        val monthPattern = MONTHS_EN.joinToString("|") { "$it|${it.take(3)}" }
        s = Regex("""\b(\d{1,2})\s+($monthPattern)\s+(\d{4})\b""", RegexOption.IGNORE_CASE)
            .replace(s) { m ->
                val day = m.groupValues[1].toInt()
                val month = MONTHS_EN.indexOfFirst {
                    it.equals(m.groupValues[2], true) || it.take(3).equals(m.groupValues[2], true)
                } + 1
                val year = m.groupValues[3].toInt()
                if (day in 1..31 && month in 1..12) spokenDate(day, month, year, hindi) else m.value
            }
        return s
    }

    private fun expandTimes(text: String, hindi: Boolean): String {
        var s = Regex("""\b(\d{1,2}):(\d{2})(?::(\d{2}))?\s*([AaPp][Mm])?\b""").replace(text) { m ->
            val hour = m.groupValues[1].toInt()
            val minute = m.groupValues[2].toInt()
            val meridiem = m.groupValues[4].uppercase().ifEmpty { null }
            if (hour > 23 || minute > 59) {
                m.value
            } else {
                spokenTime(hour, minute, meridiem, hindi)
            }
        }
        // "9 AM" / "9 pm" without minutes.
        s = Regex("""\b(\d{1,2})\s*([AaPp][Mm])\b""").replace(s) { m ->
            val hour = m.groupValues[1].toInt()
            if (hour in 1..12) spokenTime(hour, 0, m.groupValues[2].uppercase(), hindi) else m.value
        }
        return s
    }

    private fun spokenTime(hour24: Int, minute: Int, meridiem: String?, hindi: Boolean): String {
        val hour12 = when {
            meridiem != null -> if (hour24 == 0) 12 else hour24
            hour24 > 12 -> hour24 - 12
            hour24 == 0 -> 12
            else -> hour24
        }
        if (hindi) {
            val prefix = when {
                meridiem == "AM" -> "सुबह "
                meridiem == "PM" && hour12 == 12 -> "दोपहर "
                meridiem == "PM" -> "शाम "
                else -> ""
            }
            val base = if (minute == 0) {
                "${hindiNumber(hour12.toLong())} बजे"
            } else {
                "${hindiNumber(hour12.toLong())} बजकर ${hindiNumber(minute.toLong())} मिनट"
            }
            return prefix + base
        }
        val hourWord = englishNumber(hour12.toLong())
        val minutePart = when {
            minute == 0 -> if (meridiem == null) " o'clock" else ""
            minute < 10 -> " oh ${englishNumber(minute.toLong())}"
            else -> " ${englishNumber(minute.toLong())}"
        }
        val meridiemPart = when (meridiem) {
            "AM" -> " A M"
            "PM" -> " P M"
            else -> ""
        }
        return hourWord + minutePart + meridiemPart
    }

    private fun expandCurrencyAndPercent(text: String, hindi: Boolean): String {
        var s = text
        // ₹1,500 / ₹99.50 / $20 / €20
        s = Regex("""([₹$€])\s*([\d,]+)(?:\.(\d{1,2}))?""").replace(s) { m ->
            spokenMoney(
                symbol = m.groupValues[1],
                amount = m.groupValues[2].replace(",", "").toLongOrNull() ?: 0L,
                minor = m.groupValues[3].padEnd(2, '0').toIntOrNull() ?: 0,
                hindi = hindi,
            )
        }
        // Rs 1500 / Rs. 1500
        s = Regex("""\bRs\.?\s*([\d,]+)(?:\.(\d{1,2}))?\b""").replace(s) { m ->
            spokenMoney(
                symbol = "₹",
                amount = m.groupValues[1].replace(",", "").toLongOrNull() ?: 0L,
                minor = m.groupValues[2].padEnd(2, '0').toIntOrNull() ?: 0,
                hindi = hindi,
            )
        }
        // 50% / 12.5%
        s = Regex("""([\d,]+(?:\.\d+)?)\s*%""").replace(s) { m ->
            val number = spokenDecimalOrInteger(m.groupValues[1], hindi)
            if (hindi) "$number प्रतिशत" else "$number percent"
        }
        return s
    }

    private fun spokenMoney(symbol: String, amount: Long, minor: Int, hindi: Boolean): String {
        val (majorOne, majorMany, minorName) = when (symbol) {
            "₹" -> if (hindi) Triple("रुपया", "रुपये", "पैसे") else Triple("rupee", "rupees", "paise")
            "$" -> if (hindi) Triple("डॉलर", "डॉलर", "सेंट") else Triple("dollar", "dollars", "cents")
            else -> if (hindi) Triple("यूरो", "यूरो", "सेंट") else Triple("euro", "euros", "cents")
        }
        val number = { n: Long -> if (hindi) hindiNumber(n) else englishNumber(n) }
        val majorPart = when {
            amount == 0L && minor > 0 -> ""
            amount == 1L -> "${number(1)} $majorOne"
            else -> "${number(amount)} $majorMany"
        }
        val minorPart = if (minor > 0) "${number(minor.toLong())} $minorName" else ""
        return listOf(majorPart, minorPart).filter { it.isNotEmpty() }.joinToString(" ")
            .ifEmpty { "${number(0)} $majorMany" }
    }

    /**
     * Phone-like digit runs (10+ digits, optionally +91 and grouped with spaces/dashes) are
     * read digit by digit, the way people actually say phone numbers.
     */
    private fun expandPhoneNumbers(text: String, hindi: Boolean): String {
        return Regex("""\+?\d[\d\s-]{8,}\d""").replace(text) { m ->
            val digits = m.value.filter { it.isDigit() }
            val hasPlus = m.value.trimStart().startsWith("+")
            if (digits.length >= 10 && digits.length <= 15) {
                val spoken = digits.map { digitWord(it - '0', hindi) }.joinToString(" ")
                if (hasPlus) "${if (hindi) "प्लस" else "plus"} $spoken" else spoken
            } else {
                m.value
            }
        }
    }

    private fun digitWord(digit: Int, hindi: Boolean): String =
        if (hindi) hindiNumber(digit.toLong()) else englishNumber(digit.toLong())

    // ------------------------------------------------- units & abbreviations

    private fun expandUnitsAndAbbreviations(text: String, hindi: Boolean): String {
        var s = text
        // Units only expand right after a number ("5 km"), so a bare "km" in prose is left
        // for the voice to read as letters. The number itself expands in the next step.
        val units = if (hindi) {
            mapOf(
                "km/h" to "किलोमीटर प्रति घंटा", "km" to "किलोमीटर", "kg" to "किलोग्राम",
                "cm" to "सेंटीमीटर", "mm" to "मिलीमीटर", "ml" to "मिलीलीटर",
                "gm" to "ग्राम", "g" to "ग्राम",
            )
        } else {
            mapOf(
                "km/h" to "kilometres per hour", "km" to "kilometres", "kg" to "kilograms",
                "cm" to "centimetres", "mm" to "millimetres", "ml" to "millilitres",
                "gm" to "grams", "g" to "grams",
            )
        }
        val unitPattern = units.keys.sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        s = Regex("""(\d[\d,]*)\s*($unitPattern)\b""").replace(s) { m ->
            "${m.groupValues[1]} ${units[m.groupValues[2]]}"
        }

        if (!hindi) {
            // Titles and common abbreviations; the dot is optional in most writing styles.
            val abbreviations = linkedMapOf(
                "Mrs" to "Misses", "Mr" to "Mister", "Ms" to "Miz", "Dr" to "Doctor",
                "Prof" to "Professor", "Sr" to "Senior", "Jr" to "Junior",
                "approx" to "approximately", "etc" to "and so on", "vs" to "versus",
            )
            for ((abbr, spoken) in abbreviations) {
                s = Regex("""\b$abbr\.?(?=\s|$)""").replace(s, spoken)
            }
            s = Regex("""\be\.g\.""", RegexOption.IGNORE_CASE).replace(s, "for example")
            s = Regex("""\bi\.e\.""", RegexOption.IGNORE_CASE).replace(s, "that is")
            s = Regex("""\bNo\.\s*(?=\d)""").replace(s, "number ")
        }
        return s
    }

    // ------------------------------------------------- plain numbers

    private fun expandNumbers(text: String, hindi: Boolean): String {
        var s = text
        // Common fractions before the range/plain rules see the slash.
        val fractions = if (hindi) {
            mapOf("1/2" to "आधा", "1/4" to "एक चौथाई", "3/4" to "तीन चौथाई")
        } else {
            mapOf("1/2" to "one half", "1/4" to "one quarter", "3/4" to "three quarters")
        }
        for ((written, spoken) in fractions) {
            s = Regex("""(?<![\d/])${Regex.escape(written)}(?![\d/])""").replace(s, spoken)
        }
        // Ordinals: 1st, 2nd, 3rd, 21st...
        s = Regex("""\b(\d{1,6})(st|nd|rd|th)\b""", RegexOption.IGNORE_CASE).replace(s) { m ->
            val n = m.groupValues[1].toInt()
            if (hindi) hindiOrdinal(n) else englishOrdinal(n)
        }
        // Ranges: 5-10, 5–10 (dates/times/phones are already expanded by now).
        s = Regex("""\b(\d[\d,]*)\s*[-–]\s*(\d[\d,]*)\b""").replace(s) { m ->
            val from = spokenInteger(m.groupValues[1], hindi)
            val to = spokenInteger(m.groupValues[2], hindi)
            if (hindi) "$from से $to" else "$from to $to"
        }
        // Negative numbers.
        s = Regex("""(?<![\d\w])-(\d[\d,]*(?:\.\d+)?)""").replace(s) { m ->
            val number = spokenDecimalOrInteger(m.groupValues[1], hindi)
            if (hindi) "माइनस $number" else "minus $number"
        }
        // Dotted sequences (versions, IP addresses): 2.1.0 -> "two point one point zero".
        s = Regex("""\b\d+(?:\.\d+){2,}\b""").replace(s) { m ->
            val pointWord = if (hindi) "दशमलव" else "point"
            m.value.split('.').joinToString(" $pointWord ") { part ->
                spokenInteger(part, hindi)
            }
        }
        // Decimals and integers (Indian comma grouping included: 1,50,000).
        s = Regex("""\d[\d,]*(?:\.\d+)?""").replace(s) { m ->
            spokenDecimalOrInteger(m.value, hindi)
        }
        return s
    }

    private fun spokenDecimalOrInteger(raw: String, hindi: Boolean): String {
        val cleaned = raw.replace(",", "")
        val dot = cleaned.indexOf('.')
        if (dot < 0) return spokenInteger(cleaned, hindi)
        val whole = cleaned.substring(0, dot).toLongOrNull() ?: return raw
        val fractionDigits = cleaned.substring(dot + 1)
        val wholeWord = if (hindi) hindiNumber(whole) else englishNumber(whole)
        val pointWord = if (hindi) "दशमलव" else "point"
        val fractionWords = fractionDigits.map { digitWord(it - '0', hindi) }.joinToString(" ")
        return "$wholeWord $pointWord $fractionWords"
    }

    private fun spokenInteger(raw: String, hindi: Boolean): String {
        val digits = raw.replace(",", "")
        val value = digits.toLongOrNull() ?: return raw
        // Very long numbers (ids, account numbers) are read digit by digit.
        if (digits.length > 9) {
            return digits.map { digitWord(it - '0', hindi) }.joinToString(" ")
        }
        return if (hindi) hindiNumber(value) else englishNumber(value)
    }

    // ------------------------------------------------- number words
    // Indian numbering system (thousand / lakh / crore) for both languages: that is how
    // amounts are actually spoken in Indian English and Hindi.

    private val EN_ONES = listOf(
        "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine",
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
        "seventeen", "eighteen", "nineteen",
    )
    private val EN_TENS = listOf(
        "", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety",
    )

    internal fun englishNumber(n: Long): String {
        if (n < 0) return "minus ${englishNumber(-n)}"
        if (n < 20) return EN_ONES[n.toInt()]
        if (n < 100) {
            val rest = n % 10
            return EN_TENS[(n / 10).toInt()] + if (rest > 0) "-${EN_ONES[rest.toInt()]}" else ""
        }
        if (n < 1_000) return scaleWords(n, 100, "hundred") { englishNumber(it) }
        if (n < 100_000) return scaleWords(n, 1_000, "thousand") { englishNumber(it) }
        if (n < 10_000_000) return scaleWords(n, 100_000, "lakh") { englishNumber(it) }
        return scaleWords(n, 10_000_000, "crore") { englishNumber(it) }
    }

    internal fun englishOrdinal(n: Int): String {
        if (n <= 0) return englishNumber(n.toLong())
        val irregular = mapOf(
            1 to "first", 2 to "second", 3 to "third", 5 to "fifth", 8 to "eighth",
            9 to "ninth", 12 to "twelfth",
        )
        irregular[n]?.let { return it }
        if (n < 20) return EN_ONES[n] + "th"
        if (n < 100) {
            val rest = n % 10
            return if (rest == 0) {
                EN_TENS[n / 10].removeSuffix("y") + "ieth"
            } else {
                "${EN_TENS[n / 10]}-${englishOrdinal(rest)}"
            }
        }
        // 100th, 101st, 1000th: ordinalise only the last spoken word.
        val words = englishNumber(n.toLong())
        val lastSpace = words.lastIndexOf(' ')
        val lastHyphen = words.lastIndexOf('-')
        val splitAt = maxOf(lastSpace, lastHyphen)
        if (splitAt < 0) return words + "th"
        val head = words.substring(0, splitAt + 1)
        val tail = words.substring(splitAt + 1)
        val tailOrdinal = EN_ONES.indexOf(tail).takeIf { it > 0 }?.let { englishOrdinal(it) }
            ?: (tail.removeSuffix("y") + if (tail.endsWith("y")) "ieth" else "th")
        return head + tailOrdinal
    }

    /** 2026 -> "twenty twenty-six", 2005 -> "two thousand five", 1999 -> "nineteen ninety-nine". */
    internal fun englishYear(year: Int): String = when {
        year in 2000..2009 -> "two thousand" +
            if (year > 2000) " ${englishNumber((year - 2000).toLong())}" else ""
        year in 1000..2099 -> {
            val century = year / 100
            val rest = year % 100
            englishNumber(century.toLong()) + when {
                rest == 0 -> " hundred"
                rest < 10 -> " oh ${englishNumber(rest.toLong())}"
                else -> " ${englishNumber(rest.toLong())}"
            }
        }
        else -> englishNumber(year.toLong())
    }

    private val HI_ONES = listOf(
        "शून्य", "एक", "दो", "तीन", "चार", "पाँच", "छह", "सात", "आठ", "नौ",
        "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस",
        "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस",
        "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस",
        "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चौवालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास",
        "पचास", "इक्यावन", "बावन", "तिरपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ",
        "साठ", "इकसठ", "बासठ", "तिरसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर",
        "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उनासी",
        "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी",
        "नब्बे", "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे",
    )

    internal fun hindiNumber(n: Long): String {
        if (n < 0) return "माइनस ${hindiNumber(-n)}"
        if (n < 100) return HI_ONES[n.toInt()]
        if (n < 1_000) return scaleWords(n, 100, "सौ") { hindiNumber(it) }
        if (n < 100_000) return scaleWords(n, 1_000, "हज़ार") { hindiNumber(it) }
        if (n < 10_000_000) return scaleWords(n, 100_000, "लाख") { hindiNumber(it) }
        return scaleWords(n, 10_000_000, "करोड़") { hindiNumber(it) }
    }

    internal fun hindiOrdinal(n: Int): String = when (n) {
        1 -> "पहला"
        2 -> "दूसरा"
        3 -> "तीसरा"
        4 -> "चौथा"
        6 -> "छठा"
        else -> hindiNumber(n.toLong()) + "वाँ"
    }

    private inline fun scaleWords(
        n: Long,
        scale: Long,
        scaleName: String,
        words: (Long) -> String,
    ): String {
        val head = words(n / scale)
        val rest = n % scale
        return if (rest == 0L) "$head $scaleName" else "$head $scaleName ${words(rest)}"
    }
}
