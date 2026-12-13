package com.aura.aura_ui.sms

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Forwards incoming SMS to a webhook and/or a Telegram bot, with a persisted
 * offline queue and exponential-backoff retries.
 *
 * Queue item shape: {from, body, ts, sub, attempts, nextAt, webhookDone, telegramDone}
 */
object SmsForwarder {

    private const val TAG = "SmsForwarder"
    private const val MAX_ATTEMPTS = 5
    private const val MAX_QUEUE = 200
    private const val RETRY_BASE_MS = 60_000L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val TELEGRAM_MAX_CHARS = 3500
    private const val RETRY_ALARM_REQUEST = 7301
    private const val MAX_BODY_CHARS = 8_000

    private val worker: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "remote-sms-forward").apply { isDaemon = true }
    }

    @Volatile
    private var flushing = false

    /**
     * Guards every queue read-modify-write. enqueue() runs on the SMS
     * receiver thread while flushBlocking() rewrites the whole queue from
     * its snapshot on the worker — without this lock an SMS arriving
     * mid-flush was silently overwritten (lost forward).
     */
    private val queueLock = Any()

    @Volatile
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    // ------------------------------------------------------------------ public

    fun forward(
        context: Context,
        sender: String,
        body: String,
        timestamp: Long,
        subscriptionId: Int
    ) {
        val app = context.applicationContext
        if (SmsKeywords.looksLikeOtp(body) && !SmsConfig.forwardOtpMessages) {
            Log.i(TAG, "OTP-like SMS not forwarded (forwardOtpMessages is off)")
            return
        }
        if (SmsConfig.webhookUrl.isBlank() && !telegramConfigured()) {
            Log.i(TAG, "no webhook / telegram configured")
            return
        }
        val item = JSONObject()
            .put("from", sender)
            .put("body", body.take(MAX_BODY_CHARS))
            .put("ts", timestamp)
            .put("sub", subscriptionId)
            .put("attempts", 0)
            .put("nextAt", 0L)
            .put("webhookDone", false)
            .put("telegramDone", false)
        enqueue(item)
        flushAsync(app)
    }

    fun flushAsync(context: Context) {
        val app = context.applicationContext
        worker.execute {
            try {
                flushBlocking(app)
            } catch (t: Throwable) {
                Log.e(TAG, "flush failed", t)
            }
        }
    }

    /** Runs on the caller's thread; used by the retry receiver and boot receiver. */
    fun flushBlocking(context: Context) {
        SmsConfig.init(context)
        if (!SmsConfig.forwardingEnabled) {
            // Turned off after enqueue: queued messages must not leak out
            // through the retry alarm / network watcher.
            Log.i(TAG, "forwarding is OFF, queue held")
            return
        }
        if (!hasNetwork(context)) {
            Log.i(TAG, "no network, retry later")
            scheduleRetry(context, RETRY_BASE_MS)
            return
        }
        val queue = synchronized(queueLock) { SmsConfig.queue() }
        if (queue.length() == 0) return
        synchronized(queueLock) {
            if (flushing) return
            flushing = true
        }
        try {
            val remaining = JSONArray()
            var needRetry = false
            var earliestRetry = Long.MAX_VALUE
            val now = System.currentTimeMillis()

            for (i in 0 until queue.length()) {
                val item = queue.optJSONObject(i) ?: continue
                // OTP toggle may have been switched OFF after enqueue.
                if (SmsKeywords.looksLikeOtp(item.optString("body")) &&
                    !SmsConfig.forwardOtpMessages
                ) {
                    Log.i(TAG, "dropping queued OTP-like SMS (forwardOtpMessages is off)")
                    continue
                }
                val nextAt = item.optLong("nextAt", 0L)
                if (nextAt > now) {
                    remaining.put(item)
                    earliestRetry = minOf(earliestRetry, nextAt)
                    needRetry = true
                    continue
                }
                if (deliver(context, item)) {
                    Log.i(TAG, "forwarded SMS")
                    continue
                }
                val attempts = item.optInt("attempts", 0) + 1
                if (attempts >= MAX_ATTEMPTS) {
                    Log.w(TAG, "dropping SMS after $attempts attempts")
                    SmsNotifier.notify(
                        context,
                        9201,
                        "SMS forward failed",
                        "Dropped a message from ${item.optString("from")} after $attempts attempts."
                    )
                    continue
                }
                val delay = RETRY_BASE_MS * (1L shl (attempts - 1).coerceIn(0, 5))
                item.put("attempts", attempts)
                // Keep a server-provided Retry-After if it is later.
                val backoffAt = System.currentTimeMillis() + delay
                if (item.optLong("nextAt", 0L) < backoffAt) {
                    item.put("nextAt", backoffAt)
                }
                remaining.put(item)
                earliestRetry = minOf(earliestRetry, item.optLong("nextAt"))
                needRetry = true
            }

            // Merge back under the lock: items enqueued while this flush
            // was delivering are not in [remaining] and must survive.
            synchronized(queueLock) {
                val current = SmsConfig.queue()
                val snapshotKeys = (0 until queue.length())
                    .mapNotNull { queue.optJSONObject(it)?.let(::itemKey) }
                    .toMutableSet()
                for (i in 0 until current.length()) {
                    val item = current.optJSONObject(i) ?: continue
                    if (!snapshotKeys.remove(itemKey(item))) remaining.put(item)
                }
                while (remaining.length() > MAX_QUEUE) remaining.remove(0)
                SmsConfig.saveQueue(remaining)
            }

            if (needRetry) {
                val wait = if (earliestRetry == Long.MAX_VALUE) RETRY_BASE_MS
                else (earliestRetry - System.currentTimeMillis()).coerceAtLeast(30_000L)
                scheduleRetry(context, wait)
            }
        } finally {
            synchronized(queueLock) { flushing = false }
        }
    }

    fun startNetworkWatch(context: Context) {
        if (networkCallback != null) return
        val app = context.applicationContext
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                Log.i(TAG, "network available, flushing queue")
                flushAsync(app)
            }
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
        } catch (t: Throwable) {
            Log.w(TAG, "network watch failed: ${t.message}")
        }
    }

    // ---------------------------------------------------------------- delivery

    private fun deliver(context: Context, item: JSONObject): Boolean {
        val webhook = SmsConfig.webhookUrl
        if (webhook.isNotBlank() && !item.optBoolean("webhookDone", false)) {
            if (!isHttpsWebhook(webhook)) {
                // SMS bodies (possibly OTPs, when the user enabled them)
                // must never travel over cleartext http.
                Log.w(TAG, "webhook is not https, refusing to forward")
                item.put("webhookDone", true)
            } else if (postJson(webhook, buildWebhookPayload(item).toString()).ok) {
                item.put("webhookDone", true)
            }
        }

        val token = SmsConfig.telegramBotToken
        val chat = SmsConfig.telegramChatId
        if (token.isNotBlank() && chat.isNotBlank() && !item.optBoolean("telegramDone", false)) {
            val url = "https://api.telegram.org/bot$token/sendMessage"
            // Chunk instead of truncating: the tail of a long SMS is data
            // the owner asked to receive. Progress is stored per item so a
            // retry resumes instead of duplicating earlier chunks.
            val chunks = telegramChunks(buildTelegramText(item), TELEGRAM_MAX_CHARS)
            var sent = item.optInt("telegramChunksDone", 0).coerceIn(0, chunks.size)
            var allSent = true
            while (sent < chunks.size) {
                val payload = JSONObject()
                    .put("chat_id", chat)
                    .put("text", chunks[sent])
                    .put("disable_web_page_preview", true)
                val result = postJson(url, payload.toString())
                if (!result.ok) {
                    item.put("telegramChunksDone", sent)
                    if (result.retryAfterMs != null) {
                        item.put("nextAt", System.currentTimeMillis() + result.retryAfterMs)
                    }
                    allSent = false
                    break
                }
                sent++
            }
            if (allSent) item.put("telegramDone", true)
        }

        val webhookOk = webhook.isBlank() || item.optBoolean("webhookDone", false)
        val telegramOk = token.isBlank() || chat.isBlank() || item.optBoolean("telegramDone", false)
        return webhookOk && telegramOk
    }

    /** https only, with a host. Loopback http stays refused: use https. */
    internal fun isHttpsWebhook(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.lowercase().startsWith("https://")) return false
        val host = trimmed.substring(8).substringBefore('/').substringBefore('?')
            .substringAfter('@').substringBefore(':')
        return host.isNotBlank() && host.none { it.isWhitespace() }
    }

    private fun buildWebhookPayload(item: JSONObject): JSONObject {
        val ts = item.optLong("ts", System.currentTimeMillis())
        return JSONObject()
            .put("event", "sms_received")
            .put("from", item.optString("from"))
            .put("body", item.optString("body"))
            .put("timestamp", ts)
            .put("timestampIso", isoTime(ts))
            .put("subscriptionId", item.optInt("sub", -1))
            .put("device", Build.MODEL ?: "")
    }

    private fun buildTelegramText(item: JSONObject): String {
        val from = item.optString("from")
        val ts = item.optLong("ts", System.currentTimeMillis())
        return "SMS from $from (${isoTime(ts)})\n\n${item.optString("body")}"
    }

    private class PostResult(val ok: Boolean, val retryAfterMs: Long? = null)

    private fun postJson(url: String, json: String): PostResult {
        var connection: HttpURLConnection? = null
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            connection = c
            c.requestMethod = "POST"
            c.connectTimeout = CONNECT_TIMEOUT_MS
            c.readTimeout = READ_TIMEOUT_MS
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("User-Agent", "RemoteSms/1.0 (Android)")
            val bytes = json.toByteArray(Charsets.UTF_8)
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            if (code in 200..299) {
                PostResult(true)
            } else {
                // Never log the URL: the Telegram form embeds the bot token.
                Log.w(TAG, "forward POST -> HTTP $code")
                val retryAfter = if (code == 429) {
                    c.getHeaderField("Retry-After")?.toLongOrNull()
                        ?.let { (it * 1000L).coerceIn(5_000L, 15 * 60_000L) }
                } else {
                    null
                }
                PostResult(false, retryAfter)
            }
        } catch (t: Throwable) {
            // Exception messages can embed the URL (and the bot token in it).
            Log.w(TAG, "forward POST failed: ${t.javaClass.simpleName}")
            PostResult(false)
        } finally {
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                Log.w(TAG, "disconnect failed: ${t.message}")
            }
        }
    }

    // ----------------------------------------------------------------- helpers

    private fun enqueue(item: JSONObject) {
        synchronized(queueLock) {
            val queue = SmsConfig.queue()
            queue.put(item)
            while (queue.length() > MAX_QUEUE) queue.remove(0)
            SmsConfig.saveQueue(queue)
        }
    }

    /** Identity of a queue item for the flush merge-back (from+ts+body). */
    private fun itemKey(item: JSONObject): String =
        item.optString("from") + "|" + item.optLong("ts", 0L) + "|" +
            item.optString("body").hashCode()

    private fun telegramConfigured(): Boolean =
        SmsConfig.telegramBotToken.isNotBlank() && SmsConfig.telegramChatId.isNotBlank()

    private fun hasNetwork(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val network = cm?.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (t: Throwable) {
            Log.w(TAG, "network check failed: ${t.message}")
            true
        }
    }

    private fun scheduleRetry(context: Context, delayMs: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, RemoteSmsRetryReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context.applicationContext,
            RETRY_ALARM_REQUEST,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            am.set(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + delayMs.coerceAtLeast(15_000L), pi)
        } catch (t: Throwable) {
            Log.w(TAG, "retry alarm failed: ${t.message}")
        }
    }

    private fun isoTime(ts: Long): String {
        return try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).format(Date(ts))
        } catch (t: Throwable) {
            ts.toString()
        }
    }
}

/** Cheap OTP detector so verification codes stay on the phone by default. */
object SmsKeywords {

    private val OTP_WORDS = arrayOf(
        "otp", "one time password", "one-time password", "verification code",
        "verification otp", "login code", "authentication code", "security code",
        "do not share", "do not disclose", "valid for", "expires in"
    )

    private val CODE_PATTERN = Regex("\\b\\d{4,8}\\b")

    fun looksLikeOtp(body: String): Boolean {
        if (body.isBlank()) return false
        val lower = body.lowercase(Locale.US)
        for (word in OTP_WORDS) {
            if (lower.contains(word)) return true
        }
        val hasCode = CODE_PATTERN.containsMatchIn(body)
        return hasCode && (lower.contains("code") || lower.contains("pin") || lower.contains("otp"))
    }
}
