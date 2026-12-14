package com.aura.aura_ui.presentation.screens.home

import android.content.Context
import android.content.Intent
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.components.rememberReducedMotion
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.ui.theme.CapsuleScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

// ============================================================================
// APP FLOW STRIP (v18) — the flowing row of the user's own apps, back on
// Home at the user's request ("pehle jis tarah apps flow ho rahe the").
//
// The old curved marquee was removed for lag, so this one is built to cost
// almost nothing per frame:
//  - Icons are rasterised once per process (cache below), off the main
//    thread, at the exact display size. A Home return paints complete on
//    the first frame.
//  - The list is tiled and translated as ONE layer: the offset
//    Animatable is read only inside graphicsLayer, so a frame invalidates
//    that layer's transform — no recomposition, no relayout, no redraw of
//    the tiles themselves. The row uses requiredWidth (v22): a plain
//    width() wider than the strip was coerced down to the strip's width
//    by the parent constraints, so the layer's recorded bounds ended at
//    the viewport edge and the tail of the loop drew as an empty gap
//    before the strip restarted. Tiling also guarantees one period is
//    never narrower than the viewport, however few apps there are.
//  - The clock only advances while the strip is actually on screen
//    (position checked in onGloballyPositioned into a plain field, never
//    snapshot state), the activity is RESUMED, and no finger is down
//    (touch pauses the flow so a moving icon can be tapped calmly).
//  - Reduced motion: no clock at all — a still, manually scrollable row.
//  - Fewer than [FLOW_MIN_ANIMATED] apps: a still centred row, no dupes.
//
// Tap opens the app directly (launch intent); if Android has no launch
// intent for it, the tap falls back to the seeded voice command so it is
// never a dead button.
// ============================================================================

/** One launchable app in the flow: launcher label + package. */
internal data class FlowApp(val label: String, val packageName: String)

/** Apps the user reaches for first float to the front of the flow. */
internal val FLOW_PRIORITY = listOf(
    "whatsapp", "youtube", "instagram", "telegram", "chrome", "camera",
    "photos", "maps", "gmail", "spotify", "facebook", "chatgpt", "gemini",
    "claude", "netflix", "prime video", "flipkart", "amazon", "phonepe",
    "google pay", "paytm", "play store", "clock", "calendar", "files",
    "settings",
)

/** Below this many apps the strip is still — a short flow looks broken. */
internal const val FLOW_MIN_ANIMATED = 6

/** Cap: a longer period only costs memory; 18 apps already feel endless. */
internal const val FLOW_MAX_APPS = 18

/**
 * Pure selection: drop Iris itself, blanks and duplicate packages, put the
 * priority apps first (in priority order), the rest alphabetical, cap.
 */
internal fun selectFlowApps(
    apps: List<FlowApp>,
    ownPackage: String,
    cap: Int = FLOW_MAX_APPS,
): List<FlowApp> {
    fun priorityOf(label: String): Int {
        val lower = label.lowercase()
        val index = FLOW_PRIORITY.indexOfFirst { key ->
            lower == key || lower.startsWith("$key ")
        }
        return if (index >= 0) index else FLOW_PRIORITY.size
    }
    return apps
        .filter { it.packageName.isNotBlank() && it.packageName != ownPackage }
        .filter { it.label.isNotBlank() }
        .distinctBy { it.packageName }
        .sortedWith(
            compareBy<FlowApp> { priorityOf(it.label) }
                .thenBy { it.label.lowercase() },
        )
        .take(cap.coerceAtLeast(0))
}

/** One full loop of the flow, in px: [count] items at [pitchPx] each. */
internal fun flowPeriodPx(count: Int, pitchPx: Float): Float =
    if (count <= 0 || pitchPx <= 0f) 0f else count * pitchPx

/**
 * Advance the flow offset by [dtSeconds] at [speedPxPerSecond], wrapping
 * inside [periodPx]. dt is clamped so a dropped frame / resume hitch can
 * never teleport the strip; a non-positive period means "do not move".
 */
internal fun flowAdvance(
    currentPx: Float,
    dtSeconds: Float,
    speedPxPerSecond: Float,
    periodPx: Float,
): Float {
    if (periodPx <= 0f || speedPxPerSecond <= 0f) return 0f
    val dt = dtSeconds.coerceIn(0f, 0.1f)
    var next = currentPx + speedPxPerSecond * dt
    if (next >= periodPx) next -= periodPx * (next / periodPx).toInt().coerceAtLeast(1)
    return next.coerceIn(0f, periodPx)
}

