package com.aura.aura_ui.agent.commands

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityNodeInfo
import com.aura.aura_ui.accessibility.AuraAccessibilityService
import com.aura.aura_ui.accessibility.ScreenGeometry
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
import com.aura.aura_ui.mcp.bridge.AppSystemIntentBridge
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.utils.ContactResolver
import com.aura.mcp.bridge.SystemIntentSpec
import java.util.concurrent.atomic.AtomicBoolean
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.services.ControlLockStore
import com.aura.aura_ui.services.keepawake.ScreenWakeActivity
import com.aura.aura_ui.utils.AgentLogger
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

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
    private const val STEP_SETTLE_MS = 400L
    private const val CONFIRM_TIMEOUT_MS = 60_000L

    /**
     * Try to handle [goal] deterministically.
     *
     * @return the reply to show/speak when the command was claimed (executed,
     * refused, or clarified), or null when it is not a deterministic command
     * and the model agent should get it unchanged.
     */
    suspend fun tryHandle(context: Context, goal: String): String? {
        // FF Mode (v34): "FF mode active" / "FF mode band" by voice.
        if (com.aura.aura_ui.gaming.FfMode.isActivateCommand(goal)) {
            com.aura.aura_ui.gaming.FfMode.setEnabled(context, true)
            return "FF Mode active ho gaya — ab squad ke saath casual " +
                "Hinglish mein baat karungi. Band karne ke liye bolo, FF mode band."
        }
        if (com.aura.aura_ui.gaming.FfMode.isDeactivateCommand(goal)) {
            com.aura.aura_ui.gaming.FfMode.setEnabled(context, false)
            return "FF Mode band kar diya."
        }
        // R2 Command (v23) first: "R2 usko bol medkit de" is a steering
        // cue for the gaming companion, never a phone task. The reply IS
        // the line Iris speaks to the squad — trigger word and any
        // confirmation are stripped by R2Core. The full mode (Lovely Sweet
        // voice, echo lock, cue pads) lives on Agent → R2 Companion.
        com.aura.aura_ui.gaming.R2Core.parseTrigger(goal)?.let { directive ->
            return com.aura.aura_ui.gaming.R2Core.toSpokenLine(
                directive,
                com.aura.aura_ui.gaming.R2Preferences.mood(context),
            )
        }
        // FF Mode on: friends' squad speech gets a short casual
        // Hinglish gaming reply (identity questions stay honest).
        if (com.aura.aura_ui.gaming.FfMode.isEnabled(context)) {
            com.aura.aura_ui.gaming.FfMode.casualReply(
                goal, com.aura.aura_ui.gaming.R2Preferences.mood(context),
            )?.let { return it }
        }
        // Macros/proposals/rename first (v18): "subah wala routine banao…",
        // "prastaav approve karo", "tumhara naam Zoya rakho" — explicit
        // patterns only, everything else falls through unchanged.
        com.aura.aura_ui.personal.MacroCommands.tryHandle(context, goal)
            ?.let { return it }
        // Show-me-how (v19) before feature explain: "wallpaper kaise
        // badlu sikhao" is a lesson request, not a feature question.
        // The gate is teach-intent AND a known topic, so a plain
        // "wifi on kar do" (do it for me) is never hijacked into a
        // lesson, and a teach request about an unknown topic falls
        // through to the feature/agent lanes unchanged.
        guidedTeach(context.applicationContext, goal)?.let { return it }
        // Game Hindi Dub before feature enable: "game commentary chalu
        // karo" contains the Screen Commentary alias "commentary" plus
        // an enable word, so FeatureCommands would start plain
        // commentary and the dub mode would never engage. A parsed
        // GameDub step is unambiguous — run the plan as parsed.
        if ("dub" in goal.lowercase() || "game commentary" in goal.lowercase()) {
            val early = NaturalCommandParser.parse(goal)
            if (early is CommandParse.Plan &&
                early.steps.any { it is CommandStep.GameDub }
            ) {
                return executePlan(context.applicationContext, early.steps)
            }
        }
        // Live wallpaper activation (v24) before feature commands: the
        // user said "tumhare andar jo live wallpaper system hai wo active
        // karo" and Iris opened phone Settings and changed his mobile
        // wallpaper. Never again: Iris sets her own style in-app, asks
        // first, and only then opens Android's picker (the one step
        // Android reserves for the user). No confirmation = no picker,
        // wallpaper untouched.
        // Funny voice chat -> dancing chibi reaction in the Orb.
        com.aura.aura_ui.presentation.components.FunnyReaction.triggerIfFunny(goal)
        liveWallpaperCommand(context.applicationContext, goal)?.let { return it }
        // Feature questions/commands first ("tumhare andar kya-kya hai",
        // "Edge Light kya hai", "use on kar do") — answered from the real
        // feature registry, never invented by a model.
        // v36 HUD command core: stocks, briefing, calendar, YouTube,
        // Gmail status, meeting notes, HUD Core theme, Voice Guardian.
        // Tight patterns only — ordinary chat falls through unchanged.
        com.aura.aura_ui.hud.HudCommands.tryHandle(context, goal)
            ?.let { return it }
        com.aura.aura_ui.agent.features.FeatureCommands.tryHandle(context, goal)
            ?.let { return it }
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


    /**
     * "Live wallpaper active/on/set karo" — deterministic, confirmation
     * first. Returns null when the utterance is not a wallpaper
     * activation (questions like "wallpaper kya hai" fall through to
     * the feature catalog explain lane).
     */
    private suspend fun liveWallpaperCommand(context: Context, goal: String): String? {
        val g = goal.lowercase()
        if ("wallpaper" !in g) return null
        val activateWords = listOf(
            "active", "activate", "on karo", "on kar do", "chalu", "lagao",
            "laga do", "set karo", "set kar do", "chalao",
        )
        if (activateWords.none { it in g }) return null
        val setup = com.aura.aura_ui.presence.wallpaper.WallpaperSetup
        // Character words pick the Orb character globe; otherwise keep
        // the user's saved style (v27: full-length live character gone).
        if ("character" in g || "ladki" in g || "maya" in g) {
            setup.setStyle(
                context,
                com.aura.aura_ui.presence.wallpaper.WallpaperStyle.ORB_CHARACTER,
            )
        }
        val style = setup.style(context)
        if (setup.isActive(context)) {
            status(AgentStatusRegistry.Kind.DONE, "Live wallpaper already active")
            return "Live wallpaper pehle se active hai — ${style.label} wala. " +
                "Android se check karke bata rahi hoon, kuch badla nahi."
        }
        status(AgentStatusRegistry.Kind.HOLD, "Live wallpaper: confirmation")
        val yes = confirmViaAskUser(AskUserBroker.shared, CONFIRM_TIMEOUT_MS)(
            "Main apna ${style.label} live wallpaper taiyaar kar dungi. " +
                "Android ka niyam hai ki wallpaper lagane ka aakhri tap tumhe " +
                "picker mein \"Set wallpaper\" dabakar karna hoga. " +
                "Picker kholun? Bina tumhare haan ke wallpaper nahi badlega.",
        )
        if (!yes) {
            status(AgentStatusRegistry.Kind.HOLD, "Live wallpaper: not changed")
            return "Theek hai, wallpaper nahi badla. Jab chaho bolo " +
                "\"live wallpaper active karo\", main pehle poochhkar hi picker kholungi."
        }
        val opened = setup.openPicker(context)
        return if (opened) {
            status(AgentStatusRegistry.Kind.HOLD, "Wallpaper picker opened")
            "Picker khol diya hai — wahan Iris par \"Set wallpaper\" dabao. " +
                "Lag jaane par main Android se check karke confirm karungi."
        } else {
            status(AgentStatusRegistry.Kind.HOLD, "Wallpaper picker failed")
            "Picker khul nahi paya, wallpaper nahi badla. Home screen par " +
                "long-press → Wallpaper → Live wallpapers → Iris se laga sakte ho."
        }
    }

    private suspend fun executePlan(context: Context, steps: List<CommandStep>): String {
        // Only an EXPLICIT pause ("ruk jao", Pause pill) may abort a plan.
        // A screen touch must never pause/cancel work (owner rule, v16):
        // an inferred touch-pause (remote-MCP window) landing mid-plan used
        // to kill deterministic steps with "tumne control le liya" even
        // though the user merely touched the glass. Touch = verify and
        // carry on; each step below re-reads the fresh screen anyway.
        val pausedAtStart = ControlLockStore.shared.isPausedExplicitly
        val done = mutableListOf<String>()
        for ((index, step) in steps.withIndex()) {
            // "Ruk jao" mid-plan (voice door) pauses the ControlLock; honour it
            // between steps instead of finishing a plan the user just stopped.
            if (index > 0 && !pausedAtStart && ControlLockStore.shared.isPausedExplicitly) {
                status(AgentStatusRegistry.Kind.HOLD, "Stopped — you took control")
                return reply(done, "Ruk gayi — tumne control le liya, baaki steps nahi kiye.")
            }
            // Voice Guardian (v18): consequential steps run only for the
            // owner's verified voice when the guard is on. Guard off / not
            // enrolled → Allow, i.e. exactly the pre-v18 behaviour.
            guardActionFor(step)?.let { action ->
                when (val decision =
                    com.aura.aura_ui.guardian.VoiceGuardianManager.check(context, action)) {
                    is com.aura.aura_ui.guardian.GuardDecision.Deny -> {
                        status(AgentStatusRegistry.Kind.HOLD, "Voice Guardian: not verified")
                        return reply(done, decision.spokenReason)
                    }
                    is com.aura.aura_ui.guardian.GuardDecision.RequireRepeat -> {
                        status(AgentStatusRegistry.Kind.HOLD, "Voice Guardian: repeat please")
                        return reply(done, decision.spokenReason)
                    }
                    is com.aura.aura_ui.guardian.GuardDecision.Allow -> Unit
                }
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

    /**
     * Which steps Voice Guardian gates (v18): sending a message, public
     * send/post/delete, placing/answering/ending a call. Everyday steps
     * (open app, volume, torch…) return null and are never gated.
     */
    private fun guardActionFor(step: CommandStep): com.aura.aura_ui.guardian.GuardAction? =
        when (step) {
            is CommandStep.WhatsAppMessage,
            is CommandStep.AskAiApp -> com.aura.aura_ui.guardian.GuardAction.SEND_MESSAGE
            is CommandStep.ConfirmTap -> com.aura.aura_ui.guardian.GuardAction.PUBLIC_ACTION
            is CommandStep.CallContact -> com.aura.aura_ui.guardian.GuardAction.PLACE_CALL
            CommandStep.AnswerCall,
            CommandStep.HangUpCall -> com.aura.aura_ui.guardian.GuardAction.CALL_CONTROL
            else -> null
        }

    /** Call Control (v18): answer/hang up via Telecom, state-verified. */
    private suspend fun callControl(context: Context, answer: Boolean): StepOutcome {
        val message = if (answer) {
            com.aura.aura_ui.callcontrol.CallControlManager.answerCall(context)
        } else {
            com.aura.aura_ui.callcontrol.CallControlManager.hangUpCall(context)
        }
        val ok = message.startsWith("Call utha liya") || message.startsWith("Call kaat diya")
        status(
            if (ok) AgentStatusRegistry.Kind.DONE else AgentStatusRegistry.Kind.HOLD,
            if (answer) "Answer call" else "End call",
        )
        return StepOutcome(ok, message)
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
        CommandStep.Recents -> recents(context)
        CommandStep.Stop -> stop()
        CommandStep.LockScreen -> lockScreen(context)
        CommandStep.WakeToLockScreen -> wakeToLockScreen(context)
        is CommandStep.SearchInApp -> searchInApp(context, step.appQuery, step.query)
        is CommandStep.PlayInApp -> playInApp(context, step.appQuery, step.query, step.kind)
        is CommandStep.OpenWebsite -> openWebsite(context, step.domain)
        is CommandStep.WhatsAppMessage -> whatsAppMessage(context, step.contact, step.text)
        is CommandStep.AskAiApp -> askAiApp(context, step.appQuery, step.prompt)
        is CommandStep.CloseApp -> closeApp(context, step.query)
        is CommandStep.VolumeChange -> volumeChange(context, step.mode)
        is CommandStep.BrightnessChange -> brightnessChange(context, step.mode)
        is CommandStep.Torch -> torch(context, step.on)
        is CommandStep.SetAlarm -> setAlarm(context, step.hour, step.minute)
        is CommandStep.SetTimer -> setTimer(context, step.seconds)
        is CommandStep.CallContact -> callContact(context, step.name)
        CommandStep.AnswerCall -> callControl(context, answer = true)
        CommandStep.HangUpCall -> callControl(context, answer = false)
        CommandStep.SetupPermissions -> setupPermissions(context)
        CommandStep.LatestNews -> latestNews()
        is CommandStep.DescribeScreen -> describeScreen(context, step.focus, step.picture)
        is CommandStep.Commentary -> commentary(context, step.on)
        is CommandStep.CameraVision -> cameraVision(context, step.question)
        CommandStep.AiNews -> aiNews()
        CommandStep.VideoEdit -> videoEdit(context)
        CommandStep.GameDub -> gameDub(context)
        is CommandStep.OpenInternalScreen -> openInternalScreen(context, step.screen)
    }

    // --- v19 show-me-how (guided) ------------------------------------------
    // Iris opens the right Settings page and rings the control; the
    // user's own finger taps. The overlay-permission page is opened
    // ONLY after an explicit yes (silence is a no, broker rule).

    private suspend fun guidedTeach(context: Context, goal: String): String? {
        if (!com.aura.aura_ui.guided.GuidedTopics.isTeachRequest(goal)) return null
        val topic = com.aura.aura_ui.guided.GuidedTopics.match(goal) ?: return null
        status(AgentStatusRegistry.Kind.WORK, "Sikha rahi hoon: ${topic.title}")
        val result = com.aura.aura_ui.guided.GuidedMode.showMeHow(context, topic)
        if (result is com.aura.aura_ui.guided.GuidedMode.Result.NeedsOverlayPermission) {
            status(AgentStatusRegistry.Kind.HOLD, "Permission page kholun?")
            val yes = confirmViaAskUser(AskUserBroker.shared, CONFIRM_TIMEOUT_MS)(
                "Ghaira dikhane ke liye \"Display over other apps\" permission " +
                    "ka page kholun?",
            )
            if (!yes) {
                status(AgentStatusRegistry.Kind.HOLD, "Guided: permission page nahi khola")
                return result.spoken + " Theek hai, permission page nahi khola — " +
                    "kadam upar bata diye hain, wahi se kar lo."
            }
            val opened = runCatching {
                context.startActivity(result.permissionIntent)
            }.isSuccess
            status(
                if (opened) AgentStatusRegistry.Kind.HOLD else AgentStatusRegistry.Kind.DONE,
                if (opened) "Permission page khul gaya" else "Permission page nahi khula",
            )
            return result.spoken + if (opened) {
                " Permission page khol diya hai — wahan Iris ke liye " +
                    "\"Display over other apps\" ON karke wapas aao, phir dobara " +
                    "bolo, ghaira dikha dungi."
            } else {
                " Permission page khul nahi paya — Settings → Check " +
                    "Permissions se \"Display over other apps\" ON kar do."
            }
        }
        status(AgentStatusRegistry.Kind.DONE, "Guided: ${topic.title}")
        return result.spoken
    }

    // --- v19 AI khabar / video edit / game dub / Agent-tab screens ---------

    /**
     * "Aaj ki AI khabar batao": fetch the AI/tech digest (Google News
     * RSS via newsroom.AiNewsFetcher, no key) and speak it with its
     * pakki/reported/hype labels. Failure is said plainly; stale news
     * is never dressed up as today's.
     */
    private suspend fun aiNews(): StepOutcome {
        status(AgentStatusRegistry.Kind.SEARCH, "AI ki taaza khabar dhoondh rahi hoon…")
        val result = com.aura.aura_ui.newsroom.AiNewsFetcher().fetchDigest()
        return when (result) {
            is com.aura.aura_ui.newsroom.AiNewsResult.Success -> {
                status(
                    AgentStatusRegistry.Kind.DONE,
                    "AI khabar mil gayi — ${result.digest.items.size} khabrein",
                )
                StepOutcome(
                    true,
                    com.aura.aura_ui.newsroom.AiNewsDigest.formatForVoice(
                        result.digest,
                        System.currentTimeMillis(),
                    ),
                )
            }
            is com.aura.aura_ui.newsroom.AiNewsResult.Failure -> {
                AgentLogger.Auto.d("$TAG ai news fetch failed: ${result.reason}")
                status(AgentStatusRegistry.Kind.HOLD, "AI khabar nahi mil payi")
                StepOutcome(false, com.aura.aura_ui.newsroom.AiNewsDigest.UNAVAILABLE_REPLY)
            }
        }
    }

    /** "Video edit karo": open Iris's editor; picking/export/share are the user's. */
    private fun videoEdit(context: Context): StepOutcome {
        status(AgentStatusRegistry.Kind.WORK, "Video Auto-Edit khol rahi hoon…")
        return runCatching {
            com.aura.aura_ui.videoedit.VideoEditActivity.open(context)
            StepOutcome(
                true,
                "Video Auto-Edit khol diya — wahan apna video chuno. Silence " +
                    "cut, 9:16 Shorts crop aur captions wahi honge; export aur " +
                    "share tumhare confirmation se hi hoga, main khud kuch " +
                    "post nahi karungi.",
            )
        }.getOrElse {
            status(AgentStatusRegistry.Kind.HOLD, "Video Auto-Edit nahi khula")
            StepOutcome(
                false,
                "Video edit screen khul nahi payi (${it.message}). Dobara " +
                    "bolo \"video edit karo\" — main jhootha \"khol diya\" " +
                    "nahi bolungi.",
            )
        }
    }

    /**
     * "Game dubbing chalu karo": Screen Commentary in Hindi-dub andaaz,
     * game audio ducking requested (the game decides whether to obey —
     * the start line says so). Same stop phrase as commentary.
     */
    private fun gameDub(context: Context): StepOutcome {
        val reply = com.aura.aura_ui.livevision.ScreenCommentary.start(
            context,
            com.aura.aura_ui.livevision.ScreenCommentary.Mode.GAME_DUB_HINDI,
            duckGameAudio = true,
        )
        val running = com.aura.aura_ui.livevision.ScreenCommentary.isRunning
        status(
            if (running) AgentStatusRegistry.Kind.WORK else AgentStatusRegistry.Kind.HOLD,
            if (running) "Game Hindi dub on" else "Game Hindi dub nahi chala",
        )
        return StepOutcome(true, reply)
    }

    /**
     * World Monitor / File Tools / Background Jobs have no activity of
     * their own — they live in the Agent tab. Foreground Iris so the
     * user is one tap away, and say plainly that the screen itself
     * opens from there; never claim it opened by voice.
     */
    private fun openInternalScreen(context: Context, screen: InternalScreen): StepOutcome {
        val detail = when (screen) {
            InternalScreen.VISUAL_HUB ->
                "Wahan bolkar ya likhkar poochho kya dekhna hai — main tasveer " +
                    "bana kar bolte hue samjhaungi, rocket blueprint ho ya black hole."
            InternalScreen.EXPLORE ->
                "Wahan Your World ki aaj ki 3 picks, Awareness, Visual " +
                    "Memories, Guided Tour, First Meeting, looks aur " +
                    "personas, notes aur to-do, player control, floating " +
                    "bar aur setup guides sab milenge."
            InternalScreen.WORLD_MONITOR ->
                "Wahan duniya ki khabrein nakshay par dikhti hain — jis " +
                    "khabar mein jagah ka naam nahi, woh alag list mein " +
                    "rehti hai, nakli bindu nahi banta."
            InternalScreen.FILE_TOOLS ->
                "Wahan apna folder chuno — organize, duplicate aur badi " +
                    "files wahi milengi, aur har move/delete tumhare " +
                    "confirmation se hi hoga."
            InternalScreen.BACKGROUND_JOBS ->
                "Wahan apna background research job banao — job tum " +
                    "banaoge tabhi chalega, pause/delete kabhi bhi kar " +
                    "sakte ho."
        }
        val foregrounded = runCatching {
            context.startActivity(
                Intent(context, com.aura.aura_ui.MainActivity::class.java)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    ),
            )
        }.isSuccess
        status(
            AgentStatusRegistry.Kind.HOLD,
            "${screen.displayName}: Agent tab se kholo",
        )
        return StepOutcome(
            true,
            (if (foregrounded) {
                "Iris saamne le aayi hoon — "
            } else {
                ""
            }) + "${screen.displayName} voice se seedha nahi khulta, ye " +
                "Agent tab ke andar hai: Agent tab → ${screen.displayName} " +
                "khol lo. $detail",
        )
    }

    // --- v18 live vision ---------------------------------------------------

    private fun commentary(context: Context, on: Boolean): StepOutcome {
        val reply = if (on) {
            com.aura.aura_ui.livevision.ScreenCommentary.start(context)
        } else {
            com.aura.aura_ui.livevision.ScreenCommentary.stop()
        }
        val running = com.aura.aura_ui.livevision.ScreenCommentary.isRunning
        status(
            if (running) AgentStatusRegistry.Kind.WORK else AgentStatusRegistry.Kind.DONE,
            if (running) "Commentary on" else "Commentary band",
        )
        return StepOutcome(true, reply)
    }

    private fun cameraVision(context: Context, question: String): StepOutcome {
        status(AgentStatusRegistry.Kind.SEARCH, "Camera khol rahi hoon…")
        return runCatching {
            com.aura.aura_ui.livevision.CameraVisionActivity.open(context, question)
            StepOutcome(
                true,
                "Camera khol diya — jo dikhana hai uski taraf phone karo aur " +
                    "Capture dabao. Photo save nahi hoga jab tak tum Save nahi " +
                    "dabaoge.",
            )
        }.getOrElse {
            StepOutcome(
                false,
                "Camera screen khul nahi payi (${it.message}). Agent → Command " +
                    "Center → Live Vision se khol sakte ho.",
            )
        }
    }

    // --- open app ----------------------------------------------------------

    private suspend fun openApp(context: Context, query: String): StepOutcome {
        // AURA is excluded from its own registry (launching itself is never
        // the task), so "AURA Assistant kholo" is answered, not resolved.
        if (query in SELF_QUERIES) {
            status(AgentStatusRegistry.Kind.DONE, "Already here")
            return StepOutcome(true, "Main yahi hoon — Iris tumhare saamne hi hai.")
        }
        if (query == "lock") {
            // Exact app match wins ("Lock kholo" opens the Lock app); only
            // when no such app exists does it mean wake-to-lock-screen.
            val resolution = AppCapabilityRegistry.shared(context).resolve(query)
            if (resolution is AppResolution.NotInstalled) return wakeToLockScreen(context)
        }
        return resolveAndLaunch(context, query).second
    }

    private val SELF_QUERIES = setOf("aura assistant", "aura", "aura app", "iris", "iris assistant", "iris app")

    /** Spoken filler that must never be part of an app-name lookup. */
    private val QUERY_FILLER = setOf(
        "mujhe", "mujhko", "mera", "meri", "mere", "app", "please", "zara",
        "thoda", "thora",
    )

    private fun stripQueryFiller(query: String): String =
        query.lowercase().split(' ')
            .filter { it.isNotEmpty() && it !in QUERY_FILLER }
            .joinToString(" ")

    /**
     * Resolve a spoken name and launch it. Returns the app (null on failure)
     * alongside the outcome, so search/message/prompt steps can continue in
     * the app they just opened instead of re-resolving.
     */
    private suspend fun resolveAndLaunch(
        context: Context,
        query: String,
    ): Pair<RegisteredApp?, StepOutcome> {
        val registry = AppCapabilityRegistry.shared(context)
        return when (val resolution = registry.resolve(query)) {
            is AppResolution.NotInstalled -> {
                // Second chance with spoken filler dropped: "mujhe
                // instagram" / "instagram app" must not read as a missing
                // app when Instagram is right there. The parser strips
                // these already; this covers queries that arrive by any
                // other route.
                val stripped = stripQueryFiller(query)
                if (stripped.isNotBlank() && stripped != query.lowercase()) {
                    when (val retry = registry.resolve(stripped)) {
                        is AppResolution.Found ->
                            return launchWithRefresh(context, retry.app, stripped)
                        is AppResolution.Ambiguous -> {
                            val chosen = askWhichApp(retry.candidates)
                                ?: return null to StepOutcome(
                                    false,
                                    "Kaunsa wala? " +
                                        retry.candidates.joinToString(", ") { it.label } +
                                        " — naam bolkar batao.",
                                )
                            return launchWithRefresh(context, chosen, stripped)
                        }
                        AppResolution.NotInstalled -> Unit
                    }
                }
                status(AgentStatusRegistry.Kind.RECOVER, "\"$query\" is not installed")
                null to StepOutcome(
                    false,
                    "\"$query\" naam ka koi app is phone mein installed nahi hai.",
                )
            }
            is AppResolution.Ambiguous -> {
                val chosen = askWhichApp(resolution.candidates)
                    ?: return null to StepOutcome(
                        false,
                        "Kaunsa wala? " + resolution.candidates.joinToString(", ") { it.label } +
                            " — naam bolkar batao.",
                    )
                launchWithRefresh(context, chosen, query)
            }
            is AppResolution.Found -> launchWithRefresh(context, resolution.app, query)
        }
    }

    /**
     * Launch, and on failure force-refresh the registry and re-resolve once.
     * A launch that fails because the app was uninstalled after the last
     * scan must say exactly that ("ye app ab phone mein nahi hai"), not a
     * generic "khol nahi payi" that sends the user hunting. If the refresh
     * finds a different app for the name (reinstall under a new package),
     * that one is launched instead.
     */
    private suspend fun launchWithRefresh(
        context: Context,
        app: RegisteredApp,
        query: String,
    ): Pair<RegisteredApp?, StepOutcome> {
        val outcome = launch(context, app)
        if (outcome.success) return app to outcome
        val registry = AppCapabilityRegistry.shared(context)
        val fresh = registry.apps(forceRefresh = true)
        if (fresh.none { it.packageName == app.packageName }) {
            status(AgentStatusRegistry.Kind.RECOVER, "${app.label} is no longer installed")
            return null to StepOutcome(
                false,
                "${app.label} ab is phone mein nahi hai — lagta hai uninstall ho gaya hai, " +
                    "isliye khol nahi payi.",
            )
        }
        return when (val again = AppCapabilityRegistry.resolveIn(fresh, query)) {
            is AppResolution.Found ->
                if (again.app.packageName != app.packageName) {
                    again.app to launch(context, again.app)
                } else {
                    app to outcome
                }
            else -> app to outcome
        }
    }

    private suspend fun askWhichApp(candidates: List<RegisteredApp>): RegisteredApp? {
        status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: which app?")
        // Two apps can share one label (two "Camera"s); identical options
        // would make the question unanswerable, so duplicates carry their
        // package name.
        val duplicateLabels = candidates.groupBy { it.label.lowercase() }
            .filterValues { it.size > 1 }.keys
        fun optionLabel(app: RegisteredApp): String =
            if (app.label.lowercase() in duplicateLabels) {
                "${app.label} (${app.packageName})"
            } else {
                app.label
            }
        val answer = AskUserBroker.shared.ask(
            question = "Kaunsa app kholoon?",
            options = candidates.map { optionLabel(it) },
            timeoutMs = CONFIRM_TIMEOUT_MS,
        )
        val text = (answer as? AskUserAnswer.Answered)?.text?.trim() ?: return null
        return candidates.firstOrNull { optionLabel(it).equals(text, ignoreCase = true) }
            ?: candidates.firstOrNull { it.label.equals(text, ignoreCase = true) }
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
                    "verify nahi kar payi. In-app commands ke liye service ON karni " +
                    "padegi — bolo \"permission theek karo\", main settings page khol " +
                    "dungi (Installed apps → Iris → ON karo).",
            )
        }
        var verified = waitForForeground(app.packageName, LAUNCH_VERIFY_TIMEOUT_MS)
        if (!verified) {
            // One honest retry: slow cold starts and a swallowed first
            // intent are common; a second launch + verify settles it.
            status(AgentStatusRegistry.Kind.RECOVER, "${app.label} did not come to front — retrying")
            if (AppDeviceBridge(context).launchApp(app.packageName)) {
                verified = waitForForeground(app.packageName, LAUNCH_VERIFY_TIMEOUT_MS)
            }
        }
        return if (verified) {
            status(AgentStatusRegistry.Kind.DONE, "Opened ${app.label}")
            StepOutcome(true, "${app.label} khul gaya.")
        } else {
            // The launch intent WAS issued (twice) — that is the action the
            // user asked for, and on slow cold starts the app often lands
            // just after the verify window. Reporting failure here made
            // AURA contradict the app sitting open on screen. Issued =
            // success, with the unverified part said plainly.
            status(AgentStatusRegistry.Kind.ACT, "Opened ${app.label} — could not verify")
            StepOutcome(
                true,
                "${app.label} khol diya, lekin screen par verify nahi ho paya — " +
                    "app slow ho sakta hai, ek pal mein saamne aa jana chahiye.",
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
            ?: return permissionRequired(context, "in-app button dabane")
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
                // Dispatched is not done: the target app must actually come
                // to front (or, for a browser-handled link, the screen must
                // change) before we claim it opened. Otherwise fall through
                // to the label tap instead of reporting a phantom success.
                val target = result.resolvedPackage
                val arrived = if (target != null) {
                    waitForForeground(target, 2_500)
                } else {
                    delay(STEP_SETTLE_MS + 250)
                    foregroundPackage() != foreground
                }
                if (arrived) {
                    status(AgentStatusRegistry.Kind.DONE, "Action completed — $description")
                    return StepOutcome(true, "$description khul gaya.")
                }
                AgentLogger.Auto.w(
                    "$TAG deep link for $actionId dispatched but foreground did not " +
                        "become $target; falling back to label tap",
                )
            } else {
                AgentLogger.Auto.w("$TAG deep link for $actionId failed, falling back to label tap")
            }
        }

        status(AgentStatusRegistry.Kind.ACT, "Tapping $description…")
        return when (val tap = tapByLabel(service, labels, actionId)) {
            TapOutcome.AlreadyActive -> {
                status(AgentStatusRegistry.Kind.DONE, "Already done — $description")
                StepOutcome(
                    true,
                    when (actionId) {
                        "like" -> "Ye pehle se liked hai."
                        "unlike" -> "Ye liked hi nahi hai, unlike karne ko kuch nahi."
                        "subscribe" -> "Channel pehle se subscribed hai."
                        "follow" -> "Tum pehle se follow kar rahe ho."
                        "pause" -> "Video pehle se paused hai."
                        "play" -> "Video pehle se chal raha hai."
                        else -> "$description pehle se open hai."
                    },
                )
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
                if (actionId == "unfollow") {
                    // "Following" opens a sheet; the actual Unfollow control
                    // is inside it. Tap it too, else we only opened a menu.
                    tapByLabel(service, listOf("Unfollow", "अनफ़ॉलो करें"), actionId)
                    delay(STEP_SETTLE_MS)
                }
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
            ?: return permissionRequired(context, "ye action karne")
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
                // "Liked"/"Unlike" is the already-done state for like, not
                // the button. Skip it as a candidate; AlreadyActive is only
                // concluded below when NO real Like button exists (a stray
                // "Liked" elsewhere on screen must not mask the real one).
                if (actionId == "like" && (desc.contains("liked", true) ||
                        desc.contains("unlike", true) || text.contains("liked", true))
                ) {
                    continue
                }
                // Same for subscribe/follow: the done-state label contains
                // the action word ("Subscribed" ⊃ "Subscribe").
                if (actionId == "subscribe" && desc.contains("subscribed", true)) continue
                if (actionId == "follow" && desc.contains("following", true)) continue
                val score = when {
                    desc.equals(label, true) || text.equals(label, true) -> 100
                    desc.startsWith(label, true) || text.startsWith(label, true) -> 60
                    desc.contains(label, true) || text.contains(label, true) -> 30
                    else -> 0
                }
                if (score > 0) candidates += Triple(score, label, node)
            }
        }
        if (candidates.isEmpty()) {
            // No button to tap — maybe because it is already done. Only
            // conclude that from the done-state control actually being on
            // screen; otherwise it is an honest NotFound.
            return if (alreadyActiveOnScreen(service, actionId)) {
                TapOutcome.AlreadyActive
            } else {
                TapOutcome.NotFound
            }
        }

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

    /** Done-state control for [actionId] is on screen (and it is not ours). */
    private fun alreadyActiveOnScreen(
        service: AuraAccessibilityService,
        actionId: String,
    ): Boolean {
        val probes = when (actionId) {
            "like" -> listOf("Liked", "Unlike")
            "subscribe" -> listOf("Subscribed")
            "follow" -> listOf("Following")
            "pause" -> listOf("Play")
            "play" -> listOf("Pause")
            else -> return false
        }
        return probes.any { probe ->
            runCatching { service.findNodesByText(probe) }.getOrDefault(emptyList())
                .any { it.packageName?.toString() != service.packageName }
        }
    }

    /** Post-tap verification read: selected tab, or the done-state appearing. */
    private fun verifyTap(
        service: AuraAccessibilityService,
        labels: List<String>,
        actionId: String,
    ): Boolean {
        when (actionId) {
            "like", "subscribe", "follow", "pause", "play" ->
                return alreadyActiveOnScreen(service, actionId)
            "unlike" -> return !alreadyActiveOnScreen(service, "like")
            "unfollow" -> return runCatching { service.findNodesByText("Follow") }
                .getOrDefault(emptyList())
                .any {
                    it.packageName?.toString() != service.packageName &&
                        it.contentDescription?.toString().equals("Follow", true)
                }
            "open_comments" -> return findEditable(service) != null
        }
        return labels.any { label ->
            runCatching { service.findNodesByText(label) }.getOrDefault(emptyList())
                .any { it.isSelected && it.packageName?.toString() != service.packageName }
        }
    }

    // --- search / website / dictated message / AI prompt --------------------
    //
    // These carry free-text payloads, so the honesty bar is higher: the text
    // is typed into a field we identified by hint/position (never "first
    // editable on screen" blindly), read back before any submit, and a
    // send/submit that other people see waits for explicit confirmation
    // showing the exact text. A field or chat we cannot verify means we
    // stop and say so — nothing typed into the wrong place, nothing sent.

    /** Visible editable fields in the foreground app (never AURA's own). */
    private fun editableNodes(service: AuraAccessibilityService): List<AccessibilityNodeInfo> {
        val root = runCatching { service.rootInActiveWindow }.getOrNull() ?: return emptyList()
        val found = mutableListOf<AccessibilityNodeInfo>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < MAX_SIGNATURE_NODES * 3) {
            val node = stack.removeLast()
            visited++
            if (node.isEditable && node.isEnabled &&
                node.packageName?.toString() != service.packageName
            ) {
                val bounds = Rect().also { node.getBoundsInScreen(it) }
                if (bounds.width() > 0 && bounds.height() > 0) found += node
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
        }
        return found
    }

    /**
     * The editable field to type into: hint/description keyword match first
     * ("Search", "Message", "Ask Gemini"), else the widest field, else the
     * bottom-most (chat composers live at the bottom).
     */
    private fun findEditable(
        service: AuraAccessibilityService,
        hintKeywords: List<String> = emptyList(),
        preferBottom: Boolean = false,
    ): AccessibilityNodeInfo? {
        val fields = editableNodes(service)
        if (fields.isEmpty()) return null
        if (hintKeywords.isNotEmpty()) {
            fields.firstOrNull { node ->
                val hint = node.hintText?.toString().orEmpty()
                val desc = node.contentDescription?.toString().orEmpty()
                val text = node.text?.toString().orEmpty()
                hintKeywords.any { kw ->
                    hint.contains(kw, true) || desc.contains(kw, true) ||
                        text.contains(kw, true)
                }
            }?.let { return it }
        }
        return if (preferBottom) {
            fields.maxByOrNull { Rect().also { r -> it.getBoundsInScreen(r) }.bottom }
        } else {
            fields.maxByOrNull { Rect().also { r -> it.getBoundsInScreen(r) }.width() }
        }
    }

    /** Type into [node] via the service's own text path, then read it back. */
    private suspend fun typeInto(
        service: AuraAccessibilityService,
        node: AccessibilityNodeInfo,
        text: String,
    ): Boolean {
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        val typed = withContext(Dispatchers.IO) {
            runCatching {
                service.performTextInput(text, bounds.centerX(), bounds.centerY())
            }.getOrDefault(false)
        }
        if (!typed) return false
        delay(200)
        // Read-back: some field somewhere now holds exactly this text.
        return editableNodes(service).any {
            it.text?.toString()?.trim().equals(text.trim(), ignoreCase = true)
        }
    }

    private suspend fun searchInApp(
        context: Context,
        appQuery: String?,
        query: String,
    ): StepOutcome {
        // "web par X search karo" is an explicit web search, not an app.
        if (appQuery == "web" || appQuery == "internet") return webSearch(context, query)
        val service = AuraAccessibilityService.instance
        if (appQuery == null && service == null) {
            return webSearch(
                context, query,
                prefix = "Accessibility off hai, isliye app ke andar search nahi kar payi — ",
            )
        }
        if (service == null) {
            // Partial success beats a dead end: the named app still opens
            // without accessibility; only the in-app typing needs the
            // service. Guidance is text-only here — opening Settings now
            // would yank the user out of the app we just opened.
            // appQuery is non-null here: the null case returned webSearch above.
            val namedApp = appQuery ?: return webSearch(context, query)
            val (app, outcome) = resolveAndLaunch(context, namedApp)
            if (!outcome.success || app == null) return outcome
            status(AgentStatusRegistry.Kind.HOLD, "Opened ${app.label} — search needs accessibility")
            return StepOutcome(
                true,
                "${app.label} khol diya, lekin andar \"$query\" search nahi kar payi — " +
                    accessibilityGuidance("app ke andar search karne"),
            )
        }

        var appLabel: String? = null
        if (appQuery != null) {
            val (app, outcome) = resolveAndLaunch(context, appQuery)
            if (!outcome.success || app == null) {
                // Named app missing: say so, and offer the web explicitly
                // instead of silently searching it.
                return if (outcome.summary.contains("installed nahi")) {
                    StepOutcome(
                        false,
                        outcome.summary +
                            " Web par search karna hai to bolo: \"web par $query search karo\".",
                    )
                } else {
                    outcome
                }
            }
            appLabel = app.label
            delay(STEP_SETTLE_MS)
        } else {
            // Bare "<query> search karo" in an app we do not know: do NOT
            // jump straight to the web — the user is looking at an app and
            // most likely means its search. Try the generic Search control
            // first; the web is the last resort and the reply says so.
            val foreground = foregroundPackage()
            val known = foreground?.let {
                AppCapabilityRegistry.shared(context).byPackage(it)
            }
            if (known?.action("open_search") == null) {
                val generic = genericForegroundSearch(context, service, query)
                if (generic != null) return generic
                return webSearch(
                    context, query,
                    prefix = "Is app mein search button nahi mila, isliye last option ke " +
                        "taur par web par search kar rahi hoon — ",
                )
            }
            appLabel = known.label
        }

        status(AgentStatusRegistry.Kind.ACT, "Searching ${appLabel ?: "app"}…")
        var field = findEditable(service, listOf("search", "url", "खोज"))
        if (field == null) {
            // Tap the app's search control, then look again for the field.
            val tap = tapKnownAction(
                context, "open_search", "Search",
                listOf("Search", "Explore", "Search and explore", "खोजें"),
            )
            if (!tap.success) {
                return StepOutcome(
                    false,
                    "${appLabel ?: "App"} mein search button nahi mila, isliye \"$query\" " +
                        "search nahi kar payi.",
                )
            }
            delay(STEP_SETTLE_MS)
            field = findEditable(service, listOf("search", "url", "खोज"))
        }
        if (field == null) {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not find the search box")
            return StepOutcome(
                false,
                "${appLabel ?: "App"} khul gaya, lekin search box nahi mila — " +
                    "\"$query\" type nahi kiya.",
            )
        }
        if (!typeInto(service, field, query)) {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not type the search")
            return StepOutcome(
                false,
                "Search box mila, lekin \"$query\" type nahi ho paya.",
            )
        }
        val before = screenSignature(service)
        val submitted = withContext(Dispatchers.IO) {
            runCatching { service.performEnterAction() }.getOrDefault(false)
        }
        delay(STEP_SETTLE_MS + 250)
        val after = screenSignature(service)
        return if (submitted && before != after) {
            status(AgentStatusRegistry.Kind.DONE, "Action completed — search")
            StepOutcome(true, "${appLabel ?: "App"} mein \"$query\" search kar diya.")
        } else {
            status(AgentStatusRegistry.Kind.ACT, "Typed — could not verify results")
            StepOutcome(
                false,
                "\"$query\" search box mein likh diya, lekin results screen confirm " +
                    "nahi hui — search button dabakar dekh lo.",
            )
        }
    }

    /**
     * Find-and-play (v22): search inside the app, tap the first matching
     * result, verify something is playing. Context when no app is named:
     * the foreground app if it has a known search (the user just opened
     * YouTube, then said "ek Free Fire short chalao"), else YouTube for
     * media. Every failure says exactly where it stopped.
     */
    private suspend fun playInApp(
        context: Context,
        appQuery: String?,
        query: String,
        kind: PlayKind,
    ): StepOutcome {
        val service = AuraAccessibilityService.instance
        val searchQuery = playSearchQuery(query, kind)
        var effectiveApp = appQuery
        if (effectiveApp == null) {
            val foreground = foregroundPackage()
            val known = foreground?.let {
                AppCapabilityRegistry.shared(context).byPackage(it)
            }
            effectiveApp = if (known?.action("open_search") != null) {
                null // foreground app: search where the user already is
            } else {
                "youtube"
            }
        }
        if (service == null) {
            // Without accessibility we can still open the app; typing and
            // tapping inside it is what needs the service. Say so plainly.
            val namedApp = effectiveApp ?: "youtube"
            val (app, outcome) = resolveAndLaunch(context, namedApp)
            if (!outcome.success || app == null) return outcome
            status(AgentStatusRegistry.Kind.HOLD, "Opened ${app.label} — play needs accessibility")
            return StepOutcome(
                true,
                "${app.label} khol diya, lekin andar \"$query\" dhundhkar chalana " +
                    "accessibility ke bina nahi ho paya — " +
                    accessibilityGuidance("app ke andar search karke chalane"),
            )
        }
        status(AgentStatusRegistry.Kind.SEARCH, "Searching for $query…")
        val search = searchInApp(context, effectiveApp, searchQuery)
        // Results are plausibly on screen when the search verified, or
        // when the query was typed and only the results screen could not
        // be confirmed — tapping a matching result is still the honest
        // next step, and its own verification decides the reply.
        val typedOnly = search.summary.contains("search box mein likh diya")
        if (!search.success && !typedOnly) return search
        delay(STEP_SETTLE_MS + 600)
        val tappedLabel = tapFirstResult(service, query, kind)
            ?: return StepOutcome(
                false,
                "\"$query\" search kar diya, lekin pehla result tap karne layak " +
                    "nahi mila — screen par results dekhkar ek tap kar do, ya " +
                    "naam thoda aur saaf bolo.",
            )
        delay(STEP_SETTLE_MS + 900)
        val playing = verifyPlaying(service, kind)
        val appName = effectiveApp?.replaceFirstChar { it.uppercase() } ?: "App"
        return if (playing) {
            status(AgentStatusRegistry.Kind.DONE, "Playing — $query")
            StepOutcome(
                true,
                "Chala diya Boss — $appName par \"$query\" ka pehla result " +
                    "chal raha hai${tappedLabel?.let { " (\"$it\")" } ?: ""}.",
            )
        } else {
            status(AgentStatusRegistry.Kind.ACT, "Tapped first result — could not verify playback")
            StepOutcome(
                true,
                "$appName par \"$query\" ke pehle result par tap kar diya, lekin " +
                    "screen se confirm nahi ho paya ki wo chal raha hai — ek baar dekh lo.",
            )
        }
    }

    /**
     * Tap the first real result on a search-results screen: clickable
     * nodes with visible text, never our own UI, never the app's chrome
     * (tabs, filters, search box). Query-word matches win; then the
     * topmost large result. Returns the tapped label, or null.
     */
    private suspend fun tapFirstResult(
        service: AuraAccessibilityService,
        query: String,
        kind: PlayKind,
    ): String? {
        val root = runCatching { service.rootInActiveWindow }.getOrNull()
            ?: return null
        val queryWords = query.lowercase().split(' ')
            .filter { it.length > 2 && it !in PLAY_RESULT_STOP_WORDS }
        data class Candidate(
            val score: Int,
            val top: Int,
            val label: String,
            val node: AccessibilityNodeInfo,
        )
        val candidates = mutableListOf<Candidate>()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0
        while (stack.isNotEmpty() && visited < MAX_SIGNATURE_NODES * 4) {
            val node = stack.removeLast()
            visited++
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { stack.add(it) }
            }
            if (node.packageName?.toString() == service.packageName) continue
            if (!node.isEnabled || node.isEditable) continue
            val label = (node.text?.toString()?.trim()
                ?: node.contentDescription?.toString()?.trim()).orEmpty()
            if (label.length < 3) continue
            if (isResultChromeLabel(label)) continue
            val bounds = Rect().also { node.getBoundsInScreen(it) }
            if (bounds.width() < 120 || bounds.height() < 36) continue
            val score = resultMatchScore(label, queryWords)
            // A result that shares no word with the query is only a
            // fallback when it is a big tappable card (thumbnail row).
            var ancestor: AccessibilityNodeInfo? = node
            var hops = 0
            while (ancestor != null && !ancestor.isClickable && hops < 6) {
                ancestor = runCatching { ancestor?.parent }.getOrNull()
                hops++
            }
            val clickable = ancestor?.isClickable == true
            if (!clickable && score == 0) continue
            candidates += Candidate(score, bounds.top, label, node)
        }
        val best = candidates
            .filter { it.score > 0 }
            .minWithOrNull(
                compareByDescending<Candidate> { it.score }.thenBy { it.top },
            )
            ?: candidates.minByOrNull { it.top }
            ?: return null
        val clicked = runCatching { SemanticClicker.click(best.node) }
            .getOrDefault(false)
        if (clicked) return best.label.take(60)
        val bounds = Rect().also { best.node.getBoundsInScreen(it) }
        val tapped = runCatching {
            service.tapAwait(bounds.centerX(), bounds.centerY())
        }.getOrDefault(false)
        return if (tapped) best.label.take(60) else null
    }

    /**
     * Playback verification read: a Pause control (video/song playing),
     * or the Shorts/Reels action rail (Like + Comments) with the search
     * box gone. Anything less is reported as unverified, never claimed.
     */
    private fun verifyPlaying(
        service: AuraAccessibilityService,
        kind: PlayKind,
    ): Boolean {
        if (alreadyActiveOnScreen(service, "play")) return true
        val hasLike = runCatching { service.findNodesByText("Like") }
            .getOrDefault(emptyList())
            .any { it.packageName?.toString() != service.packageName }
        val hasComments = runCatching { service.findNodesByText("Comments") }
            .getOrDefault(emptyList())
            .any { it.packageName?.toString() != service.packageName }
        val searchGone = findEditable(service, listOf("search", "खोज")) == null
        return hasLike && hasComments && searchGone
    }

    /**
     * Bare search in an unknown foreground app: tap a generic Search/Explore
     * control, type, submit. Null when no such control/field exists — the
     * caller then falls back to the web and says so. Never taps in AURA
     * itself or on the launcher (no app search exists there to mean).
     */
    private suspend fun genericForegroundSearch(
        context: Context,
        service: AuraAccessibilityService,
        query: String,
    ): StepOutcome? {
        val foreground = foregroundPackage() ?: return null
        if (foreground == context.packageName) return null
        if (foreground.contains("launcher", ignoreCase = true)) return null
        val appLabel = AppDeviceBridge(context).appLabelFor(foreground) ?: "app"
        status(AgentStatusRegistry.Kind.ACT, "Searching $appLabel…")
        var field = findEditable(service, listOf("search", "खोज"))
        if (field == null) {
            val tap = tapByLabel(
                service,
                listOf("Search", "Explore", "Search and explore", "खोजें"),
                "open_search",
            )
            if (tap !is TapOutcome.Clicked) return null
            delay(STEP_SETTLE_MS)
            field = findEditable(service, listOf("search", "खोज"))
        }
        if (field == null) return null
        if (!typeInto(service, field, query)) return null
        val before = screenSignature(service)
        val submitted = withContext(Dispatchers.IO) {
            runCatching { service.performEnterAction() }.getOrDefault(false)
        }
        delay(STEP_SETTLE_MS + 250)
        return if (submitted && before != screenSignature(service)) {
            status(AgentStatusRegistry.Kind.DONE, "Action completed — search")
            StepOutcome(true, "$appLabel mein \"$query\" search kar diya.")
        } else {
            status(AgentStatusRegistry.Kind.ACT, "Typed — could not verify results")
            StepOutcome(
                false,
                "\"$query\" $appLabel ke search box mein likh diya, lekin results screen " +
                    "confirm nahi hui — search button dabakar dekh lo.",
            )
        }
    }

    private suspend fun webSearch(
        context: Context,
        query: String,
        prefix: String = "",
    ): StepOutcome {
        status(AgentStatusRegistry.Kind.ACT, "Searching the web…")
        val uri = Uri.parse(
            "https://www.google.com/search?q=" + URLEncoder.encode(query, "UTF-8"),
        )
        return openUriVerified(
            context, uri,
            doneSummary = prefix + "Web par \"$query\" search kar diya.",
            failSummary = "Browser kholkar \"$query\" search nahi kar payi.",
        )
    }

    private suspend fun openWebsite(context: Context, domain: String): StepOutcome {
        status(AgentStatusRegistry.Kind.NAV, "Opening $domain…")
        return openUriVerified(
            context, Uri.parse("https://$domain"),
            doneSummary = "$domain khol diya.",
            failSummary = "$domain khol nahi payi — browser ne link nahi liya.",
        )
    }

    /** Fire an https VIEW intent (user-dictated) and verify the screen moved. */
    private suspend fun openUriVerified(
        context: Context,
        uri: Uri,
        doneSummary: String,
        failSummary: String,
    ): StepOutcome {
        val before = foregroundPackage()
        val issued = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
        if (!issued) {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not open the link")
            return StepOutcome(false, failSummary)
        }
        if (!AuraAccessibilityService.isServiceRunning()) {
            return StepOutcome(
                true,
                "$doneSummary Accessibility off hai, isliye screen par verify nahi kar payi.",
            )
        }
        repeat(25) {
            delay(150)
            val now = foregroundPackage()
            if (now != null && now != before && now != context.packageName) {
                status(AgentStatusRegistry.Kind.DONE, "Action completed")
                return StepOutcome(true, doneSummary)
            }
        }
        // Same verdict as app launch: the VIEW intent was issued and the
        // browser accepted it; a slow browser must not turn that into a
        // false failure. Only a refused intent (above) is a failure.
        status(AgentStatusRegistry.Kind.ACT, "Link sent — could not verify")
        return StepOutcome(
            true,
            "$doneSummary Screen par verify nahi ho paya — browser slow ho sakta hai.",
        )
    }

    private suspend fun whatsAppMessage(
        context: Context,
        contact: String,
        text: String,
    ): StepOutcome {
        // Launch first, typing gate after: WhatsApp opens fine without
        // accessibility, and "kuch bheja nahi" must stay literally true.
        val (app, outcome) = resolveAndLaunch(context, "whatsapp")
        if (!outcome.success || app == null) return outcome
        val service = AuraAccessibilityService.instance ?: run {
            status(AgentStatusRegistry.Kind.HOLD, "Opened WhatsApp — typing needs accessibility")
            return StepOutcome(
                true,
                "WhatsApp khol diya, lekin \"$contact\" ko message type nahi kar payi — " +
                    accessibilityGuidance("WhatsApp mein type karne") +
                    " Abhi kuch bheja nahi hai.",
            )
        }
        delay(STEP_SETTLE_MS)
        status(AgentStatusRegistry.Kind.ACT, "Opening $contact's chat…")

        // Contact search: tap Search, type the name, tap the matching row.
        var field = findEditable(service, listOf("search", "खोज"))
        if (field == null) {
            val tap = tapKnownAction(context, "open_search", "Search", listOf("Search", "खोजें"))
            if (!tap.success) {
                return StepOutcome(
                    false,
                    "WhatsApp khul gaya, lekin search button nahi mila — " +
                        "\"$contact\" ki chat nahi kholi, kuch bheja nahi.",
                )
            }
            delay(STEP_SETTLE_MS)
            field = findEditable(service, listOf("search", "खोज"))
        }
        if (field == null || !typeInto(service, field, contact)) {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not search the contact")
            return StepOutcome(
                false,
                "WhatsApp mein \"$contact\" search nahi kar payi — kuch bheja nahi.",
            )
        }
        delay(600)
        val rowCandidates = runCatching { service.findNodesByText(contact) }
            .getOrDefault(emptyList())
            .filter { node ->
                !node.isEditable &&
                    node.packageName?.toString() != service.packageName &&
                    Rect().also { node.getBoundsInScreen(it) }.height() in 1..400
            }
            .sortedBy { Rect().also { r -> it.getBoundsInScreen(r) }.top }
        // Several DIFFERENT chats match the spoken fragment ("rahul" →
        // Rahul Sharma, Rahul Verma): ask which one instead of silently
        // opening the topmost. The send confirmation still shows the
        // actual chat title afterwards — this stops the wrong chat from
        // even being opened and typed into.
        val distinctTitles = rowCandidates
            .mapNotNull { it.text?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .distinctBy { it.lowercase() }
        val chosenTitle = if (distinctTitles.size > 1) {
            status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: which chat?")
            val answer = AskUserBroker.shared.ask(
                question = "WhatsApp par kaunsi chat kholoon?",
                options = distinctTitles.take(4),
                timeoutMs = CONFIRM_TIMEOUT_MS,
            )
            (answer as? AskUserAnswer.Answered)?.text?.trim()
                ?.takeIf { text -> distinctTitles.any { it.equals(text, ignoreCase = true) } }
                ?: return StepOutcome(
                    false,
                    "Kaunsi chat, ye clear nahi hua — kuch bheja nahi. " +
                        "Poora naam bolkar dobara bolo.",
                )
        } else {
            distinctTitles.firstOrNull()
        }
        val row = rowCandidates.firstOrNull { node ->
            chosenTitle == null ||
                node.text?.toString()?.trim().equals(chosenTitle, ignoreCase = true)
        }
        if (row == null) {
            status(AgentStatusRegistry.Kind.RECOVER, "Contact not found")
            return StepOutcome(
                false,
                "\"$contact\" naam ki chat WhatsApp mein nahi mili — kuch bheja nahi. " +
                    "Naam check karke dobara bolo.",
            )
        }
        val rowBounds = Rect().also { row.getBoundsInScreen(it) }
        val opened = runCatching { SemanticClicker.click(row) }.getOrDefault(false) ||
            runCatching {
                service.tapAwait(rowBounds.centerX(), rowBounds.centerY())
            }.getOrDefault(false)
        if (!opened) {
            return StepOutcome(false, "\"$contact\" ki chat par tap nahi laga — kuch bheja nahi.")
        }
        delay(STEP_SETTLE_MS + 250)

        // Verify we are really in that chat before typing a word: title at
        // the top naming the contact + a message composer at the bottom.
        // The confirmation shows the ACTUAL chat title read off the screen
        // ("Rahul Sharma"), not the spoken fragment ("rahul") — the title
        // is what the user can sanity-check against the wrong-chat risk.
        val screenHeight = ScreenGeometry.realSizePx(service).second
        val actualTitle = runCatching { service.findNodesByText(contact) }
            .getOrDefault(emptyList())
            .filter { node ->
                !node.isEditable &&
                    Rect().also { node.getBoundsInScreen(it) }.top < screenHeight / 4
            }
            .mapNotNull { it.text?.toString()?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .firstOrNull()
        val composer = findEditable(service, listOf("message", "संदेश"), preferBottom = true)
        if (actualTitle == null || composer == null) {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not verify the chat")
            return StepOutcome(
                false,
                "Chat khuli, lekin ye confirm nahi hua ki ye \"$contact\" ki hi hai — " +
                    "isliye kuch type ya bheja nahi. Screen dekh lo.",
            )
        }
        if (!typeInto(service, composer, text)) {
            return StepOutcome(
                false,
                "\"$contact\" ki chat khul gayi, lekin message type nahi ho paya — bheja nahi.",
            )
        }
        status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: confirm WhatsApp send?")
        val confirmed = confirmViaAskUser(AskUserBroker.shared, CONFIRM_TIMEOUT_MS)(
            "WhatsApp par \"$actualTitle\" ko ye bhejoon? \"$text\"",
        )
        if (!confirmed) {
            status(AgentStatusRegistry.Kind.HOLD, "Cancelled — draft left unsent")
            return StepOutcome(
                false,
                "Theek hai, nahi bheja. Message \"$actualTitle\" ki chat mein draft likha hai.",
            )
        }
        val send = tapKnownAction(context, "send", "Send", listOf("Send", "भेजें"))
        if (!send.success) return send
        delay(STEP_SETTLE_MS)
        val composerAfter = findEditable(service, listOf("message", "संदेश"), preferBottom = true)
        // Strict: the composer must be found AND empty. A missing composer
        // (chat closed, screen moved) proves nothing about the send.
        val cleared = composerAfter != null && composerAfter.text?.toString().isNullOrBlank()
        return if (cleared) {
            status(AgentStatusRegistry.Kind.DONE, "Action completed — message sent")
            StepOutcome(true, "\"$actualTitle\" ko WhatsApp par message bhej diya: \"$text\"")
        } else {
            status(AgentStatusRegistry.Kind.ACT, "Send tapped — could not verify")
            StepOutcome(
                true,
                "Send dabaa diya, lekin screen se confirm nahi hua ki message gaya — " +
                    "chat mein dekh lo.",
            )
        }
    }

    private suspend fun askAiApp(
        context: Context,
        appQuery: String,
        prompt: String,
    ): StepOutcome {
        // Launch first, typing gate after (same rule as WhatsApp above).
        val (app, outcome) = resolveAndLaunch(context, appQuery)
        if (!outcome.success || app == null) return outcome
        val service = AuraAccessibilityService.instance ?: run {
            status(AgentStatusRegistry.Kind.HOLD, "Opened ${app.label} — typing needs accessibility")
            return StepOutcome(
                true,
                "${app.label} khol diya, lekin prompt type nahi kar payi — " +
                    accessibilityGuidance("AI app mein prompt likhne") +
                    " Abhi kuch bheja nahi hai.",
            )
        }
        delay(STEP_SETTLE_MS)
        status(AgentStatusRegistry.Kind.ACT, "Typing your prompt in ${app.label}…")

        var field = findEditable(
            service,
            listOf("ask", "message", "type", "prompt", "पूछें"),
            preferBottom = true,
        )
        if (field == null) {
            // Some AI apps hide the composer behind a tap target first.
            tapByLabel(
                service,
                listOf("Ask Gemini", "Message ChatGPT", "Type a message", "Ask anything"),
                "open_search",
            )
            delay(STEP_SETTLE_MS)
            field = findEditable(
                service,
                listOf("ask", "message", "type", "prompt", "पूछें"),
                preferBottom = true,
            )
        }
        if (field == null || !typeInto(service, field, prompt)) {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not find the prompt box")
            return StepOutcome(
                false,
                "${app.label} khul gaya, lekin prompt box nahi mila ya type nahi hua — " +
                    "kuch bheja nahi.",
            )
        }
        status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: confirm prompt send?")
        val confirmed = confirmViaAskUser(AskUserBroker.shared, CONFIRM_TIMEOUT_MS)(
            "${app.label} ko ye prompt bhejoon? \"$prompt\"",
        )
        if (!confirmed) {
            status(AgentStatusRegistry.Kind.HOLD, "Cancelled — prompt left unsent")
            return StepOutcome(
                false,
                "Theek hai, nahi bheja. Prompt ${app.label} mein likha hai, " +
                    "chaaho to khud send kar do.",
            )
        }
        val send = tapKnownAction(
            context, "send", "Send",
            listOf("Send", "Send message", "Submit", "भेजें"),
        )
        if (!send.success) return send
        delay(STEP_SETTLE_MS)
        val fieldAfter = findEditable(
            service,
            listOf("ask", "message", "type", "prompt", "पूछें"),
            preferBottom = true,
        )
        val cleared = fieldAfter != null && fieldAfter.text?.toString().isNullOrBlank()
        return if (cleared) {
            status(AgentStatusRegistry.Kind.DONE, "Action completed — prompt sent")
            StepOutcome(true, "${app.label} ko prompt bhej diya. Jawaab screen par aayega.")
        } else {
            status(AgentStatusRegistry.Kind.ACT, "Send tapped — could not verify")
            StepOutcome(
                true,
                "Send dabaa diya, lekin screen se confirm nahi hua — ${app.label} mein dekh lo.",
            )
        }
    }

    // --- deterministic device commands ---------------------------------------
    //
    // Volume / brightness / torch / alarm / timer / call / close-app, wired
    // to the same backends the agent tools use (AudioManager,
    // Settings.System, CameraManager torch, AppSystemIntentBridge's
    // AlarmClock/ACTION_DIAL intents). Every one read-back verifies before
    // claiming success; a limit already reached is said plainly.

    /**
     * "<app> band karo". Android gives no force-stop to a normal app, so
     * the honest routes are: swipe the app's card out of Recents (verified
     * by the card being found and swiped), or go Home and say the app may
     * still be in the background. Never a bare "band ho gaya".
     */
    private suspend fun closeApp(context: Context, query: String?): StepOutcome {
        if (query != null && query in SELF_QUERIES) {
            return StepOutcome(false, "Main khud ko band nahi karungi — rukna hai to \"ruk jao\" bolo.")
        }
        val service = AuraAccessibilityService.instance ?: run {
            // No recents swipe without the service, but Home always works:
            // leave the app, say plainly it may still run in background.
            val label = when {
                query == null -> "ye app"
                else -> when (val r = AppCapabilityRegistry.shared(context).resolve(query)) {
                    is AppResolution.Found -> r.app.label
                    is AppResolution.Ambiguous ->
                        r.candidates.firstOrNull()?.label ?: query
                    AppResolution.NotInstalled -> return StepOutcome(
                        false,
                        "\"$query\" naam ka koi app is phone mein installed nahi hai, " +
                            "band karne ko kuch nahi.",
                    )
                }
            }
            return if (goHomeIntent(context)) {
                status(AgentStatusRegistry.Kind.ACT, "Went home — close needs accessibility")
                StepOutcome(
                    true,
                    "Home screen par bhej diya, lekin $label pakka band nahi hua — " +
                        accessibilityGuidance("app band karne") +
                        " Tab tak app background mein reh sakta hai.",
                )
            } else {
                permissionRequired(context, "app band karne")
            }
        }
        val registry = AppCapabilityRegistry.shared(context)
        val app: RegisteredApp? = when {
            query != null -> when (val resolution = registry.resolve(query)) {
                is AppResolution.Found -> resolution.app
                is AppResolution.Ambiguous -> askWhichApp(resolution.candidates)
                    ?: return StepOutcome(
                        false,
                        "Kaunsa wala band karoon? " +
                            resolution.candidates.joinToString(", ") { it.label } +
                            " — naam bolkar batao.",
                    )
                AppResolution.NotInstalled -> return StepOutcome(
                    false,
                    "\"$query\" naam ka koi app is phone mein installed nahi hai, " +
                        "band karne ko kuch nahi.",
                )
            }
            else -> foregroundPackage()?.let { registry.byPackage(it) }
        }
        val label = app?.label ?: query ?: "ye app"
        if (app != null && app.packageName == context.packageName) {
            return StepOutcome(false, "Main khud ko band nahi karungi — rukna hai to \"ruk jao\" bolo.")
        }

        status(AgentStatusRegistry.Kind.ACT, "Closing $label…")
        // Recents + swipe the card: the closest thing to "band karo" Android
        // allows, and the swipe target is verified by the card's own label.
        val recentsOpened = runCatching { service.performRecentsResult() }.getOrDefault(false)
        if (recentsOpened) {
            delay(STEP_SETTLE_MS + 350)
            val card = app?.let { findRecentsCard(service, it.label) }
                ?: if (query == null) findRecentsCard(service, label) else null
            if (card != null) {
                val bounds = Rect().also { card.getBoundsInScreen(it) }
                val swiped = runCatching {
                    service.swipeAwait(
                        bounds.centerX(), bounds.centerY(),
                        bounds.centerX(), (bounds.top - bounds.height() / 2).coerceAtLeast(40),
                        280,
                    )
                }.getOrDefault(false)
                delay(STEP_SETTLE_MS)
                // Verify, don't assume: the card must actually be gone from
                // recents. A swipe that the launcher ignored (or that only
                // opened the card menu) must not be reported as closed.
                val cardGone = swiped && findRecentsCard(service, label) == null
                runCatching { service.performHomeResult() }
                if (cardGone) {
                    status(AgentStatusRegistry.Kind.DONE, "Removed $label from recents")
                    return StepOutcome(
                        true,
                        "$label ka card recents se swipe karke hata diya — app band ho gaya " +
                            "hona chahiye. (Android mujhe force-stop nahi karne deta, isliye " +
                            "\"pakka band\" nahi keh sakti.)",
                    )
                }
            }
        }
        // Fallback: Home, said honestly.
        val wentHome = runCatching { service.performHomeResult() }.getOrDefault(false)
        return if (wentHome) {
            status(AgentStatusRegistry.Kind.ACT, "Went home — $label may still run in background")
            StepOutcome(
                true,
                "$label ko screen se hata diya, home screen par aa gaye. Lekin app background " +
                    "mein reh sakta hai — Android mujhe use force-stop nahi karne deta. Pakka " +
                    "band karna hai to recents se uska card swipe kar do.",
            )
        } else {
            status(AgentStatusRegistry.Kind.RECOVER, "Could not close $label")
            StepOutcome(false, "$label band nahi kar payi — recents/home dono nahi chale.")
        }
    }

    /** The recents card carrying [label]: a large node whose text names the app. */
    private fun findRecentsCard(
        service: AuraAccessibilityService,
        label: String,
    ): AccessibilityNodeInfo? =
        runCatching { service.findNodesByText(label) }.getOrDefault(emptyList())
            .filter { node ->
                node.packageName?.toString() != service.packageName &&
                    Rect().also { node.getBoundsInScreen(it) }.let {
                        it.width() > 200 && it.height() > 120
                    }
            }
            .maxByOrNull { Rect().also { r -> it.getBoundsInScreen(r) }.height() }

    private fun volumeChange(context: Context, mode: LevelMode): StepOutcome {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return StepOutcome(false, "Volume control nahi mila is phone par.")
        val stream = AudioManager.STREAM_MUSIC
        val max = am.getStreamMaxVolume(stream)
        val before = am.getStreamVolume(stream)
        when (mode) {
            LevelMode.UP -> repeat(2) {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            }
            LevelMode.DOWN -> repeat(2) {
                am.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            }
            LevelMode.MUTE ->
                am.adjustStreamVolume(stream, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
            LevelMode.MAX -> am.setStreamVolume(stream, max, AudioManager.FLAG_SHOW_UI)
            LevelMode.MIN -> am.setStreamVolume(
                stream,
                // getStreamMinVolume is API 28+; minSdk is 26.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    am.getStreamMinVolume(stream)
                } else {
                    0
                },
                AudioManager.FLAG_SHOW_UI,
            )
        }
        val after = am.getStreamVolume(stream)
        val percent = if (max > 0) after * 100 / max else 0
        return when {
            mode == LevelMode.MUTE && after == 0 -> {
                status(AgentStatusRegistry.Kind.DONE, "Muted")
                StepOutcome(true, "Awaaz mute kar di.")
            }
            after != before -> {
                status(AgentStatusRegistry.Kind.DONE, "Volume $percent%")
                StepOutcome(
                    true,
                    when (mode) {
                        LevelMode.UP, LevelMode.MAX -> "Volume badha diya — ab $percent% hai."
                        LevelMode.DOWN, LevelMode.MIN -> "Volume kam kar diya — ab $percent% hai."
                        LevelMode.MUTE -> "Awaaz mute kar di."
                    },
                )
            }
            mode == LevelMode.MUTE -> {
                status(AgentStatusRegistry.Kind.RECOVER, "Mute did not apply")
                StepOutcome(
                    false,
                    "Mute karne ki koshish ki, lekin volume abhi bhi $percent% hai — " +
                        "phone ne mute nahi liya.",
                )
            }
            mode == LevelMode.UP || mode == LevelMode.MAX -> {
                status(AgentStatusRegistry.Kind.DONE, "Volume already full")
                StepOutcome(true, "Volume pehle se full hai ($percent%) — aur nahi badhega.")
            }
            else -> {
                status(AgentStatusRegistry.Kind.DONE, "Volume already minimum")
                StepOutcome(true, "Volume pehle se sabse kam hai ($percent%).")
            }
        }
    }

    private fun brightnessChange(context: Context, mode: LevelMode): StepOutcome {
        if (!Settings.System.canWrite(context)) {
            status(AgentStatusRegistry.Kind.HOLD, "Permission required — write settings")
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return StepOutcome(
                false,
                "Brightness badalne ke liye \"modify system settings\" permission chahiye — " +
                    "settings khol di hai, wahan Iris ko allow kar do, phir dobara bolo.",
            )
        }
        val resolver = context.contentResolver
        val before = runCatching {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128)
        // Relative step ~20% of the 0–255 range; floor keeps the screen usable.
        val target = when (mode) {
            LevelMode.UP -> (before + 51).coerceAtMost(255)
            LevelMode.DOWN -> (before - 51).coerceAtLeast(10)
            LevelMode.MAX -> 255
            LevelMode.MIN, LevelMode.MUTE -> 10
        }
        // Auto-brightness would immediately override a manual value; the
        // user asked for a level, so manual mode is part of the command.
        runCatching {
            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
        }
        val written = runCatching {
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, target)
        }.getOrDefault(false)
        val after = runCatching {
            Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrNull()
        val percent = target * 100 / 255
        return when {
            written && after != null && kotlin.math.abs(after - target) <= 2 && target != before -> {
                status(AgentStatusRegistry.Kind.DONE, "Brightness $percent%")
                StepOutcome(
                    true,
                    when (mode) {
                        LevelMode.UP, LevelMode.MAX ->
                            "Brightness badha di — ab lagbhag $percent% hai (auto-brightness band kar di)."
                        else ->
                            "Brightness kam kar di — ab lagbhag $percent% hai (auto-brightness band kar di)."
                    },
                )
            }
            target == before -> {
                status(AgentStatusRegistry.Kind.DONE, "Brightness already there")
                StepOutcome(
                    true,
                    if (mode == LevelMode.UP || mode == LevelMode.MAX) {
                        "Brightness pehle se full hai."
                    } else {
                        "Brightness pehle se sabse kam par hai."
                    },
                )
            }
            else -> {
                status(AgentStatusRegistry.Kind.RECOVER, "Brightness did not change")
                StepOutcome(
                    false,
                    "Brightness badalne ki koshish ki, lekin system ne value wapas nahi di — " +
                        "confirm nahi ho paya ki badli ya nahi.",
                )
            }
        }
    }

    /**
     * Torch via CameraManager, verified by the torch callback reporting the
     * requested state — not by the absence of an exception. No camera is
     * opened and nothing is captured; setTorchMode is a light switch only.
     */
    private suspend fun torch(context: Context, on: Boolean): StepOutcome {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return StepOutcome(false, "Is phone par torch control nahi mila.")
        val camId = runCatching {
            manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull() ?: return StepOutcome(false, "Is phone mein flashlight nahi hai jo main chala sakoon.")

        val confirmed = AtomicBoolean(false)
        val callback = object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId == camId && enabled == on) confirmed.set(true)
            }
        }
        runCatching {
            manager.registerTorchCallback(callback, Handler(Looper.getMainLooper()))
        }
        val issued = runCatching { manager.setTorchMode(camId, on) }.isSuccess
        if (!issued) {
            runCatching { manager.unregisterTorchCallback(callback) }
            status(AgentStatusRegistry.Kind.RECOVER, "Torch did not switch")
            return StepOutcome(
                false,
                "Torch ${if (on) "on" else "off"} nahi ho paya — shayad camera app flash use kar raha hai.",
            )
        }
        repeat(10) {
            if (confirmed.get()) return@repeat
            delay(100)
        }
        runCatching { manager.unregisterTorchCallback(callback) }
        return if (confirmed.get()) {
            status(AgentStatusRegistry.Kind.DONE, if (on) "Torch on" else "Torch off")
            StepOutcome(true, if (on) "Torch on kar diya." else "Torch off kar diya.")
        } else {
            status(AgentStatusRegistry.Kind.ACT, "Torch sent — could not verify")
            StepOutcome(
                true,
                "Torch ${if (on) "on" else "off"} karne ko keh diya, lekin phone ne state " +
                    "confirm nahi ki — ek baar dekh lo.",
            )
        }
    }

    private fun setAlarm(context: Context, hour: Int, minute: Int): StepOutcome {
        val bridge = AppSystemIntentBridge(context)
        val result = bridge.dispatch(SystemIntentSpec.SetAlarm(hour, minute, null))
        val shown = "%02d:%02d".format(hour, minute)
        if (!result.success) {
            status(AgentStatusRegistry.Kind.RECOVER, "Alarm not set")
            return StepOutcome(
                false,
                "$shown ka alarm nahi laga — clock app ne nahi liya (${result.error ?: "unknown"}).",
            )
        }
        // SKIP_UI leaves nothing on screen; AlarmManager's next alarm is the
        // read-back. An earlier existing alarm masks ours, and that is said.
        val next = bridge.nextAlarm()
        return when {
            next != null && next.startsWith(shown) -> {
                status(AgentStatusRegistry.Kind.DONE, "Alarm set for $shown")
                StepOutcome(true, "$shown ka alarm laga diya — phone ka agla alarm yahi hai.")
            }
            next != null -> {
                status(AgentStatusRegistry.Kind.ACT, "Alarm sent — earlier alarm exists")
                StepOutcome(
                    true,
                    "$shown ka alarm clock app ko bhej diya. Phone ka sabse pehla alarm $next " +
                        "hai, isliye ye wala alag se confirm nahi ho paya — clock app mein dekh lo.",
                )
            }
            else -> {
                status(AgentStatusRegistry.Kind.ACT, "Alarm sent — could not verify")
                StepOutcome(
                    true,
                    "$shown ka alarm clock app ko bhej diya, lekin phone se confirm nahi ho " +
                        "paya — clock app mein ek baar dekh lo.",
                )
            }
        }
    }

    private fun setTimer(context: Context, seconds: Int): StepOutcome {
        val result = AppSystemIntentBridge(context)
            .dispatch(SystemIntentSpec.SetTimer(seconds, null))
        val shown = when {
            seconds % 3600 == 0 -> "${seconds / 3600} ghante"
            seconds % 60 == 0 -> "${seconds / 60} minute"
            seconds > 60 -> "${seconds / 60} minute ${seconds % 60} second"
            else -> "$seconds second"
        }
        return if (result.success) {
            // Intent accepted by the clock app; Android gives no read-back
            // for timers, so this is "sent", never a verified claim.
            status(AgentStatusRegistry.Kind.ACT, "Timer sent — $shown")
            StepOutcome(
                true,
                "$shown ka timer clock app ko bhej diya — wahan chal raha hona " +
                    "chahiye, ek baar dekh lo.",
            )
        } else {
            status(AgentStatusRegistry.Kind.RECOVER, "Timer not set")
            StepOutcome(
                false,
                "$shown ka timer nahi laga — clock app ne nahi liya (${result.error ?: "unknown"}).",
            )
        }
    }

    /**
     * "<naam> ko call karo": resolve the contact, pre-fill the dialer via
     * ACTION_DIAL, and say plainly the call button is the user's to press.
     * No CALL_PHONE, no auto-dial, ever. Ambiguous names ask; the number
     * itself is only ever shown masked.
     */
    private suspend fun callContact(context: Context, name: String): StepOutcome {
        val digits = name.replace(" ", "")
        if (digits.all { it.isDigit() } && digits.length >= 10) {
            return dialPrefill(context, name = null, number = digits)
        }
        if (context.checkSelfPermission("android.permission.READ_CONTACTS") !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            status(AgentStatusRegistry.Kind.HOLD, "Permission required — contacts")
            return StepOutcome(
                false,
                "Contacts padhne ki permission nahi hai, isliye \"$name\" ka number nahi dhoondh " +
                    "payi. Number bol do to dialer mein bhar dungi.",
            )
        }
        val matches = withContext(Dispatchers.IO) {
            runCatching { ContactResolver.searchContacts(context, name) }.getOrDefault(emptyList())
        }
        if (matches.isEmpty()) {
            status(AgentStatusRegistry.Kind.RECOVER, "Contact not found")
            return StepOutcome(
                false,
                "\"$name\" naam ka contact nahi mila — naam check karke bolo, ya number bol do.",
            )
        }
        // Exact name beats partials; several distinct people means ask.
        val exact = matches.filter { it.name.equals(name, ignoreCase = true) }
        val pool = exact.ifEmpty { matches }
        val distinctNames = pool.map { it.name }.distinct()
        val chosen = if (distinctNames.size == 1) {
            pool.first()
        } else {
            status(AgentStatusRegistry.Kind.HOLD, "Waiting for you: which contact?")
            val answer = AskUserBroker.shared.ask(
                question = "Kaun se \"$name\" ko call karoon?",
                options = distinctNames.take(4),
                timeoutMs = CONFIRM_TIMEOUT_MS,
            )
            val text = (answer as? AskUserAnswer.Answered)?.text?.trim()
            pool.firstOrNull { it.name.equals(text, ignoreCase = true) }
                ?: return StepOutcome(false, "Theek hai, call nahi lagaya — kaun sa wala, ye clear nahi hua.")
        }
        return dialPrefill(
            context,
            name = chosen.name,
            number = ContactResolver.cleanPhoneNumber(chosen.phoneNumber),
        )
    }

    private suspend fun dialPrefill(
        context: Context,
        name: String?,
        number: String,
    ): StepOutcome {
        val before = foregroundPackage()
        val result = AppSystemIntentBridge(context).dispatch(SystemIntentSpec.Dial(number))
        val who = name ?: "is number"
        val masked = if (number.length > 4) "…" + number.takeLast(4) else number
        if (!result.success) {
            status(AgentStatusRegistry.Kind.RECOVER, "Dialer did not open")
            return StepOutcome(
                false,
                "Dialer khol nahi payi (${result.error ?: "unknown"}) — call nahi laga.",
            )
        }
        // Verify the dialer actually came to front when we can read it.
        var verified = false
        if (AuraAccessibilityService.isServiceRunning()) {
            repeat(15) {
                if (verified) return@repeat
                delay(150)
                val now = foregroundPackage()
                if (now != null && now != before && now != context.packageName) verified = true
            }
        }
        status(AgentStatusRegistry.Kind.DONE, "Dialer ready — press call")
        return StepOutcome(
            true,
            "$who ka number ($masked) dialer mein bhar diya hai" +
                (if (verified) "" else " (screen par verify nahi ho paya)") +
                " — call lagane ke liye call button tumhe dabana hoga, main khud call nahi lagati.",
        )
    }

    // --- scroll / navigation ------------------------------------------------

    private suspend fun scroll(context: Context, down: Boolean, what: String): StepOutcome {
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired(context, "scroll karne")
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

    private suspend fun back(context: Context): StepOutcome {
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired(context, "back jaane")
        status(AgentStatusRegistry.Kind.NAV, "Going back…")
        val beforePackage = foregroundPackage()
        val beforeSignature = screenSignature(service)
        val ok = runCatching { service.performBackResult() }.getOrDefault(false)
        if (!ok) {
            status(AgentStatusRegistry.Kind.RECOVER, "Back did not work")
            return StepOutcome(false, "Back nahi ho paya.")
        }
        // Strict verify: the screen (or foreground app) must actually move.
        // Back on a root screen is swallowed by many apps; claiming "back
        // chale gaye" then would mislead every following step.
        delay(STEP_SETTLE_MS)
        val moved = foregroundPackage() != beforePackage ||
            screenSignature(service) != beforeSignature
        return if (moved) {
            status(AgentStatusRegistry.Kind.DONE, "Action completed — back")
            StepOutcome(true, "Back chale gaye.")
        } else {
            status(AgentStatusRegistry.Kind.RECOVER, "Back sent — screen did not change")
            StepOutcome(
                false,
                "Back dabaa diya, lekin screen wahi hai — shayad ye app ki pehli screen hai.",
            )
        }
    }

    private suspend fun home(context: Context): StepOutcome {
        val service = AuraAccessibilityService.instance ?: run {
            // Home needs no service — the launcher intent always works.
            // Issued = success; without the service there is no foreground
            // read to verify with, and that is said.
            return if (goHomeIntent(context)) {
                status(AgentStatusRegistry.Kind.ACT, "Went home (accessibility off)")
                StepOutcome(
                    true,
                    "Home screen par bhej diya. Accessibility off hai, isliye screen " +
                        "par verify nahi kar payi.",
                )
            } else {
                permissionRequired(context, "home jaane")
            }
        }
        val before = foregroundPackage()
        status(AgentStatusRegistry.Kind.NAV, "Going home…")
        val ok = runCatching { service.performHomeResult() }.getOrDefault(false)
        if (!ok) {
            status(AgentStatusRegistry.Kind.RECOVER, "Home did not work")
            return StepOutcome(false, "Home nahi ho paya.")
        }
        // Already on the launcher: home is done, not "unverified".
        if (before != null && isHomePackage(context, before)) {
            status(AgentStatusRegistry.Kind.DONE, "Already home")
            return StepOutcome(true, "Home screen par hi ho.")
        }
        // Verify the foreground actually left the previous app.
        repeat(10) {
            delay(150)
            val now = foregroundPackage()
            if (now != null && (now != before || isHomePackage(context, now))) {
                status(AgentStatusRegistry.Kind.DONE, "Action completed — home")
                return StepOutcome(true, "Home screen par aa gaye.")
            }
        }
        status(AgentStatusRegistry.Kind.ACT, "Home sent — could not verify")
        return StepOutcome(true, "Home bhej diya, lekin screen se confirm nahi ho paya.")
    }

    private suspend fun recents(context: Context): StepOutcome {
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired(context, "recents kholne")
        val before = foregroundPackage()
        status(AgentStatusRegistry.Kind.NAV, "Opening recents…")
        val ok = runCatching { service.performRecentsResult() }.getOrDefault(false)
        if (!ok) {
            status(AgentStatusRegistry.Kind.RECOVER, "Recents did not open")
            return StepOutcome(false, "Recents nahi khula — system ne action nahi liya.")
        }
        // Verify the foreground actually moved (recents lives in SystemUI /
        // launcher on most ROMs). Already-in-recents is a success, said so.
        repeat(10) {
            delay(150)
            val now = foregroundPackage()
            if (now != null && now != before) {
                status(AgentStatusRegistry.Kind.DONE, "Action completed — recents")
                return StepOutcome(true, "Recents khol diya — khule hue apps dikh rahe honge.")
            }
        }
        status(AgentStatusRegistry.Kind.ACT, "Recents sent — could not verify")
        return StepOutcome(
            true,
            "Recents kholne ko keh diya, lekin screen se confirm nahi ho paya — " +
                "shayad recents pehle se khula tha.",
        )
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
        val service = AuraAccessibilityService.instance
            ?: return permissionRequired(context, "screen lock karne")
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

    private val ACCESSIBILITY_STEPS =
        "Installed apps → Iris → ON karo, phir dobara bolo"

    /**
     * Accessibility-off is guidance, not a dead end: open the exact system
     * page (same route FeatureCommands uses) and say the steps. Only claim
     * the page opened when the launcher says it did; otherwise the steps
     * carry the full path in text.
     */
    private fun permissionRequired(context: Context, what: String): StepOutcome {
        status(AgentStatusRegistry.Kind.HOLD, "Permission required — accessibility is off")
        val permission = PermissionRegistry.byId("accessibility")
        val opened = permission != null &&
            openPermissionSystemPage(context, permission, onScreenCapture = {})
        return StepOutcome(
            false,
            if (opened) {
                "$what ke liye Iris ki accessibility service ON karni padegi — abhi " +
                    "OFF hai. Settings page khol diya hai: $ACCESSIBILITY_STEPS."
            } else {
                "$what ke liye Iris ki accessibility service ON karni padegi — abhi " +
                    "OFF hai, aur settings page khul nahi paya. Khud jao: Settings → " +
                    "Accessibility → $ACCESSIBILITY_STEPS."
            },
        )
    }

    /**
     * Guidance WITHOUT opening settings — for partial successes where an
     * app was just opened and yanking the user into Settings would undo
     * the part that worked. The offer routes back through SetupPermissions.
     */
    private fun accessibilityGuidance(what: String): String =
        "$what ke liye accessibility service chahiye — abhi OFF hai. Bolo " +
            "\"permission theek karo\", main settings page khol dungi " +
            "($ACCESSIBILITY_STEPS)."

    /**
     * "Aaj ki taaza khabar batao": fetch fresh headlines in the background
     * (Google News RSS Hindi edition via [LatestNewsFetcher], no key) and
     * read the top few with publisher + publish time. The fetch runs on
     * IO — the UI/voice thread never waits on the network. Failure is
     * said plainly; stale or invented news is never spoken as fresh.
     * The Tavily/browser research paths are untouched by this fast-path.
     */
    // --- describe the screen (Screen Vision System) --------------------------

    /**
     * "Screen par kya hai" — a fresh look at the screen as it is NOW, via
     * [com.aura.aura_ui.accessibility.ScreenVisionSystem]: tree first,
     * one on-demand screenshot + on-device OCR only when the picture is
     * the question or the tree is too thin. Restricted/banking/password
     * screens are refused by policy, never described. Read-only — a
     * located button is reported, not tapped.
     */
    private suspend fun describeScreen(
        context: Context,
        focus: String?,
        picture: Boolean,
    ): StepOutcome {
        val service = AuraAccessibilityService.instance ?: return StepOutcome(
            false,
            "Screen dekhne ke liye Accessibility on honi chahiye — abhi woh band hai, " +
                "isliye screen par kya hai ye pakka nahi bata sakti. Settings mein Iris " +
                "ki Accessibility on kar do, phir main screen dekh kar jawab dungi.",
        )
        status(AgentStatusRegistry.Kind.SEARCH, "Screen dekh rahi hoon…")

        if (focus != null) {
            return when (val found = service.locateOnScreen(focus)) {
                is com.aura.aura_ui.accessibility.LocateResult.Found -> {
                    status(AgentStatusRegistry.Kind.DONE, "\"${found.label}\" mil gaya")
                    StepOutcome(
                        true,
                        "\"${found.label}\" screen par ${positionWords(context, found.x, found.y)} " +
                            "hai. Bol do to wahi tap kar dungi — tap ke baad screen badli ya " +
                            "nahi, woh bhi verify karke bataungi.",
                    )
                }
                is com.aura.aura_ui.accessibility.LocateResult.NotFound ->
                    StepOutcome(false, found.userMessage)
                is com.aura.aura_ui.accessibility.LocateResult.Blocked ->
                    StepOutcome(false, found.userMessage)
            }
        }

        return when (val result = service.describeCurrentScreen(userAskedVision = picture)) {
            is com.aura.aura_ui.accessibility.ScreenVisionResult.Described -> {
                status(AgentStatusRegistry.Kind.DONE, "Screen dekh li")
                val ocr = result.ocrTexts.map { it.text }.distinct()
                    .filter { line -> result.description.texts.none { it.contains(line) } }
                    .take(5)
                val body = buildString {
                    append(result.description.spokenSummary())
                    if (ocr.isNotEmpty()) {
                        append(" Tasveer mein padha gaya text: ")
                        append(ocr.joinToString("; ") { "\"$it\"" })
                        append(".")
                    }
                    result.note?.let { append(" ").append(it) }
                }
                // The screenshot (when taken) served OCR here and is dropped
                // with this result — never saved, never sent anywhere by
                // this path. A picture's meaning beyond its text needs the
                // agent's vision model; the note already says so honestly
                // when OCR found nothing to read.
                StepOutcome(true, body)
            }
            is com.aura.aura_ui.accessibility.ScreenVisionResult.Blocked ->
                StepOutcome(false, result.userMessage)
            is com.aura.aura_ui.accessibility.ScreenVisionResult.Unavailable ->
                StepOutcome(false, result.userMessage)
        }
    }

    /** Screen position in words a person can act on ("neeche daayein taraf"). */
    private fun positionWords(context: Context, x: Int, y: Int): String {
        val metrics = context.resources.displayMetrics
        val vertical = when {
            y < metrics.heightPixels / 3 -> "upar"
            y > metrics.heightPixels * 2 / 3 -> "neeche"
            else -> "beech mein"
        }
        val horizontal = when {
            x < metrics.widthPixels / 3 -> "baayein taraf"
            x > metrics.widthPixels * 2 / 3 -> "daayein taraf"
            else -> "beech mein"
        }
        return if (vertical == horizontal) vertical else "$vertical, $horizontal"
    }

    private suspend fun latestNews(): StepOutcome {
        status(AgentStatusRegistry.Kind.SEARCH, "Background mein taaza khabar dhoondh rahi hoon…")
        val result = withContext(Dispatchers.IO) {
            LatestNewsFetcher().fetchTop(LatestNews.DEFAULT_LIMIT)
        }
        return when (result) {
            is NewsResult.Success -> {
                status(
                    AgentStatusRegistry.Kind.DONE,
                    "Taaza khabar mil gayi — ${result.headlines.size} headlines",
                )
                StepOutcome(
                    true,
                    LatestNews.formatForVoice(result.headlines, result.fetchedAtEpochMs),
                )
            }
            is NewsResult.Failure -> {
                AgentLogger.Auto.d("$TAG latest news fetch failed: ${result.reason}")
                status(AgentStatusRegistry.Kind.HOLD, "Taaza khabar nahi mil payi")
                StepOutcome(false, LatestNews.UNAVAILABLE_REPLY)
            }
        }
    }

    /**
     * "Setup poora karo": read the live Tier-1 registry, name what is
     * actually missing, and open the first missing permission's page.
     * Nothing missing = said plainly, no page opened.
     */
    private fun setupPermissions(context: Context): StepOutcome {
        val missing = PermissionRegistry.tier1
            .filter { !PermissionRegistry.isGrantedSafe(it, context) }
        if (missing.isEmpty()) {
            status(AgentStatusRegistry.Kind.DONE, "Setup complete — all core permissions on")
            return StepOutcome(
                true,
                "Setup poora hai — saari core permissions ON hain, kuch missing nahi hai.",
            )
        }
        val names = missing.joinToString(", ") { it.title }
        val first = missing.first()
        val opened = openPermissionSystemPage(context, first, onScreenCapture = {})
        status(
            AgentStatusRegistry.Kind.HOLD,
            "Setup: ${missing.size} permission(s) missing — ${first.title}",
        )
        val steps = if (first.id == "accessibility") {
            " Wahan $ACCESSIBILITY_STEPS."
        } else {
            " Wahan ${first.title} ON karke wapas aao."
        }
        return StepOutcome(
            true,
            if (opened) {
                "Setup mein ye missing hai: $names. Pehle ${first.title} ka settings " +
                    "page khol diya hai.$steps Baaki ke liye phir \"setup poora karo\" bolo."
            } else {
                "Setup mein ye missing hai: $names. ${first.title} ka settings page " +
                    "khul nahi paya — Settings → Check Permissions se ON kar do, " +
                    "phir \"setup poora karo\" bolo."
            },
        )
    }

    /**
     * Home without accessibility: the launcher intent Android always
     * honours. True only when the intent was actually issued.
     */
    private fun goHomeIntent(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess

    /** True when [pkg] is a launcher (the HOME intent's handler). */
    private fun isHomePackage(context: Context, pkg: String): Boolean = runCatching {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager
            .queryIntentActivities(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            .any { it.activityInfo.packageName == pkg }
    }.getOrDefault(false)

    private fun foregroundPackage(): String? = runCatching {
        val root = AuraAccessibilityService.instance?.rootInActiveWindow
        val pkg = root?.packageName?.toString()?.takeIf { it.isNotBlank() }
        @Suppress("DEPRECATION")
        root?.recycle()
        pkg
    }.getOrNull()

    private suspend fun waitForForeground(packageName: String, timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (foregroundPackage() == packageName) return true
            delay(120)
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


// ── Find-and-play pure helpers (v22, unit-tested) ────────────────────────

/** Words that carry no result-matching signal in a play query. */
internal val PLAY_RESULT_STOP_WORDS = setOf(
    "short", "shorts", "video", "gaana", "gana", "song", "reel", "reels",
    "movie", "film", "music", "ek", "koi", "the", "a", "an",
)

/**
 * The text actually typed into the app's search: a Shorts request
 * searches "<query> shorts" so results are Shorts, not long videos.
 */
internal fun playSearchQuery(query: String, kind: PlayKind): String =
    if (kind == PlayKind.SHORT && "short" !in query.lowercase()) {
        "$query shorts"
    } else {
        query
    }

/** How well a result [label] matches the play [queryWords]: word hits. */
internal fun resultMatchScore(label: String, queryWords: List<String>): Int {
    if (queryWords.isEmpty()) return 0
    val lower = label.lowercase()
    return queryWords.count { it in lower } * 10
}

/**
 * App chrome that must never be tapped as a "result": tabs, filters,
 * search controls, account buttons. Exact/prefix match, case-insensitive.
 */
internal fun isResultChromeLabel(label: String): Boolean {
    val lower = label.trim().lowercase()
    return RESULT_CHROME_LABELS.any { lower == it || lower.startsWith("$it ") }
}

private val RESULT_CHROME_LABELS = setOf(
    "home", "shorts", "subscriptions", "library", "you", "search",
    "explore", "all", "videos", "live", "playlists", "channels",
    "recently uploaded", "new to you", "filters", "voice search",
    "create", "notifications", "account", "reels", "profile",
    "for you", "following", "trending", "music", "gaming", "news",
    "sports", "settings", "history", "downloads", "your videos",
)
