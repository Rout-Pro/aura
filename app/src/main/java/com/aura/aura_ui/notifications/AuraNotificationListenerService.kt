package com.aura.aura_ui.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.aura.aura_ui.agent.state.AuraStateStore
import com.aura.aura_ui.agent.state.NotificationBrief

/**
 * AURA's notification listener — the agent's **event sense**.
 *
 * The system binds this service once the user grants "Notification access"
 * (Settings → Notifications → Device & app notifications → AURA). While bound
 * it can read the status bar, fire notification actions (including
 * `RemoteInput` direct-reply), and dismiss entries. The same grant also
 * unlocks `MediaSessionManager.getActiveSessions` for [com.aura.aura_ui.mcp.bridge.AppMediaBridge].
 *
 * The service itself holds NO logic beyond a static handle: the MCP bridge
 * ([com.aura.aura_ui.mcp.bridge.AppNotificationBridge]) reaches it through
 * [current] and does the mapping. All policy (sensitive-package filtering,
 * reply-text screening) lives server-side in the tool layer.
 */
class AuraNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        current = this
        Log.i(TAG, "Notification listener connected")
        feedState()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) = scheduleFeedState()

    override fun onNotificationRemoved(sbn: StatusBarNotification?) = scheduleFeedState()

    // Coalescing: listener callbacks arrive on the main thread, and chatty
    // apps (media progress, download percentages, message bursts) post/remove
    // many times a second. Each feedState() re-reads the whole status bar and
    // resolves app labels — doing that per callback is main-thread IPC churn
    // for a greeting hint nobody reads more than once per conversation.
    // A 300 ms trailing debounce collapses a burst into one read; the state
    // is at most 300 ms stale, which nothing downstream can observe.
    private val feedHandler = Handler(Looper.getMainLooper())
    private val feedRunnable = Runnable { feedState() }

    private fun scheduleFeedState() {
        feedHandler.removeCallbacks(feedRunnable)
        feedHandler.postDelayed(feedRunnable, FEED_DEBOUNCE_MS)
    }

    /**
     * Publish what is waiting to [com.aura.aura_ui.agent.state.AuraStateStore], so AURA can open a
     * conversation with "Sarah's been trying to reach you" instead of a blank hello.
     *
     * **App and sender only — never the message body.** This state is sent to Google as part of the
     * Live prompt, so the contents of a message must not travel with it. Only notifications a
     * person is waiting on are kept ([isWaitingOn]).
     */
    private fun feedState() {
        runCatching {
            val briefs = snapshots()
                .asSequence()
                .filter { sbn ->
                    val n = sbn.notification
                    isWaitingOn(
                        ongoing = sbn.isOngoing,
                        flags = n.flags,
                        category = n.category,
                        hasMediaSession = n.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true,
                    )
                }
                .filterNot { it.packageName == packageName }
                .map { sbn ->
                    // Title only, capped. A title that itself looks like an
                    // OTP/bank alert is dropped: this brief leaves the
                    // device in the Live prompt.
                    val title = sbn.notification.extras
                        ?.getCharSequence(Notification.EXTRA_TITLE)?.toString()
                        ?.trim()?.take(MAX_TITLE_CHARS)
                        ?.takeIf { it.isNotBlank() }
                        ?.takeUnless { com.aura.aura_ui.sms.SmsKeywords.looksLikeOtp(it) }
                    NotificationBrief(
                        app = appLabel(sbn.packageName).take(MAX_TITLE_CHARS),
                        sender = title,
                    )
                }
                .distinct()
                .take(MAX_BRIEFS)
                .toList()
            AuraStateStore.onNotifications(briefs)
        }.onFailure { Log.w(TAG, "notification state feed failed: ${it.javaClass.simpleName}") }
    }

    // PackageManager label lookups are IPC; the same few packages post most
    // notifications. Bounded so a long-lived listener cannot grow it forever.
    private val appLabelCache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_CACHED_LABELS
    }

    private fun appLabel(pkg: String): String = appLabelCache.getOrPut(pkg) {
        runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    override fun onListenerDisconnected() {
        feedHandler.removeCallbacks(feedRunnable)
        if (current === this) current = null
        Log.i(TAG, "Notification listener disconnected")
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        feedHandler.removeCallbacks(feedRunnable)
        if (current === this) current = null
        super.onDestroy()
    }

    /** Live status-bar snapshot; empty when the system returns null. */
    fun snapshots(): List<StatusBarNotification> =
        runCatching { activeNotifications?.toList() }.getOrNull().orEmpty()

    /**
     * Fire the [Notification.Action] titled [actionTitle] on the notification
     * with [key]. When [replyText] is non-null the action's `RemoteInput` is
     * filled first (direct reply). Returns null on success, error text on failure.
     */
    fun fireAction(key: String, actionTitle: String, replyText: String?): String? {
        val sbn = snapshots().firstOrNull { it.key == key }
            ?: return "notification no longer active"
        val action = sbn.notification.actions.orEmpty().firstOrNull {
            it.title?.toString()?.trim()?.equals(actionTitle.trim(), ignoreCase = true) == true
        } ?: return "action not found"
        val pendingIntent = action.actionIntent ?: return "action has no intent"

        return runCatching {
            if (replyText != null) {
                val remoteInputs = action.remoteInputs
                    ?: return "action does not accept reply text"
                val fillIn = Intent()
                val results = Bundle()
                remoteInputs.forEach { results.putCharSequence(it.resultKey, replyText.take(2_000)) }
                RemoteInput.addResultsToIntent(remoteInputs, fillIn, results)
                pendingIntent.send(this, 0, fillIn)
            } else {
                pendingIntent.send()
            }
            null
        }.getOrElse { t ->
            when (t) {
                is PendingIntent.CanceledException -> "action intent was cancelled by its app"
                else -> "failed to fire action (${t.javaClass.simpleName})"
            }
        }
    }

    /** Dismiss by key. Returns null on success, error text on failure. */
    fun dismiss(key: String): String? = runCatching {
        cancelNotification(key)
        null as String?
    }.getOrElse { "failed to dismiss (${it.javaClass.simpleName})" }

    companion object {
        private const val TAG = "AuraNotifListener"
        private const val FEED_DEBOUNCE_MS = 300L
        private const val MAX_CACHED_LABELS = 64
        private const val MAX_BRIEFS = 10
        private const val MAX_TITLE_CHARS = 60

        /**
         * Whether a notification is something a person is waiting on, as opposed to app chrome.
         *
         * - Why: a paused or stopped media player (Apple Music, Spotify) is no longer ongoing but
         *   stays in the shade with the track name as its title, so it was greeted as an unread
         *   message from the song. Media is recognised by its session or transport category.
         * - Group summaries are dropped because their children are already counted.
         */
        fun isWaitingOn(ongoing: Boolean, flags: Int, category: String?, hasMediaSession: Boolean): Boolean =
            !ongoing &&
                !hasMediaSession &&
                category !in NOT_WAITING_CATEGORIES &&
                flags and (Notification.FLAG_FOREGROUND_SERVICE or Notification.FLAG_GROUP_SUMMARY) == 0

        private val NOT_WAITING_CATEGORIES = setOf(
            Notification.CATEGORY_TRANSPORT,
            Notification.CATEGORY_SERVICE,
            Notification.CATEGORY_PROGRESS,
            Notification.CATEGORY_STATUS,
            Notification.CATEGORY_SYSTEM,
        )

        /** Set while the system has the listener bound; null otherwise. */
        @Volatile
        var current: AuraNotificationListenerService? = null
            private set

        /** Whether the user has granted Notification access to AURA. */
        fun isAccessGranted(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)

        /** Component name — also the key MediaSessionManager needs. */
        fun componentName(context: Context): ComponentName =
            ComponentName(context, AuraNotificationListenerService::class.java)
    }
}
