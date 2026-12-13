package com.aura.aura_ui.sms

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import com.aura.aura_ui.data.preferences.safeBoolean
import com.aura.aura_ui.data.preferences.safeInt
import com.aura.aura_ui.data.preferences.safeLong
import com.aura.aura_ui.data.preferences.safeString

/**
 * Every Remote SMS setting lives in one SharedPreferences file.
 * No database, no Room, no DataStore dependency.
 */
object SmsConfig {

    private const val TAG = "SmsConfig"
    const val PREFS_NAME = "remote_sms_config"

    // Keys
    private const val KEY_OWNER = "owner_number"
    private const val KEY_WEBHOOK = "webhook_url"
    private const val KEY_TG_TOKEN = "telegram_bot_token"
    private const val KEY_TG_CHAT = "telegram_chat_id"
    private const val KEY_FORWARD_ENABLED = "forward_enabled"
    private const val KEY_FORWARD_OTP = "forward_otp"
    private const val KEY_AUTO_REPLY_ENABLED = "auto_reply_enabled"
    private const val KEY_AUTO_REPLY_RULES = "auto_reply_rules"
    private const val KEY_AUTO_REPLY_COOLDOWN = "auto_reply_cooldown_minutes"
    private const val KEY_AUTO_REPLY_LAST = "auto_reply_last_sent"
    private const val KEY_SEND_SUB_ID = "send_subscription_id"
    private const val KEY_REPLY_PREFIX = "reply_prefix"
    private const val KEY_RECENT_OUT = "recent_outgoing"
    private const val KEY_QUEUE = "forward_queue"
    private const val KEY_COMMAND_LOG = "command_log"
    private const val KEY_TG_COMMANDS_ENABLED = "telegram_commands_enabled"
    private const val KEY_TG_UPDATE_OFFSET = "telegram_update_offset"
    private const val KEY_TG_OFFSET_FINGERPRINT = "telegram_offset_token_fingerprint"

