package com.aura.aura_ui.agent.features

import android.content.Context
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.agent.memory.MemoryPrefs
import com.aura.aura_ui.ambient.AmbientStore
import com.aura.aura_ui.data.preferences.EdgeLightPrefs
import com.aura.aura_ui.data.preferences.ThemeManager
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.intelligence.IntelligenceStore
import com.aura.aura_ui.mcp.bridge.TavilyKeyStore
import com.aura.aura_ui.presentation.permissions.PermissionGrantState
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.services.AgentStatusRegistry
import com.aura.aura_ui.services.AuraStatus
import com.aura.aura_ui.services.VoiceStatusRegistry
import com.aura.aura_ui.services.WakeWordListeningService
import com.aura.aura_ui.sms.SmsConfig
import com.aura.aura_ui.voice.ElevenLabsSettings

// ============================================================================
// FEATURE COMMANDS (v12) — deterministic answers/actions for feature
// questions, on the same fast path as natural commands (voice task lane and
// typed chat both reach NaturalCommandExecutor.tryHandle). The list and
// explanations come only from AuraFeatureCatalog; enabling flips a real
// setting or opens the exact Android settings page — never a fake "on".
//
// v15 honesty pass: NOT CONFIGURED is a LIVE check (Telegram token/chat,
// Tavily key, ElevenLabs key), INFO_ONLY answers carry the real current
// state, wake word really starts its service, and a settings page is only
// claimed open when the launcher says it opened.
// ============================================================================

object FeatureCommands {

    private const val PREFS = "aura_feature_commands"
    private const val KEY_LAST_FEATURE = "last_feature_id"
    private const val KEY_PENDING_FEATURE = "pending_feature_id"
    private const val KEY_PENDING_AT = "pending_at_ms"

    /** Reply when [goal] is a feature question/command, else null (agent's job). */
    fun tryHandle(context: Context, goal: String): String? {
        val app = context.applicationContext
        // v18 persona switches first ("Butler mode on karo", "Dark persona
        // on karo") — including the dark-theme collision, which must never
        // be claimed as a persona or a theme change.
        com.aura.aura_ui.presence.persona.PersonaVoiceCommands.tryHandle(app, goal)
            ?.let { return it }
        // v34: "naughty suna do" plays his assigned slot audio.
        if (com.aura.aura_ui.voice.NaughtySoundSlots.isNaughtyCommand(goal)) {
            status("Playing naughty sound")
            return com.aura.aura_ui.voice.NaughtySoundSlots.handleCommand()
        }
        // v29: "API key kahan daalu" / "api keys kholo" opens the hub.
        if (isApiKeysCommand(goal)) {
            status("Opening API Keys")
            val opened = runCatching {
                app.startActivity(
                    android.content.Intent(app, com.aura.aura_ui.MainActivity::class.java)
                        .addFlags(
                            android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                                android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP,
                        )
                        .putExtra("shortcut", "api_keys"),
                )
                true
            }.getOrDefault(false)
            return if (opened) {
                "API Keys khol diya, Boss — jo provider chahiye uspar tap karo, " +
                    "key daalne ki jagah wahi khulegi. Key kabhi chat mein mat bhejna."
            } else {
                "Boss, API Keys yahan hai: Settings → API Keys. Wahan har provider " +
                    "par tap karke key daal sakte ho."
            }
        }
        return when (val query = FeatureQueryParser.parse(goal)) {
            FeatureQuery.None -> null
            FeatureQuery.ListAll -> {
                // A list names no single feature: clear the remembered
                // one so a following "wo active karo" asks which feature
                // instead of switching on a stale one from long ago.
                prefs(app).edit().remove(KEY_LAST_FEATURE).apply()
                status("Listing Sora features")
                AuraFeatureCatalog.spokenList(liveConfiguredIds(app))
            }
            is FeatureQuery.Explain -> {
                rememberLast(app, query.feature.id)
                status("Explaining ${query.feature.name}")
                explainWithLiveState(app, query.feature)
            }
            is FeatureQuery.DeclinedEnable -> {
                query.feature?.let { rememberLast(app, it.id) }
                status("Not turning it on, as asked")
                val name = query.feature?.name ?: "Use"
                "Theek hai Boss, $name on nahi karungi."
            }
            is FeatureQuery.Enable -> {
                val feature = query.feature
                    ?: lastFeature(app)?.let { AuraFeatureCatalog.byId(it) }
                    ?: return "Kaunsa feature on karoon? Naam bolo — jaise \"Edge Light on kar do\"."
                rememberLast(app, feature.id)
                enable(app, feature)
            }
        }
    }

