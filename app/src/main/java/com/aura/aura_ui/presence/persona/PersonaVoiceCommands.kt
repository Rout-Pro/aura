package com.aura.aura_ui.presence.persona

import android.content.Context
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry

/**
 * Iris v18 — switch conversation style by voice: "Butler mode on karo",
 * "Dark mode on karo", "Dark persona on karo", "Dost mode chalu karo"
 * (Professional / Ruby / Standard work the same way).
 *
 * The Dark collision is handled explicitly: "dark mode" and "dark persona"
 * mean the Dark persona; anything naming the *theme* ("dark theme on karo")
 * is NOT claimed as a persona switch — it gets an honest reply instead,
 * because Iris has no light/dark theme toggle to flip (the app is dark
 * liquid glass by design). A persona name alone never switches anything:
 * "dost ko call karo" must reach the phone lane untouched, so a switch needs
 * a mode/persona word plus an enable word, or a "ban jao" phrasing.
 */
sealed interface PersonaCommand {
    data class Switch(val style: PersonaStyle) : PersonaCommand
    data class Declined(val style: PersonaStyle) : PersonaCommand

    /** "Butler mode band karo" — switch that persona off (back to Standard). */
    data class SwitchOff(val style: PersonaStyle) : PersonaCommand

    /** The user asked for a dark *theme*, not the Dark persona. */
    data object DarkTheme : PersonaCommand
    data object None : PersonaCommand
}

object PersonaVoiceCommands {

    private val NAMES: List<Pair<List<String>, PersonaStyle>> = listOf(
        listOf("butler", "बटलर") to PersonaStyle.BUTLER,
        listOf("dark", "डार्क") to PersonaStyle.DARK,
        listOf("dost", "दोस्त") to PersonaStyle.DOST,
        listOf("ruby", "रूबी", "gf", "girlfriend") to PersonaStyle.GF,
        listOf("professional", "प्रोफेशनल", "boss") to PersonaStyle.PROFESSIONAL,
        listOf("standard", "स्टैंडर्ड") to PersonaStyle.STANDARD,
    )

    private val MODE_WORDS = listOf("mode", "persona", "मोड", "पर्सोना")
    private val ENABLE_WORDS = listOf(
        "on kar", "on kardo", "on karo", "on kar do", "chalu kar", "chaalu kar",
        "laga do", "lagaado", "activate", "switch kar", "turn on", "enable",
        "ऑन कर", "चालू कर",
    )
    private val BECOME_WORDS = listOf(
        "ban jao", "banjao", "ban ja", "ho jao", "बन जाओ", "हो जाओ",
    )
    private val NEGATIONS = listOf(
        "mat karo", "mat karna", "mat lagao", "mat chalu", "chalu mat",
        "nahi karna", "nahi karo", "nahi chahiye", "on mat", "don't",
        "dont", "do not", "never", "मत करो", "ऑन मत",
    )
    private val OFF_WORDS = listOf(
        "band karo", "band kar do", "band kardo", "off karo", "off kar do",
        "turn off", "disable", "बंद करो",
    )
    private val THEME_WORDS = listOf("theme", "थीम")

    /** Pure parse — unit-tested without Android. */
    fun parse(utterance: String): PersonaCommand {
        val n = normalize(utterance)
        if (n.isBlank() || n.split(' ').size > 14) return PersonaCommand.None

        val named = NAMES.firstOrNull { (aliases, _) ->
            aliases.any { alias -> Regex("""(?<![a-z])${Regex.escape(alias)}(?![a-z])""").containsMatchIn(n) }
        } ?: return PersonaCommand.None
        val style = named.second

        // "dark theme" is a display request, never the persona. Checked before
        // the switch so "dark theme mode on karo" cannot hijack the persona.
        if (style == PersonaStyle.DARK && THEME_WORDS.any { it in n }) {
            return PersonaCommand.DarkTheme
        }

        // Word-boundary: "model" must not count as the mode word.
        val hasModeWord = MODE_WORDS.any { word ->
            Regex("""(?<![a-z])${Regex.escape(word)}(?![a-z])""").containsMatchIn(n)
        }
        val wantsEnable = ENABLE_WORDS.any { it in n }
        val wantsBecome = BECOME_WORDS.any { it in n }
        // "Butler ban jao" / "Dost ban jao" need no mode word; "Dark ban jao"
        // does — bare "dark" is too often about the screen.
        val becomeOk = wantsBecome && (style != PersonaStyle.DARK || hasModeWord)
        // Negation first: "butler mode on mat karo" contains no enable word
        // ("on kar" is broken by "mat"), yet it is clearly a decline.
        if (NEGATIONS.any { it in n } && (hasModeWord || becomeOk)) {
            return PersonaCommand.Declined(style)
        }
        // "butler mode band karo" needs the mode word too, so a stray
        // "band karo" near a persona name cannot switch anything off.
        if (hasModeWord && OFF_WORDS.any { it in n }) {
            return PersonaCommand.SwitchOff(style)
        }
        if (!becomeOk && !(hasModeWord && wantsEnable)) return PersonaCommand.None
        return PersonaCommand.Switch(style)
    }

