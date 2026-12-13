package com.aura.mcp.lan

import java.security.MessageDigest

/**
 * The pairing PIN shown in MCP Center, with single use, expiry, and a lockout against guessing.
 *
 * - Contract: thread-safe. A correct PIN is accepted once, then replaced, so a PIN seen over
 *   someone's shoulder is useless after the pairing it was meant for. [MAX_FAILURES] wrong PINs
 *   in a row replace the PIN and refuse every PIN for a lockout that doubles each time (from
 *   [BASE_LOCK_MS] up to [MAX_LOCK_MS]). A correct PIN resets the doubling.
 * - Expiry (v19): a PIN also dies [PIN_TTL_MS] after it was issued, used or not. Before this a
 *   PIN shown once stayed valid until a pairing, a lockout, or a manual "New Code" — a code
 *   glimpsed (or photographed) in MCP Center could be replayed hours later from the same Wi-Fi
 *   and would still pop the approval dialog. Expiry is lazy: the first [pin] read or [tryPin]
 *   after the deadline replaces the PIN and fires [onPinChanged], so the screen always shows a
 *   live code and an expired candidate is simply a wrong PIN. Expiry deliberately does NOT
 *   reset the failure counter, the lockout level, or a running lockout — same rule as [rotate]:
 *   waiting for a fresh PIN must never buy fresh guesses.
 * - [onPinChanged] fires after every replacement so the UI can show the new PIN. It runs on the
 *   caller's thread, outside the lock.
 * - Why a lockout and not just a long PIN: the user reads the PIN off the phone and types it on
 *   the PC, so 6 digits is the practical length. Guessing is slowed to a few tries per minute,
 *   and a correct guess still only reaches the approval dialog, where the user must also see
 *   matching verification codes.
 */
class PinGate(
    private val newPin: () -> String,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    sealed interface Result {
        data object Accepted : Result
        data class Wrong(val triesLeft: Int) : Result
        data class Locked(val retryAfterMs: Long) : Result
    }

    @Volatile var onPinChanged: ((String) -> Unit)? = null

    private val lock = Any()
    private var current: String = newPin()
    private var issuedAt: Long = clock()
    private var failures = 0
    private var lockLevel = 0
    private var lockedUntil = 0L

    /**
     * The live PIN. Reading it after [PIN_TTL_MS] replaces it first (and fires [onPinChanged]
     * outside the lock), so a status publish can never hand the UI a dead code.
     */
    val pin: String
        get() {
            val (value, changed) = synchronized(lock) {
                val now = clock()
                val replaced = expireLocked(now) != null
                current to if (replaced) current else null
            }
            changed?.let { onPinChanged?.invoke(it) }
            return value
        }

    /** Checks [candidate]. See the class contract for what each [Result] means. */
    fun tryPin(candidate: String): Result {
        val result: Result
        var changed: String? = null
        synchronized(lock) {
            val now = clock()
            if (now < lockedUntil) return Result.Locked(lockedUntil - now)
            val expired = expireLocked(now)
            if (expired != null) changed = current
            if (MessageDigest.isEqual(candidate.toByteArray(), current.toByteArray())) {
                failures = 0
                lockLevel = 0
                replaceLocked(now)
                result = Result.Accepted
                changed = current
            } else if (expired != null && candidate == expired) {
                // The code the user read off the screen, typed a moment too late. It is dead,
                // but it was not a guess — refusing it must not spend one of their tries or
                // feed the lockout. The replacement PIN is already on its way to the screen
                // via onPinChanged; the caller tells them to check the phone.
                result = Result.Wrong(MAX_FAILURES - failures)
            } else if (++failures >= MAX_FAILURES) {
                failures = 0
                lockLevel++
                val lockMs = (BASE_LOCK_MS shl (lockLevel - 1).coerceAtMost(10)).coerceAtMost(MAX_LOCK_MS)
                lockedUntil = now + lockMs
                replaceLocked(now)
                result = Result.Locked(lockMs)
                changed = current
            } else {
                result = Result.Wrong(MAX_FAILURES - failures)
            }
        }
        changed?.let { onPinChanged?.invoke(it) }
        return result
    }

    /**
     * Replaces the current PIN on the user's request (MCP Center "New Code") and returns it.
     *
     * - Contract: the old PIN stops working immediately. The failure counter, the lockout
     *   level and any running lockout are deliberately NOT reset — rotating must never be a
     *   way to buy fresh guesses, or an attacker who can tap the button (or race the user)
     *   could bypass the lockout. [onPinChanged] fires outside the lock, as in [tryPin].
     */
    fun rotate(): String {
        val changed = synchronized(lock) {
            replaceLocked(clock())
            current
        }
        onPinChanged?.invoke(changed)
        return changed
    }

    /** Caller must hold [lock]. Issues a fresh PIN stamped [now]. */
    private fun replaceLocked(now: Long) {
        current = newPin()
        issuedAt = now
    }

    /**
     * Caller must hold [lock]. Replaces the PIN if it is older than [PIN_TTL_MS] and returns the
     * expired one, or null when the current PIN is still live. A clock that moved backwards
     * (negative age) never expires the PIN early. Failure and lockout state are untouched on
     * purpose — see the class contract.
     */
    private fun expireLocked(now: Long): String? {
        if (now - issuedAt < PIN_TTL_MS) return null
        val old = current
        replaceLocked(now)
        return old
    }

    companion object {
        const val MAX_FAILURES = 5
        const val BASE_LOCK_MS = 60_000L
        const val MAX_LOCK_MS = 15 * 60_000L

        /**
         * How long an issued PIN stays valid: long enough to read it off the phone and type it
         * on a PC without rushing, short enough that a glimpsed code is dead the same sitting.
         */
        const val PIN_TTL_MS = 10 * 60_000L
    }
}
