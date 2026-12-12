package com.aura.aura_ui.intelligence

/**
 * Natural-language routine builder: "subah 7 baje weather batao aur
 * playlist chalao" → a 07:00 daily routine with a weather step and a music
 * step. Hindi / Hinglish / English, deterministic, conservative — a step
 * it cannot classify stays a plain command for the existing command/agent
 * lane, and consequential steps (send/post/delete/pay) are flagged so the
 * runner never fires them unattended.
 */
object RoutineParser {

    data class ParsedRoutine(
        val name: String,
        val steps: List<RoutineStep>,
        val hour: Int,
        val minute: Int,
        val repeatDaily: Boolean,
    )

    private val TIME_WITH_MINUTES = Regex("""(\d{1,2})[:.](\d{2})\s*(am|pm)?""")
    private val TIME_BAJE = Regex("""(\d{1,2})\s*(?:baje|bajey|o'clock|oclock)\s*(am|pm)?""")
    private val TIME_AT = Regex("""(?:at|subah|morning|shaam|evening|raat|night|dopahar|afternoon)\s+(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""")

    private val STEP_SPLIT = Regex("""\s*(?:,|;|\baur\b|\band\b|\bphir\b|\bthen\b|\buske baad\b)\s*""")

    private val CONSEQUENTIAL = listOf(
        "message bhejo", "message bhej", "send", "bhejo", "bhej do", "post karo",
        "post kar", "delete", "hata do", "payment", "pay karo", "paise bhejo",
        "order karo", "book karo", "whatsapp par", "whatsapp pe",
    )

    fun parse(text: String): ParsedRoutine? {
        val clean = text.trim().replace(Regex("\\s+"), " ")
        if (clean.isBlank()) return null
        val lower = clean.lowercase()

        val (hour, minute) = extractTime(lower) ?: (-1 to 0)
        val repeatDaily = listOf("har roz", "roz", "daily", "every day", "har din")
            .any { it in lower }

        val withoutTime = stripTimePhrase(clean)
        val segments = withoutTime.split(STEP_SPLIT)
            .map { it.trim().trim('.', ' ') }
            .filter { it.length >= 3 }
            .filterNot { segment ->
                // Leftover schedule fragments are not steps.
                val s = segment.lowercase()
                s in setOf("har roz", "roz", "daily", "every day", "har din") ||
                    TIME_BAJE.containsMatchIn(s) && s.length < 14
            }
        if (segments.isEmpty()) return null

        val steps = segments.map { segment ->
            RoutineStep(
                text = segment.replaceFirstChar { it.uppercase() },
                kind = classify(segment).name,
                consequential = isConsequential(segment),
            )
        }
        return ParsedRoutine(
            name = defaultName(steps, hour),
            steps = steps,
            hour = hour,
            minute = minute,
            repeatDaily = repeatDaily || hour >= 0,
        )
    }

    fun classify(segment: String): RoutineStepKind {
        val s = segment.lowercase()
        return when {
            listOf("weather", "mausam", "temperature", "barish").any { it in s } ->
                RoutineStepKind.WEATHER
            listOf("playlist", "gaana", "gana", "music", "song", "spotify").any { it in s } ->
                RoutineStepKind.MUSIC
            listOf("briefing", "din ka plan", "aaj ka plan", "reminders batao", "schedule batao")
                .any { it in s } -> RoutineStepKind.BRIEFING
            listOf("remind", "yaad dila").any { it in s } -> RoutineStepKind.REMINDER
            isConsequential(s) -> RoutineStepKind.MESSAGE
            "search" in s || "khojo" in s || "dhundo" in s -> RoutineStepKind.SEARCH
            listOf("kholo", "open", "chalao", "start karo").any { it in s } ->
                RoutineStepKind.OPEN_APP
            else -> RoutineStepKind.COMMAND
        }
    }

    fun isConsequential(segment: String): Boolean {
        val s = segment.lowercase()
        return CONSEQUENTIAL.any { it in s }
    }

