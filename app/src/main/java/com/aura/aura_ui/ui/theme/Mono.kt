package com.aura.aura_ui.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

// ========================================================================================
// MONO — the production design language: "Monochrome + a drop of blood".
//
// White-dominant canvas, black ("ink") cards and pills, blood red reserved strictly for
// semantic attention: live/recording, destructive actions, broken permissions, active-run
// dot. Red is never decorative — anything black is content/action, anything white is
// canvas, red means "look here now".
//
// Spec: docs/superpowers/specs/2026-07-08-production-ui-redesign-design.md §2
// ========================================================================================

object Mono {
    // --- Canvas (white world) ---
    val Canvas = Color(0xFFF7F4EC)          // deep navy-black; sync: LiquidGlass.Bg/Capsule.canvas/Theme.background
    val CanvasHigh = Color(0xFFFFFFFF)      // elevated glass surface
    val Outline = Color(0xFF151513)         // preview hairline: white 14%
    val TextPrimary = Color(0xFF151513)     // preview --ink
    val TextSecondary = Color(0xFF6E6A61)   // preview --ink-dim (62%)

    // --- Ink (black world) ---
    val Ink = Color(0xFFFFFFFF)             // dark glass cards/pills on black
    val InkSoft = Color(0xFFEDE8DC)         // nested glass surface
    val InkPressed = Color(0xFFFDF0DE)      // pressed glass
    val TextOnInk = Color(0xFF151513)       // primary text on glass
    val TextOnInkDim = Color(0xFF6E6A61)    // secondary text on glass
    val OutlineOnInk = Color(0xFF151513)    // white 14% hairline

    // --- Blood (semantic attention only) ---
    val Blood = Color(0xFFD14343)           // live dot, destructive, broken-permission
    val BloodPressed = Color(0xFFD70015)
    val BloodContainer = Color(0x24FF453A)  // soft red field behind warning banners

    // --- Toggle green (the ONE sanctioned color exception) ---
    // iOS system green for the "on" state of switches, per the Settings-screen brief.
    // Used ONLY as a switch checked-track fill — never as content, canvas, or accent.
    val ToggleGreen = Color(0xFFE58E26)         // preview ON track (green gradient mid)
    // OFF track is an OPAQUE dark grey (preview #33333a): a translucent white
    // track + white thumb vanished on light strips and washed out on glass.
    val ToggleTrackOff = Color(0xFFEDE8DC)
    val ToggleTrackOffDark = Color(0xFFEDE8DC)

    // --- Spacing scale (one rhythm app-wide) ---
    val ScreenH = 18.dp                     // preview screen padding                     // standard horizontal screen padding

    /** The one row/button icon size (was a 17/19/20dp mix across components). */
    val IconRow = 19.dp

    object Space {
        val xs = 4.dp
        val sm = 8.dp
        val md = 12.dp
        val lg = 16.dp
        val xl = 24.dp
        val xxl = 32.dp
    }

    // --- Shape system (one radius language app-wide) ---
    val ShapeCard = RoundedCornerShape(30.dp)      // preview --radius
    val ShapeCardSmall = RoundedCornerShape(26.dp) // preview preset/notif radius
    val ShapeChip = RoundedCornerShape(13.dp)      // preview row icon well
    val ShapePill = RoundedCornerShape(percent = 50)

    // --- Motion (ms) ---
    const val MotionFast = 150
    const val MotionNormal = 220
    const val MotionSlow = 400

    /** Resolve the theme-aware scheme for list/settings surfaces. */
    fun scheme(dark: Boolean): MonoScheme = if (dark) DarkScheme else LightScheme
}

/**
 * Theme-aware colors for the grouped-list surfaces (settings/hub/detail screens):
 * light = white cards on warm-gray canvas, dark = charcoal cards on near-black.
 * Blood red stays identical in both — it is semantic, not decorative.
 */
data class MonoScheme(
    val canvas: Color,
    val card: Color,
    val chip: Color,            // small rounded square behind row icons
    val chipContent: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val divider: Color,
    val outline: Color,
    val bloodContainer: Color,   // soft field behind warning banners
    val isDark: Boolean,
)

// Capsule redesign (2026-07-10): the grouped-list surfaces now sit on the
// greige/charcoal Capsule palette. Mono.Ink/Blood constants are unchanged —
// the overlay (frozen) keeps its exact colors.
private val LightScheme = MonoScheme(
    canvas = Color(0xFFF7F4EC), // deep navy-black canvas (see Mono.Canvas)
    card = Color(0xFFFFFFFF),          // white 7% glass fill
    chip = Color(0xFFEDE8DC),          // white 9% icon well
    chipContent = Color(0xFF151513),
    textPrimary = Color(0xFF151513),
    textSecondary = Color(0xFF6E6A61),
    divider = Color(0xFF151513),       // white 6% row divider
    outline = Color(0xFF151513),
    bloodContainer = Color(0x24FF453A),
    isDark = true,
)

private val DarkScheme = MonoScheme(
    canvas = Color(0xFFF7F4EC), // deep navy-black canvas (see Mono.Canvas)
    card = Color(0xFFFFFFFF),          // white 7% glass fill
    chip = Color(0xFFEDE8DC),          // white 9% icon well
    chipContent = Color(0xFF151513),
    textPrimary = Color(0xFF151513),
    textSecondary = Color(0xFF6E6A61),
    divider = Color(0xFF151513),       // white 6% row divider
    outline = Color(0xFF151513),
    bloodContainer = Color(0x24FF453A),
    isDark = true,
)
