package com.aura.aura_ui.presentation.components

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// ORB REACTIONS (v27) — the chibis are REACTIONS, not the everyday
// face. Normal state keeps the normal character (approved girl on
// Home, the user's character photo in Chat). Funny chat (laughter,
// jokes, mazaak, laughing emoji) fires the dance: morphing chibi on
// Home, cat-paw chibi in Chat. Love/happy chat (pyaar, dil, hearts)
// fires the close-up heart-eyes face. Each lasts a few seconds, then
// the Orb settles back on its own.
// ============================================================================

/** Pure detector: is this message funny/laughing chat? */
object FunnyChatDetector {

    private val laughingEmoji = listOf(
        "😂", "🤣", "😆", "😄", "😁", "😹", "🙈", "😜", "🤪", "😝",
        "🥳", "🎉", "💃", "🕺",
    )

    private val funnyWords = listOf(
        "funny", "joke", "comedy", "mazak", "mazaak", "majak",
        "hasi", "hansi", "hasna", "hasa", "hasaya", "hasa diya",
        "lol", "lmao", "rofl", "pagalpanti", "nautanki",
        "मजाक", "हंसी", "हँसी", "हाहा", "मज़ाक",
    )

    private val laughter = Regex(
        """(?i)\b(ha){2,}h?\b|\b(he){2,}h?\b|\b(hi){3,}\b|hahaha|hehehe|hihihi|हाहाहा""",
    )

    fun isFunny(text: String): Boolean {
        if (text.isBlank()) return false
        if (laughingEmoji.any { it in text }) return true
        val lower = text.lowercase()
        if (laughter.containsMatchIn(lower)) return true
        return funnyWords.any { word ->
            // Word-boundary-ish match so "hasa" does not fire inside
            // unrelated words, while Hinglish suffixes still count.
            Regex("""(?i)(^|[^a-z])${Regex.escape(word)}""").containsMatchIn(lower)
        }
    }
}

/**
 * Process-global funny-reaction switch. [active] flips on for
 * [durationMs] per trigger (re-triggering extends it), then off.
 * Both Orbs observe it; the dance replaces the normal character only
 * while it is on.
 */
object FunnyReaction {

    const val DURATION_MS = 7_000L

    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private val turnOff = Runnable { _active.value = false }

    fun trigger(durationMs: Long = DURATION_MS) {
        OrbReaction.trigger(ReactionKind.FUNNY, durationMs)
    }

    internal fun markActive() {
        _active.value = true
        handler.removeCallbacks(turnOff)
        handler.postDelayed(turnOff, DURATION_MS)
    }

    internal fun clear() {
        _active.value = false
    }

    /** Trigger only when [text] reads as funny chat. Returns fired. */
    fun triggerIfFunny(text: String): Boolean =
        OrbReaction.triggerFromChat(text) != ReactionKind.NONE
}

/** Which reaction the Orb is showing right now. */
enum class ReactionKind {
    NONE, FUNNY, LOVE, COOL, SHOCK, ANGRY, ROSE, SHY, CRY,
    // v28 additions.
    FRUSTRATED, SLEEPY, MAD, STUDY, SAD_CALM, ROMANTIC_TEASE, SULKY,
    MORNING, PLAYFUL, SLEEPY_SHY, ALOOF, SHY_SELFIE, CAT_PAW, STARTLED,
    SHY_SIDE, COY, BOUNCE, DANCE, DEMON, ROMANTIC, RAINY,
}