    /** (hour24, minute) or null when no usable time is named. */
    fun extractTime(lowerText: String): Pair<Int, Int>? {
        val periodHint = when {
            listOf("subah", "morning", "savere").any { it in lowerText } -> "am"
            listOf("shaam", "evening", "raat", "night", "dopahar", "afternoon")
                .any { it in lowerText } -> "pm"
            else -> null
        }
        TIME_WITH_MINUTES.find(lowerText)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@let
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            return to24Hour(hour, match.groupValues[3].ifBlank { periodHint }) to minute
        }
        TIME_BAJE.find(lowerText)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@let
            return to24Hour(hour, match.groupValues[2].ifBlank { periodHint }) to 0
        }
        TIME_AT.find(lowerText)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@let
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            return to24Hour(hour, match.groupValues[3].ifBlank { periodHint }) to minute
        }
        return null
    }

    private fun to24Hour(hour: Int, period: String?): Int = when {
        hour !in 1..12 -> hour.coerceIn(0, 23)
        period == "pm" && hour != 12 -> hour + 12
        period == "am" && hour == 12 -> 0
        else -> hour
    }

    private fun stripTimePhrase(text: String): String {
        var result = text
        // "subah 7 baje", "raat 10:30 baje", "at 7 pm", "har roz subah 7 baje" …
        // Only phrases that clearly carry a time are stripped; a bare number
        // inside a step ("2 ghante padho") must survive.
        result = result.replace(
            Regex(
                """(?i)\b(subah|morning|shaam|evening|raat|night|dopahar|afternoon|at)\s+\d{1,2}(?::\d{2})?\s*(baje|bajey|am|pm|o'clock)?\b""",
            ),
            " ",
        )
        result = result.replace(
            Regex("""(?i)\b\d{1,2}(?::\d{2})?\s*(baje|bajey|am|pm|o'clock)\b"""),
            " ",
        )
        result = result.replace(Regex("""(?i)\b\d{1,2}:\d{2}\b"""), " ")
        result = result.replace(Regex("""(?i)\b(har roz|every day|har din)\b"""), " ")
        return result.replace(Regex("\\s+"), " ").trim(' ', ',', '.')
    }

    private fun defaultName(steps: List<RoutineStep>, hour: Int): String = when {
        hour in 4..10 -> "Morning routine"
        hour in 11..16 -> "Day routine"
        hour in 17..20 -> "Evening routine"
        hour >= 21 || hour in 0..3 -> "Night routine"
        steps.isNotEmpty() -> steps.first().text.take(32)
        else -> "Routine"
    }

    /** Built-in templates. Steps are plain commands; nothing runs until saved + enabled. */
    fun templates(): List<SmartRoutine> = listOf(
        SmartRoutine(
            id = "template-morning",
            name = "Morning",
            steps = listOf(
                RoutineStep("Weather batao", RoutineStepKind.WEATHER.name),
                RoutineStep("Aaj ke reminders batao", RoutineStepKind.BRIEFING.name),
                RoutineStep("Playlist chalao", RoutineStepKind.MUSIC.name),
            ),
            hour = 7, minute = 0, template = "morning",
        ),
        SmartRoutine(
            id = "template-study",
            name = "Study",
            steps = listOf(
                RoutineStep("Quick Notes kholo", RoutineStepKind.OPEN_APP.name),
                RoutineStep("Study reminder set karo", RoutineStepKind.REMINDER.name),
            ),
            hour = 17, minute = 0, template = "study",
        ),
        SmartRoutine(
            id = "template-work",
            name = "Work",
            steps = listOf(
                RoutineStep("Aaj ka plan batao", RoutineStepKind.BRIEFING.name),
                RoutineStep("Calendar kholo", RoutineStepKind.OPEN_APP.name),
            ),
            hour = 9, minute = 0, template = "work",
        ),
        SmartRoutine(
            id = "template-night",
            name = "Night",
            steps = listOf(
                RoutineStep("Kal ke reminders batao", RoutineStepKind.BRIEFING.name),
                RoutineStep("Screen lock karo", RoutineStepKind.COMMAND.name),
            ),
            hour = 22, minute = 30, template = "night",
        ),
    )
}
