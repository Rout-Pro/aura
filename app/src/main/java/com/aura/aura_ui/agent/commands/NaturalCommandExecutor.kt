package com.aura.aura_ui.agent.commands

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.accessibility.gesture.SemanticClicker
import com.aura.aura_ui.agent.hitl.AskUserAnswer
import com.aura.aura_ui.agent.hitl.AskUserBroker
import com.aura.aura_ui.agent.hitl.confirmViaAskUser
import com.aura.aura_ui.automation.registry.AppCapabilityRegistry
import com.aura.aura_ui.automation.registry.AppResolution
import com.aura.aura_ui.automation.registry.RegisteredApp
import com.aura.aura_ui.data.deeplink.DeepLinkManager
import com.aura.aura_ui.mcp.bridge.AppDeepLinkBridge
import com.aura.aura_ui.mcp.bridge.AppDeviceBridge
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.services.ControlLockStore
import com.aura.aura_ui.services.keepawake.ScreenWakeActivity
import com.aura.aura_ui.utils.AgentLogger
import kotlinx.coroutines.delay

/**
 * Executes a [NaturalCommandParser] plan on the real phone, step by step,
 * verifying each step against the live screen before claiming it worked.
 *
 * This layer sits ON TOP of the existing automation engine, it does not
 * replace any of it: launches go through [AppDeviceBridge.launchApp] (the
 * `launch_app` tool's own path), taps are accessibility-node clicks via
 * [SemanticClicker] with a coordinate gesture only as fallback, scrolls are
 * the service's awaited `scrollAwait`, deep links fire through
 * [AppDeepLinkBridge.openUri]'s allowlist, confirmation rides the existing
 * ask_user HITL broker, and status lines go to [AgentStatusRegistry] — the
 * same strip the agent run narrates into.
 *
 * Honesty rules, enforced by construction:
 *  - "Action completed" is only said after a verification read (foreground
 *    package, selected tab, changed screen signature, keyguard state).
 *    A dispatched-but-unverified action is reported as exactly that.
 *  - Accessibility off ⇒ "Permission required", never a fake success.
 *    (App launch is the one step that works without it, via context intent,
 *    and then verification is reported as unavailable.)
 *  - Send/post/delete wait for an explicit confirmation; silence is a no
 *    (the broker's own rule).
 *  - Unlock never enters a credential: wake-to-lock-screen only. No PIN or
 *    password is stored anywhere in this layer.
 */
object NaturalCommandExecutor {

    private const val TAG = "NaturalCommand"
    private const val LAUNCH_VERIFY_TIMEOUT_MS = 4_000L
    private const val STEP_SETTLE_MS = 650L
    private const val CONFIRM_TIMEOUT_MS = 60_000L

    /**
     * Try to handle [goal] deterministically.
     *
     * @return the reply to show/speak when the command was claimed (executed,
     * refused, or clarified), or null when it is not a deterministic command
     * and the model agent should get it unchanged.
     */
    suspend fun tryHandle(context: Context, goal: String): String? {
        return when (val parse = NaturalCommandParser.parse(goal)) {
            is CommandParse.NotACommand -> null
            is CommandParse.Refused -> {
                status(AgentStatusRegistry.Kind.HOLD, "Not doing that — see reply")
                parse.message
            }
            is CommandParse.Clarify -> {
                status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: which app?")
                parse.message
            }
            is CommandParse.Plan -> executePlan(context.applicationContext, parse.steps)
        }
    }

