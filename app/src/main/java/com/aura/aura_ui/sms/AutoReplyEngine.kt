package com.aura.aura_ui.sms

import android.content.Context
import android.util.Log

/**
 * Keyword -> reply, with a per-sender cooldown so a single person cannot turn
 * the app into an SMS spam machine.
 */
object AutoReplyEngine {

    private const val TAG = "AutoReplyEngine"

    fun maybeReply(context: Context, sender: String, body: String) {
        if (!SmsConfig.autoReplyEnabled) return
        if (!SmsNumbers.looksLikePhone(sender)) return

        // Never auto-reply the owner: commands and chat with the owner stay manual.
        if (SmsConfig.isOwner(sender)) return

        val rule = SmsConfig.rules().firstOrNull { it.enabled && it.matches(body) } ?: return
        if (rule.reply.isBlank()) return

        val cooldownMs = SmsConfig.autoReplyCooldownMinutes.toLong() * 60_000L
        val now = System.currentTimeMillis()
        val last = SmsConfig.lastAutoReplyAt(sender)
        if (last > 0L && now - last < cooldownMs) {
            Log.i(TAG, "cooldown active for $sender")
            return
        }

        val prefix = SmsConfig.replyPrefix
        val text = if (prefix.isBlank()) rule.reply else "$prefix ${rule.reply}"
        val result = SmsSender.send(context, sender, text)
        if (result.success) {
            SmsConfig.markAutoReply(sender, now)
            Log.i(TAG, "auto-replied to $sender for keyword '${rule.keyword}'")
        } else {
            Log.w(TAG, "auto-reply failed: ${result.message}")
        }
    }
}
