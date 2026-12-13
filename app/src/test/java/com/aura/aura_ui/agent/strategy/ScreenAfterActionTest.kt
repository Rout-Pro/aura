package com.aura.aura_ui.agent.strategy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenAfterActionTest {

    @Test fun `a successful gesture gets a look`() {
        assertTrue(ScreenAfterAction.shouldObserve(listOf("tap" to true)))
    }

    @Test fun `a refused or failed gesture does not`() {
        assertFalse(ScreenAfterAction.shouldObserve(listOf("tap" to false)))
    }

    @Test fun `a tap refused as stale is recognised, other failures are not`() {
        assertTrue(ScreenAfterAction.isStaleRefusal("som_id 89 is STALE: the screen changed on its own"))
        assertFalse(ScreenAfterAction.isStaleRefusal("som_id 999 not found in perception cache."))
    }

    @Test fun `tools that change no pixels do not`() {
        assertFalse(ScreenAfterAction.shouldObserve(listOf("volume" to true, "recall_memory" to true)))
    }

    @Test fun `a turn that already looked after its gesture is not read twice`() {
        assertFalse(ScreenAfterAction.shouldObserve(listOf("tap" to true, "read_screen" to true)))
    }

    @Test fun `a look BEFORE the gesture is stale and does not count`() {
        assertTrue(ScreenAfterAction.shouldObserve(listOf("read_screen" to true, "type_text" to true)))
    }

    @Test fun `the block is recognisable for eviction`() {
        assertTrue(ScreenAfterAction.isBlock(ScreenAfterAction.block("SCREEN 1080x2400")))
        assertFalse(ScreenAfterAction.isBlock("SCREEN 1080x2400"))
    }

    // ── v16 touch disturbance: verify-and-continue instead of pause ──────────

    @Test fun `a touch disturbance forces a look even when no gesture ran`() {
        // The touch may have landed during a turn that changed no pixels — the screen
        // the model is reasoning about may still no longer exist.
        assertTrue(ScreenAfterAction.shouldObserve(listOf("volume" to true), touchDisturbed = true))
        assertTrue(ScreenAfterAction.shouldObserve(emptyList(), touchDisturbed = true))
    }

    @Test fun `a touch disturbance forces a look even after a failed gesture or a look`() {
        // The touch could be after the model's own read_screen, so "already looked"
        // does not cover it.
        assertTrue(ScreenAfterAction.shouldObserve(listOf("tap" to false), touchDisturbed = true))
        assertTrue(
            ScreenAfterAction.shouldObserve(
                listOf("tap" to true, "read_screen" to true),
                touchDisturbed = true,
            ),
        )
    }

    @Test fun `no disturbance keeps the ordinary observe rules`() {
        assertTrue(ScreenAfterAction.shouldObserve(listOf("tap" to true), touchDisturbed = false))
        assertFalse(ScreenAfterAction.shouldObserve(listOf("volume" to true), touchDisturbed = false))
    }

    @Test fun `the touch note tells the model to verify and not repeat blindly`() {
        val note = ScreenAfterAction.TOUCH_DISTURBANCE_NOTE
        assertTrue(ScreenAfterAction.isTouchNote(note))
        assertTrue(note.contains("Verify the current state"))
        assertTrue(note.contains("Do not assume your previous step succeeded"))
        assertTrue(note.contains("do not blindly repeat a completed or destructive step"))
        assertFalse(ScreenAfterAction.isTouchNote(ScreenAfterAction.block("SCREEN 1080x2400")))
        assertFalse(ScreenAfterAction.isTouchNote(null))
    }
}
