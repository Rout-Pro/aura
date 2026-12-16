package com.aura.aura_ui.hud

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

// ============================================================================
// CALENDAR AWARENESS (Iris v36) — reads today's real events from the
// phone calendar (only with READ_CALENDAR permission, granted by the user)
// and adds an event by voice after explicit confirmation. No permission =
// honest "permission chahiye", never invented events. Events are read on
// demand and never uploaded anywhere.
// ============================================================================

data class CalendarEventItem(
    val title: String,
    val beginMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val location: String?,
) {
    fun timeText(): String {
        if (allDay) return "All day"
        val fmt = SimpleDateFormat("h:mm a", Locale.US)
        return fmt.format(beginMs)
    }

    fun cardLine(): String =
        "${timeText()} · $title" + (location?.takeIf { it.isNotBlank() }
            ?.let { " · $it" } ?: "")
}

object CalendarAwareness {

    fun hasReadPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED

    fun hasWritePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED

    /** Today's events (local day), soonest first. Empty without permission. */
    fun todayEvents(context: Context, nowMs: Long = System.currentTimeMillis()):
        List<CalendarEventItem> {
        if (!hasReadPermission(context)) return emptyList()
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayStart = cal.timeInMillis
        val dayEnd = dayStart + 24L * 60 * 60 * 1000
        return eventsBetween(context, dayStart, dayEnd)
    }

