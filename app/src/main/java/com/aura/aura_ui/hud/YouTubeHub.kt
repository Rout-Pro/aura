package com.aura.aura_ui.hud

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

// ============================================================================
// YOUTUBE HUB (Iris v36) — open / search / play by voice through the real
// YouTube app, plus channel stats through the YouTube Data API v3 with the
// user's OWN key (Settings → API Keys → Connected services). No key =
// NOT CONFIGURED, never fake subscribers/views. Uploads are NOT automated:
// YouTube upload needs OAuth sign-in to the channel account, which Iris
// does not hold — the card says so plainly instead of pretending.
// ============================================================================

data class ChannelStats(
    val title: String,
    val subscribers: Long?,
    val totalViews: Long?,
    val videoCount: Long?,
    val hiddenSubscribers: Boolean,
) {
    fun cardLine(): String = buildString {
        append(title)
        append(" · ")
        append(
            if (hiddenSubscribers || subscribers == null) {
                "subscribers hidden"
            } else {
                "${formatCount(subscribers)} subscribers"
            },
        )
        totalViews?.let { append(" · ${formatCount(it)} views") }
        videoCount?.let { append(" · $it videos") }
    }

    fun spoken(): String = buildString {
        append("$title channel par ")
        append(
            if (hiddenSubscribers || subscribers == null) {
                "subscriber count hidden hai"
            } else {
                "${formatCount(subscribers)} subscribers hain"
            },
        )
        totalViews?.let { append(", total ${formatCount(it)} views") }
        videoCount?.let { append(", $it videos") }
        append(". Ye asal numbers hain, YouTube Data API se abhi liye.")
    }

    companion object {
        fun formatCount(value: Long): String = when {
            value >= 10_000_000 -> String.format(Locale.US, "%.2f Cr", value / 10_000_000.0)
            value >= 100_000 -> String.format(Locale.US, "%.2f L", value / 100_000.0)
            value >= 1_000 -> String.format(Locale.US, "%.1fK", value / 1_000.0)
            else -> value.toString()
        }
    }
}

object YouTubeHub {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /** Open YouTube app (or browser fallback). True only when launched. */
    fun openApp(context: Context): Boolean = launch(
        context,
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com"))
            .setPackage("com.google.android.youtube"),
    ) || launch(
        context,
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com")),
    )

