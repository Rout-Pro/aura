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
            Log.i(TAG, "auto-reply cooldown active")
            return
        }

        val prefix = SmsConfig.replyPrefix
        val text = if (prefix.isBlank()) rule.reply else "$prefix ${rule.reply}"
        // Mark BEFORE sending: if the process dies mid-send, the cooldown
        // still prevents a duplicate auto-reply on the next matching SMS.
        SmsConfig.markAutoReply(sender, now)
        val result = SmsSender.send(context, sender, text)
        if (result.success) {
            Log.i(TAG, "auto-reply sent")
        } else {
            Log.w(TAG, "auto-reply failed: ${result.message}")
        }
    }
}
