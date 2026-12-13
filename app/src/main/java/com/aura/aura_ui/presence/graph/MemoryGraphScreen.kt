package com.aura.aura_ui.presence.graph

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.agent.memory.EncryptedMemoryService
import com.aura.aura_ui.agent.memory.memoryStore
import com.aura.aura_ui.collective.RelationOrigin
import com.aura.aura_ui.ecosystem.EcosystemStore
import com.aura.aura_ui.presentation.components.AuraScreenScaffold
import java.text.DateFormat
import java.util.Date
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Iris v18 — Memory Graph. Your real memories, reminders and Knowledge Hub
 * documents as a network: tap a node for its detail, pinch to zoom, drag to
 * pan, search to filter. Green = confirmed by you (pinned/added/imported,
 * or a link you created); violet dashed = saved or linked by Iris, not
 * confirmed by you. No record, no node — an empty store shows an honest
 * empty state instead of decoration.
 */
private val ConfirmedColor = Color(0xFF2FD68F)
private val InferredColor = Color(0xFFA78BFA)
private val GraphBg = Color(0xFF0B1020)

@Composable
fun MemoryGraphScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var graph by remember { mutableStateOf<MemoryGraph?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val result = runCatching {
            withContext(Dispatchers.IO) {
                val memory = EncryptedMemoryService(memoryStore(context))
                EcosystemStore.hydrate(context)
                MemoryGraphMapper.build(
                    memories = memory.allEntries(),
                    commitments = memory.allCommitments(),
                    documents = EcosystemStore.documents.value,
                    links = EcosystemStore.links.value,
                )
            }
        }
        result.onSuccess { graph = it }
            .onFailure { loadError = it.message ?: "Memory store could not be read." }
    }

    AuraScreenScaffold(
        title = "Memory Graph",
        subtitle = "Your memories and how they connect",
        onBack = onBack,
        scrollable = false,
    ) {
        val full = graph
        when {
            loadError != null -> EmptyNote(
                title = "Memory could not be read",
                body = "$loadError Nothing is shown rather than guessing.",
            )
            full == null -> EmptyNote(
                title = "Loading your memories…",
                body = "Reading the encrypted on-device store.",
            )
            full.isEmpty -> EmptyNote(
                title = "No memories yet",
                body = "When Iris saves a memory, you add one in Settings → Memory, " +
                    "or you import a document into the Knowledge Hub, it will appear " +
                    "here as a node. Nothing is drawn until it is real.",
            )
            else -> {
                val visible = remember(full, query) { MemoryGraphMapper.search(full, query) }
                val placed = remember(visible) { MemoryGraphLayout.place(visible) }
                val selected = visible.node(selectedId ?: "")

                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Search memories") },
                    placeholder = { Text("Try a word, or a kind like Document") },
                )
                Spacer(Modifier.height(8.dp))
                LegendRow(
                    total = full.nodes.size,
                    shown = visible.nodes.size,
                    confirmed = full.nodes.count { it.origin == RelationOrigin.USER_CONFIRMED },
                )
                Spacer(Modifier.height(8.dp))

                if (visible.isEmpty) {
                    EmptyNote(
                        title = "Nothing matches “$query”",
                        body = "No memory, reminder or document contains that. " +
                            "Clear the search to see the whole graph.",
                    )
                } else {
                    GraphCanvas(
                        graph = visible,
                        placed = placed,
                        selectedId = selectedId,
                        onSelect = { selectedId = it },
                        modifier = Modifier.fillMaxWidth().weight(1f),
                    )
                }

                if (selected != null) {
                    Spacer(Modifier.height(8.dp))
                    NodeDetailCard(
                        graph = visible,
                        node = selected,
                        onSelectNeighbor = { selectedId = it },
                        onClose = { selectedId = null },
                    )
                } else if (!visible.isEmpty) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Tap a node for detail. Pinch to zoom, drag to move. " +
                            "Dashed violet lines are Iris's own links (same subject or " +
                            "shared words) — not confirmed by you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendRow(total: Int, shown: Int, confirmed: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LegendDot(ConfirmedColor, "Confirmed by you")
        LegendDot(InferredColor, "Saved/linked by Iris")
        Spacer(Modifier.weight(1f))
        Text(
            if (shown == total) "$total nodes · $confirmed confirmed"
            else "$shown of $total nodes",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.size(5.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun EmptyNote(title: String, body: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GraphCanvas(
    graph: MemoryGraph,
    placed: List<PlacedNode>,
    selectedId: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    fun basePoint(p: PlacedNode, size: IntSize): Offset {
        val side = min(size.width, size.height) * 0.96f
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        return Offset(left + p.x * side, top + p.y * side)
    }

    fun toScreen(p: PlacedNode, size: IntSize): Offset {
        val centre = Offset(size.width / 2f, size.height / 2f)
        val base = basePoint(p, size)
        return centre + offset + (base - centre) * scale
    }

    Box(
        modifier = modifier
            .background(GraphBg, RoundedCornerShape(18.dp))
            .border(1.dp, Color(0xFF26304D), RoundedCornerShape(18.dp)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(placed, scale, offset) {
                    detectTapGestures { tap ->
                        if (canvasSize == IntSize.Zero) return@detectTapGestures
                        val centre = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
                        val side = min(canvasSize.width, canvasSize.height) * 0.96f
                        val left = (canvasSize.width - side) / 2f
                        val top = (canvasSize.height - side) / 2f
                        val unscaled = centre + (tap - centre - offset) / scale
                        val nx = (unscaled.x - left) / side
                        val ny = (unscaled.y - top) / side
                        val hit = MemoryGraphLayout.hitTest(
                            placed, nx, ny, maxDistance = 0.055f / scale.coerceAtLeast(0.5f),
                        )
                        onSelect(hit?.node?.id)
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(0.55f, 4.5f)
                        offset += pan
                    }
                },
        ) {
            val size = IntSize(size.width.toInt(), size.height.toInt())
            if (size.width == 0 || size.height == 0) return@Canvas
            val points = placed.associate { it.node.id to toScreen(it, size) }
            val neighbourIds = selectedId?.let { graph.neighborsOf(it).map { n -> n.id }.toSet() }
                ?: emptySet()

            // Edges first, under the nodes. Confirmed = solid green,
            // inferred = dashed violet. Unrelated edges dim when a node
            // is selected so its connections stand out.
            graph.edges.forEach { edge ->
                val a = points[edge.fromId] ?: return@forEach
                val b = points[edge.toId] ?: return@forEach
                val touchesSelection = selectedId == null ||
                    edge.fromId == selectedId || edge.toId == selectedId
                val confirmed = edge.origin == RelationOrigin.USER_CONFIRMED
                drawLine(
                    color = (if (confirmed) ConfirmedColor else InferredColor)
                        .copy(alpha = if (touchesSelection) 0.75f else 0.14f),
                    start = a,
                    end = b,
                    strokeWidth = if (touchesSelection && selectedId != null) 2.4f else 1.4f,
                    pathEffect = if (confirmed) null
                    else PathEffect.dashPathEffect(floatArrayOf(7f, 7f)),
                )
            }

            val labelPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textSize = 11.sp.toPx()
                textAlign = android.graphics.Paint.Align.CENTER
            }
            placed.forEach { p ->
                val centre = points.getValue(p.node.id)
                val isSelected = p.node.id == selectedId
                val isNeighbour = p.node.id in neighbourIds
                val dimmed = selectedId != null && !isSelected && !isNeighbour
                val colour = if (p.node.origin == RelationOrigin.USER_CONFIRMED) {
                    ConfirmedColor
                } else {
                    InferredColor
                }.copy(alpha = if (dimmed) 0.35f else 1f)
                val radius = (if (p.node.pinned) 13f else 10f) *
                    if (isSelected) 1.45f else 1f
                // Soft glow, then the node. Documents are rounded squares so
                // kind reads at a glance; memories and reminders are circles.
                drawCircle(colour.copy(alpha = colour.alpha * 0.22f), radius * 2.1f, centre)
                if (p.node.kind == GraphNodeKind.DOCUMENT) {
                    drawRoundRect(
                        color = colour,
                        topLeft = Offset(centre.x - radius, centre.y - radius),
                        size = Size(radius * 2, radius * 2),
                        cornerRadius = CornerRadius(radius * 0.45f),
                    )
                } else {
                    drawCircle(colour, radius, centre)
                }
                if (p.node.pinned) {
                    drawCircle(Color.White, radius * 0.34f, centre)
                }
                if (isSelected) {
                    drawCircle(
                        Color.White, radius + 5f, centre,
                        style = Stroke(width = 2f),
                    )
                }
                val showLabel = isSelected || isNeighbour || p.node.pinned ||
                    (scale >= 1.15f && !dimmed)
                if (showLabel) {
                    labelPaint.color = android.graphics.Color.argb(
                        if (dimmed) 110 else 235, 232, 238, 255,
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        p.node.label, centre.x, centre.y + radius + 15f, labelPaint,
                    )
                }
            }
        }
        if (scale != 1f || offset != Offset.Zero) {
            TextButton(
                onClick = { scale = 1f; offset = Offset.Zero },
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
            ) { Text("Reset view", color = Color(0xFFB9C8FF)) }
        }
    }
}

@Composable
private fun NodeDetailCard(
    graph: MemoryGraph,
    node: MemoryGraphNode,
    onSelectNeighbor: (String) -> Unit,
    onClose: () -> Unit,
) {
    val confirmed = node.origin == RelationOrigin.USER_CONFIRMED
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(11.dp).background(
                    if (confirmed) ConfirmedColor else InferredColor, CircleShape,
                ),
            )
            Spacer(Modifier.size(7.dp))
            Text(
                node.kind.label + " · " +
                    if (confirmed) "Confirmed by you" else "Saved by Iris, not confirmed by you",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        Text(node.detail, style = MaterialTheme.typography.bodyMedium)
        val meta = buildList {
            addAll(node.meta)
            if (node.createdAtMs > 0) {
                add(
                    (if (node.kind == GraphNodeKind.REMINDER) "Due " else "Saved ") +
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(node.createdAtMs)),
                )
            }
        }
        if (meta.isNotEmpty()) {
            Text(
                meta.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val connections = graph.edgesOf(node.id)
        if (connections.isEmpty()) {
            Text(
                "No connections yet — nothing else shares its subject or words, " +
                    "and you have not linked it to anything.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                "Connections (${connections.size})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
            connections.forEach { edge ->
                val otherId = if (edge.fromId == node.id) edge.toId else edge.fromId
                val other = graph.node(otherId) ?: return@forEach
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectNeighbor(otherId) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(8.dp).background(
                            if (edge.origin == RelationOrigin.USER_CONFIRMED) {
                                ConfirmedColor
                            } else {
                                InferredColor
                            },
                            CircleShape,
                        ),
                    )
                    Spacer(Modifier.size(7.dp))
                    Column {
                        Text(other.label, style = MaterialTheme.typography.bodySmall)
                        Text(
                            edge.label + if (edge.origin == RelationOrigin.USER_CONFIRMED) {
                                ""
                            } else {
                                " (Iris's link, not confirmed)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
