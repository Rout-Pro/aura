package com.aura.aura_ui.livevision

/**
 * Game Hindi Dub — the pure decision layer (Iris v19, TEAM H).
 *
 * The existing Screen Commentary loop, in Hindi dubbing andaaz: Iris
 * watches the game screen and keeps talking like a Hindi commentator.
 * The honesty rules do not change with the andaaz:
 *  - She says only what the screen actually showed (new headline, new
 *    text/OCR, a score/health number that is really on screen). She
 *    never invents a kill, a win, or an event she did not see.
 *  - Filler lines exist so a quiet stretch does not feel dead, but they
 *    are generic encouragement that claims nothing about the game, and
 *    they are rate-limited harder than real lines.
 *  - Banking/restricted screens stop the session and password screens
 *    pause it — enforced by the controller from Screen Vision results,
 *    exactly as in standard commentary.
 *  - Battery/session limits are TIGHTER than standard commentary
 *    because dubbing looks at the screen more often: 20 minutes max,
 *    stop at 20% battery when not charging. Stated to the user upfront.
 */
object GameDubPolicy {

    /** Tree look cadence in dub mode (standard commentary: 4 s). */
    const val TREE_INTERVAL_MS = 3_000L

    /** Screenshot+OCR cadence ceiling on thin-tree (game) screens. */
    const val VISION_INTERVAL_MS = 15_000L

    /** Minimum gap between dub lines — lively, not talking over herself. */
    const val MIN_SPEAK_GAP_MS = 6_000L

    /** Filler only after this much silence, and at most this often. */
    const val FILLER_AFTER_MS = 35_000L

    /** Hard session cap — dubbing never runs forever on its own. */
    const val MAX_SESSION_MS = 20 * 60_000L

    /** At or below this battery percent (and not charging) dubbing stops. */
    const val LOW_BATTERY_PCT = 20

    /** Numbers on screen that read like score/health/timer, when present. */
    private val NUMBER_LABEL = Regex(
        "(?i)\\b(score|points?|health|hp|level|wave|round|coins?|kills?|time)\\b" +
            "[^0-9]{0,12}([0-9][0-9,]{0,9})",
    )

    private val OPENERS = listOf(
        "Chalo bhai, khel shuru!",
        "Kya baat hai, maidan garam hai!",
        "Doston, nazar screen par rakho!",
    )

    private val REACTIONS = listOf(
        "Kya move tha ye!",
        "Arey wah, ye to kamaal ho gaya!",
        "Dekha aapne? Khel palat raha hai!",
        "Full josh mein hai khiladi!",
    )

    /** Generic filler: claims nothing about the game, by design. */
    private val FILLERS = listOf(
        "Khel jaari hai doston, nazar banaye rakho.",
        "Abhi mahaul shaant hai, lekin kuch bhi ho sakta hai.",
        "Khiladi soch samajh kar aage badh raha hai.",
    )

