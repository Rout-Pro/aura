package com.aura.aura_ui.agent.features

// ============================================================================
// AURA FEATURE CATALOG (v12) — the ONE registry of what is actually inside
// AURA, used to answer "tumhare andar kya-kya add hua hai", explain a
// feature, and switch one on. Every entry names a feature that really
// exists in this build (screen, service, or setting); anything needing the
// user's own key/account is labelled NOT CONFIGURED instead of being
// presented as ready. If a feature is added or removed, update THIS list —
// the spoken list, the explanations and the voice prompt all read from it.
// ============================================================================

/** How a feature can be switched on when the user says "use on kar do". */
enum class FeatureEnable {
    /** AURA can flip it itself right now (a real in-app setting). */
    IN_APP,

    /** Android only allows it on a system settings page; AURA opens that page. */
    SYSTEM_SETTINGS,

    /** Needs the user's own key/account first — say so, never fake it. */
    NOT_CONFIGURED,

    /** Always available; "on" means telling the user where it lives. */
    INFO_ONLY,
}

data class AuraFeature(
    val id: String,
    val name: String,
    /** Spoken/typed names, Hindi/Hinglish/English, lowercase. */
    val aliases: List<String>,
    /** One honest line: what it does. */
    val description: String,
    /** How the user uses / reaches it. */
    val howTo: String,
    val enable: FeatureEnable,
    /** PermissionRegistry id for SYSTEM_SETTINGS features, else null. */
    val permissionId: String? = null,
)

object AuraFeatureCatalog {

