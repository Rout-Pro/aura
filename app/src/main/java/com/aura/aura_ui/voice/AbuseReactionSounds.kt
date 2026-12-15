package com.aura.aura_ui.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// ============================================================================
// ABUSE REACTION SOUND SLOTS (v34) — Gyan: "Tum ye slot bana doe udhar
// audio file dal dunga agar koi gali de to sunai dega."
// Five empty slots in Settings -> Orb Reactions. He assigns his own
// audio files from his phone; NOTHING is bundled in the app/repo.
// Files stay on his phone only (filesDir/abuse_sounds), are NOT in
// Backup & Restore, and uninstall wipes them. When abuse is detected
// (existing annoyed detector, chat text or voice transcript), slot 1
// plays; repeat abuse plays slot 2, then 3... cycling through the
// assigned slots in order. The sequence resets after a calm period.
// Respects BIG MUTE, silent/vibrate mode and active calls (skipped).
// No audio assigned = existing calm reply + annoyed reaction only.
// ============================================================================

object AbuseReactionSounds {

    const val SLOT_COUNT = 5
    const val CALM_RESET_MS = 5 * 60 * 1000L
    private const val PREFS = "aura_settings"
    private const val KEY_ENABLED = "abuse_reaction_sounds_enabled"
    private const val MAX_BYTES = 25L * 1024 * 1024

    private val _enabled = MutableStateFlow(true)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    @Volatile
    private var appContext: Context? = null

    private var player: MediaPlayer? = null
    private var sequenceIndex = 0
    private var lastAbuseMs = 0L

    fun hydrate(context: Context) {
        appContext = context.applicationContext
        _enabled.value = context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)
    }

    fun setEnabled(context: Context, value: Boolean) {
        appContext = context.applicationContext
        _enabled.value = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, value).apply()
        if (!value) stop()
    }

    private fun dir(context: Context): File =
        File(context.filesDir, "abuse_sounds").apply { mkdirs() }

    /** Assigned file for a 0-based slot, or null when empty. */
    fun slotFile(context: Context, slot: Int): File? =
        dir(context).listFiles()
            ?.firstOrNull { it.name.startsWith("slot_${slot + 1}.") && it.length() > 0 }

    fun slotName(context: Context, slot: Int): String? {
        val f = slotFile(context, slot) ?: return null
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("abuse_slot_${slot + 1}_name", null) ?: f.name
    }

    /** Copy a picked audio file into a slot (phone only). */
    fun assign(context: Context, slot: Int, uri: Uri): Result<String> = runCatching {
        val resolver = context.contentResolver
        var name = "audio"
        var size = -1L
        resolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (ni >= 0) name = c.getString(ni) ?: name
                if (si >= 0) size = c.getLong(si)
            }
        }
        require(size <= MAX_BYTES) { "Audio 25 MB se chhoti rakho" }
        val ext = name.substringAfterLast('.', "mp3")
            .lowercase().filter { it.isLetterOrDigit() }.take(5)
            .ifBlank { "mp3" }
        slotFile(context, slot)?.delete()
        val dest = File(dir(context), "slot_${slot + 1}.$ext")
        resolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { input.copyTo(it) }
        } ?: error("File khul nahi payi")
        require(dest.length() in 1..MAX_BYTES) {
            dest.delete(); "Audio 25 MB se chhoti rakho"
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("abuse_slot_${slot + 1}_name", name).apply()
        name
    }

    fun remove(context: Context, slot: Int) {
        slotFile(context, slot)?.delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove("abuse_slot_${slot + 1}_name").apply()
    }

    /**
     * Pure sequence logic (unit-tested): which assigned slot plays
     * next. [assigned] = 0-based slot numbers that have audio, in
     * order. Calm period elapsed -> restart from the first slot.
     */
    fun nextSlot(
        assigned: List<Int>,
        index: Int,
        lastMs: Long,
        nowMs: Long,
    ): Pair<Int, Int>? {
        if (assigned.isEmpty()) return null
        val i = if (nowMs - lastMs > CALM_RESET_MS) 0 else index % assigned.size
        return assigned[i] to (i + 1)
    }

    /** Abuse detected (chat or voice transcript): play next slot. */
    fun onAbuse() {
        val context = appContext ?: return
        if (!_enabled.value || RomanticNiNiSound.muted) return
        val assigned = (0 until SLOT_COUNT).filter { slotFile(context, it) != null }
        val now = System.currentTimeMillis()
        val (slot, next) = nextSlot(assigned, sequenceIndex, lastAbuseMs, now)
            ?: return
        sequenceIndex = next
        lastAbuseMs = now
        playFile(context, slotFile(context, slot) ?: return)
    }

    /** Settings Test button: plays that slot now (still mute/call safe). */
    fun test(context: Context, slot: Int): Boolean {
        appContext = context.applicationContext
        val file = slotFile(context, slot) ?: return false
        return playFile(context, file)
    }

    fun stop() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
    }

    private fun playFile(context: Context, file: File): Boolean {
        if (RomanticNiNiSound.muted) return false
        val audioManager =
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return false
        // Skip during calls and in silent/vibrate mode.
        if (audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION
        ) return false
        if (audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        return runCatching {
            val focusRequest = AudioFocusRequest.Builder(
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK,
            )
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .build()
            audioManager.requestAudioFocus(focusRequest)
            stop()
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    it.release()
                    if (player === it) player = null
                    audioManager.abandonAudioFocusRequest(focusRequest)
                }
                setOnErrorListener { mp, _, _ ->
                    mp.release()
                    if (player === mp) player = null
                    audioManager.abandonAudioFocusRequest(focusRequest)
                    true
                }
                prepare()
                start()
            }
            true
        }.getOrDefault(false)
    }
}
