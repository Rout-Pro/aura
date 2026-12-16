package com.aura.aura_ui.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.List
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Article
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.draw.shadow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import com.aura.aura_ui.presentation.components.LiquidGlass
import com.aura.aura_ui.ui.theme.AuraUITheme
import java.net.URLEncoder
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

// ============================================================================
// IRIS BROWSER — FULL SCREEN (v38 tabs). Chrome-style tab button with
// count opens a tab-switcher grid (search, grid/list, + new tab, card
// favicon/title/close/preview). CRITICAL state rule: every tab keeps
// its OWN WebView alive in one stacked container — switching only
// toggles visibility and pauses the inactive view, it never detaches,
// destroys or reloads it, so page/scroll/form state returns exactly.
// Tab URLs/titles/scroll persist across restart; restored inactive
// tabs load lazily on first open (memory), the active one at once.
// ============================================================================

class IrisBrowserActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val startUrl = intent?.getStringExtra(EXTRA_URL)
        setContent {
            AuraUITheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0B0F14),
                ) {
                    IrisBrowserScreen(
                        startUrl = startUrl,
                        onClose = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_URL = "iris_browser_url"

        fun open(context: Context, url: String? = null) {
            val intent = Intent(context, IrisBrowserActivity::class.java).apply {
                url?.let { putExtra(EXTRA_URL, it) }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

private class BrowserTab(
    val id: String = UUID.randomUUID().toString(),
) {
    var webView: WebView? = null
    var url by mutableStateOf("")
    var title by mutableStateOf("New tab")
    var progress by mutableStateOf(100)
    var canGoBack by mutableStateOf(false)
    var canGoForward by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var favicon by mutableStateOf<Bitmap?>(null)
    var thumbnail by mutableStateOf<Bitmap?>(null)
    var scrollY: Int = 0
    var pendingScrollY: Int = 0
    /** False only for restored inactive tabs not loaded yet (lazy). */
    var loaded: Boolean = true
    var onChanged: (() -> Unit)? = null
}

private const val MAX_TABS = 8
private const val HOME_URL = "about:blank"

@Composable
private fun IrisBrowserScreen(startUrl: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    val tabs = remember { mutableStateListOf<BrowserTab>() }
    var activeIndex by remember { mutableStateOf(0) }
    var addressText by remember { mutableStateOf("") }
    var addressFocused by remember { mutableStateOf(false) }
    val prefs = remember { context.getSharedPreferences("iris_browser", Context.MODE_PRIVATE) }
    var engine by remember { mutableStateOf(prefs.getString("engine", "DuckDuckGo") ?: "DuckDuckGo") }
    var showMore by remember { mutableStateOf(false) }
    var showList by remember { mutableStateOf<String?>(null) }
    var findText by remember { mutableStateOf<String?>(null) }
    var desktopMode by remember { mutableStateOf(prefs.getBoolean("desktop", false)) }
    var showSwitcher by remember { mutableStateOf(false) }
    var switcherGrid by remember { mutableStateOf(prefs.getBoolean("tabs_grid", true)) }
    var tabQuery by remember { mutableStateOf("") }
    fun saveList(key: String, item: String) {
        val cur = (prefs.getString(key, "") ?: "").split("\n").filter { it.isNotBlank() }.toMutableList()
        cur.remove(item); cur.add(0, item)
        prefs.edit().putString(key, cur.take(100).joinToString("\n")).apply()
    }
    fun readList(key: String) = (prefs.getString(key, "") ?: "").split("\n").filter { it.isNotBlank() }

    fun activeTab(): BrowserTab? = tabs.getOrNull(activeIndex)

    fun persistTabs() {
        runCatching {
            val arr = JSONArray()
            tabs.forEach { t ->
                // Only loaded tabs report scroll; restored lazy tabs keep theirs.
                if (t.loaded) t.webView?.let { t.scrollY = it.scrollY }
                arr.put(JSONObject().apply {
                    put("url", t.url)
                    put("title", t.title)
                    put("scrollY", t.scrollY)
                })
            }
            prefs.edit()
                .putString("tabs_v38", arr.toString())
                .putInt("tabs_active", activeIndex)
                .apply()
        }
    }

    fun captureThumb(tab: BrowserTab?) {
        val view = tab?.webView ?: return
        if (view.width <= 0 || view.height <= 0) return
        if (tab.url.isBlank() || tab.url == HOME_URL) return
        runCatching {
            val scale = minOf(1f, 420f / view.width)
            val bmp = Bitmap.createBitmap(
                (view.width * scale).toInt().coerceAtLeast(1),
                (view.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            val canvas = Canvas(bmp)
            canvas.scale(scale, scale)
            view.draw(canvas)
            tab.thumbnail = bmp
        }
    }

    fun ensureLoaded(tab: BrowserTab) {
        if (!tab.loaded) {
            tab.loaded = true
            if (tab.url.startsWith("http")) tab.webView?.loadUrl(tab.url)
        }
    }

    /** Switch tabs WITHOUT touching the old WebView's page: capture its
     *  preview, pause its rendering/JS, hide it in the stack. The new
     *  tab's WebView is simply shown again exactly as it was left. */
    fun selectTab(index: Int) {
        val target = tabs.getOrNull(index) ?: return
        val old = activeTab()
        if (old != null && old !== target) {
            captureThumb(old)
            old.scrollY = old.webView?.scrollY ?: old.scrollY
            old.webView?.onPause()
        }
        activeIndex = index
        ensureLoaded(target)
        target.webView?.onResume()
        addressFocused = false
        persistTabs()
    }

    fun newTab(url: String? = null): BrowserTab? {
        if (tabs.size >= MAX_TABS) return null
        captureThumb(activeTab())
        activeTab()?.webView?.onPause()
        val tab = BrowserTab()
        tab.onChanged = { persistTabs() }
        tab.webView = createWebView(context, tab)
        tabs += tab
        activeIndex = tabs.lastIndex
        addressFocused = false
        if (!url.isNullOrBlank()) {
            tab.webView?.loadUrl(normalizeUrl(url))
        }
        persistTabs()
        return tab
    }

    fun closeTab(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        tab.webView?.apply {
            stopLoading()
            (parent as? ViewGroup)?.removeView(this)
            destroy()
        }
        val wasActive = index == activeIndex
        tabs.removeAt(index)
        if (tabs.isEmpty()) {
            persistTabs()
            onClose()
            return
        }
        val next = when {
            wasActive -> index.coerceAtMost(tabs.lastIndex)
            index < activeIndex -> activeIndex - 1
            else -> activeIndex
        }
        activeIndex = next.coerceIn(0, tabs.lastIndex)
        ensureLoaded(tabs[activeIndex])
        tabs[activeIndex].webView?.onResume()
        persistTabs()
    }

    // Restore persisted tabs (URLs/titles/scroll) or start fresh. The
    // active restored tab loads immediately and scrolls back; inactive
    // restored tabs stay unloaded until first opened (memory/no lag).
    DisposableEffect(Unit) {
        if (tabs.isEmpty()) {
            val saved = runCatching {
                JSONArray(prefs.getString("tabs_v38", "[]") ?: "[]")
            }.getOrNull()
            if (saved != null && saved.length() > 0) {
                val savedActive = prefs.getInt("tabs_active", 0)
                    .coerceIn(0, saved.length() - 1)
                for (i in 0 until minOf(saved.length(), MAX_TABS)) {
                    val obj = saved.optJSONObject(i) ?: continue
                    val tab = BrowserTab()
                    tab.onChanged = { persistTabs() }
                    tab.url = obj.optString("url")
                    tab.title = obj.optString("title").ifBlank { "New tab" }
                    tab.scrollY = obj.optInt("scrollY")
                    tab.pendingScrollY = tab.scrollY
                    tab.loaded = false
                    tab.webView = createWebView(context, tab)
                    tabs += tab
                }
                if (tabs.isNotEmpty()) {
                    activeIndex = savedActive.coerceIn(0, tabs.lastIndex)
                    tabs.forEachIndexed { i, t ->
                        if (i != activeIndex) t.webView?.onPause()
                    }
                    ensureLoaded(tabs[activeIndex])
                    tabs[activeIndex].webView?.onResume()
                }
            }
            if (tabs.isEmpty()) {
                newTab(startUrl)
            } else if (!startUrl.isNullOrBlank()) {
                // Opened with a link: fresh tab for it, restored tabs kept.
                if (newTab(startUrl) == null) {
                    activeTab()?.webView?.loadUrl(normalizeUrl(startUrl))
                }
            }
        }
        onDispose {
            persistTabs()
            tabs.forEach { tab ->
                tab.webView?.apply {
                    stopLoading()
                    (parent as? ViewGroup)?.removeView(this)
                    destroy()
                }
            }
            tabs.clear()
        }
    }

    val tab = activeTab()
    // One action router for the Crystal Mono dock tools and the
    // Settings sheet, so both surfaces do exactly the same real work.
    fun browserAction(action: String) {
        when (action) {
            "bookmark" -> tab?.url?.takeIf { it.startsWith("http") }
                ?.let { saveList("bookmarks", it) }
            "bookmarks" -> showList = "bookmarks"
            "history" -> showList = "history"
            "find" -> findText = ""
            "share" -> tab?.url?.takeIf { it.startsWith("http") }?.let { u ->
                context.startActivity(
                    Intent.createChooser(
                        Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, u)
                        },
                        "Share page",
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            "downloads" -> runCatching {
                context.startActivity(
                    Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            "desktop" -> {
                desktopMode = !desktopMode
                prefs.edit().putBoolean("desktop", desktopMode).apply()
                tab?.webView?.let { w ->
                    w.settings.userAgentString = if (desktopMode) {
                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36 IrisBrowser/39"
                    } else {
                        WebSettings.getDefaultUserAgent(context) + " IrisBrowser/39"
                    }
                    w.reload()
                }
            }
            "reader" -> tab?.webView?.evaluateJavascript(
                "(function(){var t=document.body.innerText;document.body.innerHTML='<div style=\"max-width:680px;margin:24px auto;padding:16px;font:18px/1.7 sans-serif;color:#111\"><h2>'+document.title+'</h2><pre style=\"white-space:pre-wrap;font:inherit\">'+t.replace(/</g,'&lt;')+'</pre></div>';})()",
                null,
            )
            "clear" -> {
                prefs.edit().remove("history").apply()
                CookieManager.getInstance().removeAllCookies(null)
                tab?.webView?.clearCache(true)
                tab?.webView?.clearHistory()
            }
        }
    }
    // Keep the address bar in sync with the page unless the user is typing.
    if (!addressFocused && tab != null && addressText != displayUrl(tab.url)) {
        addressText = displayUrl(tab.url)
    }

    androidx.compose.runtime.LaunchedEffect(tab?.url) {
        val u = tab?.url.orEmpty()
        if (u.startsWith("http")) saveList("history", u)
    }
    BackHandler {
        if (showSwitcher) {
            showSwitcher = false
            return@BackHandler
        }
        val view = activeTab()?.webView
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            onClose()
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xFF0B0F14))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // ── Address bar + navigation ────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BrowserIconButton(
                Icons.AutoMirrored.Outlined.ArrowBack,
                "Back",
                enabled = tab?.canGoBack == true,
            ) { tab?.webView?.goBack() }
            BrowserIconButton(
                Icons.AutoMirrored.Outlined.ArrowForward,
                "Forward",
                enabled = tab?.canGoForward == true,
            ) { tab?.webView?.goForward() }
            BrowserIconButton(
                if (tab?.loading == true) Icons.Outlined.Close else Icons.Outlined.Refresh,
                if (tab?.loading == true) "Stop" else "Reload",
                enabled = tab != null && tab.url.isNotBlank() && tab.url != HOME_URL,
            ) {
                if (tab?.loading == true) {
                    tab.webView?.stopLoading()
                } else {
                    tab?.webView?.reload()
                }
            }
            Row(
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.10f),
                        RoundedCornerShape(16.dp),
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (tab?.url?.startsWith("https://") == true) {
                        Icons.Outlined.Lock
                    } else {
                        Icons.Outlined.Public
                    },
                    contentDescription = null,
                    tint = Color(0xFF9FB3D9),
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f)) {
                    if (addressText.isBlank()) {
                        Text(
                            "Search or enter address",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                            ),
                            color = Color(0xFF7E93BD),
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = addressText,
                        onValueChange = { addressText = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 14.sp,
                        ),
                        cursorBrush = SolidColor(Color(0xFF3FA9F5)),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(
                            onGo = {
                                val target = normalizeUrl(addressText, engine)
                                addressFocused = false
                                if (target.isNotBlank()) {
                                    tab?.webView?.loadUrl(target)
                                }
                            },
                        ),
                        modifier = Modifier.fillMaxWidth()
                            .clickable { addressFocused = true },
                    )
                }
            }
            // ── Tab button (v38): count badge, opens switcher ──────
            Box(
                modifier = Modifier.size(38.dp)
                    .clickable {
                        captureThumb(tab)
                        tabQuery = ""
                        showSwitcher = true
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.8.dp, Color.White, RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (tabs.size >= 10) ":)" else tabs.size.toString(),
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
            BrowserIconButton(
                Icons.Outlined.Close,
                "Close browser",
                enabled = true,
            ) { onClose() }
        }

        if (tab?.loading == true && (tab.progress in 1..99)) {
            LinearProgressIndicator(
                progress = { tab.progress / 100f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Color(0xFF3FA9F5),
                trackColor = Color.Transparent,
            )
        } else {
            Spacer(Modifier.height(2.dp))
        }

        // ── Page ────────────────────────────────────────────────────────
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f)
                .background(Color.White),
        ) {
            if (tab != null) {
                // ALL tab WebViews stay alive in this one stack (v38).
                // Switching only flips visibility — never detach/destroy/
                // reload — so each tab returns exactly where it was:
                // same page, scroll position and typed form input.
                val activeId = tab.id
                val tabCount = tabs.size
                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    update = { container ->
                        // Read state so tab/active changes re-run this sync.
                        @Suppress("UNUSED_EXPRESSION") activeId
                        @Suppress("UNUSED_EXPRESSION") tabCount
                        val wanted = tabs.mapNotNull { it.webView }.toSet()
                        for (i in container.childCount - 1 downTo 0) {
                            val child = container.getChildAt(i)
                            if (child !in wanted) container.removeViewAt(i)
                        }
                        tabs.forEach { t ->
                            val view = t.webView ?: return@forEach
                            if (view.parent !== container) {
                                (view.parent as? ViewGroup)?.removeView(view)
                                container.addView(
                                    view,
                                    FrameLayout.LayoutParams(
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                        FrameLayout.LayoutParams.MATCH_PARENT,
                                    ),
                                )
                            }
                            view.visibility =
                                if (t.id == activeId) View.VISIBLE else View.GONE
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                if (tab.url.isBlank() || tab.url == HOME_URL) {
                    BrowserStartPage(
                        onOpen = { url -> tab.webView?.loadUrl(url) },
                        engine = engine,
                    )
                }
            }
            // ── Browser dock (v39 Crystal Mono): always visible,
            // every page, expandable upward from More/handle ──────
            BrowserDock(
                currentUrl = tab?.url.orEmpty(),
                engine = engine,
                tabCount = tabs.size,
                desktopMode = desktopMode,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                onOpen = { url -> tab?.webView?.loadUrl(url) },
                onTabs = {
                    captureThumb(tab)
                    tabQuery = ""
                    showSwitcher = true
                },
                onTool = { action -> browserAction(action) },
                onSettings = { showMore = true },
            )
            if (showMore) {
                BrowserMoreSheet(
                    engine = engine,
                    desktopMode = desktopMode,
                    onDismiss = { showMore = false },
                    onEngine = { e ->
                        engine = e
                        prefs.edit().putString("engine", e).apply()
                    },
                    onAction = { action ->
                        showMore = false
                        browserAction(action)
                    },
                )
            }
            showList?.let { kind ->
                BrowserListSheet(
                    title = if (kind == "bookmarks") "Bookmarks" else "History",
                    items = readList(kind),
                    onDismiss = { showList = null },
                    onOpen = { u -> showList = null; tab?.webView?.loadUrl(u) },
                )
            }
            findText?.let { q ->
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 92.dp, start = 16.dp, end = 16.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF16213D))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = q,
                        onValueChange = { findText = it; tab?.webView?.findAllAsync(it) },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.sp),
                        cursorBrush = SolidColor(Color(0xFF3FA9F5)),
                        modifier = Modifier.weight(1f),
                    )
                    Text("Next", color = Color(0xFF7FC4FF), fontSize = 13.sp,
                        modifier = Modifier.clickable { tab?.webView?.findNext(true) }
                            .padding(6.dp))
                    Text("Done", color = Color.White, fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            tab?.webView?.clearMatches(); findText = null
                        }.padding(6.dp))
                }
            }
        }
    }
    if (showSwitcher) {
        TabSwitcher(
            tabs = tabs,
            activeIndex = activeIndex,
            grid = switcherGrid,
            query = tabQuery,
            onQuery = { tabQuery = it },
            onToggleGrid = {
                switcherGrid = !switcherGrid
                prefs.edit().putBoolean("tabs_grid", switcherGrid).apply()
            },
            onSelect = { index ->
                showSwitcher = false
                selectTab(index)
            },
            onCloseTab = { index -> closeTab(index) },
            onNewTab = {
                showSwitcher = false
                if (newTab() == null) showSwitcher = true
            },
            onDismiss = { showSwitcher = false },
        )
    }
    }
}

