package com.aura.aura_ui.ambient

import android.content.Context
import com.aura.aura_ui.agent.memory.EncryptedJsonStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.serializer
import java.util.UUID

/**
 * The identity fields that have no existing home (formality, verbosity,
 * style note). Personality/voice/language/proactive live in the existing
 * VoicePreferences / IntelligenceStore — see [PersonalAiIdentityStore].
 */
data class IdentityExtras(
    val formality: Formality = Formality.BALANCED,
    val verbosity: Verbosity = Verbosity.BALANCED,
    val styleNote: String = "",
)

/**
 * Persistence for the ambient layer, following the intelligence/ecosystem
 * store patterns: process-global [StateFlow]s hydrated once, plain prefs
 * for switches, and the encrypted JSON store (fail-closed, same as memory)
 * for user-derived lists — presence schedules, suggestion feedback and
 * scenes. Nothing here leaves the phone, and no existing store's data is
 * read or written by this object.
 */
object AmbientStore {
    private const val PREFS_NAME = "aura_ambient"
    private const val DATA_STORE = "aura_ambient_data"

    private const val KEY_SCHEDULES = "presence_schedules"
    private const val KEY_FEEDBACK = "suggestion_feedback"
    private const val KEY_SCENES = "scenes"

    private const val MAX_FEEDBACK = 300
    private const val MAX_SCENES = 40
    private const val MAX_SCHEDULES = 20

    private val _presence = MutableStateFlow(PresenceSettings())
    val presence: StateFlow<PresenceSettings> = _presence.asStateFlow()

    private val _identityExtras = MutableStateFlow(IdentityExtras())
    val identityExtras: StateFlow<IdentityExtras> = _identityExtras.asStateFlow()

    private val _feedback = MutableStateFlow<List<AmbientSuggestionFeedback>>(emptyList())
    val feedback: StateFlow<List<AmbientSuggestionFeedback>> = _feedback.asStateFlow()

    private val _scenes = MutableStateFlow<List<SmartScene>>(emptyList())
    val scenes: StateFlow<List<SmartScene>> = _scenes.asStateFlow()

    private var hydrated = false

    @Synchronized
    fun hydrate(context: Context) {
        if (hydrated) return
        val app = context.applicationContext
        val store = dataStore(app)
        _feedback.value = store.read(KEY_FEEDBACK, serializer<AmbientSuggestionFeedback>())
        _scenes.value = store.read(KEY_SCENES, serializer<SmartScene>())
        _presence.value = readPresence(app).copy(
            schedules = store.read(KEY_SCHEDULES, serializer<PresenceSchedule>()),
        )
        _identityExtras.value = readIdentityExtras(app)
        // Latch only after reads succeed (see EcosystemStore.hydrate).
        hydrated = true
    }

    private fun dataStore(context: Context): EncryptedJsonStore =
        EncryptedJsonStore(context.applicationContext, DATA_STORE, failClosedWhenUnencrypted = true)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ── Presence ──────────────────────────────────────────────────────────

    private fun readPresence(context: Context): PresenceSettings {
        val p = prefs(context)
        val defaults = PresenceSettings()
        fun state(key: String, fallback: PresenceState?): PresenceState? =
            p.getString(key, null)?.let { name ->
                runCatching { PresenceState.valueOf(name) }.getOrNull()
            } ?: fallback
        return PresenceSettings(
            manualState = state("presence_manual", defaults.manualState) ?: defaults.manualState,
            overrideState = state("presence_override", null),
            overrideUntilEpochMs = p.getLong("presence_override_until", 0L),
            quietHoursEnabled = p.getBoolean("presence_quiet_enabled", defaults.quietHoursEnabled),
            quietStartMinute = p.getInt("presence_quiet_start", defaults.quietStartMinute),
            quietEndMinute = p.getInt("presence_quiet_end", defaults.quietEndMinute),
            quietState = state("presence_quiet_state", defaults.quietState) ?: defaults.quietState,
        )
    }

