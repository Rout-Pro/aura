package com.aura.aura_ui.conversation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v19 pipeline hardening: no stuck streaming bubble, bounded history. */
class ConversationViewModelTest {

    @Test fun `duplicate final removes the streaming copy instead of stranding it`() {
        val vm = ConversationViewModel()
        vm.addAssistantMessage("hello boss")
        vm.startOrUpdateStreamingAiMessage("hello boss")
        vm.finalizeStreamingAiMessage("hello boss")
        assertEquals(1, vm.messages.value.size)
        assertFalse(vm.messages.value.single().isStreaming)
        assertNull(vm.streamingAiText.value)
    }

    @Test fun `streaming after clear recreates the bubble instead of losing deltas`() {
        val vm = ConversationViewModel()
        vm.startOrUpdateStreamingUserMessage("whats")
        vm.clearAllMessages()
        vm.startOrUpdateStreamingUserMessage("whatsapp kholo")
        assertEquals(listOf("whatsapp kholo"), vm.messages.value.map { it.text })
        assertEquals("whatsapp kholo", vm.streamingUserText.value)
    }

    @Test fun `endSession locks streaming bubbles`() {
        val vm = ConversationViewModel()
        vm.startOrUpdateStreamingAiMessage("aadha jawab")
        vm.endSession()
        assertFalse(vm.messages.value.single().isStreaming)
        assertNull(vm.streamingAiText.value)
        assertEquals(ConversationPhase.IDLE, vm.state.value.conversationState)
    }

    @Test fun `finalizeInterruptedStreaming locks partials and clears flows`() {
        val vm = ConversationViewModel()
        vm.startOrUpdateStreamingUserMessage("sun")
        vm.startOrUpdateStreamingAiMessage("haan")
        vm.finalizeInterruptedStreaming()
        assertTrue(vm.messages.value.none { it.isStreaming })
        assertNull(vm.streamingUserText.value)
        assertNull(vm.streamingAiText.value)
    }

    @Test fun `history is capped on long conversations`() {
        val vm = ConversationViewModel()
        repeat(1100) { vm.addUserMessageTracked("msg $it") }
        assertEquals(1000, vm.messages.value.size)
        assertEquals("msg 1099", vm.messages.value.last().text)
    }

    @Test fun `blank input adds nothing`() {
        val vm = ConversationViewModel()
        vm.addUserMessage("  ")
        vm.addAssistantMessage("")
        vm.startOrUpdateStreamingAiMessage(" ")
        assertTrue(vm.messages.value.isEmpty())
        assertNull(vm.addUserMessageTracked(""))
    }

    @Test fun `rapid tracked sends keep order and status`() {
        val vm = ConversationViewModel()
        val a = vm.addUserMessageTracked("pehla", MessageStatus.SENDING)
        val b = vm.addUserMessageTracked("doosra", MessageStatus.SENDING)
        vm.markMessageStatus(a, MessageStatus.SENT)
        vm.markMessageStatus(b, MessageStatus.ERROR)
        assertEquals(listOf("pehla", "doosra"), vm.messages.value.map { it.text })
        assertEquals(
            listOf(MessageStatus.SENT, MessageStatus.ERROR),
            vm.messages.value.map { it.status },
        )
    }
}