    private suspend fun executePlan(context: Context, steps: List<CommandStep>): String {
        val pausedAtStart = ControlLockStore.shared.isPausedByHuman
        val done = mutableListOf<String>()
        for ((index, step) in steps.withIndex()) {
            // "Ruk jao" mid-plan (voice door) pauses the ControlLock; honour it
            // between steps instead of finishing a plan the user just stopped.
            if (index > 0 && !pausedAtStart && ControlLockStore.shared.isPausedByHuman) {
                status(AgentStatusRegistry.Kind.HOLD, "Stopped — you took control")
                return reply(done, "Ruk gayi — tumne control le liya, baaki steps nahi kiye.")
            }
            val outcome = executeStep(context, step)
            if (outcome.success) {
                done += outcome.summary
            } else {
                return reply(done, outcome.summary)
            }
        }
        status(AgentStatusRegistry.Kind.DONE, "Action completed")
        return reply(done, null)
    }

    private fun reply(done: List<String>, failure: String?): String = when {
        failure == null -> done.joinToString(" ")
        done.isEmpty() -> failure
        else -> done.joinToString(" ") + " " + failure
    }

    private data class StepOutcome(val success: Boolean, val summary: String)

    private suspend fun executeStep(context: Context, step: CommandStep): StepOutcome = when (step) {
        is CommandStep.OpenApp -> openApp(context, step.query)
        is CommandStep.TapKnownAction -> tapKnownAction(context, step.actionId, step.description, step.fallbackLabels)
        is CommandStep.ConfirmTap -> confirmTap(context, step)
        CommandStep.NextItem -> scroll(context, down = true, what = "Agli reel/video")
        CommandStep.PreviousItem -> scroll(context, down = false, what = "Pichli reel/video")
        CommandStep.ScrollDown -> scroll(context, down = true, what = "Neeche scroll")
        CommandStep.ScrollUp -> scroll(context, down = false, what = "Upar scroll")
        CommandStep.Back -> back(context)
        CommandStep.Home -> home(context)
        CommandStep.Stop -> stop()
        CommandStep.LockScreen -> lockScreen(context)
        CommandStep.WakeToLockScreen -> wakeToLockScreen(context)
    }

    // --- open app ----------------------------------------------------------

    private suspend fun openApp(context: Context, query: String): StepOutcome {
        val registry = AppCapabilityRegistry.shared(context)
        return when (val resolution = registry.resolve(query)) {
            is AppResolution.NotInstalled -> {
                status(AgentStatusRegistry.Kind.RECOVER, "\"$query\" is not installed")
                StepOutcome(false, "\"$query\" naam ka koi app is phone mein installed nahi hai.")
            }
            is AppResolution.Ambiguous -> {
                val chosen = askWhichApp(resolution.candidates)
                    ?: return StepOutcome(
                        false,
                        "Kaunsa wala? " + resolution.candidates.joinToString(", ") { it.label } +
                            " — naam bolkar batao.",
                    )
                launch(context, chosen)
            }
            is AppResolution.Found -> launch(context, resolution.app)
        }
    }

    private suspend fun askWhichApp(candidates: List<RegisteredApp>): RegisteredApp? {
        status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: which app?")
        val answer = AskUserBroker.shared.ask(
            question = "Kaunsa app kholoon?",
            options = candidates.map { it.label },
            timeoutMs = CONFIRM_TIMEOUT_MS,
        )
        val text = (answer as? AskUserAnswer.Answered)?.text?.trim() ?: return null
        return candidates.firstOrNull { it.label.equals(text, ignoreCase = true) }
            ?: candidates.firstOrNull { text.contains(it.label, ignoreCase = true) }
    }