    // ── Live configuration checks ────────────────────────────────────────

    /** Telegram token + chat id saved (toggle may still be off). */
    private fun telegramSaved(context: Context): Boolean = runCatching {
        SmsConfig.init(context)
        SmsConfig.telegramBotToken.isNotBlank() && SmsConfig.telegramChatId.isNotBlank()
    }.getOrDefault(false)

    /** Live configured check for catalog NOT_CONFIGURED features; null = not one. */
    private fun liveConfigured(context: Context, feature: AuraFeature): Boolean? =
        when (feature.id) {
            "telegram" -> telegramSaved(context)
            "web_research" -> runCatching {
                TavilyKeyStore(context).isConfigured()
            }.getOrDefault(false)
            "elevenlabs" -> runCatching {
                ElevenLabsSettings.hasKey(context)
            }.getOrDefault(false)
            else -> null
        }

    /** Ids that may honestly be listed as ready right now. */
    private fun liveConfiguredIds(context: Context): Set<String> =
        AuraFeatureCatalog.all
            .filter { it.enable == FeatureEnable.NOT_CONFIGURED }
            .filter { feature ->
                when (feature.id) {
                    // Saved but toggle off is not "ready" yet.
                    "telegram" -> runCatching {
                        SmsConfig.init(context)
                        SmsConfig.telegramCommandsConfigured()
                    }.getOrDefault(false)
                    "elevenlabs" -> runCatching {
                        ElevenLabsSettings.isActive(context)
                    }.getOrDefault(false)
                    else -> liveConfigured(context, feature) == true
                }
            }
            .map { it.id }
            .toSet()

    private fun explainWithLiveState(context: Context, feature: AuraFeature): String {
        val base = AuraFeatureCatalog.explain(feature, liveConfigured(context, feature))
        val state = liveStateLine(context, feature) ?: return base
        return "$base $state"
    }

    /** The real current state, for features where a store can answer. */
    private fun liveStateLine(context: Context, feature: AuraFeature): String? =
        runCatching {
            when (feature.id) {
                "professional_mode", "ruby_mode", "butler_mode", "dark_persona",
                "dost_mode", "identity" -> {
                    val mode = com.aura.aura_ui.presence.persona.PersonaCatalog
                        .displayName(VoicePreferences.personaStyle(context))
                    "Abhi $mode chal raha hai, voice ${VoicePreferences.profile(context).displayLabel}, " +
                        "language ${VoicePreferences.language(context).label}."
                }
                "edge_light" -> {
                    EdgeLightPrefs.hydrate(context)
                    if (EdgeLightPrefs.settings.value.enabled) {
                        "Abhi Edge Light ON hai."
                    } else {
                        "Abhi Edge Light OFF hai."
                    }
                }
                "hands_free" ->
                    if (VoicePreferences.continuousMode(context)) {
                        "Abhi Hands-free ON hai."
                    } else {
                        "Abhi Hands-free OFF hai."
                    }
                "wake_word" -> {
                    ThemeManager.initialize(context)
                    val mic = PermissionRegistry.byId("microphone")
                        ?.let { PermissionRegistry.isGrantedSafe(it, context) } == true
                    when {
                        !mic -> "Abhi microphone permission OFF hai, isliye wake word sun nahi sakta."
                        ThemeManager.enableWakeWord.value -> "Abhi Wake Word ON hai."
                        else -> "Abhi Wake Word OFF hai."
                    }
                }
                "remote_sms" -> {
                    SmsConfig.init(context)
                    val owner = if (SmsConfig.hasOwner()) {
                        "owner number saved hai"
                    } else {
                        "owner number saved nahi hai"
                    }
                    val sms = PermissionRegistry.byId("sms")
                        ?.let { PermissionRegistry.grantState(it, context) }
                    val perm = when (sms) {
                        PermissionGrantState.GRANTED -> "SMS permission ON hai"
                        PermissionGrantState.PARTIAL -> "SMS permission partially allowed hai"
                        else -> "SMS permission OFF hai"
                    }
                    "Abhi $owner aur $perm. Forwarding " +
                        (if (SmsConfig.forwardingEnabled) "ON" else "OFF") +
                        ", auto-reply " +
                        (if (SmsConfig.autoReplyEnabled) "ON" else "OFF") + " hai."
                }
                "telegram" -> {
                    SmsConfig.init(context)
                    when {
                        SmsConfig.telegramCommandsConfigured() ->
                            "Abhi Telegram commands ON hain — bot se command bhej sakte ho."
                        telegramSaved(context) ->
                            "Bot token aur chat id saved hain, lekin Telegram commands toggle OFF hai. " +
                                "Bolo \"Telegram on kar do\" to main toggle ON kar dungi."
                        else -> "Abhi bot token/chat id saved nahi hai."
                    }
                }
                "web_research" ->
                    if (liveConfigured(context, feature) == true) {
                        "Abhi Tavily key lagi hai, research chal sakta hai."
                    } else {
                        "Abhi Tavily key nahi lagi hai."
                    }
                "elevenlabs" -> when {
                    ElevenLabsSettings.isActive(context) ->
                        "Abhi ElevenLabs key lagi hai aur voice ON hai."
                    ElevenLabsSettings.hasKey(context) ->
                        "Key saved hai lekin ElevenLabs toggle OFF hai. " +
                            "Bolo \"ElevenLabs on kar do\" to main ON kar dungi."
                    else -> "Abhi ElevenLabs key saved nahi hai."
                }
                "live_wallpaper" -> {
                    val setup = com.aura.aura_ui.presence.wallpaper.WallpaperSetup
                    if (setup.isActive(context)) {
                        "Abhi ${setup.style(context).label} live wallpaper active hai — Android se check kiya."
                    } else {
                        "Abhi Sora ka live wallpaper active nahi hai. Bolo \"live wallpaper active karo\" — main pehle poochhkar picker kholungi."
                    }
                }
                "memory" -> {
                    val prefs = MemoryPrefs(context)
                    "Abhi memory saving " +
                        (if (prefs.memoryEnabled) "ON" else "OFF (paused)") +
                        " hai, learnings " +
                        (if (prefs.learningsEnabled) "ON" else "OFF") + " hain."
                }
                "intelligence", "privacy_center" -> {
                    IntelligenceStore.hydrate(context)
                    if (IntelligenceStore.settings.value.masterEnabled) {
                        "Abhi proactive suggestions ON hain."
                    } else {
                        "Abhi proactive suggestions OFF hain (default)."
                    }
                }
                "ambient" -> {
                    AmbientStore.hydrate(context)
                    val presence = AmbientStore.presence.value
                    "Abhi presence ${presence.manualState.label} hai, quiet hours " +
                        (if (presence.quietHoursEnabled) "ON" else "OFF") + " hain."
                }
                "accessibility", "overlay", "aura_keyboard" -> {
                    val permission = feature.permissionId
                        ?.let { PermissionRegistry.byId(it) }
                    if (permission != null &&
                        PermissionRegistry.isGrantedSafe(permission, context)
                    ) {
                        "Abhi ye ON hai — check karke bata rahi hoon."
                    } else {
                        "Abhi ye OFF hai."
                    }
                }
                else -> null
            }
        }.getOrNull()

