package com.aura.aura_ui.guided

import android.provider.Settings

/**
 * "Show me how" topics (v19, Team J): things the user wants to LEARN to do
 * themselves. Iris opens the right Settings page and rings the right control;
 * the user's own finger does the tapping. Nothing here performs the change.
 *
 * Each topic carries:
 *  - [settingsAction]: the system page to open (public Settings actions only —
 *    OEM pages differ, so the highlight search below is label-based, not
 *    position-based);
 *  - [targetLabels]: the on-screen words for the control across stock Android
 *    and the big OEM skins, English + common Hindi UI strings. The overlay
 *    rings the first visible match; no match = honest "scroll karke dekho"
 *    guidance, never a guessed ring;
 *  - [spokenSteps]: what Iris says while the ring is up.
 */
data class GuidedTopic(
    val id: String,
    val title: String,
    /** Lowercase Hinglish/English phrases that mean this topic. */
    val aliases: List<String>,
    val settingsAction: String,
    val targetLabels: List<String>,
    val spokenSteps: String,
)

object GuidedTopics {

    val all: List<GuidedTopic> = listOf(
        GuidedTopic(
            id = "text_size",
            title = "Text size bada karna",
            aliases = listOf(
                "text size", "font size", "font bada", "text bada", "akshar bade",
                "likhai badi", "display size", "bade akshar",
            ),
            settingsAction = Settings.ACTION_DISPLAY_SETTINGS,
            targetLabels = listOf(
                "Font size", "Display size and text", "Text size",
                "Font size and style", "Font and display size", "फ़ॉन्ट साइज़",
            ),
            spokenSteps = "Display settings khul gaya. Ghaira kiye hue option par tap karo, " +
                "phir slider ko right ki taraf badhao — text bada ho jayega. Main kuch nahi dabaa rahi, tum khud karo.",
        ),
        GuidedTopic(
            id = "brightness",
            title = "Brightness badalna",
            aliases = listOf("brightness", "roshni", "screen bright", "ujala"),
            settingsAction = Settings.ACTION_DISPLAY_SETTINGS,
            targetLabels = listOf("Brightness level", "Brightness", "Adaptive brightness"),
            spokenSteps = "Display settings mein brightness wala slider ghaira kar diya hai. " +
                "Use apni pasand tak kheench lo.",
        ),
        GuidedTopic(
            id = "dark_mode",
            title = "Dark mode on/off karna",
            aliases = listOf("dark mode", "dark theme", "night mode", "kala mode"),
            settingsAction = Settings.ACTION_DISPLAY_SETTINGS,
            targetLabels = listOf("Dark theme", "Dark mode", "Appearance"),
            spokenSteps = "Dark theme wala switch ghaira kar diya hai — use tap karke on ya off karo.",
        ),
        GuidedTopic(
            id = "screen_timeout",
            title = "Screen band hone ka time badalna",
            aliases = listOf(
                "screen timeout", "screen band", "screen sleep", "screen off time",
                "auto lock time",
            ),
            settingsAction = Settings.ACTION_DISPLAY_SETTINGS,
            targetLabels = listOf("Screen timeout", "Screen sleep", "Auto screen off", "Sleep"),
            spokenSteps = "Screen timeout wala option ghaira kar diya hai. Tap karke apna time chuno.",
        ),
        GuidedTopic(
            id = "wifi",
            title = "Wi-Fi se judna",
            aliases = listOf("wifi", "wi-fi", "internet jodna", "wifi connect"),
            settingsAction = Settings.ACTION_WIFI_SETTINGS,
            targetLabels = listOf("Wi-Fi", "Turn on Wi-Fi", "Saved networks"),
            spokenSteps = "Wi-Fi page khul gaya. Apne ghar ke Wi-Fi ke naam par tap karo aur password daalo — " +
                "password tum khud daalna, main nahi dekhungi.",
        ),
        GuidedTopic(
            id = "bluetooth",
            title = "Bluetooth jodna",
            aliases = listOf("bluetooth", "earbuds jodna", "headphone jodna", "pair karna"),
            settingsAction = Settings.ACTION_BLUETOOTH_SETTINGS,
            targetLabels = listOf("Bluetooth", "Pair new device", "Available devices"),
            spokenSteps = "Bluetooth page khul gaya. 'Pair new device' par tap karo, phir apne device ka naam chuno.",
        ),
        GuidedTopic(
            id = "hotspot",
            title = "Hotspot chalana",
            aliases = listOf("hotspot", "tethering", "internet baantna", "mobile hotspot"),
            settingsAction = Settings.ACTION_WIRELESS_SETTINGS,
            targetLabels = listOf("Hotspot & tethering", "Mobile Hotspot and Tethering", "Personal hotspot"),
            spokenSteps = "Hotspot wala option ghaira kar diya hai. Tap karke andar switch on karo.",
        ),
        GuidedTopic(
            id = "battery_saver",
            title = "Battery saver on karna",
            aliases = listOf("battery saver", "battery bachana", "power saving", "battery save"),
            settingsAction = Settings.ACTION_BATTERY_SAVER_SETTINGS,
            targetLabels = listOf("Battery Saver", "Use Battery Saver", "Power saving mode"),
            spokenSteps = "Battery Saver wala switch ghaira kar diya hai — tap karke on karo.",
        ),
        GuidedTopic(
            id = "language",
            title = "Phone ki bhasha badalna",
            aliases = listOf("language badalna", "bhasha", "hindi karna", "phone language"),
            settingsAction = Settings.ACTION_LOCALE_SETTINGS,
            targetLabels = listOf("Languages", "App languages", "Add a language", "System language"),
            spokenSteps = "Language page khul gaya. Apni bhasha chuno — dhyaan se, poora phone usi bhasha mein ho jayega.",
        ),
        GuidedTopic(
            id = "keyboard",
            title = "Keyboard badalna",
            aliases = listOf("keyboard badalna", "keyboard change", "typing keyboard"),
            settingsAction = Settings.ACTION_INPUT_METHOD_SETTINGS,
            targetLabels = listOf("On-screen keyboard", "Manage keyboards", "Default keyboard"),
            spokenSteps = "Keyboard wala option ghaira kar diya hai. Tap karke apna keyboard chuno.",
        ),
        GuidedTopic(
            id = "notifications",
            title = "Notification band/chalu karna",
            aliases = listOf(
                "notification band", "notification on", "notification off",
                "notification settings",
            ),
            // All-apps list (API 31+); GuidedMode falls back to the Settings
            // home when a phone does not resolve it.
            settingsAction = Settings.ACTION_ALL_APPS_NOTIFICATION_SETTINGS,
            targetLabels = listOf("App notifications", "Notifications", "Manage notifications"),
            spokenSteps = "Notification page khul gaya. Jis app ki notification badalni hai, use chuno.",
        ),
        GuidedTopic(
            id = "dnd",
            title = "Do Not Disturb lagana",
            aliases = listOf("do not disturb", "dnd", "pareshan na karo", "silent mode schedule"),
            settingsAction = Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS,
            targetLabels = listOf("Do Not Disturb", "Do not disturb"),
            spokenSteps = "Do Not Disturb wala option ghaira kar diya hai. Tap karke apna schedule banao.",
        ),
        GuidedTopic(
            id = "sound",
            title = "Awaz / ringtone badalna",
            aliases = listOf("ringtone", "awaz badalna", "volume settings", "sound settings"),
            settingsAction = Settings.ACTION_SOUND_SETTINGS,
            targetLabels = listOf("Phone ringtone", "Ringtone", "Sound & vibration"),
            spokenSteps = "Sound page khul gaya. Ringtone wala option ghaira kar diya hai — tap karke apni pasand chuno.",
        ),
        GuidedTopic(
            id = "location",
            title = "Location on/off karna",
            aliases = listOf("location on", "location off", "gps", "location settings"),
            settingsAction = Settings.ACTION_LOCATION_SOURCE_SETTINGS,
            targetLabels = listOf("Location", "Use location", "Location access"),
            spokenSteps = "Location wala switch ghaira kar diya hai — tap karke on ya off karo.",
        ),
        GuidedTopic(
            id = "storage",
            title = "Storage khaali karna",
            aliases = listOf("storage", "space khaali", "memory full", "storage saaf"),
            settingsAction = Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
            targetLabels = listOf("Storage", "Free up space", "Storage space"),
            spokenSteps = "Storage page khul gaya. Yahan dikhega kya sabse zyada jagah le raha hai — " +
                "kuch delete karne se pehle soch lena, main kuch delete nahi karungi.",
        ),
        GuidedTopic(
            id = "wallpaper",
            title = "Wallpaper badalna",
            aliases = listOf("wallpaper", "background photo", "home screen photo"),
            settingsAction = Settings.ACTION_DISPLAY_SETTINGS,
            targetLabels = listOf("Wallpaper", "Wallpaper & style", "Wallpapers and style"),
            spokenSteps = "Wallpaper wala option ghaira kar diya hai. Tap karke apni photo chuno.",
        ),
        GuidedTopic(
            id = "accessibility",
            title = "Accessibility settings",
            aliases = listOf("accessibility", "sahayata settings"),
            settingsAction = Settings.ACTION_ACCESSIBILITY_SETTINGS,
            targetLabels = listOf("Installed apps", "Accessibility", "Vision"),
            spokenSteps = "Accessibility page khul gaya. Jo badalna hai use dhyaan se chuno — " +
                "yahan ke switch phone ka bartav badal dete hain.",
        ),
        GuidedTopic(
            id = "date_time",
            title = "Date / time theek karna",
            aliases = listOf("date time", "samay theek", "time zone", "ghadi theek"),
            settingsAction = Settings.ACTION_DATE_SETTINGS,
            targetLabels = listOf("Set time automatically", "Date & time", "Time zone"),
            spokenSteps = "Date & time page khul gaya. 'Set time automatically' on rakhna sabse sahi rehta hai.",
        ),
        GuidedTopic(
            id = "software_update",
            title = "Software update dekhna",
            aliases = listOf("software update", "phone update", "system update"),
            settingsAction = Settings.ACTION_SETTINGS,
            targetLabels = listOf("Software update", "System update", "About phone"),
            spokenSteps = "Settings khul gaya. 'Software update' ya 'About phone' par tap karke update dekho.",
        ),
    )