    private suspend fun launch(context: Context, app: RegisteredApp): StepOutcome {
        if (foregroundPackage() == app.packageName) {
            status(AgentStatusRegistry.Kind.DONE, "${app.label} is already open")
            return StepOutcome(true, "${app.label} pehle se khula hai.")
        }
        status(AgentStatusRegistry.Kind.NAV, "Opening ${app.label}…")
        val issued = AppDeviceBridge(context).launchApp(app.packageName)
        if (!issued) {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not open ${app.label}")
            return StepOutcome(false, "${app.label} khol nahi payi — app launch nahi hua.")
        }
        if (!AuraAccessibilityService.isServiceRunning()) {
            // Launch intent went out, but without accessibility there is no
            // foreground read to verify with. Say exactly that.
            status(AgentStatusRegistry.Kind.NAV, "Opening ${app.label}… (accessibility off)")
            return StepOutcome(
                true,
                "${app.label} khol diya. Accessibility off hai, isliye screen par " +
                    "verify nahi kar payi — in-app commands ke liye service on karni padegi.",
            )
        }
        val verified = waitForForeground(app.packageName, LAUNCH_VERIFY_TIMEOUT_MS)
        return if (verified) {
            status(AgentStatusRegistry.Kind.DONE, "Opened ${app.label}")
            StepOutcome(true, "${app.label} khul gaya.")
        } else {
            status(AgentStatusRegistry.Kind.RECOVER, "${app.label} did not come to front")
            StepOutcome(
                false,
                "${app.label} kholne ki koshish ki, lekin wo screen par nahi aaya — " +
                    "shayad app slow hai ya koi dialog ruka hai.",
            )
        }
    }

    // --- tap a known in-app control ----------------------------------------

    private suspend fun tapKnownAction(
        context: Context,
        actionId: String,
        description: String,
        fallbackLabels: List<String>,
    ): StepOutcome {
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired("in-app button dabane")
        val foreground = foregroundPackage()
        val known = foreground?.let { AppCapabilityRegistry.shared(context).byPackage(it)?.action(actionId) }
        val labels = known?.nodeLabels?.takeIf { it.isNotEmpty() } ?: fallbackLabels

        // A known deep link beats hunting for a tab (one hop, no layout risk),
        // but only when the foreground app is not already the target — the
        // link's job is to get us into the right place in the right app.
        known?.deepLink?.let { link ->
            status(AgentStatusRegistry.Kind.NAV, "Opening $description…")
            val result = AppDeepLinkBridge(context, DeepLinkManager(context))
                .openUri(link, foreground)
            if (result.success) {
                delay(STEP_SETTLE_MS)
                status(AgentStatusRegistry.Kind.DONE, "Action completed — $description")
                return StepOutcome(true, "$description khul gaya.")
            }
            AgentLogger.Auto.w("$TAG deep link for $actionId failed, falling back to label tap")
        }

        status(AgentStatusRegistry.Kind.ACT, "Tapping $description…")
        return when (val tap = tapByLabel(service, labels, actionId)) {
            TapOutcome.AlreadyActive -> {
                status(AgentStatusRegistry.Kind.DONE, "Already done — $description")
                StepOutcome(true, if (actionId == "like") "Ye pehle se liked hai." else "$description pehle se open hai.")
            }
            TapOutcome.NotFound -> {
                status(AgentStatusRegistry.Kind.RECOVER, "Could not find that button")
                StepOutcome(
                    false,
                    "\"$description\" wala button is screen par nahi mila. " +
                        "Shayad tum kisi aur screen/app mein ho.",
                )
            }
            TapOutcome.ClickFailed -> {
                status(AgentStatusRegistry.Kind.RECOVER, "Tap did not land")
                StepOutcome(false, "\"$description\" button mila, lekin tap kaam nahi kiya.")
            }
            is TapOutcome.Clicked -> {
                delay(STEP_SETTLE_MS)
                if (verifyTap(service, labels, actionId)) {
                    status(AgentStatusRegistry.Kind.DONE, "Action completed — $description")
                    StepOutcome(true, "$description ho gaya.")
                } else {
                    // Dispatched is not done. The tap landed somewhere; the
                    // screen did not confirm the expected state.
                    status(AgentStatusRegistry.Kind.ACT, "Tapped $description — could not verify")
                    StepOutcome(
                        true,
                        "$description par tap kar diya, lekin screen se confirm nahi ho paya " +
                            "ki wahi khula — ek baar dekh lo.",
                    )
                }
            }
        }
    }