    /** Search YouTube for [query] in the app (browser fallback). */
    fun search(context: Context, query: String): Boolean {
        val encoded = URLEncoder.encode(query, "UTF-8")
        return launch(
            context,
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=$encoded"),
            ).setPackage("com.google.android.youtube"),
        ) || launch(
            context,
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=$encoded"),
            ),
        )
    }

    /**
     * Play the first result for [query]: with a Data API key Iris resolves
     * the real top video and opens it directly; without a key she opens
     * search results and says exactly that (never claims playback).
     * Returns the spoken reply.
     */
    suspend fun play(context: Context, query: String): String {
        val key = HudKeys(context).youtubeApiKey()
        if (key != null) {
            val video = searchTopVideo(key, query)
            if (video != null) {
                val opened = launch(
                    context,
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.youtube.com/watch?v=${video.first}"),
                    ).setPackage("com.google.android.youtube"),
                ) || launch(
                    context,
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://www.youtube.com/watch?v=${video.first}"),
                    ),
                )
                if (opened) {
                    return "YouTube par \"${video.second}\" chala diya, Boss."
                }
            }
        }
        val opened = search(context, query)
        return if (opened) {
            "YouTube par \"$query\" search khol diya — pehle video par tap " +
                "karke chalao. Seedha play karne ke liye YouTube Data API key " +
                "chahiye (Settings → API Keys → Connected services)."
        } else {
            "YouTube khul nahi paya — app installed hai ya nahi, check karo."
        }
    }

    private suspend fun searchTopVideo(
        apiKey: String,
        query: String,
    ): Pair<String, String>? = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(query, "UTF-8")
            val request = Request.Builder()
                .url(
                    "https://www.googleapis.com/youtube/v3/search" +
                        "?part=snippet&type=video&maxResults=1&q=$q&key=$apiKey",
                )
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string() ?: return@use null
                parseTopVideo(body)
            }
        }.getOrNull()
    }

    /** Pure parser (unit-tested) for search.list top result. */
    internal fun parseTopVideo(body: String): Pair<String, String>? =
        runCatching {
            val item = JSONObject(body).getJSONArray("items").getJSONObject(0)
            val videoId = item.getJSONObject("id").getString("videoId")
            val title = item.getJSONObject("snippet").optString("title")
                .ifBlank { "video" }
            videoId to title
        }.getOrNull()

    sealed interface StatsResult {
        data class Ok(val stats: ChannelStats) : StatsResult
        data class NotConfigured(val message: String) : StatsResult
        data class Failed(val message: String) : StatsResult
    }

    /** Real channel stats via Data API v3 with the user's key. */
    suspend fun channelStats(context: Context): StatsResult {
        val keys = HudKeys(context)
        val key = keys.youtubeApiKey()
            ?: return StatsResult.NotConfigured(
                "YouTube channel stats NOT CONFIGURED — apni YouTube Data " +
                    "API key Settings → API Keys → Connected services mein " +
                    "daalo. Bina key ke main subscribers/views invent nahi karungi.",
            )
        val channel = keys.youtubeChannel()
            ?: return StatsResult.NotConfigured(
                "YouTube key saved hai, lekin channel handle/id nahi diya. " +
                    "Settings → API Keys → Connected services mein apna " +
                    "channel (@handle) daalo.",
            )
        return withContext(Dispatchers.IO) {
            runCatching {
                val param = when {
                    channel.startsWith("@") ->
                        "forHandle=" + URLEncoder.encode(channel, "UTF-8")
                    channel.startsWith("UC") && channel.length >= 20 ->
                        "id=" + URLEncoder.encode(channel, "UTF-8")
                    else -> "forUsername=" + URLEncoder.encode(channel, "UTF-8")
                }
                val request = Request.Builder()
                    .url(
                        "https://www.googleapis.com/youtube/v3/channels" +
                            "?part=snippet,statistics&$param&key=$key",
                    )
                    .build()
                http.newCall(request).execute().use { response ->
                    val body = response.body?.string().orEmpty()
                    when {
                        response.code == 400 || response.code == 403 ->
                            StatsResult.Failed(
                                "YouTube API ne key reject ki (HTTP " +
                                    "${response.code}) — key sahi hai aur " +
                                    "YouTube Data API v3 enabled hai, check karo.",
                            )
                        !response.isSuccessful -> StatsResult.Failed(
                            "YouTube API se jawab nahi aaya (HTTP ${response.code}).",
                        )
                        else -> parseChannelStats(body)?.let { StatsResult.Ok(it) }
                            ?: StatsResult.Failed(
                                "Channel \"$channel\" nahi mila — handle/id " +
                                    "check karo (jaise @yourchannel).",
                            )
                    }
                }
            }.getOrElse {
                StatsResult.Failed("YouTube API tak pahunch nahi payi — network check karo.")
            }
        }
    }

    /** Pure parser (unit-tested) for channels.list statistics. */
    internal fun parseChannelStats(body: String): ChannelStats? = runCatching {
        val items = JSONObject(body).optJSONArray("items") ?: return null
        if (items.length() == 0) return null
        val item = items.getJSONObject(0)
        val title = item.optJSONObject("snippet")?.optString("title")
            ?.takeIf { it.isNotBlank() } ?: "Channel"
        val stats = item.optJSONObject("statistics") ?: return null
        ChannelStats(
            title = title,
            subscribers = stats.optString("subscriberCount")
                .toLongOrNull(),
            totalViews = stats.optString("viewCount").toLongOrNull(),
            videoCount = stats.optString("videoCount").toLongOrNull(),
            hiddenSubscribers = stats.optBoolean("hiddenSubscriberCount", false),
        )
    }.getOrNull()

    private fun launch(context: Context, intent: Intent): Boolean = runCatching {
        context.startActivity(
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)
}