    // ── Enable ───────────────────────────────────────────────────────────

    private fun enable(context: Context, feature: AuraFeature): String {
        // v18: "commentary chalu karo" / "camera vision chalu karo" land
        // here via the enable words — actually start/open them instead of
        // only explaining where they live.
        when (feature.id) {
            "screen_commentary" -> {
                status("Screen Commentary on")
                return com.aura.aura_ui.livevision.ScreenCommentary.start(context)
            }
            "camera_vision" -> {
                status("Opening Camera Vision")
                return runCatching {
                    com.aura.aura_ui.livevision.CameraVisionActivity.open(
                        context, "Ye kya hai?",
                    )
                    "Camera khol diya — Capture dabao, photo save nahi hoga " +
                        "jab tak tum Save nahi dabaoge."
                }.getOrElse {
                    "Camera screen khul nahi payi. ${feature.howTo}"
                }
            }
        }
        return when (feature.enable) {
            FeatureEnable.IN_APP -> enableInApp(context, feature)
            FeatureEnable.SYSTEM_SETTINGS -> {
                val permission = feature.permissionId?.let { PermissionRegistry.byId(it) }
                if (permission == null) {
                    explainWithLiveState(context, feature)
                } else if (PermissionRegistry.isGrantedSafe(permission, context)) {
                    status("${feature.name} is already on")
                    "${feature.name} pehle se ON hai — check karke bata rahi hoon."
                } else {
                    // Open the exact system page; confirm honestly on return
                    // (MainActivity ON_RESUME reads the pending check below).
                    // Only claim the page opened when the launcher says so.
                    val opened = openPermissionSystemPage(
                        context, permission, onScreenCapture = {},
                    )
                    if (opened) {
                        prefs(context).edit()
                            .putString(KEY_PENDING_FEATURE, feature.id)
                            .putLong(KEY_PENDING_AT, System.currentTimeMillis())
                            .apply()
                        status("Opening Android settings for ${feature.name}")
                        // Why first (v22): the user must hear that this is
                        // an Android permission, not Iris dumping them in
                        // phone Settings for her own feature.
                        "Ye feature Android ki permission maangta hai, isliye main phone " +
                            "Settings ka wahi page khol rahi hoon jahan ${feature.name} ON hota hai. " +
                            "Wahan ON karke wapas aao, main check karke confirm karungi ki on hua ya nahi."
                    } else {
                        status("Could not open Android settings for ${feature.name}")
                        "${feature.name} ka settings page khul nahi paya — main jhootha \"khol diya\" " +
                            "nahi bolungi. ${feature.howTo}"
                    }
                }
            }
            FeatureEnable.NOT_CONFIGURED -> enableConfigured(context, feature)
            FeatureEnable.INFO_ONLY -> {
                status("${feature.name} status")
                val state = liveStateLine(context, feature)
                buildString {
                    append("${feature.name} pehle se available hai, alag se on karne ki zaroorat nahi. ")
                    append(feature.howTo)
                    if (state != null) append(' ').append(state)
                }
            }
        }
    }