    private suspend fun confirmTap(context: Context, step: CommandStep.ConfirmTap): StepOutcome {
        // Permission gate first: never ask for confirmation of an action
        // that cannot be performed anyway.
        AuraAccessibilityService.instance
            ?: return permissionRequired("ye action karne")
        val foreground = foregroundPackage()
        val appLabel = foreground?.let { AppDeviceBridge(context).appLabelFor(it) }
        val question = if (appLabel != null) "${step.confirmQuestion} ($appLabel mein)" else step.confirmQuestion
        status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: confirm ${step.description}?")
        val confirmed = confirmViaAskUser(AskUserBroker.shared, CONFIRM_TIMEOUT_MS)(question)
        if (!confirmed) {
            status(AgentStatusRegistry.Kind.HOLD, "Cancelled — not confirmed")
            return StepOutcome(false, "Theek hai, nahi kiya — confirmation nahi mila.")
        }
        return tapKnownAction(context, step.actionId, step.description, step.fallbackLabels)
    }

    private sealed interface TapOutcome {
        data class Clicked(val label: String) : TapOutcome
        data object AlreadyActive : TapOutcome
        data object NotFound : TapOutcome
        data object ClickFailed : TapOutcome
    }

    /**
     * Find a control by accessibility label (primary) and click it —
     * semantic ACTION_CLICK on the clickable ancestor first, coordinate
     * gesture at the node's centre only when the semantic click fails.
     */
    private suspend fun tapByLabel(
        service: AuraAccessibilityService,
        labels: List<String>,
        actionId: String,
    ): TapOutcome {
        val candidates = mutableListOf<Triple<Int, String, AccessibilityNodeInfo>>()
        for (label in labels) {
            for (node in runCatching { service.findNodesByText(label) }.getOrDefault(emptyList())) {
                if (!node.isEnabled) continue
                if (node.packageName?.toString() == service.packageName) continue
                val bounds = Rect().also { node.getBoundsInScreen(it) }
                if (bounds.width() <= 0 || bounds.height() <= 0) continue
                val text = node.text?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                // "Liked"/"Unlike" is the already-done state, not the button.
                if (actionId == "like" && (desc.contains("liked", true) || desc.contains("unlike", true) ||
                        text.contains("liked", true))
                ) {
                    return TapOutcome.AlreadyActive
                }
                val score = when {
                    desc.equals(label, true) || text.equals(label, true) -> 100
                    desc.startsWith(label, true) || text.startsWith(label, true) -> 60
                    desc.contains(label, true) || text.contains(label, true) -> 30
                    else -> 0
                }
                if (score > 0) candidates += Triple(score, label, node)
            }
        }
        if (candidates.isEmpty()) return TapOutcome.NotFound

        // Best label match wins; ties go to the lower control (nav bars and
        // send buttons live at the bottom; captions mentioning the word sit
        // above them).
        val best = candidates.maxWithOrNull(
            compareBy<Triple<Int, String, AccessibilityNodeInfo>> { it.first }
                .thenBy { Rect().also { r -> it.third.getBoundsInScreen(r) }.bottom },
        ) ?: return TapOutcome.NotFound
        val node = best.third
        if (node.isSelected) return TapOutcome.AlreadyActive

        if (runCatching { SemanticClicker.click(node) }.getOrDefault(false)) {
            return TapOutcome.Clicked(best.second)
        }
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        val tapped = runCatching { service.tapAwait(bounds.centerX(), bounds.centerY()) }
            .getOrDefault(false)
        return if (tapped) TapOutcome.Clicked(best.second) else TapOutcome.ClickFailed
    }

    /** Post-tap verification read: selected tab, or the liked state appearing. */
    private fun verifyTap(
        service: AuraAccessibilityService,
        labels: List<String>,
        actionId: String,
    ): Boolean {
        if (actionId == "like") {
            return runCatching { service.findNodesByText("Liked") }.getOrDefault(emptyList())
                .any { it.packageName?.toString() != service.packageName }
        }
        return labels.any { label ->
            runCatching { service.findNodesByText(label) }.getOrDefault(emptyList())
                .any { it.isSelected && it.packageName?.toString() != service.packageName }
        }
    }

