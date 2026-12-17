package com.aura.aura_ui.presentation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ripple
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.ui.theme.Mono
import com.aura.aura_ui.ui.theme.MonoScheme

// ============================================================================
// MONO LIST KIT — the grouped-list language of the redesigned hub/settings
// screens (per the approved references): section labels above white/charcoal
// cards, rows with a small icon chip + title + chevron/toggle, hairline
// dividers, red reserved for destructive rows. Theme-aware via MonoScheme.
// ============================================================================

/**
 * The app's grouped-list scheme. Dark mode was removed as a user-facing app
 * setting, so every in-app surface renders light; the overlay owns its own fixed
 * dark palette separately.
 */
@Composable
fun rememberMonoScheme(): MonoScheme = Mono.scheme(dark = true) // black minimal glass (approved preview)

/**
 * Large-title top bar with optional back button, on the canvas.
 *
 * [actions] renders at the trailing edge. The title column takes `weight(1f)` so a long
 * title yields space to the actions instead of pushing them off-screen — a `Row` measures
 * non-weighted children against whatever width is left, which is how text ends up squeezed
 * into one character per line.
 */
@Composable
fun MonoTopBar(
    title: String,
    scheme: MonoScheme,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            // Every MonoTopBar screen sits outside AuraScreenScaffold, and
            // the app is edge-to-edge: without the status-bar inset the
            // title rode up under the clock/battery (same v15 overlap as
            // the Home header). All call sites are screen roots, so the
            // inset belongs here, once, not per screen.
            .statusBarsPadding()
            .padding(horizontal = if (onBack != null) 8.dp else 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            val backInteraction = remember { MutableInteractionSource() }
            IconButton(
                onClick = onBack,
                interactionSource = backInteraction,
                modifier = Modifier.auraPressScale(backInteraction, pressedScale = 0.9f),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = scheme.textPrimary,
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.2).sp,
                ),
                color = scheme.textPrimary,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.textSecondary,
                )
            }
        }
        actions()
    }
}

/** Small uppercase-free section label above a card group. */
@Composable
fun MonoSectionLabel(text: String, scheme: MonoScheme, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.5.sp,
        ),
        color = LiquidGlass.InkFaint,
        modifier = modifier.padding(start = 4.dp, top = 20.dp, bottom = 9.dp),
    )
}

/** A rounded card containing a vertical group of rows separated by hairlines. */
@Composable
fun MonoCardGroup(
    scheme: MonoScheme,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScopeMarker.() -> Unit,
) {
    Surface(
        shape = Mono.ShapeCard,
        color = Color.Transparent,
        // Frosted glass (preview .glass): translucent fill + hairline +
        // specular top edge over the ambient backdrop. Fade + rise once on
        // entry; layer-phase only, so scrolling a settled list pays nothing.
        modifier = modifier.fillMaxWidth().auraEnter().liquidGlass(Mono.ShapeCard),
    ) {
        Column {
            ColumnScopeMarker(scheme).content()
        }
    }
}

/** Scope carrier so rows inside a group can draw their own dividers. */
class ColumnScopeMarker(val scheme: MonoScheme)

/** Hairline divider inset past the icon chip, for use between rows. */
@Composable
fun ColumnScopeMarker.MonoDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 69.dp)
            .height(1.dp)
            .background(scheme.divider),
    )
}

/**
 * One list row: icon chip · title(+subtitle) · trailing (chevron by default).
 * [destructive] renders title + icon in blood red (delete/deactivate rows only).
 */
@Composable
fun ColumnScopeMarker.MonoRow(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    destructive: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val contentColor = if (destructive) Mono.Blood else scheme.textPrimary
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Surface(
                shape = Mono.ShapeChip,
                color = if (destructive) Mono.BloodContainer else scheme.chip,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (destructive) Mono.Blood.copy(alpha = 0.35f) else LiquidGlass.StrokeSoft,
                ),
                modifier = Modifier.size(40.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (destructive) Mono.Blood else scheme.chipContent,
                        modifier = Modifier.size(com.aura.aura_ui.ui.theme.Mono.IconRow),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                    color = contentColor,
                    // v41: titles wrap to a second line instead of
                    // truncating ("Automation edge gl…" in Gyan's
                    // screenshot, squeezed by the ON pill + switch).
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
            }
            if (trailing != null) {
                trailing()
            } else if (onClick != null) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = scheme.textSecondary,
                    modifier = Modifier.size(com.aura.aura_ui.ui.theme.Mono.IconRow),
                )
            }
        }
    }
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Surface(
            onClick = onClick,
            color = Color.Transparent,
            interactionSource = interaction,
            modifier = modifier.fillMaxWidth().auraPressScale(interaction, pressedScale = 0.985f),
        ) {
            rowContent()
        }
    } else {
        Box(modifier = modifier.fillMaxWidth()) { rowContent() }
    }
}

/**
 * The shared toggle (see [AuraSwitch]): green ON track, opaque dark-grey
 * OFF track, white knob, visible border in both states — readable on glass
 * and on light surfaces alike. Nullable [onCheckedChange] renders read-only.
 */
@Composable
fun MonoSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    scheme: MonoScheme,
    showStateLabel: Boolean = false,
) {
    AuraSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        showStateLabel = showStateLabel,
    )
}

/** Compact segmented control (e.g. theme Auto/Light/Dark): selected = ink pill. */
@Composable
fun MonoSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    scheme: MonoScheme,
    modifier: Modifier = Modifier,
) {
    Surface(shape = Mono.ShapePill, color = Color.Transparent, modifier = modifier.liquidGlass(Mono.ShapePill)) {
        Row(modifier = Modifier.padding(4.dp)) {
            options.forEachIndexed { i, label ->
                val selected = i == selectedIndex
                val segmentInteraction = remember { MutableInteractionSource() }
                val segmentColor by animateColorAsState(
                    targetValue = when {
                        selected && scheme.isDark -> Color(0x33FFFFFF)
                        selected -> Mono.Ink
                        else -> Color.Transparent
                    },
                    animationSpec = tween(180),
                    label = "segmentBg",
                )
                val segmentTextColor by animateColorAsState(
                    targetValue = when {
                        selected && scheme.isDark -> Color.White
                        selected -> Mono.TextOnInk
                        else -> scheme.textSecondary
                    },
                    animationSpec = tween(180),
                    label = "segmentText",
                )
                Surface(
                    onClick = { onSelect(i) },
                    shape = Mono.ShapePill,
                    color = segmentColor,
                    interactionSource = segmentInteraction,
                    modifier = Modifier.auraPressScale(segmentInteraction, pressedScale = 0.96f),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = segmentTextColor,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    )
                }
            }
        }
    }
}
