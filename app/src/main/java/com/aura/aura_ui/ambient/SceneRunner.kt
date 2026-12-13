package com.aura.aura_ui.ambient

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.Settings
import com.aura.aura_ui.agent.commands.NaturalCommandExecutor
import com.aura.aura_ui.intelligence.PredictiveWorkflow
import com.aura.aura_ui.services.startActivityAsAura
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Executes a [SmartScene] plan on the phone. Phone actions use the same OS
 * routes and honesty contract as
 * [com.aura.aura_ui.mcp.bridge.AppDeviceControls]: what the OS permits is
 * toggled directly, what needs a permission opens the relevant settings
 * panel and the report says so. Open-app and command steps go through the
 * existing [NaturalCommandExecutor]; a command it cannot claim is handed
 * to [onRunWithAgent] as a chat seed, never silently dropped.
 *
 * Smart-home steps never reach execution — [EnvironmentScenes.plan] blocks
 * them as NOT CONFIGURED, and this runner reports them as blocked.
 */
object SceneRunner {

    data class StepResult(val step: SceneStep, val ok: Boolean, val message: String)

    data class SceneRunReport(
        val sceneName: String,
        val results: List<StepResult>,
        val blocked: List<EnvironmentScenes.BlockedStep>,
    ) {
        val executedCount: Int get() = results.count { it.ok }
        val awaitingConfirmation: Boolean
            get() = blocked.any { it.reason == EnvironmentScenes.REASON_CONFIRMATION ||
                it.reason == EnvironmentScenes.REASON_CONSEQUENTIAL }

        /** Short honest summary for UI/speech; never claims a blocked step ran. */
        val summary: String
            get() = buildString {
                append("Scene \"$sceneName\": ")
                if (results.isEmpty() && blocked.isEmpty()) {
                    append("nothing to run.")
                } else {
                    append("$executedCount of ${results.size} step(s) done")
                    if (blocked.isNotEmpty()) {
                        append(", ${blocked.size} blocked")
                        if (awaitingConfirmation) append(" (waiting for your confirmation)")
                        if (blocked.any {
                                it.reason == EnvironmentScenes.REASON_NOT_CONFIGURED
                            }
                        ) {
                            append(" — smart home is NOT CONFIGURED")
                        }
                    }
                    append('.')
                }
            }
    }

    /**
     * Run [scene]. [userConfirmed] must be true only when the user has
     * actually confirmed this run (tap after seeing the steps, or an
     * explicit voice yes) — it is what unlocks physical/consequential
     * steps in the plan.
     */
    suspend fun run(
        context: Context,
        scene: SmartScene,
        userConfirmed: Boolean,
        onRunWithAgent: ((String) -> Unit)? = null,
    ): SceneRunReport {
        val app = context.applicationContext
        val plan = EnvironmentScenes.plan(scene, userConfirmed)
        val results = plan.executable.map { step ->
            executeStep(app, step, onRunWithAgent)
        }
        return SceneRunReport(scene.name, results, plan.blocked)
    }

    private suspend fun executeStep(
        context: Context,
        step: SceneStep,
        onRunWithAgent: ((String) -> Unit)?,
    ): StepResult = withContext(Dispatchers.Default) {
        when (step.stepKind) {
            SceneStepKind.TORCH_ON -> torch(context, step, on = true)
            SceneStepKind.TORCH_OFF -> torch(context, step, on = false)
            SceneStepKind.DND_ON -> dnd(context, step, on = true)
            SceneStepKind.DND_OFF -> dnd(context, step, on = false)
            SceneStepKind.VOLUME_UP -> volume(context, step, AudioManager.ADJUST_RAISE, "Volume up.")
            SceneStepKind.VOLUME_DOWN ->
                volume(context, step, AudioManager.ADJUST_LOWER, "Volume down.")
            SceneStepKind.VOLUME_MUTE -> volume(context, step, AudioManager.ADJUST_MUTE, "Muted.")
            SceneStepKind.BRIGHTNESS_LOW -> brightness(context, step, value = 40)
            SceneStepKind.BRIGHTNESS_HIGH -> brightness(context, step, value = 220)
            SceneStepKind.OPEN_APP -> command(
                context, step, "${step.value} kholo", onRunWithAgent,
            )
            SceneStepKind.RUN_COMMAND -> command(context, step, step.value, onRunWithAgent)
            // Unreachable through plan(); kept honest if ever called directly.
            SceneStepKind.SMART_HOME -> StepResult(
                step, ok = false, message = EnvironmentScenes.SMART_HOME_NOT_CONFIGURED,
            )
        }
    }

