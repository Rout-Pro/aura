package com.aura.aura_ui.livevision

/**
 * Screen Commentary — the pure decision layer (Iris v18).
 *
 * The user says "commentary chalu karo" and Iris narrates what is happening
 * on screen (game / video / app) until told to stop. The looking itself is
 * the existing Screen Vision System (tree first, one on-demand screenshot
 * only when the tree is too thin, restricted/banking/password screens shut
 * by [com.aura.aura_ui.accessibility.ScreenVisionPolicy]). This object owns
 * the commentary-specific judgement so it unit-tests on the JVM:
 *
 *  - WHEN to look: a cheap tree look every few seconds; a screenshot+OCR
 *    look at most every [VISION_INTERVAL_MS] and only when the last tree
 *    was thin (game/canvas/video) and Screen Vision is on. Never a stream.
 *  - WHEN to speak: only on a meaningful change (new app, new headline,
 *    genuinely new text), never more often than [MIN_SPEAK_GAP_MS], and
 *    never the contents of a password screen.
 *  - WHEN to stop by itself: session cap, low battery (not charging),
 *    screen off. A banking/restricted screen stops commentary outright —
 *    the controller enforces that from the Screen Vision result; this
 *    layer never asks for its contents in the first place.
 */
object CommentaryPolicy {

    /** Cheap accessibility-tree look cadence. */
    const val TREE_INTERVAL_MS = 4_000L

    /** Screenshot+OCR look cadence ceiling (thin-tree screens only). */
    const val VISION_INTERVAL_MS = 30_000L

    /** Minimum gap between two spoken commentary lines. */
    const val MIN_SPEAK_GAP_MS = 10_000L

    /** Hard session cap — commentary never runs forever on its own. */
    const val MAX_SESSION_MS = 30 * 60_000L

    /** At or below this battery percent (and not charging) commentary stops. */
    const val LOW_BATTERY_PCT = 15

    /** One screen observation, mapped from a Screen Vision description. */
    data class Snapshot(
        val packageName: String,
        val appLabel: String?,
        val headline: String?,
        val texts: List<String>,
        val signature: String,
        val passwordFieldPresent: Boolean,
        val thinTree: Boolean,
        /** On-device OCR lines, when a vision look happened. */
        val ocrTexts: List<String> = emptyList(),
    )

    enum class LookKind { NONE, TREE, VISION }

    sealed interface TickDecision {
        /** Do not look this tick; [reason] is for logs/status, not speech. */
        data class Skip(val reason: String) : TickDecision

        /** Look now, with this sense. */
        data class Look(val kind: LookKind) : TickDecision

        /** Stop the session; [userMessage] is spoken/shown once, honestly. */
        data class Stop(val userMessage: String) : TickDecision
    }

    /**
     * Decide one tick. All times are epoch ms; [batteryPct] < 0 means
     * unknown (never treated as low — unknown is not a reason to stop).
     */
    fun decideTick(
        nowMs: Long,
        startedAtMs: Long,
        lastLookAtMs: Long,
        lastVisionAtMs: Long,
        lastTreeWasThin: Boolean,
        visionEnabled: Boolean,
        batteryPct: Int,
        charging: Boolean,
        screenInteractive: Boolean,
        // Game Hindi Dub (v19) runs tighter limits; defaults keep
        // standard commentary exactly as before.
        maxSessionMs: Long = MAX_SESSION_MS,
        lowBatteryPct: Int = LOW_BATTERY_PCT,
        treeIntervalMs: Long = TREE_INTERVAL_MS,
        visionIntervalMs: Long = VISION_INTERVAL_MS,
    ): TickDecision {
        if (nowMs - startedAtMs >= maxSessionMs) {
            return TickDecision.Stop(
                "Commentary kaafi der se chal rahi thi, battery bachane ke liye " +
                    "band kar di. Phir chahiye to bolo \"commentary chalu karo\".",
            )
        }
        if (!screenInteractive) {
            return TickDecision.Stop(
                "Screen band ho gayi, isliye commentary bhi band kar di.",
            )
        }
        if (batteryPct in 0..lowBatteryPct && !charging) {
            return TickDecision.Stop(
                "Battery $batteryPct% hi bachi hai, isliye commentary band kar di " +
                    "taaki phone chalta rahe. Charger lagakar phir chalu kar sakte ho.",
            )
        }
        if (nowMs - lastLookAtMs < treeIntervalMs) {
            return TickDecision.Skip("tree_interval")
        }
        val visionDue = lastTreeWasThin && visionEnabled &&
            nowMs - lastVisionAtMs >= visionIntervalMs
        return TickDecision.Look(if (visionDue) LookKind.VISION else LookKind.TREE)
    }

