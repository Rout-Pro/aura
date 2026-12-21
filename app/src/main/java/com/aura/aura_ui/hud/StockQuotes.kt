package com.aura.aura_ui.hud

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

// ============================================================================
// STOCK QUOTES (Iris v36) — real market quotes, no key needed.
// Primary: Yahoo Finance public chart endpoint (real price, currency,
// day change). Fallback: Stooq public CSV. Both are free public endpoints;
// only the ticker symbol is sent, never user data. If neither answers,
// the reply says so honestly — a remembered or invented price is NEVER
// spoken. Prices are delayed market data, labelled as such.
// ============================================================================

data class StockQuote(
    val symbol: String,
    val displayName: String,
    val price: Double,
    val currency: String,
    val changePercent: Double?,
    val dayHigh: Double?,
    val dayLow: Double?,
    val source: String,
) {
    val isUp: Boolean get() = (changePercent ?: 0.0) >= 0.0

    fun currencySymbol(): String = when (currency.uppercase(Locale.US)) {
        "INR" -> "₹"
        "USD" -> "$"
        "EUR" -> "€"
        "GBP" -> "£"
        else -> "$currency "
    }

    fun priceText(): String = currencySymbol() + formatPrice(price)

    fun changeText(): String {
        val pct = changePercent ?: return "day change unavailable"
        val arrow = if (pct >= 0) "▲" else "▼"
        return "$arrow ${formatPrice(abs(pct))}% today"
    }

    /** One clean card line. */
    fun cardLine(): String =
        "$displayName ($symbol) — ${priceText()} · ${changeText()}"

    /** Spoken Hinglish summary. */
    fun spoken(): String {
        val pct = changePercent
        val move = when {
            pct == null -> ""
            pct > 0.05 -> ", aaj ${formatPrice(pct)} percent upar hai"
            pct < -0.05 -> ", aaj ${formatPrice(abs(pct))} percent neeche hai"
            else -> ", aaj lagbhag flat hai"
        }
        val cur = if (currency.equals("INR", true)) "rupaye" else "dollar"
        return "$displayName ka rate ${formatPrice(price)} $cur hai$move. " +
            "Ye delayed market data hai, $source se abhi liya."
    }

    companion object {
        fun formatPrice(value: Double): String =
            if (abs(value) >= 1000) {
                String.format(Locale.US, "%,.2f", value)
            } else {
                String.format(Locale.US, "%.2f", value)
            }
    }
}

object StockQuotes {

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    /** Spoken name → real ticker. Indian names resolve to NSE (.NS). */
    internal val NAME_TO_SYMBOL: Map<String, String> = mapOf(
        // US / global
        "nvidia" to "NVDA", "apple" to "AAPL", "tesla" to "TSLA",
        "microsoft" to "MSFT", "google" to "GOOGL", "alphabet" to "GOOGL",
        "amazon" to "AMZN", "meta" to "META", "facebook" to "META",
        "netflix" to "NFLX", "amd" to "AMD", "intel" to "INTC",
        "broadcom" to "AVGO", "palantir" to "PLTR", "coinbase" to "COIN",
        "s&p" to "^GSPC", "snp" to "^GSPC", "sp500" to "^GSPC",
        "dow" to "^DJI", "nasdaq" to "^IXIC",
        "bitcoin" to "BTC-USD", "btc" to "BTC-USD",
        "ethereum" to "ETH-USD", "eth" to "ETH-USD",
        "gold" to "GC=F", "sona" to "GC=F", "silver" to "SI=F",
        "crude" to "CL=F", "oil" to "CL=F",
        // India (NSE)
        "nifty" to "^NSEI", "sensex" to "^BSESN", "bank nifty" to "^NSEBANK",
        "reliance" to "RELIANCE.NS", "tcs" to "TCS.NS", "infosys" to "INFY.NS",
        "infy" to "INFY.NS", "hdfc" to "HDFCBANK.NS", "hdfc bank" to "HDFCBANK.NS",
        "sbi" to "SBIN.NS", "icici" to "ICICIBANK.NS", "wipro" to "WIPRO.NS",
        "tata motors" to "TATAMOTORS.NS", "tata steel" to "TATASTEEL.NS",
        "adani" to "ADANIENT.NS", "zomato" to "ETERNAL.NS",
        "paytm" to "PAYTM.NS", "irctc" to "IRCTC.NS", "ongc" to "ONGC.NS",
        "itc" to "ITC.NS", "bharti airtel" to "BHARTIARTL.NS",
        "airtel" to "BHARTIARTL.NS", "maruti" to "MARUTI.NS",
        "bajaj finance" to "BAJFINANCE.NS", "lic" to "LICI.NS",
        "hal" to "HAL.NS", "jio" to "RELIANCE.NS",
    )

