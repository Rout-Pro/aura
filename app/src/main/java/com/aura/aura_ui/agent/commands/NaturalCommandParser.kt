package com.aura.aura_ui.agent.commands

/**
 * One deterministic step of a natural-language command.
 *
 * Steps are deliberately small and closed: anything the parser cannot map
 * onto one of these with confidence is NOT claimed here and falls through to
 * the model agent unchanged. That asymmetry is the safety property — a
 * missed fast-path costs an LLM round trip, a wrong claim taps the wrong
 * thing on the user's phone.
 */
sealed interface CommandStep {
    /** Launch (or foreground) the app the user named. Resolved via the registry. */
    data class OpenApp(val query: String) : CommandStep

    /**
     * Tap a known in-app destination/control by accessibility label.
     * [actionId] keys into `KnownApps` for the foreground app when it has one;
     * [fallbackLabels] are tried when it does not.
     */
    data class TapKnownAction(
        val actionId: String,
        val description: String,
        val fallbackLabels: List<String>,
    ) : CommandStep

    /** Next item in a feed (next reel/short/video) — scroll toward below. */
    data object NextItem : CommandStep

    /** Previous item in a feed — scroll toward above. */
    data object PreviousItem : CommandStep

    data object ScrollDown : CommandStep
    data object ScrollUp : CommandStep
    data object Back : CommandStep
    data object Home : CommandStep

    /** "Ruk jao" / "stop" — pause whatever AURA is driving (ControlLock). */
    data object Stop : CommandStep

    /** Lock the screen (GLOBAL_ACTION_LOCK_SCREEN via the accessibility service). */
    data object LockScreen : CommandStep

    /**
     * "Unlock karo" — wake the display to the lock screen ONLY. There is no
     * PIN/password storage and no lock-screen auto-entry anywhere in AURA;
     * the user enters their own credential. The executor's reply says so.
     */
    data object WakeToLockScreen : CommandStep

    /**
     * A public/destructive tap (send/post/delete). The executor must obtain
     * an explicit confirmation before firing it — the command alone is not
     * consent enough for something other people will see, or that cannot be
     * undone.
     */
    data class ConfirmTap(
        val actionId: String,
        val description: String,
        val fallbackLabels: List<String>,
        val confirmQuestion: String,
    ) : CommandStep

    /**
     * Search inside an app: open it (when [appQuery] is named), tap its
     * search control, type [query], submit. [appQuery] null = whatever app
     * is in front, if it has a known search; otherwise a plain web search.
     */
    data class SearchInApp(val appQuery: String?, val query: String) : CommandStep

    /** Open a user-dictated website (bare domain) in the browser, https only. */
    data class OpenWebsite(val domain: String) : CommandStep

    /**
     * Dictated WhatsApp message. The executor opens the named chat, verifies
     * the chat title, types the text, and sends ONLY after an explicit
     * confirmation showing contact + exact text. No chat is ever read.
     */
    data class WhatsAppMessage(val contact: String, val text: String) : CommandStep

    /**
     * Prompt entry into an AI app (Gemini/ChatGPT): launch, type the prompt,
     * confirm, then tap send. Typing alone never submits.
     */
    data class AskAiApp(val appQuery: String, val prompt: String) : CommandStep
}

/** What the parser made of an utterance. */
sealed interface CommandParse {
    /** Every segment mapped to a step; execute in order. */
    data class Plan(val steps: List<CommandStep>) : CommandParse

    /** A hard-limit request (capture / background reading). Refuse plainly; do not hand to the agent. */
    data class Refused(val message: String) : CommandParse

    /** The reference is ambiguous ("isko kholo") — ask which one instead of guessing. */
    data class Clarify(val message: String) : CommandParse

    /** Not a deterministic command. The model agent gets it exactly as before. */
    data object NotACommand : CommandParse
}

