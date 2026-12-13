package com.aura.aura_ui.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
 * + 12dp bottom margin + 70dp capsule + 6dp top margin = inset + 88dp.
 * The old fixed 104dp ignored the navigation-bar inset, so on phones with
 * a taller bar the last card stayed trapped behind the dock glass (v12
 * video: "Personal AI Identity" on the Agent screen). Clearance is now
 * [dockClearanceFor] — inset + 112dp, i.e. the capsule plus a 24dp gap —
 * so the last card scrolls fully clear with breathing room on every phone
 * (v15 video still showed the last card clipped at the dock's edge).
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
internal fun dockClearanceFor(navBarBottom: Dp): Dp = 112.dp + navBarBottom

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
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        // Capsule design (2026-07-10): back lives in the bottom capsule strip
        // (AuraAppShell's contextual mode), not as a top arrow — [onBack] is
        // kept in the signature so call sites stay untouched, but unused here.
        AuraScreenHeader(title, subtitle)

        // Bottom clearance for the floating dock overlay: content scrolls
        // behind its glass, and the last row can scroll fully clear of it
        // (includes the navigation-bar inset — see dockBottomClearance).
        val clearance = dockBottomClearance()
        val bodyModifier = if (scrollable) {
            Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll)
                .padding(horizontal = Mono.ScreenH)
                .padding(bottom = clearance)
        } else {
            Modifier.fillMaxSize()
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
            .statusBarsPadding(),
    ) {
        // Back lives in the bottom capsule strip — see AuraScreenScaffold.
        AuraScreenHeader(title, subtitle)
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(
                start = Mono.ScreenH,
                end = Mono.ScreenH,
                top = contentTopPadding,
                bottom = dockBottomClearance(),
            ),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
