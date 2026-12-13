package com.aura.aura_ui.utils

/**
 * Devanagari → Roman Hinglish normalization for spoken commands.
 *
 * Hindi STT (hi-IN) returns Devanagari — "इंस्टाग्राम खोलो", "यूट्यूब पर
 * लोफ़ी ढूँढो" — while every deterministic matcher in AURA (command parser,
 * app registry, `lookup_app`) speaks Roman Hinglish. Without this bridge a
 * perfectly understood Hindi command fell through to the model, or worse,
 * matched nothing and was reported as "app not installed".
 *
 * Pure and dictionary-based on purpose:
 *  - Command verbs and function words (खोलो→kholo, बंद करो→band karo,
 *    ढूँढो→dhundho, सुबह→subah …) so the parser's Roman patterns fire.
 *  - App names for the apps on the user's phone (इंस्टाग्राम→instagram,
 *    व्हाट्सएप→whatsapp, गैलरी→gallery, सेटिंग्स→settings …) so resolution
 *    sees the same string the launcher label carries.
 *  - Hindi number words stay words (सात→saat): दो is both "two" and the
 *    particle in "खोल दो", so digit conversion belongs to the alarm/timer
 *    patterns that know the context, not here. Devanagari digits (७) are
 *    unambiguous and do become ASCII.
 *  - Unknown Devanagari words pass through untouched. A dictated WhatsApp
 *    message keeps its script; only the words AURA must *match* are folded.
 *
 * Applied before parsing and before app-name scoring, never to text that is
 * shown back as the user's own words beyond what the parser already
 * lowercases.
 */
object HindiTextNormalizer {

    private val DEVANAGARI = Regex("""[\u0900-\u097F]""")

    /** True when [text] contains any Devanagari — the cheap gate for [toRoman]. */
    fun hasDevanagari(text: String): Boolean = DEVANAGARI.containsMatchIn(text)

    /**
     * Fold known Devanagari command/app words to Roman. Token-wise: each
     * whitespace-separated word is looked up whole (trailing punctuation is
     * preserved), multi-word entries are matched first so "फ़ाइल मैनेजर"
     * becomes "file manager", not two half-translations.
     */
    fun toRoman(text: String): String {
        if (!hasDevanagari(text)) return text
        var out = text
        // Longest phrases first so they win over their component words.
        for ((dev, roman) in PHRASES) {
            out = out.replace(dev, roman)
        }
        return out.split(' ').joinToString(" ") { token ->
            val core = token.trim(',', ';', '.', '!', '?')
            val folded = WORDS[core] ?: core.map { DEVANAGARI_DIGITS[it] ?: it }.joinToString("")
            if (core.isEmpty()) token else token.replace(core, folded)
        }
    }

    /** Multi-word app names / verb phrases, longest first. */
    private val PHRASES: List<Pair<String, String>> = listOf(
        "फ़ाइल मैनेजर" to "file manager",
        "फाइल मैनेजर" to "file manager",
        "प्ले स्टोर" to "play store",
        "फ़्री फ़ायर मैक्स" to "free fire max",
        "फ्री फायर मैक्स" to "free fire max",
        "फ़्री फ़ायर" to "free fire",
        "फ्री फायर" to "free fire",
        "एम एक्स प्लेयर" to "mx player",
        "वाई टी स्टूडियो" to "yt studio",
        "यूट्यूब स्टूडियो" to "youtube studio",
        "गूगल मैप्स" to "google maps",
        "चैट जीपीटी" to "chatgpt",
        "वी ऐपस्टोर" to "v-appstore",
        "विवो क्लाउड" to "vivo cloud",
        "विवो स्टोर" to "vivo store",
        "गेम सेंटर" to "game center",
        "स्मार्ट रिमोट" to "smart remote",
        "एयरटेल अलर्ट" to "airtel alert",
        "प्रोटॉन वीपीएन" to "proton vpn",
        "बंद करो" to "band karo",
        "बंद कर दो" to "band kar do",
        "चालू करो" to "chalu karo",
        "खोल दो" to "khol do",
        "खोल दीजिए" to "khol dijiye",
        "शुरू करो" to "shuru karo",
        "खोज करो" to "khoj karo",
        "सर्च करो" to "search karo",
        "कॉल करो" to "call karo",
        "अलार्म लगाओ" to "alarm lagao",
        "टाइमर लगाओ" to "timer lagao",
    ).sortedByDescending { it.first.length }