    const val DEFAULT_REPLY_PREFIX = "[RSMS]"
    const val DEFAULT_COOLDOWN_MINUTES = 60
    private const val MAX_RECENT_OUTGOING = 20
    private const val MAX_LAST_REPLY_ENTRIES = 50
    private const val ECHO_WINDOW_MS = 5 * 60 * 1000L
    private const val MAX_RULES = 50
    private const val MAX_QUEUE_ITEMS = 200

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext
                        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    migratePlaintextSecrets()
                }
            }
        }
    }

    fun isInitialized(): Boolean = prefs != null

    /** One-time upgrade: token/webhook written by older builds sit in plaintext. */
    private fun migratePlaintextSecrets() {
        val store = prefs ?: return
        for (key in listOf(KEY_TG_TOKEN, KEY_WEBHOOK)) {
            val stored = store.safeString(key, "") ?: ""
            if (stored.isNotEmpty() && !SmsSecretCipher.isEncrypted(stored)) {
                SmsSecretCipher.encrypt(stored)?.let { encrypted ->
                    store.edit().putString(key, encrypted).commit()
                }
            }
        }
    }

    private fun readSecret(key: String): String =
        SmsSecretCipher.decryptOrEmpty(p().safeString(key, "") ?: "")

    private fun writeSecret(key: String, value: String) {
        val clean = value.trim()
        // commit(): a freshly saved token must survive an immediate kill.
        val stored = if (clean.isEmpty()) "" else SmsSecretCipher.encrypt(clean) ?: clean
        p().edit().putString(key, stored).commit()
    }

    private fun p(): SharedPreferences =
        prefs ?: throw IllegalStateException(
            "RemoteSmsManager.init(context) must be called before using SmsConfig"
        )

    // ------------------------------------------------------------------ owner

    var ownerNumber: String
        get() = p().safeString(KEY_OWNER, "") ?: ""
        set(value) {
            // commit(): the owner number is the command whitelist; losing it
            // to a kill right after saving silently disables remote control.
            p().edit().putString(KEY_OWNER, SmsNumbers.normalize(value)).commit()
        }

    fun hasOwner(): Boolean = ownerNumber.isNotEmpty()

    fun isOwner(sender: String): Boolean {
        val owner = ownerNumber
        if (owner.isEmpty()) return false
        return SmsNumbers.same(sender, owner)
    }

    // ------------------------------------------------------------- forwarding

    var webhookUrl: String
        get() = readSecret(KEY_WEBHOOK)
        set(value) = writeSecret(KEY_WEBHOOK, value)

    var telegramBotToken: String
        get() = readSecret(KEY_TG_TOKEN)
        set(value) = writeSecret(KEY_TG_TOKEN, value)

    var telegramChatId: String
        get() = p().safeString(KEY_TG_CHAT, "") ?: ""
        set(value) {
            p().edit().putString(KEY_TG_CHAT, value.trim()).apply()
        }

    var forwardingEnabled: Boolean
        get() = p().safeBoolean(KEY_FORWARD_ENABLED, false)
        set(value) {
            p().edit().putBoolean(KEY_FORWARD_ENABLED, value).apply()
        }

    // -------------------------------------------------------- telegram commands

    /**
     * OFF by default. When ON (and bot token + chat id are set),
     * TelegramCommandService long-polls getUpdates and runs the same owner
     * commands that arrive by SMS. Polling keeps the process + radio awake,
     * so it costs battery — the settings screen says so next to the toggle.
     */
    var telegramCommandsEnabled: Boolean
        get() = p().safeBoolean(KEY_TG_COMMANDS_ENABLED, false)
        set(value) {
            p().edit().putBoolean(KEY_TG_COMMANDS_ENABLED, value).apply()
        }

    /** True only when the Telegram command channel may poll at all. */
    fun telegramCommandsConfigured(): Boolean =
        telegramCommandsEnabled && telegramBotToken.isNotBlank() && telegramChatId.isNotBlank()

    /**
     * Next getUpdates offset, persisted so commands never run twice across
     * app restarts. -1 means "never polled this bot": the service first
     * drains the backlog without executing anything, so old messages sent
     * before the channel was enabled cannot fire commands.
     */
    var telegramUpdateOffset: Long
        get() = p().safeLong(KEY_TG_UPDATE_OFFSET, -1L)
        set(value) {
            // commit(), not apply(): a crash right after dispatch must not
            // resurrect an already-run command on the next poll.
            p().edit().putLong(KEY_TG_UPDATE_OFFSET, value).commit()
        }

    /**
     * Hash of the bot token the stored offset belongs to. A different bot
     * has its own update_id space, so a token change resets the offset.
     */
    var telegramOffsetFingerprint: String
        get() = p().safeString(KEY_TG_OFFSET_FINGERPRINT, "") ?: ""
        set(value) {
            p().edit().putString(KEY_TG_OFFSET_FINGERPRINT, value).apply()
        }

    /** Off by default: OTP and verification codes never leave the phone. */
    var forwardOtpMessages: Boolean
        get() = p().safeBoolean(KEY_FORWARD_OTP, false)
        set(value) {
            p().edit().putBoolean(KEY_FORWARD_OTP, value).apply()
        }

    // -------------------------------------------------------------- auto reply

    var autoReplyEnabled: Boolean
        get() = p().safeBoolean(KEY_AUTO_REPLY_ENABLED, false)
        set(value) {
            p().edit().putBoolean(KEY_AUTO_REPLY_ENABLED, value).apply()
        }

    /** Per-sender cooldown so one person cannot make the app spam them. */
    var autoReplyCooldownMinutes: Int
        get() = p().safeInt(KEY_AUTO_REPLY_COOLDOWN, DEFAULT_COOLDOWN_MINUTES)
        set(value) {
            p().edit().putInt(KEY_AUTO_REPLY_COOLDOWN, value.coerceIn(1, 7 * 24 * 60)).apply()
        }

    fun rules(): MutableList<AutoReplyRule> {
        val raw = p().safeString(KEY_AUTO_REPLY_RULES, "[]") ?: "[]"
        val out = mutableListOf<AutoReplyRule>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rule = AutoReplyRule.fromJson(o)
                if (rule.keyword.isNotBlank()) out.add(rule)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "rules() parse failed: ${t.message}")
        }
        return out
    }

    @Synchronized
    fun saveRules(list: List<AutoReplyRule>) {
        val arr = JSONArray()
        for (rule in list) arr.put(rule.toJson())
        p().edit().putString(KEY_AUTO_REPLY_RULES, arr.toString()).apply()
    }

    @Synchronized
    fun addRule(keyword: String, reply: String, caseSensitive: Boolean = false) {
        if (keyword.isBlank() || reply.isBlank()) return
        val list = rules()
        if (list.size >= MAX_RULES) return
        list.add(
            AutoReplyRule(
                keyword.trim().take(80), reply.trim().take(500), caseSensitive, true,
            ),
        )
        saveRules(list)
    }

    fun clearRules() {
        p().edit().putString(KEY_AUTO_REPLY_RULES, "[]").apply()
    }

    fun lastAutoReplyAt(sender: String): Long {
        val key = SmsNumbers.normalize(sender)
        if (key.isEmpty()) return 0L
        return lastReplyMap().optLong(key, 0L)
    }

    @Synchronized
    fun markAutoReply(sender: String, ts: Long) {
        val key = SmsNumbers.normalize(sender)
        if (key.isEmpty()) return
        val map = lastReplyMap()
        map.put(key, ts)
        // keep the map small: drop the oldest entries once it grows
        if (map.length() > MAX_LAST_REPLY_ENTRIES) {
            val keys = map.keys()
            while (map.length() > MAX_LAST_REPLY_ENTRIES && keys.hasNext()) {
                val k = keys.next()
                if (map.optLong(k, 0L) < ts - 7 * 24 * 60 * 60 * 1000L) map.remove(k)
            }
        }
        p().edit().putString(KEY_AUTO_REPLY_LAST, map.toString()).apply()
    }

    private fun lastReplyMap(): JSONObject {
        val raw = p().safeString(KEY_AUTO_REPLY_LAST, "{}") ?: "{}"
        return try {
            JSONObject(raw)
        } catch (t: Throwable) {
            JSONObject()
        }
    }

    // ------------------------------------------------------------- sending SIM

    /** -1 means "let Android pick the default SMS subscription". */
    var sendSubscriptionId: Int
        get() = p().safeInt(KEY_SEND_SUB_ID, -1)
        set(value) {
            p().edit().putInt(KEY_SEND_SUB_ID, value).apply()
        }

    var replyPrefix: String
        get() = p().safeString(KEY_REPLY_PREFIX, DEFAULT_REPLY_PREFIX) ?: DEFAULT_REPLY_PREFIX
        set(value) {
            p().edit().putString(KEY_REPLY_PREFIX, value.trim().take(24)).apply()
        }

    // -------------------------------------------------------- loop protection

    @Synchronized
    fun noteOutgoing(body: String) {
        val arr = recentOutgoingArray()
        arr.put(JSONObject().put("body", body).put("ts", System.currentTimeMillis()))
        while (arr.length() > MAX_RECENT_OUTGOING) arr.remove(0)
        p().edit().putString(KEY_RECENT_OUT, arr.toString()).apply()
    }

    /** True when this body is something we just sent (an echo of our own SMS). */
    fun isRecentOutgoing(body: String): Boolean {
        val arr = recentOutgoingArray()
        val now = System.currentTimeMillis()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("body", "") == body && now - o.optLong("ts", 0L) < ECHO_WINDOW_MS) {
                return true
            }
        }
        return false
    }

    private fun recentOutgoingArray(): JSONArray {
        val raw = p().safeString(KEY_RECENT_OUT, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (t: Throwable) {
            JSONArray()
        }
    }

    // ------------------------------------------------------------ command log

    fun commandLog(): MutableList<Long> {
        val raw = p().safeString(KEY_COMMAND_LOG, "[]") ?: "[]"
        val out = mutableListOf<Long>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) out.add(arr.optLong(i, 0L))
        } catch (t: Throwable) {
            Log.w(TAG, "commandLog() parse failed: ${t.message}")
        }
        return out
    }

    @Synchronized
    fun saveCommandLog(list: List<Long>) {
        val arr = JSONArray()
        for (v in list) arr.put(v)
        p().edit().putString(KEY_COMMAND_LOG, arr.toString()).apply()
    }

    // ------------------------------------------------------------ forward queue

    fun queue(): JSONArray {
        val raw = p().safeString(KEY_QUEUE, "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (t: Throwable) {
            JSONArray()
        }
    }

    @Synchronized
    fun saveQueue(arr: JSONArray) {
        while (arr.length() > MAX_QUEUE_ITEMS) arr.remove(0)
        p().edit().putString(KEY_QUEUE, arr.toString()).apply()
    }

    // ------------------------------------------------------------------- misc

    fun summary(): String {
        val rules = rules().count { it.enabled }
        return buildString {
            append("Owner: ").append(if (hasOwner()) ownerNumber else "not set").append('\n')
            append("Forwarding: ").append(if (forwardingEnabled) "ON" else "OFF").append('\n')
            append("Webhook: ").append(if (webhookUrl.isBlank()) "not set" else "set").append('\n')
            append("Telegram: ")
                .append(if (telegramBotToken.isBlank() || telegramChatId.isBlank()) "not set" else "set")
                .append('\n')
            append("Telegram commands: ")
                .append(if (telegramCommandsConfigured()) "ON" else "OFF").append('\n')
            append("Auto-reply: ").append(if (autoReplyEnabled) "ON" else "OFF")
                .append(" (").append(rules).append(" rules)")
        }
    }
}