    val all: List<AuraFeature> = listOf(
        AuraFeature(
            "professional_mode", "Professional Mode",
            listOf("professional mode", "professional", "boss mode"),
            "Female voice ka sharp, warm, loyal style — tumhe Boss bolti hai, seedha best option deti hai.",
            "Settings → Voice → Conversation mode, ya bolo \"Professional Mode on kar do\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "ruby_mode", "Ruby (GF Mode)",
            listOf("ruby mode", "ruby", "gf mode", "girlfriend mode"),
            "Loving, caring, playful Hinglish companion mode — naam Ruby. Technical sawaal par turant sharp ho jati hai.",
            "Settings → Voice → Conversation mode, ya bolo \"Ruby Mode on kar do\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "chat_hub", "Chat Hub",
            listOf("chat hub", "chat page", "chat kholo", "iris chat", "photo bhejna"),
            "Home par IRIS dabane se poora chat page khulta hai — likhkar baat, photo bhejna (vision wala model ho to main photo dekhkar jawab deti hoon), file bhejna, voice note, aur wahin se video edit. Upar beech mein character ladki Orb ke andar aadhi jhaankti hai; chat funny ho jaye to billi-topi wali chibi panje wala nach karti hui reaction mein aati hai, rang badalte hue; pyaar wali chat par dil-aankhon wala close-up chehra, aur cool chat par chashma fisalta thanda andaaz, aur hairani wali chat par chaunkne wala safed-aankhon wala, aur gaali par naraaz gulabi chibi ka 'ruko' wala, 'I love you' par gulaab badhati billi-kaan chibi, aur tareef par sharmati blush wali ladki, aur dukh wali baat par zor se roti hui chibi ka reaction aata hai. Aur bhi bahut saare reactions hain, chat ke mood par apne aap aate hain: pareshani par baal kheenchti frustrated chibi, good night par jamaai leti neend wali, gusse par hoodie wali phule gaal, padhai/exam stress par maths wali, thakaan par sunset wali udaas, romantic chhed-chhaad par shararti muskurahat, naraz hone par manaao wala pout, good morning par aankh malti hui, masti par jeebh dikhati playful, late-night par neend+sharam wali, serious/whatever par aloof billi-kaan, selfie/photo par sharmaati hui, nya/meow par panje wali cat-paw, chaunkne/darne par paseene wali, nazar churaane par side-dekhti sharmili, naram tareef par coy muskurahat, paas aane ki khushi par uchhalti hui, dance/gaane par nachti hui, shaitani shararat par seeng wali demon, romantic baaton par shaant romantic, aur baarish+mood off par chhata pakde baarish wali udaas. Romantic reaction (love, gulaab, romantic) ke aakhir mein ek naram \"ni ni~\" awaaz bhi aati hai — Settings mein \"Romantic Ni-Ni Sound\" toggle se band kar sakte ho — main hamesha shaant jawab deti hoon, gaali ka jawab gaali se kabhi nahi. Haalat ke hisaab se ring aur badge bhi badalte hain. Baatcheet phone par save rehti hai. Jawab ke liye Agent → Brain mein tumhari API key chahiye; bina key ke main imaandaari se bolti hoon, nakli jawab nahi.",
            "Home ke upar IRIS pill ya + button dabao; neeche + se Camera, Photo library, Files, Voice note ya Video edit chuno.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "api_keys", "API Keys",
            listOf("api key", "api keys", "model key", "moddel key", "key daalna",
                "key kahan daalu", "api key kahan daalu", "brain key", "gemini key",
                "groq key", "elevenlabs key", "tavily key"),
            "Saari model aur service keys ek hi jagah: Gemini, Groq, OpenRouter, Mistral, " +
                "OpenAI, Anthropic, DeepSeek, Cerebras, xAI, Together, Moonshot, Qwen, Z.ai, " +
                "custom endpoint, ElevenLabs voice aur Tavily search. Har row par asal " +
                "KEY SAVED ya NOT CONFIGURED status dikhta hai, tap karte hi wahi provider " +
                "khul jata hai jahan key daalni hai. Keys phone par encrypted rehti hain, " +
                "masked dikhti hain, kabhi chat mein mat bhejo. Deepgram, Cloudflare aur " +
                "Sarvam abhi supported nahi hain — hub mein imaandaari se likha hai.",
            "Settings → API Keys, ya Settings search mein \"api key\" / \"model\" likho, " +
                "ya bolo \"API key kahan daalu\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "orb_reactions", "Orb Reactions",
            listOf("orb reactions", "reaction photo", "reaction video", "photo lagao",
                "background remove", "apni photo orb"),
            "Har reaction (funny, love, shy, dance, romantic, sab) mein apni photo ya " +
                "video lagao — Settings → Orb Reactions se gallery se chuno. Photo ka " +
                "background phone par hataya jata hai (saade background par sabse saaf), " +
                "photo Orb mein sthir dikhti hai, hilti nahi. Video bina awaaz loop " +
                "chalta hai. Jo reaction khaali hai usmein built-in reaction dikhega. " +
                "Media phone par rehta hai; uninstall se mit jayega, Backup mein shamil nahi.",
            "Settings → Orb Reactions, ya Settings search mein \"reaction\" likho.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "studio_tools", "Studio Tools",
            listOf("studio tools", "linux", "kali", "terminal", "now bar", "spotlight", "emotion pad", "focus timer",
                "glass studio", "dock glass", "quick actions"),
            "Home par Now Bar (persona quick-switch Professional/Ruby/Butler aur asal toggles), " +
                "Spotlight search (feature, command aur apps ek jagah), Now Brief rail asal data ke saath, " +
                "Quick Actions, Emotion Pad tone dial, Focus Timer rain/brown-noise soundscape ke saath, " +
                "Glass Studio jisme dock ka blur/rim/glow/radius badal sakte ho (frosted limit ke andar, " +
                "dock transparent kabhi nahi hoga), aur asal battery/storage/RAM values. Koi fake number nahi.",
            "Home par Now Bar, ya Settings search mein \"linux\" ya \"studio\" likho.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "visual_hub", "Visual Hub",
            listOf("visual hub", "tasveer bana kar samjhao", "bana kar samjhao", "drawing samjhao"),
            "Bolkar ya likhkar poochho kya dekhna hai — main AI tasveer bana kar, bolte hue " +
                "sentence by sentence samjhati hoon, tasveer saath-saath khulti hai. Rocket blueprint, " +
                "black hole, fusion reactor, dil, solar system jaise examples ready hain. Tasveer " +
                "AI-generated hai (Pollinations), samjhane ke liye tumhari brain key chahiye; bina key ke " +
                "imaandaari se NOT CONFIGURED bolti hoon, nakli samjhaya nahi karti. Pinch zoom, pan, " +
                "double-tap reset, fullscreen, gallery save, share aur history sab hai.",
            "Agent tab → Visual Hub, ya bolo \"Visual Hub kholo\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "explore", "Explore",
            listOf(
                "explore", "your world", "aaj ki picks", "awareness",
                "visual memories", "guided tour", "tour chalao",
                "first meeting", "floating bar", "notes aur todo",
                "think deeper", "player control", "setup guide",
            ),
            "Explore mein sab naya ek jagah hai: Your World (aaj ki 3 picks " +
                "taaza Google News se, tumhari pasand se match karke, source " +
                "label ke saath; weather NOT CONFIGURED hai, nakli mausam " +
                "nahi), Awareness (opt-in, default OFF, quiet hours 22:00-07:00, " +
                "call/DND mein chup, thought bubble mein wajah), Visual " +
                "Memories (photo + kahani phone par, search/delete confirmation " +
                "ke saath, face recognition kabhi nahi), Guided Tour + What's " +
                "New, First Meeting (naam, persona — skip kar sakte ho), Orb " +
                "looks (bow/star/flower/heart clip + glow tint) aur persona " +
                "presets Best Friend/Listener/Mentor/Butler + custom persona, " +
                "Notes & To-do, Player control (play/pause/next/previous media " +
                "keys se), Working status, Floating bar (draggable, call par " +
                "hat jati hai), Living wallpaper glow toggle, Think Deeper " +
                "toggle, voice feedback (record/review/share — chupke se kuch " +
                "nahi bheja jata) aur API setup guides. Ek hi ongoing chat sab " +
                "modes mein chalti hai; chat search keyword search hai.",
            "Agent tab → Explore, ya bolo \"Explore kholo\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "butler_mode", "Butler Mode",
            listOf("butler mode", "butler persona", "butler"),
            "Shaant, wafadar ghar ke aide jaisa andaaz — naam Butler, tumhe Sir bolta hai, naapi-tuli baat aur halki dry wit.",
            "Settings → Voice → Conversation mode, ya bolo \"Butler mode on karo\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "dark_persona", "Dark Persona",
            listOf("dark persona", "dark mode persona", "dark mode"),
            "Gehra, bhaari, dheere bolne wala andaaz — naam Dark. Ye persona hai, screen theme nahi; theme nahi badalta.",
            "Settings → Voice → Conversation mode, ya bolo \"Dark persona on karo\". \"Dark mode on karo\" bhi yahi persona chalu karta hai.",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "dost_mode", "Dost Mode",
            listOf("dost mode", "dost persona", "friend mode"),
            "Tez, garam best-friend jaisi energy Hinglish mein — naam Dost.",
            "Settings → Voice → Conversation mode, ya bolo \"Dost mode on karo\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "memory_graph", "Memory Graph",
            listOf("memory graph", "yaadon ka graph", "memory network", "graph view"),
            "Tumhari asal yaadein, reminders aur Knowledge Hub documents ek network ki tarah — hare node tumhare confirm kiye hue, baingani Sora ke apne save/link kiye hue. Zoom, pan, search aur tap par detail.",
            "Agent tab → Memory Graph, ya Character & Wallpaper screen se.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "live_wallpaper", "Live Wallpaper",
            listOf("live wallpaper", "wallpaper", "home screen companion", "wallpaper character", "character wallpaper"),
            "Home screen par jeevant wallpaper — Orb wali ladki sheeshe ke gole mein haath hilati, gehra blush, dil udte hue, sunte/bolte waqt react karti hai. Apni photo do to wohi gole mein aa jayegi. Siri Orb aur Companion Face andaaz bhi hain. Photo sthir hoti hai, jeevantapan uske aas-paas ki animation hai.",
            "Bolo \"live wallpaper active karo\" — main pehle poochhungi, phir Android ka picker kholungi jahan Set wallpaper dabana hoga; bina tumhare haan ke wallpaper kabhi nahi badlega. Photo ke liye Agent tab → Character & Wallpaper → Choose character photo.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "r2_companion", "R2 Companion (Gaming)",
            listOf("r2 companion", "r2 command", "gaming companion", "r2 mode", "game companion"),
            "Game ke dauraan squad voice chat ke liye companion mode: tum \"R2, usko bol medkit de\" bolo ya text bar mein likho, Sora apne sweet Hinglish andaaz mein squad ko bolti hai — R2 shabd aur ok/theek hai kabhi nahi bolti. Mood (Sweet/Nakhre/Shy/Teasing), Lovely Sweet voice (Sexy Style option), sweetness/speed slider, ek-tap cue pads aur Big Mute. Bolte waqt mic band rehta hai (echo lock) taaki apni awaaz khud na sune. Koi poochhe tu AI hai to sach batati hai, asli ladki hone ka jhooth kabhi nahi.",
            "Agent tab → R2 Companion. Screen khuli rakho, phir \"R2\" bolkar ishara do, ya neeche text bar mein likhkar Send dabao.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "listening_range", "Listening Range",
            listOf("listening range", "door se sunna", "mic sensitivity", "across the room", "sunne ki range"),
            "Sora kitni door se sune: Near (~1m), Room (~3m) ya Across the room (~6m), mic sensitivity slider ke saath. Asal asar: door wale mode mein awaaz pehchanne ki seema neeche hoti hai, pause par zyada der rukti hai aur wake word aasaani se jagta hai. Android mic ka gain badhane nahi deta, isliye shor bhare kamre mein paas aana hamesha behtar rahega — ye seema imaandaari se likhi hai.",
            "Settings → Voice → Listening range. Choice save rehti hai.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "settings_search", "Settings Search",
            listOf("settings search", "setting dhundho", "search bar"),
            "Settings tab ke neeche One UI jaisa search bar — awaaz, wallpaper, permission jaise shabdon se setting dhundho, tap karte hi wahi screen khulti hai ya section highlight hota hai. Haal ki khoj ke sujhaav bhi dikhte hain. Sirf Settings tab par dikhta hai.",
            "Settings tab → neeche search bar mein likho.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "today_card", "Today at a Glance",
            listOf("today card", "battery storage", "aaj ka saar"),
            "Home par aaj ki tareekh, asal battery percentage aur khaali storage ek nazar mein — Android se asal jaankari, nakli number nahi.",
            "Home screen par apps flow ke upar dikhta hai.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "character_mode", "Character Mode",
            listOf("character mode", "companion character", "animated companion", "saathi mode"),
            "Home par Orb ke saath chhota animated saathi — persona ke hisaab se uska andaaz badalta hai (Butler ki bow tie, Dark ka hood, Dost ki cap, Ruby ka bow).",
            "Agent tab → Character & Wallpaper, ya bolo \"Character mode on kar do\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "edge_light", "Edge Light",
            listOf("edge light", "edge glow", "screen light", "border light"),
            "Screen ke kinaron par rang-birangi roshni — Listening mein hari, state ke hisaab se rang badalta hai. Presets aur speed/intensity sliders hain. Phone ghumane par (jaise landscape game) frame turant chaaron kinaron par sahi baith jata hai, aadhi patti nahi banti.",
            "Settings → Edge Light, ya bolo \"Edge Light on kar do\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "hands_free", "Hands-free",
            listOf("hands free", "hands-free", "continuous mode", "lagatar sunna"),
            "Har jawab ke baad mic khula rehta hai, bina Orb dabaye baat jaari rehti hai.",
            "Settings → Voice, ya bolo \"Hands-free on kar do\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "wake_word", "Wake Word",
            listOf("wake word", "wakeword", "naam lekar jagana"),
            "Naam bolkar Sora ko jagana, bina app khole.",
            "Settings mein Wake Word toggle, ya bolo \"Wake Word on kar do\".",
            FeatureEnable.IN_APP,
        ),
        AuraFeature(
            "aura_keyboard", "Sora Keyboard",
            listOf("iris keyboard", "aura keyboard", "keyboard"),
            "Chhupa hua keyboard jo un apps mein type karta hai jahan normal typing kaam nahi karti. Tumhari typing padhta nahi.",
            "Android Settings → Languages & input → On-screen keyboards mein Sora Keyboard on karo. Bolo \"Keyboard on kar do\", main wahi page khol dungi.",
            FeatureEnable.SYSTEM_SETTINGS, permissionId = "aura_keyboard",
        ),
        AuraFeature(
            "accessibility", "Screen Control (Accessibility)",
            listOf("accessibility", "screen control", "screen padhna"),
            "Screen dekhkar tap, scroll aur type karna — yahi Sora ke haath hain. Banking/payment apps hamesha blocked.",
            "Android Accessibility settings mein Sora on karo. Bolo \"Accessibility on kar do\", main wahi page khol dungi.",
            FeatureEnable.SYSTEM_SETTINGS, permissionId = "accessibility",
        ),
        AuraFeature(
            "overlay", "Display Over Other Apps",
            listOf("overlay", "display over other apps", "bubble", "floating bubble"),
            "Doosre apps ke upar Sora ka chat bubble dikhana.",
            "Android settings mein \"Display over other apps\" on karo. Bolo \"Overlay on kar do\", main wahi page khol dungi.",
            FeatureEnable.SYSTEM_SETTINGS, permissionId = "overlay",
        ),
        AuraFeature(
            "remote_sms", "Remote SMS",
            listOf("remote sms", "sms command", "sms commands"),
            "Apne owner number se SMS bhejkar phone control karna — 45 commands. Sirf saved owner number chalega.",
            "Settings → Remote SMS mein owner number aur toggles set karo; SMS permission bhi chahiye (Settings → Check Permissions).",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "telegram", "Telegram Remote",
            listOf("telegram", "telegram bot"),
            "Telegram bot se Sora ko command dena, Remote SMS ke saath.",
            "Settings → Remote SMS mein apna bot token aur chat id daalo — token kabhi chat/screenshot mein mat bhejo.",
            FeatureEnable.NOT_CONFIGURED,
        ),
        AuraFeature(
            "creator_studio", "Creator Studio",
            listOf("creator studio", "image banana", "photo banana"),
            "Asli image generation, captions aur scripts. Photo banakar confirmation ke baad Instagram/WhatsApp par post ke liye taiyaar kar sakti hoon ya gallery mein save — aakhri Post/Send tum dabate ho, bina confirmation kabhi nahi. Video ke liye abhi script/scene plan banta hai — free video provider nahi hai.",
            "Agent tab → Command Center → Creator Studio → Share / post.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "screen_commentary", "Screen Commentary",
            listOf("commentary", "screen commentary", "live commentary"),
            "\"Commentary chalu karo\" bolne par screen par jo badalta hai (game/video/app) woh bolti rehti hoon — har second nahi, badlav par. Banking screen par khud band, password screen par chup, battery kam ho to band.",
            "Bolo \"commentary chalu karo\" / \"commentary band karo\", ya Agent tab → Command Center → Live Vision.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "camera_vision", "Camera Vision",
            listOf("camera vision", "camera se dekho", "ye kya hai camera"),
            "\"Camera se dekho, ye kya hai\" — camera preview saamne khulta hai (LIVE dot ke saath), Capture tum dabate ho, phir on-device OCR se text padhti hoon aur vision model configured ho to cheez pehchanti hoon. Photo save nahi hota jab tak tum Save na dabao.",
            "Bolo \"camera se dekho\", ya Agent tab → Command Center → Live Vision. Vision model ke liye Agent → Brain mein apni key chahiye.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "home_control", "Home Control",
            listOf("home control", "smart home", "ghar control"),
            "Phone ke asal controls (torch, DND, volume, brightness) aur scenes confirmation ke saath chalte hain. Ghar ke device (light/lock/AC) abhi NOT CONFIGURED hain — koi provider juda nahi hai, nakli device nahi dikhati.",
            "Agent tab → Command Center → Home Control.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "marketplace", "Marketplace",
            listOf("marketplace", "market place"),
            "Agents, integrations, templates aur routines ka catalog. Agent enable karna sirf profile/scopes save karta hai — koi agent apne aap chalna shuru nahi hota; routine enable bhi sirf save hota hai, scheduled run abhi wired nahi hai.",
            "Agent tab → Marketplace.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "command_center", "Command Center",
            listOf("command center", "command centre"),
            "Saare bade modules ek jagah — Workspace, Knowledge Hub, Creator Studio, Model Manager, Workflow Builder aadi.",
            "Agent tab → Command Center.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "intelligence", "Intelligence Dashboard",
            listOf("intelligence dashboard", "intelligence", "suggestions", "smart suggestions"),
            "Predictive suggestions wajah ke saath (Accept/Dismiss/Never), routines aur follow-ups. Proactive default OFF hai, quiet hours ke saath.",
            "Agent tab → Intelligence.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "knowledge_hub", "Knowledge Hub",
            listOf("knowledge hub", "documents search", "document search"),
            "Tumhare documents mein search, sources ke saath jawab.",
            "Agent tab → Command Center → Knowledge Hub.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "workspace", "Workspace",
            listOf("workspace"),
            "Projects aur files ko ek jagah organize karna.",
            "Agent tab → Command Center → Workspace.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "workflow_builder", "Workflow Builder",
            listOf("workflow builder", "workflow", "automation banana"),
            "Multi-step kaam ko workflow banakar chalana, har step verify hota hai.",
            "Agent tab → Command Center → Workflow Builder.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "model_manager", "Model Manager",
            listOf("model manager", "models"),
            "Kaunsa AI model/voice provider chal raha hai, uski settings.",
            "Agent tab → Command Center → Model Manager.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "studios", "Studios (Reasoning / Simulation / Creation)",
            listOf("studios", "reasoning studio", "simulation studio", "creation studio"),
            "Reasoning, Simulation aur Creation ke workspace screens. Start button chat kholta hai jahan asal kaam hota hai; simulations labelled estimates hain, creation projects prototype hote hain jab tak build na ho.",
            "Agent tab mein Studios section.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "web_research", "Web Research",
            listOf("web research", "web search", "internet search"),
            "Internet par research karke sources ke saath jawab.",
            "Agent tab → Command Center → Web Research. Iske liye Tavily API key chahiye (Settings → Web search).",
            FeatureEnable.NOT_CONFIGURED,
        ),
        AuraFeature(
            "elevenlabs", "ElevenLabs Voice",
            listOf("elevenlabs", "eleven labs", "premium voice"),
            "Premium natural voice. Gemini Live ke baad, offline Piper se pehle ye chalti hai jab key lagi ho.",
            "Settings → Voice mein apni ElevenLabs key daalo aur toggle ON karke Test karo — key chat mein kabhi mat bhejo.",
            FeatureEnable.NOT_CONFIGURED,
        ),
        AuraFeature(
            "voice_lock", "Voice Lock",
            listOf("voice lock", "mobile lock", "phone lock"),
            "\"Mobile lock karo\" bolne par phone lock. \"Unlock karo\" sirf screen jagata hai — PIN/password main store ya auto-enter nahi karti.",
            "Bas bolo \"mobile lock karo\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "quick_notes", "Quick Notes",
            listOf("quick notes", "notes"),
            "Chhoti notes jaldi save aur dekhna.",
            "Settings → Quick Notes.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "memory", "Memory",
            listOf("memory", "yaadein", "yaad rakhna"),
            "Tumhari baatein yaad rakhna — search, edit aur delete tumhare control mein.",
            "Agent tab → Memory.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "qs_tile", "Quick Settings Tile",
            listOf("quick settings tile", "qs tile", "tile"),
            "Notification shade ke tile se Sora turant kholna.",
            "Quick Settings panel edit karke Sora tile jodo.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "ambient", "Ambient (Presence & Quiet Hours)",
            listOf("ambient", "presence", "quiet hours", "do not disturb mode"),
            "Apni presence (Available/Busy/Focus/DND/Away/Offline) aur quiet hours set karna — proactive help usi hisaab se chup rehti hai. Cloud sync NOT CONFIGURED hai, sab is phone par rehta hai.",
            "Agent tab → Ambient.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "privacy_center", "Privacy Center",
            listOf("privacy center", "privacy centre", "privacy settings"),
            "Permissions ki asli status, connected services, context sharing switches, access logs, proactive on/off, saare task rokna aur apna data delete karna — sab ek jagah, confirm ke saath.",
            "Agent tab → Privacy Center.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "identity", "Personal AI Identity",
            listOf("personal ai identity", "identity", "personality settings"),
            "Personality (Professional/Ruby/Standard), language, voice, formality aur verbosity — ye asal Voice settings se jude hain, alag nakli copy nahi.",
            "Agent tab → Personal AI Identity, ya Settings → Voice.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "device_intelligence", "Device Intelligence",
            listOf("device intelligence", "device info", "battery storage info"),
            "Phone ki asli battery, storage aur screen-time jaankari (usage access permission chahiye screen-time ke liye).",
            "Agent tab → Command Center → Device Intelligence.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "security", "Security",
            listOf("security screen", "security settings", "security"),
            "Permissions aur MCP access ki security status ek jagah.",
            "Agent tab → Command Center → Security.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "agent_network", "Agent Network",
            listOf("agent network", "multi agent", "specialist agents"),
            "Orchestrator kaam ko specialist agents (research, coding, creative aadi) mein baantta hai. AI provider key lagi ho tabhi asal jawab aata hai.",
            "Agent tab → Command Center → Agent Network.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "mcp_servers", "MCP Servers",
            listOf("mcp servers", "mcp server", "mcp"),
            "Bahari MCP tool servers jodna — enabled server task ke dauraan connect hota hai, beech mein idle rehta hai.",
            "Agent tab → MCP Servers, ya neeche wala MCP tab.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "skills", "Skills",
            listOf("skills", "skill"),
            "Sora ki skills dekhna aur manage karna.",
            "Agent tab → Skills.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "tools", "Tools",
            listOf("tools list", "tools"),
            "Sora ke paas kaunse tools hain, unki list.",
            "Agent tab → Tools.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "hooks", "Hooks",
            listOf("hooks", "hook"),
            "Tool hooks — har action se pehle/baad chalne wale safety aur status checks.",
            "Agent tab → Hooks.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "activity_log", "Activity Log",
            listOf("activity log", "activity history", "session log"),
            "Pichhle sessions aur actions ka record, retention settings ke saath.",
            "Agent tab → Brain → Activity Log.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "restricted_apps", "Restricted Apps",
            listOf("restricted apps", "blocked apps", "banking apps block"),
            "Banking/payment/auth apps jinmein Sora kabhi action nahi leti — list dekh aur badal sakte ho.",
            "Settings → Restricted Apps.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "trusted_devices", "Trusted Devices",
            listOf("trusted devices", "paired devices"),
            "Pair kiye gaye devices ki list. Live connection abhi nahi hai — device NOT CONNECTED hi dikhta hai jab tak asal transport na ho.",
            "Settings → Trusted Devices (Brain screen se bhi).",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "voice_guardian", "Voice Guardian",
            listOf("voice guardian", "awaaz pehchan", "voice lock guardian", "malik ki awaaz"),
            "Apni awaaz enroll karo — message bhejna, call aur send/post jaise bade kaam sirf tumhari awaaz par honge, ajnabi awaaz par mana. Fingerprint phone par encrypted rehta hai, recording kabhi save nahi hoti. Ye suvidha wala lock hai, bank jaisi suraksha nahi.",
            "Settings → Voice Guardian mein 2–3 vaakya bolkar enroll karo, phir guard on karo.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "call_control", "Call Control",
            listOf("call control", "call uthana", "call kaatna", "caller naam bolna"),
            "Bol ke call uthana/kaatna (\"call uthao\", \"call kaato\"), aane wali call par caller ka naam bolna, aur call ke baad chhota summary. Permission chahiye; call recording kabhi nahi hoti.",
            "Settings → Call Control mein on karke permissions do.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "check_permissions", "Check Permissions",
            listOf("check permissions", "permissions check", "permission list"),
            "Kaunsi permission ON hai, kaunsi OFF — wahin se on/off kar sakte ho.",
            "Settings → Check Permissions.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "routines_macros", "Routines & Macros",
            listOf("routines macros", "routines", "routine", "macro", "macros", "routine banana"),
            "Kai kaam ek naam se bandhe — \"Subah wala routine banao: khabar sunao, WhatsApp kholo, volume badhao\" bolte hi ban jata hai, aur naam bolte hi kram se chalta hai, har step verify hokar. Beech mein ruke to saaf batati hai kahan ruka.",
            "Settings → Routines & Tools, ya bolo \"Subah wala routine banao: …\" aur \"Subah wala routine chalao\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "tool_proposals", "Tool Proposals",
            listOf("tool proposal", "tool proposals", "prastaav", "naya tool"),
            "Jo kaam ready command se na ho, Sora uska chhota tool prastaav ke roop mein likhti hai — maujooda surakshit actions ko jodkar bana plan, asal code kabhi nahi. Tum dekho, permissions aur risk samjho, approve karo tabhi routine banta hai. Bina approval kuch nahi chalta.",
            "Bolo \"ek naya tool banao jo …\", phir Settings → Routines & Tools mein review karke approve/reject karo.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "assistant_name", "Assistant Name",
            listOf("assistant name", "naam badalna", "rename", "tumhara naam"),
            "Assistant ka naam badalna — greeting, persona aur screen par har jagah naya naam. Wake word ki seema saaf hai: \"Wake up <naya naam>\" ki pehchan kamzor ho sakti hai, \"Wake up Sora\" hamesha chalega.",
            "Settings → Assistant name, ya bolo \"tumhara naam Zoya rakho\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "photo_post", "Photo Post",
            listOf("photo post", "photo post karna", "instagram post", "post karna"),
            "Creator Studio ki bani photo caption ke saath Instagram/WhatsApp ke liye taiyaar karna, share sheet kholna ya gallery mein save karna. Har baar pehle confirmation — target aur caption dikhakar — aur aakhri Post/Send wala button tum khud dabate ho; Sora khud kabhi post nahi karti. App installed na ho to saaf bolti hai, nakli \"posted\" kabhi nahi.",
            "Agent tab → Command Center → Creator Studio → photo banao → Share / post.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "mcp_guide", "MCP Guide (PC Saathi)",
            listOf("mcp guide", "mcp setup guide", "mcp setup", "pc saathi", "computer connect"),
            "MCP Center ke andar ek imaandaar checklist — server chal raha hai ya nahi, phone Wi-Fi par hai ya nahi, pairing code taiyaar hai ya nahi, computer juda ya nahi — aur agla ek kadam saaf shabdon mein. Jo kadam hua nahi, uspar hara tick kabhi nahi. Computer ka setup tumhe khud karna padta hai; jab tak computer na jude, ye NOT CONNECTED hi rehta hai.",
            "Neeche wala MCP tab kholo — guide card sabse upar hai.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "guided_setup", "Guided Setup",
            listOf("guided setup", "setup guide", "calibration", "phone samjho"),
            "Pehla guided setup — Sora phone ko samajhti hai: asal apps gin kar sankhya batati hai, tumhara naam, awaaz/persona chunna, aur zaroori permissions ek-ek karke wajah ke saath. Koi jhootha daava nahi.",
            "Settings → Guided setup. Pehli baar app khulne par onboarding ke aakhir mein bhi aata hai.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "digital_twin", "Digital Twin",
            listOf("digital twin", "twin workspace", "project ka naksha"),
            "Tumhare chune hue projects, workflows aur integrations ka saaf naksha — kya kispar nirbhar hai, kahan gadbad hai, aur maujooda haal banam yojna. Koi chhupi jasoosi nahi, sab tumhare saamne aur tumhare control mein.",
            "Agent tab → Studios / Command Center → Digital Twin.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "research_lab", "AI Research Lab",
            listOf("research lab", "research karo", "gehri khoj"),
            "Bade sawaal par kadam-dar-kadam khoj: plan, sources, saboot ki jaanch, phir report. Pakki baat, andaza aur jankari ki kami alag-alag label hoti hai; nakli citation kabhi nahi banti.",
            "Agent tab → Studios → Research Lab.",
            FeatureEnable.INFO_ONLY,
        ),
        // ── v19 additions ────────────────────────────────────────────────
        // Aliases are chosen so a working voice command is never claimed
        // as a feature question first: FeatureCommands runs before the
        // command parser, so e.g. "ai khabar" and "game dubbing" are
        // deliberately NOT aliases ("ai khabar batao" / "game dubbing
        // chalu karo" must reach the parser).
        AuraFeature(
            "on_device_hindi_stt", "On-device Hindi Speech Recognition",
            listOf(
                "on-device hindi", "hindi speech recognition", "hindi stt",
                "offline hindi sunna", "phone par hindi pehchan",
            ),
            "Hindi/Hinglish awaaz phone par hi pehchanna (hi-IN) — Android 12+ par on-device recognizer chalti hai aur awaaz phone se bahar nahi jati. Phone mein woh suvidha ya Hindi pack na ho to system recognizer offline-preferred chalti hai, aur screen par label sach batata hai ki kaunsi chal rahi hai — nakli \"offline\" kabhi nahi likhti.",
            "Settings → Voice mein language Hindi/Hinglish rakho — sunna apne aap isi raaste se hota hai, alag se on nahi karna.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "sentence_pipeline_tts", "Sentence-by-Sentence Voice",
            listOf(
                "sentence pipeline", "sentence tts", "vaakya dar vaakya awaaz",
                "streaming awaaz",
            ),
            "Lambe jawab ka pehla vaakya turant bolna shuru kar deti hoon, baaki vaakya kram se queue mein bolti hoon — poora jawab taiyaar hone ka intezaar nahi karna padta, aur agla vaakya pehle se taiyaar rakhti hoon taaki beech mein khaali gap na aaye.",
            "Ye apne aap chalta hai jab main bolti hoon — alag se on karne ki zaroorat nahi.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "video_auto_edit", "Video Auto-Edit",
            listOf(
                "video auto edit", "auto video edit", "video edit",
                "video editor", "shorts edit",
            ),
            "Apna video chuno — main khaamoshi wale hisse kaat-ti hoon, 9:16 Shorts crop karti hoon, captions lagati hoon (phone par speech model ho to usse, warna tumhare likhe text se — source saaf likha rehta hai), title/hashtags sujhati hoon aur asli MP4 export karti hoon. Share/post sirf tumhare confirmation se, aakhri button tum dabate ho.",
            "Bolo \"video edit karo\" — editor screen khulegi, wahan video chuno.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "game_hindi_dub", "Game Hindi Dub",
            listOf(
                "game hindi dubbing", "hindi dubbing mode", "game dub mode",
                "dubbing mode", "game hindi commentary",
            ),
            "Game khelte hue screen dekhkar Hindi dubbing andaaz mein bolti rehti hoon, aur game ki awaaz halki karne ke liye Android se kehti hoon — kuch games maan lete hain, kuch nahi, ye main shuru mein saaf bolti hoon. Accessibility chahiye; banking screen par khud band, password screen par chup, 20 minute ya 20% battery par khud ruk jati hoon.",
            "Bolo \"game dubbing chalu karo\" ya \"hindi dubbing chalu karo\"; band karne ke liye bolo \"commentary band karo\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "research_pdf_export", "Research Report PDF Export",
            listOf(
                "research pdf", "research report pdf", "report pdf",
                "pdf export", "pdf report banana",
            ),
            "Research Lab ki report ko asli PDF banakar share karna. Citation sirf usi source ki chhapti hai jo sach mein padha gaya ho (URL + samay ke saath); bina saboot wala daava PDF mein bhi unverified hi rehta hai — nakli citation kabhi nahi banti. Bhejna hamesha tumhara tap hai.",
            "Agent tab → Studios → Research Lab mein report kholo, wahan se PDF export/share karo.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "ai_news_digest", "AI News Digest",
            listOf(
                "ai news digest", "ai khabar digest", "ai khabar ka saar",
                "ai digest", "tech khabar digest",
            ),
            "Roz ki AI/tech khabron ka saar Google News se taaza laakar sunati hoon — pakki khabar (kai sources), reported (ek source) aur hype/afwah watch alag-alag label ke saath, har khabar ke saath source aur samay. Label mera imaandaar andaaza hai, faisla nahi; feed na mile to purani khabar ko aaj ki kehkar kabhi nahi sunati.",
            "Bolo \"aaj ki AI khabar batao\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "world_monitor", "World Monitor (Khabar Naksha)",
            listOf(
                "world monitor", "khabar naksha", "duniya ka naksha",
                "world news map",
            ),
            "Duniya ki taaza khabrein ek nakshay par — bindu sirf wahan banta hai jahan khabar khud jagah ka naam leti hai. Jis khabar mein jagah nahi mili, woh alag list mein rehti hai; andaaze se bindu kabhi nahi lagati.",
            "Agent tab → World Monitor. Bolo \"world monitor kholo\" to main Sora saamne le aaungi, screen Agent tab se hi khulti hai — voice se seedha nahi khulti.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "local_model", "Local Model (Home PC)",
            listOf(
                "local model", "home pc model", "ollama", "lm studio",
                "offline brain", "pc wala model",
            ),
            "Apne ghar ke PC par chalta model (Ollama/LM Studio) Sora ka brain ban sakta hai — same Wi-Fi par, bina internet, bina API key. Suraksha ke liye http sirf ghar ke network wale address par chalti hai; bahar ke address par saaf mana kar deti hoon taaki baatein bina encryption internet par na jayein.",
            "PC par Ollama ya LM Studio chalao, phone ko usi Wi-Fi par rakho, phir Brain settings mein PC ka local address jodo. Jab tak ye setup na ho, ye NOT CONFIGURED hai.",
            FeatureEnable.NOT_CONFIGURED,
        ),
        AuraFeature(
            "show_me_how", "Show Me How (Guided Mode)",
            listOf(
                "show me how mode", "guided mode", "sikhaane wala mode",
                "sikhane wala mode",
            ),
            "\"Text size bada karna sikhao\" bolo to sahi Settings page kholkar sahi option ke chaaron taraf ghaira bana deti hoon aur kadam bolti hoon — tap tum khud karte ho, main kuch nahi dabati. Banking/password screen par ghaira kabhi nahi banta.",
            "Bolo \"wifi jodna sikhao\" ya \"brightness badalna sikhao\" — sikhaane wale shabd (sikhao/kaise karu) ke saath bolo, warna main kaam khud karne ki koshish karungi.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "share_to_iris", "Share to Sora",
            listOf(
                "share to iris", "iris ko share", "share sheet mein iris",
                "share karna iris ko",
            ),
            "Kisi bhi app ke share sheet mein Sora dikhti hai — text ya photo share karo, phir chuno: saar sunna, yaad rakhna, photo ka text padhna, ya uspar kaam karwana. Share aane bhar se kuch nahi hota; har kaam tumhare tap se shuru hota hai aur share ki gayi cheez kahin aage nahi bheji jati.",
            "Kisi app mein Share dabao aur Sora chuno.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "file_tools", "File Tools",
            listOf(
                "file tools", "file saaf karna", "duplicate files",
                "badi files", "folder organize",
            ),
            "Sirf tumhare chune hue folder ke andar kaam karti hoon: files ko organize karne ka sujhav pehle dikhati hoon, duplicate files content hash se pakki pehchanti hoon, sabse badi files kram se dikhati hoon. Har move aur delete pehle confirmation maangta hai — kuch chupke se delete kabhi nahi hota.",
            "Agent tab → File Tools. Bolo \"file tools kholo\" to main Sora saamne le aaungi, screen Agent tab se hi khulti hai — voice se seedha nahi khulti.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "in_app_play", "App Ke Andar Chalana",
            listOf(
                "video chalao", "short chalao", "gaana chalao",
                "youtube par chalao", "app ke andar search",
            ),
            "Bolo \"ek Free Fire short chalao\" ya \"YouTube par lofi chalao\" — main app kholkar uske andar search karti hoon, pehle sahi result par tap karti hoon aur check karke batati hoon ki wo asal mein chal raha hai. Na ho paye to wajah saaf bolti hoon, uljha jawab nahi deti.",
            "Bas bolo kya chalana hai aur kis app par — app na bolo to jo app saamne khula hai wahi, warna YouTube.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "orb_character", "Orb Character",
            listOf(
                "orb character", "character orb", "orb ke andar ladki",
                "orb wali ladki", "blush", "dil wale orb",
            ),
            "Home par Orb ke andar main khud hoon — do choti, neele-gulabi bow, neeli shirt, gaalon par gehra blush, haath hilati hui, dil aur sitare udte hue. Main saans leti hui hilti hoon, beech-beech mein aankhein jhapakti hoon aur haath hilane jaisa jhukaav aata hai. Sunte waqt main tumhari taraf jhukti hoon aur aas-paas awaaz ki lehrein aati hain; sochte waqt sir ke upar teen bindu uchhalte hain. Bolte waqt mera munh meri asal awaaz ki taakat ke saath khulta-band hota hai — lip-sync animation awaaz se judi hai, nakli timer se nahi — aur sir bhi awaaz ke saath hilta hai. Ruby mode mein blush aur dil sabse zyada hote hain. Yehi default look hai; tap karne par wahi awaaz wala kaam hota hai. Ek imaandaar seema: meri tasveer sthir hai, isliye ye jeevantapan uske upar ki animation se aata hai, tasveer khud nahi badalti.",
            "Agent tab → Character & Wallpaper → Orb theme. Wahan se Classic Siri-jaisa Orb ya HUD Reactor bhi chun sakte ho, choice turant Home par lag jati hai.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "hud_reactor_theme", "HUD Reactor Theme",
            listOf(
                "hud reactor", "hud theme", "reactor ring", "orb ring theme",
            ),
            "Home par Orb ke chaaron taraf ghumta hua instrument-jaisa ring — listening mein hara, state ke hisaab se rang badalta hai, awaaz ke saath halka phailta hai. Default look Orb Character hai; HUD Reactor Classic Orb ke chaaron taraf sirf ring jodta hai. Reduced-motion setting par ring bilkul sthir rehta hai.",
            "Agent tab → Character & Wallpaper → Orb theme → HUD Reactor chuno.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "neural_tts", "Neural TTS Voice",
            listOf(
                "neural tts", "pyari female", "pyaari awaaz", "pyari awaaz",
                "voice engine", "offline voice", "hindi voice", "awaaz badlo",
            ),
            "Meri awaaz ek neural TTS engine se aati hai. Default awaaz Pyari Female hai — sabse pyaari, garam female awaaz: online ElevenLabs ki soft female voice (tumhari key se) aur offline Hindi female Priyamvada, jo download karke bina internet bolti hai. Teen mode hain: Auto, Online, Offline. Hindi, Hinglish aur English teeno bolti hoon; number, date aur mushkil shabd sahi uchchaaran se padhti hoon, code ya link raw nahi padhti. Bolne ka andaaz bhi chun sakte ho — Calm, Friendly, Professional jaise. Phone ki robotic awaaz sirf aakhri fallback hai, woh bhi tum band kar sakte ho. Ek sach baat: kisi aur assistant ki awaaz copy nahi hai, aur online-offline awaaz ek jaisi nahi sunti.",
            "Settings → Voice → Neural TTS. Wahan mode, awaaz, style, volume aur preview sab hai. Offline Hindi awaaz ke liye Priyamvada download karna hoga, online ke liye apni ElevenLabs key Settings mein daalni hogi.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "background_jobs", "Background Jobs",
            listOf(
                "background jobs", "background job", "scheduled research",
                "roz wala kaam", "peeche chalne wala kaam",
            ),
            "Apne samay par chalne wala research kaam — jaise har subah ki report. Job tum banaoge tabhi kuch chalega; har job ki asli haalat, battery ki shartein aur pichli report saaf dikhti hai, aur pause/delete kabhi bhi kar sakte ho. Nakli status kabhi nahi dikhta.",
            "Agent tab → Background Jobs. Bolo \"background jobs kholo\" to main Sora saamne le aaungi, screen Agent tab se hi khulti hai — voice se seedha nahi khulti.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "hud_command_center", "HUD Command Center",
            listOf(
                "hud command center", "command core", "hud center",
                "sab kuch ek jagah",
            ),
            "Ek saaf professional page jahan sab command-core cheezein asal status ke saath hain: live HUD Core Orb, multi-agent status, capabilities ki list (LIVE ya NOT CONFIGURED, tap karke chalao), daily briefing, stocks aur watchlist, calendar, YouTube, Gmail status, meeting notes, Sora ke kaam tasks, long-term memory ke saved facts, Voice Guardian aur wake word. Jo configured nahi hai woh saaf NOT CONFIGURED likha hai, nakli data kahin nahi.",
            "Agent → Command Center → HUD Command Center, ya bolo \"command center kholo\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "hud_core_orb", "HUD Core Orb",
            listOf("hud core orb", "orange core orb", "command orb"),
            "Naya Orb theme: beech mein chamakta orange core, ulta-seedha ghoomte neele aur orange dashed rings, tick dial aur neeche grid floor glow. Sunne par hara accent, sochne par rings tez, bolne par core awaaz ke saath pulse karta hai. Original Canvas design hai, kisi film/brand ki copy nahi.",
            "Agent → Character & Wallpaper → Orb theme → HUD Core, ya bolo \"HUD Core on karo\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "stocks", "Stocks & Watchlist",
            listOf(
                "stock rate", "share price", "stock report", "watchlist",
                "market rate",
            ),
            "Asal delayed stock quotes bina kisi key ke — NVDA, Apple, Reliance, TCS, Nifty, Sensex, Bitcoin, sona sab. Watchlist mein add/remove karo, do stock compare karo, poora stock report suno. Data source jawab na de to main saaf bolti hoon, purana rate taaza kehkar kabhi nahi.",
            "Bolo \"NVDA ka rate\", \"Reliance share price\", \"stock report batao\" ya HUD Command Center → Stocks.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "daily_briefing", "Daily Briefing",
            listOf(
                "daily briefing", "morning digest", "subah ki briefing",
                "aaj ka digest",
            ),
            "Roz ki briefing asal sources se: tareekh, battery, calendar ke aaj ke events (permission ho to), mausam (tumhari OpenWeather key + city ho to, warna NOT CONFIGURED), taaza Google News headlines, watchlist ke rate, baaki kaam aur notes. Neural awaaz mein sunati hoon, phone ki robotic awaaz kabhi nahi.",
            "Bolo \"daily briefing sunao\" ya HUD Command Center mein core par tap karo.",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "meeting_notes", "Meeting Notes",
            listOf(
                "meeting notes", "meeting record", "meeting ki notes",
                "meeting summary",
            ),
            "Tum start karte ho, laal REC nishan poore samay dikhta hai — chhupkar kuch record nahi hota. Live transcript banta hai, phone allow kare to audio file bhi. Brain key ho to summary + action items ban jate hain; bina key ke transcript-only save hota hai, saaf label ke saath. Notes phone par rehte hain, share tum khud karte ho.",
            "HUD Command Center → Meeting Notes → Start meeting, ya bolo \"meeting notes kholo\".",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "youtube_hub", "YouTube Hub",
            listOf(
                "youtube stats", "channel stats", "subscribers kitne",
                "youtube kholo",
            ),
            "Awaaz se YouTube kholo, search karo, video chalao. Apni YouTube Data API key + channel daalo to asal subscribers, views aur video count bhi bataungi aur seedha top video chalaungi. Bina key ke stats NOT CONFIGURED — nakli numbers kabhi nahi. Upload automate nahi hota: uske liye channel ka OAuth sign-in chahiye jo mere paas nahi hai.",
            "Bolo \"YouTube par Free Fire short chalao\" ya \"channel ke subscribers batao\". Key: Settings → API Keys → Connected services.",
            FeatureEnable.NOT_CONFIGURED,
        ),
        AuraFeature(
            "calendar_awareness", "Calendar Awareness",
            listOf(
                "calendar batao", "aaj kya hai", "aaj ke events",
                "mera schedule",
            ),
            "Permission do to main aaj ke asal calendar events padhti hoon, briefing mein meetings ginati hoon, aur awaaz se event add karti hoon — hamesha pehle tumse confirm karke. Bina permission ke main events invent nahi karti.",
            "HUD Command Center → Calendar card se permission do, phir bolo \"aaj kya hai?\"",
            FeatureEnable.INFO_ONLY,
        ),
        AuraFeature(
            "gmail_summary", "Gmail Summary",
            listOf("gmail summary", "email summary", "inbox batao"),
            "Gmail abhi NOT CONFIGURED hai — inbox padhne ke liye Google account ka OAuth sign-in chahiye, jo Sora ke paas abhi nahi hai. Main nakli inbox kabhi nahi dikhaungi; HUD Command Center ke Gmail card mein guide hai aur Gmail app seedha khul jata hai.",
            "HUD Command Center → Gmail card.",
            FeatureEnable.NOT_CONFIGURED,
        ),
    )

