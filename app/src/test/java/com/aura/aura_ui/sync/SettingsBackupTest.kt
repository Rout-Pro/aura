package com.aura.aura_ui.sync

import com.aura.aura_ui.mcp.bridge.ProviderKeyStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Settings backup contract: API keys survive an uninstall/reinstall via one
 * passphrase-encrypted file — and only with the right passphrase. The fake
 * keys below must never appear in the exported file text.
 */
class SettingsBackupTest {

    private val payload = SettingsBackupPayload(
        exportedAtEpochMs = 1_700_000_000_000L,
        providerKeys = mapOf(
            "gemini" to "FAKE-GEMINI-KEY-for-test-only",
            "groq" to "FAKE-GROQ-KEY-for-test-only",
            "custom:mine" to "FAKE-CUSTOM-KEY-for-test-only",
        ),
        selectedEndpointId = "gemini",
        selectedModels = mapOf("gemini" to "gemini-3.5-flash-lite"),
        tavilyKey = "FAKE-TAVILY-KEY-for-test-only",
        elevenLabsKey = "FAKE-ELEVENLABS-KEY-for-test-only",
        elevenLabsEnabled = true,
        elevenLabsPresetId = "21m00Tcm4TlvDq8ikWAM",
    )

    @Test
    fun `export-import round trip restores every key and setting`() {
        val envelope = SettingsBackupCodec.export(
            payload = payload,
            passphrase = "mera-apna-passphrase".toCharArray(),
            sourceDeviceLabel = "Test Phone",
            nowEpochMs = 1_700_000_000_000L,
        )
        assertNotNull(envelope)

        // No key may leak into the file in plaintext.
        for (fakeKey in payload.providerKeys.values) {
            assertFalse("export leaked a key", envelope!!.contains(fakeKey))
        }
        assertFalse(envelope!!.contains(payload.tavilyKey!!))
        assertFalse(envelope.contains(payload.elevenLabsKey!!))
        // Header shows only the category marker, no content.
        assertEquals(
            listOf(SettingsBackupCodec.CATEGORY),
            SyncCrypto.peekHeader(envelope)?.categories,
        )

        val result = SettingsBackupCodec.import(
            envelope, "mera-apna-passphrase".toCharArray(),
        )
        assertTrue(result is SettingsBackupImportResult.Success)
        val restored = (result as SettingsBackupImportResult.Success).payload
        assertEquals(payload.providerKeys, restored.providerKeys)
        assertEquals("gemini", restored.selectedEndpointId)
        assertEquals(payload.selectedModels, restored.selectedModels)
        assertEquals(payload.tavilyKey, restored.tavilyKey)
        assertEquals(payload.elevenLabsKey, restored.elevenLabsKey)
        assertTrue(restored.elevenLabsEnabled)
        assertEquals(5, restored.keyCount)
    }

    @Test
    fun `wrong passphrase is rejected and restores nothing`() {
        val envelope = SettingsBackupCodec.export(
            payload, "sahi-passphrase".toCharArray(), "Test Phone", 1_000L,
        )!!
        assertEquals(
            SettingsBackupImportResult.WrongPassphrase,
            SettingsBackupCodec.import(envelope, "galat-passphrase".toCharArray()),
        )
        // Tampering with the ciphertext is rejected the same way.
        val tampered = envelope.replaceFirst("A", "B")
        val tamperedResult =
            SettingsBackupCodec.import(tampered, "sahi-passphrase".toCharArray())
        assertTrue(
            tamperedResult is SettingsBackupImportResult.WrongPassphrase ||
                tamperedResult is SettingsBackupImportResult.Unsupported,
        )
    }

    @Test
    fun `short passphrase cannot export and foreign files cannot import`() {
        assertNull(
            SettingsBackupCodec.export(
                payload, "chhota".toCharArray(), "Test Phone", 1_000L,
            ),
        )
        assertTrue(
            SettingsBackupCodec.import("{\"hello\":1}", "koi-passphrase".toCharArray())
                is SettingsBackupImportResult.Unsupported,
        )
        assertTrue(
            SettingsBackupCodec.import("not json at all", "koi-passphrase".toCharArray())
                is SettingsBackupImportResult.Unsupported,
        )
    }

    @Test
    fun `payload toString never prints key values`() {
        val printed = payload.toString()
        for (fakeKey in payload.providerKeys.values) {
            assertFalse(printed.contains(fakeKey))
        }
        assertFalse(printed.contains(payload.tavilyKey!!))
    }

    @Test
    fun `restore only accepts plausible endpoint ids`() {
        assertTrue(ProviderKeyStore.isValidEndpointIdForRestore("gemini"))
        assertTrue(ProviderKeyStore.isValidEndpointIdForRestore("custom:my-endpoint_1"))
        assertFalse(ProviderKeyStore.isValidEndpointIdForRestore(""))
        assertFalse(ProviderKeyStore.isValidEndpointIdForRestore("../evil"))
        assertFalse(ProviderKeyStore.isValidEndpointIdForRestore("a b"))
        assertFalse(ProviderKeyStore.isValidEndpointIdForRestore("x".repeat(65)))
    }
}