    @Synchronized
    fun updatePresence(context: Context, transform: (PresenceSettings) -> PresenceSettings) {
        hydrate(context)
        val updated = transform(_presence.value)
        _presence.value = updated
        prefs(context).edit()
            .putString("presence_manual", updated.manualState.name)
            .putString("presence_override", updated.overrideState?.name)
            .putLong("presence_override_until", updated.overrideUntilEpochMs)
            .putBoolean("presence_quiet_enabled", updated.quietHoursEnabled)
            .putInt("presence_quiet_start", updated.quietStartMinute)
            .putInt("presence_quiet_end", updated.quietEndMinute)
            .putString("presence_quiet_state", updated.quietState.name)
            .apply()
        dataStore(context).write(
            KEY_SCHEDULES,
            updated.schedules.take(MAX_SCHEDULES),
            serializer<PresenceSchedule>(),
        )
    }

    // ── Identity extras ───────────────────────────────────────────────────

    private fun readIdentityExtras(context: Context): IdentityExtras {
        val p = prefs(context)
        return IdentityExtras(
            formality = runCatching {
                Formality.valueOf(p.getString("identity_formality", null) ?: "")
            }.getOrDefault(Formality.BALANCED),
            verbosity = runCatching {
                Verbosity.valueOf(p.getString("identity_verbosity", null) ?: "")
            }.getOrDefault(Verbosity.BALANCED),
            styleNote = p.getString("identity_style_note", "") ?: "",
        )
    }

    @Synchronized
    fun saveIdentityExtras(context: Context, extras: IdentityExtras) {
        hydrate(context)
        _identityExtras.value = extras
        prefs(context).edit()
            .putString("identity_formality", extras.formality.name)
            .putString("identity_verbosity", extras.verbosity.name)
            .putString("identity_style_note", extras.styleNote)
            .apply()
    }

    // ── Suggestion feedback ───────────────────────────────────────────────

    @Synchronized
    fun recordFeedback(context: Context, feedback: AmbientSuggestionFeedback) {
        hydrate(context)
        val updated = (_feedback.value + feedback).takeLast(MAX_FEEDBACK)
        _feedback.value = updated
        dataStore(context).write(KEY_FEEDBACK, updated, serializer<AmbientSuggestionFeedback>())
    }

    /** Re-enable a suggestion kind the user disabled with Disable Similar. */
    @Synchronized
    fun clearDisabledKind(context: Context, kind: AmbientSuggestionKind) {
        hydrate(context)
        val updated = _feedback.value.filterNot {
            it.kind == kind.name &&
                it.action == AmbientFeedbackAction.DISABLE_SIMILAR.name
        }
        _feedback.value = updated
        dataStore(context).write(KEY_FEEDBACK, updated, serializer<AmbientSuggestionFeedback>())
    }

    // ── Scenes ────────────────────────────────────────────────────────────

    @Synchronized
    fun saveScene(context: Context, scene: SmartScene): SmartScene {
        hydrate(context)
        val saved = if (scene.id.isBlank()) {
            scene.copy(id = UUID.randomUUID().toString())
        } else {
            scene
        }
        val updated = if (_scenes.value.any { it.id == saved.id }) {
            _scenes.value.map { if (it.id == saved.id) saved else it }
        } else {
            (_scenes.value + saved).takeLast(MAX_SCENES)
        }
        _scenes.value = updated
        dataStore(context).write(KEY_SCENES, updated, serializer<SmartScene>())
        return saved
    }

    @Synchronized
    fun deleteScene(context: Context, sceneId: String) {
        hydrate(context)
        val updated = _scenes.value.filterNot { it.id == sceneId }
        _scenes.value = updated
        dataStore(context).write(KEY_SCENES, updated, serializer<SmartScene>())
    }

    // ── Privacy: deletion ─────────────────────────────────────────────────

    /** Wipe every ambient record and reset presence/identity extras. */
    @Synchronized
    fun clearAll(context: Context) {
        hydrate(context)
        _presence.value = PresenceSettings()
        _identityExtras.value = IdentityExtras()
        _feedback.value = emptyList()
        _scenes.value = emptyList()
        dataStore(context).clearAll()
        prefs(context).edit().clear().apply()
    }
}
