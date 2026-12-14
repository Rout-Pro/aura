package com.aura.aura_ui.presentation.components

import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// FUNNY REACTION (v27) — the dancing chibis are a REACTION, not the
// everyday face. Normal state keeps the normal character (approved
// girl on Home, the user's character photo in Chat). When the chat
// turns funny — laughter, jokes, mazaak, laughing emoji, from either
// side — [FunnyReaction.trigger] fires and for a few seconds the Orb
// shows the dance instead: the morphing chibi on Home, the cat-paw
// chibi in Chat. Then it settles back on its own.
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
        _active.value = true
        handler.removeCallbacks(turnOff)
        handler.postDelayed(turnOff, durationMs)
    }

    /** Trigger only when [text] reads as funny chat. Returns fired. */
    fun triggerIfFunny(text: String): Boolean {
        if (!FunnyChatDetector.isFunny(text)) return false
        trigger()
        return true
    }
}