    fun eventsBetween(context: Context, fromMs: Long, toMs: Long):
        List<CalendarEventItem> {
        if (!hasReadPermission(context)) return emptyList()
        return runCatching {
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(uri, fromMs)
            ContentUris.appendId(uri, toMs)
            val projection = arrayOf(
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.EVENT_LOCATION,
            )
            val out = mutableListOf<CalendarEventItem>()
            context.contentResolver.query(
                uri.build(), projection, null, null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext() && out.size < 20) {
                    val title = cursor.getString(0)?.takeIf { it.isNotBlank() }
                        ?: continue
                    out += CalendarEventItem(
                        title = title,
                        beginMs = cursor.getLong(1),
                        endMs = cursor.getLong(2),
                        allDay = cursor.getInt(3) != 0,
                        location = cursor.getString(4),
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    /** Spoken answer for "aaj kya hai / calendar batao". */
    fun spokenToday(context: Context): String {
        if (!hasReadPermission(context)) {
            return "Calendar padhne ki permission abhi OFF hai, isliye main aaj ke " +
                "events nahi dekh sakti. HUD Command Center mein Calendar card " +
                "se permission ON karo, phir main asal events bataungi — " +
                "bina permission ke main kuch invent nahi karungi."
        }
        val events = todayEvents(context)
        if (events.isEmpty()) {
            return "Aaj calendar mein koi event nahi hai, Boss. Din khaali hai."
        }
        val now = System.currentTimeMillis()
        val upcoming = events.filter { it.endMs >= now }
        val list = (upcoming.ifEmpty { events }).take(6)
            .joinToString(", ") { "${it.timeText()} par ${it.title}" }
        return "Aaj ${events.size} event hain: $list."
    }

    /**
     * Insert one event into the primary visible calendar. Caller must have
     * the user's explicit confirmation first. Returns true only when the
     * provider confirms the insert.
     */
    fun addEvent(
        context: Context,
        title: String,
        beginMs: Long,
        durationMinutes: Int = 60,
    ): Boolean {
        if (!hasWritePermission(context)) return false
        return runCatching {
            val calendarId = primaryCalendarId(context) ?: return false
            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, title)
                put(CalendarContract.Events.DTSTART, beginMs)
                put(
                    CalendarContract.Events.DTEND,
                    beginMs + durationMinutes * 60_000L,
                )
                put(
                    CalendarContract.Events.EVENT_TIMEZONE,
                    TimeZone.getDefault().id,
                )
                put(
                    CalendarContract.Events.DESCRIPTION,
                    "Added by Iris (voice command, confirmed by you).",
                )
            }
            context.contentResolver.insert(
                CalendarContract.Events.CONTENT_URI, values,
            ) != null
        }.getOrDefault(false)
    }

    private fun primaryCalendarId(context: Context): Long? = runCatching {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
        )
        var fallback: Long? = null
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            "${CalendarContract.Calendars.VISIBLE} = 1",
            null,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getLong(0)
                if (fallback == null) fallback = id
                if (cursor.getInt(1) != 0) return id
            }
        }
        fallback
    }.getOrNull()

    // ── Voice parsing: "kal shaam 5 baje meeting add karo" ───────────────

    data class ParsedEvent(val title: String, val beginMs: Long)

    /**
     * Parse an add-event phrase. Pure + unit-tested; [nowMs] injectable.
     * Returns null when no clear time is present (caller asks, never guesses
     * a time silently).
     */
    internal fun parseAddEvent(goal: String, nowMs: Long): ParsedEvent? {
        val g = goal.lowercase(Locale.US).trim()
        val addWords = listOf(
            "add karo", "add kar do", "calendar mein daalo", "calendar me daalo",
            "calendar mein add", "calendar me add", "event banao", "event bana do",
            "schedule karo", "schedule kar do", "reminder lagao", "yaad dilana",
        )
        if (addWords.none { it in g }) return null

        val dayOffset = when {
            "parso" in g || "day after tomorrow" in g -> 2
            "kal" in g || "tomorrow" in g -> 1
            else -> 0
        }
        val evening = listOf("shaam", "evening", "raat", "night", "pm")
            .any { it in g }
        val morning = listOf("subah", "morning", "am").any { it in g }
        val afternoon = listOf("dopahar", "afternoon", "noon").any { it in g }

        val timeMatch = Regex("""(\d{1,2})(?::(\d{2}))?\s*(baje|am|pm)?""")
            .findAll(g)
            .firstOrNull { m ->
                val hour = m.groupValues[1].toIntOrNull() ?: return@firstOrNull false
                hour in 1..23 && (m.groupValues[3].isNotEmpty() ||
                    m.groupValues[2].isNotEmpty())
            } ?: return null
        var hour = timeMatch.groupValues[1].toInt()
        val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
        val suffix = timeMatch.groupValues[3]
        when {
            suffix == "pm" || evening -> if (hour < 12) hour += 12
            suffix == "am" || morning -> if (hour == 12) hour = 0
            afternoon -> if (hour < 12) hour += 12
            hour in 1..7 && dayOffset == 0 -> {
                // "5 baje" said in the morning usually means evening; only
                // roll forward when that time today has already passed.
                val nowHour = Calendar.getInstance()
                    .apply { timeInMillis = nowMs }
                    .get(Calendar.HOUR_OF_DAY)
                if (nowHour >= hour) hour += 12
            }
        }
        if (hour > 23 || minute > 59) return null

        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // A time already past today rolls to tomorrow, and the confirmation
        // line always states the full day + time so the user can catch it.
        if (dayOffset == 0 && cal.timeInMillis <= nowMs) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val title = extractTitle(g)
        return ParsedEvent(title, cal.timeInMillis)
    }

    private fun extractTitle(g: String): String {
        var t = g
        val strip = listOf(
            "calendar mein daalo", "calendar me daalo", "calendar mein add karo",
            "calendar me add karo", "calendar mein add", "calendar me add",
            "add karo", "add kar do", "event banao", "event bana do",
            "schedule karo", "schedule kar do", "reminder lagao",
            "yaad dilana", "parso", "kal", "aaj", "tomorrow", "today",
            "shaam ko", "shaam", "subah", "dopahar", "raat ko", "raat",
            "evening", "morning", "afternoon", "night",
            "iris", "please", "karo", "kar do",
        )
        strip.forEach { t = t.replace(it, " ") }
        t = t.replace(Regex("""\d{1,2}(:\d{2})?\s*(baje|am|pm)?"""), " ")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return t.ifBlank { "Iris event" }
            .replaceFirstChar { it.uppercase(Locale.US) }
    }

    /** "Kal, Thursday 5:00 PM" style confirmation label. */
    fun whenLabel(beginMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val dayFmt = SimpleDateFormat("EEEE d MMM", Locale.US)
        val timeFmt = SimpleDateFormat("h:mm a", Locale.US)
        val startOfDay = { ms: Long ->
            Calendar.getInstance().apply {
                timeInMillis = ms
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }
        val diffDays = ((startOfDay(beginMs) - startOfDay(nowMs)) /
            (24L * 60 * 60 * 1000)).toInt()
        val dayWord = when (diffDays) {
            0 -> "Aaj"
            1 -> "Kal"
            2 -> "Parso"
            else -> dayFmt.format(beginMs)
        }
        return "$dayWord ${timeFmt.format(beginMs)}"
    }
}
