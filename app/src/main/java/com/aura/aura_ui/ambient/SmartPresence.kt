package com.aura.aura_ui.ambient

import com.aura.aura_ui.intelligence.ProactivePolicy
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId

/**
 * Smart Presence: the availability state the USER selected, plus quiet
 * hours and user-defined scheduled changes.
 *
 * There is deliberately no inference here — no location, no app-usage, no
 * screen state, no "you seem busy". The only inputs are choices the user
 * made themselves (manual state, a schedule they wrote, quiet hours they
 * set, a temporary override they tapped), and the user's override always
 * wins over every schedule. Presence only ever makes AURA quieter; it
 * never blocks the user from talking to AURA.
 */
enum class PresenceState(val label: String, val blurb: String) {
    AVAILABLE("Available", "Suggestions and reminders may reach you"),
    BUSY("Busy", "Only urgent reminders interrupt"),
    FOCUS("Focus", "Nothing proactive interrupts"),
    DND("Do Not Disturb", "Nothing proactive interrupts"),
    AWAY("Away", "Only urgent reminders interrupt; the rest wait"),
    OFFLINE("Offline", "AURA stays silent until you return"),
}

/** Where the currently effective presence came from — shown in the UI. */
enum class PresenceSource { OVERRIDE, SCHEDULE, QUIET_HOURS, MANUAL }

data class PresenceResolution(
    val state: PresenceState,
    val source: PresenceSource,
    /** Plain-language reason, e.g. "Your 9 AM–6 PM schedule". */
    val detail: String,
)

/**
 * One user-written scheduled presence change, e.g. Focus 9:00–18:00 on
 * weekdays. [daysMask] bit 0 = Monday … bit 6 = Sunday; 0 means every day.
 * A window whose end is before its start wraps past midnight.
 */
@Serializable
data class PresenceSchedule(
    val id: String,
    val state: String,
    val startMinute: Int,
    val endMinute: Int,
    val daysMask: Int = 0,
    val enabled: Boolean = true,
    val label: String = "",
) {
    val presenceState: PresenceState
        get() = runCatching { PresenceState.valueOf(state) }
            .getOrDefault(PresenceState.AVAILABLE)

    fun isActiveAt(nowEpochMs: Long, zone: ZoneId): Boolean {
        if (!enabled || startMinute == endMinute) return false
        val dateTime = Instant.ofEpochMilli(nowEpochMs).atZone(zone)
        val minute = dateTime.hour * 60 + dateTime.minute
        val start = startMinute.mod(24 * 60)
        val end = endMinute.mod(24 * 60)
        // DayOfWeek.value: Monday=1 … Sunday=7.
        fun dayMatches(dayValue: Int): Boolean =
            daysMask == 0 || (daysMask and (1 shl (dayValue - 1))) != 0
        return if (start < end) {
            dayMatches(dateTime.dayOfWeek.value) && minute in start until end
        } else {
            // Wrapped window: the evening part belongs to today, the
            // after-midnight part belongs to yesterday's schedule.
            (minute >= start && dayMatches(dateTime.dayOfWeek.value)) ||
                (minute < end && dayMatches(dateTime.minusDays(1).dayOfWeek.value))
        }
    }
}

/**
 * Everything presence needs, all user-chosen. Persisted by [AmbientStore];
 * the resolution logic is pure so it is unit-testable without Android.
 */
data class PresenceSettings(
    val manualState: PresenceState = PresenceState.AVAILABLE,
    /** Temporary user override; wins over schedules and quiet hours. */
    val overrideState: PresenceState? = null,
    val overrideUntilEpochMs: Long = 0L,
    val quietHoursEnabled: Boolean = false,
    /** Minutes from midnight, local time; may wrap (22:00–07:00). */
    val quietStartMinute: Int = 22 * 60,
    val quietEndMinute: Int = 7 * 60,
    val quietState: PresenceState = PresenceState.DND,
    val schedules: List<PresenceSchedule> = emptyList(),
) {
    /** The user tapped a state: it applies now and cancels any override. */
    fun withManual(state: PresenceState): PresenceSettings =
        copy(manualState = state, overrideState = null, overrideUntilEpochMs = 0L)

    /** "Focus for the next 2 hours" — a temporary, user-set override. */
    fun withOverride(state: PresenceState, untilEpochMs: Long): PresenceSettings =
        copy(overrideState = state, overrideUntilEpochMs = untilEpochMs)

    fun clearOverride(): PresenceSettings =
        copy(overrideState = null, overrideUntilEpochMs = 0L)
}

object SmartPresence {

    /**
     * Effective presence right now. Priority, highest first:
     * user override → user schedule → quiet hours → manual state.
     * Nothing else can change the answer.
     */
    fun resolve(
        settings: PresenceSettings,
        nowEpochMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): PresenceResolution {
        val override = settings.overrideState
        if (override != null && settings.overrideUntilEpochMs > nowEpochMs) {
            return PresenceResolution(
                state = override,
                source = PresenceSource.OVERRIDE,
                detail = "You set ${override.label} until " +
                    ProactivePolicy.minuteLabel(
                        ProactivePolicy.minuteOfDay(settings.overrideUntilEpochMs, zone),
                    ),
            )
        }
        settings.schedules.firstOrNull { it.isActiveAt(nowEpochMs, zone) }?.let { schedule ->
            return PresenceResolution(
                state = schedule.presenceState,
                source = PresenceSource.SCHEDULE,
                detail = schedule.label.ifBlank {
                    "Your schedule: ${schedule.presenceState.label} " +
                        "${ProactivePolicy.minuteLabel(schedule.startMinute)}–" +
                        ProactivePolicy.minuteLabel(schedule.endMinute)
                },
            )
        }
        if (settings.quietHoursEnabled &&
            ProactivePolicy.inQuietHours(
                ProactivePolicy.minuteOfDay(nowEpochMs, zone),
                settings.quietStartMinute,
                settings.quietEndMinute,
            )
        ) {
            return PresenceResolution(
                state = settings.quietState,
                source = PresenceSource.QUIET_HOURS,
                detail = "Quiet hours " +
                    "${ProactivePolicy.minuteLabel(settings.quietStartMinute)}–" +
                    ProactivePolicy.minuteLabel(settings.quietEndMinute),
            )
        }
        return PresenceResolution(
            state = settings.manualState,
            source = PresenceSource.MANUAL,
            detail = "You set ${settings.manualState.label}",
        )
    }

    /**
     * May a proactive interruption reach the user in [state]? [urgent] is
     * for time-critical reminders the user themselves set. Focus / DND /
     * Offline silence everything proactive; the item still waits in the
     * dashboard for when the user opens AURA.
     */
    fun canInterrupt(state: PresenceState, urgent: Boolean = false): Boolean =
        when (state) {
            PresenceState.AVAILABLE -> true
            PresenceState.BUSY, PresenceState.AWAY -> urgent
            PresenceState.FOCUS, PresenceState.DND, PresenceState.OFFLINE -> false
        }

    /** Validate a schedule the user is about to save; empty = valid. */
    fun validateSchedule(schedule: PresenceSchedule): List<String> = buildList {
        if (schedule.startMinute !in 0 until 24 * 60) add("Start time is not a valid time of day.")
        if (schedule.endMinute !in 0 until 24 * 60) add("End time is not a valid time of day.")
        if (schedule.startMinute == schedule.endMinute) {
            add("Start and end are the same — the schedule would never apply.")
        }
        if (schedule.daysMask !in 0..0b1111111) add("Days selection is invalid.")
    }
}