/**
 * Hindi / Hinglish / English command understanding for the handful of phone
 * actions people repeat all day: open an app, go to Reels, next reel, like
 * this, back, stop, lock the screen.
 *
 * Pure and conservative, in the same spirit as `VoiceControl` and
 * `VoiceReminderParser`:
 *  - The WHOLE utterance must decompose into known segments (split on
 *    commas / "aur" / "and" / "phir" / "then"). One unrecognized segment
 *    and nothing is claimed — "Instagram kholo aur Rahul ko message bhejo"
 *    is the agent's job, not a half-executed fast-path.
 *  - Length caps keep real tasks ("open Instagram and find the reel I saved
 *    yesterday about…") with the agent.
 *  - Hard limits are refused here so they cannot be re-routed to the agent
 *    as a workaround: no camera/photo/screenshot/location capture commands,
 *    no reading WhatsApp or background notifications, and no unlock with a
 *    stored PIN (wake-to-lock-screen only).
 *
 * "Band karo" note: bare "band karo" already means *stop what you are
 * doing* in `VoiceControl` (spec 2026-07-31) and the overlay peels it off
 * before any task starts. Locking the phone on that phrase would punish
 * the exact utterance meant to grab control back, so lock requires the
 * object: "screen band karo", "mobile lock karo", "lock the phone", …
 */
object NaturalCommandParser {

    private const val MAX_WORDS = 40
    private const val MAX_STEPS = 5

    /** Words that carry no command meaning and are stripped before matching. */
    private val FILLER = setOf(
        "please", "zara", "na", "ok", "okay", "hey", "aura", "jaldi", "abhi", "bhai",
        "kripya", "कृपया",
    )

    /** Segment separators for multi-step commands. */
    private val SEPARATORS = Regex("""\s*(?:,|;|\baur\b|\band\b|\bphir\b|\bthen\b|\buske baad\b|\biske baad\b)\s*""")

    fun parse(utterance: String): CommandParse {
        val cleaned = normalize(utterance)
        if (cleaned.isBlank()) return CommandParse.NotACommand

        refusalFor(cleaned)?.let { return CommandParse.Refused(it) }

        val words = cleaned.split(' ')
        if (words.size > MAX_WORDS) return CommandParse.NotACommand

        val segments = cleaned.split(SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }
        if (segments.isEmpty() || segments.size > MAX_STEPS) return CommandParse.NotACommand

        val steps = mutableListOf<CommandStep>()
        for (segment in segments) {
            when (val step = parseSegment(segment)) {
                is SegmentResult.Step -> steps += step.step
                is SegmentResult.Clarify -> return CommandParse.Clarify(step.message)
                SegmentResult.Unknown -> return CommandParse.NotACommand
            }
        }
        return if (steps.isEmpty()) CommandParse.NotACommand else CommandParse.Plan(steps)
    }

    private sealed interface SegmentResult {
        data class Step(val step: CommandStep) : SegmentResult
        data class Clarify(val message: String) : SegmentResult
        data object Unknown : SegmentResult
    }