    fun byId(id: String): GuidedTopic? = all.firstOrNull { it.id == id }

    /**
     * Best topic for a spoken/typed request, or null. Alias substring match on
     * normalized text; longest alias wins so "battery saver" beats "battery".
     * Teaching intent is NOT required here — [isTeachRequest] gates that, so a
     * plain "wifi on kar do" (do it for me) is not hijacked into a lesson.
     */
    fun match(request: String): GuidedTopic? {
        val text = normalize(request)
        if (text.isEmpty()) return null
        return all
            .mapNotNull { topic ->
                topic.aliases.filter { it in text }.maxOfOrNull { it.length }
                    ?.let { topic to it }
            }
            .maxByOrNull { it.second }
            ?.first
    }

    private val TEACH_MARKERS = listOf(
        "sikhao", "sikhado", "sikha do", "sikhna", "seekhna", "seekho",
        "show me how", "show me", "how to", "how do i", "kaise karu",
        "kaise karoon", "kaise hota", "kaise karein", "kaise karte",
        "batao kaise", "guide karo", "step by step",
    )

    /** True when the user asked to be TAUGHT, not to have it done for them. */
    fun isTeachRequest(request: String): Boolean {
        val text = normalize(request)
        return TEACH_MARKERS.any { it in text }
    }

    internal fun normalize(raw: String): String =
        raw.lowercase()
            .replace(Regex("[^a-z0-9\\u0900-\\u097F\\s-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
