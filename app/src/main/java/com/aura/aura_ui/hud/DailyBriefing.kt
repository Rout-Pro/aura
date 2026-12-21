package com.aura.aura_ui.hud

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.aura.aura_ui.agent.commands.LatestNewsFetcher
import com.aura.aura_ui.agent.commands.NewsResult
import com.aura.aura_ui.data.preferences.QuickNotesStore
import com.aura.aura_ui.ecosystem.EcosystemStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

// ============================================================================
// DAILY BRIEFING / MORNING DIGEST (Iris v36) — one honest summary built
// only from real sources: date/time, battery, calendar (with permission),
// weather (user's OpenWeather key + city; NOT CONFIGURED without), fresh
// Google News RSS headlines, watchlist quotes, notes and open tasks.
// A section that cannot be read says so in one line — nothing is invented.
// Spoken through the neural voice chain only (AuraTTSManager), never the
// device voice.
// ============================================================================

data class BriefingSection(
    val title: String,
    val body: String,
    val ready: Boolean = true,
)

data class Briefing(
    val headline: String,
    val sections: List<BriefingSection>,
    val spokenText: String,
    val builtAtMs: Long,
)

object DailyBriefing {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
        }

    /** "Good evening, Gyan" — the saved profile name, else "Boss". */
    fun greeting(
        nowMs: Long = System.currentTimeMillis(),
        name: String? = null,
    ): String {
        val who = name?.trim()?.takeIf { it.isNotBlank() } ?: "Boss"
        val hour = Calendar.getInstance().apply { timeInMillis = nowMs }
            .get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..11 -> "Good morning, $who"
            in 12..16 -> "Good afternoon, $who"
            in 17..21 -> "Good evening, $who"
            else -> who
        }
    }

    fun profileName(context: Context): String? = runCatching {
        com.aura.aura_ui.agent.memory.UserProfileStore(context).load().name
    }.getOrNull()

    fun dateLine(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("EEEE, d MMMM yyyy", Locale.US).format(nowMs)

    /** Battery percent + charging, read from the system. -1 = unknown. */
    fun battery(context: Context): Pair<Int, Boolean> = runCatching {
        val intent = context.registerReceiver(
            null, IntentFilter(Intent.ACTION_BATTERY_CHANGED),
        )
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        pct to charging
    }.getOrDefault(-1 to false)

    /**
     * Weather from OpenWeather with the user's own key + city.
     * Null body = NOT CONFIGURED or fetch failed (caller labels honestly).
     */
    suspend fun weatherLine(context: Context): Pair<String, Boolean> {
        val keys = HudKeys(context)
        val key = keys.weatherApiKey()
        val city = keys.weatherCity()
        if (key == null) {
            return "Weather NOT CONFIGURED — add your free OpenWeather key " +
                "and city in Settings → API Keys → Connected services." to false
        }
        if (city.isBlank()) {
            return "Weather key saved, but no city set — add your city in " +
                "Settings → API Keys → Connected services." to false
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val q = URLEncoder.encode(city, "UTF-8")
                val request = Request.Builder()
                    .url(
                        "https://api.openweathermap.org/data/2.5/weather" +
                            "?q=$q&units=metric&appid=$key",
                    )
                    .build()
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@use "Weather could not be fetched " +
                            "(OpenWeather HTTP ${response.code}) — check the key/city." to false
                    }
                    val body = response.body?.string()
                        ?: return@use "Weather response was empty." to false
                    parseWeather(city, body)?.let { it to true }
                        ?: ("Weather response could not be read." to false)
                }
            }.getOrElse {
                "Weather could not be fetched — network error." to false
            }
        }
    }

    /** Pure parser (unit-tested) for the OpenWeather current-weather JSON. */
    internal fun parseWeather(city: String, body: String): String? = runCatching {
        val root = JSONObject(body)
        val main = root.getJSONObject("main")
        val temp = main.getDouble("temp")
        val feels = main.optDouble("feels_like", temp)
        val humidity = main.optInt("humidity", -1)
        val desc = root.optJSONArray("weather")
            ?.optJSONObject(0)?.optString("description")
            ?.takeIf { it.isNotBlank() }
        val name = root.optString("name").ifBlank { city }
        buildString {
            append("$name: ${StockQuote.formatPrice(temp)}°C")
            if (desc != null) append(", $desc")
            append(", feels like ${StockQuote.formatPrice(feels)}°C")
            if (humidity >= 0) append(", humidity $humidity%")
            append(".")
        }
    }.getOrNull()

    /** Build the full briefing from live sources. */
    suspend fun build(context: Context): Briefing {
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        val sections = mutableListOf<BriefingSection>()
        val spoken = mutableListOf<String>()

        val (pct, charging) = battery(app)
        val batteryText = if (pct >= 0) {
            "Battery $pct%" + if (charging) ", charging." else "."
        } else {
            "Battery level unavailable."
        }
        sections += BriefingSection(
            "Today",
            "${dateLine(now)}\n$batteryText",
        )
        spoken += "${greeting(now, profileName(app))}. Aaj ${dateLine(now)} hai. $batteryText"

        // Calendar
        if (CalendarAwareness.hasReadPermission(app)) {
            val events = CalendarAwareness.todayEvents(app, now)
            val body = if (events.isEmpty()) {
                "No events today. The day is clear."
            } else {
                events.take(6).joinToString("\n") { it.cardLine() }
            }
            sections += BriefingSection("Calendar", body)
            spoken += CalendarAwareness.spokenToday(app)
        } else {
            sections += BriefingSection(
                "Calendar",
                "NOT CONFIGURED — calendar permission is off. Turn it on in " +
                    "the Calendar card below and Sora will read today's real events.",
                ready = false,
            )
            spoken += "Calendar permission off hai, isliye aaj ke events " +
                "nahi bata sakti."
        }

        // Weather
        val (weather, weatherReady) = weatherLine(app)
        sections += BriefingSection("Weather", weather, ready = weatherReady)
        if (weatherReady) spoken += "Mausam: $weather"

        // News (fresh RSS only)
        when (val news = LatestNewsFetcher().fetchTop(4)) {
            is NewsResult.Success -> {
                val items = news.headlines.take(4)
                sections += BriefingSection(
                    "Top headlines",
                    items.joinToString("\n") { h ->
                        "• ${h.title}" + (h.source?.let { " — $it" } ?: "")
                    },
                )
                spoken += "Taaza khabar: " + items.take(3)
                    .joinToString(". ") { it.title } + "."
            }
            is NewsResult.Failure -> {
                sections += BriefingSection(
                    "Top headlines",
                    "News feed did not answer just now — no stale headlines shown.",
                    ready = false,
                )
            }
        }

        // Watchlist
        val symbols = WatchlistStore.symbols(app)
        if (symbols.isNotEmpty()) {
            val quotes = StockQuotes.quotes(symbols.take(5))
            if (quotes.isNotEmpty()) {
                sections += BriefingSection(
                    "Watchlist",
                    quotes.joinToString("\n") { it.cardLine() },
                )
                spoken += "Watchlist: " + quotes.joinToString(", ") {
                    "${it.displayName} ${it.priceText()}"
                } + "."
            } else {
                sections += BriefingSection(
                    "Watchlist",
                    "Market data did not answer just now.",
                    ready = false,
                )
            }
        }

        // Notes + open tasks
        QuickNotesStore.hydrate(app)
        val notes = QuickNotesStore.notes.value.take(3)
        EcosystemStore.hydrate(app)
        val openTasks = EcosystemStore.tasks.value.filter { !it.isCompleted }
        val notesBody = buildString {
            if (openTasks.isNotEmpty()) {
                append("${openTasks.size} open task(s): ")
                append(openTasks.take(3).joinToString(", ") { it.title })
                append(".")
            }
            if (notes.isNotEmpty()) {
                if (isNotEmpty()) append("\n")
                append("Latest note: ${notes.first().text.take(120)}")
            }
            if (isEmpty()) append("No open tasks or notes.")
        }
        sections += BriefingSection("Tasks & notes", notesBody)
        if (openTasks.isNotEmpty()) {
            spoken += "${openTasks.size} kaam baaki hain, pehla: " +
                "${openTasks.first().title}."
        }

        return Briefing(
            headline = "${greeting(now, profileName(app))} — ${dateLine(now)}",
            sections = sections,
            spokenText = spoken.joinToString(" "),
            builtAtMs = now,
        )
    }
}
