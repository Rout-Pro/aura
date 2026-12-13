package com.aura.aura_ui.automation.registry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Resolution against the user's actual phone inventory (64 launchable apps,
 * vivo/Funtouch). Fixture apps are enriched through the same
 * [KnownApps.aliasesFor]/[KnownApps.actionsFor] merge the registry scan
 * uses, so these expectations are what the live resolver will do.
 * Package ids are the real ones where certain, `com.example.*` elsewhere —
 * resolution must not depend on invented packages.
 */
class AppResolutionFixtureTest {

    private fun app(label: String, pkg: String) = RegisteredApp(
        label = label,
        packageName = pkg,
        category = KnownApps.categoryFor(label, pkg) ?: AppCategory.OTHER,
        isSystemApp = false,
        versionName = "1.0",
        aliases = KnownApps.aliasesFor(label, pkg),
        knownActions = KnownApps.actionsFor(label, pkg),
    )

    private val phone: List<RegisteredApp> = listOf(
        app("Notes", "com.example.notes"),
        app("YouTube", "com.google.android.youtube"),
        app("Music", "com.example.music"),
        app("Play Store", "com.android.vending"),
        app("Albums", "com.example.albums"),
        app("Gemini", "com.google.android.apps.bard"),
        app("File Manager", "com.example.filemanager"),
        app("Airtel", "com.example.airtel"),
        app("Airtel alert", "com.example.airtelalert"),
        app("AURA Assistant", "com.aura.aura_ui.feature"),
        app("Browser", "com.example.browser"),
        app("Calculator", "com.google.android.calculator"),
        app("Calendar", "com.google.android.calendar"),
        app("Camera", "com.android.camera"),
        app("CapCut", "com.lemon.lvoverseas"),
        app("ChatGPT", "com.openai.chatgpt"),
        app("Chrome", "com.android.chrome"),
        app("Claude", "com.anthropic.claude"),
        app("Clock", "com.google.android.deskclock"),
        app("Compass", "com.example.compass"),
        app("Contacts", "com.google.android.contacts"),
        app("EasyShare", "com.example.easyshare"),
        app("Equal AI", "com.example.equalai"),
        app("Facebook", "com.facebook.katana"),
        app("Feedback", "com.example.feedback"),
        app("Files", "com.google.android.documentsui"),
        app("Flipkart", "com.flipkart.android"),
        app("Free Fire MAX", "com.dts.freefiremax"),
        app("Game Center", "com.example.gamecenter"),
        app("Gmail", "com.google.android.gm"),
        app("Google", "com.google.android.googlequicksearchbox"),
        app("iManager", "com.example.imanager"),
        app("Instagram", "com.instagram.android"),
        app("Instinct", "com.example.instinct"),
        app("Kuaishou", "com.example.kuaishou"),
        app("Lock", "com.example.lock"),
        app("Maps", "com.google.android.apps.maps"),
        app("Meet", "com.google.android.apps.meetings"),
        app("Messages", "com.google.android.apps.messaging"),
        app("MovieBox", "com.example.moviebox"),
        app("Muse", "com.example.muse"),
        app("MX Player", "com.mxtech.videoplayer.ad"),
        app("Origin Health", "com.example.originhealth"),
        app("Phone", "com.google.android.dialer"),
        app("Photos", "com.google.android.apps.photos"),
        app("Pinterest", "com.pinterest"),
        app("Proton VPN", "ch.protonvpn.android"),
        app("R2 Pro", "com.gyan.r2pro"),
        app("Recorder", "com.example.recorder"),
        app("rednote", "com.example.rednote"),
        app("Safety", "com.example.safety"),
        app("Settings", "com.android.settings"),
        app("Smart Remote", "com.example.smartremote"),
        app("Snaptube", "com.example.snaptube"),
        app("Telegram", "org.telegram.messenger"),
        app("Themes", "com.example.themes"),
        app("Tips", "com.example.tips"),
        app("V-Appstore", "com.example.vappstore"),
        app("Video", "com.example.video"),
        app("vivo Cloud", "com.example.vivocloud"),
        app("vivo Store", "com.example.vivostore"),
        app("Weather", "com.example.weather"),
        app("WhatsApp", "com.whatsapp"),
        app("YT Studio", "com.google.android.apps.youtube.creator"),
    )

    private fun resolvedLabel(query: String): String =
        (AppCapabilityRegistry.resolveIn(phone, query) as AppResolution.Found).app.label

    private fun expect(queryToLabel: Map<String, String>) {
        for ((query, label) in queryToLabel) {
            assertEquals("query \"$query\"", label, resolvedLabel(query))
        }
    }

    @Test
    fun `fixture is the whole phone`() {
        assertEquals(64, phone.size)
    }