@Composable
private fun TabSwitcher(
    tabs: List<BrowserTab>,
    activeIndex: Int,
    grid: Boolean,
    query: String,
    onQuery: (String) -> Unit,
    onToggleGrid: () -> Unit,
    onSelect: (Int) -> Unit,
    onCloseTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit,
) {
    val filtered = tabs.withIndex().filter { (_, t) ->
        query.isBlank() ||
            t.title.contains(query, ignoreCase = true) ||
            t.url.contains(query, ignoreCase = true)
    }
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xFF0B0F14))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        // Header: + new tab | tab count | grid/list toggle | close
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BrowserIconButton(Icons.Outlined.Add, "New tab", enabled = true) { onNewTab() }
            Text(
                if (tabs.size == 1) "1 tab" else "${tabs.size} tabs",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).padding(start = 6.dp),
            )
            BrowserIconButton(
                if (grid) Icons.Outlined.List else Icons.Outlined.GridView,
                if (grid) "List view" else "Grid view",
                enabled = true,
            ) { onToggleGrid() }
            BrowserIconButton(
                Icons.Outlined.KeyboardArrowDown,
                "Close tab switcher",
                enabled = true,
            ) { onDismiss() }
        }
        // Search your tabs
        Row(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(999.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(999.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.Search,
                contentDescription = null,
                tint = Color(0xFF9FB3D9),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isBlank()) {
                    Text(
                        "Search your tabs",
                        color = Color(0xFF7E93BD),
                        fontSize = 15.sp,
                        maxLines = 1,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                    cursorBrush = SolidColor(Color(0xFF3FA9F5)),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Clear search",
                    tint = Color(0xFF9FB3D9),
                    modifier = Modifier.size(18.dp).clickable { onQuery("") },
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        if (filtered.isEmpty()) {
            Text(
                "No tabs match \"$query\"",
                color = Color(0xFF9FB3D9),
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 24.dp),
            )
        } else if (grid) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize().padding(bottom = 16.dp),
            ) {
                items(filtered, key = { it.value.id }) { (index, t) ->
                    TabCard(
                        tab = t,
                        active = index == activeIndex,
                        onSelect = { onSelect(index) },
                        onClose = { onCloseTab(index) },
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize().padding(bottom = 16.dp),
            ) {
                items(filtered, key = { it.value.id }) { (index, t) ->
                    TabRow(
                        tab = t,
                        active = index == activeIndex,
                        onSelect = { onSelect(index) },
                        onClose = { onCloseTab(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TabFavicon(tab: BrowserTab, size: Int = 18) {
    val fav = tab.favicon
    if (fav != null) {
        Image(
            bitmap = fav.asImageBitmap(),
            contentDescription = null,
            modifier = Modifier.size(size.dp).clip(RoundedCornerShape(4.dp)),
        )
    } else {
        Icon(
            Icons.Outlined.Public,
            contentDescription = null,
            tint = Color(0xFF7FC4FF),
            modifier = Modifier.size(size.dp),
        )
    }
}

@Composable
private fun TabCard(
    tab: BrowserTab,
    active: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = Modifier.clip(shape)
            .background(Color(0xFF16213D))
            .border(
                if (active) 2.dp else 1.dp,
                if (active) Color(0xFF3FA9F5) else Color.White.copy(alpha = 0.10f),
                shape,
            )
            .clickable { onSelect() },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabFavicon(tab)
            Spacer(Modifier.width(8.dp))
            Text(
                tab.title.ifBlank { "New tab" },
                color = Color.White,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier.size(30.dp).clickable { onClose() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = "Close tab",
                    tint = Color(0xFF9FB3D9),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Box(
            modifier = Modifier.fillMaxWidth().height(150.dp)
                .background(Color(0xFF0E1730)),
            contentAlignment = Alignment.Center,
        ) {
            val thumb = tab.thumbnail
            when {
                thumb != null -> Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
                tab.url.isBlank() || tab.url == HOME_URL -> Text(
                    "New tab",
                    color = Color(0xFF7E93BD),
                    fontSize = 13.sp,
                )
                else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TabFavicon(tab, size = 30)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        displayUrl(tab.url).removePrefix("https://")
                            .removePrefix("http://").substringBefore("/"),
                        color = Color(0xFF9FB3D9),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun TabRow(
    tab: BrowserTab,
    active: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape)
            .background(Color(0xFF16213D))
            .border(
                if (active) 2.dp else 1.dp,
                if (active) Color(0xFF3FA9F5) else Color.White.copy(alpha = 0.10f),
                shape,
            )
            .clickable { onSelect() }
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TabFavicon(tab, size = 22)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                tab.title.ifBlank { "New tab" },
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                displayUrl(tab.url).ifBlank { "New tab" },
                color = Color(0xFF9FB3D9),
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier.size(34.dp).clickable { onClose() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.Close,
                contentDescription = "Close tab",
                tint = Color(0xFF9FB3D9),
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun BrowserStartPage(onOpen: (String) -> Unit, engine: String = "DuckDuckGo") {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xFF0B0F14))
            .padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Iris Browser",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
            ),
            color = Color.White,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Search above with $engine, or jump straight in.",
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFF9FB3D9),
        )
        Spacer(Modifier.height(28.dp))
        val links = listOf(
            "DuckDuckGo" to "https://duckduckgo.com",
            "Google" to "https://www.google.com",
            "YouTube" to "https://www.youtube.com",
            "Wikipedia" to "https://www.wikipedia.org",
            "News" to "https://news.google.com",
            "Brave" to "https://search.brave.com",
        )
        links.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { (label, url) ->
                    Box(
                        modifier = Modifier.weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.10f),
                                RoundedCornerShape(18.dp),
                            )
                            .clickable { onOpen(url) }
                            .padding(vertical = 20.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Outlined.Public,
                                contentDescription = null,
                                tint = Color(0xFF3FA9F5),
                                modifier = Modifier.size(22.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                ),
                                color = Color.White,
                            )
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun BrowserIconButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier.size(38.dp)
            .clip(CircleShape)
            .then(
                if (enabled) Modifier.clickable { onClick() } else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.30f),
            modifier = Modifier.size(20.dp),
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createWebView(context: Context, tab: BrowserTab): WebView {
    val view = WebView(context)
    view.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    view.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        loadWithOverviewMode = true
        useWideViewPort = true
        builtInZoomControls = true
        displayZoomControls = false
        mediaPlaybackRequiresUserGesture = true
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        safeBrowsingEnabled = true
        userAgentString = userAgentString + " IrisBrowser/38"
    }
    CookieManager.getInstance().setAcceptCookie(true)
    CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
    view.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest,
        ): Boolean {
            val uri = request.url
            val scheme = uri.scheme?.lowercase()
            if (scheme == "http" || scheme == "https" || scheme == "about") {
                return false
            }
            // tel:, mailto:, intent: etc. go to the right app.
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, uri)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            tab.loading = true
            tab.url = url.orEmpty()
            tab.canGoBack = view.canGoBack()
            tab.canGoForward = view.canGoForward()
            if (favicon != null) tab.favicon = favicon
        }

        override fun onPageFinished(view: WebView, url: String?) {
            tab.loading = false
            tab.progress = 100
            tab.url = url.orEmpty()
            tab.title = view.title?.takeIf { it.isNotBlank() }
                ?: displayUrl(tab.url).ifBlank { "New tab" }
            tab.canGoBack = view.canGoBack()
            tab.canGoForward = view.canGoForward()
            // Restored tab: return to the saved scroll position.
            if (tab.pendingScrollY > 0) {
                val y = tab.pendingScrollY
                tab.pendingScrollY = 0
                view.postDelayed({ view.scrollTo(0, y) }, 350)
            }
            tab.onChanged?.invoke()
        }

        override fun doUpdateVisitedHistory(
            view: WebView,
            url: String?,
            isReload: Boolean,
        ) {
            tab.url = url.orEmpty()
            tab.canGoBack = view.canGoBack()
            tab.canGoForward = view.canGoForward()
            tab.onChanged?.invoke()
        }
    }
    view.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            tab.progress = newProgress
            tab.loading = newProgress in 1..99
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            if (!title.isNullOrBlank()) {
                tab.title = title
                tab.onChanged?.invoke()
            }
        }

        override fun onReceivedIcon(view: WebView, icon: Bitmap?) {
            if (icon != null) tab.favicon = icon
        }
    }
    view.setDownloadListener { url, _, contentDisposition, mimeType, _ ->
        runCatching {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setMimeType(mimeType)
                setNotificationVisibility(
                    DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
                )
                setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    URLUtil.guessFileName(url, contentDisposition, mimeType),
                )
            }
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE)
                as DownloadManager
            manager.enqueue(request)
        }
    }
    return view
}

/** Address-bar text → real URL (search when it is not a host). */
internal fun normalizeUrl(raw: String, engine: String = "DuckDuckGo"): String {
    val text = raw.trim()
    if (text.isBlank()) return ""
    if (text.startsWith("http://", true) || text.startsWith("https://", true)) {
        return text
    }
    val looksLikeHost = !text.contains(' ') &&
        (text.contains('.') || text.startsWith("localhost"))
    return if (looksLikeHost) {
        "https://$text"
    } else {
        searchUrl(engine, text)
    }
}

private fun displayUrl(url: String): String =
    if (url == HOME_URL) "" else url


internal fun searchUrl(engine: String, query: String): String {
    val q = URLEncoder.encode(query, "UTF-8")
    return when (engine) {
        "Google" -> "https://www.google.com/search?q=$q"
        "Bing" -> "https://www.bing.com/search?q=$q"
        "Brave" -> "https://search.brave.com/search?q=$q"
        else -> "https://duckduckgo.com/?q=$q"
    }
}

private data class DockItem(val label: String, val url: String, val icon: ImageVector, val match: String)

/**
 * Browser dock — v39 Look 10 "Crystal Mono" (Gyan's pick): high-frost
 * light grey rgba(238,240,242) at .92 alpha (preview .88 raised —
 * WebView surfaces cannot be backdrop-blurred in Compose, so opacity
 * carries the frost and page text behind stays unreadable), border
 * rgba(15,20,25,.14), radius 27dp, monochrome black accent #11161B,
 * muted #6B747D. Compact row (Duck/Google/YouTube/Wiki/News/More,
 * selected = black pill, white glyph, dot) expands UPWARD from More
 * or the handle: search/address field, then Tabs (count badge) /
 * Bookmarks / History / Downloads / Reader / Desktop / Share /
 * Settings in a 4-column tool grid, divider, compact row stays.
 * Visible on every browser page; DuckDuckGo stays the default.
 */
@Composable
private fun BrowserDock(
    currentUrl: String,
    engine: String,
    tabCount: Int,
    desktopMode: Boolean,
    modifier: Modifier = Modifier,
    onOpen: (String) -> Unit,
    onTabs: () -> Unit,
    onTool: (String) -> Unit,
    onSettings: () -> Unit,
) {
    val ink = Color(0xFF11161B)
    val muted = Color(0xFF6B747D)
    val chipBg = Color(15, 20, 25).copy(alpha = 0.05f)
    val chipBorder = Color(15, 20, 25).copy(alpha = 0.09f)
    var expanded by remember { mutableStateOf(false) }
    var searchText by remember(currentUrl, expanded) {
        mutableStateOf(
            currentUrl.removePrefix("https://").removePrefix("http://"),
        )
    }
    val items = listOf(
        DockItem("Duck", "https://duckduckgo.com", Icons.Outlined.Search, "duckduckgo.com"),
        DockItem("Google", "https://www.google.com", Icons.Outlined.Public, "google.com"),
        DockItem("YouTube", "https://www.youtube.com", Icons.Outlined.PlayArrow, "youtube.com"),
        DockItem("Wiki", "https://www.wikipedia.org", Icons.Outlined.MenuBook, "wikipedia.org"),
        DockItem("News", "https://news.google.com", Icons.Outlined.Newspaper, "news.google.com"),
    )
    val shape = RoundedCornerShape(27.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 20.dp,
                shape = shape,
                clip = false,
                ambientColor = Color(15, 22, 28).copy(alpha = 0.30f),
                spotColor = Color(15, 22, 28).copy(alpha = 0.30f),
            )
            .clip(shape)
            .background(Color(238, 240, 242).copy(alpha = 0.92f))
            .border(1.dp, Color(15, 20, 25).copy(alpha = 0.14f), shape)
            .animateContentSize(),
    ) {
        // Handle: tap to expand / collapse (preview handle + chevron).
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(top = 7.dp, bottom = 2.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.width(36.dp).height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(15, 20, 25).copy(alpha = 0.26f)),
            )
            Icon(
                if (expanded) {
                    Icons.Outlined.KeyboardArrowDown
                } else {
                    Icons.Outlined.KeyboardArrowUp
                },
                contentDescription = if (expanded) "Collapse dock" else "Expand dock",
                tint = muted,
                modifier = Modifier.size(16.dp).padding(start = 2.dp),
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(Modifier.padding(horizontal = 14.dp)) {
                // Search / address (preview .search chip).
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(chipBg)
                        .border(1.dp, chipBorder, RoundedCornerShape(13.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.Search,
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (searchText.isBlank()) {
                            Text(
                                "Search or enter address",
                                color = muted,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                            )
                        }
                        BasicTextField(
                            value = searchText,
                            onValueChange = { searchText = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = ink,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            cursorBrush = SolidColor(ink),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    val target = normalizeUrl(searchText, engine)
                                    if (target.isNotBlank()) onOpen(target)
                                    expanded = false
                                },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (currentUrl.startsWith("https://")) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = "Secure connection",
                            tint = muted,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                // Tool grid, 4 per row (preview .grid / .tool).
                val tools: List<Triple<ImageVector, String, () -> Unit>> = listOf(
                    Triple(Icons.Outlined.GridView, "Tabs") {
                        expanded = false; onTabs()
                    },
                    Triple(Icons.Outlined.Bookmark, "Bookmarks") {
                        expanded = false; onTool("bookmarks")
                    },
                    Triple(Icons.Outlined.History, "History") {
                        expanded = false; onTool("history")
                    },
                    Triple(Icons.Outlined.Download, "Downloads") {
                        expanded = false; onTool("downloads")
                    },
                    Triple(Icons.Outlined.Article, "Reader") { onTool("reader") },
                    Triple(Icons.Outlined.DesktopWindows, "Desktop") {
                        onTool("desktop")
                    },
                    Triple(Icons.Outlined.Share, "Share") {
                        expanded = false; onTool("share")
                    },
                    Triple(Icons.Outlined.Settings, "Settings") {
                        expanded = false; onSettings()
                    },
                )
                tools.chunked(4).forEach { rowTools ->
                    Row(Modifier.fillMaxWidth()) {
                        rowTools.forEach { (icon, label, action) ->
                            val active = label == "Desktop" && desktopMode
                            Column(
                                modifier = Modifier.weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { action() }
                                    .padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Box(contentAlignment = Alignment.TopEnd) {
                                    Box(
                                        modifier = Modifier.size(40.dp)
                                            .clip(RoundedCornerShape(13.dp))
                                            .background(if (active) ink else chipBg)
                                            .border(
                                                1.dp,
                                                if (active) ink else chipBorder,
                                                RoundedCornerShape(13.dp),
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            icon,
                                            contentDescription = label,
                                            tint = if (active) Color.White else ink,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                    if (label == "Tabs") {
                                        Box(
                                            modifier = Modifier
                                                .offset(x = 5.dp, y = (-5).dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(ink)
                                                .border(
                                                    2.dp,
                                                    Color(0xFFE9EBED),
                                                    RoundedCornerShape(999.dp),
                                                )
                                                .padding(horizontal = 4.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                tabCount.toString(),
                                                color = Color.White,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    label,
                                    fontSize = 10.sp,
                                    fontWeight = if (active) {
                                        FontWeight.Bold
                                    } else {
                                        FontWeight.SemiBold
                                    },
                                    color = if (active) ink else muted,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
                Box(
                    Modifier.fillMaxWidth().padding(top = 8.dp, start = 14.dp, end = 14.dp)
                        .height(1.dp)
                        .background(Color(15, 20, 25).copy(alpha = 0.10f)),
                )
            }
        }
        // Compact row: sites + More (preview .compact / .site).
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 3.dp)
                .padding(bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val selected = currentUrl.contains(item.match) ||
                    (currentUrl.isBlank() && item.label == "Duck" &&
                        engine == "DuckDuckGo")
                Column(
                    modifier = Modifier.weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpen(item.url) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.width(38.dp).height(30.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (selected) ink else Color.Transparent),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = item.label,
                            tint = if (selected) Color.White else muted,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        item.label,
                        fontSize = 9.5.sp,
                        fontWeight = if (selected) {
                            FontWeight.ExtraBold
                        } else {
                            FontWeight.SemiBold
                        },
                        color = if (selected) ink else muted,
                        maxLines = 1,
                    )
                    Box(
                        Modifier.padding(top = 2.dp).size(4.dp)
                            .clip(CircleShape)
                            .background(if (selected) ink else Color.Transparent),
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { expanded = !expanded }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.width(38.dp).height(30.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (expanded) ink else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.MoreHoriz,
                        contentDescription = "More browser tools",
                        tint = if (expanded) Color.White else muted,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    "More",
                    fontSize = 9.5.sp,
                    fontWeight = if (expanded) {
                        FontWeight.ExtraBold
                    } else {
                        FontWeight.SemiBold
                    },
                    color = if (expanded) ink else muted,
                    maxLines = 1,
                )
                Box(
                    Modifier.padding(top = 2.dp).size(4.dp)
                        .clip(CircleShape)
                        .background(Color.Transparent),
                )
            }
        }
    }
}

@Composable
private fun BrowserMoreSheet(
    engine: String,
    desktopMode: Boolean,
    onDismiss: () -> Unit,
    onEngine: (String) -> Unit,
    onAction: (String) -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color(238, 240, 242).copy(alpha = 0.97f))
                .clickable(enabled = false) {}
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "Browser settings",
                color = Color(0xFF11161B),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Search engine (DuckDuckGo does not track you)",
                color = Color(0xFF6B747D),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DuckDuckGo", "Google", "Bing", "Brave").forEach { e ->
                    val sel = e == engine
                    Text(
                        e,
                        color = if (sel) Color.White else Color(0xFF11161B),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (sel) Color(0xFF11161B)
                                else Color(15, 20, 25).copy(alpha = 0.06f),
                            )
                            .clickable { onEngine(e) }
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            val actions = listOf(
                Triple(Icons.Outlined.Bookmark, "Bookmark this page", "bookmark"),
                Triple(Icons.Outlined.Bookmark, "Bookmarks", "bookmarks"),
                Triple(Icons.Outlined.History, "History", "history"),
                Triple(Icons.Outlined.Search, "Find in page", "find"),
                Triple(Icons.Outlined.Article, "Reader mode", "reader"),
                Triple(Icons.Outlined.Share, "Share page", "share"),
                Triple(Icons.Outlined.Download, "Downloads", "downloads"),
                Triple(
                    Icons.Outlined.DesktopWindows,
                    if (desktopMode) "Desktop mode: On" else "Desktop mode: Off",
                    "desktop",
                ),
                Triple(Icons.Outlined.DeleteSweep, "Clear history, cookies & cache", "clear"),
            )
            actions.forEach { (icon, label, action) ->
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onAction(action) }
                        .padding(horizontal = 10.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, contentDescription = null, tint = Color(0xFF11161B),
                        modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(label, color = Color(0xFF11161B), fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun BrowserListSheet(
    title: String,
    items: List<String>,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Color(238, 240, 242).copy(alpha = 0.97f))
                .clickable(enabled = false) {}
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(title, color = Color(0xFF11161B), fontSize = 17.sp,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (items.isEmpty()) {
                Text("Nothing here yet.", color = Color(0xFF6B747D), fontSize = 14.sp)
            }
            items.forEach { u ->
                Text(
                    u,
                    color = Color(0xFF11161B),
                    fontSize = 14.sp,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth()
                        .clickable { onOpen(u) }
                        .padding(vertical = 11.dp),
                )
            }
        }
    }
}
