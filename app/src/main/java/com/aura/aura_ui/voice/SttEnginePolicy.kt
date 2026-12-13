package com.aura.aura_ui.voice

/**
 * Which speech-recognition engine a Hindi/Hinglish (or English) voice turn will
 * actually use, and the honest label for it.
 *
 * - Why this exists: the recognizer path used to claim "Listening (offline)…"
 *   even when it had silently fallen back to the regular (potentially online)
 *   SpeechRecognizer — a fake label. It also only used the on-device recognizer
 *   on Android 13+, although `createOnDeviceSpeechRecognizer` exists since
 *   Android 12 (API 31), so API 31–32 phones never got the private path.
 * - Contract: pure selection logic, no Android calls — the caller probes the
 *   platform (`isOnDeviceRecognitionAvailable`, `isRecognitionAvailable`) and
 *   passes the facts in, so the decision is unit-testable.
 * - Privacy wording is part of the contract: [ON_DEVICE] may promise the voice
 *   stays on the phone; [SYSTEM_PREFER_OFFLINE] must never promise that — it
 *   only *prefers* offline (`EXTRA_PREFER_OFFLINE`) and the system service may
 *   still send audio to a server.
 */
enum class SttEngine {
    /** Android on-device recognizer (API 31+): audio never leaves the phone. */
    ON_DEVICE,

    /**
     * Regular system recognizer with `EXTRA_PREFER_OFFLINE`: uses a downloaded
     * offline language pack when one exists, otherwise may go online. Labelled
     * as such everywhere it is shown.
     */
    SYSTEM_PREFER_OFFLINE,

    /** No recognition service on this phone at all. */
    UNAVAILABLE,
}

object SttEnginePolicy {

    /** `SpeechRecognizer.createOnDeviceSpeechRecognizer` / `isOnDeviceRecognitionAvailable`. */
    const val ON_DEVICE_MIN_SDK = 31

    /** `checkRecognitionSupport` / `triggerModelDownload` (language-pack state + download). */
    const val MODEL_SUPPORT_MIN_SDK = 33

    /**
     * Pick the engine for one capture.
     *
     * On-device wins whenever the platform offers it (API 31+ and a service
     * backs it) — Hindi included, as long as the hi-IN pack is present; if the
     * pack is missing the recognizer reports LANGUAGE_UNAVAILABLE and the
     * caller says so honestly instead of silently going online. The system
     * recognizer is the fallback on older Android or phones without an
     * on-device service, always with the prefer-offline hint.
     */
    fun select(sdkInt: Int, onDeviceAvailable: Boolean, recognitionAvailable: Boolean): SttEngine =
        when {
            sdkInt >= ON_DEVICE_MIN_SDK && onDeviceAvailable -> SttEngine.ON_DEVICE
            recognitionAvailable -> SttEngine.SYSTEM_PREFER_OFFLINE
            else -> SttEngine.UNAVAILABLE
        }

    /** Short status line for Settings / listening UI. [languageTag] e.g. "hi-IN", null = device default. */
    fun label(engine: SttEngine, languageTag: String?): String {
        val lang = when (languageTag) {
            "hi-IN" -> "Hindi"
            null -> "device language"
            else -> languageTag
        }
        return when (engine) {
            SttEngine.ON_DEVICE -> "On-device speech recognition ($lang) — works without internet"
            SttEngine.SYSTEM_PREFER_OFFLINE ->
                "System speech recognition ($lang, offline preferred) — may use internet"
            SttEngine.UNAVAILABLE -> "Speech recognition is not available on this phone"
        }
    }

    /** One-line privacy note shown next to [label]. Never over-promises for the fallback. */
    fun privacyNote(engine: SttEngine): String = when (engine) {
        SttEngine.ON_DEVICE ->
            "Your voice is recognised on this phone and does not leave the device."
        SttEngine.SYSTEM_PREFER_OFFLINE ->
            "Offline recognition is preferred, but this phone has no on-device " +
                "recognizer for it, so your voice may be sent to the system speech service."
        SttEngine.UNAVAILABLE ->
            "No speech recognizer is installed, so voice commands cannot be heard."
    }

    /** Transient listening caption while the mic is open — same honesty rule as [label]. */
    fun listeningCaption(engine: SttEngine, languageTag: String?): String {
        val lang = if (languageTag == "hi-IN") "Hindi" else "voice"
        return when (engine) {
            SttEngine.ON_DEVICE -> "Listening on-device ($lang)…"
            SttEngine.SYSTEM_PREFER_OFFLINE -> "Listening ($lang, may use internet)…"
            SttEngine.UNAVAILABLE -> "Speech recognition unavailable"
        }
    }
}
