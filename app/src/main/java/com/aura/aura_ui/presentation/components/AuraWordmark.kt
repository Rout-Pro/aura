package com.aura.aura_ui.presentation.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aura.aura_ui.personal.AssistantIdentity
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

// ============================================================================
// AURA WORDMARK — the one shared "Aura" logotype.
//
// Premium elegant serif (platform Serif, no downloadable-font dependency so
// it renders identically offline and on first frame), medium weight, gentle
// letter-spacing. Deliberately NOT oversized: it sits beside the logo mark
// at header scale everywhere it appears — home header, onboarding, Settings
// About, and the Edge Light preview. Every wordmark spot uses this
// composable (or [auraWordmarkStyle]) so the brand never drifts between
// screens again.
// ============================================================================

/** The wordmark text style at [fontSize]; letter-spacing scales with size. */
fun auraWordmarkStyle(fontSize: TextUnit = 22.sp): TextStyle = TextStyle(
    fontFamily = FontFamily.Serif,
    fontWeight = FontWeight.Medium,
    fontSize = fontSize,
    lineHeight = fontSize * 1.15f,
    letterSpacing = fontSize * 0.09f,
)

/** The assistant wordmark — the user-chosen name (v18), "Iris" by default. */
@Composable
fun AuraWordmark(
    color: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 22.sp,
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { AssistantIdentity.hydrate(context) }
    val assistantName by AssistantIdentity.name.collectAsStateWithLifecycle()
    Text(
        text = assistantName,
        style = auraWordmarkStyle(fontSize),
        color = color,
        maxLines = 1,
        modifier = modifier,
    )
}
