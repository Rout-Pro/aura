package com.aura.aura_ui.ui.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/**
 * Monochrome Premium Dark Color Scheme
 * True blacks, subtle grays, white accents
 */
private val AppleDarkColorScheme = darkColorScheme(
    // Primary — White on black
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF1C1C20),
    onPrimaryContainer = Color.White,
    
    // Secondary — Silver
    secondary = Color(0xFF98989F),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF1C1C20),
    onSecondaryContainer = Color(0xFFF5F5F7),
    
    // Tertiary — Medium gray
    tertiary = Color(0xFF5C5C63),
    onTertiary = Color.Black,
    tertiaryContainer = Color(0xFF141416),
    onTertiaryContainer = Color(0xFF98989F),
    
    // Surfaces — True black with subtle elevations
    surface = Color(0xFF141418), // preview glass sheet base
    surfaceVariant = Color(0xFF1E1E24),
    // Container ladder: stock Material pieces that never got an explicit
    // glass treatment (AlertDialog, menus, bottom sheets) read these, so
    // they land on the same near-opaque sheet tone as LiquidGlass.Sheet
    // instead of the default tonal grays.
    surfaceContainerLowest = Color(0xFF0B0B0E),
    surfaceContainerLow = Color(0xFF141418),
    surfaceContainer = Color(0xFF1B1B21),
    surfaceContainerHigh = Color(0xFF1F1F27),
    surfaceContainerHighest = Color(0xFF26262F),
    surfaceBright = Color(0xFF2A2A33),
    surfaceDim = Color(0xFF0E0E11),
    onSurface = AppleColors.LabelDark.Primary,
    onSurfaceVariant = AppleColors.LabelDark.Secondary,
    
    // Background — Pure black
    background = Color(0xFF05070D), // deep navy-black; sync: LiquidGlass.Bg/Capsule.canvas/Mono.Canvas
    onBackground = AppleColors.LabelDark.Primary,
    
    // Outline and borders
    outline = Color(0x24FFFFFF), // white 14% hairline
    outlineVariant = Color(0x14FFFFFF), // white 8% hairline
    
    // Inverse colors
    inverseSurface = AppleColors.Light.Surface,
    inverseOnSurface = AppleColors.LabelLight.Primary,
    inversePrimary = Color(0xFF404040),
    
    // Error states — Dark gray
    error = Color(0xFFFF453A),
    onError = Color.White,
    errorContainer = Color(0xFF3A1414),
    onErrorContainer = Color(0xFFFFB3AE),
    
    // Scrim for overlays
    scrim = Color.Black.copy(alpha = 0.6f),
    
    // Surface tint
    surfaceTint = Color.Transparent,
)

/**
 * Monochrome Premium Light Color Scheme
 * Clean whites, subtle grays, black accents
 */
private val AppleLightColorScheme = lightColorScheme(
    // Primary — Black on white
    primary = Color.Black,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8E8E8),
    onPrimaryContainer = Color.Black,
    
    // Secondary — Dark gray
    secondary = Color(0xFF6B6B6B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E8E8),
    onSecondaryContainer = Color(0xFF4A4A4A),
    
    // Tertiary — Medium gray
    tertiary = Color(0xFF8F8F8F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEDEDED),
    onTertiaryContainer = Color(0xFF6B6B6B),
    
    // Surfaces — Clean whites
    surface = AppleColors.Light.Surface,
    surfaceVariant = AppleColors.Light.SurfaceSecondary,
    onSurface = AppleColors.LabelLight.Primary,
    onSurfaceVariant = AppleColors.LabelLight.Secondary,
    
    // Background — Subtle gray
    background = AppleColors.Light.Background,
    onBackground = AppleColors.LabelLight.Primary,
    
    // Outline and borders
    outline = AppleColors.Light.Separator,
    outlineVariant = AppleColors.Light.SeparatorOpaque,
    
    // Inverse colors
    inverseSurface = AppleColors.Dark.Surface,
    inverseOnSurface = AppleColors.LabelDark.Primary,
    inversePrimary = Color(0xFFD4D4D4),
    
    // Error states — Dark gray
    error = Color(0xFF505050),
    onError = Color.White,
    errorContainer = Color(0xFFE8E8E8),
    onErrorContainer = Color(0xFF3A3A3A),
    
    // Scrim for overlays
    scrim = Color.Black.copy(alpha = 0.35f),
    
    // Surface tint
    surfaceTint = Color(0xFF808080),
)

@Composable
fun AuraUITheme(
    // Dark mode was removed as a user-facing app setting — every app surface is
    // light. The overlay is the ONE exception: it passes darkTheme = true to
    // render permanently on the app's charcoal palette. So this honors its
    // parameter directly instead of reading a (now-removed) global theme mode.
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDarkTheme = true // Black minimal glass is the app theme (approved preview)

    val colorScheme = AppleDarkColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        // Only apply status bar styling for Activity contexts
        // Overlay services don't have windows that can be styled this way
        val context = view.context
        val activity = context as? Activity
        if (activity != null) {
            SideEffect {
                try {
                    val window = activity.window
                    val insetsController = WindowCompat.getInsetsController(window, view)
                    insetsController.isAppearanceLightStatusBars = !useDarkTheme
                    insetsController.isAppearanceLightNavigationBars = !useDarkTheme
                } catch (e: Exception) {
                    // Ignore - may fail for non-standard Activity types
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content,
    )
}
