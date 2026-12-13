package com.aura.aura_ui.ecosystem

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.presentation.components.AuraLazyScreenScaffold
import com.aura.aura_ui.presentation.components.GlassActionButton
import com.aura.aura_ui.presentation.components.GlassDialog
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.MonoCardGroup
import com.aura.aura_ui.presentation.components.MonoSectionLabel
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.components.rememberMonoScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// ============================================================================
// Shared ecosystem UI — same liquid-glass language as the rest of AURA,
// professional English, nothing oversized. Big lists use LazyColumn.
// ============================================================================

/** Screen shell: lazy scaffold chrome for long lists (dock clearance included once). */
@Composable
fun EcoScreen(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    content: LazyListScope.() -> Unit,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { EcosystemStore.hydrate(context) }
    }
    AuraLazyScreenScaffold(
        title = title,
        subtitle = subtitle,
        onBack = onBack,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = content,
    )
}

@Composable
fun EcoSectionLabel(text: String) {
    MonoSectionLabel(text, rememberMonoScheme())
}

@Composable
fun EcoCard(content: @Composable () -> Unit) {
    MonoCardGroup(rememberMonoScheme()) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            content()
        }
    }
}

@Composable
fun EcoTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold),
        color = LiquidGlass.Ink,
        modifier = modifier,
    )
}

@Composable
fun EcoBody(text: String, modifier: Modifier = Modifier, dim: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
        color = if (dim) LiquidGlass.InkFaint else LiquidGlass.InkDim,
        modifier = modifier,
    )
}

/** Small status pill: green when ready, amber-grey when NOT CONFIGURED. */
@Composable
fun EcoStatusPill(label: String, ready: Boolean) {
    val color = if (ready) LiquidGlass.AccentGreen else Color(0xFFFFB340)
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

/** Glass text field matching the app's input language. */
@Composable
fun EcoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    isPassword: Boolean = false,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlass(RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                color = LiquidGlass.InkFaint,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = minLines,
            textStyle = TextStyle(
                color = LiquidGlass.Ink,
                fontSize = 14.sp,
                lineHeight = 19.sp,
            ),
            cursorBrush = SolidColor(LiquidGlass.Ink),
            visualTransformation = if (isPassword) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun EcoPrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    GlassActionButton(text = text, onClick = onClick, primary = true, enabled = enabled)
}

@Composable
fun EcoButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    GlassActionButton(text = text, onClick = onClick, enabled = enabled)
}

/** Confirmation before anything consequential or destructive. */
@Composable
fun EcoConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    danger: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassDialog(
        title = title,
        confirmText = confirmText,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        confirmDanger = danger,
    ) {
        EcoBody(message)
    }
}

@Composable
fun EcoEmptyState(icon: ImageVector, title: String, message: String) {
    EcoCard {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Icon(icon, contentDescription = null, tint = LiquidGlass.InkFaint, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(8.dp))
            EcoTitle(title)
            Spacer(Modifier.height(4.dp))
            EcoBody(message, dim = true)
        }
    }
}

/** Delete affordance used across ecosystem lists; caller confirms first. */
@Composable
fun EcoDeleteIcon(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(LiquidGlass.DangerSoft)
            .border(1.dp, LiquidGlass.DangerStroke, RoundedCornerShape(11.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.DeleteOutline,
            contentDescription = "Delete",
            tint = LiquidGlass.Danger,
            modifier = Modifier.size(17.dp),
        )
    }
}

/** Selectable chip row (project picker, kind picker, …). */
@Composable
fun EcoChip(label: String, selected: Boolean, onClick: () -> Unit) {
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

/**
 * Display-only chip (counts, categories). Unlike [EcoChip] it is not
 * clickable, so it never looks like a dead button.
 */
@Composable
fun EcoInfoChip(label: String) {
    Box(
        modifier = Modifier
            .clip(LiquidGlass.ShapePill)
            .background(Color(0x14FFFFFF))
            .border(1.dp, LiquidGlass.StrokeSoft, LiquidGlass.ShapePill)
            .padding(horizontal = 13.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = LiquidGlass.InkDim,
            maxLines = 1,
        )
    }
}

/** Decode a local image file off the main thread, downsampled for the list. */
@Composable
fun EcoLocalImage(path: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists()) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 1_024 || bounds.outHeight / sample > 1_024) {
                    sample *= 2
                }
                val options = BitmapFactory.Options().apply { inSampleSize = sample }
                BitmapFactory.decodeFile(path, options)?.asImageBitmap()
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(RoundedCornerShape(20.dp)),
        )
    } else {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(20.dp))
                .background(LiquidGlass.Fill),
            contentAlignment = Alignment.Center,
        ) {
            EcoBody("Loading image…", dim = true)
        }
    }
}

/** Remembered on/off for simple disclosure sections. */
@Composable
fun rememberEcoExpanded(initial: Boolean = false): Pair<Boolean, () -> Unit> {
    var expanded by remember { mutableStateOf(initial) }
    return expanded to { expanded = !expanded }
}

@Composable
fun EcoRowSpacer() {
    Spacer(Modifier.width(10.dp))
}

/**
 * Status that must not go stale: [load] runs on IO (encrypted-prefs /
 * keystore checks never belong in composition on the main thread) and
 * re-runs on every ON_RESUME — returning from a key-entry screen shows the
 * fresh verdict instead of the value remembered at first composition.
 * [refreshKey] lets a screen also force a re-read after its own save.
 */
@Composable
fun <T> produceStateOnResume(
    initial: T,
    refreshKey: Any? = null,
    load: () -> T,
): androidx.compose.runtime.State<T> {
    var resumeTick by remember { mutableStateOf(0) }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return produceState(initial, resumeTick, refreshKey) {
        value = withContext(Dispatchers.IO) { load() }
    }
}
