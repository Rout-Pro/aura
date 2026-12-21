package com.aura.aura_ui.voice.neural

/**
 * Iris v21 neural TTS core types: engine modes, speaking styles and the voice catalog.
 *
 * Pure Kotlin with no Android dependencies so routing, text processing and catalog rules can be
 * unit-tested on the JVM. Nothing here speaks by itself; the existing speakers
 * (`ElevenLabsSpeaker`, `PiperSpeaker`) consume these values. The phone's
 * system/device TTS voice is never an engine (v35 rule).
 * - [SpeakingStyle] parameters are passed to the engines as-is (ElevenLabs `voice_settings`,
 *   Piper speaking-rate multiplier, inter-sentence pause scaling).
 * - [NeuralVoiceIdentity.online] is an ElevenLabs voice id, [NeuralVoiceIdentity.offline] is a
 *   `LocalVoices` Piper voice id. Either may be null when that side genuinely has no matching
 *   voice; the catalog never invents a voice that does not exist.
 */

/** Which engine family the user allows Iris to speak with. */
enum class TtsEngineMode(val label: String, val blurb: String) {
    AUTO(
        "Auto",
        "Uses the most natural voice available: online neural voice first, then the " +
            "downloaded offline voice. If neither can speak, Sora stays silent — " +
            "the device voice is never used.",
    ),
    ONLINE(
        "Online",
        "Always uses the online neural voice. Needs internet and your ElevenLabs key; " +
            "if it cannot speak, Sora stays silent instead of switching voices.",
    ),
    OFFLINE(
        "Offline",
        "Always uses the downloaded on-device voice. Works without internet and never " +
            "sends text to a server.",
    ),
}

/** A concrete speech engine a route can contain, in fallback order. */
enum class TtsEngineId(val label: String) {
    ELEVENLABS("ElevenLabs (online neural)"),
    PIPER("Piper (offline neural)"),
    // No SYSTEM entry on purpose (v35): Iris must never speak in the
    // phone/device system TTS voice, so routing cannot even name it.
}

/** ElevenLabs `voice_settings` values, ready to put into the request body. */
data class ElevenLabsVoiceSettings(
    val stability: Double,
    val similarityBoost: Double,
    val style: Double,
)

/**
 * How Iris should sound. Every value is a real engine parameter, not a label:
 * - [elevenLabsStability] / [elevenLabsStyle] / [elevenLabsSimilarityBoost] go into the
 *   ElevenLabs `voice_settings` object (each 0.0–1.0, as the API expects).
 * - [piperSpeedFactor] multiplies the user's speed slider before it reaches Piper
 *   (PiperSpeaker coerces the final rate to 0.5–2.0).
 * - [pauseFactor] multiplies the base pause after each sentence
 *   (see `SpeechTextProcessor` pause hints) so calmer styles breathe more.
 */
