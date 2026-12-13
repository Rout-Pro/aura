package com.aura.aura_ui.sms

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log

/**
 * Sending side of the module: single and multipart SMS, optional SIM choice.
 */
object SmsSender {

    private const val TAG = "SmsSender"

    const val ACTION_SMS_SENT = "com.aura.aura_ui.sms.SMS_SENT"
    const val ACTION_SMS_DELIVERED = "com.aura.aura_ui.sms.SMS_DELIVERED"
    const val EXTRA_PART_INDEX = "part_index"
    const val EXTRA_PART_COUNT = "part_count"
    const val EXTRA_ADDRESS = "address"

    data class Result(val success: Boolean, val message: String, val parts: Int = 0)

    fun canSend(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    /**
     * Sends [text] to [destination].
     * [subscriptionId] = -1 uses the phone's default SMS subscription; pass a real
     * subscription id to force SIM 1 / SIM 2.
     */
    fun send(
        context: Context,
        destination: String,
        text: String,
        // -2 = "use the saved SIM choice"; reading SmsConfig as a default
        // argument crashed callers that had not initialised the module.
        subscriptionId: Int = -2
    ): Result {
        val address = destination.trim()
        val body = text
        if (address.isEmpty()) return Result(false, "empty destination")
        if (!isDialable(address)) return Result(false, "invalid destination")
        if (body.isEmpty()) return Result(false, "empty text")
        if (body.length > MAX_TEXT_CHARS) return Result(false, "text too long")
        val effectiveSubId = if (subscriptionId == -2) {
            if (SmsConfig.isInitialized()) SmsConfig.sendSubscriptionId else -1
        } else {
            subscriptionId
        }
        if (!canSend(context)) {
            return Result(false, "SEND_SMS permission not granted")
        }

        val sms = smsManagerFor(context, effectiveSubId)
        val parts = try {
            sms.divideMessage(body)
        } catch (t: Throwable) {
            Log.w(TAG, "divideMessage failed: ${t.message}")
            null
        } ?: return Result(false, "message could not be divided")

        if (parts.size > MAX_PARTS) {
            return Result(false, "message too long (${parts.size} parts, max $MAX_PARTS)")
        }
        return try {
            if (parts.size <= 1) {
                sms.sendTextMessage(
                    address,
                    null,
                    body,
                    sentIntent(context, address, 0, 1),
                    deliveredIntent(context, address, 0, 1)
                )
            } else {
                val sentList = ArrayList<PendingIntent>(parts.size)
                val deliveredList = ArrayList<PendingIntent>(parts.size)
                for (i in parts.indices) {
                    sentList.add(sentIntent(context, address, i, parts.size))
                    deliveredList.add(deliveredIntent(context, address, i, parts.size))
                }
                sms.sendMultipartTextMessage(address, null, parts, sentList, deliveredList)
            }
            SmsStore.add(SmsRecord(address, body, System.currentTimeMillis(), incoming = false, subscriptionId = effectiveSubId))
            RemoteSmsManager.noteOutgoing(body)
            Log.i(TAG, "queued ${parts.size} part(s)")
            Result(true, "queued", parts.size)
        } catch (t: Throwable) {
            Log.e(TAG, "send failed", t)
            Result(false, t.message ?: t.javaClass.simpleName)
        }
    }

    /** Digits with one optional leading +, 7..15 digits (E.164 ceiling). */
    internal fun isDialable(address: String): Boolean {
        val digits = address.removePrefix("+")
        return digits.length in 7..15 && digits.all { it.isDigit() }
    }

    private const val MAX_TEXT_CHARS = 4_000
    private const val MAX_PARTS = 10

    /** Sends a prefixed reply back to the owner. */
    fun replyToOwner(context: Context, text: String): Result {
        val owner = SmsConfig.ownerNumber
        if (owner.isEmpty()) return Result(false, "owner not set")
        val prefix = SmsConfig.replyPrefix
        val body = if (prefix.isBlank()) text else "$prefix $text"
        return send(context, owner, body)
    }

    /**
     * Picks the right SmsManager for the requested subscription.
     * createForSubscriptionId() exists from API 31; below that the deprecated
     * getSmsManagerForSubscriptionId() is the only option and still works.
     */
    private fun smsManagerFor(context: Context, subscriptionId: Int): SmsManager {
        val app = context.applicationContext
        val subId = if (subscriptionId >= 0) subscriptionId else defaultSubscriptionId(app)
        if (subId >= 0) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val base = app.getSystemService(SmsManager::class.java)
                if (base != null) {
                    return try {
                        base.createForSubscriptionId(subId)
                    } catch (t: Throwable) {
                        Log.w(TAG, "createForSubscriptionId($subId) failed: ${t.message}")
                        base
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                return SmsManager.getSmsManagerForSubscriptionId(subId)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            app.getSystemService(SmsManager::class.java)?.let { return it }
        }
        @Suppress("DEPRECATION")
        return SmsManager.getDefault()
    }

    @Suppress("DEPRECATION")
    private fun defaultSubscriptionId(context: Context): Int {
        return try {
            val sm = context.getSystemService(SubscriptionManager::class.java)
            // Static API (API 24+): call it on the class, not the instance,
            // so Kotlin resolves it unambiguously.
            val def = SubscriptionManager.getDefaultSmsSubscriptionId()
            if (def >= 0) return def
            val active = sm?.activeSubscriptionInfoList
            if (!active.isNullOrEmpty()) active[0].subscriptionId else -1
        } catch (t: Throwable) {
            Log.w(TAG, "default subscription lookup failed: ${t.message}")
            -1
        }
    }

    /** Reads back the subscription ids currently in the phone (for a SIM picker). */
    @Suppress("DEPRECATION")
    fun activeSubscriptions(context: Context): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        try {
            val sm = context.getSystemService(SubscriptionManager::class.java) ?: return out
            val list = sm.activeSubscriptionInfoList ?: return out
            for (info in list) {
                val label = info.carrierName?.toString() ?: "SIM ${info.simSlotIndex + 1}"
                out.add(info.subscriptionId to label)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "activeSubscriptions failed: ${t.message}")
        }
        return out
    }

    private fun sentIntent(context: Context, address: String, index: Int, total: Int): PendingIntent {
        val intent = Intent(ACTION_SMS_SENT)
            .setPackage(context.packageName)
            .putExtra(EXTRA_ADDRESS, address)
            .putExtra(EXTRA_PART_INDEX, index)
            .putExtra(EXTRA_PART_COUNT, total)
        return PendingIntent.getBroadcast(
            context.applicationContext,
            1000 + index,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun deliveredIntent(context: Context, address: String, index: Int, total: Int): PendingIntent {
        val intent = Intent(ACTION_SMS_DELIVERED)
            .setPackage(context.packageName)
            .putExtra(EXTRA_ADDRESS, address)
            .putExtra(EXTRA_PART_INDEX, index)
            .putExtra(EXTRA_PART_COUNT, total)
        return PendingIntent.getBroadcast(
            context.applicationContext,
            2000 + index,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
