package com.aura.aura_ui.automation.registry

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import com.aura.aura_ui.agent.AppLinksPreamble
import com.aura.aura_ui.mcp.bridge.AppDeepLinkBridge
import com.aura.aura_ui.mcp.bridge.AppNameMatch
import com.aura.aura_ui.utils.AgentLogger
import com.aura.aura_ui.utils.HindiTextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * What kind of app this is, in the words a command or a prompt would use.
 * Heuristic only — it orders and labels the registry, it never gates an action.
 */
enum class AppCategory {
    SOCIAL, VIDEO, MESSAGING, BROWSER, AI, MUSIC, PHOTOS,
    SHOPPING, FINANCE, MAPS, PRODUCTIVITY, SYSTEM, OTHER,
}

/**
 * One thing AURA knows how to do inside an app without asking the model.
 *
 * [nodeLabels] are the accessibility text / content-description values the
 * control carries in the real app (primary route — labels survive layout
 * changes, coordinates do not). [deepLink] is set only where a stable,
 * documented link exists; it is fired through the existing
 * [AppDeepLinkBridge.openUri] allowlist, never raw. [requiresConfirmation]
 * marks public/destructive actions: the executor must get an explicit yes
 * from the user before touching them, every time.
 */
data class KnownAction(
    val id: String,
    val label: String,
    val nodeLabels: List<String> = emptyList(),
    val deepLink: String? = null,
    val requiresConfirmation: Boolean = false,
)

/** One launchable app on this phone, as the registry knows it. */
data class RegisteredApp(
    val label: String,
    val packageName: String,
    val category: AppCategory,
    val isSystemApp: Boolean,
    val versionName: String?,
    /** Spoken aliases ("insta", "yt") from [KnownApps]; empty for unknown apps. */
    val aliases: List<String> = emptyList(),
    /** In-app actions AURA can drive deterministically; empty for unknown apps. */
    val knownActions: List<KnownAction> = emptyList(),
    /** (label, uri-template) from AURA's curated deeplink catalog, when present. */
    val deepLinks: List<Pair<String, String>> = emptyList(),
) {
    fun action(id: String): KnownAction? = knownActions.firstOrNull { it.id == id }
}

/** Outcome of resolving a spoken app name against the registry. */
sealed interface AppResolution {
    data class Found(val app: RegisteredApp) : AppResolution

    /** Several apps match about equally well — the caller must ask, not guess. */
    data class Ambiguous(val candidates: List<RegisteredApp>) : AppResolution

    /** Nothing installed matches. Say so plainly; never launch a near miss. */
    data object NotInstalled : AppResolution
}

/**
 * The phone's launchable apps, discovered once and cached.
 *
 * ### Why this exists
 *
 * Three places used to re-derive "what is installed" independently —
 * `TaskResearch.launcherApps` per agent run, `AppDeviceBridge.lookupApp` per
 * tool call, and the model guessing from its training data (and cheerfully
 * launching apps the phone does not have). The registry is the one cached
 * answer, enriched with what AURA can actually *do* in each app
 * ([KnownApps]), and it feeds both the natural-language command layer and
 * the agent's turn-0 preamble.
 *
 * ### Visibility and cost
 *
 * Discovery is the same `ACTION_MAIN`/`CATEGORY_LAUNCHER` query the research
 * lane already used. No new permission: `QUERY_ALL_PACKAGES` is already
 * declared in the manifest for app-inventory scanning, and the launcher
 * query needs nothing beyond it. The scan runs on [Dispatchers.IO] under a
 * mutex and is cached for [CACHE_TTL_MS]; the main thread never scans.
 * AURA's own package is excluded — launching itself is never the task, and
 * the foreground preamble already covers "you are in AURA".
 */
class AppCapabilityRegistry private constructor(private val appContext: Context) {

    private val mutex = Mutex()

    @Volatile
    private var cache: List<RegisteredApp>? = null

    @Volatile
    private var cachedAtMs: Long = 0L

    /**
     * Bumped by [invalidate]. A scan that started before an install/
     * uninstall must not repopulate the cache with its stale result
     * after the invalidation landed — that resurrects exactly the
     * "installed nahi hai" lie the receiver exists to prevent.
     */
    private val generation = java.util.concurrent.atomic.AtomicLong(0L)

    /** The last scan, or null if none has run yet. Never blocks, never scans. */
    fun cachedOrNull(): List<RegisteredApp>? = cache

    /**
     * Drop the cached scan. Called by [AppPackageChangeReceiver] on
     * PACKAGE_ADDED/REMOVED/REPLACED so an install or uninstall is visible
     * to the very next command instead of up to [CACHE_TTL_MS] later.
     */
    fun invalidate() {
        generation.incrementAndGet()
        cache = null
        cachedAtMs = 0L
    }

    fun byPackage(packageName: String): RegisteredApp? =
        cache?.firstOrNull { it.packageName == packageName }

