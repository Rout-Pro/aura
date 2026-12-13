package com.aura.aura_ui.automation.registry

/**
 * What AURA already knows about the apps people actually command by voice.
 *
 * This is a *capability* catalog, not a script library: each entry names the
 * in-app destinations and controls the natural-language layer may drive
 * deterministically, with the accessibility labels those controls carry in
 * the real app. Anything not listed here is still launchable through the
 * registry — it just has no known in-app actions, so in-app work falls to
 * the model agent as before.
 *
 * Hard limits baked into the catalog:
 *  - No read-messages / read-notifications capability anywhere. WhatsApp
 *    entries are navigation only (chats/status tabs); nothing here reads a
 *    conversation or a background notification.
 *  - Send/post/delete actions carry `requiresConfirmation = true` and are
 *    only ever fired after the user said the command *and* confirmed.
 *  - No camera capture, screenshot or location action exists in this file.
 *    Opening the Camera app is a plain launch; there is deliberately no
 *    shutter action to tap.
 *
 * Deep links are listed only where the scheme is stable and public; they
 * still pass through `AppDeepLinkBridge.openUri`'s allowlist at fire time.
 * The curated `deeplink_catalog.json` entries ride along separately on
 * [RegisteredApp.deepLinks].
 */
object KnownApps {

    data class KnownApp(
        val category: AppCategory,
        val aliases: List<String> = emptyList(),
        val actions: List<KnownAction> = emptyList(),
    )

    // Shared action shapes. Labels cover English UI first (the common case on
    // Indian phones) plus the Hindi-UI variants where they are stable.
    private fun reels(labels: List<String> = listOf("Reels", "रील्स")) =
        KnownAction(id = "open_reels", label = "open Reels", nodeLabels = labels)

    private fun shorts() =
        KnownAction(id = "open_shorts", label = "open Shorts", nodeLabels = listOf("Shorts", "शॉर्ट्स"))

    private fun like() =
        KnownAction(id = "like", label = "like the current post", nodeLabels = listOf("Like", "पसंद करें"))

    private fun unlike() =
        KnownAction(id = "unlike", label = "remove the like", nodeLabels = listOf("Unlike", "Liked"))

    private fun comments() = KnownAction(
        id = "open_comments",
        label = "open Comments",
        nodeLabels = listOf("Comments", "View comments", "कमेंट्स"),
    )

    private fun follow() =
        KnownAction(id = "follow", label = "follow this account", nodeLabels = listOf("Follow", "फ़ॉलो करें"))

    private fun unfollow() =
        KnownAction(id = "unfollow", label = "unfollow this account", nodeLabels = listOf("Following", "Unfollow"))

    private fun subscribe() = KnownAction(
        id = "subscribe",
        label = "subscribe to this channel",
        nodeLabels = listOf("Subscribe", "सब्सक्राइब करें"),
    )

    private fun playPause() = listOf(
        KnownAction(id = "play", label = "play", nodeLabels = listOf("Play", "चलाएं")),
        KnownAction(id = "pause", label = "pause", nodeLabels = listOf("Pause", "रोकें")),
    )

    private fun home(labels: List<String> = listOf("Home", "होम")) =
        KnownAction(id = "open_home", label = "go to Home tab", nodeLabels = labels)

    private fun search(labels: List<String> = listOf("Search", "खोजें", "Explore and search")) =
        KnownAction(id = "open_search", label = "open Search", nodeLabels = labels)

    private fun profile(labels: List<String> = listOf("Profile", "प्रोफ़ाइल")) =
        KnownAction(id = "open_profile", label = "open Profile", nodeLabels = labels)

    private fun send(labels: List<String> = listOf("Send", "भेजें")) = KnownAction(
        id = "send",
        label = "send the typed message",
        nodeLabels = labels,
        requiresConfirmation = true,
    )

    private fun post(labels: List<String> = listOf("Post", "Share", "पोस्ट करें")) = KnownAction(
        id = "post",
        label = "publish the composed post",
        nodeLabels = labels,
        requiresConfirmation = true,
    )