    private val WORDS: Map<String, String> = mapOf(
        // --- verbs / command words ---
        "खोलो" to "kholo", "खोल" to "khol", "खोलना" to "kholna",
        "खोलिए" to "kholiye", "खोलें" to "kholein",
        "बंद" to "band", "करो" to "karo", "कर" to "kar", "दो" to "do",
        "चालू" to "chalu", "शुरू" to "shuru", "दिखाओ" to "dikhao",
        "चलाओ" to "chalao", "जाओ" to "jao", "आओ" to "aao",
        "ढूँढो" to "dhundho", "ढूंढो" to "dhundho", "ढूँढ" to "dhundh",
        "खोजो" to "khojo", "खोज" to "khoj", "सर्च" to "search",
        "बढ़ाओ" to "badhao", "बढ़ा" to "badha", "घटाओ" to "ghatayo",
        "कम" to "kam", "ज़्यादा" to "zyada", "ज्यादा" to "zyada",
        "ऊपर" to "upar", "नीचे" to "neeche", "आगे" to "aage",
        "पीछे" to "peeche", "वापस" to "wapas", "रुको" to "ruko",
        "रुक" to "ruk", "रोको" to "roko", "लगाओ" to "lagao",
        "लगा" to "laga", "भेजो" to "bhejo", "भेज" to "bhej",
        "बोलो" to "bolo", "लिखो" to "likho", "पूछो" to "poochho",
        "पूछ" to "pooch", "बताओ" to "batao", "पढ़ो" to "padho",
        "जलाओ" to "jalao", "बुझाओ" to "bujhayo", "हटाओ" to "hatao",
        "मिटाओ" to "mitao", "कृपया" to "kripya", "ज़रा" to "zara",
        "जल्दी" to "jaldi", "अभी" to "abhi", "फिर" to "phir",
        "और" to "aur", "पर" to "par", "में" to "mein", "मे" to "me",
        "को" to "ko", "का" to "ka", "की" to "ki", "के" to "ke",
        "से" to "se", "कि" to "ki", "है" to "hai", "हूँ" to "hoon",
        "हूं" to "hoon", "मैं" to "main", "मुझे" to "mujhe",
        "मेरा" to "mera", "मेरी" to "meri", "ये" to "ye", "यह" to "yeh",
        "वो" to "wo", "इसे" to "ise", "इसेे" to "ise", "इसको" to "isko",
        "उसे" to "use", "उसको" to "usko", "क्या" to "kya",
        "कब" to "kab", "कैसे" to "kaise", "कौन" to "kaun",
        "कौनसा" to "kaunsa", "अगली" to "agli", "पिछली" to "pichli",
        "नया" to "naya", "नई" to "nayi", "पसंद" to "pasand",
        "लाइक" to "like", "फॉलो" to "follow", "फ़ॉलो" to "follow",
        "सब्सक्राइब" to "subscribe", "पोस्ट" to "post",
        "डिलीट" to "delete", "कैंसिल" to "cancel", "रद्द" to "cancel",
        "स्क्रॉल" to "scroll", "थोड़ा" to "thoda", "थोड़ा" to "thoda",
        "मोबाइल" to "mobile", "फ़ोन" to "phone", "फोन" to "phone",
        "स्क्रीन" to "screen", "लॉक" to "lock", "अनलॉक" to "unlock",
        "होम" to "home", "बैक" to "back", "रील" to "reel",
        "रील्स" to "reels", "शॉर्ट्स" to "shorts", "वीडियो" to "video",
        "फ़ोटो" to "photo", "फोटो" to "photo", "तस्वीर" to "tasveer",
        "स्क्रीनशॉट" to "screenshot", "नोटिफ़िकेशन" to "notification",
        "नोटिफिकेशन" to "notification", "मैसेज" to "message",
        "मेसेज" to "message", "कॉल" to "call", "गाना" to "gaana",
        "गाने" to "gaane", "चैट" to "chat", "स्टेटस" to "status",
        // Call control (v18): कॉल उठाओ → "call uthao", कॉल काटो → "call kaato".
        "उठाओ" to "uthao", "उठा" to "utha", "काटो" to "kaato",
        "काट" to "kaat", "रिजेक्ट" to "reject", "रिसीव" to "receive",
        "प्रोफ़ाइल" to "profile", "प्रोफाइल" to "profile",
        "कमेंट" to "comment", "कमेंट्स" to "comments",
        // --- device controls / time ---
        "वॉल्यूम" to "volume", "आवाज़" to "awaaz", "आवाज" to "awaaz",
        "ब्राइटनेस" to "brightness", "रोशनी" to "roshni",
        "टॉर्च" to "torch", "फ़्लैश" to "flash", "फ्लैश" to "flash",
        "फ़्लैशलाइट" to "flashlight", "फ्लैशलाइट" to "flashlight",
        "म्यूट" to "mute", "अलार्म" to "alarm", "टाइमर" to "timer",
        "बजे" to "baje", "सुबह" to "subah", "शाम" to "shaam",
        "रात" to "raat", "दोपहर" to "dopahar", "कल" to "kal",
        "आज" to "aaj", "मिनट" to "minute", "घंटा" to "ghanta",
        "घंटे" to "ghante", "सेकंड" to "second", "आधा" to "aadha",
        "पूरा" to "poora", "फुल" to "full", "ऑन" to "on", "ऑफ़" to "off",
        "ऑफ" to "off",
        // Hindi number words stay words (see class doc); the alarm/timer
        // patterns map them to digits where the context is unambiguous.
        "एक" to "ek", "तीन" to "teen", "चार" to "chaar",
        "पाँच" to "paanch", "पांच" to "paanch", "छह" to "chhe",
        "छः" to "chhe", "सात" to "saat", "आठ" to "aath", "नौ" to "nau",
        "दस" to "das", "ग्यारह" to "gyarah", "बारह" to "barah",
        "पंद्रह" to "pandrah", "बीस" to "bees", "तीस" to "tees",
        // --- app names (the user's phone) ---
        "इंस्टाग्राम" to "instagram", "इन्स्टाग्राम" to "instagram",
        "यूट्यूब" to "youtube", "व्हाट्सएप" to "whatsapp",
        "व्हाट्सऐप" to "whatsapp", "वाट्सएप" to "whatsapp",
        "टेलीग्राम" to "telegram", "फ़ेसबुक" to "facebook",
        "फेसबुक" to "facebook", "क्रोम" to "chrome",
        "जीमेल" to "gmail", "गैलरी" to "gallery",
        "कैमरा" to "camera", "सेटिंग्स" to "settings",
        "सेटिंग" to "settings", "नोट्स" to "notes", "नोट" to "notes",
        "म्यूज़िक" to "music", "म्यूजिक" to "music",
        "एल्बम्स" to "albums", "एल्बम" to "albums",
        "जेमिनी" to "gemini", "एयरटेल" to "airtel",
        "ब्राउज़र" to "browser", "ब्राउजर" to "browser",
        "कैलकुलेटर" to "calculator", "कैलेंडर" to "calendar",
        "कैपकट" to "capcut", "चैटजीपीटी" to "chatgpt",
        "क्लॉड" to "claude", "क्लाउड" to "claude",
        "घड़ी" to "clock", "क्लॉक" to "clock", "कंपास" to "compass",
        "कॉन्टैक्ट्स" to "contacts", "कांटेक्ट्स" to "contacts",
        "ईज़ीशेयर" to "easyshare", "फ़्लिपकार्ट" to "flipkart",
        "फ्लिपकार्ट" to "flipkart", "गूगल" to "google",
        "आईमैनेजर" to "imanager", "मैप्स" to "maps", "मैप" to "maps",
        "मीट" to "meet", "मूवीबॉक्स" to "moviebox",
        "म्यूज़" to "muse", "पिनटरेस्ट" to "pinterest",
        "रिकॉर्डर" to "recorder", "रेडनोट" to "rednote",
        "सेफ़्टी" to "safety", "स्नैपट्यूब" to "snaptube",
        "थीम्स" to "themes", "टिप्स" to "tips",
        "विवो" to "vivo", "वेदर" to "weather", "मौसम" to "weather",
        "फ़ाइल्स" to "files", "फाइल्स" to "files",
        "फ़ाइल" to "file", "फाइल" to "file", "मैनेजर" to "manager",
        "फ़ोटोज़" to "photos", "फोटोज" to "photos",
        "मैसेजेस" to "messages", "ऐप" to "app", "एप" to "app",
        "ऑरा" to "aura", "आइरिस" to "iris", "असिस्टेंट" to "assistant",
        "कुआइशोउ" to "kuaishou", "क्वाइशो" to "kuaishou",
        "इंस्टिंक्ट" to "instinct", "इक्वल" to "equal",
    )

    private val DEVANAGARI_DIGITS: Map<Char, Char> = mapOf(
        '०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9',
    )
}
