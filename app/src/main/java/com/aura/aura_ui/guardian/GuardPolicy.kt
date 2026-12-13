package com.aura.aura_ui.guardian

// ============================================================================
// GUARD POLICY (Voice Guardian, v18) — the pure decision layer.
//
// Rule, exactly as promised to the user: when Voice Guardian is ON and a
// voice is enrolled, consequential actions (sending a message, placing or
// answering a call, changing settings, remote commands) run only for the
// owner's voice. Ordinary chat, opening apps, volume/torch and other small
// things are never gated. When the guard is OFF — or no voice is enrolled
// yet — behaviour is exactly what it was before v18.
//
// This file is pure Kotlin so every branch is unit-tested; the Android side
// (recording, storage, session) lives in VoiceGuardianManager.
// ============================================================================

/** Actions the guard can gate. Only [consequential] ones are ever blocked. */
enum class GuardAction(val consequential: Boolean, val labelHinglish: String) {
    SEND_MESSAGE(true, "message bhejna"),
    PLACE_CALL(true, "call lagana"),
    CALL_CONTROL(true, "call uthana/kaatna"),
    PUBLIC_ACTION(true, "send/post/delete"),
    CHANGE_SETTINGS(true, "settings badalna"),
    REMOTE_COMMAND(true, "remote command"),

    /** Chat, app open, volume, torch, alarm… never gated. */
    EVERYDAY(false, "roz ka kaam"),
}

/** The guard's answer for one attempted action. */
sealed interface GuardDecision {
    /** Run it. [reason] is for logs/status, not necessarily spoken. */
    data class Allow(val reason: String) : GuardDecision

    /** Do not run it. [spokenReason] is said/shown to whoever asked. */
    data class Deny(val spokenReason: String) : GuardDecision

    /** Voice was close but not sure — ask the owner to repeat/verify. */
    data class RequireRepeat(val spokenReason: String) : GuardDecision
}

object GuardPolicy {

    /**
     * Decide from state alone (no fresh sample): used when the action came
     * in as text (typed chat, deterministic command) and the only identity
     * evidence is a recent successful voice verification ("session").
     */
    fun decide(
        action: GuardAction,
        guardEnabled: Boolean,
        enrolled: Boolean,
        sessionVerified: Boolean,
    ): GuardDecision {
        if (!action.consequential) return GuardDecision.Allow("not a consequential action")
        if (!guardEnabled) return GuardDecision.Allow("voice guardian is off")
        if (!enrolled) return GuardDecision.Allow("no voice enrolled yet")
        if (sessionVerified) return GuardDecision.Allow("owner voice verified recently")
        return GuardDecision.Deny(
            "Voice Guardian on hai, Boss — ${action.labelHinglish} sirf tumhari " +
                "awaaz par hoga. Pehle Settings → Voice Guardian mein \"Verify my " +
                "voice\" se apni awaaz verify karo, phir ye command dobara bolo.",
        )
    }

    /**
     * Decide from a fresh voice sample's verdict: used when the voice
     * pipeline has the actual utterance audio to check.
     */
    fun decideFromVerdict(
        action: GuardAction,
        guardEnabled: Boolean,
        enrolled: Boolean,
        verdict: VoiceVerdict?,
    ): GuardDecision {
        if (!action.consequential) return GuardDecision.Allow("not a consequential action")
        if (!guardEnabled) return GuardDecision.Allow("voice guardian is off")
        if (!enrolled) return GuardDecision.Allow("no voice enrolled yet")
        return when (verdict) {
            VoiceVerdict.OWNER -> GuardDecision.Allow("owner voice matched")
            VoiceVerdict.UNCERTAIN -> GuardDecision.RequireRepeat(
                "Awaaz pakki pehchani nahi gayi, Boss — ${action.labelHinglish} " +
                    "rok diya hai. Thoda saaf aur paas se dobara bolo.",
            )
            VoiceVerdict.NOT_OWNER, null -> GuardDecision.Deny(
                "Ye awaaz malik ki nahi lagi, isliye ${action.labelHinglish} " +
                    "nahi kiya. Voice Guardian on hai — bade kaam sirf Boss ki " +
                    "awaaz par hote hain.",
            )
        }
    }
}