/** One keyword -> reply rule. */
data class AutoReplyRule(
    val keyword: String,
    val reply: String,
    val caseSensitive: Boolean = false,
    val enabled: Boolean = true
) {
    fun matches(body: String): Boolean {
        if (keyword.isBlank()) return false
        return if (caseSensitive) body.contains(keyword) else body.contains(keyword, ignoreCase = true)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("keyword", keyword)
        put("reply", reply)
        put("caseSensitive", caseSensitive)
        put("enabled", enabled)
    }

    companion object {
        fun fromJson(o: JSONObject): AutoReplyRule = AutoReplyRule(
            keyword = o.optString("keyword", ""),
            reply = o.optString("reply", ""),
            caseSensitive = o.optBoolean("caseSensitive", false),
            enabled = o.optBoolean("enabled", true)
        )
    }
}

/** Phone-number helpers. Indian numbers are compared on their last 10 digits. */
object SmsNumbers {

    fun normalize(raw: String): String {
        var digits = raw.filter { it.isDigit() }
        if (digits.startsWith("00")) digits = digits.drop(2)
        if (digits.isEmpty()) return ""
        return when {
            digits.length > 10 && digits.startsWith("91") -> digits.takeLast(10)
            digits.length > 10 && digits.startsWith("0") -> digits.takeLast(10)
            digits.length == 11 && digits.startsWith("0") -> digits.drop(1)
            else -> digits
        }
    }

    fun same(a: String, b: String): Boolean {
        val na = normalize(a)
        val nb = normalize(b)
        // Exact match after normalization ONLY. The old last-10-digits
        // fallback let a foreign number whose final 10 digits equal the
        // owner's 10-digit number pass as the owner (+1 6xx-xxx-xxxx vs an
        // Indian mobile) — a whitelist bypass. normalize() already folds
        // +91 / 0-prefixed forms of the same Indian number together.
        if (na.length < 7 || nb.length < 7) return false
        return na == nb
    }

    /** Bank / OTP senders use alphanumeric ids like "HDFCBK"; they are not phones. */
    fun looksLikePhone(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.count { it.isDigit() } >= 7
    }
}
