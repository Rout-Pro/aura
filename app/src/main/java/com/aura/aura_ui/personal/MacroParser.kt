package com.aura.aura_ui.personal

import com.aura.aura_ui.utils.HindiTextNormalizer

// ============================================================================
// MACRO VOICE PARSER (v18) — one line in, one intent out.
//
//   "Subah wala routine banao: alarm band karo, khabar sunao, WhatsApp
//    kholo, volume badhao"        → CreateMacro("Subah", steps…)
//   "Subah wala routine chalao"   → RunMacro("subah")
//   "Mere routines batao"         → ListMacros
//   "Subah routine delete karo"   → DeleteMacro("subah")
//   "Ek naya tool banao jo subah weather aur khabar sunaye"
//                                 → ProposeTool(goal)
//   "Prastaav approve karo"       → ApproveProposal
//   "Tumhara naam Zoya rakho"     → RenameAssistant("Zoya")
//
// Pure and conservative, same spirit as NaturalCommandParser: a pattern
// must match the whole utterance shape; anything else is NotMacro and the
// existing lanes (feature commands, natural commands, agent) keep it.
// Creating/running is MacroCommands' job — this only understands.
// ============================================================================

sealed interface MacroIntent {
    /** Create a named routine from [stepsText] (split/classified later). */
    data class CreateMacro(val name: String?, val stepsText: String) : MacroIntent

    data class RunMacro(val name: String) : MacroIntent
    data object ListMacros : MacroIntent
    data class DeleteMacro(val name: String) : MacroIntent

    /** Draft a tool proposal for [goal]; approval is a separate step. */
    data class ProposeTool(val goal: String) : MacroIntent
    data object ApproveProposal : MacroIntent
    data object RejectProposal : MacroIntent
    data object ListProposals : MacroIntent

    data class RenameAssistant(val name: String) : MacroIntent
    data object ResetAssistantName : MacroIntent
    data object AssistantNameQuery : MacroIntent

    data object NotMacro : MacroIntent
}

object MacroParser {

    private val LEADING_FILLER = setOf(
        "please", "zara", "hey", "ok", "okay", "iris", "aura",
    )

    // "subah wala routine banao: <steps>" / "routine banao subah naam se: …"
    private val CREATE_NAMED = Regex(
        """^(.{2,40}?)\s+(?:wala|wali|naam ka|naam ki)?\s*(?:routine|macro)\s+""" +
            """(?:banao|bana do|bana|create karo|create|set karo)\s*(?:jisme|jis mein|usme|us mein|:|-)?\s+(.+)$""",
    )
    private val CREATE_PLAIN = Regex(
        """^(?:ek\s+)?(?:routine|macro)\s+(?:banao|bana do|bana|create karo|create)\s*""" +
            """(?:jiska naam|naam)?\s*(.{0,40}?)\s*(?:ho|hai)?\s*(?:jisme|jis mein|usme|us mein|:|-)\s+(.+)$""",
    )
    private val CREATE_STEPS_ONLY = Regex(
        """^(?:ek\s+)?(?:routine|macro)\s+(?:banao|bana do|bana|create karo|create)\s*[:\-]\s+(.+)$""",
    )

    private val RUN_NAMED = Regex(
        """^(.{2,40}?)\s+(?:wala|wali)?\s*(?:routine|macro)\s+""" +
            """(?:chalao|chala do|start karo|run karo|chalana|shuru karo)$""",
    )
    private val RUN_PREFIX = Regex(
        """^(?:routine|macro)\s+(.{2,40}?)\s+(?:chalao|chala do|start karo|run karo|shuru karo)$""",
    )

    private val DELETE_NAMED = Regex(
        """^(.{2,40}?)\s+(?:wala|wali)?\s*(?:routine|macro)\s+""" +
            """(?:delete karo|delete kar do|hata do|hatao|mita do|remove karo)$""",
    )
    private val DELETE_PREFIX = Regex(
        """^(?:routine|macro)\s+(.{2,40}?)\s+(?:delete karo|delete kar do|hata do|hatao|mita do|remove karo)$""",
    )

    private val LIST_PHRASES = setOf(
        "mere routines batao", "mere routine batao", "routines batao",
        "routine list batao", "routines dikhao", "mere macros batao",
        "macros batao", "kaunse routines hain", "kitne routines hain",
        "list routines", "show routines", "my routines",
    )

    // "ek naya tool banao jo …" / "tool likho jo …" / "khud tool banao …"
    private val PROPOSE = Regex(
        """^(?:ek\s+)?(?:naya\s+)?(?:tool|workflow)\s+""" +
            """(?:banao|bana do|likho|likh do|create karo|design karo)\s+""" +
            """(?:jo|jisme|jis mein|:|-)?\s*(.+)$""",
    )
    private val PROPOSE_SELF = Regex(
        """^(?:khud|apne aap)\s+(?:ek\s+)?(?:naya\s+)?(?:tool|workflow)\s+""" +
            """(?:banao|bana do|likho|likh do)\s+(?:jo|jisme|jis mein|:|-)?\s*(.+)$""",
    )

    private val APPROVE_PHRASES = setOf(
        "prastaav approve karo", "prastav approve karo", "proposal approve karo",
        "tool approve karo", "prastaav manzoor hai", "proposal manzoor hai",
        "approve karo", "manzoor hai", "approve kar do",
    )
    private val REJECT_PHRASES = setOf(
        "prastaav reject karo", "prastav reject karo", "proposal reject karo",
        "tool reject karo", "prastaav mana karo", "proposal cancel karo",
        "reject karo", "reject kar do",
    )
    private val LIST_PROPOSALS = setOf(
        "prastaav batao", "prastav batao", "proposals batao",
        "pending prastaav batao", "tool prastaav batao",
    )

