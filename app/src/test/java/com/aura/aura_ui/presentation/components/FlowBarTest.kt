package com.aura.aura_ui.presentation.components

import com.aura.aura_ui.agent.features.FeatureCommands
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v29 Flow Bar state logic + API Keys voice command matcher. */
class FlowBarTest {

    @Test
    fun `listening and thinking have distinct flow colours`() {
        val idle = flowColors(FlowBarState.IDLE)
        val listening = flowColors(FlowBarState.LISTENING)
        val thinking = flowColors(FlowBarState.THINKING)
        assertTrue(idle != listening)
        assertTrue(idle != thinking)
        assertTrue(listening != thinking)
    }

    @Test
    fun `amplitude grows with real voice level and stays bounded`() {
        val quiet = flowAmplitudePx(FlowBarState.SPEAKING, 0f, 100f)
        val loud = flowAmplitudePx(FlowBarState.SPEAKING, 1f, 100f)
        assertTrue(loud > quiet)
        assertTrue(loud <= 42f)
        assertTrue(flowAmplitudePx(FlowBarState.IDLE, 0f, 100f) > 0f)
    }

    @Test
    fun `brightness bounded`() {
        assertTrue(flowBrightness(FlowBarState.IDLE, 0f) in 0f..1f)
        assertTrue(flowBrightness(FlowBarState.SPEAKING, 1f) in 0f..1f)
        assertTrue(
            flowBrightness(FlowBarState.SPEAKING, 1f) >
                flowBrightness(FlowBarState.IDLE, 0f),
        )
    }

    @Test
    fun `caption only when real text exists`() {
        assertFalse(flowCaptionVisible(""))
        assertFalse(flowCaptionVisible("   "))
        assertTrue(flowCaptionVisible("hello hello awaaz aa rahi hai"))
    }

    @Test
    fun `api keys voice commands match`() {
        assertTrue(FeatureCommands.isApiKeysCommand("API key kahan daalu"))
        assertTrue(FeatureCommands.isApiKeysCommand("api keys kholo"))
        assertTrue(FeatureCommands.isApiKeysCommand("model key kahan daalna hai"))
        assertTrue(FeatureCommands.isApiKeysCommand("key kahan daalu"))
        assertFalse(FeatureCommands.isApiKeysCommand("gaana chalao"))
        assertFalse(FeatureCommands.isApiKeysCommand("whatsapp kholo"))
    }
}