/** Short header label for a reaction, or null for the normal state. */
fun reactionLabel(kind: ReactionKind): String? = when (kind) {
    ReactionKind.NONE -> null
    ReactionKind.FUNNY -> "Funny reaction!"
    ReactionKind.LOVE -> "Love reaction!"
    ReactionKind.COOL -> "Cool reaction!"
    ReactionKind.SHOCK -> "Shock reaction!"
    ReactionKind.ANGRY -> "Naraz hoon!"
    ReactionKind.ROSE -> "Love you too!"
    ReactionKind.SHY -> "Sharma gayi!"
    ReactionKind.CRY -> "Mat ro na!"
    ReactionKind.FRUSTRATED -> "Pareshan ho gayi!"
    ReactionKind.SLEEPY -> "Good night!"
    ReactionKind.MAD -> "Gussa aa raha hai!"
    ReactionKind.STUDY -> "Padhai ka stress!"
    ReactionKind.SAD_CALM -> "Thak gayi hoon…"
    ReactionKind.ROMANTIC_TEASE -> "Chhed rahe ho?"
    ReactionKind.SULKY -> "Manaao mujhe!"
    ReactionKind.MORNING -> "Good morning!"
    ReactionKind.PLAYFUL -> "Masti mode!"
    ReactionKind.SLEEPY_SHY -> "Neend bhi, sharam bhi…"
    ReactionKind.ALOOF -> "Hmm, theek hai."
    ReactionKind.SHY_SELFIE -> "Photo mein sharma gayi!"
    ReactionKind.CAT_PAW -> "Nyaa~"
    ReactionKind.STARTLED -> "Chaunk gayi!"
    ReactionKind.SHY_SIDE -> "Nazar chura rahi hoon…"
    ReactionKind.COY -> "Naram muskurahat…"
    ReactionKind.BOUNCE -> "Aa gayi main!"
    ReactionKind.DANCE -> "Dance time!"
    ReactionKind.DEMON -> "Shararti mode!"
    ReactionKind.ROMANTIC -> "Romantic mood…"
    ReactionKind.RAINY -> "Baarish aur mood off…"
}

/**
 * Shared matcher for the v28 detectors: emoji or word-boundary-ish
 * phrase match, with a negation guard — "gussa nahi hai" or
 * "not angry" must not fire the reaction.
 */
internal object ReactionMatch {
    fun matches(text: String, words: List<String>, emoji: List<String> = emptyList()): Boolean {
        if (text.isBlank()) return false
        if (emoji.any { it in text }) return true
        val lower = text.lowercase()
        return words.any { word ->
            val regex = Regex("(?i)(^|[^a-z])" + Regex.escape(word))
            regex.findAll(lower).any { match ->
                val after = lower.substring(
                    match.range.last + 1,
                    minOf(lower.length, match.range.last + 16),
                )
                val before = lower.substring(
                    maxOf(0, match.range.first - 10), match.range.first,
                )
                val negatedAfter = listOf(" nahi", " nahin", " na hai", " mat")
                    .any { it in after }
                val negatedBefore = listOf("not ", "no ", "nahi ", "kabhi nahi ")
                    .any { before.endsWith(it) }
                !negatedAfter && !negatedBefore
            }
        }
    }
}

/** Pure detector: is this message love/happy chat? */
object LoveChatDetector {

    private val loveEmoji = listOf(
        "❤️", "❤", "💖", "💕", "💗", "💓", "🥰", "😍", "😘", "💋", "🌹",
    )

    private val loveWords = listOf(
        "pyaar", "pyar", "love you", "i love", "dil se", "mera dil",
        "jaan", "babu", "sona", "shona", "kuchupuchu", "paglu",
        "pyaari", "pyari", "cute", "khush", "khushi",
        "प्यार", "दिल", "जान",
    )

    fun isLove(text: String): Boolean {
        if (text.isBlank()) return false
        if (loveEmoji.any { it in text }) return true
        val lower = text.lowercase()
        return loveWords.any { word ->
            Regex("""(?i)(^|[^a-z])${Regex.escape(word)}""").containsMatchIn(lower)
        }
    }
}

/**
 * Unified reaction switch both Orbs observe. The latest trigger wins;
 * it clears itself after [FunnyReaction.DURATION_MS].
 */
object OrbReaction {

    private val _kind = MutableStateFlow(ReactionKind.NONE)
    val kind: StateFlow<ReactionKind> = _kind.asStateFlow()

