package com.aura.aura_ui.sms

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log

/** Tiny notification helper used for send failures and dropped forwards. */
object SmsNotifier {

    private const val TAG = "SmsNotifier"
    private const val CHANNEL_ID = "remote_sms"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Remote SMS",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            channel.description = "SMS send failures, forwarding problems"
            nm.createNotificationChannel(channel)
        } catch (t: Throwable) {
            Log.w(TAG, "channel setup failed: ${t.message}")
        }
    }

    fun notify(context: Context, id: Int, title: String, text: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            ensureChannel(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }
            builder
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
            nm.notify(id, builder.build())
        } catch (t: Throwable) {
            Log.w(TAG, "notify failed: ${t.message}")
        }
    }
}