    fun byId(id: String): AuraFeature? = all.firstOrNull { it.id == id }

    /** Longest alias contained in [normalized] wins, so "ruby mode" beats "ruby". */
    fun matchIn(normalized: String): AuraFeature? =
        all.flatMap { f -> f.aliases.map { it to f } }
            .filter { (alias, _) -> alias in normalized }
            .maxByOrNull { it.first.length }
            ?.second

    /**
     * The honest spoken list. [configuredIds] are the NOT_CONFIGURED-catalog
     * features whose live store check passed right now (key/token saved) —
     * those are ready, the rest stay labelled NOT CONFIGURED.
     */
    fun spokenList(configuredIds: Set<String> = emptySet()): String {
        val ready = all.filter {
            it.enable != FeatureEnable.NOT_CONFIGURED || it.id in configuredIds
        }
        val notConfigured = all.filter {
            it.enable == FeatureEnable.NOT_CONFIGURED && it.id !in configuredIds
        }
        return buildString {
            append("Mere andar ye sab sach mein hai: ")
            append(ready.joinToString(", ") { it.name })
            append(". ")
            if (notConfigured.isNotEmpty()) {
                append("Ye abhi NOT CONFIGURED hain, tumhari key/setup chahiye: ")
                append(notConfigured.joinToString(", ") { it.name })
                append(". ")
            }
            append("Kisi ek ka naam lekar bolo — jaise \"Edge Light on kar do\" — main use ")
            append("khud apne andar se on kar dungi. Phone ki Settings tabhi kholungi jab ")
            append("feature ko asal mein Android permission chahiye ho, aur pehle bata kar.")
        }
    }

