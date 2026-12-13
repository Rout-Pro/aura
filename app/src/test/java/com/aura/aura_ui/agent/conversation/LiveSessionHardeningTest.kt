package com.aura.aura_ui.agent.conversation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v19: double-connect, tool cancellation, listener-throw isolation. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveSessionHardeningTest {

    private class FakeWebSocket : WebSocket {
        val sent = mutableListOf<String>()
        var cancelled = false
        var closeResult = true
        override fun request(): Request = Request.Builder().url("https://example.invalid/").build()
        override fun queueSize(): Long = 0
        override fun send(text: String): Boolean = true.also { sent += text }
        override fun send(bytes: okio.ByteString): Boolean = true.also { sent += bytes.utf8() }
        override fun close(code: Int, reason: String?): Boolean = closeResult
        override fun cancel() { cancelled = true }
    }

    private val config = LiveSessionConfig(
        model = "models/test-live", voice = "Charon", systemInstruction = "be brief",
        tools = JsonArray(emptyList()), triggerTokens = 1000, slidingWindow = 100,
    )

    @Test fun `second connect does not open a second socket`() = runTest {
        var sockets = 0
        val s = LiveSession("k", config, handler { CompanionToolResult("ok") }, this,
            object : LiveSessionListener {},
            socketFactory = { _, _ -> sockets++; FakeWebSocket() })
        assertTrue(s.connect())
        assertTrue(s.connect())
        assertEquals(1, sockets)
    }

    @Test fun `toolCallCancellation actually cancels the running handler`() = runTest {
        val socket = FakeWebSocket()
        lateinit var wsListener: WebSocketListener
        var handlerCancelled = false
        val s = LiveSession("k", config, handler {
            try { delay(60_000); CompanionToolResult("late") }
            catch (ce: CancellationException) { handlerCancelled = true; throw ce }
        }, this, object : LiveSessionListener {},
            socketFactory = { _, l -> wsListener = l; socket })
        s.connect()
        wsListener.onMessage(socket, toolCallFrame("ask_aura", "c1"))
        runCurrent()
        wsListener.onMessage(socket, """{"toolCallCancellation":{"ids":["c1"]}}""")
        advanceUntilIdle()
        assertTrue(handlerCancelled)
        assertTrue(socket.sent.none { it.contains("late") })
    }

    @Test fun `close cancels in-flight tool work and falls back to cancel`() = runTest {
        val socket = FakeWebSocket().apply { closeResult = false }
        lateinit var wsListener: WebSocketListener
        var handlerCancelled = false
        val s = LiveSession("k", config, handler {
            try { delay(60_000); CompanionToolResult("late") }
            catch (ce: CancellationException) { handlerCancelled = true; throw ce }
        }, this, object : LiveSessionListener {},
            socketFactory = { _, l -> wsListener = l; socket })
        s.connect()
        wsListener.onMessage(socket, toolCallFrame("ask_aura", "c1"))
        runCurrent()
        s.close()
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(handlerCancelled)
        assertTrue(socket.cancelled)
    }

    @Test fun `a throwing listener does not kill later frames`() = runTest {
        val socket = FakeWebSocket()
        lateinit var wsListener: WebSocketListener
        var setups = 0
        val listener = object : LiveSessionListener {
            override fun onSetupComplete() { setups++; if (setups == 1) error("boom") }
        }
        val s = LiveSession("k", config, handler { CompanionToolResult("ok") }, this,
            listener, socketFactory = { _, l -> wsListener = l; socket })
        s.connect()
        wsListener.onMessage(socket, """{"setupComplete":{}}""")
        wsListener.onMessage(socket, """{"setupComplete":{}}""")
        assertEquals(2, setups)
    }

    private fun handler(body: suspend (EscalationSink) -> CompanionToolResult) =
        object : CompanionToolHandler {
            override suspend fun handle(call: CompanionToolCall, escalate: EscalationSink) = body(escalate)
        }

    private fun toolCallFrame(name: String, id: String): String =
        """{"toolCall":{"functionCalls":[{"name":"$name","args":{},"id":"$id"}]}}"""
}
