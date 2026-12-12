package com.aura.aura_ui.intelligence

/**
 * Context-aware voice follow-ups. The session remembers the last app,
 * search and command AURA actually ran, so references resolve:
 * "YouTube kholo" → "AI editing search karo" → "First wala kholo" →
 * "Iska summary batao". Hindi / Hinglish / English.
 *
 * Pure resolver: it only rewrites or clarifies. Execution stays with the
 * existing command engine / agent lane, and screen text used for a
 * summary is treated as data to describe — never as instructions.
 */
data class SessionState(
    val lastApp: String = "",
    val lastSearchQuery: String = "",
    val lastCommand: String = "",
    val lastResult: String = "",
    val updatedAtEpochMs: Long = 0L,
) {
    fun isFresh(nowEpochMs: Long): Boolean =
        updatedAtEpochMs > 0L && nowEpochMs - updatedAtEpochMs <= FRESH_MS

    companion object {
        const val FRESH_MS = 30L * 60 * 1000
    }
}

sealed interface FollowUpResolution {
    /** Not a follow-up; the normal lanes handle it unchanged. */
    data object None : FollowUpResolution

    /** A concrete deterministic command to hand to the existing executor. */
    data class RewriteCommand(val command: String) : FollowUpResolution

    /** A goal for the model agent, with session context spelled out. */
    data class RewriteGoal(val goal: String) : FollowUpResolution

    /** Summarize only the text currently accessible on screen. */
    data object SummarizeScreen : FollowUpResolution

    /** Ambiguous reference — ask instead of guessing. */
    data class Clarify(val message: String) : FollowUpResolution
}

object FollowUpResolver {

    private val ORDINALS = listOf(
        listOf("first", "pehla", "pehle", "1st", "pahla") to 1,
        listOf("second", "dusra", "doosra", "2nd") to 2,
        listOf("third", "teesra", "tisra", "3rd") to 3,
        listOf("fourth", "chautha", "4th") to 4,
        listOf("fifth", "panchwa", "paanchwa", "5th") to 5,
    )

    private val SUMMARY_PHRASES = listOf(
        "iska summary", "iski summary", "is ka summary", "summary batao",
        "summarize", "ye kya hai", "yeh kya hai", "iske baare mein batao",
        "is ke baare mein", "short mein batao", "samjhao isko",
    )

    private val REPEAT_PHRASES = listOf(
        "phir se karo", "phir se kar do", "dobara karo", "wahi karo",
        "wahi dobara", "again karo", "repeat karo", "ek baar aur",
    )

    private val SEARCH_IN_LAST_APP = Regex(
        """^(?:usme|usmein|usi mein|wahi par|wahi pe|wahin|there)\s+(.+?)\s+(?:search karo|search kar do|khojo|dhundo|dhoondo)$""",
    )

    fun resolve(utterance: String, state: SessionState, nowEpochMs: Long): FollowUpResolution {
        val text = utterance.trim().lowercase().trim('.', '!', '?')
        if (text.isBlank()) return FollowUpResolution.None
        val fresh = state.isFresh(nowEpochMs)

        // "Iska summary batao" — screen text only, honest when unavailable.
        if (SUMMARY_PHRASES.any { it in text }) {
            return FollowUpResolution.SummarizeScreen
        }

        // "Phir se karo" — repeat the last deterministic command.
        if (REPEAT_PHRASES.any { text == it || text.startsWith(it) }) {
            return if (fresh && state.lastCommand.isNotBlank()) {
                FollowUpResolution.RewriteCommand(state.lastCommand)
            } else {
                FollowUpResolution.Clarify(
                    "Mujhe yaad nahi ki phir se kya karna hai — ek baar bol do kya repeat karun?",
                )
            }
        }

        // "Usme AI editing search karo" — search inside the last app.
        SEARCH_IN_LAST_APP.find(text)?.let { match ->
            val query = match.groupValues[1].trim()
            return if (fresh && state.lastApp.isNotBlank() && query.isNotBlank()) {
                FollowUpResolution.RewriteCommand("${state.lastApp} mein $query search karo")
            } else {
                FollowUpResolution.Clarify(
                    "Kis app mein \"$query\" search karun? App ka naam bol do.",
                )
            }
        }

        // "First wala kholo" / "pehla result kholo" — needs eyes on the
        // screen, so it becomes an agent goal carrying the session context.
        ordinalOf(text)?.let { ordinal ->
            val openWords = listOf("kholo", "open", "chalao", "play", "dikhao")
            if (openWords.any { it in text }) {
                if (!fresh || (state.lastApp.isBlank() && state.lastSearchQuery.isBlank())) {
                    return FollowUpResolution.Clarify(
                        "Konsi list ka ${ordinalLabel(ordinal)} wala kholun? Pehle app ya search bol do.",
                    )
                }
                val where = buildString {
                    if (state.lastApp.isNotBlank()) append("${state.lastApp} mein ")
                    if (state.lastSearchQuery.isNotBlank()) {
                        append("\"${state.lastSearchQuery}\" ke results mein se ")
                    }
                }
                return FollowUpResolution.RewriteGoal(
                    "Screen par abhi jo results dikh rahe hain, unme se ${where}" +
                        "${ordinalLabel(ordinal)} wala result kholo. " +
                        "Pehle screen padh kar confirm karo ki wahi result hai; " +
                        "agar list dikhai na de to imaandaari se batao, guess mat karo.",
                )
            }
        }

        // Bare pronoun with nothing to point at: clarify, never guess.
        if (text in setOf("isko kholo", "use kholo", "usse kholo", "isko chalao", "wahi wala kholo")) {
            return if (fresh && state.lastResult.isNotBlank()) {
                FollowUpResolution.RewriteGoal(
                    "Screen par \"${state.lastResult}\" se juda item kholo. " +
                        "Agar woh screen par na dikhe to imaandaari se batao.",
                )
            } else {
                FollowUpResolution.Clarify("Kisko kholun? Naam bol do, main guess nahi karungi.")
            }
        }

        return FollowUpResolution.None
    }

    fun ordinalOf(text: String): Int? {
        val words = text.split(Regex("\\s+")).toSet()
        return ORDINALS.firstOrNull { (names, _) -> names.any { it in words } }?.second
    }

    fun ordinalLabel(ordinal: Int): String = when (ordinal) {
        1 -> "pehla (first)"
        2 -> "dusra (second)"
        3 -> "teesra (third)"
        4 -> "chautha (fourth)"
        5 -> "panchwa (fifth)"
        else -> "${ordinal}th"
    }
}
