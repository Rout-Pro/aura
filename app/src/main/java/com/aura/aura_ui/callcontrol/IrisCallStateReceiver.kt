package com.aura.aura_ui.callcontrol

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager
import android.util.Log

// ============================================================================
// IRIS CALL STATE RECEIVER (Call Control, v18) — listens to the system
// PHONE_STATE broadcast to announce callers and summarise finished calls.
//
//   RINGING → resolve name (contacts permission only) → speak
//             "Boss, <name> ka call aa raha hai" (number only if the user
//             opted into speaking unknown numbers — default never).
//   OFFHOOK → mark answered (real timestamp for the summary duration).
//   IDLE    → build the summary from observed state, save it for the
//             settings screen, speak it if enabled.
//
// The whole feature is inert until the user enables Call Control in
// Settings; with it off this receiver returns immediately. No call audio
// is ever recorded or listened to — only call state transitions.
// ============================================================================

class IrisCallStateReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        val app = context.applicationContext
        if (!CallControlPrefs.enabled(app)) return

        val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
        @Suppress("DEPRECATION")
        val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
        val now = System.currentTimeMillis()
        val tracker = CallControlManager.tracker

        when (state) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                val name = CallControlManager.contactNameForNumber(app, number)
                val isNew = tracker.onRinging(number, name, now)
                if (isNew && CallControlPrefs.announceCaller(app)) {
                    val text = CallAnnouncements.incoming(
                        name = name,
                        number = number,
                        speakUnknownNumber = CallControlPrefs.speakUnknownNumber(app),
                    )
                    Log.i(TAG, "announcing incoming call")
                    speakAsync(app, text)
                }
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> tracker.onOffHook(now)
            TelephonyManager.EXTRA_STATE_IDLE -> {
                val finished = tracker.onIdle(now) ?: return
                // Only summarise incoming calls: outgoing calls have no
                // caller identity here, and inventing one would be a lie.
                if (!finished.incoming) return
                val text = CallAnnouncements.summary(
                    name = finished.name,
                    number = finished.number,
                    speakUnknownNumber = CallControlPrefs.speakUnknownNumber(app),
                    answered = finished.answered,
                    durationSeconds = finished.durationSeconds,
                )
                CallControlPrefs.saveLastSummary(app, text)
                if (CallControlPrefs.announceSummary(app)) {
                    speakAsync(app, text)
                }
            }
        }
    }

    /** Keep the process alive until TTS finishes (bounded by its timeout). */
    private fun speakAsync(app: Context, text: String) {
        val pending = goAsync()
        CallControlManager.speak(app, text) { pending.finish() }
    }

    companion object {
        private const val TAG = "IrisCallState"
    }
}
