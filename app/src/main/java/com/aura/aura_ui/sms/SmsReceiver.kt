package com.aura.aura_ui.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import android.util.Log

/**
 * Receives android.provider.Telephony.SMS_RECEIVED.
 *
 * Multipart SMS arrive as several SmsMessage objects in the same intent; they are
 * stitched back together per sender before being handled.
 */
class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages: Array<SmsMessage>
        try {
            val raw = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            if (raw == null || raw.isEmpty()) {
                Log.w(TAG, "SMS_RECEIVED with no messages")
                return
            }
            messages = raw
        } catch (t: Throwable) {
            Log.e(TAG, "getMessagesFromIntent failed", t)
            return
        }

        val bodies = LinkedHashMap<String, StringBuilder>()
        val stamps = LinkedHashMap<String, Long>()
        var subscriptionId = -1
        try {
            subscriptionId = intent.getIntExtra(SUBSCRIPTION_EXTRA, -1)
        } catch (t: Throwable) {
            Log.w(TAG, "no subscription extra")
        }

        for (m in messages) {
            val sender = m.originatingAddress ?: m.displayOriginatingAddress ?: continue
            val text = m.displayMessageBody ?: m.messageBody ?: ""
            val sb = bodies[sender]
            if (sb == null) {
                bodies[sender] = StringBuilder(text)
                stamps[sender] = m.timestampMillis
            } else {
                sb.append(text)
            }
        }
        if (bodies.isEmpty()) return

        // Network work must not block the broadcast: hand off and finish async.
        val pending = goAsync()
        val app = context.applicationContext
        RemoteSmsPipeline.executor.execute {
            try {
                for ((sender, sb) in bodies) {
                    val ts = stamps[sender] ?: System.currentTimeMillis()
                    RemoteSmsPipeline.handleIncoming(app, sender, sb.toString(), ts, subscriptionId)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "pipeline failed", t)
            } finally {
                try {
                    pending.finish()
                } catch (t: Throwable) {
                    Log.w(TAG, "pending.finish failed: ${t.message}")
                }
            }
        }
    }

    companion object {
        private const val TAG = "SmsReceiver"

        /** Telephony puts the SIM index here; the constant is hidden in the SDK. */
        private const val SUBSCRIPTION_EXTRA = "subscription"
    }
}
