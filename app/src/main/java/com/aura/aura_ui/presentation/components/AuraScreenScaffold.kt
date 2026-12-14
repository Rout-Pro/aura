package com.aura.aura_ui.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aura.aura_ui.ui.theme.Mono

// ============================================================================
// AURA SCREEN SCAFFOLD — the single container every screen sits in.
//
// Status-bar-safe, an optional back arrow, a large title + optional subtitle,
// and one horizontal padding rhythm (Mono.ScreenH). This is the mechanism
// that keeps every page and subpage in the SAME style — screens bring only
// their content slot, never their own chrome (spec v2 §1.2).
//
// The ambient backdrop is painted ONCE by the shell (AuraAppShell's root
// Box). Scaffolds used to repaint the same four full-screen radial glows on
// top of it — double-strength glow, eight gradient layers per frame during
// the nav fade, and a visible brightness pump between scaffold and
// non-scaffold screens. Screens must not paint their own ambient; the only
// exceptions are surfaces outside the shell (onboarding, gate block screen,
// full-screen dialogs), which own their window.
// ============================================================================

/**
 * Bottom space every scrollable screen must reserve so its last item can
 * scroll fully clear of the floating dock overlay (AuraAppShell).
 *
 * The dock occupies, from the screen's bottom edge: the system
 * navigation-bar inset (gesture bar ~20dp, three-button bar up to ~48dp)
 * + [DockGeometry.BottomMargin] + [DockGeometry.Height]. Clearance adds
 * [DockGeometry.ClearanceGap] on top, so the last card scrolls fully
 * clear with breathing room on every phone. All numbers come from
 * [DockGeometry] — the same constants AuraAppShell lays the dock out
 * with — so clearance and capsule can never drift apart again.
 *
 * Applied by both scaffolds below (so Agent / MCP / Settings tabs inherit
 * it) and directly by Home's scroll column; screens with their own list
 * (activity log, trace, tools…) add it to their content padding.
 */
@Composable
fun dockBottomClearance(): Dp {
    val navBarBottom = with(LocalDensity.current) {
        WindowInsets.navigationBars.getBottom(this).toDp()
    }
    return dockClearanceFor(navBarBottom)
}

/** Pure clearance math, split out so the dock geometry is unit-testable. */
internal fun dockClearanceFor(navBarBottom: Dp): Dp = DockGeometry.clearanceFor(navBarBottom)

/**
 * Bottom padding a scaffold body needs once the IME is accounted for.
 *
 * The body carries `imePadding()`, so with the keyboard open the viewport
 * already ends at the keyboard's top edge and the floating dock is hidden
 * behind it — keeping the full dock clearance on top of that left the last
 * field floating a dock-height above the keyboard. With the keyboard
 * closed this is exactly [dockClearance]; as it opens, the padding gives
 * back the same amount, never dropping below a breathing gap. Before this,
 * scaffold bodies had no IME handling at all, so a field near the bottom
 * of a long settings form could not be scrolled clear of the keyboard.
 */
internal fun effectiveBottomClearance(dockClearance: Dp, imeBottom: Dp): Dp =
    (dockClearance - imeBottom).coerceAtLeast(16.dp)

/** Current IME height as Dp, read in composition so clearance tracks the keyboard. */
@Composable
private fun imeBottomDp(): Dp = with(LocalDensity.current) {
    WindowInsets.ime.getBottom(this).toDp()
}

/** Shared header: large title (one line) + optional subtitle (two lines). */
@Composable
private fun AuraScreenHeader(title: String, subtitle: String?) {
    val scheme = rememberMonoScheme()
    Spacer(Modifier.height(Mono.Space.lg))
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Mono.ScreenH)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.2).sp,
            ),
            color = scheme.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(Mono.Space.md))
    }
}

@Composable
fun AuraScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    scrollable: Boolean = true,
    /**
     * Extra bottom space beyond dock clearance — for screens that float
     * their own bar above the dock (Settings search, v24) so the last
     * card can still scroll fully clear of both bars.
     */
    extraBottomClearance: Dp = 0.dp,
    /** Caller-owned scroll state (Settings search scrolls to a section). */
    externalScrollState: androidx.compose.foundation.ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = externalScrollState ?: rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            // Landscape notch: keep content out of the display cutout on
            // either side (statusBarsPadding only covers the top edge).
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        // Capsule design (2026-07-10): back lives in the bottom capsule strip
        // (AuraAppShell's contextual mode), not as a top arrow — [onBack] is
        // kept in the signature so call sites stay untouched, but unused here.
        AuraScreenHeader(title, subtitle)

        // Bottom clearance for the floating dock overlay: content scrolls
        // behind its glass, and the last row can scroll fully clear of it
        // (includes the navigation-bar inset — see dockBottomClearance).
        val clearance = effectiveBottomClearance(
            dockBottomClearance() + extraBottomClearance, imeBottomDp(),
        )
        val bodyModifier = if (scrollable) {
            Modifier.fillMaxWidth().weight(1f).imePadding().verticalScroll(scroll)
                .padding(horizontal = Mono.ScreenH)
                .padding(bottom = clearance)
        } else {
            // weight(1f), not fillMaxSize(): inside this Column the header
            // already took its height, so fillMaxSize asked for the whole
            // screen again and pushed the body's bottom past the dock.
            Modifier.fillMaxWidth().weight(1f).imePadding()
                .padding(horizontal = Mono.ScreenH)
                .padding(bottom = clearance)
        }
        Column(modifier = bodyModifier, content = content)
    }
}

/**
 * Lazy variant of [AuraScreenScaffold] for screens with long or unbounded
 * lists: identical header, horizontal padding and dock clearance, but the
 * body is a [LazyColumn] so off-screen sections/rows are not composed on
 * the first frame. Content is a [LazyListScope] — wrap each section in
 * `item { }` and long lists in `items(...)`.
 */
@Composable
fun AuraLazyScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    contentTopPadding: Dp = 0.dp,
    content: LazyListScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
    ) {
        // Back lives in the bottom capsule strip — see AuraScreenScaffold.
        AuraScreenHeader(title, subtitle)
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).imePadding(),
            contentPadding = PaddingValues(
                start = Mono.ScreenH,
                end = Mono.ScreenH,
                top = contentTopPadding,
                bottom = effectiveBottomClearance(dockBottomClearance(), imeBottomDp()),
            ),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
