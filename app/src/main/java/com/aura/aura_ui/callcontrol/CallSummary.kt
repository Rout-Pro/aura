package com.aura.aura_ui.callcontrol

// ============================================================================
// CALL ANNOUNCEMENTS + SUMMARY (Call Control, v18) — pure text builders.
//
// Privacy rules baked in here (unit-tested):
//   * A caller NAME is spoken only when contacts permission found one.
//   * A raw NUMBER is spoken only when the user explicitly turned on
//     "speak unknown numbers" — default OFF, so a ringing phone in a room
//     full of people never announces a private number.
//   * Summaries use only real observed state (who, answered or not, how
//     long). Nothing is invented; a call that never connected is never
//     described as a conversation.
//   * There is no call recording anywhere in Call Control.
// ============================================================================

object CallAnnouncements {

    /** "Boss, Rahul ka call aa raha hai." — spoken when the phone rings. */
    fun incoming(name: String?, number: String?, speakUnknownNumber: Boolean): String {
        val cleanName = name?.trim().orEmpty()
        if (cleanName.isNotEmpty()) return "Boss, $cleanName ka call aa raha hai."
        val cleanNumber = number?.trim().orEmpty()
        if (cleanNumber.isEmpty()) {
            return "Boss, ek call aa raha hai — number nahi dikh raha."
        }
        return if (speakUnknownNumber) {
            "Boss, unknown number se call aa raha hai: ${spacedDigits(cleanNumber)}."
        } else {
            "Boss, unknown number se call aa raha hai."
        }
    }

    /** Short post-call summary from observed state only. */
    fun summary(
        name: String?,
        number: String?,
        speakUnknownNumber: Boolean,
        answered: Boolean,
        durationSeconds: Long,
    ): String {
        val who = who(name, number, speakUnknownNumber)
        return if (answered) {
            "Call khatm. $who se ${formatDuration(durationSeconds)} baat hui."
        } else {
            "$who ka call utha nahi — miss ya cut ho gaya."
        }
    }

    private fun who(name: String?, number: String?, speakUnknownNumber: Boolean): String {
        val cleanName = name?.trim().orEmpty()
        if (cleanName.isNotEmpty()) return cleanName
        val cleanNumber = number?.trim().orEmpty()
        return when {
            cleanNumber.isEmpty() -> "Unknown caller"
            speakUnknownNumber -> spacedDigits(cleanNumber)
            else -> "Unknown number"
        }
    }

    /** "98765" → "9 8 7 6 5" so TTS reads digits, not a huge number. */
    fun spacedDigits(number: String): String =
        number.filter { it.isDigit() || it == '+' }
            .map { if (it == '+') "plus" else it.toString() }
            .joinToString(" ")

    /** Hinglish duration: "45 second", "2 minute 10 second", "1 ghanta 5 minute". */
    fun formatDuration(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        val hours = s / 3600
        val minutes = (s % 3600) / 60
        val seconds = s % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours ghanta $minutes minute"
            hours > 0 -> "$hours ghanta"
            minutes > 0 && seconds > 0 -> "$minutes minute $seconds second"
            minutes > 0 -> "$minutes minute"
            else -> "$seconds second"
        }
    }
}

/**
 * Tracks one call's observed lifecycle (ringing → answered → ended) from
 * phone-state broadcasts. Pure state machine — the receiver feeds it real
 * events with real timestamps; duplicate broadcasts are ignored.
 */
class CallTracker {

    data class FinishedCall(
        val name: String?,
        val number: String?,
        val answered: Boolean,
        val durationSeconds: Long,
        /** True when this was an incoming call (vs an outgoing one). */
        val incoming: Boolean,
    )

    private var ringingNumber: String? = null
    private var ringingName: String? = null
    private var ringingSinceMs: Long = 0L
    private var answeredAtMs: Long = 0L
    private var inCall: Boolean = false
    private var lastEvent: String = ""
    private var lastEventAtMs: Long = 0L

    val isRinging: Boolean get() = ringingSinceMs > 0L && !inCall
    val isInCall: Boolean get() = inCall

    /** Returns true when this ringing event is new (announce it). */
    @Synchronized
    fun onRinging(number: String?, name: String?, nowMs: Long): Boolean {
        if (isDuplicate("RINGING", nowMs)) return false
        // Call waiting: a second RINGING while a call is ongoing must not
        // clobber the ongoing call's identity/duration (it reset inCall
        // and answeredAt, so the summary lied about both calls).
        if (inCall) return false
        ringingNumber = number
        ringingName = name
        ringingSinceMs = nowMs
        answeredAtMs = 0L
        inCall = false
        return true
    }

    @Synchronized
    fun onOffHook(nowMs: Long) {
        if (isDuplicate("OFFHOOK", nowMs)) return
        if (!inCall) {
            inCall = true
            answeredAtMs = nowMs
        }
    }

    /** Ends the tracked call; null when nothing was being tracked. */
    @Synchronized
    fun onIdle(nowMs: Long): FinishedCall? {
        if (isDuplicate("IDLE", nowMs)) return null
        val wasRinging = ringingSinceMs > 0L
        val wasInCall = inCall
        if (!wasRinging && !wasInCall) return null
        val finished = FinishedCall(
            name = ringingName,
            number = ringingNumber,
            answered = wasInCall,
            durationSeconds = if (wasInCall && answeredAtMs > 0L) {
                ((nowMs - answeredAtMs) / 1000).coerceAtLeast(0)
            } else {
                0L
            },
            incoming = wasRinging,
        )
        ringingNumber = null
        ringingName = null
        ringingSinceMs = 0L
        answeredAtMs = 0L
        inCall = false
        return finished
    }

    private fun isDuplicate(event: String, nowMs: Long): Boolean {
        val duplicate = event == lastEvent && nowMs - lastEventAtMs < 2_000L
        if (!duplicate) {
            lastEvent = event
            lastEventAtMs = nowMs
        }
        return duplicate
    }
}
