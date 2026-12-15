package com.aura.aura_ui.agent.commands

import com.aura.aura_ui.utils.HindiTextNormalizer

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

    /** "Recents kholo" — GLOBAL_ACTION_RECENTS via the accessibility service. */
    data object Recents : CommandStep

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

    /**
     * Find-and-play inside an app (v22): "<app> par <cheez> chalao",
     * "ek Free Fire short chalao", "play lofi on Spotify". The executor
     * opens the app (or uses the foreground one / YouTube for media),
     * searches [query] inside it, taps the first matching result and
     * verifies something is actually playing — or says honestly why not.
     * [appQuery] null = no app named; context decides.
     */
    data class PlayInApp(
        val appQuery: String?,
        val query: String,
        val kind: PlayKind,
    ) : CommandStep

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

    /**
     * "<app> band karo" — close an app. [query] null = whatever is in front
     * ("ye app band karo"). The executor swipes the recents card when it can
     * find it, else goes home and says plainly the app may still be in the
     * background; it never claims a force-stop Android does not allow.
     */
    data class CloseApp(val query: String?) : CommandStep

    /** Volume up/down/mute/full/min — executor read-back verifies. */
    data class VolumeChange(val mode: LevelMode) : CommandStep

    /** Brightness up/down/full/min (relative) — executor read-back verifies. */
    data class BrightnessChange(val mode: LevelMode) : CommandStep

    /** Torch/flashlight on/off — verified via the torch callback. */
    data class Torch(val on: Boolean) : CommandStep

    /** Alarm via the clock app's SET_ALARM intent (24h [hour]). */
    data class SetAlarm(val hour: Int, val minute: Int) : CommandStep

    /** Timer via the clock app's SET_TIMER intent. */
    data class SetTimer(val seconds: Int) : CommandStep

    /**
     * "<naam> ko call karo" — resolve the contact, pre-fill the dialer, and
     * tell the user the call button is theirs to press. Never auto-dials.
     * [name] may also be a dictated number (digits).
     */
    data class CallContact(val name: String) : CommandStep

    /**
     * "Call uthao" / "phone uthao" — answer the ringing call via Telecom
     * (ANSWER_PHONE_CALLS permission; Call Control, v18). The executor
     * verifies the call state afterwards and never fakes a connect.
     */
    data object AnswerCall : CommandStep

    /** "Call kaato" / "call kaat do" — reject ringing or end ongoing call. */
    data object HangUpCall : CommandStep

    /**
     * "Setup poora karo" / "permission theek karo" / "screen kyun nahi dekh
     * sakti" — list the missing Tier-1 permissions and open the first one's
     * system page. The executor reads the live registry; nothing is claimed
     * fixed until the user actually flips the switch.
     */
    data object SetupPermissions : CommandStep

    /**
     * "Aaj ki taaza khabar batao" / "latest news" — fetch fresh headlines
     * in the background (Google News RSS, Hindi edition, no key) and read
     * the top few with publisher + publish time. The executor never
     * substitutes stale or invented news when the fetch fails.
     */
    data object LatestNews : CommandStep

    /**
     * "Screen par kya hai" / "is photo mein kya hai" / "send button kahan
     * hai" — look at the screen as it is NOW and answer from it (Screen
     * Vision System). [focus] names the thing to locate ("send"), null =
     * describe the whole screen. [picture] = the user asked about the
     * image/video itself, so vision may be used when policy allows.
     * Read-only: this step never taps. Screenshot CAPTURE commands ("photo
     * lo", "screenshot bhejo") stay refused above — looking to answer is
     * not capturing to keep or send.
     */
    data class DescribeScreen(val focus: String?, val picture: Boolean) : CommandStep

    /**
     * v18 Screen Commentary: "commentary chalu karo" / "commentary band
     * karo" — narrate screen changes until stopped. Banking screens stop
     * it, password screens pause it (see ScreenCommentary).
     */
    data class Commentary(val on: Boolean) : CommandStep

    /**
     * v18 Camera Vision: "camera se dekho, ye kya hai" — opens Iris's own
     * camera screen (preview visible, capture on the user's tap). This is
     * NOT the refused capture family: no background photo, no saving
     * without an explicit tap, and "photo lo / screenshot bhejo" stay
     * refused above.
     */
    data class CameraVision(val question: String) : CommandStep

    /**
     * v19 AI khabar: "aaj ki AI khabar batao" — the AI/tech digest
     * (newsroom.AiNewsDigest), claimed BEFORE the generic [LatestNews]
     * phrases so "AI khabar" never falls into general headlines. The
     * executor speaks the digest with its pakki/reported/hype labels, or
     * the honest unavailable reply — never stale news as today's.
     */
    data object AiNews : CommandStep

    /**
     * v19 Video Auto-Edit: "video edit karo" opens Iris's own editor
     * screen (videoedit.VideoEditActivity); the user picks the video
     * there, and export/share stay behind their confirmation.
     */
    data object VideoEdit : CommandStep

    /**
     * v19 Game Hindi Dub: "game dubbing chalu karo" / "hindi dubbing" /
     * "game commentary" — Screen Commentary in GAME_DUB_HINDI mode with
     * game-audio ducking requested. Stopping is the existing
     * "commentary band karo" phrase ([Commentary] off), same session.
     */
    data object GameDub : CommandStep

    /**
     * v19 internal screens with no activity of their own (World Monitor /
     * File Tools / Background Jobs live inside the Agent tab): the
     * executor foregrounds Iris and says plainly that the screen itself
     * opens from the Agent tab — it never claims the screen opened.
     */
    data class OpenInternalScreen(val screen: InternalScreen) : CommandStep
}

/** Agent-tab screens a voice command can point at but not open directly. */
enum class InternalScreen(val displayName: String) {
    VISUAL_HUB("Visual Hub"),
    EXPLORE("Explore"),
    WORLD_MONITOR("World Monitor"),
    FILE_TOOLS("File Tools"),
    BACKGROUND_JOBS("Background Jobs"),
}

/** What kind of media a [CommandStep.PlayInApp] is after. */
enum class PlayKind { SHORT, VIDEO, SONG, GENERIC }

