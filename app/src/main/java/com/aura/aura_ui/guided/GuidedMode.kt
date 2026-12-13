package com.aura.aura_ui.guided

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.mcp.AppRestrictedApps
import kotlinx.coroutines.delay

/**
 * Show-me-how flow (v19, Team J): open the right Settings page, find the right
 * control by its on-screen label, ring it for a few seconds, and let the USER
 * tap. Iris never taps, scrolls, or types in this mode — teaching, not doing.
 *
 * Hard guards, checked before any ring is drawn:
 *  - foreground app is a restricted app (banking/payment/auth, the user's own
 *    [AppRestrictedApps] list) → no ring, no page open;
 *  - a password field is on screen → no ring;
 *  - no overlay route (accessibility off AND overlay permission not granted)
 *    → the page still opens, the steps are still spoken, and the result says
 *    plainly that the ring needs a permission, with the page to grant it.
 */
object GuidedMode {

    private const val TAG = "GuidedMode"

    sealed class Result(val spoken: String) {
        /** Page open, control ringed. [label] is the exact on-screen words found. */
        class Highlighted(val topic: GuidedTopic, val label: String) :
            Result(topic.spokenSteps)

        /** Page open, but the control was not on the visible part of it. */
        class OpenedNotFound(val topic: GuidedTopic) : Result(
            "${topic.title} ka page khul gaya, lekin woh option abhi screen par " +
                "nahi dikh raha — thoda neeche scroll karke dekho. " + topic.spokenSteps,
        )

        /** Page open + steps, but no ring could be drawn without a permission. */
        class NeedsOverlayPermission(val topic: GuidedTopic, val permissionIntent: Intent) : Result(
            "${topic.title} ka page khul gaya. Ghaira dikhane ke liye mujhe " +
                "\"Display over other apps\" ki permission chahiye, ya Accessibility on kar do. " +
                topic.spokenSteps,
        )

        /** Banking/password screen — refused before doing anything. */
        class BlockedSensitive(val reason: String) : Result(reason)

        class NoTopicMatch(val suggestions: List<String>) : Result(
            "Yeh sikhana abhi meri list mein nahi hai. Main yeh sikha sakti hoon: " +
                suggestions.joinToString(", ") + ".",
        )

        class SettingsOpenFailed(val topic: GuidedTopic) : Result(
            "Is phone par ${topic.title} ka settings page nahi khul paya. " +
                "Settings app kholkar search mein \"${topic.title}\" likhkar dekho.",
        )
    }

    /**
     * Teach [request] ("text size bada karna sikhao"). Suspends while the
     * Settings page settles and the control is searched for (up to ~6 s).
     */
    suspend fun showMeHow(context: Context, request: String): Result {
        val topic = GuidedTopics.match(request)
            ?: return Result.NoTopicMatch(GuidedTopics.all.take(6).map { it.title })
        return showMeHow(context, topic)
    }

    suspend fun showMeHow(context: Context, topic: GuidedTopic): Result {
        val app = context.applicationContext

        sensitiveBlockReason(app)?.let { return Result.BlockedSensitive(it) }

        if (!openSettingsPage(app, topic)) return Result.SettingsOpenFailed(topic)

        // The page needs a moment to render; poll the accessibility tree for
        // the control instead of guessing a fixed delay. Without the service
        // there is no tree to search — the steps are still spoken.
        val found = findTarget(topic)
        if (found == null) {
            // No accessibility service = no tree to search, so no ring can be
            // placed even with the overlay permission — say that, don't blame
            // the page layout.
            return if (AuraAccessibilityService.instance == null || !GuidedOverlay.canShow(app)) {
                Result.NeedsOverlayPermission(topic, overlayPermissionIntent(app))
            } else {
                Result.OpenedNotFound(topic)
            }
        }

        // Re-check at draw time: the page we opened could itself be showing a
        // password field (e.g. Wi-Fi join), and the foreground may have changed.
        sensitiveBlockReason(app)?.let { return Result.BlockedSensitive(it) }

        val shown = GuidedOverlay.show(app, found.bounds, "Yahan tap karo: ${found.label}")
        return if (shown) {
            Result.Highlighted(topic, found.label)
        } else {
            Result.NeedsOverlayPermission(topic, overlayPermissionIntent(app))
        }
    }

    fun dismiss() = GuidedOverlay.dismiss()

    // ── guards ───────────────────────────────────────────────────────────────

