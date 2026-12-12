package com.aura.aura_ui.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import android.util.Log

/** Result of an SMS this app sent (per part). */
class SmsStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val address = intent.getStringExtra(SmsSender.EXTRA_ADDRESS) ?: "?"
        val part = intent.getIntExtra(SmsSender.EXTRA_PART_INDEX, 0) + 1
        val total = intent.getIntExtra(SmsSender.EXTRA_PART_COUNT, 1)
        when (intent.action) {
            SmsSender.ACTION_SMS_SENT -> {
                val label = when (resultCode) {
                    Activity.RESULT_OK -> "sent"
                    SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "generic failure"
                    SmsManager.RESULT_ERROR_NO_SERVICE -> "no service"
                    SmsManager.RESULT_ERROR_NULL_PDU -> "null PDU"
                    SmsManager.RESULT_ERROR_RADIO_OFF -> "radio off"
                    else -> "unknown error $resultCode"
                }
                Log.i(TAG, "part $part/$total to $address: $label")
                if (resultCode != Activity.RESULT_OK) {
                    SmsNotifier.notify(
                        context.applicationContext,
                        9101,
                        "SMS not sent",
                        "Part $part/$total to $address failed: $label"
                    )
                }
            }
            SmsSender.ACTION_SMS_DELIVERED -> {
                Log.i(TAG, "part $part/$total to $address delivered (code $resultCode)")
            }
        }
    }

    companion object {
        private const val TAG = "SmsStatusReceiver"
    }
}

/** Fires the forward-queue retry alarm. */
class RemoteSmsRetryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (!SmsConfig.isInitialized()) SmsConfig.init(context)
        SmsStore.init(context)
        SmsForwarder.flushAsync(context.applicationContext)
    }
}

/** Flushes the queue after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        SmsConfig.init(app)
        SmsStore.init(app)
        SmsNotifier.ensureChannel(app)
        SmsForwarder.startNetworkWatch(app)
        SmsForwarder.flushAsync(app)
        // Resume Telegram command polling after reboot / app update if the
        // toggle is ON. BOOT_COMPLETED is exempt from the Android 12+
        // foreground-service background-start ban; startSafely inside
        // syncState still guards OEM skins that refuse.
        TelegramCommandService.syncState(app)
        Log.i(TAG, "boot: forward queue flushed")
    }

    companion object {
        private const val TAG = "RemoteSmsBoot"
    }
}