enum class SpeakingStyle(
    val label: String,
    val description: String,
    val elevenLabsStability: Double,
    val elevenLabsStyle: Double,
    val elevenLabsSimilarityBoost: Double,
    val piperSpeedFactor: Float,
    val pauseFactor: Float,
) {
    NEUTRAL(
        "Neutral", "Balanced everyday voice with no added expression.",
        elevenLabsStability = 0.50, elevenLabsStyle = 0.00, elevenLabsSimilarityBoost = 0.75,
        piperSpeedFactor = 1.00f, pauseFactor = 1.00f,
    ),
    FRIENDLY(
        "Friendly", "Warm and upbeat, like a helpful companion.",
        elevenLabsStability = 0.40, elevenLabsStyle = 0.35, elevenLabsSimilarityBoost = 0.75,
        piperSpeedFactor = 1.02f, pauseFactor = 0.90f,
    ),
    CALM(
        "Calm", "Slow, steady and relaxed, with longer pauses.",
        elevenLabsStability = 0.65, elevenLabsStyle = 0.10, elevenLabsSimilarityBoost = 0.80,
        piperSpeedFactor = 0.92f, pauseFactor = 1.30f,
    ),
    PROFESSIONAL(
        "Professional", "Clear and composed, suited to work updates and summaries.",
        elevenLabsStability = 0.60, elevenLabsStyle = 0.05, elevenLabsSimilarityBoost = 0.85,
        piperSpeedFactor = 0.98f, pauseFactor = 1.10f,
    ),
    ENTHUSIASTIC(
        "Enthusiastic", "Energetic and expressive, with a quicker pace.",
        elevenLabsStability = 0.30, elevenLabsStyle = 0.55, elevenLabsSimilarityBoost = 0.70,
        piperSpeedFactor = 1.08f, pauseFactor = 0.80f,
    ),
    GENTLE(
        "Gentle", "Soft and unhurried, for reminders and quiet moments.",
        elevenLabsStability = 0.70, elevenLabsStyle = 0.15, elevenLabsSimilarityBoost = 0.80,
        piperSpeedFactor = 0.90f, pauseFactor = 1.40f,
    ),
    CONVERSATIONAL(
        "Conversational", "Natural back-and-forth chat rhythm.",
        elevenLabsStability = 0.35, elevenLabsStyle = 0.30, elevenLabsSimilarityBoost = 0.75,
        piperSpeedFactor = 1.00f, pauseFactor = 0.85f,
    ),
    STORYTELLING(
        "Storytelling", "Expressive narration with dramatic pauses.",
        elevenLabsStability = 0.45, elevenLabsStyle = 0.45, elevenLabsSimilarityBoost = 0.80,
        piperSpeedFactor = 0.95f, pauseFactor = 1.25f,
    ),
    ;

    fun elevenLabsVoiceSettings(): ElevenLabsVoiceSettings = ElevenLabsVoiceSettings(
        stability = elevenLabsStability,
        similarityBoost = elevenLabsSimilarityBoost,
        style = elevenLabsStyle,
    )

    /** Final Piper rate for a user speed slider value, clamped to what PiperSpeaker accepts. */
    fun piperSpeed(userSpeed: Float): Float =
        (userSpeed * piperSpeedFactor).coerceIn(0.5f, 2.0f)

    /** A base pause from `SpeechTextProcessor`, scaled by this style. */
    fun scaledPauseMs(basePauseMs: Int): Long =
        (basePauseMs * pauseFactor).toLong().coerceAtLeast(0L)
}

/** Shelf a voice sits on in the picker. Every category has at least one real catalog entry. */
enum class VoiceCategory(val label: String) {
    NATURAL_FEMALE("Natural Female"),
    NATURAL_MALE("Natural Male"),
    CALM("Calm"),
    PROFESSIONAL("Professional"),
    FRIENDLY("Friendly"),
    INDIAN_ENGLISH("Indian English"),
    HINDI("Hindi"),
    MULTILINGUAL("Multilingual"),
}

/**
 * One selectable voice persona. The same persona can be backed by an online ElevenLabs voice,
 * an offline Piper voice, or both; routing picks whichever side the current mode allows.
 *
 * @property online ElevenLabs voice id, or null if this persona has no online voice.
 * @property offline `LocalVoices` Piper voice id, or null if no offline model matches.
 * @property language BCP-47 tag the persona is meant for ("en-US", "hi-IN", "multi").
 * @property qualityNote Honest expectation-setting shown in the picker. No entry claims to be
 *   indistinguishable from a human; online is the most natural, offline is clear but synthetic.
 */
data class NeuralVoiceIdentity(
    val id: String,
    val displayName: String,
    val category: VoiceCategory,
    val language: String,
    val accent: String,
    val description: String,
    val modelInfo: String,
    val online: String?,
    val offline: String?,
    val qualityNote: String,
    val sampleText: String,
    /** Real playback shaping: multiplies speaking rate on every engine. */
    val speedFactor: Float = 1.0f,
    /** Kept for catalog compatibility; neural voices keep their own pitch. */
    val pitchFactor: Float = 1.0f,
    /** Style applied when this preset is selected (user can change it after). */
    val preferredStyle: SpeakingStyle? = null,
) {
    val hasOnline: Boolean get() = !online.isNullOrBlank()
    val hasOffline: Boolean get() = !offline.isNullOrBlank()

    /** Primary language subtag ("en", "hi", "multi") used by routing language checks. */
    val primaryLanguage: String get() = language.substringBefore('-').lowercase()
}

/**
 * The voice catalog. Online ids are the existing ElevenLabs presets from `ElevenLabsSpeaker`
 * (Rachel/Bella/Elli/Domi/Adam/Antoni/Josh/Sam, model `eleven_multilingual_v2`); offline ids are
 * the existing `LocalVoices` Piper voices (Lessac/Amy/Ryan/Joe/Cori/Alan plus the Hindi
 * Priyamvada/Rohan). Where one Piper model backs two personas, the personas differ by
 * [SpeakingStyle] parameters, not by a different recording — [NeuralVoiceIdentity.modelInfo]
 * says so instead of pretending otherwise.
 */