    /**
     * A catalog-NOT_CONFIGURED feature whose live check passes can really be
     * switched on here (Telegram toggle, ElevenLabs toggle); one whose check
     * fails stays honestly NOT CONFIGURED.
     */
    private fun enableConfigured(context: Context, feature: AuraFeature): String {
        if (liveConfigured(context, feature) != true) {
            status("${feature.name} needs setup first")
            return "${feature.name} abhi NOT CONFIGURED hai, isliye main use on nahi kar sakti. " +
                feature.howTo
        }
        return when (feature.id) {
            "telegram" -> {
                SmsConfig.init(context)
                SmsConfig.telegramCommandsEnabled = true
                com.aura.aura_ui.sms.TelegramCommandService.syncState(context)
                if (SmsConfig.telegramCommandsConfigured()) {
                    status("Telegram Remote is on")
                    "Telegram Remote ON kar diya — bot ko STATUS bhejkar check kar sakte ho."
                } else {
                    status("Could not turn on Telegram Remote")
                    "Telegram ON nahi ho paya. ${feature.howTo}"
                }
            }
            "elevenlabs" -> {
                ElevenLabsSettings.setEnabled(context, true)
                if (ElevenLabsSettings.isActive(context)) {
                    status("ElevenLabs Voice is on")
                    "ElevenLabs Voice ON kar diya."
                } else {
                    status("Could not turn on ElevenLabs Voice")
                    "ElevenLabs ON nahi ho paya. ${feature.howTo}"
                }
            }
            else -> {
                status("${feature.name} is ready")
                "${feature.name} configured hai aur ready hai. ${feature.howTo}"
            }
        }
    }

    private fun enableInApp(context: Context, feature: AuraFeature): String {
        // Wake word needs the microphone first; flipping the toggle without
        // it would claim a listener that cannot hear.
        if (feature.id == "wake_word") {
            val mic = PermissionRegistry.byId("microphone")
                ?.let { PermissionRegistry.isGrantedSafe(it, context) } == true
            if (!mic) {
                status("Wake Word needs microphone permission")
                return "Wake Word ON nahi ho sakta — microphone permission OFF hai. " +
                    "Settings → Check Permissions mein Microphone ON karo, phir bolo " +
                    "\"Wake Word on kar do\"."
            }
        }
        val done = when (feature.id) {
            "edge_light" -> {
                EdgeLightPrefs.hydrate(context)
                EdgeLightPrefs.setEnabled(context, true)
                EdgeLightPrefs.settings.value.enabled
            }
            "professional_mode" -> {
                VoicePreferences.setPersonaStyle(context, PersonaStyle.PROFESSIONAL)
                VoicePreferences.personaStyle(context) == PersonaStyle.PROFESSIONAL
            }
            "ruby_mode" -> {
                VoicePreferences.setPersonaStyle(context, PersonaStyle.GF)
                VoicePreferences.personaStyle(context) == PersonaStyle.GF
            }
            "butler_mode" -> {
                VoicePreferences.setPersonaStyle(context, PersonaStyle.BUTLER)
                VoicePreferences.personaStyle(context) == PersonaStyle.BUTLER
            }
            "dark_persona" -> {
                VoicePreferences.setPersonaStyle(context, PersonaStyle.DARK)
                VoicePreferences.personaStyle(context) == PersonaStyle.DARK
            }
            "dost_mode" -> {
                VoicePreferences.setPersonaStyle(context, PersonaStyle.DOST)
                VoicePreferences.personaStyle(context) == PersonaStyle.DOST
            }
            "character_mode" -> {
                com.aura.aura_ui.presence.character.CharacterModePrefs
                    .setEnabled(context, true)
                com.aura.aura_ui.presence.character.CharacterModePrefs
                    .isEnabled(context)
            }
            "hands_free" -> {
                VoicePreferences.setContinuousMode(context, true)
                VoicePreferences.continuousMode(context)
            }
            "wake_word" -> {
                ThemeManager.initialize(context)
                ThemeManager.updateWakeWord(true)
                // The toggle alone listens to nothing — start the service.
                WakeWordListeningService.start(context)
                ThemeManager.enableWakeWord.value
            }
            else -> false
        }
        return if (done) {
            status("${feature.name} is on")
            when (feature.id) {
                // A running Live session keeps the persona it started with;
                // say so instead of implying the switch already applied.
                "ruby_mode" -> "Ruby Mode ON kar diya, Boss — ab main Ruby hoon." +
                    liveSessionNote()
                "professional_mode" -> "Professional Mode ON kar diya, Boss." +
                    liveSessionNote()
                "butler_mode" -> "Butler Mode ON kar diya, Sir." + liveSessionNote()
                "dark_persona" -> "Dark Persona ON kar diya. Ye persona hai, theme nahi badla." +
                    liveSessionNote()
                "dost_mode" -> "Dost Mode ON, bhai!" + liveSessionNote()
                "character_mode" -> "Character mode ON kar diya — companion Home par Orb ke saath dikhega."

                else -> "${feature.name} ON kar diya."
            }
        } else {
            status("Could not turn on ${feature.name}")
            "${feature.name} on nahi ho paya — ${feature.howTo}"
        }
    }