    private val DISPLAY_NAMES: Map<String, String> = mapOf(
        "^GSPC" to "S&P 500", "^DJI" to "Dow Jones", "^IXIC" to "Nasdaq",
        "^NSEI" to "Nifty 50", "^BSESN" to "Sensex", "^NSEBANK" to "Bank Nifty",
        "BTC-USD" to "Bitcoin", "ETH-USD" to "Ethereum",
        "GC=F" to "Gold", "SI=F" to "Silver", "CL=F" to "Crude Oil",
    )

    /**
     * Resolve what the user said ("nvidia", "NVDA", "reliance") to a ticker,
     * or null when nothing ticker-like is present.
     */
    fun resolveSymbol(raw: String): String? {
        val clean = raw.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9 .^=&-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (clean.isBlank()) return null
        NAME_TO_SYMBOL[clean]?.let { return it }
        // Multi-word: longest known name contained in the phrase wins.
        NAME_TO_SYMBOL.entries
            .filter { (name, _) -> " $clean ".contains(" $name ") }
            .maxByOrNull { it.key.length }
            ?.let { return it.value }
        // Raw ticker: single token, letters/digits with optional suffix.
        val token = clean.replace(" ", "")
        if (token.matches(Regex("[a-z0-9^][a-z0-9.\\-=&]{0,14}")) &&
            token.any { it.isLetter() }
        ) {
            return token.uppercase(Locale.US)
        }
        return null
    }

    fun displayName(symbol: String): String =
        DISPLAY_NAMES[symbol] ?: symbol.removeSuffix(".NS").removeSuffix(".BO")

    /** Fetch one real quote; null = no source answered (say so honestly). */
    suspend fun quote(symbol: String): StockQuote? = withContext(Dispatchers.IO) {
        quoteFromYahoo(symbol)
            // Unknown bare ticker may be an NSE listing: try .NS once.
            ?: if (!symbol.contains('.') && !symbol.startsWith("^") &&
                !symbol.contains('-') && !symbol.contains('=')
            ) {
                quoteFromYahoo("$symbol.NS")
            } else {
                null
            }
            ?: quoteFromStooq(symbol)
    }

    suspend fun quotes(symbols: List<String>): List<StockQuote> =
        symbols.distinct().take(8).mapNotNull { quote(it) }