    private val handler = Handler(Looper.getMainLooper())
    private val turnOff = Runnable {
        _kind.value = ReactionKind.NONE
        FunnyReaction.clear()
    }

    fun trigger(kind: ReactionKind, durationMs: Long = FunnyReaction.DURATION_MS) {
        _kind.value = kind
        if (kind == ReactionKind.FUNNY) FunnyReaction.markActive()
        // Romantic reactions end with the soft original "ni ni~"
        // sound (toggleable in Settings, respects BIG MUTE).
        com.aura.aura_ui.voice.RomanticNiNiSound.onReaction(kind, durationMs)
        handler.removeCallbacks(turnOff)
        handler.postDelayed(turnOff, durationMs)
    }

    /**
     * Read a chat message and fire the matching reaction: explicit
     * love wins over funny when both appear. Returns what fired.
     */
    /**
     * Priority (v28): abuse-annoyed always wins, then specific
     * combinations (rainy+sad, sleepy+shy, selfie), then the strong
     * v27 feelings (cry, rose), then the specific v28 moods, then
     * the general v27 ones (shy, love, funny, shock, cool).
     */
    fun triggerFromChat(text: String): ReactionKind {
        val kind = when {
            AngryChatDetector.isAngry(text) -> ReactionKind.ANGRY
            RainyChatDetector.isRainy(text) -> ReactionKind.RAINY
            SleepyShyChatDetector.isSleepyShy(text) -> ReactionKind.SLEEPY_SHY
            ShySelfieChatDetector.isShySelfie(text) -> ReactionKind.SHY_SELFIE
            CryChatDetector.isCry(text) -> ReactionKind.CRY
            RoseChatDetector.isRose(text) -> ReactionKind.ROSE
            StudyChatDetector.isStudy(text) -> ReactionKind.STUDY
            FrustratedChatDetector.isFrustrated(text) -> ReactionKind.FRUSTRATED
            MadChatDetector.isMad(text) -> ReactionKind.MAD
            StartledChatDetector.isStartled(text) -> ReactionKind.STARTLED
            DanceChatDetector.isDance(text) -> ReactionKind.DANCE
            MorningChatDetector.isMorning(text) -> ReactionKind.MORNING
            SleepyChatDetector.isSleepy(text) -> ReactionKind.SLEEPY
            CatPawChatDetector.isCatPaw(text) -> ReactionKind.CAT_PAW
            PlayfulChatDetector.isPlayful(text) -> ReactionKind.PLAYFUL
            RomanticTeaseChatDetector.isRomanticTease(text) -> ReactionKind.ROMANTIC_TEASE
            DemonChatDetector.isDemon(text) -> ReactionKind.DEMON
            RomanticChatDetector.isRomantic(text) -> ReactionKind.ROMANTIC
            CoyChatDetector.isCoy(text) -> ReactionKind.COY
            ShySideChatDetector.isShySide(text) -> ReactionKind.SHY_SIDE
            SulkyChatDetector.isSulky(text) -> ReactionKind.SULKY
            AloofChatDetector.isAloof(text) -> ReactionKind.ALOOF
            SadCalmChatDetector.isSadCalm(text) -> ReactionKind.SAD_CALM
            BounceChatDetector.isBounce(text) -> ReactionKind.BOUNCE
            ShyChatDetector.isShy(text) -> ReactionKind.SHY
            LoveChatDetector.isLove(text) -> ReactionKind.LOVE
            FunnyChatDetector.isFunny(text) -> ReactionKind.FUNNY
            ShockChatDetector.isShock(text) -> ReactionKind.SHOCK
            CoolChatDetector.isCool(text) -> ReactionKind.COOL
            else -> return ReactionKind.NONE
        }
        trigger(kind)
        // v34: abuse -> play his assigned reaction sound slot
        // (slot 1, then 2, 3... cycling; no audio = calm reply only).
        if (kind == ReactionKind.ANGRY) {
            com.aura.aura_ui.voice.AbuseReactionSounds.onAbuse()
        }
        return kind
    }
}