    private fun parseSegment(rawSegment: String): SegmentResult {
        val segment = rawSegment.split(' ').filter { it !in FILLER }.joinToString(" ")
        if (segment.isBlank()) return SegmentResult.Unknown

        // --- lock / unlock (before generic open-app: "screen lock karo" is not an app) ---
        if (segment in LOCK_PHRASES || LOCK_REGEX.matches(segment)) {
            return SegmentResult.Step(CommandStep.LockScreen)
        }
        if (segment in UNLOCK_PHRASES || UNLOCK_REGEX.matches(segment)) {
            return SegmentResult.Step(CommandStep.WakeToLockScreen)
        }

        // --- stop (mirrors VoiceControl's bare-utterance rule) ---
        if (segment in STOP_PHRASES) return SegmentResult.Step(CommandStep.Stop)

        // --- navigation ---
        if (segment in BACK_PHRASES) return SegmentResult.Step(CommandStep.Back)
        if (segment in HOME_PHRASES) return SegmentResult.Step(CommandStep.Home)
        if (segment in NEXT_PHRASES) return SegmentResult.Step(CommandStep.NextItem)
        if (segment in PREVIOUS_PHRASES) return SegmentResult.Step(CommandStep.PreviousItem)
        if (segment in SCROLL_DOWN_PHRASES) return SegmentResult.Step(CommandStep.ScrollDown)
        if (segment in SCROLL_UP_PHRASES) return SegmentResult.Step(CommandStep.ScrollUp)

        // --- like (current item; "isko" is unambiguous here) ---
        if (segment in LIKE_PHRASES) {
            return SegmentResult.Step(
                CommandStep.TapKnownAction("like", "Like", listOf("Like", "पसंद करें")),
            )
        }

        // --- public / destructive taps: confirmation is part of the step ---
        if (segment in SEND_PHRASES) {
            return SegmentResult.Step(
                CommandStep.ConfirmTap(
                    actionId = "send",
                    description = "Send",
                    fallbackLabels = listOf("Send", "भेजें"),
                    confirmQuestion = "Message bhej doon? Confirm karo — bhejne ke baad wapas nahi hoga.",
                ),
            )
        }
        if (segment in POST_PHRASES) {
            return SegmentResult.Step(
                CommandStep.ConfirmTap(
                    actionId = "post",
                    description = "Post",
                    fallbackLabels = listOf("Post", "Share", "पोस्ट करें"),
                    confirmQuestion = "Post kar doon? Ye sabko dikhega — confirm karo.",
                ),
            )
        }
        if (segment in DELETE_PHRASES) {
            return SegmentResult.Step(
                CommandStep.ConfirmTap(
                    actionId = "delete",
                    description = "Delete",
                    fallbackLabels = listOf("Delete", "हटाएं", "मिटाएं"),
                    confirmQuestion = "Delete kar doon? Ye wapas nahi aayega — confirm karo.",
                ),
            )
        }

        // --- unlike / follow / subscribe / play-pause (current item) ---
        if (segment in UNLIKE_PHRASES) {
            return SegmentResult.Step(
                CommandStep.TapKnownAction("unlike", "Unlike", listOf("Unlike", "Liked")),
            )
        }
        if (segment in FOLLOW_PHRASES) {
            return SegmentResult.Step(
                CommandStep.TapKnownAction("follow", "Follow", listOf("Follow", "फ़ॉलो करें")),
            )
        }
        if (segment in UNFOLLOW_PHRASES) {
            return SegmentResult.Step(
                CommandStep.TapKnownAction("unfollow", "Unfollow", listOf("Following", "Unfollow")),
            )
        }
        if (segment in SUBSCRIBE_PHRASES) {
            return SegmentResult.Step(
                CommandStep.TapKnownAction("subscribe", "Subscribe", listOf("Subscribe", "सब्सक्राइब करें")),
            )
        }
        if (segment in PAUSE_PHRASES) {
            return SegmentResult.Step(
                CommandStep.TapKnownAction("pause", "Pause", listOf("Pause", "रोकें")),
            )
        }
        if (segment in PLAY_PHRASES) {
            return SegmentResult.Step(
                CommandStep.TapKnownAction("play", "Play", listOf("Play", "चलाएं")),
            )
        }

        // --- dictated WhatsApp message / AI prompt / in-app search ---
        // Checked before sections and open-app: these carry free-text
        // payloads that must never be mistaken for an app name.
        whatsAppMessageFor(segment)?.let { return SegmentResult.Step(it) }
        askAiFor(segment)?.let { return SegmentResult.Step(it) }
        searchFor(segment)?.let { return SegmentResult.Step(it) }

        // --- known in-app sections ("reels kholo", "reels mein jao") ---
        sectionFor(segment)?.let { return SegmentResult.Step(it) }

        // --- ambiguous reference: "isko kholo" names nothing we can resolve ---
        if (AMBIGUOUS_OPEN_REGEX.matches(segment)) {
            return SegmentResult.Clarify(
                "Kaunsa kholoon? App ka naam bolo — jaise \"Instagram kholo\".",
            )
        }

        // --- open app: "<app> kholo" / "open <app>" ---
        openAppQuery(segment)?.let { query ->
            // "youtube.com kholo" is a website, not an installed app; saying
            // "not installed" would be a wrong, confusing answer.
            if (DOMAIN_REGEX.matches(query)) {
                return SegmentResult.Step(CommandStep.OpenWebsite(query))
            }
            return SegmentResult.Step(CommandStep.OpenApp(query))
        }

        return SegmentResult.Unknown
    }

    /**
     * Section destinations. Checked before open-app so "reels kholo" taps the
     * Reels tab instead of hunting for an app called Reels.
     */
    private fun sectionFor(segment: String): CommandStep.TapKnownAction? {
        val section = SECTION_WORDS.entries.firstOrNull { (_, words) ->
            words.any { word -> segment == word || SECTION_SUFFIXES.any { segment == "$word $it" } }
        } ?: return null
        val (actionId, description, labels) = SECTION_ACTIONS.getValue(section.key)
        return CommandStep.TapKnownAction(actionId, description, labels)
    }

