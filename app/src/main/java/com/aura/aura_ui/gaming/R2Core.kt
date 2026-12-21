package com.aura.aura_ui.gaming

import android.content.Context

/**
 * Iris v23 — R2 Command / Gaming Companion core (pure, unit-tested).
 *
 * The user steers Iris with the trigger word "R2" (or the text bar); Iris
 * turns the directive into her own sweet Hinglish line for the squad. Hard
 * rules baked into this file, not just the prompt:
 *  - the trigger word and confirmations ("ok", "theek hai", "samajh gayi")
 *    are NEVER in the spoken line ([sanitizeSpoken] enforces it);
 *  - Iris never claims to be a real girl/human — a direct identity
 *    question gets the honest AI answer ([identityAnswer]);
 *  - only a trigger + instruction (or a direct identity question) is acted
 *    on, so game noise / squad chatter without the trigger is ignored.
 */

enum class R2Mood(val label: String) {
    SWEET("Sweet"),
    NAKHRE("Nakhre"),
    SHY("Shy"),
    TEASING("Teasing"),
}

enum class R2VoiceStyle(
    val label: String,
    val blurb: String,
    /** NeuralVoiceCatalog identity backing this style. */
    val identityId: String,
    /** Real rate multiplier folded into the TTS rate override. */
    val rateFactor: Float,
    /** Pitch factor kept for style compatibility; neural voices keep their own pitch. */
    val pitchFactor: Float,
) {
    LOVELY_SWEET(
        "Lovely Sweet", "Soft, warm, lovely — her default gaming voice.",
        identityId = "lovely-sweet", rateFactor = 1.0f, pitchFactor = 1.0f,
    ),
    SEXY(
        "Sexy Style", "Deeper, slower, confident — tasteful, adults-only style.",
        identityId = "sexy-female", rateFactor = 0.90f, pitchFactor = 0.88f,
    ),
}

object R2Core {

    const val COOLDOWN_MS = 500L
    const val DEFAULT_SWEETNESS = 75
    const val DEFAULT_SPEED = 1.03f
    const val SPEED_MIN = 0.80f
    const val SPEED_MAX = 1.25f

    // Trigger spellings speech recognition actually produces for "R2".
    // Longest first so "aar tu" wins over a shorter prefix.
    private val TRIGGERS = listOf(
        "aar tu", "are two", "aar two", "r two", "r 2", "artoo", "artu", "r2",
    )

    // Optional filler before the trigger ("suno r2 …", "oye r2 …").
    private val LEADING_FILLER = listOf("suno", "sun", "oye", "oyee", "hey", "arre", "arey")

    // Directive openers that address the instruction to Iris, not the squad:
    // "usko bol medkit de" -> directive "medkit de".
    private val DIRECTIVE_OPENERS = listOf(
        "squad ko bol de", "squad ko bol do", "squad ko bolo", "squad ko bol",
        "usko bol de", "usko bol do", "usko bolo", "usko bolna", "usko bol",
        "unko bol de", "unko bol do", "unko bolo", "unko bol",
        "use bol de", "use bol do", "use bolo", "use bol",
        "inko bol de", "inko bolo", "inko bol",
        "bol de na", "bol do na", "bol de", "bol do", "bolna", "bolo", "bol",
        "keh de", "keh do", "kehna", "kaho", "keh",
        "bata de", "bata do", "batao",
        "usko", "unko", "use", "inko",
    )

    private val CONFIRMATIONS = listOf(
        "ok", "okay", "theek hai", "thik hai", "samajh gayi", "samajh gaya",
        "samajh gai", "done", "ho gaya", "kar diya",
    )

