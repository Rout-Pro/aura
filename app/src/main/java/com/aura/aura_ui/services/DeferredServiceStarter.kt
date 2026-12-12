package com.aura.aura_ui.services

import android.content.Context
import android.util.Log
import com.aura.aura_ui.data.preferences.OnboardingPreferences
import com.aura.aura_ui.overlay.VisualFeedbackOverlayService
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Staggered, post-first-frame start for the two services MainActivity used to
 * fire synchronously in `onCreate`, before `setContent`:
 *
 *  1. [VisualFeedbackOverlayService] — whose `onCreate` added a full-screen
 *     overlay window, and
 *  2. [AssistantForegroundService] (the on-device MCP server) — notification
 *     channel + `startForeground` + pref listeners on the main thread, then
 *     ~15 bridge constructions and a socket bind behind it.
 *
 * That stacking is exactly what the user felt as "permission dekar back aane
 * par poora phone lag": returning from the system "Display over other apps"
 * screen after the OEM had killed the process re-ran Application.onCreate +
 * MainActivity.onCreate, and both services' main-thread work queued ahead of
 * the onboarding page's first frame — during onboarding, when neither
 * service is needed at all.
 *
 * Rules here:
 *  - Nothing starts until onboarding is complete. MainActivity calls
 *    [schedule] on every launch and again from onboarding's `onDone`; while
 *    onboarding is unfinished this is a no-op, and the `onDone` call is the
 *    one that takes effect.
 *  - Starts are staggered (visual feedback first, MCP ~1 s later) so their
 *    main-thread work never lands in the same frame budget as each other or
 *    as the page transition the user is watching.
 *  - Duplicate calls while a schedule is pending coalesce into one; after it
 *    runs, a later call re-checks whether each service is actually running
 *    (so reopening the app after the user stopped MCP from MCP Center still
 *    restarts it, exactly as the old unconditional start did).
 *  - Own process-wide scope, not the Activity's: the wake-word-unlock path
 *    finishes MainActivity immediately and must not cancel the MCP start.
 */
object DeferredServiceStarter {

    private const val TAG = "DeferredServices"

    /** Let the first frame / page transition win before any service work. */
    private const val VISUAL_FEEDBACK_DELAY_MS = 600L

    /** Gap between the two starts so their main-thread costs don't stack. */
    private const val MCP_STAGGER_MS = 1_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val scheduled = AtomicBoolean(false)

    fun schedule(context: Context) {
        // Onboarding first: neither the ripple window nor the MCP server is
        // needed while the user is still granting permissions, and starting
        // them mid-wizard is the lag being fixed. onDone re-calls schedule().
        if (!OnboardingPreferences.isOnboardingCompleted()) {
            Log.d(TAG, "Onboarding incomplete — deferring service starts")
            return
        }
        if (!scheduled.compareAndSet(false, true)) {
            Log.d(TAG, "Service start already scheduled — coalescing")
            return
        }
        val appContext = context.applicationContext
        scope.launch {
            try {
                delay(VISUAL_FEEDBACK_DELAY_MS)
                // Re-check at fire time: onboarding state (or a reset) may
                // have changed while the delay ran.
                if (!OnboardingPreferences.isOnboardingCompleted()) return@launch
                // Guarded: an exception in this Main-dispatcher launch is an
                // uncaught crash; a service that fails to start must not
                // take the app down with it.
                runCatching { VisualFeedbackOverlayService.startIfNeeded(appContext) }
                    .onFailure { Log.e(TAG, "Visual feedback start failed", it) }

                delay(MCP_STAGGER_MS)
                if (!OnboardingPreferences.isOnboardingCompleted()) return@launch
                runCatching { AssistantForegroundService.ensureMcpServerRunning(appContext) }
                    .onFailure { Log.e(TAG, "MCP service start failed", it) }
            } finally {
                scheduled.set(false)
            }
        }
    }
}