    private val SECTION_SUFFIXES = listOf(
        "kholo", "khol do", "khol", "mein jao", "me jao", "par jao", "pe jao",
        "dikhao", "chalao", "open karo", "open", "tab kholo",
    )

    private val SECTION_WORDS: Map<String, List<String>> = mapOf(
        "open_reels" to listOf("reels", "reel", "रील्स"),
        "open_shorts" to listOf("shorts", "शॉर्ट्स"),
        "open_search" to listOf("search", "explore", "खोज"),
        "open_profile" to listOf("profile", "प्रोफ़ाइल", "meri profile"),
        "open_home" to listOf("home tab", "home page"),
        "open_chats" to listOf("chats", "chat list"),
        "open_status" to listOf("status", "स्टेटस"),
        "open_subscriptions" to listOf("subscriptions", "subscription"),
        "new_tab" to listOf("new tab", "naya tab"),
        "new_chat" to listOf("new chat", "nayi chat", "naya chat"),
        "open_comments" to listOf("comments", "comment", "कमेंट्स"),
        "open_calls" to listOf("calls", "call tab", "call list"),
        "close_tab" to listOf("tab band", "close tab"),
    )

    private val SECTION_ACTIONS: Map<String, Triple<String, String, List<String>>> = mapOf(
        "open_reels" to Triple("open_reels", "Reels", listOf("Reels", "रील्स")),
        "open_shorts" to Triple("open_shorts", "Shorts", listOf("Shorts", "शॉर्ट्स")),
        "open_search" to Triple("open_search", "Search", listOf("Search", "Explore", "खोजें")),
        "open_profile" to Triple("open_profile", "Profile", listOf("Profile", "प्रोफ़ाइल")),
        "open_home" to Triple("open_home", "Home", listOf("Home", "होम")),
        "open_chats" to Triple("open_chats", "Chats", listOf("Chats", "चैट")),
        "open_status" to Triple("open_status", "Status", listOf("Updates", "Status", "स्टेटस")),
        "open_subscriptions" to Triple(
            "open_subscriptions", "Subscriptions", listOf("Subscriptions", "सदस्यताएं"),
        ),
        "new_tab" to Triple("new_tab", "New tab", listOf("New tab", "नया टैब")),
        "new_chat" to Triple("new_chat", "New chat", listOf("New chat", "नई चैट")),
        "open_comments" to Triple(
            "open_comments", "Comments", listOf("Comments", "View comments", "कमेंट्स"),
        ),
        "open_calls" to Triple("open_calls", "Calls", listOf("Calls", "कॉल")),
        "close_tab" to Triple("close_tab", "Close tab", listOf("Close tab", "टैब बंद करें")),
    )

    /**
     * "<app> kholo/khol do/open karo/chalao/start karo" or "open/launch/start <app>".
     * The app part is 1–3 words with no leftover verbs — anything longer or
     * verb-bearing is a task for the agent, not a launch.
     */
    private fun openAppQuery(segment: String): String? {
        val suffix = OPEN_SUFFIXES.firstOrNull { segment.endsWith(" $it") }
        val query = when {
            suffix != null -> segment.removeSuffix(" $suffix").trim()
            else -> OPEN_PREFIXES.firstOrNull { segment.startsWith("$it ") }
                ?.let { segment.removePrefix("$it ").trim() }
                ?: return null
        }
        if (query.isBlank() || query.split(' ').size > 3) return null
        if (query.split(' ').any { it in NON_APP_WORDS }) return null
        return query
    }

    private val OPEN_SUFFIXES = listOf(
        "khol do", "kholo", "khol", "open karo", "open kar do", "open",
        "start karo", "start kar do", "chalao", "chala do", "launch karo",
        "mein jao", "me jao",
    )
    private val OPEN_PREFIXES = listOf("open", "launch", "start", "kholo")

    /** Words that mean the "app" part is really a task, not a name. */
    private val NON_APP_WORDS = setOf(
        "message", "photo", "video", "reel", "reels", "call", "ko", "ka", "ki",
        "mein", "par", "se", "bhejo", "bhej", "dikhao", "batao", "search",
        "screen", "phone", "mobile", "device", "lock", "unlock",
    )

