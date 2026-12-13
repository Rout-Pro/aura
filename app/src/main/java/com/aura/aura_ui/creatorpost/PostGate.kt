package com.aura.aura_ui.creatorpost

/**
 * Photo banana + post karna — the confirmation gate (Iris v18).
 *
 * Creator Studio already generates real images (Pollinations). This gate
 * owns the one rule that matters for sending one out: NOTHING is posted or
 * sent without an explicit confirmation that names the target and shows
 * the caption, and a target that cannot actually receive the photo
 * (app not installed, no image file) is blocked with the honest reason
 * plus a working fallback (system share sheet / save to gallery) instead
 * of a fake "posted".
 *
 * Pure and Android-free; [CreationSharer] executes a [Verdict.Ready] draft.
 */
object PostGate {

    enum class Target(val label: String, val packageName: String?) {
        INSTAGRAM("Instagram", "com.instagram.android"),
        WHATSAPP("WhatsApp", "com.whatsapp"),
        SYSTEM_SHARE("Share sheet", null),
        SAVE_GALLERY("Gallery", null),
    }

    data class Draft(
        /** Absolute path of the generated image, blank for text-only. */
        val imagePath: String,
        val caption: String,
        val target: Target,
        /** Whether [Target.packageName] is installed (true for system targets). */
        val targetInstalled: Boolean,
        /** Whether the image file actually exists and is non-empty. */
        val imageFileReady: Boolean,
    ) {
        val hasImage: Boolean get() = imagePath.isNotBlank()
        val hasCaption: Boolean get() = caption.isNotBlank()
    }

    sealed interface Verdict {
        /** Show [question]; only an explicit yes may proceed. */
        data class NeedsConfirmation(val question: String) : Verdict

        /** Confirmed and possible — hand to the sharer. */
        data object Ready : Verdict

        /** Cannot do this; [reason] is shown, [fallback] still works. */
        data class Blocked(val reason: String, val fallback: Target) : Verdict
    }

    fun evaluate(draft: Draft, userConfirmed: Boolean): Verdict {
        if (!draft.hasImage && !draft.hasCaption) {
            return Verdict.Blocked(
                "Bhejne ke liye kuch hai hi nahi — pehle photo ya caption banao.",
                Target.SAVE_GALLERY,
            )
        }
        if (draft.hasImage && !draft.imageFileReady) {
            return Verdict.Blocked(
                "Photo file phone par nahi mili (shayad delete ho gayi). " +
                    "Photo dobara banao, phir post karo — main khaali post nahi bhejungi.",
                Target.SYSTEM_SHARE,
            )
        }
        if (draft.target == Target.SAVE_GALLERY && !draft.hasImage) {
            return Verdict.Blocked(
                "Gallery mein sirf photo save hoti hai, caption nahi. " +
                    "Caption ke liye Share sheet use karo.",
                Target.SYSTEM_SHARE,
            )
        }
        if (!draft.targetInstalled) {
            return Verdict.Blocked(
                "${draft.target.label} is phone par installed nahi hai, isliye wahan " +
                    "post nahi kar sakti. Share sheet se kisi aur app mein bhej sakte " +
                    "ho, ya photo gallery mein save kar lo.",
                Target.SYSTEM_SHARE,
            )
        }
        if (!userConfirmed) return Verdict.NeedsConfirmation(confirmationQuestion(draft))
        return Verdict.Ready
    }

    /**
     * The exact question the user confirms. Names the target, says what
     * will happen there (Iris opens the app with the photo ready; the
     * final Post/Send tap inside that app stays the user's), and previews
     * the caption so nothing goes out unseen.
     */
    fun confirmationQuestion(draft: Draft): String {
        val what = when {
            draft.hasImage && draft.hasCaption -> "photo aur caption"
            draft.hasImage -> "photo"
            else -> "caption"
        }
        val captionPreview = draft.caption.trim().take(120)
        return buildString {
            when (draft.target) {
                Target.INSTAGRAM ->
                    append("Instagram kholkar ye $what post ke liye taiyaar kar doon? ")
                Target.WHATSAPP ->
                    append("WhatsApp kholkar ye $what bhejne ke liye taiyaar kar doon? ")
                Target.SYSTEM_SHARE ->
                    append("Share sheet khol doon is $what ke saath? App tum chunoge. ")
                Target.SAVE_GALLERY ->
                    append("Ye photo gallery mein save kar doon? ")
            }
            if (draft.target == Target.INSTAGRAM || draft.target == Target.WHATSAPP) {
                append("Aakhri Post/Send wala button wahan tumhe khud dabana hoga — ")
                append("main bina tumhare dabaye kuch post nahi karti. ")
            }
            if (captionPreview.isNotEmpty() && draft.target != Target.SAVE_GALLERY) {
                append("Caption: \"$captionPreview\"")
                if (draft.caption.trim().length > 120) append("…")
            }
        }.trim()
    }
}
