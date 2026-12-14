package com.aura.aura_ui.presentation.screens.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.presentation.components.auraPressScale
import com.aura.aura_ui.presentation.components.rememberReducedMotion
import com.aura.aura_ui.presentation.utils.AuraHapticType
import com.aura.aura_ui.presentation.utils.rememberHapticFeedback
import kotlinx.coroutines.delay

// ============================================================================
// TRY SAYING — one quiet line (v22).
//
// This used to be three big app cards (WhatsApp / YouTube / Instagram)
// under a "TRY SAYING" heading. The user circled them in a screenshot
// and asked for them gone: they read oversized and crowded Home. The
// example-command job now lives in a single small line under the Orb —
// it rotates through the same three examples every few seconds, and a
// tap runs the example showing through the same seeded-overlay path as
// recent commands ([onPromptTap] -> onStartChat(prompt)). The freed
// space belongs to the YOUR APPS flow strip below.
// ============================================================================

/** One fixed Try Saying example: label, example command, candidate packages. */
internal data class TrySayingApp(
    val id: String,
    val label: String,
    val prompt: String,
    val packages: List<String>,
)

/**
 * The three fixed examples, in rotation order. Prompts are deliberately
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

/** How long each example stays on the line before the next rotates in. */
internal const val TRY_SAYING_ROTATE_MS = 4_500L

/**
 * Which example shows at rotation step [step]: cycles through the list
 * and never goes out of range, whatever the step count. An empty list
 * has no example (-1) so the caller can hide the line entirely.
 */
internal fun trySayingIndexAt(step: Int, count: Int): Int =
    if (count <= 0) -1 else ((step % count) + count) % count

/**
 * The one-line suggestion under the Orb. Small, centred, single line —
 * never a card. Under reduced motion it stays on the first example
 * instead of rotating.
 */
@Composable
fun TrySayingLine(
    onPromptTap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (TRY_SAYING_APPS.isEmpty()) return
    val reducedMotion = rememberReducedMotion()
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        while (true) {
            delay(TRY_SAYING_ROTATE_MS)
            step++
        }
    }
    val example = TRY_SAYING_APPS[trySayingIndexAt(step, TRY_SAYING_APPS.size)]
    val haptic = rememberHapticFeedback()
    val interaction = remember { MutableInteractionSource() }
    Text(
        text = "Try: \u201C${example.prompt}\u201D",
        style = MaterialTheme.typography.bodySmall.copy(
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            fontStyle = FontStyle.Italic,
        ),
        color = LiquidGlass.InkFaint,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .auraPressScale(interaction, pressedScale = 0.97f)
            .clickable(interactionSource = interaction, indication = null) {
                haptic(AuraHapticType.LIGHT)
                onPromptTap(example.prompt)
            }
            .semantics {
                role = Role.Button
                contentDescription = "Try saying: ${example.prompt}"
            }
            .padding(horizontal = 16.dp, vertical = 6.dp),
    )
}
