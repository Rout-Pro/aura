package com.aura.aura_ui.intelligence

import java.time.Instant
import java.time.ZoneId

/**
 * When AURA may proactively notify. Pure and conservative: every gate must
 * pass — master switch ON, outside quiet hours, inside the frequency
 * budget. Failing any gate means silence, never a delayed burst.
 */
object ProactivePolicy {

    /** Is [minuteOfDay] inside the quiet window? The window may wrap midnight. */
    fun inQuietHours(minuteOfDay: Int, quietStartMinute: Int, quietEndMinute: Int): Boolean {
        val start = quietStartMinute.mod(24 * 60)
        val end = quietEndMinute.mod(24 * 60)
        val now = minuteOfDay.mod(24 * 60)
        if (start == end) return false // zero-length window = no quiet hours
        return if (start < end) {
            now in start until end
        } else {
            now >= start || now < end
        }
    }

    fun minuteOfDay(nowEpochMs: Long, zone: ZoneId = ZoneId.systemDefault()): Int {
        val time = Instant.ofEpochMilli(nowEpochMs).atZone(zone).toLocalTime()
        return time.hour * 60 + time.minute
    }

    /**
     * @param notifiedToday proactive notifications already sent today.
     * @param lastNotifiedAtEpochMs when the last one went out (0 = never).
     */
    fun canNotify(
        settings: ProactiveSettings,
        nowEpochMs: Long,
        notifiedToday: Int,
        lastNotifiedAtEpochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        if (!settings.masterEnabled) return false
        if (inQuietHours(minuteOfDay(nowEpochMs, zone), settings.quietStartMinute, settings.quietEndMinute)) {
            return false
        }
        if (notifiedToday >= settings.frequency.maxPerDay) return false
        if (lastNotifiedAtEpochMs > 0L &&
            nowEpochMs - lastNotifiedAtEpochMs < settings.frequency.minGapMs
        ) {
            return false
        }
        return true
    }

    /** "10:00 PM" style label for a minute-of-day, for settings rows. */
    fun minuteLabel(minuteOfDay: Int): String {
        val m = minuteOfDay.mod(24 * 60)
        val hour24 = m / 60
        val minute = m % 60
        val suffix = if (hour24 < 12) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return if (minute == 0) "$hour12 $suffix" else "%d:%02d %s".format(hour12, minute, suffix)
    }
}