    @Test
    fun `exact label beats alias ties`() {
        // The P0-2 regressions: alias scored 100 tied with exact label and
        // scan order decided.
        expect(
            mapOf(
                "file manager" to "File Manager",
                "files" to "Files",
                "browser" to "Browser",
                "chrome" to "Chrome",
                "gallery" to "Albums",
                "photos" to "Photos",
                "photo" to "Photos",
                "album" to "Albums",
                "video" to "Video",
                "phone" to "Phone",
                "messages" to "Messages",
                "message" to "Messages",
                "lock" to "Lock",
                "airtel" to "Airtel",
                "airtel alert" to "Airtel alert",
                "youtube" to "YouTube",
                "yt studio" to "YT Studio",
                "youtube studio" to "YT Studio",
                "yt" to "YouTube",
            ),
        )
    }

    @Test
    fun `devanagari spoken names resolve`() {
        expect(
            mapOf(
                "इंस्टाग्राम" to "Instagram",
                "यूट्यूब" to "YouTube",
                "व्हाट्सएप" to "WhatsApp",
                "टेलीग्राम" to "Telegram",
                "फ़ेसबुक" to "Facebook",
                "क्रोम" to "Chrome",
                "जीमेल" to "Gmail",
                "गैलरी" to "Albums",
                "कैमरा" to "Camera",
                "सेटिंग्स" to "Settings",
                "नोट्स" to "Notes",
                "एल्बम्स" to "Albums",
                "फ़ाइल मैनेजर" to "File Manager",
                "प्ले स्टोर" to "Play Store",
                "घड़ी" to "Clock",
                "मौसम" to "Weather",
                "मैप्स" to "Maps",
            ),
        )
    }

    @Test
    fun `hinglish stt spellings resolve`() {
        expect(
            mapOf(
                "yutub" to "YouTube",
                "feisbook" to "Facebook",
                "krom" to "Chrome",
                "jimeil" to "Gmail",
                "gamil" to "Gmail",
                "watsapp" to "WhatsApp",
                "whats app" to "WhatsApp",
                "you tube" to "YouTube",
                "face book" to "Facebook",
                "teligram" to "Telegram",
                "instagarm" to "Instagram",
                "insta" to "Instagram",
                "i manager" to "iManager",
                "imanager" to "iManager",
            ),
        )
    }

    @Test
    fun `spoken aliases and short forms resolve`() {
        expect(
            mapOf(
                "free fire" to "Free Fire MAX",
                "free fire max" to "Free Fire MAX",
                "ff" to "Free Fire MAX",
                "mx" to "MX Player",
                "mx player" to "MX Player",
                "vpn" to "Proton VPN",
                "r2" to "R2 Pro",
                "playstore" to "Play Store",
                "google maps" to "Maps",
                "maps" to "Maps",
                "google" to "Google",
                "meet" to "Meet",
                "mail" to "Gmail",
                "alarm" to "Clock",
                "ghadi" to "Clock",
                "timer" to "Clock",
                "setting" to "Settings",
                "note" to "Notes",
                "mausam" to "Weather",
                "remote" to "Smart Remote",
                "health" to "Origin Health",
                "v appstore" to "V-Appstore",
                "appstore" to "V-Appstore",
                "chat gpt" to "ChatGPT",
                "gpt" to "ChatGPT",
                "cap cut" to "CapCut",
                "easy share" to "EasyShare",
                "red note" to "rednote",
                "movie box" to "MovieBox",
                "game centre" to "Game Center",
                "equal ai" to "Equal AI",
                "aura assistant" to "AURA Assistant",
                "claude" to "Claude",
                "gemini" to "Gemini",
                "music" to "Music",
                "notes" to "Notes",
                "recorder" to "Recorder",
                "themes" to "Themes",
                "weather" to "Weather",
                "compass" to "Compass",
                "calculator" to "Calculator",
                "calendar" to "Calendar",
                "contacts" to "Contacts",
            ),
        )
    }

    @Test
    fun `weak and absent names do not launch a near miss`() {
        // "app kholo" must not open WhatsApp (mid-word substring).
        assertEquals(
            AppResolution.NotInstalled,
            AppCapabilityRegistry.resolveIn(phone, "app"),
        )
        assertEquals(
            AppResolution.NotInstalled,
            AppCapabilityRegistry.resolveIn(phone, "spotify"),
        )
        assertEquals(
            AppResolution.NotInstalled,
            AppCapabilityRegistry.resolveIn(phone, "netflix"),
        )
    }

    @Test
    fun `genuine ties ask instead of guessing`() {
        val resolution = AppCapabilityRegistry.resolveIn(phone, "vivo")
        assertTrue(resolution is AppResolution.Ambiguous)
        val labels = (resolution as AppResolution.Ambiguous).candidates.map { it.label }
        assertTrue("vivo Cloud" in labels && "vivo Store" in labels)
    }
}