    /**
     * Non-null when the current screen must not be annotated: a restricted
     * (banking/payment/auth) app in front, or any password field visible.
     * Settings itself is never restricted, so the normal flow passes.
     */
    internal fun sensitiveBlockReason(context: Context): String? {
        val root = runCatching {
            AuraAccessibilityService.instance?.rootInActiveWindow
        }.getOrNull() ?: return null
        val pkg = root.packageName?.toString()
        if (!pkg.isNullOrBlank() && pkg != context.packageName) {
            val entry = runCatching { AppRestrictedApps.get(context).entryFor(pkg) }.getOrNull()
            if (entry != null) {
                return "Yeh ${entry.appName} ki screen hai — banking/password wali screen par " +
                    "main ghaira nahi banati. Pehle is app se bahar aao, phir sikha dungi."
            }
        }
        if (containsPasswordField(root, depth = 0)) {
            return "Screen par password wala khana dikh raha hai — wahan main ghaira nahi " +
                "banati. Password tum khud daalo, main intezaar karti hoon."
        }
        return null
    }

    private fun containsPasswordField(node: AccessibilityNodeInfo, depth: Int): Boolean {
        if (depth > 25) return false
        if (runCatching { node.isPassword }.getOrDefault(false)) return true
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            if (containsPasswordField(child, depth + 1)) return true
        }
        return false
    }

    // ── settings page + target search ────────────────────────────────────────

    private fun openSettingsPage(context: Context, topic: GuidedTopic): Boolean {
        val intent = Intent(topic.settingsAction).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val opened = runCatching { context.startActivity(intent) }.isSuccess
        if (opened) return true
        // OEM without that page: Settings home is still a truthful landing.
        Log.w(TAG, "settings action ${topic.settingsAction} failed, falling back to home")
        return runCatching {
            context.startActivity(
                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
    }

    internal data class FoundTarget(val label: String, val bounds: Rect)

    /**
     * Poll the tree for a visible node whose text/content-description matches
     * one of the topic's labels. Exact (case-insensitive) matches win over
     * substring matches; among equals the smallest on-screen area wins, so a
     * row label beats the whole scrolling container that contains it.
     */
    private suspend fun findTarget(topic: GuidedTopic): FoundTarget? {
        val service = AuraAccessibilityService.instance ?: run {
            delay(SETTLE_MS)
            return null
        }
        repeat(POLL_ATTEMPTS) {
            delay(POLL_MS)
            val root = service.rootInActiveWindow ?: return@repeat
            // Only annotate Settings-like pages we opened; if the user already
            // wandered into another app, do not ring things there.
            val pkg = root.packageName?.toString().orEmpty()
            if (pkg.isNotEmpty() && !isSettingsPackage(pkg)) return@repeat
            searchTree(root, topic.targetLabels, depth = 0)?.let { return it }
        }
        return null
    }

    internal fun isSettingsPackage(pkg: String): Boolean =
        pkg == "com.android.settings" || pkg.endsWith(".settings") ||
            pkg.contains("settings", ignoreCase = true)

    private fun searchTree(
        node: AccessibilityNodeInfo,
        labels: List<String>,
        depth: Int,
    ): FoundTarget? {
        if (depth > 30) return null
        var best: FoundTarget? = null
        var bestScore: Triple<Int, Int, Int>? = null

        fun consider(candidate: AccessibilityNodeInfo) {
            if (!candidate.isVisibleToUser) return
            val bounds = Rect().also { candidate.getBoundsInScreen(it) }
            if (bounds.isEmpty || bounds.width() < 24 || bounds.height() < 24) return
            val texts = listOfNotNull(
                candidate.text?.toString(),
                candidate.contentDescription?.toString(),
            ).map { it.trim() }.filter { it.isNotEmpty() }
            for (text in texts) {
                for ((labelIndex, label) in labels.withIndex()) {
                    val score = when {
                        text.equals(label, ignoreCase = true) -> 0
                        text.contains(label, ignoreCase = true) -> 1
                        else -> continue
                    }
                    // Prefer exact, then the topic's earlier (more specific)
                    // label, then smaller area (the row, not the page).
                    val ranked = Triple(score, labelIndex, bounds.width() * bounds.height())
                    val current = bestScore
                    if (current == null ||
                        ranked.first < current.first ||
                        (ranked.first == current.first && ranked.second < current.second) ||
                        (ranked.first == current.first && ranked.second == current.second &&
                            ranked.third < current.third)
                    ) {
                        bestScore = ranked
                        best = FoundTarget(label = text, bounds = Rect(bounds))
                    }
                }
            }
        }

        fun walk(n: AccessibilityNodeInfo, d: Int) {
            if (d > 30) return
            consider(n)
            for (i in 0 until n.childCount) {
                n.getChild(i)?.let { walk(it, d + 1) }
            }
        }
        walk(node, depth)
        return best
    }

    private fun overlayPermissionIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private const val SETTLE_MS = 800L
    private const val POLL_MS = 500L
    private const val POLL_ATTEMPTS = 12 // ~6 s for the page to render
}