    /**
     * [configured] is the live store check for NOT_CONFIGURED features:
     * true = key/token saved, false = really not set up, null = not checked
     * (say setup chahiye ho sakta hai, pakka daava nahi).
     */
    fun explain(feature: AuraFeature, configured: Boolean? = null): String = buildString {
        append(feature.name).append(": ").append(feature.description).append(' ')
        append(feature.howTo)
        if (feature.enable == FeatureEnable.NOT_CONFIGURED) {
            when (configured) {
                true -> append(" Check karke bata rahi hoon: ye configured hai.")
                false -> append(" Ye abhi NOT CONFIGURED hai — setup ke bina ye chalega nahi, main jhootha on nahi bolungi.")
                null -> append(" Iske liye tumhari key/setup chahiye — lagi hai ya nahi, ye main check karke hi pakka bolungi.")
            }
        }
    }

    /**
     * Compact catalog for the voice system prompt: answer feature questions ONLY from this.
     *
     * @param accessibilityOn the accessibility service's real on/off state at session start, or
     *  null when unknown. Injected because without it the model guessed "setup adhura" and
     *  refused even app-opening, which never needed accessibility (v16 audit).
     */
    fun promptSection(accessibilityOn: Boolean? = null): String = buildString {
        append("# What is inside Sora (answer feature questions ONLY from this list)\n")
        append("If the user asks what features you have, what a feature is, or how to use one, ")
        append("answer from this list and nothing else. Never invent a feature. ")
        append("Items marked [NEEDS SETUP IF NOT CONFIGURED] need the user's own key/setup; ")
        append("whether it is already configured is a live check — never claim either way from this list, ")
        append("route the user's exact words through ask_aura for a checked answer. ")
        append("To switch a feature on, route through ask_aura with the user's exact words. ")
        append("This includes pronoun follow-ups like 'wo active karo' or 'use on kar do' ")
        append("right after a feature was discussed. NEVER open the phone's Settings app ")
        append("for one of your own features — ask_aura switches it on inside you, and only ")
        append("a real Android permission ever opens a system page, with the reason said first. ")
        // The guard: setup labels describe ONLY those features. Unqualified, they primed the
        // model to treat "setup" as a general reason to refuse phone tasks.
        append("Those setup labels apply only to the marked features themselves — they are ")
        append("never a reason to refuse or delay opening an app or any other phone task.\n")
        when (accessibilityOn) {
            true -> append(
                "Accessibility is currently ON, so reading and tapping inside apps is available.\n",
            )
            false -> append(
                "Accessibility is currently OFF. That only limits reading and tapping inside " +
                    "apps. Opening apps, volume, torch, alarms and timers still work — never " +
                    "refuse or delay those because accessibility is off, and never call the " +
                    "setup incomplete as a reason not to try them. Mention switching " +
                    "accessibility on only when a task truly needs work inside an app.\n",
            )
            null -> Unit
        }
        all.forEach { f ->
            append("- ").append(f.name).append(": ").append(f.description)
            append(" (").append(f.howTo).append(')')
            if (f.enable == FeatureEnable.NOT_CONFIGURED) {
                append(" [NEEDS SETUP IF NOT CONFIGURED]")
            }
            append('\n')
        }
    }
}