    private val AMBIGUOUS_OPEN_REGEX = Regex(
        """^(isko|isey|use|usko|ye|yeh|ye wala|ye wali|wo wala|that|it|this)( kholo| khol do| open karo| open)?$""",
    )

    // --- phrase tables -----------------------------------------------------

    private val LOCK_PHRASES = setOf(
        "screen lock karo", "screen lock kar do", "screen lock",
        "device lock karo", "device lock kar do",
        "mobile lock karo", "mobile lock kar do",
        "phone lock karo", "phone lock kar do",
        "lock the phone", "lock the screen", "lock the device", "lock my phone",
        "lock karo", "lock kar do",
        "screen band karo", "screen band kar do",
        "mobile band karo", "phone band karo", "device band karo",
        "स्क्रीन लॉक करो", "मोबाइल लॉक करो", "फोन लॉक करो", "स्क्रीन बंद करो",
    )
    private val LOCK_REGEX = Regex(
        """^(screen|mobile|phone|device|स्क्रीन|मोबाइल|फोन) (lock|band)( karo| kar do| kar)?$""",
    )

    private val UNLOCK_PHRASES = setOf(
        "unlock karo", "unlock kar do", "unlock", "phone unlock karo",
        "mobile unlock karo", "screen unlock karo", "unlock the phone",
        "unlock my phone", "lock kholo", "screen kholo",
        "अनलॉक करो", "फोन अनलॉक करो",
    )
    private val UNLOCK_REGEX = Regex(
        """^(phone|mobile|screen|device)? ?unlock( karo| kar do| kar)?$""",
    )

    private val STOP_PHRASES = setOf(
        "ruk jao", "ruko", "ruk", "thahro", "stop", "band karo", "band kar do",
        "roko", "rok do", "bas karo", "pause", "hold on", "wait",
        "cancel karo", "cancel kar do", "cancel kar", "cancel",
        "chhodo", "rehne do", "mat karo",
        "रुको", "रुक जाओ", "बंद करो", "रोको", "रद्द करो",
    )

    private val BACK_PHRASES = setOf(
        "back jao", "back karo", "back", "go back", "peeche jao", "piche jao",
        "wapas jao", "वापस जाओ", "पीछे जाओ",
    )

    private val HOME_PHRASES = setOf(
        "home jao", "home par jao", "home pe jao", "home screen par jao",
        "home screen", "go home", "home", "home kholo", "home screen kholo",
    )

    private val NEXT_PHRASES = setOf(
        "agli reel", "agli reels", "next reel", "next reels",
        "agli video", "next video", "agla video",
        "next karo", "next", "agli chalao", "next chalao",
        "next reel chalao", "agli reel chalao", "next video chalao", "agli video chalao",
        "अगली रील", "अगली वीडियो",
    )

    private val PREVIOUS_PHRASES = setOf(
        "pichli reel", "pichli video", "previous reel", "previous video",
        "previous", "pichli chalao", "पिछली रील",
    )

    private val SCROLL_DOWN_PHRASES = setOf(
        "scroll down", "neeche scroll karo", "neeche karo", "scroll karo",
        "neeche jao", "नीचे स्क्रॉल करो",
        "thoda neeche scroll karo", "thoda neeche karo", "thoda scroll karo",
        "scroll down karo", "neeche scroll", "thora neeche scroll karo",
    )

    private val SCROLL_UP_PHRASES = setOf(
        "scroll up", "upar scroll karo", "upar karo", "ऊपर स्क्रॉल करो",
        "thoda upar scroll karo", "thoda upar karo", "scroll up karo",
        "upar scroll", "thora upar scroll karo",
    )

    private val LIKE_PHRASES = setOf(
        "isko like kar do", "ise like kar do", "like kar do", "like karo",
        "like", "pasand karo", "isko pasand karo", "like it",
        "लाइक करो", "इसे लाइक कर दो",
    )

    private val SEND_PHRASES = setOf(
        "bhej do", "bhejo", "send kar do", "send karo", "send",
        "message bhej do", "message bhejo", "भेज दो", "भेजो",
    )

    private val POST_PHRASES = setOf(
        "post kar do", "post karo", "post", "share kar do", "publish kar do",
        "पोस्ट कर दो",
    )

    private val DELETE_PHRASES = setOf(
        "delete kar do", "delete karo", "delete", "hata do", "mita do",
        "डिलीट कर दो",
    )

