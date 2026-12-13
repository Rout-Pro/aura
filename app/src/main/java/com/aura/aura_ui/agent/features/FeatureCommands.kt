package com.aura.aura_ui.agent.features

import android.content.Context
import com.aura.aura_ui.agent.conversation.PersonaStyle
import com.aura.aura_ui.data.preferences.EdgeLightPrefs
import com.aura.aura_ui.data.preferences.ThemeManager
import com.aura.aura_ui.data.preferences.VoicePreferences
import com.aura.aura_ui.presentation.permissions.PermissionRegistry
import com.aura.aura_ui.presentation.permissions.openPermissionSystemPage
import com.aura.aura_ui.services.AgentStatusRegistry

// ============================================================================
// FEATURE COMMANDS (v12) — deterministic answers/actions for feature
// questions, on the same fast path as natural commands (voice task lane and
// typed chat both reach NaturalCommandExecutor.tryHandle). The list and
// explanations come only from AuraFeatureCatalog; enabling flips a real
// setting or opens the exact Android settings page — never a fake "on".
// ============================================================================

object FeatureCommands {

    private const val PREFS = "aura_feature_commands"
    private const val KEY_LAST_FEATURE = "last_feature_id"
    private const val KEY_PENDING_FEATURE = "pending_feature_id"
    private const val KEY_PENDING_AT = "pending_at_ms"

    /** Reply when [goal] is a feature question/command, else null (agent's job). */
    fun tryHandle(context: Context, goal: String): String? {
        val app = context.applicationContext
        return when (val query = FeatureQueryParser.parse(goal)) {
            FeatureQuery.None -> null
            FeatureQuery.ListAll -> {
                status("Listing AURA features")
                AuraFeatureCatalog.spokenList()
            }
            is FeatureQuery.Explain -> {
                rememberLast(app, query.feature.id)
                status("Explaining ${query.feature.name}")
                AuraFeatureCatalog.explain(query.feature)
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

    private fun enable(context: Context, feature: AuraFeature): String =
        when (feature.enable) {
            FeatureEnable.IN_APP -> enableInApp(context, feature)
            FeatureEnable.SYSTEM_SETTINGS -> {
                val permission = feature.permissionId?.let { PermissionRegistry.byId(it) }
                if (permission == null) {
                    AuraFeatureCatalog.explain(feature)
                } else if (PermissionRegistry.isGrantedSafe(permission, context)) {
                    status("${feature.name} is already on")
                    "${feature.name} pehle se ON hai — check karke bata rahi hoon."
                } else {
                    // Open the exact system page; confirm honestly on return
                    // (Home ON_RESUME reads the pending check below).
                    prefs(context).edit()
                        .putString(KEY_PENDING_FEATURE, feature.id)
                        .putLong(KEY_PENDING_AT, System.currentTimeMillis())
                        .apply()
                    status("Opening Android settings for ${feature.name}")
                    openPermissionSystemPage(context, permission, onScreenCapture = {})
                    "${feature.name} Android settings se on hota hai — wahi page khol diya hai. " +
                        "Wahan ON karke wapas aao, main check karke confirm karungi ki on hua ya nahi."
                }
            }
            FeatureEnable.NOT_CONFIGURED -> {
                status("${feature.name} needs setup first")
                "${feature.name} abhi NOT CONFIGURED hai, isliye main use on nahi kar sakti. " +
                    feature.howTo
            }
            FeatureEnable.INFO_ONLY -> {
                status("${feature.name} is ready")
                "${feature.name} pehle se available hai, alag se on karne ki zaroorat nahi. " +
                    feature.howTo
            }
        }

    private fun enableInApp(context: Context, feature: AuraFeature): String {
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
            "hands_free" -> {
                VoicePreferences.setContinuousMode(context, true)
                VoicePreferences.continuousMode(context)
            }
            "wake_word" -> {
                ThemeManager.updateWakeWord(true)
                ThemeManager.enableWakeWord.value
            }
            else -> false
        }
        return if (done) {
            status("${feature.name} is on")
            when (feature.id) {
                "ruby_mode" -> "Ruby Mode ON kar diya, Boss — ab main Ruby hoon."
                "professional_mode" -> "Professional Mode ON kar diya, Boss."
                else -> "${feature.name} ON kar diya."
            }
        } else {
            status("Could not turn on ${feature.name}")
            "${feature.name} on nahi ho paya — ${feature.howTo}"
        }
    }

    /**
     * Called when AURA comes back to the foreground (Home ON_RESUME): if the
     * user was sent to a system settings page to enable a feature, report
     * the REAL fresh status once. Returns the message to show, or null.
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