/**
 * How many times the app list repeats inside ONE loop period so the
 * period is never narrower than the viewport: with a period shorter
 * than the strip, the wrap point would show empty space no matter how
 * many copies follow. At least 1; a degenerate period/viewport is 1.
 */
internal fun flowTileRepeats(count: Int, pitchPx: Float, viewportPx: Float): Int {
    val period = flowPeriodPx(count, pitchPx)
    if (period <= 0f || viewportPx <= 0f) return 1
    return ceil(viewportPx / period).toInt().coerceAtLeast(1)
}

/**
 * How many period copies to lay out side by side so the strip stays
 * covered at every offset in [0, period): the copies must span the
 * viewport plus one full period of travel. Two when the period already
 * covers the viewport (the common case), more only for a short period.
 */
internal fun flowCopiesNeeded(periodPx: Float, viewportPx: Float): Int {
    if (periodPx <= 0f) return 1
    if (viewportPx <= 0f) return 2
    return ceil((viewportPx + periodPx) / periodPx).toInt().coerceAtLeast(2)
}

/** Process-level icon cache. */
private object FlowIconCache {
    private val icons = ConcurrentHashMap<String, ImageBitmap>()
    fun icon(packageName: String, iconPx: Int): ImageBitmap? = icons["$packageName@$iconPx"]
    fun put(packageName: String, iconPx: Int, icon: ImageBitmap) {
        icons["$packageName@$iconPx"] = icon
    }
}

private data class FlowData(
    val apps: List<FlowApp>,
    val icons: Map<String, ImageBitmap>,
    val loaded: Boolean,
)

/** Launcher apps + icons, off the main thread; cached icons skip the PM. */
private suspend fun loadFlowData(context: Context, iconPx: Int): FlowData =
    withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val found = runCatching {
            pm.queryIntentActivities(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                0,
            ).map { ri ->
                FlowApp(
                    label = ri.loadLabel(pm).toString(),
                    packageName = ri.activityInfo.packageName,
                )
            }
        }.getOrDefault(emptyList())
        val apps = selectFlowApps(found, context.packageName)
        val icons = buildMap {
            for (app in apps) {
                val icon = FlowIconCache.icon(app.packageName, iconPx)
                    ?: runCatching {
                        pm.getApplicationIcon(app.packageName)
                            .toBitmap(iconPx, iconPx).asImageBitmap()
                    }.getOrNull()?.also { FlowIconCache.put(app.packageName, iconPx, it) }
                if (icon != null) put(app.packageName, icon)
            }
        }
        FlowData(apps = apps, icons = icons, loaded = true)
    }

/** Plain (non-snapshot) flags the frame loop reads — writing them never recomposes. */
private class FlowFlags {
    @Volatile var onScreen: Boolean = true
    @Volatile var touching: Boolean = false
}

private val FlowTileSize = 54.dp
private val FlowIconSize = 42.dp
private val FlowPitch = 68.dp
private val FlowStripHeight = 86.dp

/** Gentle drift: about one app every 2.6 seconds. */
private const val FLOW_SPEED_DP_PER_SECOND = 26f

