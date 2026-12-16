package com.aura.aura_ui.hud

import android.content.Context
import android.content.Intent
import com.aura.aura_ui.agent.hitl.AskUserBroker
import com.aura.aura_ui.agent.hitl.confirmViaAskUser
import com.aura.aura_ui.guardian.VoiceGuardianStore
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.ui.theme.OrbTheme
import com.aura.aura_ui.ui.theme.OrbThemePrefs
import java.util.Locale

// ============================================================================
// HUD COMMANDS (Iris v36) — deterministic voice/chat handling for the
// command-core capabilities: stocks, daily briefing, calendar, YouTube,
// Gmail status, meeting notes, HUD Core theme, Voice Guardian owner-only.
// Claimed BEFORE the generic feature/agent lanes with tight patterns only,
// so ordinary conversation is never hijacked. Every answer is real data
// or an honest NOT CONFIGURED — never invented.
// ============================================================================

object HudCommands {

    private const val CONFIRM_TIMEOUT_MS = 60_000L

    suspend fun tryHandle(context: Context, goal: String): String? {
        val app = context.applicationContext
        val g = normalize(goal)
        if (g.isBlank()) return null

        hudThemeCommand(app, g)?.let { return it }
        voiceGuardianCommand(app, g)?.let { return it }
        if (isCommandCenterCommand(g)) {
            status("Opening HUD Command Center")
            return if (openShortcut(app, "hud_center")) {
                "HUD Command Center khol diya, Boss — stocks, briefing, " +
                    "calendar, YouTube, meeting notes, sab ek jagah, asal " +
                    "status ke saath."
            } else {
                "HUD Command Center yahan hai: Agent → Command Center → " +
                    "HUD Command Center."
            }
        }
        if (isMeetingCommand(g)) {
            status("Opening Meeting Notes")
            val opened = openShortcut(app, "hud_center")
            return if (opened) {
                "Meeting Notes HUD Command Center mein khol diya. Wahan " +
                    "\"Start meeting\" dabao — laal REC nishan ke saath " +
                    "transcript banta rahega, chhupkar kuch record nahi hota."
            } else {
                "Meeting Notes HUD Command Center mein hai: Agent → " +
                    "Command Center → HUD Command Center → Meeting Notes."
            }
        }
        if (isGmailCommand(g)) {
            status("Gmail status")
            return gmailReply()
        }
        calendarAddCommand(app, goal, g)?.let { return it }
        if (isCalendarTodayCommand(g)) {
            status("Reading today's calendar")
            return CalendarAwareness.spokenToday(app)
        }
        if (isBriefingCommand(g)) {
            status("Building daily briefing")
            val briefing = DailyBriefing.build(app)
            return briefing.spokenText
        }
        youtubeCommand(app, goal, g)?.let { return it }
        stockCommand(app, g)?.let { return it }
        return null
    }

