package com.aura.aura_ui.presentation.screens.home

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.components.liquidGlass
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import com.aura.aura_ui.ui.theme.CapsuleScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

// ============================================================================
// TRY SAYING — three fixed app buttons (WhatsApp / YouTube / Instagram),
// replacing the curved app marquee. The marquee animated forever on Home
// and hid its one real action behind a caption tap; here every button is
// the action: tapping one selects it, shows its example command below,
// AND runs that command through the same seeded-overlay path as recent
// commands ([onPromptTap] -> onStartChat(prompt)). No idle animation, so
// Home's first frame and scroll stay light.
//
// Icons come from PackageManager (no third-party artwork in-repo), cached
// per process like the marquee's were. An app that is not installed keeps
// a generic glyph and its label — the command still runs, and the agent
// reports honestly in the overlay if the app is missing.
// ============================================================================

/** One fixed Try Saying entry: label, example command, candidate packages. */
internal data class TrySayingApp(
    val id: String,
    val label: String,
    val prompt: String,
    val packages: List<String>,
)

/**
 * The three fixed examples, in display order. Prompts are deliberately
 * generic — no hardcoded contact names — so they read correctly on any
 * install.
 */
internal val TRY_SAYING_APPS = listOf(
    TrySayingApp(
        id = "whatsapp",
        label = "WhatsApp",
        prompt = "Message on WhatsApp that I'm on my way",
        packages = listOf("com.whatsapp", "com.whatsapp.w4b"),
    ),
    TrySayingApp(
        id = "youtube",
        label = "YouTube",
        prompt = "Play lo-fi music and set a 25 minute focus timer",
        packages = listOf("com.google.android.youtube"),
    ),
    TrySayingApp(
        id = "instagram",
        label = "Instagram",
        prompt = "Open my latest reels insights",
        packages = listOf("com.instagram.android"),
    ),
)

/** Generic glyph shown while an icon loads, or when the app is not installed. */
private fun fallbackIcon(id: String): ImageVector = when (id) {
    "whatsapp" -> Icons.Outlined.ChatBubbleOutline
    "youtube" -> Icons.Outlined.PlayCircleOutline
    else -> Icons.Outlined.CameraAlt
}

/**
 * Process-level icon cache: Home recomposes on every return, and icons
 * for a package at a given size never change within a process, so each
 * is rasterised at most once and Home returns render complete on the
 * first frame.
 */
private object TrySayingIconCache {
    private val icons = ConcurrentHashMap<String, ImageBitmap>()

    private fun key(packageName: String, iconPx: Int) = "$packageName@$iconPx"

    fun icon(packageName: String, iconPx: Int): ImageBitmap? = icons[key(packageName, iconPx)]

    fun put(packageName: String, iconPx: Int, icon: ImageBitmap) {
        icons[key(packageName, iconPx)] = icon
    }
}

/** Resolves each app's installed package icon off the main thread. */
private suspend fun loadTrySayingIcons(
    context: Context,
    iconPx: Int,
): Map<String, ImageBitmap> = withContext(Dispatchers.IO) {
    val pm = context.packageManager
    buildMap {
        for (app in TRY_SAYING_APPS) {
            val pkg = app.packages.firstOrNull { candidate ->
                runCatching { pm.getApplicationInfo(candidate, 0).enabled }
                    .getOrDefault(false)
            } ?: continue
            val icon = TrySayingIconCache.icon(pkg, iconPx) ?: runCatching {
                pm.getApplicationIcon(pkg).toBitmap(iconPx, iconPx).asImageBitmap()
            }.getOrNull()?.also { TrySayingIconCache.put(pkg, iconPx, it) }
            if (icon != null) put(app.id, icon)
        }
    }
}

/**
 * The three Try Saying buttons plus the selected example command.
 * Tapping a button selects it (the quote below changes) and immediately
 * runs its command via [onPromptTap].
 */
@Composable
fun TrySayingApps(
    cs: CapsuleScheme,
    scale: Float = 1f,
    onPromptTap: (String) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val haptic = rememberHapticFeedback()
    var selectedId by remember { mutableStateOf(TRY_SAYING_APPS.first().id) }
    val selected = TRY_SAYING_APPS.firstOrNull { it.id == selectedId } ?: TRY_SAYING_APPS.first()

    val iconSize = (46.dp * scale).coerceIn(40.dp, 54.dp)
    val iconPx = with(density) { iconSize.roundToPx() }
    // Cached icons paint on the first frame; only a cold process loads.
    val cachedIcons = remember(iconPx) {
        buildMap {
            for (app in TRY_SAYING_APPS) {
                val icon = app.packages.firstNotNullOfOrNull {
                    TrySayingIconCache.icon(it, iconPx)
                }
                if (icon != null) put(app.id, icon)
            }
        }
    }
    val icons by produceState(initialValue = cachedIcons, context, iconPx) {
        if (value.size < TRY_SAYING_APPS.size) value = loadTrySayingIcons(context, iconPx)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (app in TRY_SAYING_APPS) {
                TrySayingButton(
                    cs = cs,
                    app = app,
                    icon = icons[app.id],
                    iconSize = iconSize,
                    selected = app.id == selectedId,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        haptic(AuraHapticType.LIGHT)
                        selectedId = app.id
                        onPromptTap(app.prompt)
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        // The selected example, serif italic like the old marquee caption.
        // Reserved two-line height so switching apps never shifts layout.
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 46.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Text(
                text = "“${selected.prompt}”",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = FontFamily.Serif,
                    fontStyle = FontStyle.Italic,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.5.sp,
                    lineHeight = 22.sp,
                ),
                color = cs.ink,
                textAlign = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
    }
}

@Composable
private fun TrySayingButton(
    cs: CapsuleScheme,
    app: TrySayingApp,
    icon: ImageBitmap?,
    iconSize: androidx.compose.ui.unit.Dp,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = shape,
        color = Color.Transparent,
        interactionSource = interaction,
        modifier = modifier
            .auraPressScale(interaction, pressedScale = 0.96f)
            .liquidGlass(shape, strong = selected)
            // Selected reads at a glance: a brighter hairline over the glass.
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Color.White.copy(alpha = 0.55f) else LiquidGlass.StrokeSoft,
                shape = shape,
            )
            .semantics {
                role = Role.Button
                contentDescription = "Try saying on ${app.label}: ${app.prompt}"
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (icon != null) {
                Image(
                    bitmap = icon,
                    contentDescription = app.label,
                    modifier = Modifier.size(iconSize),
                )
            } else {
                // Not installed (or still loading): generic glyph, same
                // footprint, label below still names the app.
                Box(
                    modifier = Modifier.size(iconSize),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = fallbackIcon(app.id),
                        contentDescription = app.label,
                        tint = cs.ink,
                        modifier = Modifier.size(iconSize * 0.72f),
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                text = app.label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.sp,
                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                ),
                color = if (selected) cs.ink else cs.sub,
                maxLines = 1,
            )
        }
    }
}
