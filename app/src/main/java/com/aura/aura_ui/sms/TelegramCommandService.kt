package com.aura.aura_ui.sms

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.aura.aura_ui.compat.ForegroundServiceCompat
import com.aura.aura_ui.compat.ForegroundServiceCompat.startForegroundSafely
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Telegram command channel: the same owner commands that arrive by SMS can
 * also be sent to the user's own Telegram bot, and replies come back in the
 * same chat via sendMessage.
 *
 * Mechanism: a light foreground service (specialUse type, like the wake-word
 * service) that long-polls Bot API getUpdates with a 45s timeout — only while
 * the "Telegram commands" toggle is ON and a bot token + chat id are saved.
 * WorkManager was rejected: its 15-minute minimum period makes commands feel
 * broken. The honest cost of long-polling is battery: the process and a TCP
 * connection stay alive and the radio wakes at least every poll cycle, like
 * a chat app without push. The settings toggle says so.
 *
 * Security rules (deliberate, do not relax):
 *  - Only messages whose chat.id exactly equals the saved chat id are
 *    commands. Every other chat is ignored silently — no reply, so the bot
 *    does not confirm anything to strangers.
 *  - The update offset is persisted (commit) BEFORE a command runs, so a
 *    crash or restart can lose a command but never run it twice.
 *  - First poll for a bot drains the backlog without executing: messages
 *    sent before the channel was enabled never fire commands.
 *  - No token is hardcoded; token/chat id come from Settings (SmsConfig).
 *  - Commands run through RemoteCommandProcessor on the SMS pipeline
 *    executor, so the existing rate limit is shared across channels.
 *
 * Every entry point is try/catch-guarded: this channel must never crash
 * the app, whatever Telegram or the network does.
 */
class TelegramCommandService : Service() {

    private val running = AtomicBoolean(false)

    @Volatile
    private var pollThread: Thread? = null

    /** Live getUpdates connection, disconnected on stop to unblock the read. */
    @Volatile
    private var activeConnection: HttpURLConnection? = null