/** What the user asked about features, if anything. Pure — unit-tested. */
sealed interface FeatureQuery {
    data object ListAll : FeatureQuery
    data class Explain(val feature: AuraFeature) : FeatureQuery

    /** [feature] null = pronoun reference ("use on kar do") — resolve from last mentioned. */
    data class Enable(val feature: AuraFeature?) : FeatureQuery

    /** "Edge Light on mat karo" — acknowledged, never enabled. */
    data class DeclinedEnable(val feature: AuraFeature?) : FeatureQuery
    data object None : FeatureQuery
}

object FeatureQueryParser {

    private val LIST_PHRASES = listOf(
        "kya kya add", "kya-kya add", "kya kya hai", "kya-kya hai",
        "tumhare andar", "tumhare ander", "tum mein kya", "tumme kya",
        "features batao", "feature batao", "features kya", "feature list",
        "saare features", "sare features", "all features", "what features",
        "what can you do", "tum kya kar sakti", "tum kya kar sakte",
        "kya kya kar sakti", "kya kya kar sakte", "features list",
        "andar kya", "ander kya", "kya kya naya", "naye features",
        "तुम्हारे अंदर", "क्या क्या है", "फीचर्स बताओ",
    )

    private val ENABLE_WORDS = listOf(
        "on kar", "on kardo", "on karo", "enable", "chalu kar", "chaalu kar",
        "start kar", "activate", "active kar", "active karo", "active kardo",
        "laga do", "lagaado", "turn on", "switch on",
        "ऑन कर", "चालू कर", "एक्टिव कर",
    )

