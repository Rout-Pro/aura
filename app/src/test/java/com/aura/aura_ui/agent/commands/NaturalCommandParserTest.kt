package com.aura.aura_ui.agent.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalCommandParserTest {

    private fun plan(utterance: String): List<CommandStep> =
        (NaturalCommandParser.parse(utterance) as CommandParse.Plan).steps

    @Test
    fun `open app in Hinglish Hindi and English`() {
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram kholo"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("instagram khol do"))
        assertEquals(listOf(CommandStep.OpenApp("youtube")), plan("Open YouTube"))
        assertEquals(listOf(CommandStep.OpenApp("whatsapp")), plan("WhatsApp open karo"))
        assertEquals(listOf(CommandStep.OpenApp("google maps")), plan("Google Maps kholo"))
    }

    @Test
    fun `sections are taps not app launches`() {
        assertEquals("open_reels", (plan("Reels kholo").single() as CommandStep.TapKnownAction).actionId)
        assertEquals("open_reels", (plan("reels mein jao").single() as CommandStep.TapKnownAction).actionId)
        assertEquals("open_shorts", (plan("Shorts kholo").single() as CommandStep.TapKnownAction).actionId)
    }

    @Test
    fun `feed and navigation commands`() {
        assertEquals(listOf(CommandStep.NextItem), plan("Agli reel"))
        assertEquals(listOf(CommandStep.NextItem), plan("next video"))
        assertEquals(listOf(CommandStep.PreviousItem), plan("pichli reel"))
        assertEquals(listOf(CommandStep.Back), plan("Back jao"))
        assertEquals(listOf(CommandStep.Home), plan("home par jao"))
        assertEquals(listOf(CommandStep.Stop), plan("Ruk jao"))
        assertEquals(listOf(CommandStep.Stop), plan("stop"))
    }

    @Test
    fun `like current item`() {
        val step = plan("Isko like kar do").single() as CommandStep.TapKnownAction
        assertEquals("like", step.actionId)
    }

    @Test
    fun `multi-step command decomposes in order`() {
        val steps = plan("Instagram kholo, Reels mein jao aur next reel chalao")
        assertEquals(3, steps.size)
        assertEquals(CommandStep.OpenApp("instagram"), steps[0])
        assertEquals("open_reels", (steps[1] as CommandStep.TapKnownAction).actionId)
        assertEquals(CommandStep.NextItem, steps[2])
    }

    @Test
    fun `one unknown segment unclaims the whole utterance`() {
        // The second half is a real task; half-executing it would be worse
        // than handing the whole thing to the agent.
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("Instagram kholo aur Rahul ko message bhejo"),
        )
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("open Instagram and find the reel I saved yesterday"),
        )
    }

    @Test
    fun `send post delete require confirmation`() {
        assertTrue(plan("bhej do").single() is CommandStep.ConfirmTap)
        assertTrue(plan("post kar do").single() is CommandStep.ConfirmTap)
        assertTrue(plan("delete kar do").single() is CommandStep.ConfirmTap)
    }

    @Test
    fun `ambiguous reference asks instead of guessing`() {
        assertTrue(NaturalCommandParser.parse("isko kholo") is CommandParse.Clarify)
    }

    @Test
    fun `lock variants lock, bare band karo stays stop`() {
        assertEquals(listOf(CommandStep.LockScreen), plan("screen lock karo"))
        assertEquals(listOf(CommandStep.LockScreen), plan("device lock karo"))
        assertEquals(listOf(CommandStep.LockScreen), plan("mobile lock karo"))
        assertEquals(listOf(CommandStep.LockScreen), plan("lock the phone"))
        assertEquals(listOf(CommandStep.LockScreen), plan("screen band karo"))
        // Existing VoiceControl semantics: bare "band karo" = stop what you
        // are doing, never a surprise phone lock.
        assertEquals(listOf(CommandStep.Stop), plan("band karo"))
    }

    @Test
    fun `unlock only wakes to lock screen`() {
        assertEquals(listOf(CommandStep.WakeToLockScreen), plan("unlock karo"))
        assertEquals(listOf(CommandStep.WakeToLockScreen), plan("phone unlock karo"))
        assertEquals(listOf(CommandStep.WakeToLockScreen), plan("unlock the phone"))
    }

    @Test
    fun `capture and background reading are refused not delegated`() {
        assertTrue(NaturalCommandParser.parse("screenshot lo") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("photo kheecho") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("meri location bhejo") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("notifications padho") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("whatsapp message padho") is CommandParse.Refused)
        assertTrue(
            NaturalCommandParser.parse("screenshot lo aur Instagram kholo") is CommandParse.Refused,
        )
    }

    @Test
    fun `cancel and thoda scroll are claimed`() {
        assertEquals(listOf(CommandStep.Stop), plan("cancel karo"))
        assertEquals(listOf(CommandStep.Stop), plan("cancel"))
        assertEquals(listOf(CommandStep.ScrollDown), plan("thoda neeche scroll karo"))
        assertEquals(listOf(CommandStep.ScrollUp), plan("thoda upar scroll karo"))
    }

    @Test
    fun `unlike comments follow subscribe play pause`() {
        assertEquals("unlike", (plan("unlike karo").single() as CommandStep.TapKnownAction).actionId)
        assertEquals(
            "open_comments",
            (plan("comments kholo").single() as CommandStep.TapKnownAction).actionId,
        )
        assertEquals("follow", (plan("isko follow karo").single() as CommandStep.TapKnownAction).actionId)
        assertEquals(
            "subscribe",
            (plan("subscribe kar do").single() as CommandStep.TapKnownAction).actionId,
        )
        assertEquals("pause", (plan("video pause karo").single() as CommandStep.TapKnownAction).actionId)
        // Bare "pause" stays Stop, never a media guess.
        assertEquals(listOf(CommandStep.Stop), plan("pause"))
    }

    @Test
    fun `search in app and bare search`() {
        assertEquals(
            listOf(CommandStep.SearchInApp("youtube", "lofi music")),
            plan("YouTube par lofi music search karo"),
        )
        assertEquals(
            listOf(CommandStep.SearchInApp("chrome", "weather")),
            plan("Chrome mein weather khojo"),
        )
        assertEquals(
            listOf(CommandStep.SearchInApp(null, "lofi music")),
            plan("lofi music search karo"),
        )
        // Section tap is not a search.
        assertEquals(
            "open_search",
            (plan("search kholo").single() as CommandStep.TapKnownAction).actionId,
        )
    }

    @Test
    fun `website domain is not an app`() {
        assertEquals(listOf(CommandStep.OpenWebsite("youtube.com")), plan("youtube.com kholo"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram kholo."))
    }

    @Test
    fun `dictated whatsapp message and ai prompt`() {
        assertEquals(
            listOf(CommandStep.WhatsAppMessage("rahul", "main aa raha hoon")),
            plan("WhatsApp par Rahul ko bolo ki main aa raha hoon"),
        )
        assertEquals(
            listOf(CommandStep.AskAiApp("gemini", "ek achhi chai recipe batao")),
            plan("Gemini se poochho ek achhi chai recipe batao"),
        )
        assertEquals(
            listOf(CommandStep.AskAiApp("chatgpt", "ek poem likho")),
            plan("ask ChatGPT ek poem likho"),
        )
        // Loose message tasks still belong to the agent.
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("Rahul ko message bhejo"),
        )
    }

    @Test
    fun `ordinary tasks are not claimed`() {
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("kal ka weather kaisa hoga"),
        )
        assertEquals(
            CommandParse.NotACommand,
            NaturalCommandParser.parse("pause the video"),
        )
        assertEquals(CommandParse.NotACommand, NaturalCommandParser.parse(""))
    }

    @Test
    fun `devanagari voice commands parse like roman`() {
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("इंस्टाग्राम खोलो"))
        assertEquals(listOf(CommandStep.OpenApp("youtube")), plan("यूट्यूब खोलो"))
        assertEquals(listOf(CommandStep.OpenApp("whatsapp")), plan("व्हाट्सएप खोलो"))
        assertEquals(listOf(CommandStep.OpenApp("gallery")), plan("गैलरी खोलो"))
        assertEquals(listOf(CommandStep.OpenApp("settings")), plan("सेटिंग्स खोलो"))
        assertEquals(listOf(CommandStep.OpenApp("camera")), plan("कैमरा खोलो"))
        assertEquals(listOf(CommandStep.CloseApp("instagram")), plan("इंस्टाग्राम बंद करो"))
        assertTrue(NaturalCommandParser.parse("स्क्रीनशॉट लो") is CommandParse.Refused)
        assertTrue(NaturalCommandParser.parse("नोटिफिकेशन पढ़ो") is CommandParse.Refused)
    }

    @Test
    fun `apps named like task words open as apps`() {
        // NON_APP_WORDS used to make these unopenable by voice.
        assertEquals(listOf(CommandStep.OpenApp("video")), plan("Video kholo"))
        assertEquals(listOf(CommandStep.OpenApp("phone")), plan("Phone kholo"))
        assertEquals(listOf(CommandStep.OpenApp("messages")), plan("Messages kholo"))
        assertEquals(listOf(CommandStep.OpenApp("message")), plan("Message kholo"))
        assertEquals(listOf(CommandStep.OpenApp("photo")), plan("Photo kholo"))
        assertEquals(listOf(CommandStep.OpenApp("call")), plan("Call kholo"))
        // Exact app match wins over wake; executor falls back when absent.
        assertEquals(listOf(CommandStep.OpenApp("lock")), plan("Lock kholo"))
        assertEquals(listOf(CommandStep.LockScreen), plan("mobile lock karo"))
        assertEquals(listOf(CommandStep.WakeToLockScreen), plan("unlock karo"))
    }

    @Test
    fun `aura assistant kholo is a self reference`() {
        assertEquals(listOf(CommandStep.OpenApp("aura assistant")), plan("AURA Assistant kholo"))
        assertEquals(listOf(CommandStep.OpenApp("aura assistant")), plan("ऑरा असिस्टेंट खोलो"))
    }

    @Test
    fun `close app commands`() {
        assertEquals(listOf(CommandStep.CloseApp("instagram")), plan("Instagram band karo"))
        assertEquals(listOf(CommandStep.CloseApp("youtube")), plan("close YouTube"))
        assertEquals(listOf(CommandStep.CloseApp(null)), plan("ye app band karo"))
        assertEquals(listOf(CommandStep.Stop), plan("band karo"))
        // Cancelling an alarm is not closing the Clock app.
        assertEquals(CommandParse.NotACommand, NaturalCommandParser.parse("alarm band karo"))
        assertEquals(listOf(CommandStep.Torch(false)), plan("torch band karo"))
    }

    @Test
    fun `volume brightness torch commands`() {
        assertEquals(listOf(CommandStep.VolumeChange(LevelMode.UP)), plan("volume badhao"))
        assertEquals(listOf(CommandStep.VolumeChange(LevelMode.DOWN)), plan("awaaz kam karo"))
        assertEquals(listOf(CommandStep.VolumeChange(LevelMode.MUTE)), plan("volume mute karo"))
        assertEquals(listOf(CommandStep.VolumeChange(LevelMode.MAX)), plan("volume full karo"))
        assertEquals(listOf(CommandStep.VolumeChange(LevelMode.UP)), plan("आवाज़ बढ़ाओ"))
        assertEquals(
            listOf(CommandStep.BrightnessChange(LevelMode.UP)), plan("brightness badhao"),
        )
        assertEquals(
            listOf(CommandStep.BrightnessChange(LevelMode.DOWN)), plan("रोशनी कम करो"),
        )
        assertEquals(listOf(CommandStep.Torch(true)), plan("torch on karo"))
        assertEquals(listOf(CommandStep.Torch(true)), plan("टॉर्च जलाओ"))
        assertEquals(listOf(CommandStep.Torch(false)), plan("flashlight band karo"))
    }

    @Test
    fun `alarm and timer commands`() {
        assertEquals(listOf(CommandStep.SetAlarm(7, 0)), plan("subah 7 baje ka alarm lagao"))
        assertEquals(listOf(CommandStep.SetAlarm(7, 0)), plan("kal subah 7 baje ka alarm lagao"))
        assertEquals(listOf(CommandStep.SetAlarm(19, 0)), plan("shaam saat baje alarm lagao"))
        assertEquals(listOf(CommandStep.SetAlarm(22, 0)), plan("raat 10 baje alarm lagao"))
        assertEquals(listOf(CommandStep.SetAlarm(7, 30)), plan("saade saat baje ka alarm lagao"))
        assertEquals(listOf(CommandStep.SetAlarm(7, 30)), plan("alarm lagao 7:30"))
        assertEquals(listOf(CommandStep.SetAlarm(7, 30)), plan("set alarm for 7:30 am"))
        assertEquals(listOf(CommandStep.SetAlarm(7, 0)), plan("सुबह सात बजे अलार्म लगाओ"))
        assertEquals(listOf(CommandStep.SetTimer(300)), plan("5 minute ka timer lagao"))
        assertEquals(listOf(CommandStep.SetTimer(600)), plan("timer lagao 10 minute"))
        assertEquals(listOf(CommandStep.SetTimer(1800)), plan("aadha ghanta ka timer lagao"))
        assertEquals(listOf(CommandStep.SetTimer(7200)), plan("2 ghante ka timer lagao"))
    }

    @Test
    fun `call contact commands`() {
        assertEquals(listOf(CommandStep.CallContact("rahul")), plan("Rahul ko call karo"))
        assertEquals(listOf(CommandStep.CallContact("rahul")), plan("call karo Rahul"))
        assertEquals(
            listOf(CommandStep.CallContact("9876543210")),
            plan("9876543210 ko call karo"),
        )
        assertEquals(CommandParse.NotACommand, NaturalCommandParser.parse("mujhe call karo"))
    }

    @Test
    fun `claude search and open variants`() {
        assertEquals(
            listOf(CommandStep.AskAiApp("claude", "ek poem likho")),
            plan("Claude se poochho ek poem likho"),
        )
        assertEquals(
            listOf(CommandStep.SearchInApp("youtube", "lofi")),
            plan("YouTube par lofi dhundho"),
        )
        assertEquals(
            listOf(CommandStep.SearchInApp("chrome", "weather")),
            plan("Chrome mein weather khoj karo"),
        )
        assertEquals(
            listOf(CommandStep.SearchInApp(null, "lofi")),
            plan("lofi search kar"),
        )
        // 3-word app names in search.
        assertEquals(
            listOf(CommandStep.SearchInApp("free fire max", "diamonds")),
            plan("Free Fire MAX par diamonds search karo"),
        )
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram kholna hai"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram shuru karo"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram khol dijiye"))
    }

    @Test
    fun `payload with aur is not shredded by segmenting`() {
        assertEquals(
            listOf(
                CommandStep.WhatsAppMessage(
                    "rahul", "main aa raha hoon aur khana kha liya",
                ),
            ),
            plan("WhatsApp par Rahul ko bolo ki main aa raha hoon aur khana kha liya"),
        )
        assertEquals(
            listOf(CommandStep.AskAiApp("gemini", "chai aur coffee mein kya better hai")),
            plan("Gemini se poochho chai aur coffee mein kya better hai"),
        )
        assertEquals(
            listOf(CommandStep.SearchInApp("youtube", "lofi aur jazz")),
            plan("YouTube par lofi aur jazz search karo"),
        )
        // A real multi-step command still segments.
        val steps = plan("Instagram kholo aur lofi search karo")
        assertEquals(2, steps.size)
        assertEquals(CommandStep.OpenApp("instagram"), steps[0])
        assertEquals(CommandStep.SearchInApp(null, "lofi"), steps[1])
    }

    @Test
    fun `spoken filler never lands in the app query`() {
        // These used to resolve "mujhe instagram" / "instagram app" and
        // falsely report the app as not installed.
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("mujhe Instagram kholo"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("mujhko Instagram khol do"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram app kholo"))
        assertEquals(listOf(CommandStep.OpenApp("whatsapp")), plan("mera WhatsApp kholo"))
        assertEquals(listOf(CommandStep.OpenApp("gallery")), plan("meri gallery kholo"))
        assertEquals(listOf(CommandStep.CloseApp("instagram")), plan("Instagram app band karo"))
        assertEquals(listOf(CommandStep.CloseApp("instagram")), plan("mera Instagram band karo"))
        // "app band karo" still means the foreground app, not bare Stop.
        assertEquals(listOf(CommandStep.CloseApp(null)), plan("app band karo"))
        assertEquals(listOf(CommandStep.CloseApp(null)), plan("ye app band karo"))
    }

    @Test
    fun `polite question phrasings are claimed`() {
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram open karna hai"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("Instagram khol sakti ho"))
        assertEquals(listOf(CommandStep.OpenApp("instagram")), plan("kya tum Instagram khol do"))
        assertEquals(
            listOf(CommandStep.OpenApp("instagram")),
            plan("kya tum Instagram khol sakti ho"),
        )
        assertEquals(listOf(CommandStep.VolumeChange(LevelMode.UP)), plan("thoda volume badhao"))
        assertEquals(listOf(CommandStep.VolumeChange(LevelMode.UP)), plan("zara volume badhao"))
        assertEquals(
            listOf(CommandStep.VolumeChange(LevelMode.UP)),
            plan("kya tum volume badha sakti ho"),
        )
        assertEquals(
            listOf(CommandStep.BrightnessChange(LevelMode.DOWN)),
            plan("thoda brightness kam karo"),
        )
        // A dictated query keeps its "thoda" — device filler is local only.
        assertEquals(
            listOf(CommandStep.SearchInApp(null, "thoda pyaar")),
            plan("thoda pyaar search karo"),
        )
    }

    @Test
    fun `dictated payload keeps pronoun words`() {
        // Filler stripping must not eat dictated text.
        assertEquals(
            listOf(CommandStep.WhatsAppMessage("rahul", "mera phone kho gaya")),
            plan("WhatsApp par Rahul ko bolo ki mera phone kho gaya"),
        )
        assertEquals(
            listOf(CommandStep.WhatsAppMessage("rahul", "mujhe kal aana hai")),
            plan("please WhatsApp par Rahul ko bolo ki mujhe kal aana hai"),
        )
    }

    @Test
    fun `generic setup phrases claim setup help`() {
        assertEquals(listOf(CommandStep.SetupPermissions), plan("setup poora karo"))
        assertEquals(listOf(CommandStep.SetupPermissions), plan("permission theek karo"))
        assertEquals(listOf(CommandStep.SetupPermissions), plan("permissions theek karo"))
        assertEquals(
            listOf(CommandStep.SetupPermissions),
            plan("screen kyun nahi dekh sakti"),
        )
        assertEquals(
            listOf(CommandStep.SetupPermissions),
            plan("tum screen kyun nahi dekh sakti"),
        )
    }

    // ── v22 find-and-play ────────────────────────────────────────────────

    @Test
    fun `bare short video chalao is find-and-play not confusion`() {
        // The exact user report: YouTube was open, then this. No app is
        // named — the executor resolves context (foreground/YouTube).
        assertEquals(
            listOf(CommandStep.PlayInApp(null, "free fire short video", PlayKind.SHORT)),
            plan("Ek Free Fire short video chalao"),
        )
        assertEquals(
            listOf(CommandStep.PlayInApp(null, "free fire short", PlayKind.SHORT)),
            plan("free fire short chalao"),
        )
    }

    @Test
    fun `app par cheez chalao dikhao generalizes`() {
        assertEquals(
            listOf(CommandStep.PlayInApp("youtube", "free fire short", PlayKind.SHORT)),
            plan("YouTube par Free Fire short chalao"),
        )
        assertEquals(
            listOf(CommandStep.PlayInApp("spotify", "lofi gaana", PlayKind.SONG)),
            plan("Spotify par lofi gaana chalao"),
        )
        assertEquals(
            listOf(CommandStep.PlayInApp("instagram", "dance reel", PlayKind.VIDEO)),
            plan("Instagram par dance reel dikhao"),
        )
        assertEquals(
            listOf(CommandStep.PlayInApp("youtube", "lofi music", PlayKind.SONG)),
            plan("play lofi music on YouTube"),
        )
    }

    @Test
    fun `chalao without media noun still launches the app`() {
        // "Free Fire chalao" = launch the game; "YouTube chalao" = open it.
        assertEquals(listOf(CommandStep.OpenApp("free fire")), plan("Free Fire chalao"))
        assertEquals(listOf(CommandStep.OpenApp("youtube")), plan("YouTube chalao"))
        assertEquals(listOf(CommandStep.OpenApp("youtube")), plan("YouTube open karo"))
    }

    @Test
    fun `play search query appends shorts only for shorts`() {
        assertEquals("free fire shorts", playSearchQuery("free fire", PlayKind.SHORT))
        assertEquals(
            "free fire short video",
            playSearchQuery("free fire short video", PlayKind.SHORT),
        )
        assertEquals("lofi gaana", playSearchQuery("lofi gaana", PlayKind.SONG))
    }

    @Test
    fun `result scoring and chrome labels`() {
        val words = listOf("free", "fire")
        assertTrue(resultMatchScore("Free Fire MAX gameplay", words) > 0)
        assertEquals(0, resultMatchScore("Cooking recipe", words))
        assertTrue(isResultChromeLabel("Shorts"))
        assertTrue(isResultChromeLabel("Search"))
        assertTrue(!isResultChromeLabel("Free Fire short video"))
    }
}
