package com.aura.aura_ui.browser

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Article
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.animateContentSize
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

// ============================================================================
// IRIS BROWSER — FULL SCREEN (v36). The browser button opens this page
// directly: no floating sheet, no overlay window. Clean professional
// chrome — tab strip, address bar with lock state, back / forward /
// reload, progress, close returns to Iris. Each tab keeps its own
// WebView (max 8). The agent's separate overlay browsing is untouched.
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
                    color = Color(0xFF0A0F1E),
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
    fun saveList(key: String, item: String) {
        val cur = (prefs.getString(key, "") ?: "").split("\n").filter { it.isNotBlank() }.toMutableList()
        cur.remove(item); cur.add(0, item)
        prefs.edit().putString(key, cur.take(100).joinToString("\n")).apply()
    }
    fun readList(key: String) = (prefs.getString(key, "") ?: "").split("\n").filter { it.isNotBlank() }

    fun activeTab(): BrowserTab? = tabs.getOrNull(activeIndex)

    fun newTab(url: String? = null): BrowserTab? {
        if (tabs.size >= MAX_TABS) return null
        val tab = BrowserTab()
        tab.webView = createWebView(context, tab)
        tabs += tab
        activeIndex = tabs.lastIndex
        if (!url.isNullOrBlank()) {
            tab.webView?.loadUrl(normalizeUrl(url))
        }
        return tab
    }

    fun closeTab(index: Int) {
        val tab = tabs.getOrNull(index) ?: return
        tab.webView?.apply {
            stopLoading()
            (parent as? ViewGroup)?.removeView(this)
            destroy()
        }
        tabs.removeAt(index)
        if (tabs.isEmpty()) {
            onClose()
            return
        }
        activeIndex = activeIndex.coerceIn(0, tabs.lastIndex)
    }

    // First tab.
    DisposableEffect(Unit) {
        if (tabs.isEmpty()) newTab(startUrl)
        onDispose {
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
    // Keep the address bar in sync with the page unless the user is typing.
    if (!addressFocused && tab != null && addressText != displayUrl(tab.url)) {
        addressText = displayUrl(tab.url)
    }

    androidx.compose.runtime.LaunchedEffect(tab?.url) {
        val u = tab?.url.orEmpty()
        if (u.startsWith("http")) saveList("history", u)
    }
    BackHandler {
        val view = activeTab()?.webView
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            onClose()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xFF0A0F1E))
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // ── Tab strip ───────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier.weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, t ->
                    val selected = index == activeIndex
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) {
                                    Color.White.copy(alpha = 0.13f)
                                } else {
                                    Color.White.copy(alpha = 0.05f)
                                },
                            )
                            .border(
                                1.dp,
                                Color.White.copy(alpha = if (selected) 0.22f else 0.08f),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { activeIndex = index }
                            .padding(start = 11.dp, end = 5.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t.title.ifBlank { "New tab" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = if (selected) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Normal
                                },
                            ),
                            color = if (selected) Color.White else Color(0xFF9FB3D9),
                            maxLines = 1,
                            modifier = Modifier.width(96.dp),
                        )
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Close tab",
                            tint = Color(0xFF9FB3D9),
                            modifier = Modifier.size(15.dp)
                                .clickable { closeTab(index) },
                        )
                    }
                }
                if (tabs.size < MAX_TABS) {
                    Box(
                        modifier = Modifier.size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.07f))
                            .clickable { newTab() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = "New tab",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            BrowserIconButton(
                Icons.Outlined.Close,
                "Close browser",
                enabled = true,
            ) { onClose() }
        }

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
                // Keyed per tab so switching tabs swaps in that tab's own
                // WebView with its page/history intact.
                androidx.compose.runtime.key(tab.id) {
                    AndroidView(
                        factory = {
                            val view = tab.webView!!
                            (view.parent as? ViewGroup)?.removeView(view)
                            view
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                if (tab.url.isBlank() || tab.url == HOME_URL) {
                    BrowserStartPage(
                        onOpen = { url -> tab.webView?.loadUrl(url) },
                        engine = engine,
                    )
                }
            }
            // ── Browser dock (v37): always visible, every page ──────
            BrowserDock(
                currentUrl = tab?.url.orEmpty(),
                engine = engine,
                modifier = Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                onOpen = { url -> tab?.webView?.loadUrl(url) },
                onMore = { showMore = true },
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
                                        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 Chrome/120 Safari/537.36 IrisBrowser/37"
                                    } else {
                                        WebSettings.getDefaultUserAgent(context) + " IrisBrowser/37"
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
}

@Composable
private fun BrowserStartPage(onOpen: (String) -> Unit, engine: String = "DuckDuckGo") {
    Column(
        modifier = Modifier.fillMaxSize()
            .background(Color(0xFF0A0F1E))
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
        userAgentString = userAgentString + " IrisBrowser/36"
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
        }

        override fun onPageFinished(view: WebView, url: String?) {
            tab.loading = false
            tab.progress = 100
            tab.url = url.orEmpty()
            tab.title = view.title?.takeIf { it.isNotBlank() }
                ?: displayUrl(tab.url).ifBlank { "New tab" }
            tab.canGoBack = view.canGoBack()
            tab.canGoForward = view.canGoForward()
        }

        override fun doUpdateVisitedHistory(
            view: WebView,
            url: String?,
            isReload: Boolean,
        ) {
            tab.url = url.orEmpty()
            tab.canGoBack = view.canGoBack()
            tab.canGoForward = view.canGoForward()
        }
    }
    view.webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
            tab.progress = newProgress
            tab.loading = newProgress in 1..99
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
            if (!title.isNullOrBlank()) tab.title = title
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

@Composable
private fun BrowserDock(
    currentUrl: String,
    engine: String,
    modifier: Modifier = Modifier,
    onOpen: (String) -> Unit,
    onMore: () -> Unit,
) {
    val items = listOf(
        DockItem("Duck", "https://duckduckgo.com", Icons.Outlined.Search, "duckduckgo.com"),
        DockItem("Google", "https://www.google.com", Icons.Outlined.Public, "google.com"),
        DockItem("YouTube", "https://www.youtube.com", Icons.Outlined.PlayArrow, "youtube.com"),
        DockItem("Wiki", "https://www.wikipedia.org", Icons.Outlined.MenuBook, "wikipedia.org"),
        DockItem("News", "https://news.google.com", Icons.Outlined.Newspaper, "news.google.com"),
    )
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier
            .clip(shape)
            // Frosted glass, NOT transparent (v37 fix): strong tint
            // opacity so page text behind is never readable through
            // the dock; specular edge + border like home dock Look 5.
            // WebView surfaces cannot be backdrop-blurred in Compose,
            // so opacity carries the frost.
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(150, 170, 210).copy(alpha = 0.92f),
                        Color(80, 100, 145).copy(alpha = 0.90f),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.55f), shape)
            .padding(horizontal = 8.dp, vertical = 7.dp)
            .animateContentSize(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val selected = currentUrl.contains(item.match) ||
                (currentUrl.isBlank() && item.label == "Duck" && engine == "DuckDuckGo")
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (selected) Color.White.copy(alpha = 0.42f)
                        else Color.Transparent,
                    )
                    .clickable { onOpen(item.url) }
                    .padding(horizontal = 11.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    item.icon,
                    contentDescription = item.label,
                    tint = Color(0xFF0B1526),
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    item.label,
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = Color(0xFF0B1526),
                    maxLines = 1,
                )
            }
        }
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable { onMore() }
                .padding(horizontal = 11.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.MoreHoriz,
                contentDescription = "More browser tools",
                tint = Color(0xFF0B1526),
                modifier = Modifier.size(20.dp),
            )
            Text(
                "More",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF0B1526),
                maxLines = 1,
            )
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
                .background(Color(0xFF101A33))
                .clickable(enabled = false) {}
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                "Browser tools",
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Search engine (DuckDuckGo does not track you)",
                color = Color(0xFF9FB3D9),
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DuckDuckGo", "Google", "Bing", "Brave").forEach { e ->
                    val sel = e == engine
                    Text(
                        e,
                        color = if (sel) Color(0xFF0B1526) else Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (sel) Color(0xFF7FC4FF)
                                else Color.White.copy(alpha = 0.10f),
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
                    Icon(icon, contentDescription = null, tint = Color(0xFF7FC4FF),
                        modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(label, color = Color.White, fontSize = 15.sp)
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
                .background(Color(0xFF101A33))
                .clickable(enabled = false) {}
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Text(title, color = Color.White, fontSize = 17.sp,
                fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (items.isEmpty()) {
                Text("Nothing here yet.", color = Color(0xFF9FB3D9), fontSize = 14.sp)
            }
            items.forEach { u ->
                Text(
                    u,
                    color = Color(0xFFD7E6FF),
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