    private val CATALOG: Map<String, KnownApp> = mapOf(
        "com.instagram.android" to KnownApp(
            category = AppCategory.SOCIAL,
            aliases = listOf("insta", "ig", "instagram", "instagarm"),
            actions = listOf(
                reels(),
                home(),
                search(listOf("Search and explore", "Explore", "Search")),
                profile(),
                like(),
                unlike(),
                comments(),
                follow(),
                unfollow(),
                post(),
            ),
        ),
        "com.google.android.youtube" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("yt", "youtube", "yutub", "yutube", "you tube"),
            actions = listOf(
                shorts(),
                home(),
                search(),
                KnownAction(
                    id = "open_subscriptions",
                    label = "open Subscriptions",
                    nodeLabels = listOf("Subscriptions", "सदस्यताएं"),
                ),
                like(),
                unlike(),
                comments(),
                subscribe(),
            ) + playPause(),
        ),
        "com.whatsapp" to KnownApp(
            category = AppCategory.MESSAGING,
            aliases = listOf("whatsapp", "wa", "watsapp", "whats app"),
            actions = listOf(
                // Navigation only — deliberately no read/open-conversation action.
                KnownAction(id = "open_chats", label = "open Chats tab", nodeLabels = listOf("Chats", "चैट")),
                KnownAction(
                    id = "open_status",
                    label = "open Status/Updates tab",
                    nodeLabels = listOf("Updates", "Status", "स्टेटस"),
                ),
                KnownAction(id = "open_calls", label = "open Calls tab", nodeLabels = listOf("Calls", "कॉल")),
                search(),
                send(),
            ),
        ),
        "com.whatsapp.w4b" to KnownApp(
            category = AppCategory.MESSAGING,
            aliases = listOf("whatsapp business"),
            actions = listOf(
                KnownAction(id = "open_chats", label = "open Chats tab", nodeLabels = listOf("Chats", "चैट")),
                send(),
            ),
        ),
        "com.facebook.katana" to KnownApp(
            category = AppCategory.SOCIAL,
            aliases = listOf("fb", "facebook", "feisbook", "fesbook", "face book"),
            actions = listOf(
                reels(listOf("Reels", "Watch", "Video")),
                home(),
                search(),
                profile(),
                like(),
                unlike(),
                comments(),
                follow(),
                post(),
            ),
        ),
        "com.android.chrome" to KnownApp(
            category = AppCategory.BROWSER,
            aliases = listOf("chrome", "browser", "krom"),
            actions = listOf(
                KnownAction(
                    id = "new_tab",
                    label = "open a new tab",
                    nodeLabels = listOf("New tab", "नया टैब"),
                ),
                search(listOf("Search or type URL", "Search")),
                KnownAction(id = "close_tab", label = "close this tab", nodeLabels = listOf("Close tab")),
            ),
        ),
        "com.sec.android.app.sbrowser" to KnownApp(
            category = AppCategory.BROWSER,
            aliases = listOf("samsung internet", "browser"),
            actions = listOf(search(listOf("Search or enter URL", "Search"))),
        ),
        "org.mozilla.firefox" to KnownApp(
            category = AppCategory.BROWSER,
            aliases = listOf("firefox", "browser"),
            actions = listOf(search(listOf("Search or enter address", "Search"))),
        ),
        "com.brave.browser" to KnownApp(
            category = AppCategory.BROWSER,
            aliases = listOf("brave", "browser"),
            actions = listOf(search(listOf("Search or type URL", "Search"))),
        ),
        "com.microsoft.emmx" to KnownApp(
            category = AppCategory.BROWSER,
            aliases = listOf("edge", "browser"),
            actions = listOf(search(listOf("Search or enter web address", "Search"))),
        ),
        "com.google.android.apps.bard" to KnownApp(
            category = AppCategory.AI,
            aliases = listOf("gemini"),
            actions = listOf(
                KnownAction(id = "new_chat", label = "start a new chat", nodeLabels = listOf("New chat", "नई चैट")),
                send(listOf("Send", "Send message", "Submit", "भेजें")),
            ),
        ),
        "com.openai.chatgpt" to KnownApp(
            category = AppCategory.AI,
            aliases = listOf("chatgpt", "chat gpt", "gpt"),
            actions = listOf(
                KnownAction(id = "new_chat", label = "start a new chat", nodeLabels = listOf("New chat", "नई चैट")),
                send(listOf("Send", "Send message", "Submit", "भेजें")),
            ),
        ),
        "org.telegram.messenger" to KnownApp(
            category = AppCategory.MESSAGING,
            aliases = listOf("telegram", "teligram"),
            actions = listOf(
                KnownAction(id = "open_chats", label = "open Chats", nodeLabels = listOf("Chats", "चैट")),
                send(),
            ),
        ),
        "com.twitter.android" to KnownApp(
            category = AppCategory.SOCIAL,
            aliases = listOf("twitter", "x"),
            actions = listOf(home(), search(), profile(), like(), post(listOf("Post", "पोस्ट करें"))),
        ),
        "com.spotify.music" to KnownApp(
            category = AppCategory.MUSIC,
            aliases = listOf("spotify"),
            actions = listOf(home(), search()),
        ),
        "com.google.android.gm" to KnownApp(
            category = AppCategory.PRODUCTIVITY,
            aliases = listOf("gmail", "mail", "email", "jimeil", "gamil", "g mail"),
            actions = listOf(
                KnownAction(id = "compose", label = "compose a new email", nodeLabels = listOf("Compose", "लिखें")),
                send(),
            ),
        ),
        "com.google.android.apps.maps" to KnownApp(
            category = AppCategory.MAPS,
            aliases = listOf("maps", "google maps"),
            actions = listOf(search(listOf("Search here", "Search"))),
        ),
        "com.android.vending" to KnownApp(
            category = AppCategory.SHOPPING,
            aliases = listOf("play store", "playstore"),
            actions = listOf(search()),
        ),
        "com.google.android.apps.photos" to KnownApp(
            category = AppCategory.PHOTOS,
            aliases = listOf("photos", "photo"),
            actions = listOf(search(listOf("Search your photos", "Search"))),
        ),
        "com.android.settings" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("settings", "setting"),
            actions = listOf(search(listOf("Search settings", "Search"))),
        ),
        // Camera: launch-only by design. No shutter/capture action exists, so
        // no command in this layer can take a photo.
        "com.android.camera" to KnownApp(category = AppCategory.SYSTEM, aliases = listOf("camera")),
        "com.android.camera2" to KnownApp(category = AppCategory.SYSTEM, aliases = listOf("camera")),
        "com.google.android.GoogleCamera" to KnownApp(category = AppCategory.SYSTEM, aliases = listOf("camera")),
        "com.android.dialer" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("phone", "dialer", "call"),
        ),
        "com.google.android.dialer" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("phone", "dialer", "call"),
        ),
        "com.google.android.apps.messaging" to KnownApp(
            category = AppCategory.MESSAGING,
            aliases = listOf("messages", "sms"),
            actions = listOf(send()),
        ),
        "com.android.mms" to KnownApp(
            category = AppCategory.MESSAGING,
            aliases = listOf("messages", "sms"),
            actions = listOf(send()),
        ),
        "com.samsung.android.messaging" to KnownApp(
            category = AppCategory.MESSAGING,
            aliases = listOf("messages", "sms"),
            actions = listOf(send()),
        ),
        "com.samsung.android.dialer" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("phone", "dialer", "call"),
        ),
        "com.sec.android.app.camera" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("camera"),
        ),
        "com.sec.android.gallery3d" to KnownApp(
            category = AppCategory.PHOTOS,
            aliases = listOf("gallery", "photos"),
            actions = listOf(search()),
        ),
        // Contacts / Files / Clock / Calendar / Calculator: launch + search
        // where the app has one. No read-contacts capability is claimed;
        // opening the app is all this layer does with them.
        "com.google.android.contacts" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("contacts", "contact"),
            actions = listOf(search(listOf("Search contacts", "Search"))),
        ),
        "com.android.contacts" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("contacts", "contact"),
            actions = listOf(search(listOf("Search contacts", "Search"))),
        ),
        "com.samsung.android.app.contacts" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("contacts", "contact"),
            actions = listOf(search()),
        ),
        "com.google.android.documentsui" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("files", "file manager"),
            actions = listOf(search(listOf("Search files", "Search"))),
        ),
        "com.android.documentsui" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("files", "file manager"),
            actions = listOf(search(listOf("Search files", "Search"))),
        ),
        "com.sec.android.app.myfiles" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("files", "file manager", "my files"),
            actions = listOf(search()),
        ),
        "com.google.android.deskclock" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("clock", "alarm", "ghadi"),
        ),
        "com.android.deskclock" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("clock", "alarm", "ghadi"),
        ),
        "com.sec.android.app.clockpackage" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("clock", "alarm", "ghadi"),
        ),
        "com.google.android.calendar" to KnownApp(
            category = AppCategory.PRODUCTIVITY,
            aliases = listOf("calendar"),
            actions = listOf(search()),
        ),
        "com.android.calendar" to KnownApp(
            category = AppCategory.PRODUCTIVITY,
            aliases = listOf("calendar"),
            actions = listOf(search()),
        ),
        "com.samsung.android.calendar" to KnownApp(
            category = AppCategory.PRODUCTIVITY,
            aliases = listOf("calendar"),
            actions = listOf(search()),
        ),
        "com.google.android.calculator" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("calculator"),
        ),
        "com.android.calculator2" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("calculator"),
        ),
        "com.sec.android.app.popupcalculator" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("calculator"),
        ),
        "com.google.android.apps.youtube.music" to KnownApp(
            category = AppCategory.MUSIC,
            aliases = listOf("youtube music", "music"),
            actions = listOf(home(), search()) + playPause(),
        ),
        "com.samsung.android.app.music" to KnownApp(
            category = AppCategory.MUSIC,
            aliases = listOf("music"),
            actions = listOf(search()) + playPause(),
        ),
        "com.google.android.googlequicksearchbox" to KnownApp(
            category = AppCategory.BROWSER,
            aliases = listOf("google"),
            actions = listOf(search(listOf("Search", "Search Google"))),
        ),

        // Packages below are the apps' real, stable ids (Play Store listings);
        // anything less certain lives in the label catalog instead — an
        // invented package id would resolve to nothing and read as a bug.
        "com.anthropic.claude" to KnownApp(
            category = AppCategory.AI,
            aliases = listOf("claude"),
            actions = listOf(
                KnownAction(id = "new_chat", label = "start a new chat", nodeLabels = listOf("New chat", "नई चैट")),
                send(listOf("Send", "Send message", "Submit", "भेजें")),
            ),
        ),
        "com.lemon.lvoverseas" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("capcut", "cap cut"),
        ),
        "com.pinterest" to KnownApp(
            category = AppCategory.SOCIAL,
            aliases = listOf("pinterest"),
            actions = listOf(home(), search(), profile()),
        ),
        "com.flipkart.android" to KnownApp(
            category = AppCategory.SHOPPING,
            aliases = listOf("flipkart"),
            actions = listOf(search(listOf("Search for products", "Search"))),
        ),
        "com.google.android.apps.meetings" to KnownApp(
            category = AppCategory.PRODUCTIVITY,
            aliases = listOf("meet", "google meet"),
        ),
        "com.google.android.apps.youtube.creator" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("yt studio", "youtube studio"),
        ),
        "com.mxtech.videoplayer.ad" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("mx player", "mx"),
            actions = playPause(),
        ),
        "com.mxtech.videoplayer.pro" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("mx player", "mx"),
            actions = playPause(),
        ),
        "com.dts.freefiremax" to KnownApp(
            category = AppCategory.OTHER,
            aliases = listOf("free fire max", "free fire", "ff max", "ff"),
        ),
        "ch.protonvpn.android" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("proton vpn", "vpn"),
        ),
    )


    /**
     * Label-keyed entries for OEM (vivo/Funtouch) and other apps whose
     * package id is not certain. Keyed by the normalized launcher label, so
     * whatever package the phone actually carries still gets the spoken
     * aliases and known actions — without inventing a package name.
     * Package entries win where both exist; aliases/actions are merged.
     */
    private val LABEL_CATALOG: Map<String, KnownApp> = mapOf(
        "notes" to KnownApp(
            category = AppCategory.PRODUCTIVITY,
            aliases = listOf("notes", "note", "notepad"),
            actions = listOf(search()),
        ),
        "albums" to KnownApp(
            category = AppCategory.PHOTOS,
            // On vivo, Albums IS the gallery — "gallery kholo" means this.
            aliases = listOf("albums", "album", "gallery"),
            actions = listOf(search()),
        ),
        "file manager" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("file manager"),
            actions = listOf(search()),
        ),
        "files" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("files"),
            actions = listOf(search()),
        ),
        "music" to KnownApp(
            category = AppCategory.MUSIC,
            aliases = listOf("music", "gaana app"),
            actions = listOf(search()) + playPause(),
        ),
        "video" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("video", "videos"),
            actions = playPause(),
        ),
        "browser" to KnownApp(
            category = AppCategory.BROWSER,
            aliases = listOf("browser"),
            actions = listOf(
                KnownAction(id = "new_tab", label = "open a new tab", nodeLabels = listOf("New tab", "नया टैब")),
                search(listOf("Search or type URL", "Search")),
                KnownAction(id = "close_tab", label = "close this tab", nodeLabels = listOf("Close tab")),
            ),
        ),
        "recorder" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("recorder", "voice recorder"),
        ),
        "imanager" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("imanager", "i manager"),
        ),
        "v-appstore" to KnownApp(
            category = AppCategory.SHOPPING,
            aliases = listOf("v-appstore", "v appstore", "appstore", "vivo app store"),
            actions = listOf(search()),
        ),
        "themes" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("themes", "theme"),
        ),
        "weather" to KnownApp(
            category = AppCategory.OTHER,
            aliases = listOf("weather", "mausam"),
        ),
        "compass" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("compass"),
        ),
        "clock" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("clock", "alarm", "ghadi", "timer"),
        ),
        "calendar" to KnownApp(
            category = AppCategory.PRODUCTIVITY,
            aliases = listOf("calendar"),
            actions = listOf(search()),
        ),
        // Launch-only, same rule as every camera entry: no shutter action.
        "camera" to KnownApp(category = AppCategory.SYSTEM, aliases = listOf("camera")),
        "calculator" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("calculator", "calc"),
        ),
        "contacts" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("contacts", "contact"),
            actions = listOf(search(listOf("Search contacts", "Search"))),
        ),
        "messages" to KnownApp(
            category = AppCategory.MESSAGING,
            aliases = listOf("messages", "message", "sms"),
            actions = listOf(send()),
        ),
        "phone" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("phone", "dialer", "call"),
        ),
        "settings" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("settings", "setting"),
            actions = listOf(search(listOf("Search settings", "Search"))),
        ),
        "photos" to KnownApp(
            category = AppCategory.PHOTOS,
            aliases = listOf("photos", "photo"),
            actions = listOf(search()),
        ),
        "lock" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("lock"),
        ),
        "play store" to KnownApp(
            category = AppCategory.SHOPPING,
            aliases = listOf("play store", "playstore"),
            actions = listOf(search()),
        ),
        "yt studio" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("yt studio", "youtube studio"),
        ),
        "free fire max" to KnownApp(
            category = AppCategory.OTHER,
            aliases = listOf("free fire max", "free fire", "ff max", "ff"),
        ),
        "mx player" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("mx player", "mx"),
            actions = playPause(),
        ),
        "proton vpn" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("proton vpn", "vpn"),
        ),
        "r2 pro" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("r2 pro", "r2"),
        ),
        "airtel" to KnownApp(
            category = AppCategory.OTHER,
            aliases = listOf("airtel"),
        ),
        "airtel alert" to KnownApp(
            category = AppCategory.OTHER,
            aliases = listOf("airtel alert"),
        ),
        "easyshare" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("easyshare", "easy share"),
        ),
        "game center" to KnownApp(
            category = AppCategory.OTHER,
            aliases = listOf("game center", "game centre"),
        ),
        "vivo cloud" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("vivo cloud"),
        ),
        "vivo store" to KnownApp(
            category = AppCategory.SHOPPING,
            aliases = listOf("vivo store"),
            actions = listOf(search()),
        ),
        "smart remote" to KnownApp(
            category = AppCategory.SYSTEM,
            aliases = listOf("smart remote", "remote"),
        ),
        "safety" to KnownApp(category = AppCategory.SYSTEM, aliases = listOf("safety")),
        "tips" to KnownApp(category = AppCategory.SYSTEM, aliases = listOf("tips")),
        "feedback" to KnownApp(category = AppCategory.SYSTEM, aliases = listOf("feedback")),
        "origin health" to KnownApp(
            category = AppCategory.OTHER,
            aliases = listOf("origin health", "health"),
        ),
        "equal ai" to KnownApp(category = AppCategory.AI, aliases = listOf("equal ai")),
        "instinct" to KnownApp(category = AppCategory.OTHER, aliases = listOf("instinct")),
        "kuaishou" to KnownApp(category = AppCategory.VIDEO, aliases = listOf("kuaishou")),
        "rednote" to KnownApp(
            category = AppCategory.SOCIAL,
            aliases = listOf("rednote", "red note"),
        ),
        "snaptube" to KnownApp(category = AppCategory.VIDEO, aliases = listOf("snaptube")),
        "moviebox" to KnownApp(
            category = AppCategory.VIDEO,
            aliases = listOf("moviebox", "movie box"),
        ),
        "muse" to KnownApp(category = AppCategory.AI, aliases = listOf("muse")),
        "claude" to KnownApp(
            category = AppCategory.AI,
            aliases = listOf("claude"),
            actions = listOf(
                KnownAction(id = "new_chat", label = "start a new chat", nodeLabels = listOf("New chat", "नई चैट")),
                send(listOf("Send", "Send message", "Submit", "भेजें")),
            ),
        ),
        "capcut" to KnownApp(category = AppCategory.VIDEO, aliases = listOf("capcut", "cap cut")),
        "chatgpt" to KnownApp(
            category = AppCategory.AI,
            aliases = listOf("chatgpt", "chat gpt", "gpt"),
            actions = listOf(
                KnownAction(id = "new_chat", label = "start a new chat", nodeLabels = listOf("New chat", "नई चैट")),
                send(listOf("Send", "Send message", "Submit", "भेजें")),
            ),
        ),
        "gemini" to KnownApp(
            category = AppCategory.AI,
            aliases = listOf("gemini"),
            actions = listOf(
                KnownAction(id = "new_chat", label = "start a new chat", nodeLabels = listOf("New chat", "नई चैट")),
                send(listOf("Send", "Send message", "Submit", "भेजें")),
            ),
        ),
    )

    fun forPackage(packageName: String): KnownApp? = CATALOG[packageName]

    /** Label-keyed entry (OEM apps), or null. Label matching is normalized. */
    fun forLabel(label: String): KnownApp? = LABEL_CATALOG[normalizeLabel(label)]

    private fun normalizeLabel(label: String): String =
        label.trim().lowercase().replace(Regex("""\s+"""), " ")

    /**
     * Spoken aliases for an installed app: package entry and label entry
     * merged, de-duplicated. This is the one enrichment the registry scan
     * and the tests share, so fixture apps behave like scanned ones.
     */
    fun aliasesFor(label: String, packageName: String): List<String> =
        ((forPackage(packageName)?.aliases ?: emptyList()) +
            (forLabel(label)?.aliases ?: emptyList())).distinct()

    /** Known in-app actions: package entry first, label entry fills gaps. */
    fun actionsFor(label: String, packageName: String): List<KnownAction> {
        val byPackage = forPackage(packageName)?.actions ?: emptyList()
        val byLabel = forLabel(label)?.actions ?: emptyList()
        val seen = byPackage.map { it.id }.toSet()
        return byPackage + byLabel.filter { it.id !in seen }
    }

    /** Category from either catalog, or null when the app is unknown. */
    fun categoryFor(label: String, packageName: String): AppCategory? =
        forPackage(packageName)?.category ?: forLabel(label)?.category

    /** Packages with known in-app actions — the preamble lists these first. */
    fun knownPackages(): Set<String> = CATALOG.keys
}