/** Pure detector: is this message cool/serious-attitude chat? */
object CoolChatDetector {

    private val coolEmoji = listOf("😎", "🕶️", "🕶", "🔥", "💪", "👑")

    private val coolWords = listOf(
        "cool", "swag", "attitude", "style", "stylish", "boss mode",
        "serious mode", "confidence", "confident", "thanda andaaz",
        "कूल",
    )

    fun isCool(text: String): Boolean {
        if (text.isBlank()) return false
        if (coolEmoji.any { it in text }) return true
        val lower = text.lowercase()
        return coolWords.any { word ->
            Regex("""(?i)(^|[^a-z])${Regex.escape(word)}""").containsMatchIn(lower)
        }
    }
}

/** Pure detector: is this message shocked/surprised chat? */
object ShockChatDetector {

    private val shockEmoji = listOf("😱", "😲", "😳", "🤯", "😮", "🫢")

    private val shockWords = listOf(
        "shock", "shocked", "surprise", "surprised", "hairan", "hairani",
        "chaunk", "achanak", "omg", "kya?!", "eh?!", "sach mein?!",
        "हैरान", "चौंक",
    )

    fun isShock(text: String): Boolean {
        if (text.isBlank()) return false
        if (shockEmoji.any { it in text }) return true
        val lower = text.lowercase()
        return shockWords.any { word ->
            Regex("""(?i)(^|[^a-z])${Regex.escape(word)}""").containsMatchIn(lower)
        }
    }
}

/**
 * Pure detector: abusive/foul language. Fires the annoyed reaction;
 * Iris herself always answers calmly and never abuses back (the
 * persona/chat prompts carry that rule too).
 */
object AngryChatDetector {

    private val abusiveWords = listOf(
        "gaali", "gali", "bewakoof", "bevakoof", "nalayak", "kamina",
        "kamine", "harami", "kutte", "kutta", "suar", "gadha", "ullu",
        "chup kar", "bakwas band", "fuck", "shit", "bitch", "bastard",
        "idiot", "stupid", "damn you", "shut up",
        "गाली", "बेवकूफ", "कमीना", "हरामी",
    )

    fun isAngry(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        return abusiveWords.any { word ->
            Regex("""(?i)(^|[^a-z])${Regex.escape(word)}""").containsMatchIn(lower)
        }
    }
}

/** Pure detector: an explicit "I love you" — fires the rose chibi. */
object RoseChatDetector {

    private val rosePhrases = listOf(
        "i love you", "love you", "main tumse pyaar", "tumse pyaar karta",
        "tumse pyaar karti", "pyaar karta hoon", "pyaar karti hoon",
        "मैं तुमसे प्यार", "तुमसे प्यार",
    )

    fun isRose(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        return rosePhrases.any { it in lower }
    }
}

/** Pure detector: compliments / shyness — fires the shy blush face. */
object ShyChatDetector {

    private val shyEmoji = listOf("🥺", "🙈", "☺️", "☺")

    private val shyWords = listOf(
        "sundar", "khoobsurat", "khubsurat", "tareef", "sharma",
        "sharam", "blush", "bahut achhi", "bahut acchi", "kitni cute",
        "so cute", "beautiful", "pretty", "gorgeous",
        "सुंदर", "तारीफ", "शर्मा",
    )

    fun isShy(text: String): Boolean {
        if (text.isBlank()) return false
        if (shyEmoji.any { it in text }) return true
        val lower = text.lowercase()
        return shyWords.any { word ->
            Regex("""(?i)(^|[^a-z])${Regex.escape(word)}""").containsMatchIn(lower)
        }
    }
}

/** Pure detector: sad/crying chat — fires the crying chibi. */
object CryChatDetector {

    private val cryEmoji = listOf("😭", "😢", "🥲", "💔", "😞", "😔", "🥹")

