package com.aura.aura_ui.agent.conversation

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import com.aura.aura_ui.agent.memory.EncryptedMemoryService
import com.aura.aura_ui.agent.memory.MemoryType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class CompanionPromptAssemblerTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()
    private fun memory(name: String) = EncryptedMemoryService(EncryptedJsonStore(ctx, name))

    @Test fun `assembled instruction carries the persona sentinel`() = runTest {
        val out = CompanionPromptAssembler(memory("asm_sentinel")).assemble(0L)
        assertTrue(out.contains(Persona.SENTINEL))
    }

    @Test fun `persona prefix precedes the dynamic memory tail`() = runTest {
        val mem = memory("asm_order"); mem.save(MemoryType.USER, "name is Dinesh")
        val out = CompanionPromptAssembler(mem).assemble(0L)
        assertTrue(out.indexOf(Persona.SENTINEL) < out.indexOf("Dinesh"))
    }

    @Test fun `a sensitive memory is excluded from the instruction but reachable via recall`() = runTest {
        val mem = memory("asm_priv")
        mem.save(MemoryType.USER, "the message said: meet at five")  // sensitive (PiiFirewall)
        val out = CompanionPromptAssembler(mem).assemble(0L)
        assertFalse(out.contains("meet at five"))
        assertTrue(mem.recall("meet").isNotEmpty())
    }

    @Test fun `a pending resume offer is surfaced so the model can proactively continue it`() = runTest {
        val out = CompanionPromptAssembler(memory("asm_resume"))
            .assemble(0L, pendingResume = "You have an unfinished task: add AirPods to cart. Want me to continue it?")
        assertTrue(out.contains("add AirPods to cart"))
        assertTrue("must point the model at the resume route", out.contains("resume"))
    }

    @Test fun `no pending resume means no unfinished-task section`() = runTest {
        val out = CompanionPromptAssembler(memory("asm_noresume")).assemble(0L, pendingResume = null)
        assertFalse(out.contains("Unfinished task"))
    }

    /**
     * v16 audit: the prompt carried the stale `drive_phone` name and no accessibility state,
     * so the model guessed "setup adhura" and refused app-opening. The real state is injected,
     * with what still works when it is off.
     */
    @Test fun `accessibility off is stated with what still works, and drive_phone is gone`() = runTest {
        val out = CompanionPromptAssembler(memory("asm_a11y_off"), accessibilityOn = { false })
            .assemble(0L, pendingResume = "You have an unfinished task: add AirPods to cart.")
        assertTrue(out.contains("Accessibility is currently OFF"))
        assertTrue(out.contains("Opening apps, volume, torch, alarms and timers still work"))
        assertFalse("stale tool name must not reach the prompt", out.contains("drive_phone"))
        assertTrue(out.contains("route their agreement through ask_aura"))
    }

    @Test fun `accessibility on is stated, unknown says nothing`() = runTest {
        val on = CompanionPromptAssembler(memory("asm_a11y_on"), accessibilityOn = { true }).assemble(0L)
        assertTrue(on.contains("Accessibility is currently ON"))
        val unknown = CompanionPromptAssembler(memory("asm_a11y_unknown")).assemble(0L)
        assertFalse(unknown.contains("Accessibility is currently"))
    }
}
