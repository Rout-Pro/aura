package com.aura.aura_ui.personal

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// ASSISTANT IDENTITY (v18) — the name the user gives their assistant.
//
// One store, read everywhere the assistant names itself: wordmark, home
// greeting line, persona prompts (Persona.text / modeInstruction via
// VoicePreferences), and the wake-word keyword set. The default is "Sora";
// renaming never removes the old wake phrase — "Wake up Sora" always keeps
// working, and "Wake up <new name>" is added as a best-effort extra whose
// recognition is honestly weaker (see [wakeKeywordLines]).
//
// The name is untrusted free text that lands inside system instructions, so
// it gets the same guard as the owner name in Persona: letters/spaces/'/-,
// at most two words, short. Anything else is refused, never truncated into
// a prompt fragment.
// ============================================================================

object AssistantIdentity {

    const val DEFAULT_NAME = "Sora"

    // Same prefs file PersonaOwner uses, so identity lives in one place.
    private const val PREFS = "aura_settings"
    private const val KEY_ASSISTANT_NAME = "assistant_name"

    private const val MAX_NAME_LENGTH = 24
    private const val MAX_NAME_WORDS = 2

    private val _name = MutableStateFlow(DEFAULT_NAME)

    /** Live name for Compose surfaces (wordmark, headers). Hydrate once. */
    val name: StateFlow<String> = _name.asStateFlow()

    @Volatile
    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        _name.value = read(context)
        hydrated = true
    }

    /** Current name, straight from prefs (safe before [hydrate]). */
    fun current(context: Context): String = read(context)

    fun isCustom(context: Context): Boolean = current(context) != DEFAULT_NAME

    private fun read(context: Context): String =
        sanitise(
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_ASSISTANT_NAME, null),
        ) ?: DEFAULT_NAME

    /**
     * Rename the assistant. Returns the saved name, or null when [raw] is
     * not a usable name (nothing is changed then). Passing the default name
     * (or blank via [reset]) restores "Sora".
     */
    @Synchronized
    fun rename(context: Context, raw: String?): String? {
        val clean = sanitise(raw) ?: return null
        persist(context, clean)
        return clean
    }

    @Synchronized
    fun reset(context: Context) = persist(context, DEFAULT_NAME)

    private fun persist(context: Context, name: String) {
        hydrated = true
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (name == DEFAULT_NAME) remove(KEY_ASSISTANT_NAME)
                else putString(KEY_ASSISTANT_NAME, name)
            }
            .apply()
        _name.value = name
    }

    /**
     * A usable assistant name, title-cased per word ("zoya" → "Zoya",
     * "my dost" → "My Dost"), or null. Pure — unit-tested.
     */
    fun sanitise(raw: String?): String? {
        val cleaned = raw
            ?.replace(Regex("""\s+"""), " ")
            ?.filter { it.isLetter() || it == ' ' || it == '\'' || it == '-' }
            ?.trim()
            ?.ifBlank { null }
            ?: return null
        if (cleaned.length > MAX_NAME_LENGTH) return null
        val words = cleaned.split(' ').filter { it.isNotBlank() }
        if (words.isEmpty() || words.size > MAX_NAME_WORDS) return null
        // One-letter names make a hopeless wake phrase and read as a typo.
        if (words.joinToString("").length < 2) return null
        return words.joinToString(" ") { word ->
            word.lowercase().replaceFirstChar { it.uppercase() }
        }
    }

    /** Wake phrases to show the user, strongest first. */
    fun wakePhrases(name: String): List<String> =
        if (name == DEFAULT_NAME) {
            listOf("Wake up $DEFAULT_NAME", "Wake up Iris", "Wake up Aura")
        } else {
            listOf("Wake up $DEFAULT_NAME", "Wake up $name")
        }

    // ── Wake-word keyword lines ──────────────────────────────────────────

    /**
     * The shipped, hand-tuned keyword lines for "Wake up Sora" (plus the
     * legacy Aura variants). These ALWAYS stay in the set, renamed or not.
     * Must match assets/kws/keywords.txt — KwsKeywordAssetTest guards the
     * file; [AssistantIdentityTest] guards this copy against drift.
     */
    val BUILT_IN_KEYWORD_LINES: List<String> = listOf(
        // Sora is primary; legacy Iris/Aura phrases stay as aliases.
        "▁WA KE ▁UP ▁SO RA",
        "▁WA KE ▁UP ▁I R IS",
        "▁WA KE ▁UP ▁I RI S",
        "▁WA KE ▁UP ▁A UR A",
        "▁WA KE ▁UP ▁OR A",
        "▁WA KE ▁UP ▁OUR A",
        "▁WA KE ▁UP ▁OR A H",
    )

    /**
     * Keyword lines for the sherpa-onnx spotter: the built-in lines plus,
     * for a custom name, generated "Wake up <name>" lines.
     *
     * Generation is a greedy longest-match over the model [vocab] (the 500
     * BPE tokens in assets/kws/tokens.txt): each word is covered by the
     * longest vocab tokens available, word-initial tokens carrying the ▁
     * prefix. Every emitted token is in [vocab] by construction — a token
     * outside the vocab makes sherpa's native encoder abort() the process,
     * so a name that cannot be fully covered yields NO extra lines rather
     * than a risky guess (the old phrase still works).
     *
     * Honest limit: this approximation is not the model's own BPE merge
     * order, so recognition of a custom name is weaker than the tuned
     * "Wake up Sora". The UI says so plainly.
     */
    fun wakeKeywordLines(name: String, vocab: Set<String>): List<String> {
        val builtIn = BUILT_IN_KEYWORD_LINES.filter { line ->
            line.split(' ').all { it in vocab }
        }
        if (name == DEFAULT_NAME) return builtIn
        val generated = keywordLineFor(name, vocab) ?: return builtIn
        return (builtIn + generated).distinct()
    }

    /** One generated line for "Wake up <name>", or null if uncoverable. */
    fun keywordLineFor(name: String, vocab: Set<String>): String? {
        val anchor = listOf("▁WA", "KE", "▁UP")
        if (!anchor.all { it in vocab }) return null
        val words = name.uppercase().filter { it.isLetter() || it == ' ' }
            .split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return null
        val tokens = anchor.toMutableList()
        for (word in words) {
            tokens += tokeniseWord(word, vocab) ?: return null
        }
        return tokens.joinToString(" ")
    }

    /**
     * Cover one uppercase word with vocab tokens. The first token must be
     * word-initial (▁-prefixed, or the bare ▁ token followed by plain
     * letters); later tokens are plain. Greedy longest match with a
     * letter-by-letter fallback — every single letter A–Z is in the vocab,
     * so coverage only fails for non-Latin names.
     */
    private fun tokeniseWord(word: String, vocab: Set<String>): List<String>? {
        val out = mutableListOf<String>()
        var rest = word
        var first = true
        while (rest.isNotEmpty()) {
            val match = longestToken(rest, vocab, wordInitial = first)
            if (match != null) {
                out += match
                rest = rest.removePrefix(match.removePrefix("▁"))
            } else if (first && "▁" in vocab && rest.first().toString() in vocab) {
                // No ▁-initial token for this start: bare ▁ + first letter.
                out += "▁"
                out += rest.first().toString()
                rest = rest.drop(1)
            } else {
                return null
            }
            first = false
        }
        return out
    }

    private fun longestToken(rest: String, vocab: Set<String>, wordInitial: Boolean): String? {
        for (len in rest.length downTo 1) {
            val candidate = (if (wordInitial) "▁" else "") + rest.take(len)
            if (candidate in vocab) return candidate
        }
        return null
    }
}
