package com.aura.aura_ui.mcp.bridge

import com.aura.aura_ui.utils.HindiTextNormalizer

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
     * 100 exact label · 95 exact spoken alias (scored by the registry, not
     * here) · 80 label starts with it · 60 label contains it at a word
     * boundary · 50 every word of it is a word of the label or package ·
     * 45 near-miss spelling (STT/Hinglish) · 40 package contains it ·
     * 30 mid-word substring · 0 no match.
     *
     * The 30 tier exists so ranking can still see a weak relation, but it is
     * below the registry's match threshold: "app" inside "WhatsApp" must
     * never launch WhatsApp on "app kholo". A substring only earns 60 when
     * it stands as its own word ("max" in "Free Fire MAX").
     *
     * Fuzzy sits BELOW every exact tier so a real match always wins, and it
     * is strict (small edit distance on a long-enough name) so "not
     * installed" is only said when nothing is genuinely close. Devanagari
     * queries/labels are folded to Roman first ("इंस्टाग्राम" = Instagram).
     */
    fun score(query: String, label: String, packageName: String): Int {
        val needle = HindiTextNormalizer.toRoman(query.trim().lowercase())
        if (needle.isEmpty()) return 0
        val l = HindiTextNormalizer.toRoman(label.lowercase())
        return when {
            l == needle -> 100
            l.startsWith(needle) -> 80
            containsAtWordBoundary(l, needle) -> 60
            coversAllWords(needle, l, packageName) -> 50
            isNearMiss(needle, l) -> 45
            // Package substring needs a real fragment: "app" occurs inside
            // every com.google.android.apps.* package and must match none.
            needle.length >= 4 && needle in packageName.lowercase() -> 40
            needle in l -> 30
            else -> 0
        }
    }

    /** [needle] occurs in [label] as a whole word (or whole multi-word run). */
    internal fun containsAtWordBoundary(label: String, needle: String): Boolean {
        var from = 0
        while (true) {
            val at = label.indexOf(needle, from)
            if (at < 0) return false
            val beforeOk = at == 0 || !label[at - 1].isLetterOrDigit()
            val end = at + needle.length
            val afterOk = end == label.length || !label[end].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            from = at + 1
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
        .replace("ee", "i")
        .replace('v', 'w')
        .replace('z', 'j')

    /**
     * Damerau (optimal string alignment) distance with early exit once
     * [budget] is exceeded. An adjacent transposition costs 1, not 2 —
     * STT/Hinglish spellings swap neighbouring letters constantly
     * ("gamil"→Gmail, "instagarm"→Instagram, "whatsppa"→WhatsApp), and
     * plain Levenshtein priced those out of the small budget.
     */
    internal fun editDistance(a: String, b: String, budget: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > budget) return budget + 1
        var prevPrev: IntArray? = null
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            var rowMin = cur[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var best = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    best = minOf(best, (prevPrev?.get(j - 2) ?: Int.MAX_VALUE) + 1)
                }
                cur[j] = best
                rowMin = minOf(rowMin, best)
            }
            if (rowMin > budget) return budget + 1
            prevPrev = prev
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
