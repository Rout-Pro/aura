package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Science
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassIconWell
import com.aura.aura_ui.presentation.components.LiquidGlass
import androidx.compose.material3.Icon

// ============================================================================
// STUDIOS (AURA 8.0) — simple list/detail screens for Reasoning, Simulation
// and Creation. Each screen is self-contained: tapping a row opens its
// detail inside the same screen (local state), while every action that
// needs real data leaves through a callback. Generated projects are
// labelled PROTOTYPE until the coordinator says a real build exists —
// generated files are never presented as a finished app.
// ============================================================================

// ── Reasoning Studio ────────────────────────────────────────────────────────

@Composable
fun ReasoningStudioScreen(
    sessions: List<ReasoningSessionItem> = emptyList(),
    onBack: () -> Unit = {},
    onNewSession: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = sessions.firstOrNull { it.id == selectedId }

    AuraScreenScaffold(
        title = "Reasoning Studio",
        subtitle = "Workspace — asal reasoning chat mein hota hai, yahan saved sessions dikhte hain.",
        onBack = onBack,
        modifier = modifier,
    ) {
        if (selected != null) {
            AmbientSection("Session") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassIconWell(icon = Icons.Outlined.Psychology)
                        Spacer(Modifier.size(13.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            AmbientTitle(selected.title)
                            AmbientBody(selected.timeLabel, dim = true)
                        }
                        selected.stateLabel?.let {
                            Spacer(Modifier.size(10.dp))
                            AmbientStatusPill(it.uppercase(), AmbientTone.NEUTRAL)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    AmbientBody(selected.summary)
                    selected.detail?.let { detail ->
                        Spacer(Modifier.height(12.dp))
                        AmbientBody(detail)
                    }
                    Spacer(Modifier.height(14.dp))
                    GlassActionButton(
                        text = "Back to sessions",
                        onClick = { selectedId = null },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        } else {
            AmbientSection("Sessions") {
                Column {
                    if (sessions.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Psychology,
                            title = "No reasoning sessions saved here",
                            message = "This workspace only lists saved sessions. " +
                                "Start below opens chat, where the real reasoning happens.",
                        )
                    } else {
                        sessions.forEachIndexed { index, session ->
                            if (index > 0) AmbientRowDivider()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedId = session.id },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlassIconWell(icon = Icons.Outlined.Psychology)
                                    Spacer(Modifier.size(13.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        AmbientTitle(session.title)
                                        AmbientBody(session.summary, dim = true)
                                        AmbientBody(session.timeLabel, dim = true)
                                    }
                                    Spacer(Modifier.size(10.dp))
                                    Icon(
                                        Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = null,
                                        tint = LiquidGlass.InkDim,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            AmbientSection("New") {
                GlassActionButton(
                    text = "Start in chat",
                    onClick = onNewSession,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

// ── Simulation Studio ───────────────────────────────────────────────────────

@Composable
fun SimulationStudioScreen(
    simulations: List<SimulationItem> = emptyList(),
    onBack: () -> Unit = {},
    onNewSimulation: () -> Unit = {},
    onChooseScenario: (simulationId: String, scenarioId: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = simulations.firstOrNull { it.id == selectedId }

    AuraScreenScaffold(
        title = "Simulation Studio",
        subtitle = "Workspace — simulations labelled estimates hain, asal kaam chat mein hota hai.",
        onBack = onBack,
        modifier = modifier,
    ) {
        if (selected != null) {
            AmbientSection("Simulation") {
                Column {
                    AmbientTitle(selected.title)
                    Spacer(Modifier.height(4.dp))
                    AmbientBody(selected.summary)
                    Spacer(Modifier.height(4.dp))
                    AmbientBody(selected.timeLabel, dim = true)
                    Spacer(Modifier.height(14.dp))
                    GlassActionButton(
                        text = "Back to simulations",
                        onClick = { selectedId = null },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            AmbientSection("Compare Scenarios") {
                Column {
                    if (selected.scenarios.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Science,
                            title = "No scenarios yet",
                            message = "Scenarios for this simulation will appear " +
                                "here side by side for comparison.",
                        )
                    } else {
                        selected.scenarios.forEachIndexed { index, scenario ->
                            if (index > 0) AmbientRowDivider()
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    AmbientTitle(scenario.name, modifier = Modifier.weight(1f))
                                    if (scenario.recommended) {
                                        Spacer(Modifier.size(10.dp))
                                        AmbientStatusPill("RECOMMENDED", AmbientTone.POSITIVE)
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                AmbientBody(scenario.summary)
                                if (scenario.metrics.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    scenario.metrics.forEach { (label, value) ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            AmbientBody(
                                                label,
                                                dim = true,
                                                modifier = Modifier.weight(1f),
                                            )
                                            AmbientBody(value)
                                        }
                                        Spacer(Modifier.height(4.dp))
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                GlassActionButton(
                                    text = "Choose this scenario (saved choice only)",
                                    onClick = { onChooseScenario(selected.id, scenario.id) },
                                    primary = scenario.recommended,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            AmbientSection("Simulations") {
                Column {
                    if (simulations.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Science,
                            title = "No simulations yet",
                            message = "Run a simulation to compare outcomes " +
                                "before deciding. Results will be saved here.",
                        )
                    } else {
                        simulations.forEachIndexed { index, simulation ->
                            if (index > 0) AmbientRowDivider()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedId = simulation.id },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlassIconWell(icon = Icons.Outlined.Science)
                                    Spacer(Modifier.size(13.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        AmbientTitle(simulation.title)
                                        AmbientBody(simulation.summary, dim = true)
                                        AmbientBody(
                                            "${simulation.scenarios.size} scenario(s) · " +
                                                simulation.timeLabel,
                                            dim = true,
                                        )
                                    }
                                    Spacer(Modifier.size(10.dp))
                                    Icon(
                                        Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = null,
                                        tint = LiquidGlass.InkDim,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            AmbientSection("New") {
                GlassActionButton(
                    text = "Start in chat (labelled estimate)",
                    onClick = onNewSimulation,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

// ── Creation Studio ─────────────────────────────────────────────────────────

@Composable
fun CreationStudioScreen(
    projects: List<CreationProjectItem> = emptyList(),
    onBack: () -> Unit = {},
    onNewProject: () -> Unit = {},
    onOpenFile: (projectId: String, fileId: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier,
) {
    var selectedId by remember { mutableStateOf<String?>(null) }
    val selected = projects.firstOrNull { it.id == selectedId }

    AuraScreenScaffold(
        title = "Creation Studio",
        subtitle = "Workspace — projects prototype hote hain jab tak build na ho; asal creation chat/Creator Studio mein hota hai.",
        onBack = onBack,
        modifier = modifier,
    ) {
        if (selected != null) {
            AmbientSection("Project") {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        GlassIconWell(icon = Icons.Outlined.Folder)
                        Spacer(Modifier.size(13.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            AmbientTitle(selected.name)
                            AmbientBody(selected.timeLabel, dim = true)
                        }
                        Spacer(Modifier.size(10.dp))
                        if (selected.isPrototype) {
                            AmbientStatusPill("PROTOTYPE", AmbientTone.WARNING)
                        } else {
                            AmbientStatusPill("BUILT", AmbientTone.POSITIVE)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    AmbientBody(selected.summary)
                    if (selected.isPrototype) {
                        Spacer(Modifier.height(8.dp))
                        AmbientBody(
                            "Prototype — build needs a computer/GitHub. These " +
                                "are generated source files, not a finished or " +
                                "installable app yet.",
                            dim = true,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    GlassActionButton(
                        text = "Back to projects",
                        onClick = { selectedId = null },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            AmbientSection("Generated Files") {
                Column {
                    if (selected.files.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Description,
                            title = "No files generated yet",
                            message = "Files AURA generates for this project " +
                                "will be listed here.",
                        )
                    } else {
                        selected.files.forEachIndexed { index, file ->
                            if (index > 0) AmbientRowDivider()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenFile(selected.id, file.id) },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlassIconWell(icon = Icons.Outlined.Description)
                                    Spacer(Modifier.size(13.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        AmbientTitle(file.path)
                                        val meta = listOfNotNull(file.detail, file.sizeLabel)
                                            .joinToString(" · ")
                                        if (meta.isNotEmpty()) AmbientBody(meta, dim = true)
                                    }
                                    Spacer(Modifier.size(10.dp))
                                    Icon(
                                        Icons.AutoMirrored.Outlined.ArrowForward,
                                        contentDescription = null,
                                        tint = LiquidGlass.InkDim,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else {
            AmbientSection("Projects") {
                Column {
                    if (projects.isEmpty()) {
                        AmbientEmptyState(
                            icon = Icons.Outlined.Build,
                            title = "No projects yet",
                            message = "Ask AURA to create something and the " +
                                "generated project will appear here.",
                        )
                    } else {
                        projects.forEachIndexed { index, project ->
                            if (index > 0) AmbientRowDivider()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedId = project.id },
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    GlassIconWell(icon = Icons.Outlined.Folder)
                                    Spacer(Modifier.size(13.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        AmbientTitle(project.name)
                                        AmbientBody(project.summary, dim = true)
                                        AmbientBody(
                                            "${project.files.size} file(s) · " +
                                                project.timeLabel,
                                            dim = true,
                                        )
                                    }
                                    Spacer(Modifier.size(10.dp))
                                    if (project.isPrototype) {
                                        AmbientStatusPill("PROTOTYPE", AmbientTone.WARNING)
                                    } else {
                                        AmbientStatusPill("BUILT", AmbientTone.POSITIVE)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            AmbientSection("New") {
                Column {
                    AmbientBody(
                        "New creations start as prototypes: AURA generates the " +
                            "project files here, and building an installable app " +
                            "needs a computer/GitHub.",
                        dim = true,
                    )
                    Spacer(Modifier.height(12.dp))
                    GlassActionButton(
                        text = "Create in chat",
                        onClick = onNewProject,
                        primary = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun ReasoningStudioPreview() {
    ReasoningStudioScreen()
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun SimulationStudioPreview() {
    SimulationStudioScreen()
}

@Preview(showBackground = true, backgroundColor = 0xFF050507)
@Composable
private fun CreationStudioPreview() {
    CreationStudioScreen()
}
