package com.aura.aura_ui.ambient

import com.aura.aura_ui.intelligence.RoutineParser
import kotlinx.serialization.Serializable

/**
 * Smart environment scenes: user-defined bundles of EXISTING safe phone
 * actions (torch, DND, volume, brightness, open an app, run a command
 * through the existing lanes). A scene is data the user wrote; running it
 * is planned here (pure) and executed by [SceneRunner].
 *
 * Smart-home hardware is NOT CONFIGURED: no provider (Matter, Home
 * Assistant, vendor cloud…) is connected, so a [SceneStepKind.SMART_HOME]
 * step can be saved as an intention but is always blocked at run time with
 * an explicit NOT CONFIGURED reason. AURA never claims a light, lock or
 * appliance changed state when nothing was connected.
 *
 * Physical steps (torch/DND/volume/brightness) carry a confirmation flag:
 * a scene with [SmartScene.requireConfirmation] runs its physical steps
 * only after the user confirms that run. Consequential commands
 * (send/post/delete/pay, per [RoutineParser.isConsequential]) always need
 * confirmation regardless of the scene flag.
 */
enum class SceneStepKind(val label: String, val isPhysical: Boolean) {
    TORCH_ON("Torch on", isPhysical = true),
    TORCH_OFF("Torch off", isPhysical = true),
    DND_ON("Do Not Disturb on", isPhysical = true),
    DND_OFF("Do Not Disturb off", isPhysical = true),
    VOLUME_UP("Volume up", isPhysical = true),
    VOLUME_DOWN("Volume down", isPhysical = true),
    VOLUME_MUTE("Mute volume", isPhysical = true),
    BRIGHTNESS_LOW("Brightness low", isPhysical = true),
    BRIGHTNESS_HIGH("Brightness high", isPhysical = true),
    OPEN_APP("Open app", isPhysical = false),
    RUN_COMMAND("Run command", isPhysical = false),
    SMART_HOME("Smart-home device", isPhysical = true),
}

@Serializable
data class SceneStep(
    val kind: String,
    /** App name (OPEN_APP), command text (RUN_COMMAND), device note (SMART_HOME). */
    val value: String = "",
    val label: String = "",
) {
    val stepKind: SceneStepKind
        get() = runCatching { SceneStepKind.valueOf(kind) }
            .getOrDefault(SceneStepKind.RUN_COMMAND)

    val isPhysical: Boolean get() = stepKind.isPhysical

    /** Display label: the user's own, else derived from kind + value. */
    val displayLabel: String
        get() = label.ifBlank {
            if (value.isBlank()) stepKind.label else "${stepKind.label}: $value"
        }

    /** Send/post/delete/pay commands always need the user's confirmation. */
    val isConsequential: Boolean
        get() = stepKind == SceneStepKind.RUN_COMMAND &&
            RoutineParser.isConsequential(value)
}

@Serializable
data class SmartScene(
    val id: String,
    val name: String,
    val steps: List<SceneStep> = emptyList(),
    val enabled: Boolean = true,
    /** Physical steps wait for a per-run confirmation. Default: yes. */
    val requireConfirmation: Boolean = true,
    val createdAtEpochMs: Long = 0L,
) {
    val hasPhysicalSteps: Boolean get() = steps.any { it.isPhysical }
    val hasSmartHomeSteps: Boolean
        get() = steps.any { it.stepKind == SceneStepKind.SMART_HOME }
}

object EnvironmentScenes {

    /** Shown wherever smart-home control would appear. Never softened. */
    const val SMART_HOME_NOT_CONFIGURED =
        "Smart home: NOT CONFIGURED — no smart-home provider is connected, " +
            "so AURA cannot control lights, locks or appliances."

    const val MAX_STEPS = 12

    data class BlockedStep(val step: SceneStep, val reason: String)

    data class ScenePlan(
        val executable: List<SceneStep>,
        val blocked: List<BlockedStep>,
    ) {
        /** True when the only thing stopping physical steps is confirmation. */
        val awaitingConfirmation: Boolean
            get() = blocked.any { it.reason == REASON_CONFIRMATION }
    }

    const val REASON_CONFIRMATION = "Needs your confirmation before physical changes."
    const val REASON_CONSEQUENTIAL = "Consequential command — needs your confirmation."
    const val REASON_DISABLED = "Scene is disabled."
    const val REASON_NOT_CONFIGURED = SMART_HOME_NOT_CONFIGURED

    /**
     * Decide what may run. [userConfirmed] is the user's confirmation for
     * THIS run (a tap on "Run scene" after seeing the step list, or an
     * explicit voice yes). Smart-home steps are blocked either way.
     */
    fun plan(scene: SmartScene, userConfirmed: Boolean): ScenePlan {
        if (!scene.enabled) {
            return ScenePlan(
                executable = emptyList(),
                blocked = scene.steps.map { BlockedStep(it, REASON_DISABLED) },
            )
        }
        val executable = mutableListOf<SceneStep>()
        val blocked = mutableListOf<BlockedStep>()
        for (step in scene.steps) {
            when {
                step.stepKind == SceneStepKind.SMART_HOME ->
                    blocked += BlockedStep(step, REASON_NOT_CONFIGURED)
                step.isConsequential && !userConfirmed ->
                    blocked += BlockedStep(step, REASON_CONSEQUENTIAL)
                step.isPhysical && scene.requireConfirmation && !userConfirmed ->
                    blocked += BlockedStep(step, REASON_CONFIRMATION)
                else -> executable += step
            }
        }
        return ScenePlan(executable, blocked)
    }

    /** Validate a scene the user is about to save; empty = valid. */
    fun validate(scene: SmartScene): List<String> = buildList {
        if (scene.name.isBlank()) add("Scene needs a name.")
        if (scene.steps.isEmpty()) add("Scene has no steps.")
        if (scene.steps.size > MAX_STEPS) add("Scene has more than $MAX_STEPS steps.")
        scene.steps.forEach { step ->
            when (step.stepKind) {
                SceneStepKind.OPEN_APP ->
                    if (step.value.isBlank()) add("An \"open app\" step needs an app name.")
                SceneStepKind.RUN_COMMAND ->
                    if (step.value.isBlank()) add("A command step needs command text.")
                else -> Unit
            }
        }
    }

    /**
     * Starter scenes the user can adopt and edit. Phone actions only — no
     * template pretends to control a home device.
     */
    fun templates(nowEpochMs: Long): List<SmartScene> = listOf(
        SmartScene(
            id = "template:movie",
            name = "Movie time",
            steps = listOf(
                SceneStep(SceneStepKind.DND_ON.name),
                SceneStep(SceneStepKind.BRIGHTNESS_LOW.name),
                SceneStep(SceneStepKind.VOLUME_UP.name),
            ),
            createdAtEpochMs = nowEpochMs,
        ),
        SmartScene(
            id = "template:morning",
            name = "Morning",
            steps = listOf(
                SceneStep(SceneStepKind.DND_OFF.name),
                SceneStep(SceneStepKind.BRIGHTNESS_HIGH.name),
                SceneStep(SceneStepKind.VOLUME_UP.name),
            ),
            createdAtEpochMs = nowEpochMs,
        ),
        SmartScene(
            id = "template:night",
            name = "Night",
            steps = listOf(
                SceneStep(SceneStepKind.DND_ON.name),
                SceneStep(SceneStepKind.BRIGHTNESS_LOW.name),
                SceneStep(SceneStepKind.VOLUME_MUTE.name),
                SceneStep(SceneStepKind.TORCH_OFF.name),
            ),
            createdAtEpochMs = nowEpochMs,
        ),
    )
}
