package com.aura.aura_ui.overlay

import com.aura.aura_ui.presentation.components.PodLiveState
import com.aura.aura_ui.presentation.components.PodMode
import com.aura.aura_ui.presentation.components.PodVoicePhase
import com.aura.aura_ui.presentation.components.podLiveState
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * v33 double/stuck edge glow regression: exactly one frame owner, and
 * the pod SCREEN state follows the explicit share session — never the
 * Screen Vision permission switch (defaults ON, which summoned a stuck
 * green frame on every Chat Hub entry).
 */
class ScreenShareSessionTest {

    @Test
    fun `share session owns the only edge frame while active`() {
        assertEquals(EdgeFrameOwner.SCREEN_SHARE, edgeFrameOwner(screenShareActive = true))
    }

    @Test
    fun `edge light owns the frame when no share session`() {
        assertEquals(EdgeFrameOwner.EDGE_LIGHT, edgeFrameOwner(screenShareActive = false))
    }

    @Test
    fun `compact pod is idle without a share session`() {
        assertEquals(
            PodLiveState.IDLE,
            podLiveState(
                PodMode.COMPACT, PodVoicePhase.LISTENING,
                muted = false, screenShareOn = false,
            ),
        )
    }

    @Test
    fun `compact pod shows screen only during a share session`() {
        assertEquals(
            PodLiveState.SCREEN,
            podLiveState(
                PodMode.COMPACT, PodVoicePhase.LISTENING,
                muted = false, screenShareOn = true,
            ),
        )
    }
}
