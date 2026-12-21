package com.aura.aura_ui.presentation.screens.settings

import java.text.Normalizer

/**
 * Iris v24 — Settings search index (Samsung One UI style bottom search).
 *
 * Every entry is a real destination: either a sub-screen Iris can open, or
 * an in-page row/section the Settings list scrolls to and highlights.
 * Keywords carry Hindi/Hinglish words ("awaaz", "wallpaper", "permission")
 * so the user can search the way he speaks, not only in English labels.
 */
enum class SettingsSearchTarget {
    PERMISSIONS, VOICE, CHARACTER_WALLPAPER, EDGE_LIGHT, VOICE_GUARDIAN,
    CALL_CONTROL, REMOTE_SMS, WEB_SEARCH, NOTES, INTELLIGENCE,
    ASSISTANT_NAME, ROUTINES, GUIDED_SETUP, RESTRICTED_APPS, PRIVACY,
    IN_PAGE_ACCESS, IN_PAGE_PREFERENCES, IN_PAGE_PRIVACY, IN_PAGE_BACKUP,
    IN_PAGE_ABOUT, API_KEYS, ORB_REACTIONS, STUDIO_TOOLS,
}

data class SettingsSearchEntry(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: List<String>,
    val target: SettingsSearchTarget,
)

object SettingsSearchIndex {