    private fun liveSessionNote(): String =
        if (VoiceStatusRegistry.status.value != AuraStatus.Idle) {
            " Chalti hui Live baat-cheet mein purana mode hi rahega — " +
                "naya mode agli baat-cheet se lagu hoga."
        } else {
            ""
        }

    /** Pure matcher for the API Keys voice command; unit-tested. */
    internal fun isApiKeysCommand(goal: String): Boolean {
        val g = goal.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if ("api key" in g || "api keys" in g || "model key" in g || "moddel key" in g) {
            return listOf(
                "kahan", "kholo", "khol", "daalu", "dalna", "daalna", "open", "dikhao",
            ).any { it in g } || g == "api key" || g == "api keys"
        }
        return g in listOf("key kahan daalu", "keys kholo", "key kholo")
    }

    /**
     * Called when AURA comes back to the foreground (MainActivity ON_RESUME,
     * so it works from any screen, not only Home): if the user was sent to a
     * system settings page to enable a feature, report the REAL fresh status
     * once. Returns the message to show, or null.
     */
    fun consumePendingConfirmation(context: Context): String? {
        val app = context.applicationContext
        val store = prefs(app)
        val featureId = store.getString(KEY_PENDING_FEATURE, null) ?: return null
        val at = store.getLong(KEY_PENDING_AT, 0L)
        // Only confirm a recent trip to settings; a stale pending entry from
        // days ago must not pop up unprompted.
        if (System.currentTimeMillis() - at > 30 * 60 * 1000L) {
            store.edit().remove(KEY_PENDING_FEATURE).remove(KEY_PENDING_AT).apply()
            return null
        }
        val feature = AuraFeatureCatalog.byId(featureId) ?: run {
            store.edit().remove(KEY_PENDING_FEATURE).remove(KEY_PENDING_AT).apply()
            return null
        }
        val permission = feature.permissionId?.let { PermissionRegistry.byId(it) }
            ?: return null
        store.edit().remove(KEY_PENDING_FEATURE).remove(KEY_PENDING_AT).apply()
        val on = PermissionRegistry.isGrantedSafe(permission, app)
        status(if (on) "${feature.name} is on" else "${feature.name} is still off")
        return if (on) {
            "${feature.name} ON ho gaya — check karke confirm kar rahi hoon."
        } else {
            "${feature.name} abhi bhi OFF hai. Settings → Check Permissions se dobara try kar sakte ho."
        }
    }

    private fun rememberLast(context: Context, featureId: String) {
        prefs(context).edit().putString(KEY_LAST_FEATURE, featureId).apply()
    }

    private fun lastFeature(context: Context): String? =
        prefs(context).getString(KEY_LAST_FEATURE, null)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun status(text: String) {
        AgentStatusRegistry.setBeat(
            AgentStatusRegistry.Beat(AgentStatusRegistry.Kind.DONE, text),
        )
    }
}