@Composable
fun AppFlowStrip(
    cs: CapsuleScheme,
    onFallbackCommand: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = rememberHapticFeedback()
    val reducedMotion = rememberReducedMotion()
    val iconPx = with(density) { FlowIconSize.roundToPx() }

    val data by produceState(
        initialValue = FlowData(emptyList(), emptyMap(), loaded = false),
        context, iconPx,
    ) {
        value = loadFlowData(context, iconPx)
    }

    // Loaded and genuinely empty (no launcher apps — should not happen on
    // a real phone): the Box below collapses to zero height rather than
    // leaving a dead band. No early return here: every hook below must run
    // unconditionally or the empty load would crash composition.
    val collapsed = data.loaded && data.apps.isEmpty()

    val flags = remember { FlowFlags() }
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val animated = !reducedMotion && data.apps.size >= FLOW_MIN_ANIMATED
    val pitchPx = with(density) { FlowPitch.toPx() }
    // Measured strip width: the tiling below needs it so one loop period
    // is never narrower than the viewport (the empty-gap bug, v22). It
    // is set once at first layout and only changes on rotation/resize.
    var viewportPx by remember { mutableFloatStateOf(0f) }
    val tileRepeats = if (animated) {
        flowTileRepeats(data.apps.size, pitchPx, viewportPx)
    } else {
        1
    }
    val periodItems = data.apps.size * tileRepeats
    val periodPx = if (animated) flowPeriodPx(periodItems, pitchPx) else 0f
    val copies = flowCopiesNeeded(periodPx, viewportPx)
    val offset = remember { Animatable(0f) }

    LaunchedEffect(animated, resumed, periodPx) {
        if (!animated || !resumed || periodPx <= 0f) return@LaunchedEffect
        val speedPx = with(density) { FLOW_SPEED_DP_PER_SECOND.dp.toPx() }
        var lastFrame = withFrameNanos { it }
        while (true) {
            val frame = withFrameNanos { it }
            val dt = (frame - lastFrame) / 1_000_000_000f
            lastFrame = frame
            if (flags.onScreen && !flags.touching) {
                offset.snapTo(flowAdvance(offset.value, dt, speedPx, periodPx))
            }
        }
    }

    val onAppTap: (FlowApp) -> Unit = { app ->
        haptic(AuraHapticType.LIGHT)
        val launch = runCatching {
            context.packageManager.getLaunchIntentForPackage(app.packageName)
        }.getOrNull()
        val opened = launch != null && runCatching {
            context.startActivity(
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            true
        }.getOrDefault(false)
        if (!opened) onFallbackCommand("Open ${app.label}")
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (collapsed) 0.dp else FlowStripHeight)
            .onSizeChanged { viewportPx = it.width.toFloat() }
            .clipToBounds()
            .onGloballyPositioned { coords ->
                val y = coords.positionInWindow().y
                // Walk to the root layout for the window height (no
                // findRootCoordinates in this Compose version).
                var root = coords
                while (true) {
                    root = root.parentLayoutCoordinates ?: break
                }
                val windowHeight = root.size.height
                flags.onScreen = y < windowHeight && y + coords.size.height > 0
            }
            .pointerInput(Unit) {
                // Observe only (Initial pass, never consume): a finger down
                // pauses the drift so the icon under it can be tapped.
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        flags.touching = event.changes.any { it.pressed }
                    }
                }
            },
    ) {
        when {
            collapsed -> Unit
            !data.loaded -> {
                // Reserve the exact height with quiet placeholder tiles so
                // Home never jumps when the real apps land.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    repeat(5) {
                        Box(
                            modifier = Modifier.size(FlowTileSize)
                                .liquidGlass(RoundedCornerShape(16.dp)),
                        )
                    }
                }
            }
            animated -> {
                Row(
                    modifier = Modifier
                        // requiredWidth, not width: width() is coerced to
                        // the strip's own width by the parent constraints,
                        // which clipped the layer's recorded bounds at the
                        // viewport edge — the tail of the loop rendered as
                        // an empty gap before restarting (v22 fix).
                        .requiredWidth(FlowPitch * (periodItems * copies))
                        .graphicsLayer { translationX = -offset.value },
                ) {
                    // Tiled copies: at every offset in [0, period) the
                    // copies span viewport + period, so the wrap is
                    // seamless — no empty gap, ever.
                    repeat(copies) {
                        repeat(tileRepeats) {
                            data.apps.forEach { app ->
                                FlowItem(
                                    cs = cs,
                                    app = app,
                                    icon = data.icons[app.packageName],
                                    onClick = { onAppTap(app) },
                                )
                            }
                        }
                    }
                }
                // Edge fades: icons melt into the canvas instead of being
                // guillotined at the strip's ends. Static gradients, and
                // the boxes take no touches.
                Box(
                    modifier = Modifier.align(Alignment.CenterStart)
                        .width(30.dp).height(FlowStripHeight)
                        .background(
                            Brush.horizontalGradient(
                                listOf(LiquidGlass.Bg.copy(alpha = 0.92f), Color.Transparent),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier.align(Alignment.CenterEnd)
                        .width(30.dp).height(FlowStripHeight)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, LiquidGlass.Bg.copy(alpha = 0.92f)),
                            ),
                        ),
                )
            }
            else -> {
                // Reduced motion / few apps: still row, swipeable if long.
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = if (data.apps.size < FLOW_MIN_ANIMATED) {
                        Arrangement.Center
                    } else {
                        Arrangement.Start
                    },
                ) {
                    data.apps.forEach { app ->
                        FlowItem(
                            cs = cs,
                            app = app,
                            icon = data.icons[app.packageName],
                            onClick = { onAppTap(app) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowItem(
    cs: CapsuleScheme,
    app: FlowApp,
    icon: ImageBitmap?,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .width(FlowPitch)
            .auraPressScale(interaction, pressedScale = 0.94f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = "Open ${app.label}"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(FlowTileSize)
                .liquidGlass(RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = null,
                    modifier = Modifier.size(FlowIconSize)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Text(
                    text = app.label.firstOrNull()?.uppercase() ?: "?",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = cs.ink,
                )
            }
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = cs.sub,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(FlowPitch - 6.dp),
        )
    }
}