    private suspend fun command(
        context: Context,
        step: SceneStep,
        goal: String,
        onRunWithAgent: ((String) -> Unit)?,
    ): StepResult {
        val reply = NaturalCommandExecutor.tryHandle(context, goal)
        return when {
            // A refusal / missing permission / "confirm karo" reply is not
            // a completed step, however politely it is phrased.
            reply != null && PredictiveWorkflow.verified(reply) ->
                StepResult(step, ok = true, message = reply)
            reply != null -> StepResult(step, ok = false, message = reply)
            // No agent handoff wired by the caller: say so instead of
            // claiming the step started when nothing was started.
            onRunWithAgent == null -> StepResult(
                step, ok = false,
                message = "\"$goal\" needs an Iris chat session to run — " +
                    "it was not started from here.",
            )
            else -> {
                onRunWithAgent(goal)
                StepResult(step, ok = true, message = "Started with Iris: $goal")
            }
        }
    }

    private fun torch(context: Context, step: SceneStep, on: Boolean): StepResult =
        runCatching {
            val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val camId = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return StepResult(
                step, ok = false,
                message = "This phone has no flashlight Iris can control.",
            )
            manager.setTorchMode(camId, on)
            StepResult(step, ok = true, message = if (on) "Torch on." else "Torch off.")
        }.getOrElse {
            StepResult(step, ok = false, message = "Couldn't change the torch.")
        }

    private fun dnd(context: Context, step: SceneStep, on: Boolean): StepResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            openPanel(context, Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
            return StepResult(
                step, ok = false,
                message = "Do Not Disturb access needed — opened settings to grant it once.",
            )
        }
        nm.setInterruptionFilter(
            if (on) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            },
        )
        // Verify against the OS instead of trusting the setter: some OEM
        // builds accept the call and keep their own schedule in charge.
        val filter = nm.currentInterruptionFilter
        val applied = if (on) {
            filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
                filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        } else {
            filter == NotificationManager.INTERRUPTION_FILTER_ALL
        }
        return if (applied) {
            StepResult(
                step, ok = true,
                message = if (on) "Do Not Disturb on." else "Do Not Disturb off.",
            )
        } else {
            StepResult(
                step, ok = false,
                message = "Do Not Disturb did not change — this phone may " +
                    "have its own schedule controlling it.",
            )
        }
    }

    private fun volume(
        context: Context,
        step: SceneStep,
        direction: Int,
        message: String,
    ): StepResult = runCatching {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val before = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        val after = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        // At max/min (or already muted) adjust is a no-op; claiming
        // "Volume up." then would be a fake success.
        if (after == before) {
            StepResult(
                step, ok = false,
                message = when (direction) {
                    AudioManager.ADJUST_RAISE -> "Volume is already at maximum."
                    AudioManager.ADJUST_LOWER -> "Volume is already at minimum."
                    else -> "Volume is already muted."
                },
            )
        } else {
            StepResult(step, ok = true, message = message)
        }
    }.getOrElse {
        StepResult(step, ok = false, message = "Couldn't change the volume.")
    }

    private fun brightness(context: Context, step: SceneStep, value: Int): StepResult {
        if (!Settings.System.canWrite(context)) {
            openPanel(context, Settings.ACTION_MANAGE_WRITE_SETTINGS)
            return StepResult(
                step, ok = false,
                message = "Brightness permission needed — opened settings to allow it once.",
            )
        }
        return runCatching {
            // In automatic mode the manual value is ignored by the OS, so
            // writing it alone would report a change nobody can see.
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value,
            )
            val applied = Settings.System.getInt(
                context.contentResolver, Settings.System.SCREEN_BRIGHTNESS,
            )
            if (applied == value) {
                StepResult(step, ok = true, message = "Brightness set.")
            } else {
                StepResult(step, ok = false, message = "Brightness did not change.")
            }
        }.getOrElse {
            StepResult(step, ok = false, message = "Couldn't change brightness.")
        }
    }

    private fun openPanel(context: Context, action: String) {
        runCatching {
            context.startActivityAsAura(
                Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}