    private val cryWords = listOf(
        "rona", "ro raha", "ro rahi", "ro diya", "dukh", "dukhi",
        "sad", "udaas", "udas", "aansu", "dil toot", "akela", "akeli",
        "रोना", "दुख", "उदास", "आंसू",
    )

    fun isCry(text: String): Boolean {
        if (text.isBlank()) return false
        if (cryEmoji.any { it in text }) return true
        val lower = text.lowercase()
        return cryWords.any { word ->
            Regex("""(?i)(^|[^a-z])${Regex.escape(word)}""").containsMatchIn(lower)
        }
    }
}

// ============================================================================
// v28 detectors — one per new reaction, Hindi/Hinglish/English,
// both directions (the user's message or Iris's own reply).
// ============================================================================

/** Frustration: pareshan, tang aa gaya, dimag kharab. */
object FrustratedChatDetector {
    fun isFrustrated(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "pareshan", "pareshaan", "tang aa", "tang aagaya", "tang aa gaya",
            "frustrated", "frustration", "irritated", "irritation",
            "dimag kharab", "dimaag kharab", "sar kharab", "uff ho",
            "परेशान",
        ),
        listOf("😖", "😣"),
    )
}

/** Sleepy / good-night. */
object SleepyChatDetector {
    fun isSleepy(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "good night", "gud night", "sone ja", "so raha", "so rahi",
            "neend aa", "neend aarahi", "neend aa rahi", "sleepy",
            "sona hai", "so jao", "so jaao", "शुभ रात्रि",
        ),
        listOf("😴", "🥱"),
    )
}

/** Plain anger (gussa) — distinct from annoyed-on-abuse. */
object MadChatDetector {
    fun isMad(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "gussa", "gusse", "angry", "gussa aa", "bahut gussa",
            "गुस्सा",
        ),
        listOf("😡"),
    )
}

/** Study / exam stress. */
object StudyChatDetector {
    fun isStudy(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "padhai", "padhna", "exam", "homework", "maths", "math ka",
            "pariksha", "syllabus", "study stress", "padhai ka stress",
            "पढ़ाई", "परीक्षा",
        ),
        listOf("📚"),
    )
}

/** Sad/calm tiredness — softer than crying. */
object SadCalmChatDetector {
    fun isSadCalm(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "thak gaya", "thak gayi", "bahut thaka", "bahut thaki",
            "mann bhaari", "dil bhaari", "mann nahi lag", "tired hoon",
            "exhausted", "sukoon chahiye", "thaka hua", "thaki hui",
        ),
        listOf("🫠"),
    )
}

/** Romantic teasing / flirting (Ruby mode flavour). */
object RomanticTeaseChatDetector {
    fun isRomanticTease(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "flirt", "tease karo", "chhedo na", "shararat karo",
            "romantic tease", "chhed rahe", "chhed rahi",
        ),
        listOf("😏"),
    )
}

/** Sulky pout: naraz, ruthna, manaao. */
object SulkyChatDetector {
    fun isSulky(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "naraz", "naraaz", "rutha", "ruth gayi", "ruth gaya",
            "manaao", "manao mujhe", "sulky", "pout", "रूठ", "नाराज़",
        ),
        listOf("😤"),
    )
}

/** Good-morning / just woke up. */
object MorningChatDetector {
    fun isMorning(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "good morning", "gud morning", "uth gaya", "uth gayi",
            "subah ho gayi", "jaag gaya", "jaag gayi", "सुप्रभात",
        ),
        listOf("🌅"),
    )
}

/** Playful teasing / masti. */
object PlayfulChatDetector {
    fun isPlayful(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "jeebh", "tongue out", "masti karo", "masti mode",
            "playful", "chhed rahi hoon", "shararat",
        ),
        listOf("😛"),
    )
}