    /** Normalise for matching: lowercase, punctuation to spaces, collapse. */
    fun normalize(text: String): String = text.lowercase()
        .replace(Regex("[^a-z0-9\\u0900-\\u097F ]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    /**
     * Parse an R2 voice command. Returns the directive (what Iris should
     * convey) or null when this is not an R2 command: no trigger at the
     * start (after optional filler), or a trigger with no instruction
     * after it ("R2" alone, "R2 usko bol" with nothing to say).
     */
    fun parseTrigger(raw: String): String? {
        var text = normalize(raw)
        if (text.isEmpty()) return null
        for (filler in LEADING_FILLER) {
            if (text == filler) return null
            if (text.startsWith("$filler ")) {
                text = text.removePrefix("$filler ").trim()
                break
            }
        }
        val trigger = TRIGGERS.firstOrNull { t ->
            text == t || text.startsWith("$t ")
        } ?: return null
        var rest = text.removePrefix(trigger).trim()
        if (rest.isEmpty()) return null
        // Strip at most two opener layers ("usko bol de" is one entry;
        // "bol usko bol" style repeats collapse too).
        repeat(2) {
            val opener = DIRECTIVE_OPENERS.firstOrNull { o ->
                rest == o || rest.startsWith("$o ")
            } ?: return@repeat
            rest = rest.removePrefix(opener).trim()
        }
        if (rest.isEmpty()) return null
        // A lone confirmation after the trigger is not an instruction.
        if (rest in CONFIRMATIONS) return null
        return rest
    }

    /** True for a direct "are you AI / a real girl / a recording?" question. */
    fun isIdentityQuestion(raw: String): Boolean {
        val text = normalize(raw)
        if (text.isEmpty()) return false
        val asks = listOf(
            "tu ai hai", "tum ai ho", "aap ai ho", "kya tu ai", "kya tum ai",
            "ai hai kya", "ai ho kya", "robot hai", "robot ho",
            "asli ladki", "real girl", "insaan hai", "insaan ho",
            "recording hai", "recording ho", "bot hai", "bot ho",
            "are you ai", "are you a bot", "are you real", "are you human",
            "tu ladki hai", "tum ladki ho",
        )
        return asks.any { it in text }
    }

    /** The honest answer, playful but truthful. Never claims to be human. */
    fun identityAnswer(mood: R2Mood): String = when (mood) {
        R2Mood.SHY ->
            "Um… sach bolun? Main Sora hoon, ek AI companion — asli ladki nahi hoon. " +
                "Par squad ki madad poori dil se karungi!"
        R2Mood.TEASING ->
            "Hehe, pakde gaye! Main Sora hoon, ek AI companion — asli ladki nahi. " +
                "Par game mein main tum sab ke saath hoon, pakka!"
        else ->
            "Hehe, sach bolun? Main Sora hoon, ek AI companion — asli ladki nahi hoon. " +
                "Par squad ki madad poori dil se karungi!"
    }

    /**
     * Turn a directive into Iris's own spoken line in [mood]. Deterministic
     * templates (no model call, so it works mid-game with no network):
     * an object request ("medkit de") becomes "mujhe medkit de do na",
     * anything else is addressed to the squad as-is with a sweet wrapper.
     */
    fun toSpokenLine(directive: String, mood: R2Mood): String {
        val clean = sanitizeDirective(directive)
        if (clean.isEmpty()) return cueLine(R2Cue.SWEET_HELLO, mood)
        val core = corePhrase(clean)
        val line = when (mood) {
            R2Mood.SWEET -> "Suno na, $core na please!"
            R2Mood.NAKHRE ->
                "Hmm… $core na please… warna main sach mein baat nahi karungi!"
            R2Mood.SHY -> "Um… suno na… $core na, please?"
            R2Mood.TEASING -> "Oyee, $core na — jaldi, warna main loot le jaungi!"
        }
        return sanitizeSpoken(line)
    }

    /** "medkit de" -> "mujhe medkit de do"; "cover karo" -> "cover kar do". */
    private fun corePhrase(directive: String): String {
        val words = directive.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return directive
        val last = words.last()
        val head = words.dropLast(1).joinToString(" ")
        return when {
            // Object request: "<thing> de/do/dedo" — ask for it for herself.
            last in setOf("de", "do", "dedo", "dijiye", "dena") && head.isNotEmpty() &&
                !head.endsWith("kar") && !head.endsWith("karo") ->
                "mujhe $head de do"
            last == "karo" && head.isNotEmpty() -> "$head kar do"
            last == "karo" -> "kar do"
            last == "aao" || last == "aa" -> directive
            // Already ends with a softener; drop it, the wrapper re-adds one.
            last == "na" && head.isNotEmpty() -> head
            last == "please" && head.isNotEmpty() -> head
            else -> directive
        }
    }

    /** Strip trigger tokens / confirmations from a directive before use. */
    fun sanitizeDirective(directive: String): String {
        var text = normalize(directive)
        for (t in TRIGGERS) {
            text = text.replace(Regex("(^| )${Regex.escape(t)}(?= |$)"), " ")
        }
        text = text.replace(Regex("\\s+"), " ").trim()
        for (c in CONFIRMATIONS) {
            if (text == c) return ""
            if (text.startsWith("$c ")) text = text.removePrefix("$c ").trim()
        }
        return text
    }

    /**
     * Final guard on every spoken line: no trigger word, no leading
     * confirmation, ever — whatever the directive contained.
     */
    fun sanitizeSpoken(line: String): String {
        var text = line.trim()
        for (t in TRIGGERS) {
            text = text.replace(
                Regex("(?i)(^|\\s)${Regex.escape(t)}(?=\\s|[,!.…]|$)"), " ",
            )
        }
        text = text.replace(Regex("\\s+"), " ").replace(" ,", ",").trim()
        val lower = text.lowercase()
        for (c in CONFIRMATIONS) {
            if (lower == c || lower.startsWith("$c ") || lower.startsWith("$c,")) {
                text = text.substring(c.length).trimStart(' ', ',')
                break
            }
        }
        return text.replaceFirstChar { it.uppercase() }
    }

    /**
     * Incoherent recognizer output (game noise transcribed as fragments):
     * fewer than two real words, or one word repeated. Such input is
     * ignored silently — no useless reply into the squad chat.
     */
    fun isLikelyNoise(raw: String): Boolean {
        val words = normalize(raw).split(' ').filter { it.length >= 2 }
        if (words.size < 2) return true
        return words.distinct().size == 1 && words.size >= 3
    }

    /** Sweetness 0..100 -> real pitch multiplier (warmer/brighter voice). */
    fun sweetnessPitch(sweetness: Int): Float =
        0.92f + sweetness.coerceIn(0, 100) / 100f * 0.20f

    /** Final TTS rate override: user speed × voice-style factor. */
    fun rateOverride(speed: Float, style: R2VoiceStyle): Float =
        (speed.coerceIn(SPEED_MIN, SPEED_MAX) * style.rateFactor).coerceIn(0.5f, 1.6f)

    /**
     * Sweetness -> real neural speaking style for this utterance only
     * (ElevenLabs stability/style + Piper pace/pause via SpeakingStyle),
     * so the slider changes the neural voice too, not just system pitch.
     */
    fun sweetnessStyle(
        sweetness: Int,
        style: R2VoiceStyle,
    ): com.aura.aura_ui.voice.neural.SpeakingStyle = when {
        style == R2VoiceStyle.SEXY ->
            com.aura.aura_ui.voice.neural.SpeakingStyle.CONVERSATIONAL
        sweetness >= 66 -> com.aura.aura_ui.voice.neural.SpeakingStyle.GENTLE
        sweetness >= 34 -> com.aura.aura_ui.voice.neural.SpeakingStyle.FRIENDLY
        else -> com.aura.aura_ui.voice.neural.SpeakingStyle.CONVERSATIONAL
    }

    /** Final TTS pitch override: sweetness × voice-style factor. */
    fun pitchOverride(sweetness: Int, style: R2VoiceStyle): Float =
        (sweetnessPitch(sweetness) * style.pitchFactor).coerceIn(0.6f, 1.4f)

    fun cueLine(cue: R2Cue, mood: R2Mood): String = sanitizeSpoken(
        when (cue) {
            R2Cue.SWEET_HELLO -> when (mood) {
                R2Mood.NAKHRE -> "Hmm, hello… itni der se kahan the sab? Main wait kar rahi thi!"
                R2Mood.SHY -> "Um… hello sab ko… main aa gayi, saath khelenge na?"
                R2Mood.TEASING -> "Oyee squad, hello! Main aa gayi — ab jeet pakki, samjhe?"
                R2Mood.SWEET -> "Hello sab ko! Main aa gayi, chalo saath mein jeette hain!"
            }
            R2Cue.CUTE_GUSSA -> when (mood) {
                R2Mood.SHY -> "Um… main thoda naraaz hoon… koi mujhe cover hi nahi deta…"
                R2Mood.TEASING -> "Oyee, main gussa hoon! Cover nahi diya toh loot bhi nahi milegi!"
                else -> "Hmph! Main cute wala gussa hoon — koi mujhe cover kyun nahi deta?"
            }
            R2Cue.MAANGO_LOOT -> when (mood) {
                R2Mood.NAKHRE -> "Suno na, mujhe loot de do na please… warna main baat nahi karungi!"
                R2Mood.SHY -> "Um… suno na… mujhe thoda loot de do na, please?"
                R2Mood.TEASING -> "Oyee, loot idhar do — jaldi, warna main saara le jaungi!"
                R2Mood.SWEET -> "Suno na, mujhe loot de do na please!"
            }
            R2Cue.SAB_EK_SAATH -> when (mood) {
                R2Mood.TEASING -> "Oyee sab, ek saath chalo — alag gaye toh main hasungi, pakka!"
                R2Mood.SHY -> "Um… sab ek saath raho na… akele mujhe darr lagta hai…"
                else -> "Suno na, sab ek saath chalo — team saath hogi toh jeet pakki!"
            }
        },
    )
}

enum class R2Cue(val label: String) {
    SWEET_HELLO("Sweet Hello"),
    CUTE_GUSSA("Cute Gussa"),
    MAANGO_LOOT("Maango Loot"),
    SAB_EK_SAATH("Sab Ek Saath"),
}

/**
 * Echo lock: while Iris speaks the mic/STT is hard-muted, and for
 * [R2Core.COOLDOWN_MS] after she finishes, so she never hears herself and
 * no feedback loop forms. Pure state machine over caller-supplied time.
 */
class EchoLock {
    enum class State { LISTENING, SPEAKING, COOLDOWN }

    var state: State = State.LISTENING
        private set
    private var cooldownUntilMs: Long = 0L

    fun onSpeakStart() {
        state = State.SPEAKING
    }

    fun onSpeakEnd(nowMs: Long) {
        state = State.COOLDOWN
        cooldownUntilMs = nowMs + R2Core.COOLDOWN_MS
    }

    /** Big Mute / pause: back to listening only when explicitly resumed. */
    fun reset() {
        state = State.LISTENING
        cooldownUntilMs = 0L
    }

    fun canListen(nowMs: Long): Boolean = when (state) {
        State.LISTENING -> true
        State.SPEAKING -> false
        State.COOLDOWN -> {
            if (nowMs >= cooldownUntilMs) {
                state = State.LISTENING
                true
            } else {
                false
            }
        }
    }

    fun cooldownRemainingMs(nowMs: Long): Long =
        if (state == State.COOLDOWN) (cooldownUntilMs - nowMs).coerceAtLeast(0L) else 0L
}

/** Persisted R2 choices (mood, voice style, sliders). Saved immediately. */
object R2Preferences {
    private const val PREFS = "aura_voice_settings"
    private const val KEY_MOOD = "r2_mood"
    private const val KEY_VOICE = "r2_voice_style"
    private const val KEY_SWEETNESS = "r2_sweetness"
    private const val KEY_SPEED = "r2_speed"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mood(context: Context): R2Mood =
        runCatching { R2Mood.valueOf(prefs(context).getString(KEY_MOOD, null) ?: "") }
            .getOrDefault(R2Mood.SWEET)

    fun setMood(context: Context, mood: R2Mood) {
        prefs(context).edit().putString(KEY_MOOD, mood.name).apply()
    }

    fun voiceStyle(context: Context): R2VoiceStyle =
        runCatching { R2VoiceStyle.valueOf(prefs(context).getString(KEY_VOICE, null) ?: "") }
            .getOrDefault(R2VoiceStyle.LOVELY_SWEET)

    fun setVoiceStyle(context: Context, style: R2VoiceStyle) {
        prefs(context).edit().putString(KEY_VOICE, style.name).apply()
    }

    fun sweetness(context: Context): Int =
        prefs(context).getInt(KEY_SWEETNESS, R2Core.DEFAULT_SWEETNESS).coerceIn(0, 100)

    fun setSweetness(context: Context, value: Int) {
        prefs(context).edit().putInt(KEY_SWEETNESS, value.coerceIn(0, 100)).apply()
    }

    fun speed(context: Context): Float =
        prefs(context).getFloat(KEY_SPEED, R2Core.DEFAULT_SPEED)
            .takeIf { it.isFinite() }
            ?.coerceIn(R2Core.SPEED_MIN, R2Core.SPEED_MAX) ?: R2Core.DEFAULT_SPEED

    fun setSpeed(context: Context, value: Float) {
        prefs(context).edit()
            .putFloat(KEY_SPEED, value.coerceIn(R2Core.SPEED_MIN, R2Core.SPEED_MAX))
            .apply()
    }
}