    internal fun normalize(goal: String): String = goal.lowercase(Locale.US)
        .replace(Regex("[^a-z0-9 .^=&@-]"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    // ── HUD Core theme ───────────────────────────────────────────────────

    private fun hudThemeCommand(context: Context, g: String): String? {
        val hudWords = listOf(
            "hud core", "hud orb", "command core", "orange core",
            "hud theme", "hud look",
        )
        if (hudWords.none { it in g }) return null
        val onWords = listOf("on karo", "on kar do", "lagao", "laga do", "chalu", "set karo", "dikhao")
        val offWords = listOf("off karo", "band karo", "hatao", "wapas")
        return when {
            offWords.any { it in g } -> {
                OrbThemePrefs.setTheme(context, OrbTheme.CHARACTER)
                status("Character Orb restored")
                "HUD Core band kar diya — Character Orb wapas aa gayi."
            }
            onWords.any { it in g } || g in hudWords -> {
                OrbThemePrefs.setTheme(context, OrbTheme.HUD_CORE)
                status("HUD Core Orb on")
                "HUD Core Orb laga diya, Boss — orange core, neele-orange " +
                    "ghoomte rings. Home par dikhega; sunne par hara, " +
                    "sochne par tez, bolne par awaaz ke saath pulse karega."
            }
            else -> null
        }
    }

    // ── Voice Guardian owner-only ────────────────────────────────────────

    private fun voiceGuardianCommand(context: Context, g: String): String? {
        val ownerPhrases = listOf(
            "sirf meri awaaz suno", "sirf meri awaz suno",
            "sirf meri awaaz sunna", "owner only", "voice guardian on",
            "meri awaaz pehchano",
        )
        val offPhrases = listOf(
            "voice guardian off", "voice guardian band",
            "sirf meri awaaz band",
        )
        return when {
            offPhrases.any { it in g } -> {
                val store = VoiceGuardianStore.create(context)
                store.enabled = false
                status("Voice Guardian off")
                "Voice Guardian band kar diya. Ab consequential commands " +
                    "bina awaaz-check ke chalenge — dhyaan rakhna."
            }
            ownerPhrases.any { it in g } -> {
                val store = VoiceGuardianStore.create(context)
                if (store.enrolled) {
                    store.enabled = true
                    status("Voice Guardian on")
                    "Ho gaya, Boss — ab sirf tumhari awaaz par bade " +
                        "commands chalenge. Doosri awaaz par main pehle " +
                        "verify karungi."
                } else {
                    val opened = openShortcut(context, "voice_guardian")
                    status("Voice enrolment needed")
                    "Pehle tumhari awaaz enrol karni hogi, tabhi main " +
                        "pehchan paungi. " + if (opened) {
                        "Voice Guardian screen khol diya — wahan 3 chhote " +
                            "sample record karo, phir toggle ON kar do."
                    } else {
                        "Settings → Voice Guardian mein 3 chhote sample " +
                            "record karo, phir toggle ON kar do."
                    }
                }
            }
            else -> null
        }
    }

    // ── Navigation / status commands ─────────────────────────────────────

    internal fun isCommandCenterCommand(g: String): Boolean {
        val phrases = listOf(
            "command center kholo", "command center open", "hud kholo",
            "hud center", "hud command center", "command centre kholo",
        )
        return phrases.any { it in g }
    }

    internal fun isMeetingCommand(g: String): Boolean {
        val phrases = listOf(
            "meeting notes", "meeting record", "meeting shuru",
            "meeting start", "meeting ki recording", "notes banao meeting",
        )
        return phrases.any { it in g }
    }

    internal fun isGmailCommand(g: String): Boolean {
        val phrases = listOf(
            "gmail", "email summary", "mail summary", "email check",
            "mail check", "inbox batao", "inbox check", "mere email",
            "meri email", "email batao", "mail batao",
        )
        return phrases.any { it in g }
    }

    private fun gmailReply(): String =
        "Gmail abhi NOT CONFIGURED hai, Boss — inbox padhne ke liye Google " +
            "account ka OAuth sign-in chahiye, jo Iris ke paas abhi nahi hai. " +
            "Main nakli inbox nahi dikhaungi. HUD Command Center ke Gmail " +
            "card mein poori guide hai; tab tak \"Gmail kholo\" bolkar app " +
            "mein mail dekh sakte ho."

    internal fun isBriefingCommand(g: String): Boolean {
        val phrases = listOf(
            "daily briefing", "morning digest", "morning briefing",
            "aaj ka briefing", "aaj ki briefing", "briefing sunao",
            "briefing batao", "briefing do", "subah ki briefing",
            "din ki shuruaat", "aaj ka digest", "digest sunao",
        )
        return phrases.any { it in g }
    }

    internal fun isCalendarTodayCommand(g: String): Boolean {
        val phrases = listOf(
            "aaj kya hai", "aaj ke events", "aaj ka schedule",
            "calendar batao", "calendar dikhao", "mera schedule",
            "aaj koi meeting", "kal kya hai", "calendar mein kya hai",
            "calendar me kya hai",
        )
        return phrases.any { it in g }
    }

    // ── Calendar add (confirmation first) ────────────────────────────────

    private suspend fun calendarAddCommand(
        context: Context,
        goal: String,
        g: String,
    ): String? {
        val parsed = CalendarAwareness.parseAddEvent(
            goal, System.currentTimeMillis(),
        ) ?: return null
        if (!CalendarAwareness.hasWritePermission(context)) {
            status("Calendar permission needed")
            openShortcut(context, "hud_center")
            return "Calendar mein event daalne ki permission abhi OFF hai. " +
                "HUD Command Center ke Calendar card se permission ON karo, " +
                "phir dobara bolo — main bina permission ke event nahi daalungi."
        }
        status("Calendar: confirmation")
        val yes = confirmViaAskUser(AskUserBroker.shared, CONFIRM_TIMEOUT_MS)(
            "Calendar mein ye event daalun? \"${parsed.title}\" — " +
                "${CalendarAwareness.whenLabel(parsed.beginMs)}, ek ghante ke liye. " +
                "Haan bolo to daal dungi, bina haan ke kuch nahi badlega.",
        )
        if (!yes) {
            status("Calendar event not added")
            return "Theek hai, event nahi daala."
        }
        val added = CalendarAwareness.addEvent(
            context, parsed.title, parsed.beginMs,
        )
        return if (added) {
            status("Calendar event added")
            "Ho gaya, Boss — \"${parsed.title}\" " +
                "${CalendarAwareness.whenLabel(parsed.beginMs)} calendar " +
                "mein daal diya."
        } else {
            status("Calendar event failed")
            "Event daal nahi payi — phone ke calendar ne mana kar diya. " +
                "Calendar app mein ek calendar bana hai ya nahi, check karo."
        }
    }

    // ── YouTube ──────────────────────────────────────────────────────────

    private suspend fun youtubeCommand(
        context: Context,
        goal: String,
        g: String,
    ): String? {
        val statsPhrases = listOf(
            "channel ke subscribers", "channel stats", "youtube stats",
            "mere subscribers", "channel ka data", "channel batao",
            "subscribers kitne", "views kitne",
        )
        if (statsPhrases.any { it in g }) {
            status("Reading YouTube channel stats")
            return when (val result = YouTubeHub.channelStats(context)) {
                is YouTubeHub.StatsResult.Ok -> result.stats.spoken()
                is YouTubeHub.StatsResult.NotConfigured -> result.message
                is YouTubeHub.StatsResult.Failed -> result.message
            }
        }
        if ("youtube" !in g) return null
        val openWords = listOf("kholo", "khol do", "open", "chalao youtube")
        val playWords = listOf("chalao", "chala do", "play karo", "play")
        val searchWords = listOf("search karo", "search", "dhundo", "dhoondo")
        val query = extractYouTubeQuery(goal)
        return when {
            playWords.any { it in g } && query.isNotBlank() -> {
                status("Playing on YouTube")
                YouTubeHub.play(context, query)
            }
            searchWords.any { it in g } && query.isNotBlank() -> {
                status("Searching YouTube")
                if (YouTubeHub.search(context, query)) {
                    "YouTube par \"$query\" search khol diya."
                } else {
                    "YouTube khul nahi paya — app installed hai ya nahi, check karo."
                }
            }
            openWords.any { it in g } || g == "youtube" -> {
                status("Opening YouTube")
                if (YouTubeHub.openApp(context)) {
                    "YouTube khol diya, Boss."
                } else {
                    "YouTube khul nahi paya — app installed hai ya nahi, check karo."
                }
            }
            query.isNotBlank() && listOf("par", "pe", "mein", "me").any { " $it " in " $g " } -> {
                status("Searching YouTube")
                if (YouTubeHub.search(context, query)) {
                    "YouTube par \"$query\" khol diya."
                } else {
                    "YouTube khul nahi paya."
                }
            }
            else -> null
        }
    }

    /** "youtube par free fire short chalao" → "free fire short". */
    internal fun extractYouTubeQuery(goal: String): String {
        var q = normalize(goal)
        val strip = listOf(
            "youtube par", "youtube pe", "youtube mein", "youtube me",
            "youtube", "chalao", "chala do", "play karo", "play",
            "search karo", "search", "dhundo", "dhoondo", "kholo",
            "khol do", "open karo", "open", "video", "iris", "please",
            "ek", "mujhe", "mere liye",
        )
        // Longest first so "youtube par" goes before "youtube".
        strip.sortedByDescending { it.length }.forEach { phrase ->
            q = " $q ".replace(" $phrase ", " ").trim()
        }
        return q.replace(Regex("\\s+"), " ").trim()
    }

    // ── Stocks ───────────────────────────────────────────────────────────

    private suspend fun stockCommand(context: Context, g: String): String? {
        // Watchlist add/remove/list.
        if ("watchlist" in g) {
            val symbol = StockQuotes.resolveSymbol(
                g.replace("watchlist", " ")
                    .replace(Regex("\\b(add|remove|hatao|daalo|mein|me|karo|kar|do|dikhao|batao|meri|mera)\\b"), " "),
            )
            return when {
                listOf("remove", "hatao", "nikalo").any { it in g } -> {
                    if (symbol == null) {
                        "Kaunsa stock watchlist se hataun? Naam bolo, jaise " +
                            "\"NVDA watchlist se hatao\"."
                    } else if (WatchlistStore.remove(context, symbol)) {
                        status("Watchlist updated")
                        "${StockQuotes.displayName(symbol)} watchlist se hata diya."
                    } else {
                        "${StockQuotes.displayName(symbol)} watchlist mein tha hi nahi."
                    }
                }
                listOf("add", "daalo", "lagao").any { it in g } -> {
                    if (symbol == null) {
                        "Kaunsa stock watchlist mein daalun? Naam bolo, jaise " +
                            "\"Nvidia watchlist mein add karo\"."
                    } else if (WatchlistStore.add(context, symbol)) {
                        status("Watchlist updated")
                        "${StockQuotes.displayName(symbol)} watchlist mein add " +
                            "kar diya. \"Stock report batao\" bolne par sabke " +
                            "rate ek saath milenge."
                    } else {
                        "Watchlist full hai (${WatchlistStore.MAX} stock) — " +
                            "pehle ek hatao."
                    }
                }
                else -> {
                    val symbols = WatchlistStore.symbols(context)
                    if (symbols.isEmpty()) {
                        "Watchlist khaali hai. Bolo \"Nvidia watchlist mein " +
                            "add karo\" to main shuru kar dungi."
                    } else {
                        status("Reading watchlist")
                        val quotes = StockQuotes.quotes(symbols)
                        if (quotes.isEmpty()) {
                            "Watchlist mein ${symbols.joinToString(", ")} hai, " +
                                "lekin abhi rate nahi mil paya — market data " +
                                "source ne jawab nahi diya."
                        } else {
                            StockQuotes.compareSpoken(quotes)
                        }
                    }
                }
            }
        }

        val stockWords = listOf(
            "stock", "share", "shares", "rate", "price", "bhav", "bhaav",
            "market", "nifty", "sensex",
        )
        val askWords = listOf(
            "batao", "kya hai", "kitna", "check", "report", "dikhao",
            "compare", "vs", "versus", "ka rate", "ki price", "ka bhav",
            "ka bhaav", "upar hai", "neeche hai",
        )
        val isStockAsk = stockWords.any { it in g } && askWords.any { it in g }
        if (!isStockAsk) return null

        // Compare: "NVDA aur AAPL compare karo" / "reliance vs tcs rate"
        if (listOf("compare", "vs", "versus", "aur").any { " $it " in " $g " }) {
            val parts = g.split(Regex("\\b(compare karo|compare|vs|versus|aur)\\b"))
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val symbols = parts.mapNotNull { part ->
                StockQuotes.resolveSymbol(cleanStockPhrase(part))
            }.distinct()
            if (symbols.size >= 2) {
                status("Comparing stocks")
                val quotes = StockQuotes.quotes(symbols)
                return if (quotes.isEmpty()) {
                    StockQuotes.compareSpoken(emptyList())
                } else {
                    StockQuotes.compareSpoken(quotes)
                }
            }
        }

        // Whole watchlist / market report.
        if (listOf("stock report", "market report", "market batao", "stocks batao")
                .any { it in g }
        ) {
            val symbols = WatchlistStore.symbols(context)
                .ifEmpty { listOf("^NSEI", "^GSPC", "NVDA") }
            status("Building stock report")
            val quotes = StockQuotes.quotes(symbols)
            return if (quotes.isEmpty()) {
                StockQuotes.compareSpoken(emptyList())
            } else {
                "Stock report: " + StockQuotes.compareSpoken(quotes)
            }
        }

        val symbol = StockQuotes.resolveSymbol(cleanStockPhrase(g))
            ?: return "Kaunse stock ka rate bataun? Naam ya ticker bolo — " +
                "jaise \"Nvidia ka rate\", \"Reliance share price\", ya \"Nifty batao\"."
        status("Fetching ${StockQuotes.displayName(symbol)} quote")
        val quote = StockQuotes.quote(symbol)
        return quote?.spoken()
            ?: "\"${StockQuotes.displayName(symbol)}\" ka rate abhi nahi mil " +
            "paya — market data source ne jawab nahi diya, ya ticker galat " +
            "hai. Sahi ticker bolo, jaise NVDA, RELIANCE, TCS."
    }

    private fun cleanStockPhrase(g: String): String {
        var t = " $g "
        val strip = listOf(
            "stock", "share", "shares", "rate", "price", "bhav", "bhaav",
            "market", "batao", "kya hai", "kitna hai", "kitna", "check karo",
            "check", "report", "dikhao", "ka", "ki", "ke", "aaj", "abhi",
            "iris", "please", "mujhe", "upar hai", "neeche hai",
        )
        strip.sortedByDescending { it.length }.forEach { phrase ->
            t = t.replace(" $phrase ", " ")
        }
        return t.replace(Regex("\\s+"), " ").trim()
    }

    // ── Helpers ──────────────────────────────────────────────────────────

    private fun openShortcut(context: Context, shortcut: String): Boolean =
        runCatching {
            context.startActivity(
                Intent(context, com.aura.aura_ui.MainActivity::class.java)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    )
                    .putExtra("shortcut", shortcut),
            )
            true
        }.getOrDefault(false)

    private fun status(text: String) {
        AgentStatusRegistry.setBeat(
            AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.DONE, text),
        )
    }
}