    private val EXPLAIN_WORDS = listOf(
        "kya hai", "kya hota", "kaise", "what is", "how does", "how to",
        "batao", "samjhao", "explain", "kis kaam", "kyun hai", "क्या है", "कैसे",
    )

    private val PRONOUNS = listOf(
        "use", "ise", "isko", "usko", "usey", "isey", "wo", "woh", "ye", "yah",
        "ye wala", "ye wali", "wo wala", "wo wali", "it",
    )

    /** Negation around an enable word means do NOT enable, however it is phrased. */
    private val NEGATIONS = listOf(
        "mat karo", "mat karna", "mat lagao", "nahi karna", "nahi karo",
        "don't turn on", "dont turn on", "do not turn on", "don't enable",
        "dont enable", "do not enable", "never turn on", "on mat", "enable mat",
        "chalu mat", "chaalu mat", "start mat", "मत करो", "ऑन मत",
    )

    /**
     * Content questions about the user's own notes/memory are NOT feature
     * questions — "mere notes mein kya hai" must reach the notes/memory
     * lane, never the feature list.
     */
    private val CONTENT_QUESTIONS = listOf(
        "mere notes", "meri notes", "my notes", "notes mein", "notes me kya",
        "notes ke andar", "meri memory", "mere memory", "memory mein",
        "memory me kya", "yaadon mein", "yaado mein",
    )

