package com.aura.aura_ui.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Team D audit: backup envelope header is attacker-controlled until GCM verifies. */
class SyncCryptoHardeningTest {

    private fun envelope(passphrase: String = "correct horse battery"): String =
        SyncCrypto.encrypt(
            plaintext = "hello backup".toByteArray(Charsets.UTF_8),
            passphrase = passphrase.toCharArray(),
            sourceDeviceId = "device-1",
            sourceDeviceName = "Gyan Phone",
            categories = listOf("SETTINGS_BACKUP"),
            nowEpochMs = 1_700_000_000_000L,
        )!!

    @Test fun `round trip and wrong passphrase`() {
        val env = envelope()
        val ok = SyncCrypto.decrypt(env, "correct horse battery".toCharArray())
        assertTrue(ok is SyncDecryptResult.Success)
        assertEquals(
            "hello backup",
            String((ok as SyncDecryptResult.Success).plaintext, Charsets.UTF_8),
        )
        assertTrue(
            SyncCrypto.decrypt(env, "wrong passphrase".toCharArray())
                is SyncDecryptResult.WrongPassphraseOrCorrupt,
        )
    }

    @Test fun `tampered device name fails authentication`() {
        val env = envelope().replace("Gyan Phone", "Attacker Phone")
        assertTrue(
            SyncCrypto.decrypt(env, "correct horse battery".toCharArray())
                is SyncDecryptResult.WrongPassphraseOrCorrupt,
        )
    }

    @Test fun `absurd kdf iterations rejected without deriving`() {
        val huge = envelope().replace(
            Regex("\"kdfIterations\"\\s*:\\s*\\d+"),
            "\"kdfIterations\": 999999999",
        )
        assertTrue(
            SyncCrypto.decrypt(huge, "correct horse battery".toCharArray())
                is SyncDecryptResult.UnsupportedFormat,
        )
        val tiny = envelope().replace(
            Regex("\"kdfIterations\"\\s*:\\s*\\d+"),
            "\"kdfIterations\": 1",
        )
        assertTrue(
            SyncCrypto.decrypt(tiny, "correct horse battery".toCharArray())
                is SyncDecryptResult.UnsupportedFormat,
        )
    }

    @Test fun `oversized envelope refused before parsing`() {
        assertNull(SyncCrypto.peekHeader("x".repeat(SyncCrypto.MAX_ENVELOPE_CHARS + 1)))
    }

    @Test fun `short passphrase cannot encrypt`() {
        assertNull(
            SyncCrypto.encrypt(
                plaintext = byteArrayOf(1),
                passphrase = "short".toCharArray(),
                sourceDeviceId = "d",
                sourceDeviceName = "n",
                categories = emptyList(),
                nowEpochMs = 0L,
            ),
        )
    }
}
