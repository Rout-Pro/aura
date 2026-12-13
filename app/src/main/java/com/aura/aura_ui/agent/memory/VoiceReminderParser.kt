package com.aura.aura_ui.agent.memory

/**
 * Deterministic fast-path for the most common reminder shape:
 * "10 minute baad mujhe paani peene ka yaad dilana", "2 ghante baad reminder
 * lagao, call karna hai", "remind me in 20 minutes to take medicine".
 *
 * Why this exists when the agent already has a `set_reminder` tool: a reminder
 * is the one command where "the model probably called the tool" is not good
 * enough — if the model answers conversationally instead, nothing ever rings
 * and the user only finds out when it is too late. This parser handles the
 * clear relative-time shapes locally (no network, no model) and writes into
 * the SAME store the tool uses ([EncryptedMemoryService.remind] →
 * [ReminderScheduler]), so there is exactly one reminder system.
 *
 * The rule is deliberately narrow, same philosophy as VoiceControl: BOTH an
 * explicit reminder trigger AND an explicit relative duration must be present,
 * or it returns null and the utterance goes to the agent as before (which can
 * still set absolute-time reminders like "kal subah 7 baje yaad dilana" via
 * the tool). A missed fast-path costs an LLM round trip; a false positive
 * would swallow a real task and ring about it later.
 */
object VoiceReminderParser {

    /** [delayMs] from now; [text] what to ring about; [hindi] reply language. */
    data class Parsed(val delayMs: Long, val text: String, val hindi: Boolean)

    private val MARK_TYPES = setOf(
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt(),
    )

    /** Trigger phrases, longest first so removal leaves no fragments behind. */
    private val TRIGGERS_HINDI = listOf(
        "yaad dila dena", "yaad dila do", "yaad dilana", "yaad dila",
        "yaad kara dena", "yaad kara do", "yaad karana",
        "reminder laga do", "reminder lagao", "reminder laga dena",
        "reminder set kar do", "reminder set karo",
        "याद दिला देना", "याद दिला दो", "याद दिलाना",
        "रिमाइंडर लगा दो", "रिमाइंडर लगाओ",
    )
    private val TRIGGERS_ENGLISH = listOf(
        "set a reminder", "set reminder", "remind me", "reminder",
    )

    /** Spoken numbers people actually use for durations. */
    private val NUMBER_WORDS = mapOf(
        "ek" to 1, "do" to 2, "teen" to 3, "tin" to 3, "chaar" to 4, "char" to 4,
        "paanch" to 5, "panch" to 5, "chhe" to 6, "chhah" to 6, "saat" to 7,
        "aath" to 8, "nau" to 9, "das" to 10, "gyarah" to 11, "barah" to 12,
        "pandrah" to 15, "bees" to 20, "pachchees" to 25, "pachis" to 25,
        "tees" to 30, "chaalis" to 40, "chalis" to 40, "pachaas" to 50,
        "pachas" to 50, "saath" to 60,
        "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पाँच" to 5, "पांच" to 5,
        "छह" to 6, "सात" to 7, "आठ" to 8, "नौ" to 9, "दस" to 10,
        "पंद्रह" to 15, "बीस" to 20, "तीस" to 30, "चालीस" to 40,
        "पचास" to 50, "साठ" to 60,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5,
        "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10,
        "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40,
        "fifty" to 50, "sixty" to 60,
    )

    /** Unit word → milliseconds. */
    private val UNITS = mapOf(
        "second" to 1_000L, "seconds" to 1_000L, "sec" to 1_000L, "सेकंड" to 1_000L,
        "minute" to 60_000L, "minutes" to 60_000L, "min" to 60_000L, "मिनट" to 60_000L,
        "ghanta" to 3_600_000L, "ghante" to 3_600_000L, "ghanton" to 3_600_000L,
        "hour" to 3_600_000L, "hours" to 3_600_000L, "घंटा" to 3_600_000L,
        "घंटे" to 3_600_000L,
    )

    /** "aadha ghanta" / "dedh ghanta" / "dhai ghante" — no plain number word. */
    private val FRACTION_PHRASES = listOf(
        "aadha ghanta" to 30 * 60_000L,
        "aadhe ghante" to 30 * 60_000L,
        "आधा घंटा" to 30 * 60_000L,
        "dedh ghanta" to 90 * 60_000L,
        "dedh ghante" to 90 * 60_000L,
        "डेढ़ घंटा" to 90 * 60_000L,
        "dhai ghante" to 150 * 60_000L,
        "ढाई घंटे" to 150 * 60_000L,
        "half an hour" to 30 * 60_000L,
        "half hour" to 30 * 60_000L,
    )

