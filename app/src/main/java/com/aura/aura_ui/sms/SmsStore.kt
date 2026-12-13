package com.aura.aura_ui.sms

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject

/** One SMS the app has seen (received or sent). */
data class SmsRecord(
    val address: String,
    val body: String,
    val timestamp: Long,
    val incoming: Boolean,
    val subscriptionId: Int = -1
)

/**
 * Small rolling log of the last few hundred SMS, kept in SharedPreferences so the
 * app can answer "LIST n" without READ_SMS on the system database.
 */
object SmsStore {

    private const val TAG = "SmsStore"
    private const val PREFS = "remote_sms_store"
    private const val KEY_MESSAGES = "messages"
    private const val MAX_KEEP = 200
    private const val MAX_BODY_CHARS = 4_000

    @Volatile
    private var prefs: SharedPreferences? = null

    fun init(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    prefs = context.applicationContext
                        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                }
            }
        }
    }

    private fun p(): SharedPreferences? = prefs

    @Synchronized
    fun add(record: SmsRecord) {
        val store = p() ?: return
        val arr = readArray(store)
        val o = JSONObject()
            .put("address", record.address.take(64))
            // Cap stored bodies: a huge multipart SMS must not bloat the
            // prefs file that is parsed on every LIST/status read.
            .put("body", record.body.take(MAX_BODY_CHARS))
            .put("ts", record.timestamp)
            .put("incoming", record.incoming)
            .put("sub", record.subscriptionId)
        arr.put(o)
        while (arr.length() > MAX_KEEP) arr.remove(0)
        store.edit().putString(KEY_MESSAGES, arr.toString()).apply()
    }

    /** Newest first. */
    @Synchronized
    fun recent(limit: Int): List<SmsRecord> {
        if (limit <= 0) return emptyList()
        val store = p() ?: return emptyList()
        val arr = readArray(store)
        val out = ArrayList<SmsRecord>()
        var i = arr.length() - 1
        while (i >= 0 && out.size < limit) {
            val o = arr.optJSONObject(i)
            if (o != null) {
                out.add(
                    SmsRecord(
                        address = o.optString("address", ""),
                        body = o.optString("body", ""),
                        timestamp = o.optLong("ts", 0L),
                        incoming = o.optBoolean("incoming", true),
                        subscriptionId = o.optInt("sub", -1)
                    )
                )
            }
            i--
        }
        return out
    }

    @Synchronized
    fun count(): Int {
        val store = p() ?: return 0
        return readArray(store).length()
    }

    @Synchronized
    fun clear() {
        p()?.edit()?.putString(KEY_MESSAGES, "[]")?.apply()
    }

    private fun readArray(store: SharedPreferences): JSONArray {
        val raw = runCatching { store.getString(KEY_MESSAGES, "[]") }.getOrNull() ?: "[]"
        return try {
            JSONArray(raw)
        } catch (t: Throwable) {
            Log.w(TAG, "store parse failed: ${t.message}")
            JSONArray()
        }
    }
}