    /**
     * Every launchable app, from cache when fresh. [forceRefresh] rescans —
     * used after a resolution miss, so an app installed a minute ago is found
     * instead of reported missing off a stale cache.
     */
    suspend fun apps(forceRefresh: Boolean = false): List<RegisteredApp> {
        val fresh = cache?.takeIf {
            !forceRefresh && System.currentTimeMillis() - cachedAtMs < CACHE_TTL_MS
        }
        if (fresh != null) return fresh
        return mutex.withLock {
            // Re-check inside the lock: a concurrent caller may have just scanned.
            val again = cache?.takeIf {
                !forceRefresh && System.currentTimeMillis() - cachedAtMs < CACHE_TTL_MS
            }
            if (again != null) return@withLock again
            val scanGeneration = generation.get()
            val scanned = withContext(Dispatchers.IO) { scan() }
            // A failed/empty scan must not poison a good cache (package manager
            // hiccups happen); only replace when the scan found something, or
            // there was nothing to lose. A scan invalidated mid-flight is
            // stale by definition and is returned but never cached.
            if (generation.get() == scanGeneration &&
                (scanned.isNotEmpty() || cache == null)
            ) {
                cache = scanned
                cachedAtMs = System.currentTimeMillis()
            }
            if (generation.get() == scanGeneration) cache ?: scanned else scanned
        }
    }

    /**
     * Resolve a spoken name ("instagram", "insta", "google maps") to an app.
     *
     * Scoring reuses [AppNameMatch] — the same tiers `launch_app`/`lookup_app`
     * use, so the command layer and the tool layer cannot disagree about
     * which app a name means — with [KnownApps] aliases scored as exact
     * labels. A tie at the top is [AppResolution.Ambiguous], not a coin flip.
     */
    suspend fun resolve(query: String): AppResolution {
        val needle = normalizeQuery(query)
        if (needle.isEmpty()) return AppResolution.NotInstalled
        var result = resolveIn(apps(), needle)
        if (result is AppResolution.NotInstalled) {
            // One rescan before declaring it missing: installs are exactly the
            // change a 5-minute cache is blind to.
            result = resolveIn(apps(forceRefresh = true), needle)
        }
        return result
    }