    private fun quoteFromYahoo(symbol: String): StockQuote? = runCatching {
        val encoded = URLEncoder.encode(symbol, "UTF-8")
        val request = Request.Builder()
            .url(
                "https://query1.finance.yahoo.com/v8/finance/chart/$encoded" +
                    "?interval=1d&range=5d",
            )
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Sora/36")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            parseYahoo(symbol, body)
        }
    }.getOrNull()

    /** Pure parser (unit-tested) for the Yahoo chart response. */
    internal fun parseYahoo(requestedSymbol: String, body: String): StockQuote? =
        runCatching {
            val result = JSONObject(body)
                .getJSONObject("chart")
                .getJSONArray("result")
                .getJSONObject(0)
            val meta = result.getJSONObject("meta")
            val price = meta.optDouble("regularMarketPrice", Double.NaN)
            if (price.isNaN() || price <= 0.0) return null
            val symbol = meta.optString("symbol").ifBlank { requestedSymbol }
            val prevClose = meta.optDouble("chartPreviousClose", Double.NaN)
                .takeIf { !it.isNaN() && it > 0 }
                ?: meta.optDouble("previousClose", Double.NaN)
                    .takeIf { !it.isNaN() && it > 0 }
            val changePct = meta.optDouble("regularMarketChangePercent", Double.NaN)
                .takeIf { !it.isNaN() }
                ?: prevClose?.let { (price - it) / it * 100.0 }
            StockQuote(
                symbol = symbol,
                displayName = displayName(symbol),
                price = price,
                currency = meta.optString("currency").ifBlank { "USD" },
                changePercent = changePct,
                dayHigh = meta.optDouble("regularMarketDayHigh", Double.NaN)
                    .takeIf { !it.isNaN() },
                dayLow = meta.optDouble("regularMarketDayLow", Double.NaN)
                    .takeIf { !it.isNaN() },
                source = "Yahoo Finance",
            )
        }.getOrNull()

    private fun quoteFromStooq(symbol: String): StockQuote? = runCatching {
        val stooqSymbol = when {
            symbol.endsWith(".NS") -> symbol.removeSuffix(".NS").lowercase() + ".in"
            symbol.startsWith("^") || symbol.contains('-') || symbol.contains('=') ->
                return null
            else -> symbol.lowercase() + ".us"
        }
        val request = Request.Builder()
            .url("https://stooq.com/q/l/?s=$stooqSymbol&f=sd2t2ohlcv&h&e=csv")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) Sora/36")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            parseStooq(symbol, body)
        }
    }.getOrNull()

    /** Pure parser (unit-tested) for Stooq CSV: Symbol,Date,Time,O,H,L,C,V. */
    internal fun parseStooq(symbol: String, csv: String): StockQuote? {
        val lines = csv.trim().lines()
        if (lines.size < 2) return null
        val cols = lines[1].split(",")
        if (cols.size < 7) return null
        val open = cols[3].toDoubleOrNull() ?: return null
        val close = cols[6].toDoubleOrNull() ?: return null
        if (close <= 0.0) return null
        return StockQuote(
            symbol = symbol,
            displayName = displayName(symbol),
            price = close,
            currency = if (symbol.endsWith(".NS")) "INR" else "USD",
            changePercent = if (open > 0) (close - open) / open * 100.0 else null,
            dayHigh = cols[4].toDoubleOrNull(),
            dayLow = cols[5].toDoubleOrNull(),
            source = "Stooq",
        )
    }

    /** Spoken comparison of two or more quotes. */
    fun compareSpoken(quotes: List<StockQuote>): String {
        if (quotes.isEmpty()) {
            return "Abhi stock rate nahi mil paya — market data source ne jawab " +
                "nahi diya. Thodi der baad phir poochhna, main purana rate " +
                "taaza kehkar nahi bataungi."
        }
        val lines = quotes.joinToString(" ") { q ->
            val pct = q.changePercent
            val move = when {
                pct == null -> ""
                pct > 0.05 -> " (${StockQuote.formatPrice(pct)} percent upar)"
                pct < -0.05 -> " (${StockQuote.formatPrice(abs(pct))} percent neeche)"
                else -> " (flat)"
            }
            "${q.displayName} ${q.priceText()}$move."
        }
        val best = quotes.mapNotNull { q -> q.changePercent?.let { q to it } }
            .maxByOrNull { it.second }
        val verdict = if (quotes.size > 1 && best != null) {
            " Aaj sabse strong ${best.first.displayName} hai."
        } else {
            ""
        }
        return "$lines$verdict Ye delayed market data hai."
    }
}

/** Watchlist symbols, saved on-device (plain prefs — symbols are not secrets). */
object WatchlistStore {
    private const val PREFS = "iris_hud"
    private const val KEY = "stock_watchlist"
    const val MAX = 12

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun symbols(context: Context): List<String> =
        prefs(context).getString(KEY, "")
            ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: emptyList()

    /** Returns true when the symbol is on the list after the call. */
    fun add(context: Context, symbol: String): Boolean {
        val current = symbols(context)
        if (symbol in current) return true
        if (current.size >= MAX) return false
        prefs(context).edit()
            .putString(KEY, (current + symbol).joinToString(","))
            .apply()
        return true
    }

    fun remove(context: Context, symbol: String): Boolean {
        val current = symbols(context)
        if (symbol !in current) return false
        prefs(context).edit()
            .putString(KEY, (current - symbol).joinToString(","))
            .apply()
        return true
    }
}
