package com.aura.aura_ui.sms

import android.content.Context
import android.util.Log
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * The one place that decides what happens to an incoming SMS:
 * store -> loop check -> owner command? -> forward -> auto-reply.
 */
object RemoteSmsPipeline {

    private const val TAG = "RemoteSmsPipeline"

    val executor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "remote-sms-pipeline").apply { isDaemon = true }
    }

    fun handleIncoming(
        context: Context,
        sender: String,
        body: String,
        timestamp: Long,
        subscriptionId: Int
    ) {
        val app = context.applicationContext
        SmsConfig.init(app)
        SmsStore.init(app)

        // 1. Keep a local copy so LIST works.
        SmsStore.add(SmsRecord(sender, body, timestamp, incoming = true, subscriptionId = subscriptionId))

        // 2. Loop guard: never act on our own replies or anything we just sent.
        if (RemoteSmsManager.isOwnOutgoing(body)) {
            Log.i(TAG, "ignoring echo of our own outgoing SMS")
            return
        }

        // 3. Owner commands. Whitelisted number only; nothing else can command the app.
        if (SmsConfig.isOwner(sender) && RemoteCommandProcessor.looksLikeCommand(body)) {
            Log.i(TAG, "owner command from $sender")
            RemoteCommandProcessor.handle(app, body)
            return
        }

        // 4. Forward to webhook / Telegram (OTP messages are filtered inside).
        if (SmsConfig.forwardingEnabled) {
            SmsForwarder.forward(app, sender, body, timestamp, subscriptionId)
        }

        // 5. Keyword auto-reply with per-sender cooldown.
        AutoReplyEngine.maybeReply(app, sender, body)
    }
}
