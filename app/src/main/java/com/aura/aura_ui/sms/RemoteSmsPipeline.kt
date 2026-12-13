package com.aura.aura_ui.sms

import android.content.Context
import android.util.Log
import java.util.concurrent.ExecutorService

/**
 * The one place that decides what happens to an incoming SMS:
 * store -> loop check -> owner command? -> forward -> auto-reply.
 */
object RemoteSmsPipeline {

    private const val TAG = "RemoteSmsPipeline"

    // Bounded queue: a flood of incoming SMS must not grow memory without
    // limit behind a slow command; excess is dropped, never queued forever.
    val executor: ExecutorService = java.util.concurrent.ThreadPoolExecutor(
        1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
        java.util.concurrent.ArrayBlockingQueue(64),
        { r -> Thread(r, "remote-sms-pipeline").apply { isDaemon = true } },
        java.util.concurrent.ThreadPoolExecutor.DiscardPolicy(),
    )

    private const val MAX_COMMAND_AGE_MS = 30 * 60_000L
    private const val MAX_CLOCK_SKEW_MS = 5 * 60_000L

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
            // Freshness: an SMS delivered hours late (phone was off) must
            // not fire SEND/RING/LOCK now as if it just arrived.
            val ageMs = System.currentTimeMillis() - timestamp
            if (ageMs > MAX_COMMAND_AGE_MS || ageMs < -MAX_CLOCK_SKEW_MS) {
                Log.w(TAG, "stale owner command ignored (age ${ageMs}ms)")
                return
            }
            Log.i(TAG, "owner command received")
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