/** Direction for volume/brightness commands. */
enum class LevelMode { UP, DOWN, MUTE, MAX, MIN }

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

    /**
     * Words that carry no command meaning and are stripped before matching.
     * "mujhe Instagram kholo" / "mera WhatsApp kholo" used to leave the
     * pronoun inside the app query ("mujhe instagram"), which matched
     * nothing and produced a false "installed nahi hai".
     *
     * "app" is deliberately NOT here: stripping it globally turns
     * "app band karo" (close foreground app) into bare "band karo" (Stop).
     * It is dropped from the app-name slot only — see [cleanAppQuery].
     * "thoda" is also not here: it can be part of a dictated search query;
     * device commands strip it locally instead.
     */
    private val FILLER = setOf(
        "please", "zara", "na", "ok", "okay", "hey", "aura", "iris", "jaldi", "abhi", "bhai",
        "kripya", "कृपया",
        "mujhe", "mujhko", "mera", "meri", "mere", "मुझे", "मेरा", "मेरी",
    )

    /**
     * Drop filler from an app-name slot: "instagram app" → "instagram",
     * "mujhe instagram" → "instagram". Only ever applied to the name part
     * of open/close/search, never to a dictated payload.
     */
    /** Politeness that may precede a dictated payload command. */
    private val PAYLOAD_LEADING_FILLER = setOf("please", "zara", "hey", "aura", "iris", "ok", "okay")

    private fun cleanAppQuery(query: String): String =
        query.split(' ')
            .filter { it.isNotEmpty() && it !in FILLER && it != "app" }
            .joinToString(" ")

    /** Segment separators for multi-step commands. */
    private val SEPARATORS = Regex("""\s*(?:,|;|\baur\b|\band\b|\bphir\b|\bthen\b|\buske baad\b|\biske baad\b)\s*""")

    fun parse(utterance: String): CommandParse {
        // Hindi STT gives Devanagari ("इंस्टाग्राम खोलो"); fold known command
        // and app words to Roman so every pattern below sees one script.
        val cleaned = HindiTextNormalizer.toRoman(normalize(utterance))
        if (cleaned.isBlank()) return CommandParse.NotACommand

        refusalFor(cleaned)?.let { return CommandParse.Refused(it) }

        val words = cleaned.split(' ')
        if (words.size > MAX_WORDS) return CommandParse.NotACommand

        // Payload commands first, on the WHOLE utterance: a dictated message
        // or prompt legitimately contains "aur"/"and" ("…bolo ki main aa raha
        // hoon aur khana kha liya"), and splitting first would shred it into
        // unknown segments and unclaim the command. The patterns are anchored
        // and guarded (app part must be a plausible app name, bare-search
        // query must carry no command verbs), so a real multi-step command
        // still falls through to segmenting below.
        // Only leading politeness is stripped here, never interior words:
        // "bolo ki mera phone kho gaya" must keep "mera" — it is dictated
        // payload, not filler. (Interior filler stripping is for the
        // segment patterns below, and even there the raw segment is tried
        // first for payloads.)
        val wholeWords = cleaned.split(' ').toMutableList()
        while (wholeWords.isNotEmpty() && wholeWords.first() in PAYLOAD_LEADING_FILLER) {
            wholeWords.removeAt(0)
        }
        val whole = wholeWords.joinToString(" ")
        val payload = whatsAppMessageFor(whole) ?: askAiFor(whole) ?: playFor(whole) ?: searchFor(whole)
        if (payload != null) return CommandParse.Plan(listOf(payload))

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
        // "AURA Assistant kholo" must be checked before filler stripping
        // eats "aura" and leaves a nameless "assistant". The executor
        // answers "main yahi hoon" — AURA is excluded from its own registry.
        if (rawSegment.trim() in AURA_SELF_PHRASES) {
            return SegmentResult.Step(CommandStep.OpenApp("aura assistant"))
        }
        val segment = stripQuestionFraming(
            rawSegment.split(' ').filter { it !in FILLER }.joinToString(" "),
        )
        if (segment.isBlank()) return SegmentResult.Unknown

        // --- generic setup / permission help ---
        // Before everything else: "screen kyun nahi dekh sakti" must not be
        // mistaken for an app or a task. The executor lists what is actually
        // missing and opens the first missing permission's page.
        if (segment in SETUP_PHRASES) {
            return SegmentResult.Step(CommandStep.SetupPermissions)
        }

        // --- v19 AI khabar, BEFORE generic taaza khabar ---
        // "AI khabar batao" is the AI/tech digest, never general
        // headlines. matchesAiNewsCommand itself refuses app-opening
        // phrases ("AI news app kholo" stays a launch).
        // Half-folded Devanagari: आज/की/बताओ fold to Roman, एआई/खबर do
        // not — fold एआई here so "आज की एआई खबर बताओ" reaches the digest.
        val aiNewsSegment = segment.replace("एआई", "ai").replace("ए आई", "ai")
        if (com.aura.aura_ui.newsroom.AiNewsDigest.matchesAiNewsCommand(aiNewsSegment)) {
            return SegmentResult.Step(CommandStep.AiNews)
        }

        // --- taaza khabar / latest news (background fetch, no key) ---
        // Before search/open-app: "news dikhao" is a headline request, not
        // an app or an in-app search. Exact phrases only — "news app kholo"
        // still opens the app, and a topic ("cricket ki khabar batao") is
        // the agent's research job, not this top-headlines fast-path.
        if (segment in NEWS_PHRASES) {
            return SegmentResult.Step(CommandStep.LatestNews)
        }

        // --- describe the screen (Screen Vision System) ---
        // Before lock/open-app/search: "screen par kya hai" is a look, not
        // an app or a task. Exact phrases + a guarded locate pattern only;
        // anything richer stays with the agent.
        describeScreenFor(segment)?.let { return SegmentResult.Step(it) }

        // --- v19 game Hindi dub / video edit / Agent-tab screens ---
        // Before commentary/stop/close/open-app: "hindi dubbing band
        // karo" stops the dub session (not closing an app called Hindi
        // Dubbing), "video edit karo" is Iris's editor (not a task for
        // some video app), and "world monitor kholo" names an Agent-tab
        // screen (not an installed app to hunt for).
        if (segment in GAME_DUB_ON_PHRASES) {
            return SegmentResult.Step(CommandStep.GameDub)
        }
        if (segment in GAME_DUB_OFF_PHRASES) {
            return SegmentResult.Step(CommandStep.Commentary(on = false))
        }
        // Bare "dubbing chalu karo" names no game/Hindi mode — it could
        // mean dubbing a video, so it stays with the agent. Without this
        // guard the generic open-app suffix ("<app> chalu karo") claims
        // it as launching an app called "dubbing".
        if (segment in BARE_DUBBING_PHRASES) {
            return SegmentResult.Unknown
        }
        if (segment in VIDEO_EDIT_PHRASES) {
            return SegmentResult.Step(CommandStep.VideoEdit)
        }
        INTERNAL_SCREEN_PHRASES[segment]?.let {
            return SegmentResult.Step(CommandStep.OpenInternalScreen(it))
        }

        // --- v18 commentary + camera vision ---
        // Before stop/close/open-app: "commentary band karo" is not a
        // generic stop, and "camera se dekho" is not opening the Camera app.
        if (segment in COMMENTARY_ON_PHRASES) {
            return SegmentResult.Step(CommandStep.Commentary(on = true))
        }
        if (segment in COMMENTARY_OFF_PHRASES) {
            return SegmentResult.Step(CommandStep.Commentary(on = false))
        }
        cameraVisionFor(segment)?.let { return SegmentResult.Step(it) }

        // --- lock / unlock (before generic open-app: "screen lock karo" is not an app) ---
        if (segment in LOCK_PHRASES || LOCK_REGEX.matches(segment)) {
            return SegmentResult.Step(CommandStep.LockScreen)
        }
        if (segment in UNLOCK_PHRASES || UNLOCK_REGEX.matches(segment)) {
            return SegmentResult.Step(CommandStep.WakeToLockScreen)
        }

        // --- stop (mirrors VoiceControl's bare-utterance rule) ---
        if (segment in STOP_PHRASES) return SegmentResult.Step(CommandStep.Stop)

        // --- call control (v18): answer / hang up. Before call-a-contact
        // below, whose English regex would otherwise read "uthao" in
        // "call uthao" as a contact name. Exact phrases only.
        if (segment in ANSWER_CALL_PHRASES) {
            return SegmentResult.Step(CommandStep.AnswerCall)
        }
        if (segment in HANG_UP_CALL_PHRASES) {
            return SegmentResult.Step(CommandStep.HangUpCall)
        }

        // --- navigation ---
        if (segment in BACK_PHRASES) return SegmentResult.Step(CommandStep.Back)
        if (segment in HOME_PHRASES) return SegmentResult.Step(CommandStep.Home)
        if (segment in RECENTS_PHRASES) return SegmentResult.Step(CommandStep.Recents)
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

        // Purchase/payment taps are consequential exactly like send/post:
        // the command alone is never consent to spend money.
        if (segment in PURCHASE_PHRASES) {
            return SegmentResult.Step(
                CommandStep.ConfirmTap(
                    actionId = "purchase",
                    description = "Purchase",
                    fallbackLabels = listOf(
                        "Buy now", "Place order", "Place your order",
                        "Pay now", "Confirm order", "Checkout",
                    ),
                    confirmQuestion = "Purchase/payment kar doon? Isme paise kat sakte hain — " +
                        "screen par amount dekhkar confirm karo.",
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

        // --- deterministic device commands ---
        // Before close/open-app: "torch band karo" is the flashlight, not an
        // app called Torch; "awaaz band karo" is mute, not a close.
        deviceCommandFor(segment)?.let { return SegmentResult.Step(it) }

        // --- dictated WhatsApp message / AI prompt / in-app search ---
        // Checked before sections and open-app: these carry free-text
        // payloads that must never be mistaken for an app name. The raw
        // segment is tried first so filler stripping cannot eat dictated
        // words ("bolo ki mera phone kho gaya"); the stripped form is the
        // fallback for "mujhe whatsapp par …" framings.
        val rawPayloadWords = stripQuestionFraming(rawSegment.trim())
            .split(' ').toMutableList()
        while (rawPayloadWords.isNotEmpty() &&
            rawPayloadWords.first() in PAYLOAD_LEADING_FILLER
        ) {
            rawPayloadWords.removeAt(0)
        }
        val rawPayload = rawPayloadWords.joinToString(" ")
        whatsAppMessageFor(rawPayload)?.let { return SegmentResult.Step(it) }
        askAiFor(rawPayload)?.let { return SegmentResult.Step(it) }
        playFor(rawPayload)?.let { return SegmentResult.Step(it) }
        searchFor(rawPayload)?.let { return SegmentResult.Step(it) }
        whatsAppMessageFor(segment)?.let { return SegmentResult.Step(it) }
        askAiFor(segment)?.let { return SegmentResult.Step(it) }
        playFor(segment)?.let { return SegmentResult.Step(it) }
        searchFor(segment)?.let { return SegmentResult.Step(it) }

        // --- call a contact (dialer pre-fill; user presses call) ---
        callFor(segment)?.let { return SegmentResult.Step(it) }

        // --- known in-app sections ("reels kholo", "reels mein jao") ---
        sectionFor(segment)?.let { return SegmentResult.Step(it) }

        // --- close app: "<app> band karo" (bare "band karo" stayed Stop) ---
        closeAppFor(segment)?.let { return SegmentResult.Step(it) }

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
     * Polite question framing carries no command meaning: "kya tum
     * Instagram khol do", "Instagram khol sakti ho", "kya tum volume badha
     * sakti ho". Strip the head ("kya tum/aap", bare "tum/aap") and the
     * tail ("sakti ho" / "sakte ho" / "sakti hai") so the command inside
     * matches the same patterns as the direct form. Applied per segment,
     * never to a dictated payload.
     */
    private fun stripQuestionFraming(segment: String): String {
        var s = segment
        for (head in QUESTION_HEADS) {
            if (s.startsWith("$head ")) {
                s = s.removePrefix("$head ").trim()
                break
            }
        }
        for (tail in QUESTION_TAILS) {
            if (s.endsWith(" $tail")) {
                s = s.removeSuffix(" $tail").trim()
                break
            }
        }
        return s
    }

    private val QUESTION_HEADS = listOf("kya tum", "kya aap", "kya tu", "tum", "aap")
    private val QUESTION_TAILS = listOf(
        "sakti ho", "sakte ho", "sakti hai", "sakte hai", "sakti", "sakte",
    )

    private val SETUP_PHRASES = setOf(
        "setup poora karo", "setup pura karo", "setup complete karo",
        "setup kar do", "setup karo",
        "permission theek karo", "permissions theek karo",
        "permission thik karo", "permissions thik karo",
        "permission setup karo", "permissions setup karo",
        "sab permission on karo", "sari permission on karo",
        "saari permission on karo", "permission on karo",
        "screen kyun nahi dekh sakti", "screen kyon nahi dekh sakti",
        "screen kyun nahi dekh sakte", "screen kyun nahi dikh rahi",
        // After the "sakti" question tail is stripped, this is what remains.
        "screen kyun nahi dekh", "screen kyon nahi dekh",
    )

    /**
     * Taaza khabar / latest news. Exact phrases (post filler-strip and
     * question-framing strip, so "mujhe aaj ki taaza khabar batao" and
     * "kya tum latest news bata sakti ho" land here too — the latter
     * leaves the bare "bata" forms below). Devanagari entries are the
     * half-folded shapes HindiTextNormalizer actually produces: आज/की/
     * बताओ fold to Roman, ताज़ा/खबर/सुनाओ/समाचार do not.
     */
    private val NEWS_PHRASES = setOf(
        // Roman Hinglish
        "aaj ki taaza khabar batao", "aaj ki taza khabar batao",
        "aaj ki taaza khabar sunao", "aaj ki taza khabar sunao",
        "aaj ki taaza khabar bata", "aaj ki taza khabar bata",
        "aaj ki taaza khabar", "aaj ki taza khabar",
        "taaza khabar batao", "taza khabar batao",
        "taaza khabar sunao", "taza khabar sunao",
        "taaza khabar bata", "taza khabar bata",
        "aaj ki khabar batao", "aaj ki khabar sunao",
        "aaj ki khabar bata", "aaj ki khabar kya hai", "aaj ki khabar",
        "khabar batao", "khabar sunao", "khabar bata", "khabar dikhao",
        "khabrein batao", "khabrein sunao", "khabar kya hai",
        "aaj ka samachar batao", "aaj ka samachar sunao", "aaj ka samachar",
        "aaj ke samachar batao", "aaj ke samachar sunao",
        "samachar batao", "samachar sunao",
        "aaj ki news batao", "aaj ki news sunao", "aaj ki news",
        "taaza news batao", "taza news batao",
        "news batao", "news sunao", "news bata", "news dikhao", "news padho",
        // English
        "latest news", "latest news batao", "latest news sunao",
        "latest news bata", "latest news dikhao", "latest news kya hai",
        "todays news", "today news", "news update", "news updates",
        "news headlines", "top headlines", "headlines batao",
        // Devanagari (half-folded, see doc above)
        "aaj ki ताज़ा खबर batao", "aaj ki ताजा खबर batao",
        "aaj ki ताज़ा खबर सुनाओ", "aaj ki ताजा खबर सुनाओ",
        "aaj ki ताज़ा खबर", "aaj ki ताजा खबर",
        "ताज़ा खबर batao", "ताजा खबर batao",
        "ताज़ा खबर सुनाओ", "ताजा खबर सुनाओ",
        "aaj ki खबर batao", "aaj ki खबर सुनाओ", "aaj ki खबर",
        "खबर batao", "खबर सुनाओ", "खबरें सुनाओ", "खबरें batao",
        "aaj ka समाचार batao", "aaj ka समाचार सुनाओ", "aaj ka समाचार",
        "समाचार batao", "समाचार सुनाओ",
        "न्यूज़ batao", "न्यूज batao", "न्यूज़ सुनाओ", "न्यूज सुनाओ",
    )

    /** "Screen par kya hai" family. See [CommandStep.DescribeScreen]. */
    private fun describeScreenFor(segment: String): CommandStep.DescribeScreen? {
        // "is tasveer mein kya hai batao" — the trailing batao is framing,
        // not a different command.
        val core = segment
            .removeSuffix(" batao").removeSuffix(" bata")
            .removeSuffix(" sunao").trim()
        if (core in DESCRIBE_PICTURE_PHRASES) {
            return CommandStep.DescribeScreen(focus = null, picture = true)
        }
        if (core in DESCRIBE_SCREEN_PHRASES) {
            return CommandStep.DescribeScreen(focus = null, picture = false)
        }
        val focus = LOCATE_REGEX.matchEntire(segment)?.groupValues?.get(1)?.trim()
            ?: return null
        // "ye button kahan hai" has no name to locate — describe the screen
        // and its buttons instead of hunting for an element called "ye".
        val cleaned = focus.removeSuffix(" wala").removeSuffix(" wali").trim()
        if (cleaned.isEmpty() || cleaned in LOCATE_GUARD_FOCUS) {
            return CommandStep.DescribeScreen(focus = null, picture = false)
        }
        if (cleaned.split(' ').size > 3) return null
        return CommandStep.DescribeScreen(focus = cleaned, picture = false)
    }

    private val DESCRIBE_SCREEN_PHRASES = setOf(
        "screen par kya hai", "screen pe kya hai", "screen par kya kya hai",
        "is screen par kya hai", "is screen pe kya hai",
        "screen par kya dikh raha hai", "screen pe kya dikh raha hai",
        "screen par kya dikh raha", "screen pe kya dikh raha",
        "ye kya dikh raha hai", "yeh kya dikh raha hai", "ye kya dikh raha",
        "ye kya hai screen par", "screen par ye kya hai",
        "screen par kya likha hai", "screen pe kya likha hai",
        "ye kya likha hai", "is par kya likha hai",
        "screen padho", "screen padh kar batao", "screen padh ke batao",
        "screen describe karo", "screen ka varnan karo",
        "batao screen par kya hai", "dekho screen par kya hai",
        "screen dekho", "screen dekh kar batao", "screen dekh ke batao",
        "what is on screen", "what is on the screen", "whats on the screen",
        "what is on my screen", "describe the screen", "describe screen",
        "read the screen", "read screen", "what am i looking at",
        "स्क्रीन पर क्या है", "ये क्या दिख रहा है",
    )

    private val DESCRIBE_PICTURE_PHRASES = setOf(
        "is photo mein kya hai", "photo mein kya hai", "is photo me kya hai",
        "ye photo kya hai", "is tasveer mein kya hai", "tasveer mein kya hai",
        "is image mein kya hai", "image mein kya hai",
        "is video mein kya hai", "video mein kya hai",
        "video mein kya dikh raha hai", "is video mein kya dikh raha hai",
        "photo mein kya dikh raha hai", "is photo mein kya dikh raha hai",
        "ye tasveer kya hai", "ye image kya hai",
        "what is in this photo", "what is in this picture",
        "what is in this image", "what is in this video",
        "describe this photo", "describe this image", "describe this picture",
    )

    /**
     * "<naam> button/icon/tab kahan hai" — the control word is required, so
     * "Rahul kahan hai" (a person, a location question) is never claimed as
     * a screen locate.
     */
    private val LOCATE_REGEX = Regex(
        "^(.+?)(?: wala| wali)? (?:button|icon|tab|option|menu) kahan (?:hai|dikh raha hai|dikh rahi hai)$",
    )

    private val LOCATE_GUARD_FOCUS = setOf("ye", "yeh", "woh", "wo", "mera", "meri", "is", "us")

    // ── v18 Screen Commentary / Camera Vision phrases ────────────────────
    // Exact phrases only. Bare "ye kya hai" stays with the screen/agent
    // lanes (the user is usually looking at the phone); camera vision
    // requires a camera/physical-world word so the two senses never
    // fight over the same utterance.
    private val COMMENTARY_ON_PHRASES = setOf(
        "commentary chalu karo", "commentary chalu kar do", "commentary shuru karo",
        "commentary start karo", "commentary on karo", "commentary chalao",
        "commentary karo", "screen commentary chalu karo",
        "screen ki commentary karo", "live commentary chalu karo",
        "start commentary", "commentary chalu", "कमेंट्री चालू करो",
    )

    private val COMMENTARY_OFF_PHRASES = setOf(
        "commentary band karo", "commentary band kar do", "commentary roko",
        "commentary stop karo", "commentary off karo", "commentary band",
        "stop commentary", "कमेंट्री बंद करो",
    )

    // ── v19 Game Hindi Dub / Video Auto-Edit / Agent-tab screens ─────────
    // Exact phrases only, same rule as commentary. Bare "dubbing chalu
    // karo" is deliberately NOT claimed — it could mean dubbing a video,
    // which is a different job; the game/Hindi word must be present.
    private val GAME_DUB_ON_PHRASES = setOf(
        "game dubbing chalu karo", "game dubbing chalu kar do",
        "game dubbing shuru karo", "game dubbing on karo",
        "game hindi dubbing chalu karo", "game hindi dub chalu karo",
        "hindi dubbing chalu karo", "hindi dubbing chalu kar do",
        "hindi dubbing shuru karo", "hindi dubbing on karo",
        "hindi dubbing", "hindi dub chalu karo",
        "game commentary chalu karo", "game commentary chalu kar do",
        "game commentary shuru karo", "game commentary on karo",
        "game commentary karo", "game commentary",
        "start game dubbing", "start hindi dubbing",
    )

    // The dub session stops with the existing commentary phrase; these
    // name the same stop by the mode the user started.
    private val GAME_DUB_OFF_PHRASES = setOf(
        "game dubbing band karo", "game dubbing band kar do",
        "hindi dubbing band karo", "hindi dubbing band kar do",
        "game commentary band karo", "game commentary band kar do",
        "stop game dubbing", "stop hindi dubbing",
    )

    // Bare dubbing with a start verb: deliberately unclaimed (see above).
    private val BARE_DUBBING_PHRASES = setOf(
        "dubbing chalu karo", "dubbing chalu kar do", "dubbing shuru karo",
        "dubbing on karo", "dubbing start karo", "start dubbing",
    )

    private val VIDEO_EDIT_PHRASES = setOf(
        "video edit karo", "video edit kar do", "video edit karna hai",
        "video edit kholo", "video editing karo", "video editing kar do",
        "video editor kholo", "video auto edit karo",
        "video auto edit kholo", "auto video edit karo",
        "edit video", "open video editor",
        // Half-folded Devanagari (वीडियो folds to video, एडिट does not).
        "video एडिट karo", "video एडिट kar do",
    )

    /**
     * Agent-tab screens by voice name. There is no activity/intent for
     * these, so the step only points the user at the Agent tab — the
     * executor's reply says exactly that.
     */
    private val INTERNAL_SCREEN_PHRASES: Map<String, InternalScreen> = mapOf(
        "visual hub kholo" to InternalScreen.VISUAL_HUB,
        "visual hub khol do" to InternalScreen.VISUAL_HUB,
        "visual hub dikhao" to InternalScreen.VISUAL_HUB,
        "visual hub open karo" to InternalScreen.VISUAL_HUB,
        "visual hub" to InternalScreen.VISUAL_HUB,
        "tasveer bana kar samjhao" to InternalScreen.VISUAL_HUB,
        "tasveer bana ke samjhao" to InternalScreen.VISUAL_HUB,
        "drawing bana kar samjhao" to InternalScreen.VISUAL_HUB,
        "bana kar samjhao" to InternalScreen.VISUAL_HUB,
        "dikhakar samjhao" to InternalScreen.VISUAL_HUB,
        "explore kholo" to InternalScreen.EXPLORE,
        "explore khol do" to InternalScreen.EXPLORE,
        "explore dikhao" to InternalScreen.EXPLORE,
        "explore open karo" to InternalScreen.EXPLORE,
        "your world kholo" to InternalScreen.EXPLORE,
        "your world dikhao" to InternalScreen.EXPLORE,
        "aaj ki picks" to InternalScreen.EXPLORE,
        "guided tour chalao" to InternalScreen.EXPLORE,
        "tour chalao" to InternalScreen.EXPLORE,
        "first meeting" to InternalScreen.EXPLORE,
        "visual memories kholo" to InternalScreen.EXPLORE,
        "floating bar on karo" to InternalScreen.EXPLORE,
        "notes aur todo" to InternalScreen.EXPLORE,
        "world monitor kholo" to InternalScreen.WORLD_MONITOR,
        "world monitor khol do" to InternalScreen.WORLD_MONITOR,
        "world monitor dikhao" to InternalScreen.WORLD_MONITOR,
        "world monitor open karo" to InternalScreen.WORLD_MONITOR,
        "world monitor" to InternalScreen.WORLD_MONITOR,
        "khabar naksha kholo" to InternalScreen.WORLD_MONITOR,
        "khabar naksha khol do" to InternalScreen.WORLD_MONITOR,
        "khabar naksha dikhao" to InternalScreen.WORLD_MONITOR,
        "khabar naksha" to InternalScreen.WORLD_MONITOR,
        "duniya ka naksha kholo" to InternalScreen.WORLD_MONITOR,
        "file tools kholo" to InternalScreen.FILE_TOOLS,
        "file tools khol do" to InternalScreen.FILE_TOOLS,
        "file tools dikhao" to InternalScreen.FILE_TOOLS,
        "file tools open karo" to InternalScreen.FILE_TOOLS,
        "file tools" to InternalScreen.FILE_TOOLS,
        "background jobs kholo" to InternalScreen.BACKGROUND_JOBS,
        "background jobs khol do" to InternalScreen.BACKGROUND_JOBS,
        "background jobs dikhao" to InternalScreen.BACKGROUND_JOBS,
        "background jobs open karo" to InternalScreen.BACKGROUND_JOBS,
        "background jobs" to InternalScreen.BACKGROUND_JOBS,
        "background job kholo" to InternalScreen.BACKGROUND_JOBS,
    )

    private val CAMERA_VISION_PHRASES = mapOf(
        "saamne kya hai" to "Saamne kya hai?",
        "mere saamne kya hai" to "Saamne kya hai?",
        "haath mein kya hai" to "Haath mein kya hai?",
        "haath me kya hai" to "Haath mein kya hai?",
        "is cheez par kya likha hai" to "Is cheez par kya likha hai?",
        "is cheez pe kya likha hai" to "Is cheez par kya likha hai?",
        "camera vision chalu karo" to "Ye kya hai?",
        "camera vision kholo" to "Ye kya hai?",
        "camera kholkar dekho" to "Ye kya hai?",
        "camera khol ke dekho" to "Ye kya hai?",
        "what is in front of me" to "What is in front of me?",
        "look through the camera" to "What is this?",
    )

    private fun cameraVisionFor(segment: String): CommandStep.CameraVision? {
        CAMERA_VISION_PHRASES[segment]?.let { return CommandStep.CameraVision(it) }
        // "camera se dekho ye kya hai" / "camera se batao ispar kya likha hai":
        // the tail is the user's question, kept verbatim for the camera screen.
        for (prefix in listOf("camera se dekho", "camera se batao", "camera mein dekho")) {
            if (segment == prefix) return CommandStep.CameraVision("Ye kya hai?")
            if (segment.startsWith("$prefix ")) {
                val tail = segment.removePrefix(prefix).trim()
                if (tail.split(' ').size in 1..8) {
                    return CommandStep.CameraVision(
                        tail.replaceFirstChar { it.uppercase() } + "?",
                    )
                }
            }
        }
        return null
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
        "dikhao", "chalao", "open karo", "open", "tab kholo", "karo",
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
        // "Instagram app kholo" names the app "instagram", not "instagram app".
        val cleaned = cleanAppQuery(query)
        return cleaned.takeIf { isPlausibleAppQuery(it) }
    }

    private val OPEN_SUFFIXES = listOf(
        "kholna hai", "open karna hai", "khol karna hai", "open karni hai",
        "khol dijiye", "open kar dijiye", "khol do", "kholo",
        "kholna", "khol de", "khol", "open karo", "open kar do", "open kar", "open",
        "shuru karo", "shuru kar do", "start karo", "start kar do",
        "chalao", "chala do", "launch karo", "chalu karo", "chalu kar do",
        "mein jao", "me jao",
    )
    private val OPEN_PREFIXES = listOf("open", "launch", "start", "kholo")

    /**
     * Words that mean the "app" part is really a task, not a name — UNLESS
     * the whole query is exactly an app that carries that name. "Video
     * kholo", "Phone kholo", "Messages kholo", "Lock kholo" are app launches
     * on this phone; the old blanket ban made those apps unopenable by voice.
     * The parser cannot see the registry, so it claims the launch and the
     * executor resolves honestly (not-installed is said plainly; "lock"
     * falls back to wake-to-lock-screen when no Lock app exists).
     */
    private val NON_APP_WORDS = setOf(
        "message", "photo", "video", "reel", "reels", "call", "ko", "ka", "ki",
        "mein", "par", "se", "bhejo", "bhej", "dikhao", "batao", "search",
        "screen", "phone", "mobile", "device", "lock", "unlock",
        "kholo", "khol", "open", "band", "chalao", "shuru", "lagao",
        "dhundho", "khojo", "badhao",
    )

    /** Whole queries that ARE app names despite containing a [NON_APP_WORDS] word. */
    private val APP_NAME_EXCEPTIONS = setOf(
        "video", "videos", "phone", "messages", "message", "photo", "photos",
        "call", "lock", "music", "browser", "camera", "clock", "alarm",
        "timer", "notes", "files", "albums", "gallery", "settings",
        "contacts", "calendar", "calculator", "compass", "weather",
        "themes", "recorder", "safety", "tips", "feedback", "maps",
        "meet", "google", "gmail", "chrome", "youtube", "whatsapp",
        "instagram", "telegram", "facebook", "claude", "gemini",
        "chatgpt", "capcut", "flipkart", "pinterest", "snaptube",
        "moviebox", "kuaishou", "rednote", "easyshare", "imanager",
        "airtel", "instinct", "muse",
    )

    /** 1–3 words, no task verbs — or an exact known app name. */
    private fun isPlausibleAppQuery(query: String): Boolean {
        if (query.isBlank() || query.split(' ').size > 3) return false
        if (query in APP_NAME_EXCEPTIONS) return true
        return query.split(' ').none { it in NON_APP_WORDS }
    }

    private val AURA_SELF_PHRASES = setOf(
        "aura assistant kholo", "aura assistant open karo",
        "open aura assistant", "aura kholo", "aura open karo", "open aura",
        "aura assistant khol do", "aura assistant shuru karo",
        "iris kholo", "iris open karo", "open iris", "iris assistant kholo",
        "iris khol do", "iris shuru karo",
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
        "unlock my phone", "screen kholo",
        // "lock kholo" is deliberately NOT here: this phone has a Lock app,
        // and an exact app match opens the app. The executor falls back to
        // wake-to-lock-screen only when no Lock app is installed.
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

    // Call Control (v18). Devanagari forms are what HindiTextNormalizer
    // produces (कॉल→call, उठाओ→uthao, काटो→kaato) plus raw fallbacks.
    private val ANSWER_CALL_PHRASES = setOf(
        "call uthao", "call utha lo", "call utha do", "phone uthao",
        "phone utha lo", "call receive karo", "call pick karo",
        "pick up the call", "answer the call", "answer call", "pick up",
        "कॉल उठाओ", "फोन उठाओ",
    )
    private val HANG_UP_CALL_PHRASES = setOf(
        "call kaato", "call kaat do", "call cut karo", "call cut kar do",
        "phone kaato", "phone kaat do", "call band karo", "call reject karo",
        "call cancel karo", "hang up", "hang up the call", "end the call",
        "end call", "reject the call", "reject call",
        "कॉल काटो", "कॉल काट दो",
    )

    private val BACK_PHRASES = setOf(
        "back jao", "back karo", "back", "go back", "peeche jao", "piche jao",
        "wapas jao", "वापस जाओ", "पीछे जाओ",
    )

    private val HOME_PHRASES = setOf(
        "home jao", "home par jao", "home pe jao", "home screen par jao",
        "home screen", "go home", "home", "home kholo", "home screen kholo",
    )

    private val RECENTS_PHRASES = setOf(
        "recents kholo", "recents dikhao", "recent apps kholo",
        "recent apps dikhao", "recent apps", "recents",
        "open recents", "show recents", "pichle apps dikhao",
        "khule apps dikhao", "रीसेंट्स खोलो",
    )

    private val PURCHASE_PHRASES = setOf(
        "buy kar do", "buy karo", "kharid lo", "kharido",
        "purchase kar do", "purchase karo", "order kar do", "order karo",
        "place order karo", "place order kar do",
        "payment kar do", "payment karo", "pay kar do", "pay karo",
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
        """^(gemini|chatgpt|chat gpt|claude) se (?:poochho|puchho|pooch|puch|poocho) (.+)$""",
    )
    private val ASK_AI_LIKHO_REGEX = Regex(
        """^(gemini|chatgpt|chat gpt|claude) (?:mein|par|pe) (.+?) (?:likho|type karo)$""",
    )
    private val ASK_AI_ENGLISH_REGEX = Regex(
        """^ask (gemini|chatgpt|chat gpt|claude) (.+)$""",
    )

    /**
     * "YouTube par lofi music search karo" / "Chrome mein weather khojo" /
     * bare "lofi music search karo" (foreground app, else web).
     * The app part is 1–2 words with no task verbs, mirroring open-app.
     */
    private fun searchFor(segment: String): CommandStep.SearchInApp? {
        SEARCH_IN_APP_REGEX.matchEntire(segment)?.let { m ->
            val app = cleanAppQuery(m.groupValues[1].trim())
            val query = m.groupValues[2].trim()
            // 3-word app names are real ("Free Fire MAX par …"); the
            // plausible-name check keeps task fragments out of the app slot.
            if (isPlausibleAppQuery(app) && query.isNotBlank()) {
                return CommandStep.SearchInApp(app, query)
            }
            return null
        }
        SEARCH_BARE_REGEX.matchEntire(segment)?.let { m ->
            val query = m.groupValues[1].trim()
            // "search kholo" is the section tap, already handled earlier in
            // spirit; a 1-word query that is a section name is not a search.
            // A query carrying command verbs is a multi-step utterance the
            // whole-utterance pass must not swallow ("Instagram kholo aur
            // lofi search karo" segments into open + bare search).
            if (query.isNotBlank() &&
                query !in SECTION_WORDS.values.flatten() &&
                query.split(' ').none { it in BARE_SEARCH_GUARD_WORDS }
            ) {
                return CommandStep.SearchInApp(null, query)
            }
        }
        return null
    }

    /**
     * Find-and-play (v22, user report: "ek Free Fire short video chalao"
     * got a confused reply instead of YouTube search + play):
     *  - "<app> par/mein <query> chalao/dikhao" — app named, any query.
     *  - "play <query> on <app>" — English form.
     *  - bare "(ek) <query> chalao" — only when the query carries a media
     *    noun (short/video/gaana/…), so "Free Fire chalao" still launches
     *    the game and "YouTube chalao" still just opens YouTube.
     * The executor resolves the app from context when none is named.
     */
    private fun playFor(segment: String): CommandStep.PlayInApp? {
        PLAY_IN_APP_REGEX.matchEntire(segment)?.let { m ->
            val app = cleanAppQuery(m.groupValues[1].trim())
            val query = cleanPlayQuery(m.groupValues[2])
            if (app !in PLAY_NON_APP && isPlausibleAppQuery(app) &&
                query.isNotBlank()
            ) {
                return CommandStep.PlayInApp(app, query, playKindOf(query))
            }
            return null
        }
        PLAY_ENGLISH_REGEX.matchEntire(segment)?.let { m ->
            val query = cleanPlayQuery(m.groupValues[1])
            val app = cleanAppQuery(m.groupValues[2].trim())
            if (app !in PLAY_NON_APP && isPlausibleAppQuery(app) &&
                query.isNotBlank()
            ) {
                return CommandStep.PlayInApp(app, query, playKindOf(query))
            }
            return null
        }
        PLAY_BARE_REGEX.matchEntire(segment)?.let { m ->
            val query = cleanPlayQuery(m.groupValues[1])
            if (query.isNotBlank() && hasMediaNoun(query)) {
                return CommandStep.PlayInApp(null, query, playKindOf(query))
            }
        }
        return null
    }

    /** "ek/koi/a" lead-ins and trailing filler out of a play query. */
    private fun cleanPlayQuery(raw: String): String {
        var q = raw.trim()
        for (head in listOf("ek ", "koi ", "a ", "an ", "the ")) {
            if (q.startsWith(head)) {
                q = q.removePrefix(head).trim()
                break
            }
        }
        // Command verbs inside the query mean a multi-step utterance the
        // fast path must not swallow.
        if (q.split(' ').any { it in PLAY_QUERY_GUARD_WORDS }) return ""
        if (q.split(' ').size > 8) return ""
        return q
    }

    private fun hasMediaNoun(query: String): Boolean =
        query.split(' ').any { it in MEDIA_NOUNS }

    private fun playKindOf(query: String): PlayKind {
        val words = query.split(' ').toSet()
        return when {
            "short" in words || "shorts" in words -> PlayKind.SHORT
            words.any { it in SONG_NOUNS } -> PlayKind.SONG
            words.any { it in VIDEO_NOUNS } -> PlayKind.VIDEO
            else -> PlayKind.GENERIC
        }
    }

    private val PLAY_VERBS =
        "(?:chalao|chala do|chalaado|play karo|play kar do|dikhao|dikha do|lagao|lagaa do)"
    private val PLAY_IN_APP_REGEX = Regex(
        """^(.+?) (?:par|mein|pe) (.+?) $PLAY_VERBS$""",
    )
    private val PLAY_ENGLISH_REGEX = Regex(
        """^play (.+?) on (.+)$""",
    )
    private val PLAY_BARE_REGEX = Regex(
        """^(?:ek |koi |a |an )?(.+?) $PLAY_VERBS$""",
    )
    private val PLAY_NON_APP = setOf(
        "screen", "phone", "mobile", "device", "web", "internet",
    )
    private val PLAY_QUERY_GUARD_WORDS = setOf(
        "kholo", "khol", "open", "band", "bhejo", "search", "chalao",
    )
    private val SONG_NOUNS = setOf(
        "gaana", "gana", "song", "music", "bhajan", "qawwali", "ghazal",
        "track", "album",
    )
    private val VIDEO_NOUNS = setOf(
        "video", "movie", "film", "reel", "reels", "cartoon", "episode",
        "trailer", "clip",
    )
    private val MEDIA_NOUNS = SONG_NOUNS + VIDEO_NOUNS + setOf("short", "shorts")

    private val BARE_SEARCH_GUARD_WORDS = setOf(
        "kholo", "khol", "open", "band", "chalao", "search", "bhejo",
    )

    private val SEARCH_VERBS =
        "(?:search karo|search kar do|search kar|search|khoj karo|khojo|dhundho|dhoondho|dhundo|dhoondo)"
    private val SEARCH_IN_APP_REGEX = Regex(
        """^(.+?) (?:par|mein|pe) (.+?) $SEARCH_VERBS$""",
    )
    private val SEARCH_BARE_REGEX = Regex(
        """^(.+?) (?:search karo|search kar do|search kar|khoj karo|khojo|dhundho|dhoondho|dhundo|dhoondo)$""",
    )

    // --- deterministic device commands --------------------------------------
    //
    // Volume / brightness / torch / alarm / timer / call / close-app. These
    // have exact backend routes (AudioManager, Settings.System, CameraManager
    // torch, AlarmClock intents, ACTION_DIAL pre-fill), so claiming them here
    // is faster and more honest than an LLM round trip that might improvise.
    // Hindi and Hinglish forms both land here because Devanagari was folded
    // to Roman before parsing.

    private fun deviceCommandFor(rawSegment: String): CommandStep? {
        // Light politeness/degree filler: "thoda volume badhao",
        // "zara brightness kam karo", "please torch on karo". Stripped
        // here only, so a dictated search query keeps its words.
        var segment = rawSegment
        for (head in DEVICE_FILLER_HEADS) {
            if (segment.startsWith("$head ")) {
                segment = segment.removePrefix("$head ").trim()
                break
            }
        }
        volumeFor(segment)?.let { return it }
        brightnessFor(segment)?.let { return it }
        torchFor(segment)?.let { return it }
        alarmFor(segment)?.let { return it }
        timerFor(segment)?.let { return it }
        return null
    }

    private val DEVICE_FILLER_HEADS = listOf("thoda", "thora", "zara", "please")

    private fun volumeFor(segment: String): CommandStep.VolumeChange? {
        val mode = when {
            VOLUME_UP_REGEX.matches(segment) -> LevelMode.UP
            VOLUME_DOWN_REGEX.matches(segment) -> LevelMode.DOWN
            VOLUME_MUTE_REGEX.matches(segment) -> LevelMode.MUTE
            VOLUME_MAX_REGEX.matches(segment) -> LevelMode.MAX
            VOLUME_MIN_REGEX.matches(segment) -> LevelMode.MIN
            else -> return null
        }
        return CommandStep.VolumeChange(mode)
    }

    private val VOLUME_NOUN = "(?:volume|awaaz|aawaz|sound)"
    private val VOLUME_UP_REGEX = Regex(
        """^(?:$VOLUME_NOUN (?:ko )?(?:badhao|badha do|badha|zyada karo|zyada kar do|upar karo|increase karo|up karo|tez karo|tez kar do)|volume up|turn (?:the )?volume up|increase (?:the )?volume)$""",
    )
    private val VOLUME_DOWN_REGEX = Regex(
        """^(?:$VOLUME_NOUN (?:ko )?(?:kam karo|kam kar do|kam kar|ghatayo|ghata do|ghata|neeche karo|down karo|low karo|dheere karo|halki karo|halka karo)|volume down|turn (?:the )?volume down|decrease (?:the )?volume)$""",
    )
    private val VOLUME_MUTE_REGEX = Regex(
        """^(?:$VOLUME_NOUN (?:mute karo|mute kar do|band karo|band kar do)|mute karo|mute kar do|mute)$""",
    )
    private val VOLUME_MAX_REGEX = Regex(
        """^$VOLUME_NOUN (?:full karo|full kar do|max karo|maximum karo|poora karo)$""",
    )
    private val VOLUME_MIN_REGEX = Regex(
        """^$VOLUME_NOUN (?:min karo|minimum karo|sabse kam karo)$""",
    )

    private fun brightnessFor(segment: String): CommandStep.BrightnessChange? {
        val mode = when {
            BRIGHTNESS_UP_REGEX.matches(segment) -> LevelMode.UP
            BRIGHTNESS_DOWN_REGEX.matches(segment) -> LevelMode.DOWN
            BRIGHTNESS_MAX_REGEX.matches(segment) -> LevelMode.MAX
            BRIGHTNESS_MIN_REGEX.matches(segment) -> LevelMode.MIN
            else -> return null
        }
        return CommandStep.BrightnessChange(mode)
    }

    private val BRIGHTNESS_NOUN = "(?:brightness|roshni|screen brightness)"
    private val BRIGHTNESS_UP_REGEX = Regex(
        """^(?:$BRIGHTNESS_NOUN (?:ko )?(?:badhao|badha do|badha|zyada karo|zyada kar do|upar karo|tez karo)|brightness up|increase (?:the )?brightness)$""",
    )
    private val BRIGHTNESS_DOWN_REGEX = Regex(
        """^(?:$BRIGHTNESS_NOUN (?:ko )?(?:kam karo|kam kar do|kam kar|ghatayo|ghata do|ghata|neeche karo|halki karo|dim karo)|brightness down|decrease (?:the )?brightness)$""",
    )
    private val BRIGHTNESS_MAX_REGEX = Regex(
        """^$BRIGHTNESS_NOUN (?:full karo|full kar do|max karo|maximum karo|poori karo|poora karo)$""",
    )
    private val BRIGHTNESS_MIN_REGEX = Regex(
        """^$BRIGHTNESS_NOUN (?:min karo|minimum karo|sabse kam karo)$""",
    )

    private fun torchFor(segment: String): CommandStep.Torch? = when {
        TORCH_ON_REGEX.matches(segment) -> CommandStep.Torch(on = true)
        TORCH_OFF_REGEX.matches(segment) -> CommandStep.Torch(on = false)
        else -> null
    }

    private val TORCH_NOUN = "(?:torch|flashlight|flash light|flash)"
    private val TORCH_ON_REGEX = Regex(
        """^(?:$TORCH_NOUN (?:on karo|on kar do|chalao|chala do|jalao|jala do|chalu karo|on)|turn on (?:the )?$TORCH_NOUN|torch on|flashlight on)$""",
    )
    private val TORCH_OFF_REGEX = Regex(
        """^(?:$TORCH_NOUN (?:off karo|off kar do|band karo|band kar do|bujhayo|bujha do|off)|turn off (?:the )?$TORCH_NOUN|torch off|flashlight off)$""",
    )

    /** Hindi number words → value, for alarm/timer contexts only. */
    private val NUMBER_WORDS = mapOf(
        "ek" to 1, "do" to 2, "teen" to 3, "chaar" to 4, "paanch" to 5,
        "chhe" to 6, "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10,
        "gyarah" to 11, "barah" to 12, "pandrah" to 15, "bees" to 20,
        "tees" to 30, "chaalees" to 40, "pachaas" to 50, "saath" to 60,
    )

    private fun numberValue(token: String?): Int? =
        token?.let { it.toIntOrNull() ?: NUMBER_WORDS[it] }

    private val HOUR_TOKEN =
        """(\d{1,2}|ek|do|teen|chaar|paanch|chhe|saat|aath|nau|das|gyarah|barah)"""
    private val PERIOD_TOKEN = """(subah|shaam|raat|dopahar)"""

    /**
     * "subah 7 baje ka alarm lagao" / "alarm lagao shaam saat baje" /
     * "saade saat baje alarm lagao" (7:30) / "set alarm for 7:30 am".
     * A day word (kal/aaj) is accepted and ignored: the clock app sets the
     * next occurrence of that time, which is what the executor reports.
     */
    private fun alarmFor(segment: String): CommandStep.SetAlarm? {
        ALARM_HINGLISH_REGEX.matchEntire(segment)?.let { m ->
            return alarmFrom(
                period = m.groupValues[1].ifBlank { null },
                half = m.groupValues[2].ifBlank { null },
                hourToken = m.groupValues[3],
                minuteToken = m.groupValues[4].ifBlank { null },
            )
        }
        ALARM_VERB_FIRST_REGEX.matchEntire(segment)?.let { m ->
            return alarmFrom(
                period = m.groupValues[1].ifBlank { null },
                half = m.groupValues[2].ifBlank { null },
                hourToken = m.groupValues[3],
                minuteToken = m.groupValues[4].ifBlank { null },
            )
        }
        ALARM_ENGLISH_REGEX.matchEntire(segment)?.let { m ->
            val rawHour = m.groupValues[1].toIntOrNull() ?: return null
            val minute = m.groupValues[2].toIntOrNull() ?: 0
            val hour = when (m.groupValues[3]) {
                "pm" -> if (rawHour in 1..11) rawHour + 12 else rawHour
                "am" -> if (rawHour == 12) 0 else rawHour
                else -> rawHour
            }
            if (hour !in 0..23 || minute !in 0..59) return null
            return CommandStep.SetAlarm(hour, minute)
        }
        return null
    }

    private fun alarmFrom(
        period: String?,
        half: String?,
        hourToken: String,
        minuteToken: String?,
    ): CommandStep.SetAlarm? {
        val spokenHour = numberValue(hourToken) ?: return null
        // "saade saat" = 7:30, "paune aath" = 7:45 — only when no explicit
        // minute was spoken.
        val minute = minuteToken?.toIntOrNull() ?: when (half) {
            "saade" -> 30
            "paune" -> 45
            else -> 0
        }
        if (minute !in 0..59) return null
        // "paune aath" is 7:45 — a quarter TO eight, so the spoken hour is
        // the NEXT hour. "saade saat" is 7:30 and keeps the spoken hour.
        val baseHour = if (half == "paune" && minuteToken == null) {
            if (spokenHour == 1) 12 else spokenHour - 1
        } else {
            spokenHour
        }
        val hour = when (period) {
            "subah" -> if (baseHour == 12) 0 else baseHour
            "dopahar" -> if (baseHour in 1..11) baseHour + 12 else baseHour
            "shaam" -> if (baseHour in 1..11) baseHour + 12 else baseHour
            "raat" -> when {
                baseHour == 12 -> 0
                baseHour in 1..11 -> baseHour + 12
                else -> baseHour
            }
            else -> baseHour
        }
        if (hour !in 0..23) return null
        // With a period word the spoken hour must be a 12-hour value;
        // "shaam 19 baje" is a mis-hearing, not an alarm.
        if (period != null && spokenHour !in 1..12) return null
        return CommandStep.SetAlarm(hour, minute)
    }

    private val ALARM_HINGLISH_REGEX = Regex(
        """^(?:kal |aaj )?(?:$PERIOD_TOKEN )?(saade|paune)? ?$HOUR_TOKEN(?::(\d{2}))?(?: baje)?(?: ka)? alarm (?:lagao|laga do|set karo|set kar do)$""",
    )
    private val ALARM_VERB_FIRST_REGEX = Regex(
        """^alarm (?:lagao|laga do|set karo|set kar do) (?:kal |aaj )?(?:$PERIOD_TOKEN )?(saade|paune)? ?$HOUR_TOKEN(?::(\d{2}))?(?: baje)?$""",
    )
    private val ALARM_ENGLISH_REGEX = Regex(
        """^(?:set )?(?:an )?alarm (?:for|at) (\d{1,2})(?::(\d{2}))? ?(am|pm)?$""",
    )

    /** "5 minute ka timer lagao" / "timer lagao 10 minute" / "aadha ghanta ka timer". */
    private fun timerFor(segment: String): CommandStep.SetTimer? {
        val match = TIMER_HINGLISH_REGEX.matchEntire(segment)
            ?: TIMER_VERB_FIRST_REGEX.matchEntire(segment)
            ?: TIMER_ENGLISH_REGEX.matchEntire(segment)
            ?: return null
        val amountToken = match.groupValues[1]
        val unit = match.groupValues[2]
        val seconds = if (amountToken == "aadha") {
            if (unit.startsWith("ghant") || unit.startsWith("hour")) 1800 else return null
        } else {
            val amount = numberValue(amountToken) ?: return null
            amount * when {
                unit.startsWith("ghant") || unit.startsWith("hour") -> 3600
                unit.startsWith("second") -> 1
                else -> 60 // minute/min
            }
        }
        if (seconds !in 1..86_400) return null
        return CommandStep.SetTimer(seconds)
    }

    private val TIMER_AMOUNT = """(\d{1,3}|ek|do|teen|chaar|paanch|chhe|saat|aath|nau|das|pandrah|bees|tees|aadha)"""
    private val TIMER_UNIT = """(minute|minutes|min|ghanta|ghante|hour|hours|second|seconds)"""
    private val TIMER_HINGLISH_REGEX = Regex(
        """^$TIMER_AMOUNT $TIMER_UNIT (?:ka )?timer (?:lagao|laga do|set karo|set kar do|chalao)$""",
    )
    private val TIMER_VERB_FIRST_REGEX = Regex(
        """^timer (?:lagao|laga do|set karo|set kar do|chalao) $TIMER_AMOUNT $TIMER_UNIT$""",
    )
    private val TIMER_ENGLISH_REGEX = Regex(
        """^set (?:a )?timer for $TIMER_AMOUNT $TIMER_UNIT$""",
    )

    /**
     * "<naam> ko call karo" / "call karo Rahul" / "call Rahul" / dictated
     * number. The name is 1–3 words with no task verbs; pronouns and
     * ambiguous references are NOT claimed (the agent can ask who).
     */
    private fun callFor(segment: String): CommandStep.CallContact? {
        val name = CALL_HINGLISH_REGEX.matchEntire(segment)?.groupValues?.get(1)?.trim()
            ?: CALL_ENGLISH_REGEX.matchEntire(segment)?.groupValues?.get(1)?.trim()
            ?: return null
        if (name.isBlank() || name.split(' ').size > 3) return null
        if (name in CALL_NAME_GUARD) return null
        val digitsOnly = name.replace(" ", "")
        if (digitsOnly.all { it.isDigit() }) {
            // A dictated number needs enough digits to be one.
            return if (digitsOnly.length >= 10) CommandStep.CallContact(digitsOnly) else null
        }
        if (name.split(' ').any { it in NON_APP_WORDS || it in CALL_NAME_GUARD }) return null
        return CommandStep.CallContact(name)
    }

    private val CALL_HINGLISH_REGEX = Regex(
        """^(.+?) ko (?:call karo|call kar do|call lagao|phone karo|phone kar do)$""",
    )
    private val CALL_ENGLISH_REGEX = Regex(
        """^call (?:karo |kar do )?(.+)$""",
    )
    private val CALL_NAME_GUARD = setOf(
        "mujhe", "mujhko", "isko", "ise", "use", "usko", "kisi", "koi",
        "kholo", "band", "whatsapp", "message", "search",
        // "mujhe call karo" filler-strips to "call karo", whose regex
        // would otherwise read "karo" as the contact name.
        "karo", "kar", "do",
        // Call-control verbs are never contact names (v18).
        "uthao", "utha", "kaato", "kaat", "receive", "pick", "reject",
    )

    /**
     * "<app> band karo" / "close <app>" / "ye app band karo" (foreground).
     * Alarm/timer/tab are excluded: "alarm band karo" means cancel the
     * alarm, not close the Clock app — that stays with the agent.
     */
    private fun closeAppFor(segment: String): CommandStep.CloseApp? {
        if (segment in CLOSE_FOREGROUND_PHRASES) return CommandStep.CloseApp(null)
        val rawQuery = CLOSE_SUFFIX_REGEX.matchEntire(segment)?.groupValues?.get(1)?.trim()
            ?: CLOSE_PREFIX_REGEX.matchEntire(segment)?.groupValues?.get(1)?.trim()
            ?: return null
        // "Instagram app band karo" / "mera Instagram band karo".
        val query = cleanAppQuery(rawQuery)
        if (query in CLOSE_GUARD_QUERIES) return null
        if (!isPlausibleAppQuery(query)) return null
        return CommandStep.CloseApp(query)
    }

    private val CLOSE_FOREGROUND_PHRASES = setOf(
        "ye app band karo", "app band karo", "isko band karo", "ise band karo",
        "ye band karo", "app close karo", "close this app",
    )
    private val CLOSE_SUFFIX_REGEX = Regex(
        """^(.+?) (?:band karo|band kar do|band kar|close karo|close kar do|close kar)$""",
    )
    private val CLOSE_PREFIX_REGEX = Regex("""^close (.+)$""")
    private val CLOSE_GUARD_QUERIES = setOf(
        "alarm", "timer", "tab", "screen", "mobile", "device", "reels",
        "reel", "video call", "call",
    )

    /**
     * Hard-limit refusals. Matched on the whole normalized utterance before
     * segmenting, so "screenshot lo aur Instagram kholo" is refused as a
     * whole rather than half-executed. On-screen reading the agent already
     * does for a task is untouched — only capture commands and background /
     * notification reading are refused here.
     */
    private fun refusalFor(cleaned: String): String? {
        // Looking to ANSWER is not capturing to keep: "is tasveer mein kya
        // hai batao" is a describe request, and refusing it as a capture
        // command broke Screen Vision's own phrase family.
        if (DESCRIBE_SCREEN_PHRASES.any { cleaned == it || cleaned.startsWith("$it ") } ||
            DESCRIBE_PICTURE_PHRASES.any { cleaned == it || cleaned.startsWith("$it ") }
        ) {
            return null
        }
        val words = cleaned.split(' ').toSet()
        // Verbs match as WHOLE WORDS: substring matching made "lo" fire
        // inside "kholo", refusing "tasveer kholo" as a capture command.
        val capture = CAPTURE_WORDS.any { it in cleaned } &&
            CAPTURE_VERBS.any { it in words }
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
        "tasveer kheecho", "tasveer khicho", "tasveer lo",
        "selfie", "location bhejo", "location batao", "meri location",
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
                it == '.' || it == ':' || it == '-' ||
                Character.getType(it) in MARK_TYPES
        }
        .split(Regex("""\s+"""))
        // Sentence punctuation clings to word edges ("kholo."); a domain's
        // dot is internal ("youtube.com") and must survive for OpenWebsite.
        .map { it.trim('.', ':', '-') }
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
