package com.aura.aura_ui.accessibility

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The realtime half of the Screen Vision System: what is on screen RIGHT
 * NOW, kept fresh by accessibility events instead of by polling.
 *
 * Two layers, deliberately different costs:
 *  - **Event layer (every event, ~free):** foreground package, window title,
 *    restricted flag, change counter and timestamp. Updated in
 *    [AuraAccessibilityService.onAccessibilityEvent] for structural/semantic
 *    events only; ambient churn (scrolls, animations, recompositions) never
 *    touches it, so the notificationTimeout=75 anti-flood fix stays intact
 *    and the UI thread does no tree walk per event.
 *  - **Content layer (debounced):** a [ScreenDescription] summary refreshed
 *    by the service a beat after the screen settles, at most once per
 *    [MIN_SUMMARY_INTERVAL_MS], and only for non-restricted apps. This is
 *    what lets the conversation plane answer "screen par kya hai" from
 *    current content instead of an app name from minutes ago.
 *
 * Freshness is explicit, never implied: [LiveScreenState.summary] carries
 * the package and time it was read at, and [LiveScreenState.freshSummary]
 * returns null once the screen has moved on — a stale summary must be
 * re-read, not quoted. [ScreenVisionSystem.describe] always re-reads fresh
 * regardless; this tracker is for grounding, not for acting.
 */
data class LiveScreenState(
    val packageName: String? = null,
    val appLabel: String? = null,
    val windowTitle: String? = null,
    val restricted: Boolean = false,
    /** When the screen last meaningfully changed (event layer). */
    val changedAtMs: Long = 0L,
    /** Monotonic count of meaningful changes; compare to detect "moved since I looked". */
    val changeCount: Long = 0L,
    val summary: ScreenDescription? = null,
) {
    /**
     * The content summary ONLY if it still describes the current screen:
     * same package, read after the last meaningful change, and not older
     * than [maxAgeMs]. Anything else is stale and returns null.
     */
    fun freshSummary(nowMs: Long, maxAgeMs: Long = FRESH_SUMMARY_MAX_AGE_MS): ScreenDescription? {
        val s = summary ?: return null
        if (restricted) return null
        if (s.packageName != packageName) return null
        if (s.capturedAtMs < changedAtMs) return null
        if (nowMs - s.capturedAtMs > maxAgeMs) return null
        return s
    }

    companion object {
        const val FRESH_SUMMARY_MAX_AGE_MS = 30_000L
    }
}

object LiveScreenTracker {

    /** Content summaries refresh at most this often, however busy the screen is. */
    const val MIN_SUMMARY_INTERVAL_MS = 2_000L

    /** How long after the last structural event the service waits before summarising. */
    const val SUMMARY_SETTLE_MS = 600L

    private val _state = MutableStateFlow(LiveScreenState())
    val state: StateFlow<LiveScreenState> = _state.asStateFlow()

    fun current(): LiveScreenState = _state.value

    fun reset() {
        _state.value = LiveScreenState()
    }

    /**
     * Event-layer update. Pure reducer in [reduceEvent]; this wrapper only
     * publishes when something actually changed, so StateFlow collectors are
     * not woken by duplicate events.
     */
    fun onScreenEvent(
        packageName: String,
        appLabel: String?,
        windowTitle: String?,
        restricted: Boolean,
        structural: Boolean,
        nowMs: Long,
    ) {
        val old = _state.value
        val next = reduceEvent(old, packageName, appLabel, windowTitle, restricted, structural, nowMs)
        if (next != old) _state.value = next
    }

    /** Content-layer update from a fresh extraction. Restricted screens never get a summary. */
    fun onSummary(description: ScreenDescription) {
        val old = _state.value
        if (old.restricted || description.packageName != old.packageName) return
        _state.value = old.copy(summary = description)
    }

    /**
     * Whether a debounced content refresh is due: a foreign, non-restricted
     * app is in front and the last summary is missing, stale, or older than
     * the minimum interval. Pure — the service owns the timer.
     */
    fun summaryRefreshDue(state: LiveScreenState, ownPackage: String, nowMs: Long): Boolean {
        val pkg = state.packageName ?: return false
        if (pkg.isBlank() || pkg == ownPackage || state.restricted) return false
        val s = state.summary
        if (s == null || s.packageName != pkg) return true
        if (s.capturedAtMs < state.changedAtMs) {
            return nowMs - s.capturedAtMs >= MIN_SUMMARY_INTERVAL_MS
        }
        return false
    }

    internal fun reduceEvent(
        old: LiveScreenState,
        packageName: String,
        appLabel: String?,
        windowTitle: String?,
        restricted: Boolean,
        structural: Boolean,
        nowMs: Long,
    ): LiveScreenState {
        if (packageName.isBlank()) return old
        val sameScreen = packageName == old.packageName &&
            windowTitle == old.windowTitle &&
            restricted == old.restricted
        if (sameScreen && !structural) return old
        if (sameScreen && structural && nowMs - old.changedAtMs < SUMMARY_SETTLE_MS) {
            // A burst of structural events for the same screen (window +
            // pane + dialog settling) is ONE change, not five — coalescing
            // here is what keeps this layer flood-proof.
            return old
        }
        return old.copy(
            packageName = packageName,
            appLabel = appLabel ?: old.appLabel.takeIf { packageName == old.packageName },
            windowTitle = windowTitle,
            restricted = restricted,
            changedAtMs = nowMs,
            changeCount = old.changeCount + 1,
            // Content from another app must never be quoted as this screen.
            summary = old.summary?.takeIf { it.packageName == packageName && !restricted },
        )
    }
}
