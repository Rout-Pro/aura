package com.aura.aura_ui.callcontrol

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.aura.aura_ui.audio.AuraTTSManager
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

// ============================================================================
// CALL CONTROL MANAGER (v18) — answer / hang up by voice, caller-name
// announcement, post-call summary. Android-rules-only implementation:
//
//   * Answer: TelecomManager.acceptRingingCall() — needs the runtime
//     permission ANSWER_PHONE_CALLS (API 26+). No default-dialer role.
//   * Hang up / reject: TelecomManager.endCall() — same permission.
//     (Deprecated in API 29 in favour of InCallService, which requires
//     being the default dialer with a full in-call UI; Iris deliberately
//     does NOT take the dialer role, so endCall is the supported path for
//     a non-dialer assistant. It still works on current Android.)
//   * Caller identity: PHONE_STATE broadcast (READ_PHONE_STATE; the
//     incoming number additionally needs READ_CALL_LOG on Android 10+),
//     name resolved from contacts only with READ_CONTACTS.
//   * NO call recording, ever. Nothing here touches call audio.
//
// Every result is verified against TelephonyManager.callState when that
// permission allows; otherwise the reply honestly says "command bheja,
// confirm nahi ho paya" instead of claiming success.
// ============================================================================

object CallControlManager {

    private const val TAG = "CallControl"

    /** Shared lifecycle tracker fed by IrisCallStateReceiver. */
    val tracker = CallTracker()

    fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) ==
            PackageManager.PERMISSION_GRANTED

    fun canAnswerOrEnd(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ANSWER_PHONE_CALLS)

    fun canSeePhoneState(context: Context): Boolean =
        hasPermission(context, Manifest.permission.READ_PHONE_STATE)

    fun canSeeIncomingNumber(context: Context): Boolean =
        hasPermission(context, Manifest.permission.READ_CALL_LOG)

    fun canResolveContacts(context: Context): Boolean =
        hasPermission(context, Manifest.permission.READ_CONTACTS)

    /** Runtime permissions Call Control asks for, in guidance order. */
    val runtimePermissions: List<String> = listOf(
        Manifest.permission.ANSWER_PHONE_CALLS,
        Manifest.permission.READ_PHONE_STATE,
        Manifest.permission.READ_CALL_LOG,
        Manifest.permission.READ_CONTACTS,
    )

    /** TelephonyManager.CALL_STATE_* or null when it cannot be read. */
    fun callState(context: Context): Int? {
        if (!canSeePhoneState(context)) return null
        return runCatching {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            @Suppress("DEPRECATION")
            tm.callState
        }.getOrNull()
    }

    /**
     * "Call uthao" — answer the ringing call. Returns the Hinglish reply
     * to speak/show; success is claimed only after a state read-back.
     */
    suspend fun answerCall(context: Context): String {
        if (!canAnswerOrEnd(context)) return permissionGuidance()
        val state = callState(context)
        if (state == TelephonyManager.CALL_STATE_IDLE) {
            return "Boss, abhi koi call nahi aa raha — uthane ko kuch nahi hai."
        }
        if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
            return "Call pehle se chal raha hai, Boss."
        }
        val telecom = telecom(context)
            ?: return "Is phone par Telecom service nahi mili — call nahi utha payi."
        return try {
            telecom.acceptRingingCall()
            // Poll: connect can take >900ms on slow OEM dialers; one early
            // read reported "connect nahi dikh raha" for a call that
            // connected a moment later.
            var stateAfter = callState(context)
            var waited = 0L
            while (stateAfter == TelephonyManager.CALL_STATE_RINGING && waited < 2_500L) {
                delay(250)
                waited += 250
                stateAfter = callState(context)
            }
            when (stateAfter) {
                TelephonyManager.CALL_STATE_OFFHOOK -> "Call utha liya, Boss. Baat karo."
                null -> "Call uthane ka command bhej diya — phone state confirm " +
                    "nahi ho paya (Phone permission band hai)."
                else -> "Call uthane ka command bheja, par call abhi connect " +
                    "nahi dikh raha — screen par dekh lo, Boss."
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "acceptRingingCall denied", e)
            permissionGuidance()
        } catch (e: Exception) {
            Log.w(TAG, "acceptRingingCall failed", e)
            "Call nahi utha payi — ${e.message ?: "unknown error"}."
        }
    }

    /** "Call kaato" — reject a ringing call or end an ongoing one. */
    suspend fun hangUpCall(context: Context): String {
        if (!canAnswerOrEnd(context)) return permissionGuidance()
        val state = callState(context)
        if (state == TelephonyManager.CALL_STATE_IDLE) {
            return "Boss, abhi koi call nahi chal raha — kaatne ko kuch nahi hai."
        }
        val telecom = telecom(context)
            ?: return "Is phone par Telecom service nahi mili — call nahi kaat payi."
        return try {
            @Suppress("DEPRECATION")
            val ended = telecom.endCall()
            if (!ended) {
                return "Call kaatne ka command phone ne accept nahi kiya — " +
                    "screen se kaat do, Boss."
            }
            var stateAfter = callState(context)
            var waited = 0L
            while (stateAfter != null &&
                stateAfter != TelephonyManager.CALL_STATE_IDLE && waited < 2_500L
            ) {
                delay(250)
                waited += 250
                stateAfter = callState(context)
            }
            when (stateAfter) {
                TelephonyManager.CALL_STATE_IDLE -> "Call kaat diya, Boss."
                null -> "Call kaatne ka command bhej diya — phone state confirm " +
                    "nahi ho paya (Phone permission band hai)."
                else -> "Call kaatne ka command bheja, par call abhi khatm " +
                    "nahi dikh raha — screen par dekh lo, Boss."
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "endCall denied", e)
            permissionGuidance()
        } catch (e: Exception) {
            Log.w(TAG, "endCall failed", e)
            "Call nahi kaat payi — ${e.message ?: "unknown error"}."
        }
    }

    fun permissionGuidance(): String =
        "Call uthane/kaatne ke liye \"Answer phone calls\" permission chahiye, " +
            "Boss. Settings → Call Control mein jaakar permission do — bina " +
            "uske Android mujhe call chhoone nahi deta."

    private fun telecom(context: Context): TelecomManager? =
        context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

    /**
     * Contact display name for a number, or null (no contacts permission,
     * unknown number, lookup failure). Never throws.
     */
    fun contactNameForNumber(context: Context, number: String?): String? {
        val clean = number?.trim().orEmpty()
        if (clean.isEmpty() || !canResolveContacts(context)) return null
        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(clean),
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null, null, null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.trim()?.takeIf { it.isNotEmpty() }
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    /**
     * Speak through Iris's normal voice order (ElevenLabs → Piper →
     * system), loud enough to hear over a ringtone. [onDone] fires once —
     * spoken, failed, or timed out — so a broadcast receiver can finish.
     */
    fun speak(context: Context, text: String, onDone: () -> Unit = {}) {
        val app = context.applicationContext
        val voiceId = app.getSharedPreferences("aura_voice_settings", Context.MODE_PRIVATE)
            .getString("selected_voice_id", null)
            ?: com.aura.aura_ui.voice.LocalVoices.DEFAULT_ID
        val manager = AuraTTSManager(app)
        val finished = AtomicBoolean(false)
        val handler = Handler(Looper.getMainLooper())
        lateinit var timeout: Runnable
        fun finish() {
            if (finished.compareAndSet(false, true)) {
                handler.removeCallbacks(timeout)
                runCatching { manager.release() }
                onDone()
            }
        }
        // goAsync() broadcast budget is ~10s: a 20s timeout risked an ANR
        // and held the receiver (and process) hostage.
        timeout = Runnable {
            runCatching { manager.stop() }
            finish()
        }
        handler.postDelayed(timeout, 9_000L)
        runCatching {
            manager.speak(
                text, voiceId, loud = true,
                onOutcome = { _, _ -> finish() },
            )
        }.onFailure {
            Log.w(TAG, "announcement speak failed", it)
            finish()
        }
    }
}