object NeuralVoiceCatalog {

    const val DEFAULT_ID = "pyari-female"

    private const val ONLINE_MODEL = "ElevenLabs eleven_multilingual_v2 (online)"
    private const val ONLINE_NOTE =
        "Online voice is the most natural option here and handles Hindi, Hinglish and English; " +
            "the offline voice is clear but noticeably synthetic. Neither is a human recording."

    val all: List<NeuralVoiceIdentity> = listOf(
        NeuralVoiceIdentity(
            id = "pyari-female",
            displayName = "Pyari Female",
            category = VoiceCategory.NATURAL_FEMALE,
            language = "hi-IN",
            accent = "Warm Indian female",
            description = "The sweetest, warmest female voice — soft, caring and meethi, " +
                "for Hindi, Hinglish and English conversation. This is the recommended " +
                "default voice.",
            modelInfo = "$ONLINE_MODEL (Bella, soft warm female) · Piper " +
                "hi_IN-priyamvada-medium (offline Hindi female). Gemini Live uses Sulafat, " +
                "the warmest Live female voice.",
            online = "EXAVITQu4vr4xnSDxMaL", // Bella — soft, warm female
            offline = "hi-IN-PriyamvadaNeural", // Priyamvada — Hindi female
            qualityNote = "Online is the sweetest and most natural option here; offline " +
                "Priyamvada is a clear Hindi female voice but noticeably synthetic. " +
                "Neither is a human recording, and no other assistant's voice is copied.",
            sampleText = "Namaste Boss, main Sora hoon. Aapki pyaari awaaz mein, " +
                "aaj main aapke liye kya karoon?",
        ),
        // v23: R2 Gaming Companion default voice. Same real engines as
        // Pyari Female (Bella online / Priyamvada offline), shaped softer
        // and a touch brighter; modelInfo says so instead of pretending a
        // different recording exists.
        NeuralVoiceIdentity(
            id = "lovely-sweet",
            displayName = "Lovely Sweet",
            category = VoiceCategory.NATURAL_FEMALE,
            language = "hi-IN",
            accent = "Soft, warm, lovely female",
            description = "R2 Gaming Companion ki default awaaz — naram, meethi aur " +
                "pyaari, squad voice chat ke liye. Sexy Style iska doosra rang hai.",
            modelInfo = "$ONLINE_MODEL (Bella, soft warm female) · Piper " +
                "hi_IN-priyamvada-medium (offline Hindi female), softer pace",
            online = "EXAVITQu4vr4xnSDxMaL", // Bella — soft, warm female
            offline = "hi-IN-PriyamvadaNeural", // Priyamvada — Hindi female
            qualityNote = ONLINE_NOTE,
            sampleText = "Suno na, main Sora hoon. Chalo saath mein jeette hain!",
            speedFactor = 0.97f, pitchFactor = 1.06f,
            preferredStyle = SpeakingStyle.GENTLE,
        ),
        NeuralVoiceIdentity(
            id = "cute-female",
            displayName = "Cute Voice",
            category = VoiceCategory.NATURAL_FEMALE,
            language = "hi-IN",
            accent = "Sweet, light and bright female",
            description = "Meethi, halki aur pyaari awaaz — cute andaaz mein baat karti hai. " +
                "Ruby mode ke saath khaas jachti hai.",
            modelInfo = "$ONLINE_MODEL (Elli, bright female) · Piper " +
                "hi_IN-priyamvada-medium (offline Hindi female), brighter pace",
            online = "MF3mGyEYCl7XYWbV9V6O", // Elli
            offline = "hi-IN-PriyamvadaNeural",
            qualityNote = ONLINE_NOTE,
            sampleText = "Namaste Boss! Main Sora hoon, aapki cute si dost. " +
                "Batao na, aaj kya karna hai?",
            speedFactor = 1.05f, pitchFactor = 1.15f,
            preferredStyle = SpeakingStyle.FRIENDLY,
        ),
        NeuralVoiceIdentity(
            id = "hot-female",
            displayName = "Hot Voice",
            category = VoiceCategory.NATURAL_FEMALE,
            language = "hi-IN",
            accent = "Warm, confident adult female",
            description = "Garam aur aatm-vishwaas bhari vayask female awaaz — bold, " +
                "smooth andaaz, baatein hamesha swaad aur seema ke andar. " +
                "Ruby mode ke saath sujhaav hai.",
            modelInfo = "$ONLINE_MODEL (Bella, warm female) · Piper " +
                "hi_IN-priyamvada-medium (offline Hindi female), confident pace",
            online = "EXAVITQu4vr4xnSDxMaL", // Bella
            offline = "hi-IN-PriyamvadaNeural",
            qualityNote = ONLINE_NOTE,
            sampleText = "Hello Boss. Main Sora hoon. Aaj ka plan mere paas ready hai, " +
                "bas aapka ishara chahiye.",
            speedFactor = 0.98f, pitchFactor = 0.95f,
            preferredStyle = SpeakingStyle.CONVERSATIONAL,
        ),
        NeuralVoiceIdentity(
            id = "sexy-female",
            displayName = "Sexy Voice",
            category = VoiceCategory.NATURAL_FEMALE,
            language = "hi-IN",
            accent = "Soft, deep and slow adult female",
            description = "Naram, gehri aur dheemi vayask female awaaz — shaant, " +
                "aakarshak andaaz, koi ashleel baat nahi, sirf awaaz ka rang. " +
                "Ruby mode ke saath sujhaav hai.",
            modelInfo = "$ONLINE_MODEL (Rachel, calm female) · Piper " +
                "hi_IN-priyamvada-medium (offline Hindi female), slow soft pace",
            online = "21m00Tcm4TlvDq8ikWAM", // Rachel
            offline = "hi-IN-PriyamvadaNeural",
            qualityNote = ONLINE_NOTE,
            sampleText = "Namaste Boss... main Sora hoon. Dheere se bataiye, " +
                "aaj main aapke liye kya karoon?",
            speedFactor = 0.88f, pitchFactor = 0.85f,
            preferredStyle = SpeakingStyle.GENTLE,
        ),
        NeuralVoiceIdentity(
            id = "deep-male",
            displayName = "Deep Voice",
            category = VoiceCategory.NATURAL_MALE,
            language = "en-GB",
            accent = "Deep, heavy male",
            description = "Gehri, bhaari male awaaz — mazboot aur shaant andaaz.",
            modelInfo = "$ONLINE_MODEL (Adam, deep male) · Piper " +
                "en_GB-alan-medium (offline), slower heavy pace",
            online = "pNInz6obpgDQGcFmaJgB", // Adam
            offline = "en-GB-RyanNeural", // Alan
            qualityNote = ONLINE_NOTE,
            sampleText = "Hello Boss. I am Sora. Tell me what needs to be done, " +
                "and consider it handled.",
            speedFactor = 0.92f, pitchFactor = 0.75f,
            preferredStyle = SpeakingStyle.PROFESSIONAL,
        ),
        NeuralVoiceIdentity(
            id = "ultra-deep-villain",
            displayName = "Ultra Deep Villain Voice",
            category = VoiceCategory.NATURAL_MALE,
            language = "en-GB",
            accent = "Ultra deep villain-style male",
            description = "Sabse gehri, bhaari villain jaisi awaaz — dheemi, " +
                "dramatic aur asar-daar. Dark persona ke saath khaas sujhaav hai.",
            modelInfo = "$ONLINE_MODEL (Adam, deep male) · Piper " +
                "en_GB-alan-medium (offline), slowest heavy pace",
            online = "pNInz6obpgDQGcFmaJgB", // Adam
            offline = "en-GB-RyanNeural", // Alan
            qualityNote = ONLINE_NOTE,
            sampleText = "Boss... main Sora hoon. Jo kaam aap doge, woh hokar rahega. " +
                "Bas hukum kijiye.",
            speedFactor = 0.82f, pitchFactor = 0.60f,
            preferredStyle = SpeakingStyle.STORYTELLING,
        ),
        NeuralVoiceIdentity(
            id = "iris-natural-female",
            displayName = "Sora Natural",
            category = VoiceCategory.NATURAL_FEMALE,
            language = "en-US",
            accent = "American",
            description = "Bright, natural female voice for everyday conversation.",
            modelInfo = "$ONLINE_MODEL · Piper en_US-lessac-medium (offline)",
            online = "MF3mGyEYCl7XYWbV9V6O", // Elli
            offline = "en-US-AriaNeural", // Lessac
            qualityNote = ONLINE_NOTE,
            sampleText = "Hi, I'm Sora. Tell me what you need and I'll take care of it.",
        ),
        NeuralVoiceIdentity(
            id = "iris-natural-male",
            displayName = "Arjun Natural",
            category = VoiceCategory.NATURAL_MALE,
            language = "en-US",
            accent = "American",
            description = "Young, natural male voice for everyday conversation.",
            modelInfo = "$ONLINE_MODEL · Piper en_US-ryan-medium (offline)",
            online = "TxGEqnHWrfWFTfGW9XjX", // Josh
            offline = "en-US-GuyNeural", // Ryan
            qualityNote = ONLINE_NOTE,
            sampleText = "Hi, I'm Sora. Tell me what you need and I'll take care of it.",
        ),
        NeuralVoiceIdentity(
            id = "iris-calm-female",
            displayName = "Sora Calm",
            category = VoiceCategory.CALM,
            language = "en-US",
            accent = "American",
            description = "Calm, steady female voice for reminders and reading aloud.",
            modelInfo = "$ONLINE_MODEL · Piper en_US-amy-medium (offline)",
            online = "21m00Tcm4TlvDq8ikWAM", // Rachel
            offline = "en-US-JennyNeural", // Amy
            qualityNote = ONLINE_NOTE,
            sampleText = "Take your time. I'll walk you through it, one step at a time.",
        ),
        NeuralVoiceIdentity(
            id = "iris-calm-male",
            displayName = "Arjun Calm",
            category = VoiceCategory.CALM,
            language = "en-US",
            accent = "American",
            description = "Relaxed male voice with an unhurried pace.",
            modelInfo = "$ONLINE_MODEL · Piper en_US-joe-medium (offline)",
            online = "yoZ06aMxZJJ28mfd3POQ", // Sam
            offline = "en-US-ChristopherNeural", // Joe
            qualityNote = ONLINE_NOTE,
            sampleText = "No rush at all. Here's what your day looks like.",
        ),
        NeuralVoiceIdentity(
            id = "iris-professional-female",
            displayName = "Sora Professional",
            category = VoiceCategory.PROFESSIONAL,
            language = "en-GB",
            accent = "British",
            description = "Strong, composed female voice for work updates and summaries.",
            modelInfo = "$ONLINE_MODEL · Piper en_GB-cori-medium (offline)",
            online = "AZnzlk1XvdvUeBnXmlld", // Domi
            offline = "en-GB-SoniaNeural", // Cori
            qualityNote = ONLINE_NOTE,
            sampleText = "Here is your summary. Three tasks are complete and one needs your review.",
        ),
        NeuralVoiceIdentity(
            id = "iris-professional-male",
            displayName = "Arjun Professional",
            category = VoiceCategory.PROFESSIONAL,
            language = "en-GB",
            accent = "British",
            description = "Deep, composed male voice for briefings and reports.",
            modelInfo = "$ONLINE_MODEL · Piper en_GB-alan-medium (offline)",
            online = "pNInz6obpgDQGcFmaJgB", // Adam
            offline = "en-GB-RyanNeural", // Alan
            qualityNote = ONLINE_NOTE,
            sampleText = "Here is your summary. Three tasks are complete and one needs your review.",
        ),
        NeuralVoiceIdentity(
            id = "iris-friendly-female",
            displayName = "Sora Friendly",
            category = VoiceCategory.FRIENDLY,
            language = "en-US",
            accent = "American",
            description = "Soft, warm female voice for casual chat.",
            modelInfo = "$ONLINE_MODEL · Piper en_US-lessac-medium (offline, same model as " +
                "Sora Natural, warmer style settings)",
            online = "EXAVITQu4vr4xnSDxMaL", // Bella
            offline = "en-US-AriaNeural", // Lessac
            qualityNote = ONLINE_NOTE,
            sampleText = "Hey! Good to see you. What shall we do first?",
        ),
        NeuralVoiceIdentity(
            id = "iris-friendly-male",
            displayName = "Arjun Friendly",
            category = VoiceCategory.FRIENDLY,
            language = "en-US",
            accent = "American",
            description = "Warm male voice for casual chat.",
            modelInfo = "$ONLINE_MODEL · Piper en_US-joe-medium (offline, same model as " +
                "Arjun Calm, warmer style settings)",
            online = "ErXwobaYiN019PkySvjV", // Antoni
            offline = "en-US-ChristopherNeural", // Joe
            qualityNote = ONLINE_NOTE,
            sampleText = "Hey! Good to see you. What shall we do first?",
        ),
        NeuralVoiceIdentity(
            id = "iris-indian-english",
            displayName = "Sora Indian English",
            category = VoiceCategory.INDIAN_ENGLISH,
            language = "en-IN",
            accent = "Indian English (online)",
            description = "English voice tuned for Indian names, places and Hinglish words.",
            modelInfo = "$ONLINE_MODEL · no dedicated Indian English Piper model is bundled yet",
            online = "21m00Tcm4TlvDq8ikWAM", // Rachel (multilingual model)
            offline = null,
            qualityNote = "Online only for now: the multilingual model pronounces Indian names " +
                "and Hinglish words well, but the accent is not a native Indian English " +
                "recording. Offline, Sora falls back according to your voice mode.",
            sampleText = "Boss, kal subah nau baje ki meeting set kar di hai. Kuch aur chahiye?",
        ),
        NeuralVoiceIdentity(
            id = "iris-hindi-female",
            displayName = "Sora Hindi",
            category = VoiceCategory.HINDI,
            language = "hi-IN",
            accent = "Indian Hindi",
            description = "Female Hindi voice for Devanagari and Hinglish conversation.",
            modelInfo = "$ONLINE_MODEL · Piper hi_IN-priyamvada-medium (offline)",
            online = "21m00Tcm4TlvDq8ikWAM", // Rachel (multilingual model speaks Hindi)
            offline = "hi-IN-PriyamvadaNeural", // Priyamvada
            qualityNote = ONLINE_NOTE,
            sampleText = "नमस्ते बॉस, मैं आइरिस हूँ। बताइए, आज मैं आपके लिए क्या कर सकती हूँ?",
        ),
        NeuralVoiceIdentity(
            id = "iris-hindi-male",
            displayName = "Arjun Hindi",
            category = VoiceCategory.HINDI,
            language = "hi-IN",
            accent = "Indian Hindi",
            description = "Male Hindi voice for Devanagari and Hinglish conversation.",
            modelInfo = "$ONLINE_MODEL · Piper hi_IN-rohan-medium (offline)",
            online = "pNInz6obpgDQGcFmaJgB", // Adam (multilingual model speaks Hindi)
            offline = "hi-IN-RohanNeural", // Rohan
            qualityNote = ONLINE_NOTE,
            sampleText = "नमस्ते बॉस, मैं आइरिस हूँ। बताइए, आज मैं आपके लिए क्या कर सकता हूँ?",
        ),
        NeuralVoiceIdentity(
            id = "iris-multilingual",
            displayName = "Sora Multilingual",
            category = VoiceCategory.MULTILINGUAL,
            language = "multi",
            accent = "Multilingual (online)",
            description = "One voice that follows you across Hindi, Hinglish and English.",
            modelInfo = "$ONLINE_MODEL · offline voices are single-language, so this persona " +
                "has no offline model of its own",
            online = "MF3mGyEYCl7XYWbV9V6O", // Elli
            offline = null,
            qualityNote = "Online only. Language coverage depends on the provider's " +
                "multilingual model; Hindi and English are well supported, other languages " +
                "may sound accented. It is not a native speaker of every language.",
            sampleText = "Namaste Boss, aaj ka plan ready hai. Shall we start?",
        ),
    )

    fun byId(id: String?): NeuralVoiceIdentity =
        all.firstOrNull { it.id == id } ?: all.first { it.id == DEFAULT_ID }

    fun byCategory(category: VoiceCategory): List<NeuralVoiceIdentity> =
        all.filter { it.category == category }

    /** Identities whose offline Piper voice is [offlineVoiceId] (a `LocalVoices` id). */
    fun byOfflineVoiceId(offlineVoiceId: String): List<NeuralVoiceIdentity> =
        all.filter { it.offline == offlineVoiceId }

    /** Identities whose online ElevenLabs voice is [onlineVoiceId]. */
    fun byOnlineVoiceId(onlineVoiceId: String): List<NeuralVoiceIdentity> =
        all.filter { it.online == onlineVoiceId }
}
