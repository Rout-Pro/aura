package com.aura.aura_ui.agent.conversation

import com.aura.mcp.bridge.MediaBridge
import com.aura.mcp.bridge.MediaCommand
import com.aura.mcp.bridge.SpecialAccessState
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Outcome of resolving + launching an app by spoken name. See [AppLauncher]. */
sealed interface AppOpenOutcome {
    /** The launch intent went through for [appName] (the installed label, not the spoken name). */
    data class Opened(val appName: String) : AppOpenOutcome

    /** Several installed apps match about equally well — ask, never guess. Labels, best first. */
    data class Ambiguous(val candidates: List<String>) : AppOpenOutcome

    /** Nothing installed matches [query]. A fact from the registry, not a guess. */
    data class NotInstalled(val query: String) : AppOpenOutcome

    /** [appName] was found but the launch itself did not go through. */
    data class Failed(val appName: String, val reason: String? = null) : AppOpenOutcome
}

/**
 * Opens an app by spoken name: registry lookup, then the launch intent. Must not require
 * accessibility or a readable screen — that independence is the whole point of the direct tool.
 */
fun interface AppLauncher {
    suspend fun open(appName: String): AppOpenOutcome
}

/**
 * The FAST lane: device operations Live dispatches itself, with no brain-lane hop.
 *
 * ### What earns a place here
 *
 * One deterministic call, no judgment, no screen reading, answering in milliseconds. Turning on
 * the flashlight or reading the clock should not cost a round-trip to a reasoning model, and a
 * user who says "torch on" expects it before they finish the sentence.
 *
 * Web search, notifications and system intents used to live here too. They were moved to
 * `ask_aura` because none of them meet that bar: searching is knowledge work, `notification_action`
 * can SEND a message, and `system_intent` was the tool whose description had to argue with the
 * model about its own boundaries. All three are still reachable — the action plane mounts the same
 * bridges — they simply go through a model that can reason about whether they were the right
 * choice.
 *
 * Depends only on `:mcp-server` bridge *interfaces*, so it unit-tests with fakes and no Android.
 *
 * [LiveToolDeclarations.OPEN_APP] joined this lane in v16: a registry lookup plus a launch intent
 * is one deterministic call, needs no accessibility and no readable screen, and routing it
 * through the brain lane cost three LLM hops — during which the speech model often talked itself
 * into "screen nahi dikh rahi / setup adhura" and never tried. The Android binding (registry
 * resolve + launch) is injected as [AppLauncher] by CompanionLiveController.
 */
class CompanionDirectTools(
    private val media: MediaBridge,
    private val deviceContext: DeviceContextProvider,
    private val deviceControls: DeviceControls,
    private val appLauncher: AppLauncher? = null,
) : CompanionToolHandler {

    private val owned = setOf(
        LiveToolDeclarations.OPEN_APP,
        LiveToolDeclarations.DEVICE_CONTEXT,
        LiveToolDeclarations.MEDIA_CONTROL,
        LiveToolDeclarations.DEVICE_SETTINGS,
        LiveToolDeclarations.DEVICE_ACTION,
    )

    fun handles(name: String): Boolean = name in owned

    // The escalation sink is ignored on purpose: every tool here is a single deterministic device
    // call that returns in milliseconds. Nothing in this lane can outlast a conversational turn.
    override suspend fun handle(call: CompanionToolCall, escalate: EscalationSink): CompanionToolResult =
        runCatching {
            when (call.name) {
                LiveToolDeclarations.OPEN_APP -> openApp(call.args)
                LiveToolDeclarations.DEVICE_CONTEXT -> deviceContext()
                LiveToolDeclarations.MEDIA_CONTROL -> mediaControl(call.args)
                LiveToolDeclarations.DEVICE_SETTINGS -> deviceSettings(call.args)
                LiveToolDeclarations.DEVICE_ACTION -> deviceAction(call.args)
                else -> error("not a direct tool: ${call.name}")
            }
        }.getOrElse { errorResult("${call.name} failed: ${it.message}") }

    /**
     * Result wording is load-bearing: it is all the speech model knows about what happened, so
     * each outcome states the fact AND what to say — in particular that a successful launch is
     * reported as open without any screen check, and that a miss is never dressed up as a
     * screen/setup problem. Ambiguous/not-installed are deterministic answers, not tool errors,
     * so they do not carry the error flag that primes "I can't" language.
     */
    private suspend fun openApp(args: JsonObject): CompanionToolResult {
        val appName = str(args, "app_name")
            ?: return errorResult("open_app needs an 'app_name' — the app's name as the user said it.")
        val launcher = appLauncher
            ?: return errorResult(
                "open_app is not wired on this build; route opening $appName through ask_aura instead.",
            )
        return when (val outcome = launcher.open(appName)) {
            is AppOpenOutcome.Opened -> CompanionToolResult(
                "Opened ${outcome.appName}. The launch went through, so tell the user " +
                    "${outcome.appName} is open. No screen check is needed to say that.",
            )
            is AppOpenOutcome.Ambiguous -> CompanionToolResult(
                "More than one installed app matches \"$appName\": " +
                    outcome.candidates.take(MAX_OPEN_APP_CANDIDATES).joinToString(", ") +
                    ". Ask the user which one they mean, then call open_app again with that name.",
            )
            is AppOpenOutcome.NotInstalled -> CompanionToolResult(
                "No installed app matches \"$appName\" — that was checked against the phone's " +
                    "app list. Tell the user plainly that $appName does not seem to be " +
                    "installed; do not blame the screen or setup.",
            )
            is AppOpenOutcome.Failed -> errorResult(
                "${outcome.appName} was found but did not open" +
                    (outcome.reason?.let { ": $it" } ?: "") +
                    ". Tell the user plainly that it did not open; do not blame the screen or setup.",
            )
        }
    }

    private suspend fun deviceContext(): CompanionToolResult =
        CompanionToolResult(deviceContext.snapshot().toSpokenSummary())

    private suspend fun mediaControl(args: JsonObject): CompanionToolResult {
        if (media.accessState() == SpecialAccessState.DISABLED) {
            return errorResult("I need Notification access to control media — enable it in Settings first.")
        }
        val command = MediaCommand.parse(str(args, "command"))
            ?: return errorResult("Unknown media command. Use play, pause, play_pause, next, previous, or stop.")
        val result = media.sendCommand(str(args, "package_name"), command)
        return if (result.success) {
            CompanionToolResult("Done.")
        } else {
            errorResult(result.error ?: "Couldn't control media — nothing seems to be playing.")
        }
    }

    private suspend fun deviceSettings(args: JsonObject): CompanionToolResult {
        val setting = str(args, "setting") ?: return errorResult("device_settings needs a 'setting'.")
        val r = deviceControls.applySetting(setting, str(args, "state"))
        return CompanionToolResult(r.spoken, isError = !r.ok)
    }

    private suspend fun deviceAction(args: JsonObject): CompanionToolResult {
        val action = str(args, "action") ?: return errorResult("device_action needs an 'action'.")
        val r = deviceControls.doAction(action)
        return CompanionToolResult(r.spoken, isError = !r.ok)
    }

    private fun errorResult(msg: String) = CompanionToolResult(msg, isError = true)

    private fun str(args: JsonObject, key: String): String? =
        args[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    private companion object {
        /** Spoken choices stay short; more than four names is a list nobody can answer. */
        const val MAX_OPEN_APP_CANDIDATES = 4
    }
}
