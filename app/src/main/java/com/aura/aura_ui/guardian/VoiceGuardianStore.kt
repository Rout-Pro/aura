package com.aura.aura_ui.guardian

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

// ============================================================================
// VOICE GUARDIAN STORE (v18) — settings + the enrolled voice template.
//
// Privacy contract, enforced here:
//   * Only the 26-float fingerprint template is stored — never raw audio,
//     never a recording file.
//   * Storage is EncryptedSharedPreferences (AES-256, Keystore master key),
//     the same pattern as EncryptedJsonStore / McpSecretStore.
//   * FAIL-CLOSED: if the Keystore cipher is unavailable on this ROM, the
//     template is NOT written to plaintext. Enrolment reports failure and
//     the guard stays off; [isEncrypted] lets the UI say why.
//   * Nothing here touches the network. The template never leaves the phone.
// ============================================================================

class VoiceGuardianStore private constructor(
    private val prefs: SharedPreferences,
    /** True when the at-rest cipher is active; false = enrolment refused. */
    val isEncrypted: Boolean,
) {

    var enabled: Boolean
        get() = isEncrypted && prefs.getBoolean(KEY_ENABLED, false)
        set(value) {
            if (!isEncrypted) return
            prefs.edit().putBoolean(KEY_ENABLED, value).apply()
        }

    var sensitivity: GuardSensitivity
        get() = GuardSensitivity.fromName(prefs.getString(KEY_SENSITIVITY, null))
        set(value) {
            // Fail-closed like the template: never write guardian state to
            // the plaintext fallback prefs.
            if (!isEncrypted) return
            prefs.edit().putString(KEY_SENSITIVITY, value.name).apply()
        }

    /** Enrolled template, or null when no voice is enrolled. */
    fun template(): FloatArray? {
        if (!isEncrypted) return null
        val raw = prefs.getString(KEY_TEMPLATE, null) ?: return null
        // "NaN"/"Infinity" parse as floats: a corrupt template must read
        // as not-enrolled, never feed NaN into the similarity verdict.
        val values = raw.split(',')
            .mapNotNull { it.toFloatOrNull()?.takeIf { v -> v.isFinite() } }
        return if (values.size == VoiceFingerprint.DIMENSIONS) {
            values.toFloatArray()
        } else {
            null
        }
    }

    val enrolled: Boolean get() = template() != null

    val enrolledAtMs: Long get() = prefs.getLong(KEY_ENROLLED_AT, 0L)
    val sampleCount: Int get() = prefs.getInt(KEY_SAMPLE_COUNT, 0)

    /**
     * Save a fresh template. Returns false (and writes nothing) when
     * encryption is unavailable or the vector is malformed.
     */
    fun saveTemplate(template: FloatArray, samples: Int): Boolean {
        if (!isEncrypted) {
            Log.w(TAG, "refusing to store voice template without encryption")
            return false
        }
        if (template.size != VoiceFingerprint.DIMENSIONS) return false
        if (template.any { !it.isFinite() }) return false
        return prefs.edit()
            .putString(KEY_TEMPLATE, template.joinToString(","))
            .putLong(KEY_ENROLLED_AT, System.currentTimeMillis())
            .putInt(KEY_SAMPLE_COUNT, samples)
            .commit()
    }

    /** Delete the voiceprint and switch the guard off. The way out, always. */
    fun clearEnrollment() {
        prefs.edit()
            .remove(KEY_TEMPLATE)
            .remove(KEY_ENROLLED_AT)
            .remove(KEY_SAMPLE_COUNT)
            .putBoolean(KEY_ENABLED, false)
            .apply()
    }

    companion object {
        private const val TAG = "VoiceGuardianStore"
        private const val STORE_NAME = "iris_voice_guardian"
        private const val KEY_ENABLED = "guard_enabled"
        private const val KEY_SENSITIVITY = "guard_sensitivity"
        private const val KEY_TEMPLATE = "voice_template"
        private const val KEY_ENROLLED_AT = "enrolled_at_ms"
        private const val KEY_SAMPLE_COUNT = "sample_count"

        fun create(context: Context): VoiceGuardianStore {
            var encrypted = true
            val prefs: SharedPreferences = runCatching {
                val key = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context, STORE_NAME, key,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
                )
            }.getOrElse {
                encrypted = false
                Log.w(TAG, "EncryptedSharedPreferences unavailable; guard fail-closed", it)
                context.getSharedPreferences(STORE_NAME, Context.MODE_PRIVATE)
            }
            return VoiceGuardianStore(prefs, encrypted)
        }
    }
}