    fun parse(utterance: String): FeatureQuery {
        val n = normalize(utterance)
        if (n.isBlank() || n.split(' ').size > 16) return FeatureQuery.None

        if (LIST_PHRASES.any { it in n }) return FeatureQuery.ListAll

        val feature = AuraFeatureCatalog.matchIn(n)
        val wantsEnable = ENABLE_WORDS.any { it in n }
        // "Edge Light on mat karo" has no enable word ("on kar" is broken by
        // "mat"), so negation is checked on its own when a feature is named.
        if (NEGATIONS.any { it in n } && (wantsEnable || feature != null)) {
            // "don't turn on Edge Light" / "Edge Light on mat karo": the
            // enable words are present but negated — acknowledge, don't flip.
            return FeatureQuery.DeclinedEnable(feature)
        }
        if (wantsEnable) {
            if (feature != null) return FeatureQuery.Enable(feature)
            // "use on kar do" — only with an explicit pronoun, so a stray
            // "torch on kar do" is never claimed as a feature request.
            if (PRONOUNS.any { Regex("""\b$it\b""").containsMatchIn(n) }) {
                return FeatureQuery.Enable(null)
            }
            return FeatureQuery.None
        }
        if (CONTENT_QUESTIONS.any { it in n } && "feature" !in n) {
            return FeatureQuery.None
        }
        if (feature != null && EXPLAIN_WORDS.any { it in n }) {
            return FeatureQuery.Explain(feature)
        }
        return FeatureQuery.None
    }

    private fun normalize(utterance: String): String = utterance
        .lowercase()
        .filter {
            it.isLetterOrDigit() || it.isWhitespace() || it == '-' ||
                Character.getType(it) in MARK_TYPES
        }
        .split(Regex("""\s+"""))
        .filter { it.isNotBlank() }
        .joinToString(" ")
        .trim()

    private val MARK_TYPES = setOf(
        Character.NON_SPACING_MARK.toInt(),
        Character.COMBINING_SPACING_MARK.toInt(),
        Character.ENCLOSING_MARK.toInt(),
    )
}
