package com.aura.aura_ui.sms

import android.content.Context
import android.util.Log

/**
 * The only class the rest of the app needs to touch.
 *
 *   RemoteSmsManager.init(this)
 *   RemoteSmsManager.setOwner(ownerNumber) // set from Settings only; no default
 *   RemoteSmsManager.setWebhook("https://example.com/sms")
 *   RemoteSmsManager.sendSms(number, "hello")
 */
object RemoteSmsManager {

    private const val TAG = "RemoteSmsManager"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var initialized = false

    /**
     * Idempotent and thread-safe: AuraApplication now defers this to an IO
     * coroutine (startup must not block on prefs/channel/network-callback
     * setup), while Settings still calls it synchronously on entry. Whichever
     * runs first performs the work; later calls return immediately instead of
     * re-registering watchers, re-flushing the queue and re-syncing Telegram.
     */
    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val app = context.applicationContext
            appContext = app
            SmsConfig.init(app)
            SmsStore.init(app)
            SmsNotifier.ensureChannel(app)
            SmsForwarder.startNetworkWatch(app)
            SmsForwarder.flushAsync(app)
            // Telegram command channel: polls only if its toggle is ON and a bot
            // token + chat id are saved; otherwise this stops the service.
            TelegramCommandService.syncState(app)
            initialized = true
            Log.i(TAG, "Remote SMS ready")
        }
    }

    fun isInitialized(): Boolean = appContext != null

    private fun ctx(): Context = appContext
        ?: throw IllegalStateException("RemoteSmsManager.init(context) was not called")

    // ---------------------------------------------------------------- sending

    fun sendSms(to: String, text: String): SmsSender.Result =
        SmsSender.send(ctx(), to, text)

    fun sendSms(context: Context, to: String, text: String, subscriptionId: Int): SmsSender.Result =
        SmsSender.send(context, to, text, subscriptionId)

    /** Subscription ids for a SIM picker: (id, carrier label). */
    fun sims(): List<Pair<Int, String>> = SmsSender.activeSubscriptions(ctx())

    // ----------------------------------------------------------------- config

    fun setOwner(number: String) {
        SmsConfig.ownerNumber = number
    }

    fun owner(): String = SmsConfig.ownerNumber

    fun setWebhook(url: String) {
        SmsConfig.webhookUrl = url
    }

    fun setTelegram(botToken: String, chatId: String) {
        SmsConfig.telegramBotToken = botToken
        SmsConfig.telegramChatId = chatId
    }

    fun setForwarding(enabled: Boolean) {
        SmsConfig.forwardingEnabled = enabled
    }

    /** Toggle the Telegram command channel and start/stop polling to match. */
    fun setTelegramCommandsEnabled(enabled: Boolean) {
        SmsConfig.telegramCommandsEnabled = enabled
        if (isInitialized()) TelegramCommandService.syncState(ctx())
    }

    fun setForwardOtp(enabled: Boolean) {
        SmsConfig.forwardOtpMessages = enabled
    }

    fun setAutoReplyEnabled(enabled: Boolean) {
        SmsConfig.autoReplyEnabled = enabled
    }

    fun addAutoReplyRule(keyword: String, reply: String) {
        SmsConfig.addRule(keyword, reply)
    }

    fun clearAutoReplyRules() {
        SmsConfig.clearRules()
    }

    fun setReplyPrefix(prefix: String) {
        SmsConfig.replyPrefix = prefix
    }

    // ------------------------------------------------------------------ state

    fun status(): String = buildString {
        append(SmsConfig.summary()).append('\n')
        append("Stored SMS: ").append(SmsStore.count()).append('\n')
        append("Queued forwards: ").append(SmsConfig.queue().length())
    }

    fun recentMessages(limit: Int): List<SmsRecord> = SmsStore.recent(limit)

    fun flushQueue() {
        if (isInitialized()) SmsForwarder.flushAsync(ctx())
    }

    // -------------------------------------------------------- loop protection

    /** Called by SmsSender for every outgoing message. */
    fun noteOutgoing(body: String) {
        if (SmsConfig.isInitialized()) SmsConfig.noteOutgoing(body)
    }

    /** True for our own replies and anything we sent in the last few minutes. */
    fun isOwnOutgoing(body: String): Boolean {
        if (!SmsConfig.isInitialized()) return false
        val prefix = SmsConfig.replyPrefix
        if (prefix.isNotBlank() && body.trimStart().startsWith(prefix)) return true
        return SmsConfig.isRecentOutgoing(body)
    }
}
