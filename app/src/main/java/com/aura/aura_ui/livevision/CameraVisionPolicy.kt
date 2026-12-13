package com.aura.aura_ui.livevision

/**
 * Camera Vision — the pure flow/answer layer (Iris v18).
 *
 * "Camera se dekho, ye kya hai" / "is cheez par kya likha hai": Iris opens
 * her own camera screen (preview clearly visible, red LIVE dot), the user
 * taps Capture, and the photo is answered from on-device OCR plus — only
 * when a vision-capable model with the user's own key is configured — that
 * model. The photo lives in memory/cache for the answer and is deleted
 * unless the user explicitly taps Save. Nothing is captured in the
 * background, ever: no preview on screen means no camera.
 *
 * This object owns the permission state machine and the honest answer
 * composition so both unit-test without Android.
 */
object CameraVisionPolicy {

    /** Where the CAMERA runtime permission stands, as the UI can know it. */
    enum class PermissionStage {
        /** Never asked (or the answer was lost) — ask with an explanation. */
        NOT_ASKED,

        /** Granted — the preview may open. */
        GRANTED,

        /** Denied once; Android will still show the dialog again. */
        DENIED_CAN_ASK,

        /** Denied permanently; only system Settings can grant it now. */
        DENIED_PERMANENT,
    }

    enum class NextStep {
        /** Open the preview. */
        OPEN_CAMERA,

        /** Show the one-line why, then fire the system permission dialog. */
        EXPLAIN_AND_ASK,

        /** Explain honestly and offer the system Settings page. */
        EXPLAIN_AND_SETTINGS,
    }

    fun nextStep(stage: PermissionStage): NextStep = when (stage) {
        PermissionStage.GRANTED -> NextStep.OPEN_CAMERA
        PermissionStage.NOT_ASKED, PermissionStage.DENIED_CAN_ASK -> NextStep.EXPLAIN_AND_ASK
        PermissionStage.DENIED_PERMANENT -> NextStep.EXPLAIN_AND_SETTINGS
    }

    /**
     * Classify a denial. [askedBefore] distinguishes a first denial (the
     * dialog can be shown again) from "don't ask again"; Android reports
     * the latter as rationale=false after a denial.
     */
    fun stageAfterDenial(askedBefore: Boolean, shouldShowRationale: Boolean): PermissionStage =
        if (askedBefore && !shouldShowRationale) {
            PermissionStage.DENIED_PERMANENT
        } else {
            PermissionStage.DENIED_CAN_ASK
        }

    /** What the user asked the camera. */
    enum class QuestionKind {
        /** "Ye kya hai" — identify/describe the thing. */
        WHAT_IS_THIS,

        /** "Ispar kya likha hai" — read the text (OCR is the right sense). */
        READ_TEXT,

        /** Anything else the user typed/spoke about the photo. */
        GENERAL,
    }

    /** Classify the spoken/typed question; unknown stays [QuestionKind.GENERAL]. */
    fun questionKind(question: String): QuestionKind {
        val q = question.lowercase()
        val readWords = listOf(
            "likha", "padho", "padh", "read", "text", "label", "expiry", "price", "daam",
        )
        if (readWords.any { it in q }) return QuestionKind.READ_TEXT
        val whatWords = listOf(
            "kya hai", "kya cheez", "what is", "what's", "identify", "pehchano", "batao ye",
        )
        if (whatWords.any { it in q }) return QuestionKind.WHAT_IS_THIS
        return QuestionKind.GENERAL
    }

    data class Answer(
        val text: String,
        /** "On-device OCR", "Vision model · <provider>", or "No answer". */
        val sourceLabel: String,
        /** True when a real sense answered; false = honest limitation. */
        val answered: Boolean,
    )

    /**
     * Compose the answer from what actually ran. [visionAnswer] is null
     * when no vision model is configured or the call failed — the reply
     * then says so and falls back to OCR, never inventing a description.
     */
    fun composeAnswer(
        kind: QuestionKind,
        ocrLines: List<String>,
        visionAnswer: String?,
        visionProviderLabel: String?,
        visionConfigured: Boolean,
    ): Answer {
        val ocr = ocrLines.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val vision = visionAnswer?.trim()?.takeIf { it.isNotEmpty() }
        return when (kind) {
            QuestionKind.READ_TEXT -> when {
                ocr.isNotEmpty() -> Answer(
                    text = "Ispar likha hai: " + ocr.joinToString("; ") { "\"$it\"" } + ".",
                    sourceLabel = "On-device OCR",
                    answered = true,
                )
                vision != null -> Answer(
                    text = vision,
                    sourceLabel = "Vision model · ${visionProviderLabel ?: "configured provider"}",
                    answered = true,
                )
                else -> Answer(
                    text = "Photo mein padhne layak text nahi mila. Thoda paas se, " +
                        "roshni mein, seedha rakhkar phir photo lo — main andaza nahi lagaungi.",
                    sourceLabel = "No answer",
                    answered = false,
                )
            }
            QuestionKind.WHAT_IS_THIS, QuestionKind.GENERAL -> when {
                vision != null -> Answer(
                    text = vision,
                    sourceLabel = "Vision model · ${visionProviderLabel ?: "configured provider"}",
                    answered = true,
                )
                ocr.isNotEmpty() -> Answer(
                    text = buildString {
                        append("Photo par ye text padh payi: ")
                        append(ocr.take(6).joinToString("; ") { "\"$it\"" })
                        append(". ")
                        append(
                            if (visionConfigured) {
                                "Vision model ne jawab nahi diya, isliye cheez ki pehchan " +
                                    "pakki nahi kar sakti — sirf padha hua text bata rahi hoon."
                            } else {
                                "Cheez ki pehchan ke liye vision model chahiye, jo abhi " +
                                    "NOT CONFIGURED hai — Agent → Brain mein apni Gemini " +
                                    "key daalo, phir main tasveer dekhkar bataungi."
                            },
                        )
                    },
                    sourceLabel = "On-device OCR",
                    answered = true,
                )
                else -> Answer(
                    text = if (visionConfigured) {
                        "Photo le liya, lekin vision model ne jawab nahi diya aur " +
                            "uspar padhne layak text bhi nahi mila. Dobara try karo — " +
                            "main andaza nahi lagaungi."
                    } else {
                        "Photo le liya, lekin uspar padhne layak text nahi mila, aur " +
                            "tasveer samajhne wala vision model abhi NOT CONFIGURED hai. " +
                            "Agent → Brain mein apni Gemini key daalo, phir main dekhkar bataungi."
                    },
                    sourceLabel = "No answer",
                    answered = false,
                )
            }
        }
    }

    /**
     * The photo is kept ONLY on an explicit user save. There is no other
     * path: capture, OCR and the vision call all work on the in-memory /
     * cache copy, which the screen deletes when it closes.
     */
    fun mayKeepPhoto(userTappedSave: Boolean): Boolean = userTappedSave
}
