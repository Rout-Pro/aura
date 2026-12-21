package com.aura.aura_ui.ecosystem

// ============================================================================
// EXPLORE LOGIC (v28) — pure, unit-tested cores for the Stonic-inspired
// feature set, implemented originally for Iris: Your World picks,
// Awareness gating, noise-proof voice policy, Guided Tour steps,
// persona presets, character looks, player commands. No copied
// design, text or code.
// ============================================================================

object ExploreLogic {

    // ── Your World ───────────────────────────────────────────────────
    /**
     * Pick up to [count] headlines: interest-matching ones first
     * (keywords from the user's own notes/memory titles), then the
     * freshest remaining. Source is always labelled by the caller.
     */
    fun pickForWorld(
        headlines: List<String>,
        interestKeywords: List<String>,
        count: Int = 3,
    ): List<String> {
        val keywords = interestKeywords
            .flatMap { it.lowercase().split(Regex("[^a-z0-9]+")) }
            .filter { it.length >= 4 }
            .distinct()
        val scored = headlines.map { headline ->
            val lower = headline.lowercase()
            headline to keywords.count { it in lower }
        }
        val matched = scored.filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }
        val rest = headlines.filter { it !in matched }
        return (matched + rest).take(count)
    }

    // ── Awareness (opt-in speak-first) ───────────────────────────────
    /** Quiet hours wrap midnight (e.g. 22 → 7). */
    fun inQuietHours(hour: Int, startHour: Int, endHour: Int): Boolean =
        if (startHour <= endHour) {
            hour in startHour until endHour
        } else {
            hour >= startHour || hour < endHour
        }

    /**
     * Awareness may speak first only when the user opted in, outside
     * quiet hours, not in a call and not in Do Not Disturb. Default
     * is OFF; there is no covert monitoring behind this.
     */
    fun awarenessMaySpeak(
        optedIn: Boolean,
        hour: Int,
        quietStart: Int = 22,
        quietEnd: Int = 7,
        inCall: Boolean,
        dndOn: Boolean,
    ): Boolean =
        optedIn && !inCall && !dndOn && !inQuietHours(hour, quietStart, quietEnd)

    fun awarenessReason(
        optedIn: Boolean,
        hour: Int,
        quietStart: Int = 22,
        quietEnd: Int = 7,
        inCall: Boolean,
        dndOn: Boolean,
    ): String = when {
        !optedIn -> "Awareness is off. Turn it on and Sora may speak first, " +
            "only in the moments below."
        inCall -> "You are in a call, so Sora stays silent."
        dndOn -> "Do Not Disturb is on, so Sora stays silent."
        inQuietHours(hour, quietStart, quietEnd) ->
            "Quiet hours ($quietStart:00–$quietEnd:00) — Sora stays silent."
        else -> "Sora noticed a good moment: you opened Explore, it is not " +
            "quiet hours, and no call or DND is active."
    }

    // ── Noise-proof voice policy ─────────────────────────────────────
    /**
     * Mid-sentence pause tolerance: a pause shorter than this must
     * not end listening or cut a reply. Coughs/noise bursts shorter
     * than [NOISE_BURST_MAX_MS] are ignored as interruptions.
     */
    const val PAUSE_TOLERANCE_MS = 750L
    const val NOISE_BURST_MAX_MS = 300L

    fun pauseEndsTurn(pauseMs: Long): Boolean = pauseMs >= PAUSE_TOLERANCE_MS

    fun isNoiseBurst(durationMs: Long, hasWords: Boolean): Boolean =
        !hasWords && durationMs < NOISE_BURST_MAX_MS

    /**
     * Ambient mode: only respond when addressed by name/wake phrase.
     * Anything else is "not meant for Sora" and gets a clear card,
     * never a surprise reply.
     */
    fun addressedToIris(text: String, assistantName: String = "Sora"): Boolean {
        val lower = text.lowercase()
        val name = assistantName.lowercase()
        return name in lower || "wake up" in lower || "iris" in lower || "aura" in lower || "hey iris" in lower ||
            "sunno iris" in lower || "suno iris" in lower
    }

    // ── Guided Tour ──────────────────────────────────────────────────
    data class TourStep(val title: String, val body: String)

    val TOUR_STEPS: List<TourStep> = listOf(
        TourStep(
            "Meet your Orb",
            "The Orb on Home is Sora. Tap it to talk; it glows green while " +
                "listening and reacts to the mood of your chat.",
        ),
        TourStep(
            "Chat Hub",
            "Tap IRIS at the top of Home for one ongoing chat across every " +
                "mode — Professional, Ruby and personas share the same history.",
        ),
        TourStep(
            "Visual Hub",
            "Ask what you want to see. Sora generates a visual and explains " +
                "it sentence by sentence as the picture is revealed.",
        ),
        TourStep(
            "Your World",
            "Three daily picks from fresh news and your own interests, " +
                "with honest source labels. Tap one to talk about it.",
        ),
        TourStep(
            "Reactions & sound",
            "Funny, romantic, sleepy, dance and many more reactions play " +
                "inside the Orb. Romantic moments end with your ni-ni sound.",
        ),
        TourStep(
            "Floating bar & wallpaper",
            "A small draggable bar can float over other apps, and the live " +
                "wallpaper glow follows listening, thinking and speaking.",
        ),
        TourStep(
            "You are in control",
            "Awareness is opt-in, quiet hours are respected, and risky " +
                "actions always ask first. Explore any time from the Agent tab.",
        ),
    )

    val WHATS_NEW: List<String> = listOf(
        "21 new Orb reactions — frustrated, sleepy, dance, demon, rainy and more",
        "Romantic ni-ni sound at the end of romantic reactions",
        "Visual Hub — ask, see it drawn, hear it explained",
        "Explore: Your World, Awareness, Visual Memories, Guided Tour",
        "Floating bar, character looks, personas, notes & to-do, player control",
    )

    // ── Persona presets + looks ──────────────────────────────────────
    data class PersonaPreset(val id: String, val label: String, val style: String)

    val PERSONA_PRESETS: List<PersonaPreset> = listOf(
        PersonaPreset("best_friend", "Best Friend", "DOST"),
        PersonaPreset("listener", "Listener", "STANDARD"),
        PersonaPreset("mentor", "Mentor", "PROFESSIONAL"),
        PersonaPreset("butler", "Butler", "BUTLER"),
        PersonaPreset("professional", "Professional", "PROFESSIONAL"),
        PersonaPreset("ruby", "Ruby", "GF"),
    )

    val LOOK_ACCESSORIES: List<String> = listOf("None", "Bow", "Star clip", "Flower", "Heart clip")
    val LOOK_TINTS: List<String> = listOf("Natural", "Pink glow", "Blue glow", "Golden glow")

    // ── Player control ───────────────────────────────────────────────
    enum class PlayerCommand { PLAY, PAUSE, NEXT, PREVIOUS, NONE }

    fun playerCommand(text: String): PlayerCommand {
        val lower = text.lowercase()
        return when {
            listOf("next song", "agla gaana", "next track", "skip karo", "aage badhao")
                .any { it in lower } -> PlayerCommand.NEXT
            listOf("previous song", "pichla gaana", "previous track", "peeche karo")
                .any { it in lower } -> PlayerCommand.PREVIOUS
            listOf("pause karo", "gaana roko", "music roko", "video roko", "pause")
                .any { it in lower } -> PlayerCommand.PAUSE
            listOf("play karo", "gaana chalao", "music chalao", "play")
                .any { it in lower } -> PlayerCommand.PLAY
            else -> PlayerCommand.NONE
        }
    }

    // ── API setup guides (keys entered in-app only) ──────────────────
    data class SetupGuide(val title: String, val steps: List<String>)

    val SETUP_GUIDES: List<SetupGuide> = listOf(
        SetupGuide(
            "Gemini key (brain + Live voice)",
            listOf(
                "Open Google AI Studio in your browser and sign in yourself.",
                "Create a free API key there. Never send the key in chat.",
                "In Sora: Agent → Brain → Gemini → paste the key in the app.",
                "Tap Test. A green result means the brain is connected.",
            ),
        ),
        SetupGuide(
            "ElevenLabs key (premium voice)",
            listOf(
                "Open elevenlabs.io and sign in yourself.",
                "Developers → API Keys → create a key with Text to Speech ON.",
                "The key is shown once — copy it, never send it in chat.",
                "In Sora: Settings → Voice → paste it and tap Test.",
            ),
        ),
        SetupGuide(
            "Tavily key (web research)",
            listOf(
                "Open tavily.com and sign in yourself.",
                "Create a free API key from your dashboard.",
                "In Sora: Settings → Search key → paste it in the app.",
                "Web research then answers with real sources.",
            ),
        ),
    )
}
