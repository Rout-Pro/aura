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
enum class ReactionKind { NONE, FUNNY, LOVE, COOL, SHOCK, ANGRY, ROSE, SHY, CRY }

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
        handler.removeCallbacks(turnOff)
        handler.postDelayed(turnOff, durationMs)
    }

    /**
     * Read a chat message and fire the matching reaction: explicit
     * love wins over funny when both appear. Returns what fired.
     */
    fun triggerFromChat(text: String): ReactionKind {
        val kind = when {
            AngryChatDetector.isAngry(text) -> ReactionKind.ANGRY
            CryChatDetector.isCry(text) -> ReactionKind.CRY
            RoseChatDetector.isRose(text) -> ReactionKind.ROSE
            ShyChatDetector.isShy(text) -> ReactionKind.SHY
            LoveChatDetector.isLove(text) -> ReactionKind.LOVE
            FunnyChatDetector.isFunny(text) -> ReactionKind.FUNNY
            ShockChatDetector.isShock(text) -> ReactionKind.SHOCK
            CoolChatDetector.isCool(text) -> ReactionKind.COOL
            else -> return ReactionKind.NONE
        }
        trigger(kind)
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