    /** May a line be spoken now, or would it talk over the last one? */
    fun canSpeak(
        nowMs: Long,
        lastSpokenAtMs: Long,
        minGapMs: Long = MIN_SPEAK_GAP_MS,
    ): Boolean =
        lastSpokenAtMs == 0L || nowMs - lastSpokenAtMs >= minGapMs

    /**
     * The commentary line for [curr] given [prev], or null when nothing
     * worth saying changed. Says only what the screen showed — new app,
     * new headline, genuinely new text/OCR. A password screen yields null
     * always: its contents are never narrated.
     */
    fun lineFor(prev: Snapshot?, curr: Snapshot): String? {
        if (curr.passwordFieldPresent) return null
        val where = curr.appLabel?.takeIf { it.isNotBlank() }
            ?: curr.packageName.takeIf { it.isNotBlank() }
        if (prev == null) {
            return buildString {
                append(if (where != null) "$where mein ho. " else "Screen dekh rahi hoon. ")
                curr.headline?.let { append("\"$it\" dikh raha hai. ") }
                val reading = curr.texts.filter { it != curr.headline }.take(3)
                if (reading.isNotEmpty()) {
                    append(reading.joinToString("; ") { "\"$it\"" })
                    append('.')
                } else if (curr.thinTree) {
                    append("Yahan text kam hai — game, video ya photo jaisi screen lagti hai.")
                }
            }.trim().ifBlank { null }
        }
        if (curr.signature == prev.signature && curr.ocrTexts == prev.ocrTexts) return null

        if (curr.packageName != prev.packageName) {
            return buildString {
                append(if (where != null) "Ab $where khul gaya. " else "Screen badal gayi. ")
                curr.headline?.let { append("\"$it\" dikh raha hai.") }
            }.trim()
        }
        if (curr.headline != null && curr.headline != prev.headline) {
            val fresh = freshTexts(prev, curr).take(2)
            return buildString {
                append("\"${curr.headline}\" aa gaya.")
                if (fresh.isNotEmpty()) {
                    append(' ')
                    append(fresh.joinToString("; ") { "\"$it\"" })
                    append('.')
                }
            }
        }
        val fresh = freshTexts(prev, curr)
        if (fresh.isNotEmpty()) {
            return "Naya dikha: " + fresh.take(3).joinToString("; ") { "\"$it\"" } + "."
        }
        // Signature moved (scroll, toggle, layout) but nothing readable is
        // new — staying quiet is the commentary, not narrating every pixel.
        return null
    }

    private fun freshTexts(prev: Snapshot, curr: Snapshot): List<String> {
        val known = (prev.texts + prev.ocrTexts + listOfNotNull(prev.headline))
            .map { it.trim().lowercase() }.toSet()
        return (curr.texts + curr.ocrTexts)
            .map { it.trim() }
            .filter { it.length >= 3 && it != curr.headline }
            .filter { it.lowercase() !in known }
            .distinctBy { it.lowercase() }
    }

    /** Spoken once when a password screen appears mid-commentary. */
    const val PASSWORD_PAUSE_LINE =
        "Is screen par password field hai — jab tak ye screen hai, main uski " +
            "commentary nahi karungi. Screen badalte hi phir bolna shuru kar dungi."

    /** Spoken once when a banking/restricted screen stops commentary. */
    const val BLOCKED_STOP_LINE =
        "Ye banking ya restricted app ki screen hai — suraksha ke liye commentary " +
            "band kar di. Is screen ko main nahi dekhti."
}
