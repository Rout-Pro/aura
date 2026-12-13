package com.aura.aura_ui.mcp.bridge

/**
 * How well a name someone said matches an installed app — shared by `launch_app`/`lookup_app`
 * ([AppDeviceBridge.lookupApp]) and pre-task research, so the two cannot disagree about which
 * app "Google Maps" is.
 *
 * The package id is part of the app's name for this purpose. Launcher labels drop the brand
 * ("Maps", "Photos", "Messages") while people say it ("Google Maps"); the package keeps it
 * (`com.google.android.apps.maps`). Checking the label alone made `launch_app("Google Maps")`
 * fail on the 2026-09-24 Maps run and cost three extra model calls to recover.
 */
internal object AppNameMatch {

    private val SPLIT = Regex("""[^\p{L}\p{N}]+""")

    fun words(s: String): List<String> = s.lowercase().split(SPLIT).filter { it.isNotEmpty() }

    /**
     * 100 exact label · 80 label starts with it · 60 label contains it · 50 every word of it is a
     * word of the label or package · 45 near-miss spelling (STT/Hinglish) · 40 package contains
     * it · 0 no match. Fuzzy sits BELOW every exact tier so a real match always wins, and it is
     * strict (small edit distance on a long-enough name) so "not installed" is only said when
     * nothing is genuinely close.
     */
    fun score(query: String, label: String, packageName: String): Int {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return 0
        val l = label.lowercase()
        return when {
            l == needle -> 100
            l.startsWith(needle) -> 80
            needle in l -> 60
            coversAllWords(needle, label, packageName) -> 50
            isNearMiss(needle, l) -> 45
            needle in packageName.lowercase() -> 40
            else -> 0
        }
    }

    /**
     * Spoken-name near miss: spaces/punctuation ignored ("whats app" =
     * "WhatsApp", "you tube" = "YouTube"), common Hinglish/STT sound swaps
     * folded (ph→f, v→w, z→j), then a small Levenshtein budget scaled by
     * length ("instgram", "watsapp", "spotfy"). Short names get no budget —
     * "ola" must never fuzzy-match "ola"-adjacent strangers.
     */
    internal fun isNearMiss(query: String, label: String): Boolean {
        val q = fold(query)
        val l = fold(label)
        if (q.isEmpty() || l.isEmpty()) return false
        if (q == l) return true
        // Prefix ("insta" → Instagram) only for a single spoken word:
        // "google maps" must not prefix-match the app labelled "Google".
        if (q.length >= 4 && ' ' !in query.trim() && l.startsWith(q)) return true
        if (q.length >= 4 && q.startsWith(l) && q.length - l.length <= 2) return true
        val budget = when {
            q.length < 5 -> 0
            q.length < 8 -> 1
            else -> 2
        }
        if (budget == 0) return false
        return editDistance(q, l, budget) <= budget ||
            words(label).any { editDistance(q, fold(it), budget) <= budget }
    }

    private fun fold(s: String): String = s.lowercase()
        .filter { it.isLetterOrDigit() }
        .replace("ph", "f")
        .replace('v', 'w')
        .replace('z', 'j')

    /** Levenshtein with early exit once [budget] is exceeded. */
    internal fun editDistance(a: String, b: String, budget: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > budget) return budget + 1
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                rowMin = minOf(rowMin, cur[j])
            }
            if (rowMin > budget) return budget + 1
            prev = cur
        }
        return prev[b.length]
    }

    private fun coversAllWords(query: String, label: String, packageName: String): Boolean {
        val have = (words(label) + words(packageName)).toSet()
        return words(query).let { q -> q.isNotEmpty() && q.all { it in have } }
    }

    /** How many distinct words of [text] the app's label or package accounts for. */
    fun wordsCovered(text: String, label: String, packageName: String): Int {
        val have = (words(label) + words(packageName)).toSet()
        return words(text).toSet().count { it in have }
    }
}