    // "tumhara naam zoya rakho" / "apna naam zoya kar lo" / "naam badal kar zoya kar do"
    private val RENAME = Regex(
        """^(?:tumhara|apna|tum|assistant ka)?\s*naam\s+(?:badal kar|badalkar)?\s*""" +
            """([a-z][a-z '\-]{1,23}?)\s+(?:rakho|rakh lo|kar do|kar lo|karo|set karo)$""",
    )
    private val RENAME_EN = Regex(
        """^(?:rename yourself to|change your name to|your name is now|call yourself)\s+""" +
            """([a-z][a-z '\-]{1,23})$""",
    )
    private val RESET_NAME = setOf(
        "naam wapas iris kar do", "apna naam iris kar lo",
        "tumhara naam iris rakho", "naam reset karo",
    )
    private val NAME_QUERY = setOf(
        "tumhara naam kya hai", "tumhara naam kya", "apna naam batao",
        "tum kaun ho", "what is your name", "your name",
    )

    fun parse(utterance: String): MacroIntent {
        val cleaned = HindiTextNormalizer.toRoman(normalize(utterance))
        if (cleaned.isBlank()) return MacroIntent.NotMacro
        val words = cleaned.split(' ').toMutableList()
        while (words.isNotEmpty() && words.first() in LEADING_FILLER) {
            words.removeAt(0)
        }
        val text = words.joinToString(" ")
        if (text.isBlank()) return MacroIntent.NotMacro

        // Exact-phrase intents first: they must never be swallowed by the
        // looser named patterns below ("approve karo" is not a macro name).
        when (text) {
            in LIST_PHRASES -> return MacroIntent.ListMacros
            in APPROVE_PHRASES -> return MacroIntent.ApproveProposal
            in REJECT_PHRASES -> return MacroIntent.RejectProposal
            in LIST_PROPOSALS -> return MacroIntent.ListProposals
            in RESET_NAME -> return MacroIntent.ResetAssistantName
            in NAME_QUERY -> return MacroIntent.AssistantNameQuery
        }

        RENAME_EN.matchEntire(text)?.let {
            return MacroIntent.RenameAssistant(it.groupValues[1].trim())
        }
        RENAME.matchEntire(text)?.let {
            val name = it.groupValues[1].trim()
            // "naam kya hai" is a question, handled above; a verb here
            // means the pattern caught a sentence, not a name.
            // Negation guard: "naam zoya mat rakho" captures "zoya mat" —
            // that is a refusal, not a name.
            val nameWords = name.split(' ').toSet()
            if (name !in setOf("kya", "batao", "badlo") &&
                nameWords.none { it in setOf("mat", "nahi", "never", "dont", "don't") }
            ) {
                return MacroIntent.RenameAssistant(name)
            }
        }

        PROPOSE_SELF.matchEntire(text)?.let {
            return MacroIntent.ProposeTool(it.groupValues[1].trim())
        }
        // Tool proposals before macro-create: "tool banao" is not a routine
        // the user wants saved yet — it goes through the approval gate.
        if ("tool" in text || "workflow" in text) {
            PROPOSE.matchEntire(text)?.let {
                return MacroIntent.ProposeTool(it.groupValues[1].trim())
            }
        }

        CREATE_NAMED.matchEntire(text)?.let { m ->
            val name = cleanMacroName(m.groupValues[1])
            val steps = m.groupValues[2].trim()
            if (steps.length >= 3) return MacroIntent.CreateMacro(name, steps)
        }
        CREATE_PLAIN.matchEntire(text)?.let { m ->
            val name = cleanMacroName(m.groupValues[1])
            val steps = m.groupValues[2].trim()
            if (steps.length >= 3) return MacroIntent.CreateMacro(name, steps)
        }
        CREATE_STEPS_ONLY.matchEntire(text)?.let { m ->
            val steps = m.groupValues[1].trim()
            if (steps.length >= 3) return MacroIntent.CreateMacro(null, steps)
        }

        DELETE_NAMED.matchEntire(text)?.let {
            cleanMacroName(it.groupValues[1])?.let { name ->
                return MacroIntent.DeleteMacro(name)
            }
        }
        DELETE_PREFIX.matchEntire(text)?.let {
            cleanMacroName(it.groupValues[1])?.let { name ->
                return MacroIntent.DeleteMacro(name)
            }
        }
        RUN_NAMED.matchEntire(text)?.let {
            cleanMacroName(it.groupValues[1])?.let { name ->
                return MacroIntent.RunMacro(name)
            }
        }
        RUN_PREFIX.matchEntire(text)?.let {
            cleanMacroName(it.groupValues[1])?.let { name ->
                return MacroIntent.RunMacro(name)
            }
        }
        return MacroIntent.NotMacro
    }

    /** "subah wala" / "mera subah" → "subah"; null when nothing usable. */
    fun cleanMacroName(raw: String?): String? {
        val cleaned = raw?.trim()
            ?.removePrefix("mera ")?.removePrefix("meri ")?.removePrefix("my ")
            ?.removeSuffix(" wala")?.removeSuffix(" wali")
            ?.trim()
            ?.ifBlank { null }
            ?: return null
        if (cleaned in setOf("ek", "routine", "macro", "naya", "koi")) return null
        // "subah mat routine chalao"-style negations are refusals, not names.
        if (cleaned.split(' ').any { it in setOf("mat", "nahi", "never") }) return null
        return cleaned
    }

    private fun normalize(utterance: String): String =
        utterance.lowercase()
            .replace(Regex("""[.!?]+$"""), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