    /**
     * The dub line for [curr] given [prev], or null when nothing worth
     * saying changed. [lineCount] rotates the andaaz deterministically
     * so tests (and the user) get variety without randomness.
     * A password screen yields null always.
     */
    fun lineFor(
        prev: CommentaryPolicy.Snapshot?,
        curr: CommentaryPolicy.Snapshot,
        lineCount: Int,
    ): String? {
        if (curr.passwordFieldPresent) return null
        val where = curr.appLabel?.takeIf { it.isNotBlank() }
            ?: curr.packageName.takeIf { it.isNotBlank() }
        val numbers = numbersOnScreen(curr)

        if (prev == null) {
            return buildString {
                append(OPENERS[lineCount.mod(OPENERS.size)])
                append(' ')
                append(
                    if (where != null) "$where mein khel chal raha hai. "
                    else "Screen par khel chal raha hai. ",
                )
                curr.headline?.let { append("\"$it\" dikh raha hai. ") }
                if (numbers.isNotEmpty()) append(numbersLine(numbers))
                else if (curr.thinTree) {
                    append("Text kam hai, lekin khel ka mahaul saaf dikh raha hai.")
                }
            }.trim()
        }
        if (curr.signature == prev.signature && curr.ocrTexts == prev.ocrTexts) return null

        if (curr.packageName != prev.packageName) {
            return buildString {
                append(if (where != null) "Ab $where khul gaya hai! " else "Screen badal gayi! ")
                curr.headline?.let { append("\"$it\" aa gaya hai.") }
            }.trim()
        }

        val prevNumbers = numbersOnScreen(prev)
        val changedNumbers = numbers.filter { (label, value) ->
            prevNumbers[label] != value
        }
        if (changedNumbers.isNotEmpty()) {
            return REACTIONS[lineCount.mod(REACTIONS.size)] + " " +
                numbersLine(changedNumbers)
        }
        if (curr.headline != null && curr.headline != prev.headline) {
            return REACTIONS[lineCount.mod(REACTIONS.size)] +
                " \"${curr.headline}\" aa gaya hai screen par!"
        }
        val fresh = freshTexts(prev, curr)
        if (fresh.isNotEmpty()) {
            return "Screen par naya dikha: " +
                fresh.take(2).joinToString("; ") { "\"$it\"" } + "!"
        }
        return null
    }

    /**
     * A filler line when the screen has been quiet, or null. Filler is
     * generic encouragement only — it must never sound like an event.
     */
    fun fillerLine(
        nowMs: Long,
        lastSpokenAtMs: Long,
        lineCount: Int,
    ): String? {
        if (lastSpokenAtMs == 0L) return null
        if (nowMs - lastSpokenAtMs < FILLER_AFTER_MS) return null
        return FILLERS[lineCount.mod(FILLERS.size)]
    }

    /** label → value for score-like numbers actually present on screen. */
    fun numbersOnScreen(
        snapshot: CommentaryPolicy.Snapshot,
    ): Map<String, String> {
        val found = linkedMapOf<String, String>()
        val haystacks = snapshot.texts + snapshot.ocrTexts +
            listOfNotNull(snapshot.headline)
        for (text in haystacks) {
            for (match in NUMBER_LABEL.findAll(text)) {
                val label = match.groupValues[1].lowercase()
                found.putIfAbsent(label, match.groupValues[2])
            }
        }
        return found
    }

    private fun numbersLine(numbers: Map<String, String>): String =
        numbers.entries.take(3).joinToString(", ") { (label, value) ->
            "${label.replaceFirstChar { it.uppercase() }} $value"
        } + " ho gaya hai!"

    private fun freshTexts(
        prev: CommentaryPolicy.Snapshot,
        curr: CommentaryPolicy.Snapshot,
    ): List<String> {
        val known = (prev.texts + prev.ocrTexts + listOfNotNull(prev.headline))
            .map { it.trim().lowercase() }.toSet()
        return (curr.texts + curr.ocrTexts)
            .map { it.trim() }
            .filter { it.length >= 3 && it != curr.headline }
            .filter { it.lowercase() !in known }
            .distinctBy { it.lowercase() }
    }

    /** Spoken once when dubbing starts — limits stated upfront, honestly. */
    const val START_LINE =
        "Game Hindi dubbing chalu! Screen dekhkar Hindi mein bolti " +
            "rahungi. Band karna ho to bolo \"commentary band karo\" ya Live " +
            "Vision mein Stop dabao. Banking screen par khud band, password " +
            "screen par chup ho jaungi. Battery bachane ke liye 20 minute " +
            "ya 20% battery par khud ruk jaungi."

    /** Honest ducking note: Android lets Iris ask, the game decides. */
    const val DUCK_NOTE =
        "Game ki awaaz halki karne ke liye Android se kaha hai — kuch " +
            "games maan lete hain, kuch nahi. Agar awaaz halki na ho to " +
            "game ki apni setting se kam kar lena."
}
