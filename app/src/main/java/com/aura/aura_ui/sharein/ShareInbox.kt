package com.aura.aura_ui.sharein

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Intent → [RawShare] adapter. Kept apart from the pure parser so the parse
 * rules are unit-testable without Android, and every extra read here is
 * runCatching-guarded: a malformed share from a buggy app must degrade to
 * "nothing usable", never crash Iris.
 */
object ShareIntents {

    fun fromIntent(intent: Intent?): RawShare? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

        val streams = mutableListOf<String>()
        runCatching {
            when (action) {
                Intent.ACTION_SEND -> streamExtra(intent)?.let { streams += it.toString() }
                Intent.ACTION_SEND_MULTIPLE -> streamListExtra(intent)
                    .forEach { streams += it.toString() }
            }
        }
        // Some apps put the payload only in ClipData.
        if (streams.isEmpty()) {
            runCatching {
                val clip = intent.clipData
                if (clip != null) {
                    for (i in 0 until clip.itemCount) {
                        clip.getItemAt(i)?.uri?.let { streams += it.toString() }
                    }
                }
            }
        }
        return RawShare(
            action = action,
            mimeType = intent.type,
            text = runCatching { intent.getStringExtra(Intent.EXTRA_TEXT) }.getOrNull()
                ?: runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }
                    .getOrNull(),
            subject = runCatching { intent.getStringExtra(Intent.EXTRA_SUBJECT) }.getOrNull(),
            streamUris = streams,
        )
    }

    private fun streamExtra(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }

    private fun streamListExtra(intent: Intent): List<Uri> =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                ?: emptyList()
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: emptyList()
        }
}

/**
 * A captured share, persisted on-device. Stream payloads are COPIED into
 * Iris's private storage at capture time because the sending app's URI grant
 * dies with the receiving activity — without the copy, "photo share kiya,
 * baad mein dekha" would be a broken promise. Copies are size-capped, live
 * under filesDir/sharein, expire after [EXPIRY_MS], and are deleted when the
 * user finishes with the item. Nothing here leaves the phone.
 */
data class StoredShare(
    val id: String,
    val item: SharedItem,
    /** Absolute paths of copied stream files, parallel to item.streamUris. */
    val localFiles: List<String>,
)

object ShareInbox {

    private const val TAG = "ShareInbox"
    private const val PREFS = "iris_share_inbox"
    private const val KEY_ITEMS = "items_json"
    private const val MAX_ITEMS = 5
    private const val MAX_FILE_BYTES = 15L * 1024 * 1024
    private const val EXPIRY_MS = 7L * 24 * 60 * 60 * 1000

    /**
     * Capture a share intent: parse, copy streams, persist. Returns the stored
     * share, or null when the intent carried nothing usable. Call from the
     * receiving activity while the URI grant is still alive.
     */
    suspend fun capture(context: Context, intent: Intent?): StoredShare? {
        val raw = ShareIntents.fromIntent(intent) ?: return null
        val item = SharePayloadParser.parse(raw) ?: return null
        return withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val id = UUID.randomUUID().toString()
            val dir = File(app.filesDir, "sharein/$id").apply { mkdirs() }
            val copied = item.streamUris.mapIndexedNotNull { index, uriString ->
                copyStream(app, Uri.parse(uriString), File(dir, "part_$index"))
                    ?.absolutePath
            }
            // A photo share whose copy failed is still worth keeping for its
            // text; a streams-only share with zero copies is not.
            if (item.text == null && copied.isEmpty()) {
                dir.deleteRecursively()
                return@withContext null
            }
            val stored = StoredShare(id, item, copied)
            val all = list(app) + stored
            val kept = all.takeLast(MAX_ITEMS)
            // Evicted shares lose their copied files too — no orphan payloads.
            all.filter { it.id !in kept.map { k -> k.id } }.forEach { evicted ->
                evicted.localFiles.forEach { runCatching { File(it).delete() } }
                runCatching { File(app.filesDir, "sharein/${evicted.id}").deleteRecursively() }
            }
            saveAll(app, kept)
            pruneExpired(app)
            stored
        }
    }

    fun list(context: Context): List<StoredShare> {
        val raw = prefs(context).getString(KEY_ITEMS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                runCatching { decode(array.getJSONObject(i)) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    fun latest(context: Context): StoredShare? = list(context).lastOrNull()

    /** User finished with it: forget the record AND delete the copied files. */
    fun discard(context: Context, id: String) {
        val app = context.applicationContext
        val items = list(app)
        items.firstOrNull { it.id == id }?.let { stored ->
            stored.localFiles.forEach { runCatching { File(it).delete() } }
            runCatching { File(app.filesDir, "sharein/$id").deleteRecursively() }
        }
        saveAll(app, items.filter { it.id != id })
    }

    private fun pruneExpired(context: Context) {
        val cutoff = System.currentTimeMillis() - EXPIRY_MS
        list(context)
            .filter { it.item.receivedAtEpochMs < cutoff }
            .forEach { discard(context, it.id) }
    }

    private fun copyStream(context: Context, uri: Uri, dest: File): File? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_FILE_BYTES) {
                        Log.w(TAG, "shared file over ${MAX_FILE_BYTES}B cap, skipping copy")
                        dest.delete()
                        return@runCatching null
                    }
                    output.write(buffer, 0, read)
                }
            }
        } ?: return null
        dest.takeIf { it.length() > 0 }
    }.onFailure { Log.w(TAG, "shared stream copy failed: ${it.message}") }.getOrNull()

    // ── persistence (plain prefs; the payload is user-shared, kept private) ──

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun saveAll(context: Context, items: List<StoredShare>) {
        val array = JSONArray()
        items.forEach { array.put(encode(it)) }
        prefs(context).edit().putString(KEY_ITEMS, array.toString()).apply()
    }

    private fun encode(stored: StoredShare): JSONObject = JSONObject().apply {
        put("id", stored.id)
        put("kind", stored.item.kind.name)
        put("mime", stored.item.mimeType ?: JSONObject.NULL)
        put("text", stored.item.text ?: JSONObject.NULL)
        put("subject", stored.item.subject ?: JSONObject.NULL)
        put("links", JSONArray(stored.item.links))
        put("streams", JSONArray(stored.item.streamUris))
        put("truncated", stored.item.textTruncated)
        put("at", stored.item.receivedAtEpochMs)
        put("files", JSONArray(stored.localFiles))
    }

    private fun decode(json: JSONObject): StoredShare {
        fun optNullableString(key: String): String? =
            if (json.isNull(key)) null else json.optString(key).takeIf { it.isNotEmpty() }
        fun stringList(key: String): List<String> {
            val array = json.optJSONArray(key) ?: return emptyList()
            return (0 until array.length()).mapNotNull { array.optString(it).takeIf { s -> s.isNotEmpty() } }
        }
        return StoredShare(
            id = json.getString("id"),
            item = SharedItem(
                kind = runCatching { SharedKind.valueOf(json.getString("kind")) }
                    .getOrDefault(SharedKind.TEXT),
                mimeType = optNullableString("mime"),
                text = optNullableString("text"),
                subject = optNullableString("subject"),
                links = stringList("links"),
                streamUris = stringList("streams"),
                textTruncated = json.optBoolean("truncated"),
                receivedAtEpochMs = json.optLong("at", System.currentTimeMillis()),
            ),
            localFiles = stringList("files"),
        )
    }
}