    private val UNLIKE_PHRASES = setOf(
        "unlike kar do", "unlike karo", "unlike", "like hata do", "like wapas lo",
        "isko unlike kar do",
    )

    private val FOLLOW_PHRASES = setOf(
        "follow kar do", "follow karo", "follow", "isko follow karo", "use follow karo",
        "फ़ॉलो करो",
    )

    private val UNFOLLOW_PHRASES = setOf(
        "unfollow kar do", "unfollow karo", "unfollow", "follow hata do",
    )

    private val SUBSCRIBE_PHRASES = setOf(
        "subscribe kar do", "subscribe karo", "subscribe", "channel subscribe karo",
        "सब्सक्राइब करो",
    )

    // Bare "pause" stays Stop (VoiceControl semantics); pausing media needs
    // the object, same rule as lock.
    private val PAUSE_PHRASES = setOf(
        "video pause karo", "video pause kar do",
        "gaana pause karo", "music pause karo", "reel pause karo",
    )

    private val PLAY_PHRASES = setOf(
        "video play karo", "play karo", "gaana chalao",
        "music chalao", "video chalao",
    )

    private val DOMAIN_REGEX = Regex(
        """^(www\.)?[a-z0-9-]+(\.[a-z0-9-]+)*\.(com|in|org|net|io|co|app|dev|me|tv|info|xyz)$""",
    )

    /**
     * "WhatsApp par Rahul ko bolo ki main aa raha hoon" /
     * "message Rahul on WhatsApp saying I am coming".
     * The contact is 1–3 words; the message is everything after the verb.
     * Anything looser is the agent's job — a wrong-chat send is the failure
     * this strictness exists to prevent.
     */
    private fun whatsAppMessageFor(segment: String): CommandStep.WhatsAppMessage? {
        WHATSAPP_HINGLISH_REGEX.matchEntire(segment)?.let { m ->
            val contact = m.groupValues[1].trim()
            val text = m.groupValues[2].trim()
            if (contact.split(' ').size <= 3 && text.isNotBlank()) {
                return CommandStep.WhatsAppMessage(contact, text)
            }
        }
        WHATSAPP_ENGLISH_REGEX.matchEntire(segment)?.let { m ->
            val contact = m.groupValues[1].trim()
            val text = m.groupValues[2].trim()
            if (contact.split(' ').size <= 3 && text.isNotBlank()) {
                return CommandStep.WhatsAppMessage(contact, text)
            }
        }
        return null
    }

    private val WHATSAPP_HINGLISH_REGEX = Regex(
        """^whatsapp (?:par|mein|pe) (.+?) ko (?:bolo|likho|message bhejo|message karo|message kar do)(?: ki)? (.+)$""",
    )
    private val WHATSAPP_ENGLISH_REGEX = Regex(
        """^message (.+?) on whatsapp (?:saying|that) (.+)$""",
    )

    /** "Gemini se poochho …" / "ChatGPT mein … likho" / "ask Gemini …". */
    private fun askAiFor(segment: String): CommandStep.AskAiApp? {
        ASK_AI_HINGLISH_REGEX.matchEntire(segment)?.let { m ->
            val prompt = m.groupValues[2].trim()
            if (prompt.isNotBlank()) return CommandStep.AskAiApp(m.groupValues[1], prompt)
        }
        ASK_AI_LIKHO_REGEX.matchEntire(segment)?.let { m ->
            val prompt = m.groupValues[2].trim()
            if (prompt.isNotBlank()) return CommandStep.AskAiApp(m.groupValues[1], prompt)
        }
        ASK_AI_ENGLISH_REGEX.matchEntire(segment)?.let { m ->
            val prompt = m.groupValues[2].trim()
            if (prompt.isNotBlank()) return CommandStep.AskAiApp(m.groupValues[1], prompt)
        }
        return null
    }

    private val ASK_AI_HINGLISH_REGEX = Regex(
        """^(gemini|chatgpt|chat gpt) se (?:poochho|puchho|pooch|puch|poocho) (.+)$""",
    )
    private val ASK_AI_LIKHO_REGEX = Regex(
        """^(gemini|chatgpt|chat gpt) (?:mein|par|pe) (.+?) (?:likho|type karo)$""",
    )
    private val ASK_AI_ENGLISH_REGEX = Regex(
        """^ask (gemini|chatgpt|chat gpt) (.+)$""",
    )