    /** Replies are sent in order, off the command/pipeline threads. Bounded. */
    private val replyExecutor = java.util.concurrent.ThreadPoolExecutor(
        1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS,
        java.util.concurrent.ArrayBlockingQueue(32),
        { r -> Thread(r, "telegram-command-reply").apply { isDaemon = true } },
        java.util.concurrent.ThreadPoolExecutor.DiscardPolicy(),
    )

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // startForegroundService() contract: enter the foreground immediately,
        // even if we are about to stop because the config was just cleared.
        val foreground = try {
            startForegroundSafely(
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } catch (t: Throwable) {
            Log.w(TAG, "startForeground failed: ${t.message}")
            false
        }
        if (!foreground) {
            stopSelf()
            return START_NOT_STICKY
        }

        val configured = try {
            SmsConfig.init(this)
            SmsConfig.telegramCommandsConfigured()
        } catch (t: Throwable) {
            Log.w(TAG, "config check failed: ${t.message}")
            false
        }
        if (!configured) {
            Log.i(TAG, "telegram commands not configured, stopping")
            stopSelf()
            return START_NOT_STICKY
        }

        if (running.compareAndSet(false, true)) {
            pollThread = Thread({ pollLoop() }, "telegram-commands").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "telegram command polling started")
        }
        // Sticky: if the system kills us, it restarts the service and
        // onStartCommand re-checks the config before polling again.
        return START_STICKY
    }

    override fun onDestroy() {
        running.set(false)
        try {
            activeConnection?.disconnect()
        } catch (t: Throwable) {
            Log.w(TAG, "disconnect on destroy failed: ${t.message}")
        }
        try {
            pollThread?.interrupt()
        } catch (t: Throwable) {
            Log.w(TAG, "poll thread interrupt failed: ${t.message}")
        }
        try {
            // shutdown(), not shutdownNow(): already-queued replies still go out.
            replyExecutor.shutdown()
        } catch (t: Throwable) {
            Log.w(TAG, "reply executor shutdown failed: ${t.message}")
        }
        Log.i(TAG, "telegram command polling stopped")
        super.onDestroy()
    }

    // ------------------------------------------------------------- poll loop

    private fun pollLoop() {
        var backoffMs = BACKOFF_START_MS
        while (running.get()) {
            try {
                if (!SmsConfig.telegramCommandsConfigured()) {
                    Log.i(TAG, "telegram commands turned off, stopping service")
                    running.set(false)
                    stopSelf()
                    break
                }
                val token = SmsConfig.telegramBotToken
                ensureOffsetBelongsTo(token)

                val offset = SmsConfig.telegramUpdateOffset
                if (offset < 0L) {
                    // First poll for this bot: skip whatever is already queued
                    // so stale messages cannot execute as commands.
                    if (drainBacklog(token)) {
                        backoffMs = BACKOFF_START_MS
                    } else {
                        sleepQuietly(backoffMs)
                        backoffMs = nextBackoff(backoffMs)
                    }
                    continue
                }

                when (val result = fetchUpdates(token, offset)) {
                    is PollResult.Ok -> {
                        backoffMs = BACKOFF_START_MS
                        processUpdates(result.updates)
                    }
                    is PollResult.HttpError -> {
                        val waitMs = when {
                            result.code == 401 || result.code == 404 -> {
                                Log.w(TAG, "bot token rejected (HTTP ${result.code}); check Settings")
                                BAD_TOKEN_BACKOFF_MS
                            }
                            result.code == 409 -> {
                                Log.w(TAG, "getUpdates conflict (webhook or another poller?)")
                                CONFLICT_BACKOFF_MS
                            }
                            result.code == 429 -> result.retryAfterMs ?: CONFLICT_BACKOFF_MS
                            else -> backoffMs
                        }
                        sleepQuietly(waitMs)
                        backoffMs = nextBackoff(backoffMs)
                    }
                    is PollResult.Failed -> {
                        Log.w(TAG, "getUpdates failed: ${result.message}")
                        sleepQuietly(backoffMs)
                        backoffMs = nextBackoff(backoffMs)
                    }
                }
            } catch (t: Throwable) {
                if (!running.get()) break
                Log.w(TAG, "poll loop error: ${t.message}")
                sleepQuietly(backoffMs)
                backoffMs = nextBackoff(backoffMs)
            }
        }
        running.set(false)
    }

    /** A different bot token means a different update_id space: reset offset. */
    private fun ensureOffsetBelongsTo(token: String) {
        try {
            val fingerprint = fingerprint(token)
            if (SmsConfig.telegramOffsetFingerprint != fingerprint) {
                SmsConfig.telegramUpdateOffset = -1L
                SmsConfig.telegramOffsetFingerprint = fingerprint
            }
        } catch (t: Throwable) {
            Log.w(TAG, "offset fingerprint check failed: ${t.message}")
        }
    }

    private fun fingerprint(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    /**
     * offset=-1 returns only the newest pending update; persisting its id + 1
     * marks the whole backlog as seen without executing any of it.
     */
    private fun drainBacklog(token: String): Boolean {
        return when (val result = fetchUpdates(token, offset = -1L, timeoutSeconds = 0)) {
            is PollResult.Ok -> {
                var next = 0L
                val arr = result.updates
                for (i in 0 until arr.length()) {
                    val id = arr.optJSONObject(i)?.optLong("update_id", -1L) ?: -1L
                    if (id >= next) next = id + 1
                }
                SmsConfig.telegramUpdateOffset = next
                Log.i(TAG, "backlog drained, next offset $next")
                true
            }
            else -> false
        }
    }

    private fun processUpdates(updates: org.json.JSONArray) {
        val savedChatId = SmsConfig.telegramChatId.trim()
        for (i in 0 until updates.length()) {
            if (!running.get()) return
            val update = updates.optJSONObject(i) ?: continue
            val updateId = update.optLong("update_id", -1L)
            if (updateId >= 0L) {
                // Persist BEFORE dispatch: at-most-once. A crash may lose a
                // command; it must never replay one (SEND/RING twice).
                SmsConfig.telegramUpdateOffset = updateId + 1
            }
            try {
                val message = update.optJSONObject("message") ?: continue
                val chat = message.optJSONObject("chat")
                val chatId = chat?.optLong("id", Long.MIN_VALUE) ?: Long.MIN_VALUE
                if (chatId == Long.MIN_VALUE || chatId.toString() != savedChatId) {
                    // Not the owner's chat: ignore completely, never reply.
                    continue
                }
                // Private chats only: in a group, ANY member could otherwise
                // run owner commands through the saved chat id.
                if (chat?.optString("type", "") != "private") {
                    Log.w(TAG, "ignoring command from non-private chat")
                    continue
                }
                // Freshness: updates queued while polling was off must not
                // fire SEND/RING/LOCK when it is switched back on.
                val sentAtSec = message.optLong("date", 0L)
                if (sentAtSec > 0L) {
                    val ageMs = System.currentTimeMillis() - sentAtSec * 1000L
                    if (ageMs > MAX_COMMAND_AGE_MS || ageMs < -MAX_CLOCK_SKEW_MS) {
                        Log.w(TAG, "stale telegram command ignored")
                        continue
                    }
                }
                val text = message.optString("text", "").trim().take(MAX_COMMAND_CHARS)
                if (text.isEmpty()) continue
                val command = normalizeCommand(text) ?: continue
                if (!RemoteCommandProcessor.looksLikeCommand(command)) {
                    // Ordinary chat text in the owner's chat is not a command.
                    continue
                }
                Log.i(TAG, "telegram command: ${command.substringBefore(' ').uppercase(Locale.US)}")
                dispatch(command, savedChatId)
            } catch (t: Throwable) {
                Log.w(TAG, "update processing failed: ${t.message}")
            }
        }
    }

    /**
     * Accepts plain commands ("STATUS", "RING 30") and Telegram bot style
     * ("/status", "/status@MyBot"). "/start" maps to HELP so the bot answers
     * the first message every Telegram user sends it.
     */
    private fun normalizeCommand(text: String): String? {
        var body = text.trim()
        if (body.startsWith("/")) body = body.drop(1).trim()
        if (body.isEmpty()) return null
        val pieces = body.split(Regex("\\s+"), 2)
        val first = pieces[0].substringBefore('@')
        if (first.isEmpty()) return null
        val rest = if (pieces.size > 1) " " + pieces[1].trim() else ""
        return if (first.equals("START", ignoreCase = true)) "HELP" else first + rest
    }

    private fun dispatch(command: String, chatId: String) {
        val app = applicationContext
        val sink: (String) -> Unit = { replyText ->
            try {
                replyExecutor.execute { sendReply(chatId, replyText) }
            } catch (t: Throwable) {
                Log.w(TAG, "reply queue failed: ${t.message}")
            }
        }
        try {
            // Same executor as incoming SMS: commands from both channels are
            // serialized and share the processor's rate limit.
            RemoteSmsPipeline.executor.execute {
                try {
                    RemoteCommandProcessor.handle(app, command, sink)
                } catch (t: Throwable) {
                    Log.e(TAG, "telegram command failed", t)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "command dispatch failed: ${t.message}")
        }
    }

    // ------------------------------------------------------------ Bot API I/O

    private sealed class PollResult {
        class Ok(val updates: org.json.JSONArray) : PollResult()
        class HttpError(val code: Int, val retryAfterMs: Long?) : PollResult()
        class Failed(val message: String) : PollResult()
    }

    private fun fetchUpdates(
        token: String,
        offset: Long,
        timeoutSeconds: Int = LONG_POLL_SECONDS
    ): PollResult {
        var connection: HttpURLConnection? = null
        return try {
            val allowed = URLEncoder.encode("[\"message\"]", "UTF-8")
            val url = "https://api.telegram.org/bot$token/getUpdates" +
                "?offset=$offset&timeout=$timeoutSeconds&allowed_updates=$allowed"
            val c = URL(url).openConnection() as HttpURLConnection
            connection = c
            activeConnection = c
            c.requestMethod = "GET"
            c.connectTimeout = CONNECT_TIMEOUT_MS
            // Read timeout must outlive the server-side long-poll hold.
            c.readTimeout = (timeoutSeconds + READ_TIMEOUT_GRACE_SECONDS) * 1000
            c.setRequestProperty("User-Agent", "RemoteSms/1.0 (Android)")
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.use { input ->
                val buffer = ByteArray(16_384)
                val out = java.io.ByteArrayOutputStream()
                while (out.size() < MAX_RESPONSE_BYTES) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, minOf(read, MAX_RESPONSE_BYTES - out.size()))
                }
                out.toString(Charsets.UTF_8.name())
            } ?: ""
            if (code !in 200..299) {
                return PollResult.HttpError(code, parseRetryAfterMs(body))
            }
            val json = JSONObject(body)
            if (!json.optBoolean("ok", false)) {
                val errorCode = json.optInt("error_code", code)
                return PollResult.HttpError(errorCode, parseRetryAfterMs(body))
            }
            PollResult.Ok(json.optJSONArray("result") ?: org.json.JSONArray())
        } catch (t: Throwable) {
            PollResult.Failed(t.javaClass.simpleName)
        } finally {
            if (activeConnection === connection) activeConnection = null
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                Log.w(TAG, "getUpdates disconnect failed: ${t.message}")
            }
        }
    }

    private fun parseRetryAfterMs(body: String): Long? {
        return try {
            val seconds = JSONObject(body)
                .optJSONObject("parameters")
                ?.optLong("retry_after", -1L) ?: -1L
            if (seconds > 0) (seconds * 1000L).coerceAtMost(MAX_RETRY_AFTER_MS) else null
        } catch (t: Throwable) {
            null
        }
    }

    /** sendMessage back to the owner's chat; long replies are chunked. */
    private fun sendReply(chatId: String, text: String) {
        try {
            if (!SmsConfig.telegramCommandsConfigured()) return
            if (chatId != SmsConfig.telegramChatId.trim()) return
            val token = SmsConfig.telegramBotToken
            if (token.isBlank() || chatId.isBlank()) return
            val prefix = SmsConfig.replyPrefix
            val body = if (prefix.isBlank()) text else "$prefix $text"
            for (chunk in telegramChunks(body, TELEGRAM_MAX_CHARS)) {
                if (!postSendMessage(token, chatId, chunk)) {
                    Log.w(TAG, "telegram reply send failed")
                    return
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "telegram reply failed: ${t.message}")
        }
    }

    private fun postSendMessage(token: String, chatId: String, text: String): Boolean {
        var connection: HttpURLConnection? = null
        return try {
            val payload = JSONObject()
                .put("chat_id", chatId)
                .put("text", text)
                .put("disable_web_page_preview", true)
                .toString()
            val c = URL("https://api.telegram.org/bot$token/sendMessage")
                .openConnection() as HttpURLConnection
            connection = c
            c.requestMethod = "POST"
            c.connectTimeout = CONNECT_TIMEOUT_MS
            c.readTimeout = SEND_READ_TIMEOUT_MS
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            c.setRequestProperty("User-Agent", "RemoteSms/1.0 (Android)")
            val bytes = payload.toByteArray(Charsets.UTF_8)
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode
            if (code !in 200..299) Log.w(TAG, "sendMessage -> HTTP $code")
            code in 200..299
        } catch (t: Throwable) {
            Log.w(TAG, "sendMessage failed: ${t.javaClass.simpleName}")
            false
        } finally {
            try {
                connection?.disconnect()
            } catch (t: Throwable) {
                Log.w(TAG, "sendMessage disconnect failed: ${t.message}")
            }
        }
    }

    // ------------------------------------------------------------- notification

    private fun buildNotification(): Notification {
        ensureChannel()
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("Telegram commands ON")
            .setContentText("Listening for Iris bot commands — uses extra battery")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
        try {
            val launch = packageManager.getLaunchIntentForPackage(packageName)
            if (launch != null) {
                val pi = PendingIntent.getActivity(
                    this,
                    0,
                    launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.setContentIntent(pi)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "notification intent failed: ${t.message}")
        }
        return builder.build()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Telegram commands",
                NotificationManager.IMPORTANCE_LOW
            )
            channel.description = "Shown while Iris polls the Telegram bot for owner commands"
            nm.createNotificationChannel(channel)
        } catch (t: Throwable) {
            Log.w(TAG, "channel setup failed: ${t.message}")
        }
    }

    private fun sleepQuietly(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (t: InterruptedException) {
            // Stop requested; the loop condition decides what happens next.
        } catch (t: Throwable) {
            Log.w(TAG, "sleep failed: ${t.message}")
        }
    }

    private fun nextBackoff(current: Long): Long =
        (current * 2).coerceAtMost(BACKOFF_MAX_MS)

    companion object {
        private const val TAG = "TelegramCommands"
        private const val CHANNEL_ID = "telegram_commands"
        private const val NOTIFICATION_ID = 4713

        // 45s server hold: Telegram returns the instant an update arrives,
        // so command latency is unchanged, while idle radio wake-ups drop
        // ~44% versus the old 25s cycle. Read timeout adds grace on top.
        private const val LONG_POLL_SECONDS = 45
        private const val READ_TIMEOUT_GRACE_SECONDS = 15
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val SEND_READ_TIMEOUT_MS = 15_000
        private const val TELEGRAM_MAX_CHARS = 3500

        private const val BACKOFF_START_MS = 5_000L
        private const val BACKOFF_MAX_MS = 60_000L
        private const val CONFLICT_BACKOFF_MS = 60_000L
        private const val BAD_TOKEN_BACKOFF_MS = 5 * 60_000L
        private const val MAX_RETRY_AFTER_MS = 5 * 60_000L
        private const val MAX_COMMAND_AGE_MS = 15 * 60_000L
        private const val MAX_CLOCK_SKEW_MS = 5 * 60_000L
        private const val MAX_COMMAND_CHARS = 2_000
        private const val MAX_RESPONSE_BYTES = 1_048_576

        /**
         * Start polling if (and only if) the toggle is ON and token + chat id
         * are saved; otherwise make sure the service is stopped. Safe to call
         * from anywhere (app start, boot, settings save) — a refused
         * foreground start degrades to "not polling until next sync".
         */
        fun syncState(context: Context) {
            try {
                val app = context.applicationContext
                SmsConfig.init(app)
                if (SmsConfig.telegramCommandsConfigured()) {
                    ForegroundServiceCompat.startSafely(
                        app,
                        Intent(app, TelegramCommandService::class.java)
                    )
                } else {
                    app.stopService(Intent(app, TelegramCommandService::class.java))
                }
            } catch (t: Throwable) {
                Log.w(TAG, "syncState failed: ${t.message}")
            }
        }
    }
}

/**
 * Split [text] into chunks of at most [maxChars] UTF-16 units without ever
 * splitting a surrogate pair — a chunk ending on a lone high surrogate
 * (half an emoji) is rejected/mangled by the Bot API. Pure; unit-tested.
 */
internal fun telegramChunks(text: String, maxChars: Int): List<String> {
    require(maxChars >= 2) { "maxChars must fit a surrogate pair" }
    if (text.isEmpty()) return emptyList()
    val chunks = mutableListOf<String>()
    var start = 0
    while (start < text.length) {
        var end = minOf(start + maxChars, text.length)
        if (end < text.length && text[end - 1].isHighSurrogate()) end--
        chunks += text.substring(start, end)
        start = end
    }
    return chunks
}
