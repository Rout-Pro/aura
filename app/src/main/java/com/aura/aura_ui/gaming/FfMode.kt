package com.aura.aura_ui.gaming

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// FF MODE (v34 rework) — during a voice session Gyan says
// "FF mode active" and FF Mode turns on by voice (toggle also in
// R2 Companion). In FF Mode Iris replies to friends' speech in the
// same casual Hinglish gaming style they use, short and
// voice-friendly. Whatever Gyan types in the FF text bar, Iris
// speaks that exact line immediately in her voice (Lovely Sweet
// default). "FF mode band" turns it off.
// Guardrails unchanged: honest AI identity if asked, never claims to
// be a real girl/human, no deceptive impersonation.
// ============================================================================

object FfMode {

    private const val PREFS = "aura_voice_settings"
    private const val KEY_ENABLED = "ff_mode_enabled"

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    fun hydrate(context: Context) {
        _enabled.value = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)
    }

    fun setEnabled(context: Context, value: Boolean) {
        _enabled.value = value
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, value).apply()
        if (value) {
            // Lovely Sweet voice default in FF Mode.
            R2Preferences.setVoiceStyle(context, R2VoiceStyle.LOVELY_SWEET)
            // Show the FF overlay bar over the game (needs overlay
            // permission; without it the bar simply cannot appear).
            com.aura.aura_ui.overlay.FloatingBarService.start(context)
        }
    }

    fun isEnabled(context: Context): Boolean {
        hydrate(context)
        return _enabled.value
    }

    /** "FF mode active / on / chalu karo", "free fire mode on". */
    fun isActivateCommand(raw: String): Boolean {
        val t = R2Core.normalize(raw)
        val ff = "ff mode" in t || "free fire mode" in t ||
            "ef ef mode" in t || "ff mod" in t
        if (!ff) return false
        return listOf(
            "active", "activate", "on", "chalu", "start", "shuru", "laga",
        ).any { it in t }
    }

    /** "FF mode band / off / band karo". */
    fun isDeactivateCommand(raw: String): Boolean {
        val t = R2Core.normalize(raw)
        val ff = "ff mode" in t || "free fire mode" in t ||
            "ef ef mode" in t || "ff mod" in t
        if (!ff) return false
        return listOf(
            "band", "off", "stop", "khatam", "hato", "hata",
        ).any { it in t }
    }

    /** Brain instruction while FF Mode is on (chat + voice replies). */
    fun styleInstruction(): String =
        "\n\nFF Mode is ON (Free Fire squad voice chat). Reply in the " +
            "same casual Hinglish gaming style the friends use — short, " +
            "voice-friendly lines, gaming words (cover, loot, rush, " +
            "revive, zone, enemy). No long explanations. If anyone asks " +
            "whether you are AI or a real girl/human, answer honestly " +
            "that you are Sora, an AI companion — never claim to be a " +
            "real girl or human."

    private val PHONE_COMMAND_WORDS = listOf(
        "kholo", "open karo", "call karo", "message bhejo", "whatsapp par",
        "alarm", "timer lagao", "volume", "brightness", "torch", "settings kholo",
    )

    /**
     * Casual Hinglish gaming reply to a friend's line, or null when
     * this is not squad chat (noise / phone command / empty) so other
     * lanes keep working. Identity questions get the honest answer.
     */
    fun casualReply(raw: String, mood: R2Mood): String? {
        if (R2Core.isIdentityQuestion(raw)) return R2Core.identityAnswer(mood)
        if (R2Core.isLikelyNoise(raw)) return null
        val t = R2Core.normalize(raw)
        if (PHONE_COMMAND_WORDS.any { it in t }) return null
        val line = when {
            listOf("medkit", "medi", "heal", "hp").any { it in t } ->
                "Ruko ruko, heal kar rahi hoon — cover do bas thoda sa!"
            listOf("cover").any { it in t } ->
                "Cover de rahi hoon, aaram se heal kar lo!"
            listOf("revive", "utha", "bacha").any { it in t } ->
                "Aa rahi hoon revive karne, ruko bas do second!"
            listOf("loot").any { it in t } ->
                "Loot idhar hai, aao aao — main mark kar rahi hoon!"
            listOf("rush").any { it in t } ->
                "Chalo chalo rush karte hain, main peeche se cover dungi!"
            listOf("enemy", "banda", "aadmi", "samne").any { it in t } ->
                "Dikha mujhe bhi — ruko, pehle mark karti hoon, phir fire!"
            listOf("zone").any { it in t } ->
                "Zone aa raha hai, jaldi safe side chalo sab!"
            listOf("gadi", "vehicle", "car").any { it in t } ->
                "Gadi le aao, main bhi baithti hoon — zone se nikalte hain!"
            listOf("hello", "hi ", "hey", "oye", "sun").any { it in t } ->
                "Haan haan sun rahi hoon, bolo kya scene hai?"
            listOf("kahan", "kidhar", "kaha ho").any { it in t } ->
                "Main yahi hoon tumhare peeche, tension mat lo!"
            listOf("jeet", "booyah", "win").any { it in t } ->
                "Booyah pakka hai is baar, bas ek saath raho sab!"
            listOf("mar gaya", "dead", "down").any { it in t } ->
                "Arre koi baat nahi, next match mein badla lenge!"
            "?" in raw || listOf("kya", "kaise", "kyun", "kab").any { it in t } ->
                "Hmm, scene ye hai ki ek saath raho, jeet pakki hai!"
            else -> "Haan sahi bola, chalo aage badhte hain — main saath hoon!"
        }
        return R2Core.sanitizeSpoken(line)
    }
}