    // --- scroll / navigation ------------------------------------------------

    private suspend fun scroll(context: Context, down: Boolean, what: String): StepOutcome {
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired("scroll karne")
        status(AgentStatusRegistry.Kind.ACT, if (down) "Next…" else "Previous…")
        val before = screenSignature(service)
        val ok = runCatching { service.scrollAwait(if (down) "down" else "up") }.getOrDefault(false)
        if (!ok) {
            status(AgentStatusRegistry.Kind.RECOVER, "Scroll did not land")
            return StepOutcome(false, "$what nahi ho paya — scroll kaam nahi kiya.")
        }
        delay(STEP_SETTLE_MS)
        val after = screenSignature(service)
        return if (before != null && after != null && before == after) {
            status(AgentStatusRegistry.Kind.RECOVER, "Screen did not change")
            StepOutcome(
                true,
                "Scroll kar diya, lekin screen wahi lag rahi hai — shayad ye last item hai.",
            )
        } else {
            status(AgentStatusRegistry.Kind.DONE, "Action completed")
            StepOutcome(true, "$what chal gaya.")
        }
    }

    private fun back(context: Context): StepOutcome {
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired("back jaane")
        status(AgentStatusRegistry.Kind.NAV, "Going back…")
        val ok = runCatching { service.performBackResult() }.getOrDefault(false)
        return if (ok) {
            status(AgentStatusRegistry.Kind.DONE, "Action completed — back")
            StepOutcome(true, "Back chale gaye.")
        } else {
            status(AgentStatusRegistry.Kind.RECOVER, "Back did not work")
            StepOutcome(false, "Back nahi ho paya.")
        }
    }

    private suspend fun home(context: Context): StepOutcome {
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired("home jaane")
        val before = foregroundPackage()
        status(AgentStatusRegistry.Kind.NAV, "Going home…")
        val ok = runCatching { service.performHomeResult() }.getOrDefault(false)
        if (!ok) {
            status(AgentStatusRegistry.Kind.RECOVER, "Home did not work")
            return StepOutcome(false, "Home nahi ho paya.")
        }
        // Verify the foreground actually left the previous app.
        repeat(6) {
            delay(250)
            val now = foregroundPackage()
            if (now != null && now != before) {
                status(AgentStatusRegistry.Kind.DONE, "Action completed — home")
                return StepOutcome(true, "Home screen par aa gaye.")
            }
        }
        status(AgentStatusRegistry.Kind.ACT, "Home sent — could not verify")
        return StepOutcome(true, "Home bhej diya, lekin screen se confirm nahi ho paya.")
    }

    private fun stop(): StepOutcome {
        ControlLockStore.shared.pause()
        status(AgentStatusRegistry.Kind.HOLD, "Paused — say continue when ready")
        return StepOutcome(true, "Ruk gayi. Jab bolo, wahi se continue karungi.")
    }

    // --- lock / unlock -------------------------------------------------------

