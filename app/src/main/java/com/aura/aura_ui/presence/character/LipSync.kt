package com.aura.aura_ui.presence.character

// ============================================================================
// LIP SYNC (Iris v19, Team K) — the character's mouth follows the real voice
// level, so speaking looks like speaking instead of a fixed loop. Pure math,
// unit-tested; IrisCharacter feeds it the live level each frame.
//
// The mapping is deliberately gentle: a floor so the mouth never fully
// vanishes mid-word, a ceiling so loud peaks do not look like shouting, and
// attack/release smoothing so syllables read as motion, not jitter.
// ============================================================================

object LipSync {

    /** Mouth openness (0f closed .. 1f wide) for a raw voice [level] 0f..1f. */
    fun mouthOpenForLevel(level: Float, speaking: Boolean): Float {
        if (!speaking) return 0f
        val clamped = level.coerceIn(0f, 1f)
        // Slight curve: quiet speech still moves the mouth visibly.
        val curved = kotlin.math.sqrt(clamped)
        return (FLOOR + (CEILING - FLOOR) * curved).coerceIn(0f, 1f)
    }

    const val FLOOR = 0.18f
    const val CEILING = 0.95f
}

/**
 * Frame-to-frame smoothing: opens fast (attack) so consonants land, closes
 * slower (release) so the mouth settles instead of snapping. One instance
 * per character, advanced once per drawn frame.
 */
class LipSyncSmoother(
    private val attack: Float = 0.55f,
    private val release: Float = 0.22f,
) {
    var current: Float = 0f
        private set

    fun next(level: Float, speaking: Boolean): Float {
        val target = LipSync.mouthOpenForLevel(level, speaking)
        val rate = if (target > current) attack else release
        current += (target - current) * rate.coerceIn(0f, 1f)
        if (!speaking && current < 0.01f) current = 0f
        return current
    }

    fun reset() {
        current = 0f
    }
}
