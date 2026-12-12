package com.aura.aura_ui.ambient

/**
 * Live-information labelling: every piece of "current" information AURA
 * shows or speaks (weather, news, a price, a score, a search answer)
 * carries one of these labels, derived only from where it came from and
 * how old it is.
 *
 * The helper never fabricates: no source or no fetch time means
 * [LiveInfoStatus.UNVERIFIED], a missing value renders as unavailable, and
 * nothing here can upgrade a label — only a fresh fetch from a named
 * source can.
 */
enum class LiveInfoStatus(val label: String) {
    /** Fetched recently from a named source. */
    VERIFIED("Verified"),

    /** Was verified when fetched, but is now older than its freshness window. */
    STALE("Stale"),

    /** No named source, no fetch time, or never fetched. Do not assert it. */
    UNVERIFIED("Unverified"),
}

/** Freshness windows per kind of live information. */
enum class LiveInfoKind(val maxAgeMs: Long) {
    WEATHER(30L * 60 * 1000),
    NEWS(60L * 60 * 1000),
    PRICE(15L * 60 * 1000),
    SCORE(5L * 60 * 1000),
    SEARCH_ANSWER(24L * 60 * 60 * 1000),
    GENERIC(60L * 60 * 1000),
}

data class LiveInfoLabel(
    val status: LiveInfoStatus,
    /** Where it came from, exactly as the provider named itself; "" if none. */
    val source: String,
    val fetchedAtEpochMs: Long,
    /** Age at classification time; -1 when the fetch time is unknown. */
    val ageMs: Long,
) {
    /** One-line label for UI/speech, e.g. "Verified · Open-Meteo · 12 min ago". */
    val displayText: String
        get() = buildString {
            append(status.label)
            if (source.isNotBlank()) append(" · ").append(source)
            when {
                ageMs < 0L -> append(" · fetch time unknown")
                ageMs < 60_000L -> append(" · just now")
                ageMs < 60L * 60 * 1000 -> append(" · ").append(ageMs / 60_000L).append(" min ago")
                ageMs < 24L * 60 * 60 * 1000 ->
                    append(" · ").append(ageMs / (60L * 60 * 1000)).append(" hour(s) ago")
                else -> append(" · ").append(ageMs / (24L * 60 * 60 * 1000)).append(" day(s) ago")
            }
            if (status == LiveInfoStatus.STALE) append(" — may have changed")
            if (status == LiveInfoStatus.UNVERIFIED) append(" — not confirmed")
        }

    /** True only when the value may be stated as current fact. */
    val mayAssertAsCurrent: Boolean get() = status == LiveInfoStatus.VERIFIED
}

object LiveInfoLabels {

    /**
     * Classify one fetched value. [source] must be the provider's own name
     * (blank = anonymous = unverified); [fetchedAtEpochMs] <= 0 means the
     * fetch time is unknown (unverified); a future fetch time is a clock
     * problem, also unverified rather than "extra fresh".
     */
    fun classify(
        kind: LiveInfoKind,
        source: String,
        fetchedAtEpochMs: Long,
        nowEpochMs: Long,
    ): LiveInfoLabel {
        val cleanSource = source.trim()
        if (cleanSource.isBlank() || fetchedAtEpochMs <= 0L || fetchedAtEpochMs > nowEpochMs) {
            return LiveInfoLabel(
                status = LiveInfoStatus.UNVERIFIED,
                source = cleanSource,
                fetchedAtEpochMs = fetchedAtEpochMs,
                ageMs = if (fetchedAtEpochMs in 1..nowEpochMs) {
                    nowEpochMs - fetchedAtEpochMs
                } else {
                    -1L
                },
            )
        }
        val age = nowEpochMs - fetchedAtEpochMs
        return LiveInfoLabel(
            status = if (age <= kind.maxAgeMs) LiveInfoStatus.VERIFIED else LiveInfoStatus.STALE,
            source = cleanSource,
            fetchedAtEpochMs = fetchedAtEpochMs,
            ageMs = age,
        )
    }

    /** The label for information AURA does not have at all. */
    fun unavailable(): LiveInfoLabel =
        LiveInfoLabel(LiveInfoStatus.UNVERIFIED, source = "", fetchedAtEpochMs = 0L, ageMs = -1L)

    /**
     * Render a value with its label, or the honest unavailable line when
     * there is no value. A stale value is shown WITH its staleness; an
     * unverified value is never dressed up as fact.
     */
    fun describe(value: String?, label: LiveInfoLabel): String {
        val clean = value?.trim().orEmpty()
        if (clean.isBlank()) return "Not available — AURA has no verified value for this."
        return "$clean (${label.displayText})"
    }
}