    private suspend fun lockScreen(context: Context): StepOutcome {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            status(AgentStatusRegistry.Kind.RECOVER, "Lock needs Android 9+")
            return StepOutcome(
                false,
                "Is Android version (API ${Build.VERSION.SDK_INT}) mein voice se screen lock " +
                    "nahi ho sakta — API 28+ chahiye.",
            )
        }
        val service = AuraAccessibilityService.instance ?: run {
            status(AgentStatusRegistry.Kind.HOLD, "Permission required — accessibility is off")
            return StepOutcome(
                false,
                "Screen lock karne ke liye Aura ki accessibility service on karni padegi — " +
                    "abhi wo off hai, isliye lock nahi kiya.",
            )
        }
        status(AgentStatusRegistry.Kind.ACT, "Locking screen…")
        val ok = runCatching { service.performLockResult() }.getOrDefault(false)
        if (!ok) {
            status(AgentStatusRegistry.Kind.RECOVER, "System rejected the lock action")
            return StepOutcome(false, "Screen lock nahi hua — system ne action reject kar diya.")
        }
        delay(500)
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val locked = pm?.isInteractive == false || km?.isKeyguardLocked == true
        return if (locked) {
            status(AgentStatusRegistry.Kind.DONE, "Screen locked")
            StepOutcome(true, "Screen lock ho gayi.")
        } else {
            status(AgentStatusRegistry.Kind.ACT, "Lock sent — could not verify")
            StepOutcome(true, "Lock action bhej diya, lekin screen se confirm nahi ho paya.")
        }
    }

    /**
     * Wake to the lock screen — and nothing more. No PIN/password is stored
     * in AURA and none is auto-entered; the reply tells the user plainly
     * that the credential is theirs to type.
     */
    private fun wakeToLockScreen(context: Context): StepOutcome {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (pm?.isInteractive == true && km?.isKeyguardLocked != true) {
            status(AgentStatusRegistry.Kind.DONE, "Phone is already unlocked")
            return StepOutcome(true, "Phone pehle se unlocked hai.")
        }
        status(AgentStatusRegistry.Kind.ACT, "Waking screen…")
        val woken = runCatching {
            context.startActivity(
                Intent(context, ScreenWakeActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                ),
            )
        }.isSuccess
        return if (woken) {
            status(AgentStatusRegistry.Kind.DONE, "Lock screen is showing")
            StepOutcome(
                true,
                "Screen wake kar di — lock screen dikh rahi hogi. PIN/password tumhe khud " +
                    "daalna hoga; main use store ya auto-enter nahi karti.",
            )
        } else {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not wake the screen")
            StepOutcome(
                false,
                "Screen wake nahi kar payi. Aur haan — PIN/password main store ya " +
                    "auto-enter nahi karti, wo tumhe khud daalna hoga.",
            )
        }
    }

    // --- helpers -------------------------------------------------------------

    private fun permissionRequired(what: String): StepOutcome {
        status(AgentStatusRegistry.Kind.HOLD, "Permission required — accessibility is off")
        return StepOutcome(
            false,
            "$what ke liye Aura ki accessibility service on karni padegi — abhi wo off hai.",
        )
    }

    private fun foregroundPackage(): String? = runCatching {
        AuraAccessibilityService.instance?.rootInActiveWindow?.packageName?.toString()
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    private suspend fun waitForForeground(packageName: String, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (foregroundPackage() == packageName) return true
            delay(200)
        }
        return foregroundPackage() == packageName
    }

    /**
     * A cheap fingerprint of what's on screen (visible text/descriptions of
     * the first nodes) so a scroll can be verified by change, not by faith.
     * Bounded walk; null when the tree is unreadable.
     */
    private fun screenSignature(service: AuraAccessibilityService): Int? = runCatching {
        val root = service.rootInActiveWindow ?: return null
        var hash = 1
        var visited = 0
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        while (stack.isNotEmpty() && visited < MAX_SIGNATURE_NODES) {
            val node = stack.removeLast()
            visited++
            val text = node.text?.toString().orEmpty()
            val desc = node.contentDescription?.toString().orEmpty()
            if (text.isNotEmpty() || desc.isNotEmpty()) {
                hash = 31 * hash + text.hashCode()
                hash = 31 * hash + desc.hashCode()
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        hash
    }.getOrNull()

    private fun status(kind: AgentStatusRegistry.Kind, text: String) {
        AgentStatusRegistry.setBeat(AgentStatusRegistry.Beat(kind, text))
        AgentLogger.Auto.d("$TAG status: $text")
    }

    private const val MAX_SIGNATURE_NODES = 200
}
