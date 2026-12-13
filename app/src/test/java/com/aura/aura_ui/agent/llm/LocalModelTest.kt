package com.aura.aura_ui.agent.llm

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v19 local brain (Team J): the LAN gate is the security boundary — cleartext
 * only to a provably home-network address — and the client must really dial
 * the PC (mock server here) with no key and honest errors.
 */
class LocalModelTest {

    // ── address validation ───────────────────────────────────────────────────

    @Test
    fun `plain LAN ip gets the kind default port`() {
        val config = LocalAddressValidator.parse("192.168.1.5", LocalModelKind.OLLAMA).getOrThrow()
        assertEquals("192.168.1.5", config.host)
        assertEquals(11434, config.port)
        assertEquals("http://192.168.1.5:11434", config.baseUrl)
    }

    @Test
    fun `full url with v1 suffix is accepted and stripped`() {
        val config = LocalAddressValidator
            .parse("http://192.168.0.10:1234/v1", LocalModelKind.LM_STUDIO).getOrThrow()
        assertEquals("http://192.168.0.10:1234", config.baseUrl)
    }

    @Test
    fun `mdns and single label names are local`() {
        assertTrue(LocalAddressValidator.parse("my-pc.local:11434", LocalModelKind.OLLAMA).isSuccess)
        assertTrue(LocalAddressValidator.parse("mypc:1234", LocalModelKind.LM_STUDIO).isSuccess)
        assertTrue(LocalAddressValidator.parse("localhost:11434", LocalModelKind.OLLAMA).isSuccess)
        assertTrue(LocalAddressValidator.parse("10.0.0.7", LocalModelKind.OLLAMA).isSuccess)
        assertTrue(LocalAddressValidator.parse("172.16.3.4", LocalModelKind.OLLAMA).isSuccess)
        assertTrue(LocalAddressValidator.parse("172.31.255.1", LocalModelKind.OLLAMA).isSuccess)
    }

    @Test
    fun `public addresses are refused over http`() {
        for (input in listOf(
            "8.8.8.8:11434",
            "http://example.com:11434",
            "http://api.openai.com/v1",
            "172.32.0.1:11434",      // just outside 172.16/12
            "100.64.1.1:11434",      // CGNAT — not provably home
            "0.0.0.0:11434",
            "224.0.0.1:11434",       // multicast
        )) {
            val result = LocalAddressValidator.parse(input, LocalModelKind.OLLAMA)
            assertTrue("$input must be refused", result.isFailure)
        }
    }

    @Test
    fun `credential and path smuggling is refused`() {
        for (input in listOf(
            "http://user:pass@192.168.1.5:11434",
            "http://192.168.1.5:11434/admin",
            "http://192.168.1.5:11434/?key=secret",
            "ftp://192.168.1.5:11434",
            "192.168.1.5:99999",
            "192.168.01.5:11434",    // leading-zero octet ambiguity
            "",
            "   ",
        )) {
            assertTrue(
                "\"$input\" must be refused",
                LocalAddressValidator.parse(input, LocalModelKind.OLLAMA).isFailure,
            )
        }
    }

    @Test
    fun `endpoint needs no key and points at the PC`() {
        val config = LocalAddressValidator.parse("192.168.1.5", LocalModelKind.OLLAMA).getOrThrow()
        val endpoint = config.endpoint("llama3.1:8b")
        assertFalse(endpoint.requiresKey)
        assertEquals(AuthScheme.NONE, endpoint.authScheme)
        assertEquals("http://192.168.1.5:11434", endpoint.baseUrl)
        assertEquals("/v1/chat/completions", endpoint.chatCompletionsPath)
        assertEquals("http://192.168.1.5:11434/v1/models", endpoint.modelsUrl)
        assertEquals("llama3.1:8b", endpoint.defaultModelId)
        assertTrue(LocalModelConfig.NO_KEY_NOTE.contains("No API key"))
    }

    // ── model list parsing ───────────────────────────────────────────────────

    @Test
    fun `ollama tags parse with vision flags`() {
        val body = """{"models":[{"name":"llama3.1:8b"},{"name":"llava:13b"},{"name":"nomic-embed-text"}]}"""
        val models = parseOllamaTags(body)
        assertEquals(3, models.size)
        assertTrue(models.first { it.id == "llava:13b" }.visionCapable)
        assertFalse(models.first { it.id == "llama3.1:8b" }.visionCapable)
        assertTrue(models.all { it.isFree == true })
        // Vision first.
        assertEquals("llava:13b", models.first().id)
    }

    // ── real client against a mock PC ────────────────────────────────────────

    @Test
    fun `connection test really fetches models and sends no key`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder().code(200)
                .setHeader("Content-Type", "application/json")
                .body("""{"models":[{"name":"qwen2.5:7b"}]}""")
                .build(),
        )
        server.start()
        try {
            val config = LocalModelConfig(LocalModelKind.OLLAMA, "127.0.0.1", server.port)
            val probe = LocalModelClient().testConnection(config).getOrThrow()
            assertEquals(listOf("qwen2.5:7b"), probe.models.map { it.id })
            val request = server.takeRequest()
            assertEquals("/api/tags", request.url.encodedPath)
            assertEquals(null, request.headers["Authorization"])
        } finally {
            server.close()
        }
    }

    @Test
    fun `lm studio model list uses openai shape`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder().code(200)
                .setHeader("Content-Type", "application/json")
                .body("""{"data":[{"id":"gemma-3-4b-it"}]}""")
                .build(),
        )
        server.start()
        try {
            val config = LocalModelConfig(LocalModelKind.LM_STUDIO, "127.0.0.1", server.port)
            val models = LocalModelClient().fetchModels(config).getOrThrow()
            assertEquals("gemma-3-4b-it", models.single().id)
            assertTrue(models.single().visionCapable)
            assertEquals("/v1/models", server.takeRequest().url.encodedPath)
        } finally {
            server.close()
        }
    }

    @Test
    fun `pc off gives honest unreachable error with fallback`() = runBlocking {
        // Nothing listens on this port (mock server closed before the call).
        val server = MockWebServer()
        server.start()
        val port = server.port
        server.close()
        val config = LocalModelConfig(LocalModelKind.OLLAMA, "127.0.0.1", port)
        val error = LocalModelClient().testConnection(config).exceptionOrNull()
        assertTrue(error is LocalModelClient.LocalModelError.Unreachable)
        val local = error as LocalModelClient.LocalModelError
        assertTrue(local.userMessage.contains("different Wi-Fi"))
        assertTrue(local.fallbackSuggestion.contains("cloud provider"))
    }

    @Test
    fun `connected but no models is not reported as ready`() = runBlocking {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder().code(200)
                .setHeader("Content-Type", "application/json")
                .body("""{"models":[]}""")
                .build(),
        )
        server.start()
        try {
            val config = LocalModelConfig(LocalModelKind.OLLAMA, "127.0.0.1", server.port)
            val error = LocalModelClient().testConnection(config).exceptionOrNull()
            assertTrue(error is LocalModelClient.LocalModelError.NoModels)
            assertTrue(
                (error as LocalModelClient.LocalModelError)
                    .fallbackSuggestion.contains("ollama pull"),
            )
        } finally {
            server.close()
        }
    }

    @Test
    fun `non local stored config is never dialled`() = runBlocking {
        val config = LocalModelConfig(LocalModelKind.OLLAMA, "8.8.8.8", 11434)
        val error = LocalModelClient().fetchModels(config).exceptionOrNull()
        assertTrue(error is LocalModelClient.LocalModelError.NotLocal)
    }
}