    /** Words that frame the request, never part of what to remember. */
    private val FILLER = setOf(
        "mujhe", "mujhko", "please", "zara", "na", "to", "bhai", "aura", "iris", "hey",
        "ok", "okay", "baad", "mein", "in", "after", "ke", "ka", "ki",
        "मुझे", "बाद", "में", "के", "का", "की",
    )

    private const val MIN_DELAY_MS = 5_000L
    private const val MAX_DELAY_MS = 7L * 24 * 60 * 60_000L

    fun parse(transcript: String): Parsed? {
        // Same cleaning as VoiceControl: lowercase, punctuation out,
        // Devanagari combining marks kept or "याद" stops matching.
        var text = transcript
            .lowercase()
            .filter { it.isLetterOrDigit() || it.isWhitespace() || Character.getType(it) in MARK_TYPES }
            .replace(Regex("\\s+"), " ")
            .trim()
        if (text.isBlank()) return null
        // Past reference, not a future reminder: "remind me what happened
        // 10 minutes ago" must reach the agent, not ring in 10 minutes.
        if (containsPhrase(text, "ago") || containsPhrase(text, "pehle") ||
            containsPhrase(text, "पहले")
        ) {
            return null
        }

        val hindiTrigger = TRIGGERS_HINDI.firstOrNull { containsPhrase(text, it) }
        val englishTrigger = if (hindiTrigger == null) {
            TRIGGERS_ENGLISH.firstOrNull { containsPhrase(text, it) }
        } else {
            null
        }
        val trigger = hindiTrigger ?: englishTrigger ?: return null
        text = removePhrase(text, trigger)

        // Duration: a fraction phrase, or "<number> <unit>".
        var delayMs: Long? = null
        val fraction = FRACTION_PHRASES.firstOrNull { containsPhrase(text, it.first) }
        if (fraction != null) {
            delayMs = fraction.second
            text = removePhrase(text, fraction.first)
        } else {
            val tokens = text.split(' ').filter { it.isNotBlank() }
            for (i in 0 until tokens.size - 1) {
                val unitMs = UNITS[tokens[i + 1]] ?: continue
                val amount = tokens[i].toLongOrNull() ?: NUMBER_WORDS[tokens[i]]?.toLong() ?: continue
                if (amount <= 0) continue
                delayMs = amount * unitMs
                text = tokens.filterIndexed { index, _ -> index != i && index != i + 1 }
                    .joinToString(" ")
                break
            }
        }
        val delay = delayMs ?: return null
        if (delay !in MIN_DELAY_MS..MAX_DELAY_MS) return null

        // What remains is the thing to remember, minus framing words.
        val body = text.split(' ')
            .filter { it.isNotBlank() && it !in FILLER }
            .joinToString(" ")
            .trim()
        val reminderText = if (body.isNotEmpty()) {
            body.replaceFirstChar { it.uppercase() }
        } else {
            "Reminder"
        }
        return Parsed(delayMs = delay, text = reminderText, hindi = hindiTrigger != null)
    }

    /** Human duration for the spoken confirmation: "10 minute", "2 ghante", "1 ghanta 30 minute". */
    fun spokenDelay(delayMs: Long, hindi: Boolean): String {
        val totalMinutes = (delayMs / 60_000L).coerceAtLeast(1)
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return when {
            hours == 0L -> if (hindi) "$minutes minute" else "$minutes minutes"
            minutes == 0L -> when {
                hindi && hours == 1L -> "1 ghanta"
                hindi -> "$hours ghante"
                hours == 1L -> "1 hour"
                else -> "$hours hours"
            }
            hindi -> "$hours ghanta $minutes minute"
            else -> "$hours h $minutes min"
        }
    }

    /** Whole-phrase match on word boundaries (so "reminder" ≠ "reminders" in a task). */
    private fun containsPhrase(text: String, phrase: String): Boolean =
        " $text ".contains(" $phrase ")

    private fun removePhrase(text: String, phrase: String): String =
        " $text ".replace(" $phrase ", " ").replace(Regex("\\s+"), " ").trim()
}