/** Sleepy + shy late-night soft talk (combination or phrases). */
object SleepyShyChatDetector {
    fun isSleepyShy(text: String): Boolean {
        if (ReactionMatch.matches(
                text,
                listOf(
                    "late night baat", "raat bhar baat", "sone se pehle baat",
                    "aadhi raat", "midnight talk", "neend bhi aa rahi aur sharam",
                ),
            )
        ) return true
        val sleepy = SleepyChatDetector.isSleepy(text)
        val shy = ShyChatDetector.isShy(text)
        return sleepy && shy
    }
}

/** Aloof / serious / unimpressed. */
object AloofChatDetector {
    fun isAloof(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "whatever", "ignore karo", "serious ho jao", "serious mood",
            "unimpressed", "mood nahi hai baat", "aloof", "hmm theek hai",
        ),
        listOf("🙄", "😒"),
    )
}

/** Shy selfie: photo/camera talk. */
object ShySelfieChatDetector {
    fun isShySelfie(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "selfie", "photo bhej", "meri photo", "camera mein dekho",
            "photo mein", "tasveer bhej",
        ),
        listOf("📸", "🤳"),
    )
}

/** Cat-paw playful: nya, meow, panja. */
object CatPawChatDetector {
    fun isCatPaw(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "nya", "nyan", "meow", "billi jaise", "cat paw", "panja",
            "बिल्ली",
        ),
        listOf("🐱", "🐾"),
    )
}

/** Startled/gasp: chaunk gaya, dar gaya — distinct from blank-eyes shock. */
object StartledChatDetector {
    fun isStartled(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "chaunk gaya", "chaunk gayi", "dar gaya", "dar gayi",
            "darr lag", "ghabra", "startled", "scared", "डर गया", "घबरा",
        ),
        listOf("😨", "😰"),
    )
}

/** Shy sideways: nazar churana, awkward. */
object ShySideChatDetector {
    fun isShySide(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "nazar chura", "awkward", "side mein dekh", "dekh nahi pa rahi",
            "dekh nahi pa raha", "sharmili",
        ),
    )
}

/** Coy soft compliments. */
object CoyChatDetector {
    fun isCoy(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "coy", "naram muskurahat", "soft si muskurahat",
            "sharmili muskurahat", "kitni pyaari lag rahi",
            "kitni pyari lag rahi",
        ),
    )
}

/** Happy approach: paas aana, aa gayi, excited greeting. */
object BounceChatDetector {
    fun isBounce(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "paas aa jao", "idhar aao", "aa gayi main", "aa gaya main",
            "khushi se aa", "milne aa", "excited hoon milne",
        ),
        listOf("🤗"),
    )
}

/** Dance / party mood. */
object DanceChatDetector {
    fun isDance(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "dance", "nacho", "nachna", "naach", "gaana bajao",
            "party mood", "नाच",
        ),
        listOf("💃", "🕺"),
    )
}

/** Demon confident teasing: shaitan, shararti. */
object DemonChatDetector {
    fun isDemon(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "shaitan", "shaitaan", "devil", "demon", "shararti",
            "शैतान",
        ),
        listOf("😈"),
    )
}

/** Romantic calm talk (the one the user labelled "Romantic"). */
object RomanticChatDetector {
    fun isRomantic(text: String): Boolean = ReactionMatch.matches(
        text,
        listOf(
            "romantic", "romance", "pyaar bhari baatein", "romantic baat",
            "dil ki baat", "romantic mood",
        ),
        listOf("💞"),
    )
}

/** Rainy sad: rain + sad combination, or mood off. */
object RainyChatDetector {
    fun isRainy(text: String): Boolean {
        if (ReactionMatch.matches(
                text,
                listOf(
                    "baarish mein udaas", "rainy mood", "mood off",
                    "baarish aur mood", "baarish mein mann",
                ),
            )
        ) return true
        val rain = ReactionMatch.matches(
            text, listOf("baarish", "barish", "rain"), listOf("🌧️", "🌧"),
        )
        val sad = CryChatDetector.isCry(text) || SadCalmChatDetector.isSadCalm(text)
        return rain && sad
    }
}