    val entries: List<SettingsSearchEntry> = listOf(
        SettingsSearchEntry(
            "api_keys", "API Keys",
            "Model keys yahan daalo — Gemini, Groq, OpenRouter, ElevenLabs, Tavily, sab ek jagah",
            listOf("api key", "api keys", "key", "keys", "model", "moddel", "model key",
                "brain", "dimag", "provider", "gemini", "groq", "openrouter", "mistral",
                "openai", "anthropic", "claude", "deepseek", "cerebras", "xai", "grok",
                "together", "moonshot", "kimi", "qwen", "zai", "elevenlabs", "tavily",
                "deepgram", "cloudflare", "sarvam", "youtube key", "youtube api",
                "weather key", "openweather", "mausam key", "channel handle",
                "key daalna", "key dalna",
                "key kahan daalu", "api key kahan", "custom endpoint"),
            SettingsSearchTarget.API_KEYS,
        ),
        SettingsSearchEntry(
            "orb_reactions", "Orb Reactions",
            "Apni photo/video har reaction mein lagao, background hata kar",
            listOf("reaction", "reactions", "orb reaction", "photo lagao", "video lagao",
                "background remove", "background hatao", "funny photo", "love photo",
                "shy photo", "dance video", "apni photo"),
            SettingsSearchTarget.ORB_REACTIONS,
        ),
        SettingsSearchEntry(
            "studio_tools", "Studio Tools",
            "Emotion Pad, Focus Timer, Glass Studio, Linux terminal",
            listOf("studio", "studio tools", "now bar", "spotlight", "emotion pad", "focus timer",
                "glass studio", "dock glass", "dock blur", "telemetry", "quick actions",
                "mood", "tone dial", "linux", "kali", "nethunter", "termux", "terminal", "apex"),
            SettingsSearchTarget.STUDIO_TOOLS,
        ),
        SettingsSearchEntry(
            "brain", "Brain — model provider",
            "Model chuno aur uski API key daalo",
            listOf("brain", "dimag", "model", "moddel", "provider", "gemini key",
                "groq key", "model key"),
            SettingsSearchTarget.API_KEYS,
        ),
        SettingsSearchEntry(
            "permissions", "Check Permissions",
            "Microphone, accessibility, overlay — what is ON or OFF",
            listOf("permission", "permissions", "access", "microphone", "mic", "accessibility",
                "overlay", "display over", "keyboard", "notification permission", "ijazat",
                "anumati", "on off", "allow"),
            SettingsSearchTarget.PERMISSIONS,
        ),
        SettingsSearchEntry(
            "voice", "Voice",
            "Voice, persona, listening range, Neural TTS",
            listOf("voice", "awaaz", "awaz", "bolna", "sunna", "listening range", "door se",
                "mic sensitivity", "persona", "ruby", "professional", "tts", "pyari",
                "cute voice", "sexy voice", "deep voice", "villain", "wake word"),
            SettingsSearchTarget.VOICE,
        ),
        SettingsSearchEntry(
            "wallpaper", "Character & Live Wallpaper",
            "Live wallpaper styles, Orb theme, your own character photo",
            listOf("wallpaper", "live wallpaper", "character", "orb", "home screen",
                "photo", "tasveer", "ladki", "maya", "background", "theme"),
            SettingsSearchTarget.CHARACTER_WALLPAPER,
        ),
        SettingsSearchEntry(
            "edge_light", "Edge Light",
            "Animated glow around the screen edges",
            listOf("edge light", "edge glow", "border light", "roshni", "glow", "frame"),
            SettingsSearchTarget.EDGE_LIGHT,
        ),
        SettingsSearchEntry(
            "voice_guardian", "Voice Guardian",
            "Big actions only on your enrolled voice",
            listOf("voice guardian", "guardian", "meri awaaz", "enroll", "security voice",
                "pehchan"),
            SettingsSearchTarget.VOICE_GUARDIAN,
        ),
        SettingsSearchEntry(
            "call_control", "Call Control",
            "Answer/end calls by voice, caller announcement",
            listOf("call", "phone call", "call uthao", "call kaato", "caller"),
            SettingsSearchTarget.CALL_CONTROL,
        ),
        SettingsSearchEntry(
            "remote_sms", "Remote SMS",
            "Owner commands, SMS forwarding, Telegram",
            listOf("sms", "remote", "telegram", "message command", "forwarding"),
            SettingsSearchTarget.REMOTE_SMS,
        ),
        SettingsSearchEntry(
            "web_search", "Web search (Tavily)",
            "API key for live web lookups",
            listOf("web search", "tavily", "internet search", "research key", "api key"),
            SettingsSearchTarget.WEB_SEARCH,
        ),
        SettingsSearchEntry(
            "notes", "Quick Notes",
            "Type or dictate notes on this device",
            listOf("notes", "note", "quick notes", "likhna", "yaad"),
            SettingsSearchTarget.NOTES,
        ),
        SettingsSearchEntry(
            "intelligence", "Intelligence",
            "Proactive suggestions, routines & quiet hours",
            listOf("intelligence", "suggestions", "proactive", "quiet hours", "sujhaav"),
            SettingsSearchTarget.INTELLIGENCE,
        ),
        SettingsSearchEntry(
            "assistant_name", "Assistant name",
            "Rename your assistant",
            listOf("name", "naam", "rename", "assistant name", "iris naam"),
            SettingsSearchTarget.ASSISTANT_NAME,
        ),
        SettingsSearchEntry(
            "routines", "Routines & Tools",
            "One-line routines and tool proposals",
            listOf("routine", "routines", "macro", "tool", "subah wala"),
            SettingsSearchTarget.ROUTINES,
        ),
        SettingsSearchEntry(
            "guided_setup", "Guided setup",
            "Apps, names, voice and permissions — explained",
            listOf("guided setup", "setup", "sikhao", "shuruaat", "pehla setup"),
            SettingsSearchTarget.GUIDED_SETUP,
        ),
        SettingsSearchEntry(
            "restricted", "Restricted Apps",
            "Apps Sora declines to act in — banking, payments",
            listOf("restricted", "banking", "payment", "blocked apps", "suraksha"),
            SettingsSearchTarget.RESTRICTED_APPS,
        ),
        SettingsSearchEntry(
            "privacy", "Privacy & Data",
            "Screen Vision, diagnostics, privacy policy",
            listOf("privacy", "data", "screen vision", "screenshot", "diagnostics",
                "gopniyata"),
            SettingsSearchTarget.IN_PAGE_PRIVACY,
        ),
        SettingsSearchEntry(
            "backup", "Backup & Restore",
            "Encrypted export/import of keys and settings",
            listOf("backup", "restore", "export", "import", "key save", "settings save"),
            SettingsSearchTarget.IN_PAGE_BACKUP,
        ),
        SettingsSearchEntry(
            "preferences", "Preferences",
            "Wake word, notifications, haptics, edge glow",
            listOf("preferences", "haptic", "vibration", "notifications", "wake up iris",
                "pasand"),
            SettingsSearchTarget.IN_PAGE_PREFERENCES,
        ),
        SettingsSearchEntry(
            "about", "About & Version",
            "App version and build",
            listOf("about", "version", "build", "update"),
            SettingsSearchTarget.IN_PAGE_ABOUT,
        ),
    )

    private fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * Ranked matches for [query]. Exact keyword/title hits first, then
     * prefix, then substring. Empty query returns no results (the bar
     * shows nothing until the user types).
     */
    fun search(query: String, limit: Int = 6): List<SettingsSearchEntry> {
        val q = normalize(query)
        if (q.isBlank()) return emptyList()
        val words = q.split(' ').filter { it.isNotBlank() }
        return entries.mapNotNull { entry ->
            val title = normalize(entry.title)
            val haystacks = entry.keywords.map { normalize(it) } + title +
                normalize(entry.subtitle)
            var score = 0
            for (word in words) {
                val best = haystacks.maxOfOrNull { hay ->
                    when {
                        hay == word -> 100
                        hay.startsWith(word) -> 70
                        hay.split(' ').any { it.startsWith(word) } -> 55
                        word in hay -> 35
                        else -> 0
                    }
                } ?: 0
                if (best == 0) return@mapNotNull null
                score += best
            }
            if (title.startsWith(q)) score += 40
            entry to score
        }.sortedByDescending { it.second }.take(limit).map { it.first }
    }
}