    private fun normalize(utterance: String): String = utterance
        .lowercase()
        .filter { it.isLetterOrDigit() || it.isWhitespace() || it == '\'' }
        .replace(Regex("""\s+"""), " ")
        .trim()

    /** Reply when [goal] is a persona switch, else null (not our command). */
    fun tryHandle(context: Context, goal: String): String? {
        val app = context.applicationContext
        return when (val command = parse(goal)) {
            PersonaCommand.None -> null
            PersonaCommand.DarkTheme -> {
                status("Dark theme is not a setting")
                "Theme wala dark mode Iris mein alag se on/off nahi hota — app pehle se " +
                    "dark liquid glass hai. Agar tum Dark persona chahte ho to bolo " +
                    "\"Dark persona on karo\"."
            }
            is PersonaCommand.Declined -> {
                status("Persona unchanged, as asked")
                "Theek hai, ${PersonaCatalog.displayName(command.style)} on nahi karungi."
            }
            is PersonaCommand.Switch -> switchTo(app, command.style)
            is PersonaCommand.SwitchOff -> switchOff(app, command.style)
        }
    }

    private fun switchTo(context: Context, style: PersonaStyle): String {
        val before = VoicePreferences.personaStyle(context)
        VoicePreferences.setPersonaStyle(context, style)
        val applied = VoicePreferences.personaStyle(context) == style
        val name = PersonaCatalog.displayName(style)
        if (!applied) {
            status("Could not switch persona")
            return "$name on nahi ho paya — Settings → Voice → Conversation mode se try karo."
        }
        status("$name is on")
        val line = when {
            before == style -> "$name pehle se ON hai."
            style == PersonaStyle.BUTLER -> "Butler Mode ON kar diya, Sir. Sab sambhal liya jayega."
            style == PersonaStyle.DARK ->
                "Dark Persona ON kar diya. Ye persona hai, theme nahi badla."
            style == PersonaStyle.DOST -> "Dost Mode ON, bhai! Ab full scene on hai."
            style == PersonaStyle.GF -> "Ruby Mode ON kar diya, Boss — ab main Ruby hoon."
            style == PersonaStyle.PROFESSIONAL -> "Professional Mode ON kar diya, Boss."
            else -> "Standard mode ON kar diya."
        }
        // A running Live session keeps the persona it started with; say so
        // instead of implying the switch already applied to this conversation.
        val liveNote = if (VoiceStatusRegistry.status.value != AuraStatus.Idle) {
            " Chalti hui Live baat-cheet mein purana mode hi rahega — " +
                "naya mode agli baat-cheet se lagu hoga."
        } else {
            ""
        }
        return line + liveNote
    }

    private fun switchOff(context: Context, style: PersonaStyle): String {
        val name = PersonaCatalog.displayName(style)
        val before = VoicePreferences.personaStyle(context)
        if (before != style) {
            status("$name was not on")
            return "$name pehle se OFF hai — abhi ${PersonaCatalog.displayName(before)} chal raha hai."
        }
        VoicePreferences.setPersonaStyle(context, PersonaStyle.STANDARD)
        val applied = VoicePreferences.personaStyle(context) == PersonaStyle.STANDARD
        if (!applied) {
            status("Could not switch persona off")
            return "$name band nahi ho paya — Settings → Voice → Conversation mode se try karo."
        }
        status("$name is off")
        return "$name band kar diya. Ab Standard mode chal raha hai."
    }

    private fun status(text: String) {
        AgentStatusRegistry.setBeat(
            AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.DONE, text),
        )
    }
}
