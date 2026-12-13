package com.aura.aura_ui.homecontrol

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.ambient.AmbientStore
import com.aura.aura_ui.ambient.EnvironmentScenes
import com.aura.aura_ui.ambient.SceneRunner
import com.aura.aura_ui.ambient.SmartScene
import com.aura.aura_ui.ecosystem.EcoBody
import com.aura.aura_ui.ecosystem.EcoButton
import com.aura.aura_ui.ecosystem.EcoCard
import com.aura.aura_ui.ecosystem.EcoConfirmDialog
import com.aura.aura_ui.ecosystem.EcoPrimaryButton
import com.aura.aura_ui.ecosystem.EcoScreen
import com.aura.aura_ui.ecosystem.EcoSectionLabel
import com.aura.aura_ui.ecosystem.EcoStatusPill
import com.aura.aura_ui.ecosystem.EcoTitle
import com.aura.aura_ui.presentation.components.LiquidGlass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Home Control (Iris v18) — smart home, honestly split:
 *  - This phone's real controls (live OS state) and scenes (existing
 *    SceneRunner, confirmation before physical steps, honest report).
 *  - House hardware: NOT CONFIGURED, with what a real connection would
 *    take. No fake devices, ever.
 */
@Composable
fun HomeControlScreen(onBack: () -> Unit, onRunWithAgent: ((String) -> Unit)? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var refreshKey by remember { mutableIntStateOf(0) }
    val controls by produceState<List<PhoneHome.PhoneControl>>(emptyList(), refreshKey) {
        value = withContext(Dispatchers.IO) {
            PhoneHome.controls(PhoneHomeReader.facts(context))
        }
    }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { AmbientStore.hydrate(context) }
    }
    val savedScenes by AmbientStore.scenes.collectAsStateWithLifecycle()
    val templates = remember { EnvironmentScenes.templates(System.currentTimeMillis()) }
    var confirmScene by remember { mutableStateOf<SmartScene?>(null) }
    var runMessage by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }

    fun runScene(scene: SmartScene) {
        running = true
        runMessage = ""
        scope.launch {
            try {
                val report = SceneRunner.run(
                    context = context,
                    scene = scene,
                    userConfirmed = true,
                    onRunWithAgent = onRunWithAgent,
                )
                runMessage = report.summary + report.results
                    .filter { !it.ok }
                    .joinToString("") { "\n• ${it.step.displayLabel}: ${it.message}" }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                runMessage = "Scene failed: ${t.message ?: "unknown error"}"
            } finally {
                running = false
                refreshKey++
            }
        }
    }

    EcoScreen(
        title = "Home Control",
        subtitle = "Phone controls and scenes that really work. House devices: not connected.",
        onBack = onBack,
    ) {
        item { EcoSectionLabel("This phone") }
        item {
            EcoCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (controls.isEmpty()) {
                        EcoBody("Reading this phone's real state…", dim = true)
                    }
                    controls.forEach { control ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                EcoTitle(control.label)
                                EcoBody(control.detail, dim = true)
                            }
                            Spacer(Modifier.width(10.dp))
                            EcoStatusPill(
                                label = control.stateLabel.uppercase(),
                                ready = control.controllable,
                            )
                        }
                    }
                    EcoButton("Refresh state") { refreshKey++ }
                }
            }
        }

        item { EcoSectionLabel("Scenes") }
        if (runMessage.isNotBlank()) {
            item {
                EcoCard { EcoBody(runMessage) }
            }
        }
        val scenes = savedScenes.ifEmpty { templates }
        item {
            EcoCard {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    EcoBody(
                        if (savedScenes.isEmpty()) {
                            "Ready-made scenes from your phone's own controls. " +
                                "Iris asks before any physical change (torch, " +
                                "Do Not Disturb, volume, brightness)."
                        } else {
                            "Your saved scenes. Iris asks before any physical change."
                        },
                        dim = true,
                    )
                    scenes.forEach { scene ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                EcoTitle(scene.name, modifier = Modifier.weight(1f))
                                if (scene.hasSmartHomeSteps) {
                                    EcoStatusPill("HAS SMART-HOME STEP", ready = false)
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            EcoBody(
                                scene.steps.joinToString(" · ") { it.displayLabel },
                                dim = true,
                            )
                            Spacer(Modifier.height(8.dp))
                            EcoPrimaryButton(
                                text = if (running) "Running…" else "Run \"${scene.name}\"",
                                enabled = !running,
                            ) {
                                // Physical/consequential steps always confirm
                                // with the step list visible first.
                                if (scene.requireConfirmation &&
                                    (scene.hasPhysicalSteps || scene.hasSmartHomeSteps)
                                ) {
                                    confirmScene = scene
                                } else {
                                    runScene(scene)
                                }
                            }
                        }
                    }
                }
            }
        }

        item { EcoSectionLabel("House devices") }
        item {
            EcoCard {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Home,
                            contentDescription = null,
                            tint = LiquidGlass.Ink,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        EcoTitle("Smart home", modifier = Modifier.weight(1f))
                        EcoStatusPill("NOT CONFIGURED", ready = false)
                    }
                    Spacer(Modifier.height(8.dp))
                    EcoBody(PhoneHome.NOT_CONFIGURED_LABEL)
                    Spacer(Modifier.height(8.dp))
                    PhoneHome.NOT_CONFIGURED_DEVICES.forEach { device ->
                        EcoBody("• $device — not connected", dim = true)
                    }
                    Spacer(Modifier.height(10.dp))
                    EcoTitle("How a real connection would work")
                    Spacer(Modifier.height(6.dp))
                    PhoneHome.CONNECTION_ROUTES.forEach { route ->
                        EcoBody("• $route", dim = true)
                        Spacer(Modifier.height(6.dp))
                    }
                    EcoBody(
                        "Tell Iris which hub you have (for example Home Assistant) " +
                            "and she will plan the safe local connection with you — " +
                            "no device is added behind your back.",
                    )
                }
            }
        }
    }

    confirmScene?.let { scene ->
        EcoConfirmDialog(
            title = "Run \"${scene.name}\"?",
            message = buildString {
                append("Steps: ")
                append(scene.steps.joinToString(" · ") { it.displayLabel })
                append('.')
                if (scene.hasSmartHomeSteps) {
                    append("\n\n")
                    append(PhoneHome.NOT_CONFIGURED_LABEL)
                    append(" Those steps will be reported as blocked, not done.")
                }
            },
            confirmText = "Run scene",
            onConfirm = {
                confirmScene = null
                runScene(scene)
            },
            onDismiss = { confirmScene = null },
        )
    }
}
