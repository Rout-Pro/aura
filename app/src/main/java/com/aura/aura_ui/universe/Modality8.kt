package com.aura.aura_ui.universe

// ============================================================================
// AURA 8.0 (v9) — Multimodal availability model.
//
// Honest status per modality, based on what actually exists in this app
// today (checked against the codebase when this file was written). A
// modality is "Available" only when a real code path exists; anything that
// needs a key/account/network says so, and video understanding is
// NOT CONFIGURED — Aura must never claim it can watch/understand video.
// Coordinators can refresh entries with live probes via [Modality8.withProbe].
// ============================================================================

enum class ModalityKind8(val label: String) {
    Text("Text"),
    ImageUnderstanding("Image understanding"),
    ImageGeneration("Image generation"),
    VoiceInput("Voice input (speech to text)"),
    VoiceOutput("Voice output (text to speech)"),
    AudioTranscription("Audio file transcription"),
    Documents("Documents (read/import)"),
    Ocr("OCR (text from images/screen)"),
    StructuredData("Structured data (tables/JSON/lists)"),
    VideoUnderstanding("Video understanding"),
}

enum class ModalityStatus8(val label: String) {
    Available("Available"),
    NeedsProviderKey("Needs provider key"),
    NeedsNetwork("Needs internet"),
    PartiallyAvailable("Partially available"),
    NotConfigured("NOT CONFIGURED"),
}

data class ModalityAvailability8(
    val kind: ModalityKind8,
    val status: ModalityStatus8,
    /** Plain-language basis: which real feature backs this, or what is missing. */
    val basis: String,
    /** What the user can do to enable it, when it is not available. */
    val howToEnable: String = "",
) {
    val usableNow: Boolean
        get() = status == ModalityStatus8.Available ||
            status == ModalityStatus8.PartiallyAvailable
}

object Modality8 {

    /**
     * Default availability from the current codebase:
     *  - Text: EcosystemAi provider routing (needs a saved key for cloud AI).
     *  - Image generation: Pollinations via EcosystemAi.fetchPollinationsImage.
     *  - Voice in/out: voice capture + AuraTTSManager already in the app.
     *  - OCR: MlKitTextReader (on-device ML Kit text recognition).
     *  - Documents: ecosystem document import/store.
     *  - Video understanding: no code path exists → NOT CONFIGURED.
     */
    fun defaults(hasTextProviderKey: Boolean): List<ModalityAvailability8> = listOf(
        ModalityAvailability8(
            kind = ModalityKind8.Text,
            status = if (hasTextProviderKey) {
                ModalityStatus8.Available
            } else {
                ModalityStatus8.NeedsProviderKey
            },
            basis = if (hasTextProviderKey) {
                "AI text provider is configured (EcosystemAi routing)."
            } else {
                "No AI provider key saved yet; template/heuristic features still work."
            },
            howToEnable = if (hasTextProviderKey) "" else {
                "Add a free Gemini key in Agent → Brain."
            },
        ),
        ModalityAvailability8(
            kind = ModalityKind8.ImageUnderstanding,
            status = if (hasTextProviderKey) {
                ModalityStatus8.PartiallyAvailable
            } else {
                ModalityStatus8.NeedsProviderKey
            },
            basis = "Depends on the configured AI provider/model supporting images; " +
                "not every provider does. Aura does not guarantee it.",
            howToEnable = "Configure a vision-capable provider key.",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.ImageGeneration,
            status = ModalityStatus8.NeedsNetwork,
            basis = "Pollinations image generation is wired in (EcosystemAi); " +
                "it needs internet and the free service to be up.",
            howToEnable = "Connect to the internet and retry.",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.VoiceInput,
            status = ModalityStatus8.Available,
            basis = "On-device voice capture / speech recognition is part of the app " +
                "(microphone permission required).",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.VoiceOutput,
            status = ModalityStatus8.Available,
            basis = "Text-to-speech is part of the app (AuraTTSManager); " +
                "premium voices need their own key in Settings.",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.AudioTranscription,
            status = ModalityStatus8.PartiallyAvailable,
            basis = "Live speech-to-text works through voice input. Transcribing a " +
                "recorded audio FILE is not wired up as its own feature.",
            howToEnable = "Use live voice input, or configure a transcription provider " +
                "when one is added.",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.Documents,
            status = ModalityStatus8.PartiallyAvailable,
            basis = "Documents can be imported/stored in the ecosystem workspace; " +
                "deep parsing depends on file type (plain text/markdown safest).",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.Ocr,
            status = ModalityStatus8.Available,
            basis = "On-device ML Kit text recognition (MlKitTextReader) reads text " +
                "from images/screen captures.",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.StructuredData,
            status = ModalityStatus8.Available,
            basis = "Lists, tables and JSON are handled natively in app data models.",
        ),
        ModalityAvailability8(
            kind = ModalityKind8.VideoUnderstanding,
            status = ModalityStatus8.NotConfigured,
            basis = "NOT CONFIGURED — Aura cannot watch or understand video. " +
                "No video-understanding provider is integrated.",
            howToEnable = "Not available in this version; do not rely on it.",
        ),
    )

    fun statusOf(
        kind: ModalityKind8,
        hasTextProviderKey: Boolean,
    ): ModalityAvailability8 = defaults(hasTextProviderKey).first { it.kind == kind }

    /**
     * Replace an entry with a live-probed result. The probe result must
     * carry its own basis text so the UI never shows an unexplained status.
     */
    fun withProbe(
        entries: List<ModalityAvailability8>,
        probed: ModalityAvailability8,
    ): List<ModalityAvailability8> = entries.map {
        if (it.kind == probed.kind) probed else it
    }

    /** One-line honest summary for settings/about surfaces. */
    fun summary(hasTextProviderKey: Boolean): String {
        val entries = defaults(hasTextProviderKey)
        val usable = entries.filter { it.usableNow }.joinToString(", ") { it.kind.label }
        val notConfigured = entries
            .filter { it.status == ModalityStatus8.NotConfigured }
            .joinToString(", ") { it.kind.label }
        return "Usable now: $usable. NOT CONFIGURED: $notConfigured."
    }
}
