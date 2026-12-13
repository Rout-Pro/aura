package com.aura.mcp.lan

import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import org.junit.Test

class PinGateTest {

    private var now = 1_000_000L
    private var next = 0
    private val changes = mutableListOf<String>()
    private val gate = PinGate(newPin = { "%06d".format(next++) }, clock = { now })
        .also { g -> g.onPinChanged = { changes += it } }

    @Test fun `a correct PIN is accepted once and then replaced`() {
        assertEquals("000000", gate.pin)
        assertEquals(PinGate.Result.Accepted, gate.tryPin("000000"))
        assertEquals("000001", gate.pin)
        assertEquals(listOf("000001"), changes)
        assertIs<PinGate.Result.Wrong>(gate.tryPin("000000"))
    }

    @Test fun `five wrong PINs lock, rotate, and the lock doubles`() {
        repeat(PinGate.MAX_FAILURES - 1) { assertIs<PinGate.Result.Wrong>(gate.tryPin("999999")) }
        val locked = gate.tryPin("999999")
        assertEquals(PinGate.Result.Locked(PinGate.BASE_LOCK_MS), locked)
        assertNotEquals("000000", gate.pin)

        // Even the right PIN is refused while locked.
        assertIs<PinGate.Result.Locked>(gate.tryPin(gate.pin))

        now += PinGate.BASE_LOCK_MS
        repeat(PinGate.MAX_FAILURES - 1) { gate.tryPin("999999") }
        assertEquals(PinGate.Result.Locked(PinGate.BASE_LOCK_MS * 2), gate.tryPin("999999"))
    }

    @Test fun `lock never exceeds the maximum`() {
        repeat(20) {
            repeat(PinGate.MAX_FAILURES) { gate.tryPin("999999") }
            now += PinGate.MAX_LOCK_MS
        }
        repeat(PinGate.MAX_FAILURES - 1) { gate.tryPin("999999") }
        assertEquals(PinGate.Result.Locked(PinGate.MAX_LOCK_MS), gate.tryPin("999999"))
    }

    @Test fun `rotate replaces the PIN and the old one is rejected`() {
        val old = gate.pin
        val rotated = gate.rotate()
        assertNotEquals(old, rotated)
        assertEquals(rotated, gate.pin)
        assertEquals(listOf(rotated), changes)
        assertIs<PinGate.Result.Wrong>(gate.tryPin(old))
        assertEquals(PinGate.Result.Accepted, gate.tryPin(rotated))
    }

    @Test fun `rotate does not reset the failure counter`() {
        // 4 wrong guesses, then rotate: one more wrong guess must still lock.
        // If rotation reset the counter, it would be a brute-force bypass.
        repeat(PinGate.MAX_FAILURES - 1) { assertIs<PinGate.Result.Wrong>(gate.tryPin("999999")) }
        gate.rotate()
        assertEquals(PinGate.Result.Locked(PinGate.BASE_LOCK_MS), gate.tryPin("999999"))
    }

    @Test fun `rotate does not clear a running lockout or its doubling`() {
        repeat(PinGate.MAX_FAILURES) { gate.tryPin("999999") }
        val rotated = gate.rotate()
        // Still locked, even for the freshly rotated (correct) PIN.
        assertIs<PinGate.Result.Locked>(gate.tryPin(rotated))

        // And the doubling level survived rotation: the next lock is twice as long.
        now += PinGate.BASE_LOCK_MS
        repeat(PinGate.MAX_FAILURES - 1) { gate.tryPin("999999") }
        assertEquals(PinGate.Result.Locked(PinGate.BASE_LOCK_MS * 2), gate.tryPin("999999"))
    }

    @Test fun `a correct PIN resets the doubling`() {
        repeat(PinGate.MAX_FAILURES) { gate.tryPin("999999") }
        now += PinGate.BASE_LOCK_MS
        assertEquals(PinGate.Result.Accepted, gate.tryPin(gate.pin))
        repeat(PinGate.MAX_FAILURES - 1) { gate.tryPin("999999") }
        assertEquals(PinGate.Result.Locked(PinGate.BASE_LOCK_MS), gate.tryPin("999999"))
    }

    @Test fun `a PIN expires after its TTL and reading it issues a fresh one`() {
        val old = gate.pin
        now += PinGate.PIN_TTL_MS - 1
        assertEquals(old, gate.pin, "still live just inside the TTL")
        now += 1
        val fresh = gate.pin
        assertNotEquals(old, fresh)
        assertEquals(listOf(fresh), changes, "expiry must notify so the screen shows the live code")
        assertEquals(PinGate.Result.Accepted, gate.tryPin(fresh))
    }

    @Test fun `an expired PIN typed late is refused without spending a try`() {
        val old = gate.pin
        now += PinGate.PIN_TTL_MS
        val refused = gate.tryPin(old)
        assertEquals(PinGate.Result.Wrong(PinGate.MAX_FAILURES), refused)
        // The stale code did not feed the failure counter: four real guesses
        // still leave one try, and the fifth locks as usual.
        repeat(PinGate.MAX_FAILURES - 1) { assertIs<PinGate.Result.Wrong>(gate.tryPin("999999")) }
        assertEquals(PinGate.Result.Locked(PinGate.BASE_LOCK_MS), gate.tryPin("999999"))
    }

    @Test fun `expiry does not reset failures or a running lockout`() {
        repeat(PinGate.MAX_FAILURES - 1) { gate.tryPin("999999") }
        now += PinGate.PIN_TTL_MS
        gate.pin // forces the expiry replacement
        assertEquals(
            PinGate.Result.Locked(PinGate.BASE_LOCK_MS), gate.tryPin("999999"),
            "waiting out the TTL must not buy fresh guesses",
        )
        // And the doubling level survives expiry too: after this lock and a
        // TTL wait, the next lock is twice as long, not back to the base.
        now += PinGate.PIN_TTL_MS
        gate.pin // expiry replacement; the 60 s lock is long over
        repeat(PinGate.MAX_FAILURES - 1) { gate.tryPin("999999") }
        assertEquals(PinGate.Result.Locked(PinGate.BASE_LOCK_MS * 2), gate.tryPin("999999"))
    }
}