    private fun scan(): List<RegisteredApp> = runCatching {
        val pm = appContext.packageManager
        val catalog = runCatching {
            appContext.assets.open(AppDeepLinkBridge.CATALOG_ASSET).bufferedReader().use { it.readText() }
        }.getOrNull()
        pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0,
        ).distinctBy { it.activityInfo.packageName }
            .filter { it.activityInfo.packageName != appContext.packageName }
            .map { ri ->
                val pkg = ri.activityInfo.packageName
                val info = runCatching { pm.getApplicationInfo(pkg, 0) }.getOrNull()
                val label = ri.loadLabel(pm).toString().trim().ifBlank { pkg }
                RegisteredApp(
                    label = label,
                    packageName = pkg,
                    category = KnownApps.categoryFor(label, pkg) ?: categorize(
                        packageName = pkg,
                        label = label,
                        androidCategory = info?.category,
                        isSystemApp = info?.let { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 } ?: false,
                    ),
                    isSystemApp = info?.let { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 } ?: false,
                    versionName = runCatching { pm.getPackageInfo(pkg, 0).versionName }.getOrNull(),
                    aliases = KnownApps.aliasesFor(label, pkg),
                    knownActions = KnownApps.actionsFor(label, pkg),
                    deepLinks = catalog?.let { AppLinksPreamble.catalogEntries(it, pkg) } ?: emptyList(),
                )
            }
            .sortedWith(compareBy({ it.category.ordinal }, { it.label.lowercase() }))
    }.getOrElse { t ->
        AgentLogger.Auto.w("App registry scan failed: ${t.message}")
        emptyList()
    }

    companion object {
        /** Long enough to make per-command resolution free, short enough to see installs. */
        const val CACHE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_AMBIGUOUS_CANDIDATES = 4

        /**
         * Exact spoken alias. Deliberately BELOW exact label (100): when the
         * user says "file manager", the app actually labelled File Manager
         * must beat Files (which merely lists it as an alias), and "browser"
         * must open Browser, not Chrome. At 100 both tied and the winner was
         * scan order.
         */
        const val ALIAS_SCORE = 95

        /**
         * Weakest score that still counts as a match. AppNameMatch's 30
         * (mid-word substring) ranks but never resolves: "app kholo" is not
         * a WhatsApp command.
         */
        const val MIN_MATCH_SCORE = 40

        /** Spoken query → the form matching uses (lowercase, Devanagari folded). */
        fun normalizeQuery(query: String): String =
            HindiTextNormalizer.toRoman(query.trim().lowercase())

        /**
         * Every app scoring at least [MIN_MATCH_SCORE] for [query], best
         * first. THE one matcher: the command layer ([resolveIn]) and the
         * agent's `lookup_app` tool both rank through here, so they cannot
         * disagree about which app a spoken name means. Pure — the 64-app
         * fixture tests run against exactly this code.
         */
        fun ranked(apps: List<RegisteredApp>, query: String): List<Pair<Int, RegisteredApp>> {
            val needle = normalizeQuery(query)
            if (needle.isEmpty()) return emptyList()
            return apps.mapNotNull { app ->
                val score = maxOf(
                    AppNameMatch.score(needle, app.label, app.packageName),
                    when {
                        // Aliases are compared in the same folded form as the
                        // query: a catalog alias written "WhatsApp" or in
                        // Devanagari must still exact-match the folded needle.
                        app.aliases.any { normalizeQuery(it) == needle } -> ALIAS_SCORE
                        // Hinglish spelling of an alias ("yutub" is an alias
                        // itself now, but "instagarm" vs alias "instagram"
                        // should still land) — fuzzy tier, never above exact.
                        app.aliases.any {
                            AppNameMatch.isNearMiss(needle, normalizeQuery(it))
                        } -> 45
                        else -> 0
                    },
                )
                if (score < MIN_MATCH_SCORE) null else score to app
            }.sortedWith(
                compareByDescending<Pair<Int, RegisteredApp>> { it.first }
                    .thenBy { it.second.label.lowercase() }
                    .thenBy { it.second.packageName },
            )
        }

        /** Resolve [query] against a fixed app list. Pure; see [ranked]. */
        fun resolveIn(apps: List<RegisteredApp>, query: String): AppResolution {
            val scored = ranked(apps, query)
            if (scored.isEmpty()) return AppResolution.NotInstalled
            val best = scored.first().first
            val top = scored.takeWhile { it.first == best }.map { it.second }
            // An exact-label/alias hit is unambiguous even if a weaker match
            // exists; only a tie at the winning score needs the user to choose.
            return if (top.size == 1) {
                AppResolution.Found(top.first())
            } else {
                AppResolution.Ambiguous(top.take(MAX_AMBIGUOUS_CANDIDATES))
            }
        }

        @Volatile
        private var sharedInstance: AppCapabilityRegistry? = null

        fun shared(context: Context): AppCapabilityRegistry =
            sharedInstance ?: synchronized(this) {
                sharedInstance ?: AppCapabilityRegistry(context.applicationContext)
                    .also { sharedInstance = it }
            }

        /**
         * Category from Android's own `ApplicationInfo.category` when the app
         * declares one, else package/label keywords, else system/other.
         * Pure — unit-tested in `AppCapabilityRegistryTest`.
         */
        fun categorize(
            packageName: String,
            label: String,
            androidCategory: Int?,
            isSystemApp: Boolean,
        ): AppCategory {
            when (androidCategory) {
                ApplicationInfo.CATEGORY_SOCIAL -> return AppCategory.SOCIAL
                ApplicationInfo.CATEGORY_VIDEO -> return AppCategory.VIDEO
                ApplicationInfo.CATEGORY_AUDIO -> return AppCategory.MUSIC
                ApplicationInfo.CATEGORY_IMAGE -> return AppCategory.PHOTOS
                ApplicationInfo.CATEGORY_MAPS -> return AppCategory.MAPS
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> return AppCategory.PRODUCTIVITY
                ApplicationInfo.CATEGORY_NEWS -> return AppCategory.OTHER
            }
            val hay = "$packageName $label".lowercase()
            return when {
                KEYWORDS_AI.any { it in hay } -> AppCategory.AI
                KEYWORDS_MESSAGING.any { it in hay } -> AppCategory.MESSAGING
                KEYWORDS_BROWSER.any { it in hay } -> AppCategory.BROWSER
                KEYWORDS_VIDEO.any { it in hay } -> AppCategory.VIDEO
                KEYWORDS_MUSIC.any { it in hay } -> AppCategory.MUSIC
                KEYWORDS_SHOPPING.any { it in hay } -> AppCategory.SHOPPING
                KEYWORDS_FINANCE.any { it in hay } -> AppCategory.FINANCE
                KEYWORDS_PHOTOS.any { it in hay } -> AppCategory.PHOTOS
                isSystemApp -> AppCategory.SYSTEM
                else -> AppCategory.OTHER
            }
        }

        private val KEYWORDS_MESSAGING = listOf(
            "whatsapp", "telegram", "messenger", "signal", "messages", "messaging", ".sms", "chat",
        )
        private val KEYWORDS_BROWSER = listOf("chrome", "firefox", "browser", "brave", "opera", "edge")
        private val KEYWORDS_AI = listOf("chatgpt", "openai", "gemini", "bard", "claude", "copilot", "perplexity")
        private val KEYWORDS_VIDEO = listOf("youtube", "netflix", "hotstar", "primevideo", "video", "reels", "tiktok")
        private val KEYWORDS_MUSIC = listOf("spotify", "music", "gaana", "wynk", "jiosaavn", "saavn")
        private val KEYWORDS_SHOPPING = listOf(
            "amazon", "flipkart", "myntra", "meesho", "ajio", "shop", "store", "mart",
        )
        private val KEYWORDS_FINANCE = listOf(
            "paytm", "phonepe", "gpay", "googlepay", "bank", "upi", "wallet", "bhim",
        )
        private val KEYWORDS_PHOTOS = listOf("photos", "gallery", "camera")
    }
}
