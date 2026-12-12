package com.aura.aura_ui.ui.ambient

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DevicesOther
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Laptop
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Speaker
import androidx.compose.material.icons.outlined.Tablet
import androidx.compose.material.icons.outlined.Tv
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.presentation.components.GlassIconWell
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.rememberMonoScheme

// ============================================================================
// AMBIENT SHARED PIECES (v9) — small building blocks for the ambient screens,
// built only on the existing liquid-glass primitives (LiquidGlass tokens,
// MonoCardGroup / MonoSectionLabel / MonoRow, GlassActionButton, GlassDialog,
// AuraSwitch). Same sizes as the rest of the app: 15sp row titles, 13sp
// body, 40dp icon wells — nothing oversized.
// ============================================================================

/** Semantic tone for [AmbientStatusPill]. Amber = NOT CONFIGURED / waiting. */
enum class AmbientTone { POSITIVE, NEUTRAL, WARNING, DANGER }

/** Small status pill: green ready, amber not-configured, red problem. */
@Composable
fun AmbientStatusPill(label: String, tone: AmbientTone = AmbientTone.NEUTRAL) {
    val color = when (tone) {
        AmbientTone.POSITIVE -> LiquidGlass.AccentGreen
        AmbientTone.NEUTRAL -> LiquidGlass.InkDim
        AmbientTone.WARNING -> Color(0xFFFFB340)
        AmbientTone.DANGER -> LiquidGlass.Danger
    }
    Box(
        modifier = Modifier
            .clip(LiquidGlass.ShapePill)
            .background(color.copy(alpha = 0.14f))
            .border(1.dp, color.copy(alpha = 0.4f), LiquidGlass.ShapePill)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.6.sp,
            ),
            color = color,
            maxLines = 1,
        )
    }
}

/** The NOT CONFIGURED label used wherever a backend/account does not exist yet. */
@Composable
fun NotConfiguredPill() = AmbientStatusPill("NOT CONFIGURED", AmbientTone.WARNING)

/** Selectable pill chip (presence, personality, language, …). */
@Composable
fun AmbientChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(LiquidGlass.ShapePill)
            .background(if (selected) LiquidGlass.Ink else Color(0x14FFFFFF))
            .border(
                1.dp,
                if (selected) LiquidGlass.Ink else LiquidGlass.StrokeSoft,
                LiquidGlass.ShapePill,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = if (selected) Color.Black else LiquidGlass.InkDim,
            maxLines = 1,
        )
    }
}

/** Section label + glass card, the rhythm every grouped screen uses. */
@Composable
fun AmbientSection(title: String, content: @Composable () -> Unit) {
    MonoSectionLabel(title, rememberMonoScheme())
    MonoCardGroup(rememberMonoScheme()) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            content()
        }
    }
}

/** 15sp bold row title, matching MonoRow. */
@Composable
fun AmbientTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
        ),
        color = LiquidGlass.Ink,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** 13sp body copy; [dim] for the quieter third level. */
@Composable
fun AmbientBody(text: String, modifier: Modifier = Modifier, dim: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
        color = if (dim) LiquidGlass.InkFaint else LiquidGlass.InkDim,
        modifier = modifier,
    )
}

/**
 * Honest empty state inside a section card: icon, one-line title, one-line
 * explanation. Used instead of any placeholder/fake rows.
 */
@Composable
fun AmbientEmptyState(icon: ImageVector, title: String, message: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = LiquidGlass.InkFaint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(8.dp))
        AmbientTitle(title)
        Spacer(Modifier.height(4.dp))
        AmbientBody(message, dim = true)
    }
}

/** Thin glass progress bar. [progress] is coerced to 0f..1f. */
@Composable
fun AmbientProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(5.dp)
            .clip(LiquidGlass.ShapePill)
            .background(Color(0x14FFFFFF)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(5.dp)
                .clip(LiquidGlass.ShapePill)
                .background(LiquidGlass.AccentGreen),
        )
    }
}

/** Hairline between hand-built rows inside a section card. */
@Composable
fun AmbientRowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .height(1.dp)
            .background(LiquidGlass.Divider),
    )
}

/** Icon for a [DeviceKind], in the same outlined family as the rest of AURA. */
fun deviceKindIcon(kind: DeviceKind): ImageVector = when (kind) {
    DeviceKind.PHONE -> Icons.Outlined.PhoneAndroid
    DeviceKind.WATCH -> Icons.Outlined.Watch
    DeviceKind.LAPTOP -> Icons.Outlined.Laptop
    DeviceKind.TABLET -> Icons.Outlined.Tablet
    DeviceKind.TV -> Icons.Outlined.Tv
    DeviceKind.SPEAKER -> Icons.Outlined.Speaker
    DeviceKind.CAR -> Icons.Outlined.DirectionsCar
    DeviceKind.OTHER -> Icons.Outlined.DevicesOther
}

/**
 * One device row: icon well · name (+ status line) · status pill.
 * [trailing] replaces the pill when the caller needs an action instead.
 */
@Composable
fun AmbientDeviceRow(
    device: AmbientDevice,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        GlassIconWell(icon = deviceKindIcon(device.kind))
        Spacer(Modifier.size(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            AmbientTitle(
                if (device.isThisDevice) "${device.name} (this device)" else device.name,
            )
            val statusLine = listOfNotNull(device.statusLabel, device.batteryLabel)
                .joinToString(" · ")
            AmbientBody(statusLine, dim = true)
        }
        Spacer(Modifier.size(10.dp))
        if (trailing != null) {
            trailing()
        } else {
            AmbientStatusPill(
                label = if (device.connected) "CONNECTED" else "OFFLINE",
                tone = if (device.connected) AmbientTone.POSITIVE else AmbientTone.NEUTRAL,
            )
        }
    }
}

/** Glass search field (Command Center 7.0 filtering, marketplace, …). */
@Composable
fun AmbientSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String = "Search",
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .background(Color(0x12FFFFFF))
            .border(
                1.dp,
                LiquidGlass.StrokeSoft,
                androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Icon(
            androidx.compose.material.icons.Icons.Outlined.Search,
            contentDescription = null,
            tint = LiquidGlass.InkFaint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = LiquidGlass.InkFaint,
                )
            }
            androidx.compose.foundation.text.BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(
                    color = LiquidGlass.Ink,
                    fontSize = 14.sp,
                ),
                cursorBrush = androidx.compose.ui.graphics.SolidColor(LiquidGlass.Ink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.size(8.dp))
            Icon(
                androidx.compose.material.icons.Icons.Outlined.Close,
                contentDescription = "Clear search",
                tint = LiquidGlass.InkDim,
                modifier = Modifier
                    .size(18.dp)
                    .clickable { onValueChange("") },
            )
        }
    }
}

/** Glass text field for short forms (custom agent profile, …). */
@Composable
fun AmbientTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .background(Color(0x12FFFFFF))
            .border(
                1.dp,
                LiquidGlass.StrokeSoft,
                androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = LiquidGlass.InkFaint,
            )
        }
        androidx.compose.foundation.text.BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = androidx.compose.ui.text.TextStyle(
                color = LiquidGlass.Ink,
                fontSize = 14.sp,
                lineHeight = 19.sp,
            ),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(LiquidGlass.Ink),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