    /**
     * "YouTube par lofi music search karo" / "Chrome mein weather khojo" /
     * bare "lofi music search karo" (foreground app, else web).
     * The app part is 1–2 words with no task verbs, mirroring open-app.
     */
    private fun searchFor(segment: String): CommandStep.SearchInApp? {
        SEARCH_IN_APP_REGEX.matchEntire(segment)?.let { m ->
            val app = m.groupValues[1].trim()
            val query = m.groupValues[2].trim()
            if (app.split(' ').size <= 2 &&
                app.split(' ').none { it in NON_APP_WORDS } &&
                query.isNotBlank()
            ) {
                return CommandStep.SearchInApp(app, query)
            }
            return null
        }
        SEARCH_BARE_REGEX.matchEntire(segment)?.let { m ->
            val query = m.groupValues[1].trim()
            // "search kholo" is the section tap, already handled earlier in
            // spirit; a 1-word query that is a section name is not a search.
            if (query.isNotBlank() && query !in SECTION_WORDS.values.flatten()) {
                return CommandStep.SearchInApp(null, query)
            }
        }
        return null
    }

    private val SEARCH_IN_APP_REGEX = Regex(
        """^(.+?) (?:par|mein|pe) (.+?) (?:search karo|search kar do|search|khojo|dhoondo|dhundo)$""",
    )
    private val SEARCH_BARE_REGEX = Regex(
        """^(.+?) (?:search karo|search kar do|khojo|dhoondo)$""",
    )

    /**
     * Hard-limit refusals. Matched on the whole normalized utterance before
     * segmenting, so "screenshot lo aur Instagram kholo" is refused as a
     * whole rather than half-executed. On-screen reading the agent already
     * does for a task is untouched — only capture commands and background /
     * notification reading are refused here.
     */
    private fun refusalFor(cleaned: String): String? {
        val words = cleaned.split(' ').toSet()
        val capture = CAPTURE_WORDS.any { it in cleaned } &&
            CAPTURE_VERBS.any { it in words || it in cleaned }
        if (capture) {
            return "Ye main nahi kar sakti — camera/photo/screenshot/location capture " +
                "commands band hain. Screen par jo hai, usme madad kar sakti hoon."
        }
        val backgroundRead = BACKGROUND_READ_PHRASES.any { it in cleaned }
        if (backgroundRead) {
            return "Background notifications ya WhatsApp messages main peeche se nahi " +
                "padhti. App kholkar jo screen par dikhe, usme madad kar sakti hoon."
        }
        return null
    }

    private val CAPTURE_WORDS = listOf(
        "screenshot", "screen shot", "photo kheecho", "photo khicho", "photo lo",
        "tasveer", "selfie", "location bhejo", "location batao", "meri location",
        "स्क्रीनशॉट", "फोटो खींचो", "फोटो लो",
    )
    private val CAPTURE_VERBS = listOf(
        "lo", "kheecho", "khicho", "bhejo", "batao", "capture", "take", "send",
        "share", "लो", "खींचो",
    )

    private val BACKGROUND_READ_PHRASES = listOf(
        "notification padho", "notifications padho", "notification padh",
        "notifications check karo", "notification check karo",
        "whatsapp message padho", "whatsapp messages padho",
        "whatsapp padho", "message padho", "messages padho",
        "kisne message kiya", "kya message aaya", "message aaya hai kya",
        "नोटिफिकेशन पढ़ो", "मैसेज पढ़ो",
    )

    /**
     * Lowercase, drop punctuation, keep Devanagari combining marks — the same
     * normalization `VoiceControl` uses, so STT output ("Instagram kholo.")
     * and typed text parse identically.
     */
    private fun normalize(utterance: String): String = utterance
        .lowercase()
        .filter {
            it.isLetterOrDigit() || it.isWhitespace() || it == ',' || it == ';' ||
                it == '.' || Character.getType(it) in MARK_TYPES
        }
        .split(Regex("""\s+"""))
        // Sentence punctuation clings to word edges ("kholo."); a domain's
        // dot is internal ("youtube.com") and must survive for OpenWebsite.
        .map { it.trim('.') }
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .trim()
        .trim(',', ';', ' ')

    private val MARK_TYPES = setOf(
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt(),
    )
}
