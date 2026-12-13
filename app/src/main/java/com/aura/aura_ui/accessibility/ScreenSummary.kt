package com.aura.aura_ui.accessibility

/**
 * Turns one fresh UI-tree extraction into an honest, speakable description of
 * the screen — the "screen par kya hai" answer — plus a signature the caller
 * can compare after an action to verify the screen really changed.
 *
 * Pure: it consumes [UIElementData] (already password-masked by
 * [UITreeExtractor]) and never invents content. A thin tree says so via
 * [ScreenDescription.thinTree] instead of dressing up two labels as a
 * description; that flag is what escalates to screenshot+vision in
 * [ScreenVisionPolicy].
 */
data class ScreenDescription(
    val packageName: String,
    val appLabel: String?,
    /** Largest/topmost prominent label, when one exists. */
    val headline: String?,
    /** Visible reading text, reading order, de-duplicated, capped. */
    val texts: List<String>,
    /** Tappable labels, reading order, de-duplicated, capped. */
    val buttons: List<String>,
    /** Editable field labels ("Search", "Email"); password fields named, never valued. */
    val fields: List<String>,
    /** "Wi-Fi: on" style toggle states. */
    val toggles: List<String>,
    val scrollable: Boolean,
    val passwordFieldPresent: Boolean,
    val elementCount: Int,
    val labelledCount: Int,
    /** Stable fingerprint of what is on screen; compare across an action to verify change. */
    val signature: String,
    val capturedAtMs: Long,
) {
    val thinTree: Boolean
        get() = elementCount < ScreenVisionPolicy.MIN_ELEMENTS_FOR_TREE ||
            labelledCount < ScreenVisionPolicy.MIN_LABELLED_FOR_TREE

    /**
     * Short Hinglish summary for voice/chat. Says only what the tree showed;
     * when the tree is thin it admits the screen looks like a photo/game/
     * canvas instead of guessing at it.
     */
    fun spokenSummary(): String {
        val where = appLabel?.takeIf { it.isNotBlank() } ?: packageName.takeIf { it.isNotBlank() }
        if (thinTree) {
            return buildString {
                append(if (where != null) "$where khula hai, " else "Screen par ")
                append(
                    "lekin yahan text/button lagbhag nahi dikh rahe — ye photo, video, " +
                        "game ya canvas jaisi screen lagti hai.",
                )
                headline?.let { append(" Jo label mila: \"$it\".") }
            }
        }
        return buildString {
            append(if (where != null) "$where mein ho. " else "Screen par ye hai. ")
            headline?.let { append("\"$it\" dikh raha hai. ") }
            val reading = texts.filter { it != headline }.take(4)
            if (reading.isNotEmpty()) {
                append("Text: ${reading.joinToString("; ") { "\"$it\"" }}. ")
            }
            if (buttons.isNotEmpty()) {
                append("Button: ${buttons.take(6).joinToString(", ")}. ")
            }
            if (fields.isNotEmpty()) {
                append("Likhne ki jagah: ${fields.take(3).joinToString(", ")}. ")
            }
            if (passwordFieldPresent) {
                append("Ek password field bhi hai — woh main nahi padhti. ")
            }
            if (scrollable) append("Neeche aur content hai, scroll ho sakta hai.")
        }.trim()
    }

    /** Compact block for the model/brain lane, fenced as screen content by the caller. */
    fun modelSummary(): String = buildString {
        append("app=").append(appLabel ?: packageName)
        headline?.let { append(" headline=\"").append(it).append('"') }
        if (texts.isNotEmpty()) append(" texts=").append(texts.take(10).joinToString(" | "))
        if (buttons.isNotEmpty()) append(" buttons=").append(buttons.take(12).joinToString(" | "))
        if (fields.isNotEmpty()) append(" fields=").append(fields.take(5).joinToString(" | "))
        if (toggles.isNotEmpty()) append(" toggles=").append(toggles.take(6).joinToString(" | "))
        append(" scrollable=").append(scrollable)
        append(" password_field=").append(passwordFieldPresent)
        append(" elements=").append(elementCount)
    }
}

object ScreenSummary {

    private const val MAX_TEXTS = 14
    private const val MAX_BUTTONS = 16
    private const val MAX_LABEL_LEN = 90

    fun describe(
        elements: List<UIElementData>,
        packageName: String,
        appLabel: String?,
        capturedAtMs: Long,
    ): ScreenDescription {
        // Reading order: top-to-bottom, then left-to-right. The extractor's
        // paint order is for occlusion, not for reading.
        val ordered = elements.sortedWith(
            compareBy({ it.bounds.top }, { it.bounds.left }),
        )

        fun labelOf(e: UIElementData): String? =
            (e.text?.takeIf { it.isNotBlank() } ?: e.contentDescription?.takeIf { it.isNotBlank() })
                ?.trim()?.replace(Regex("\\s+"), " ")?.take(MAX_LABEL_LEN)

        val labelled = ordered.mapNotNull { e -> labelOf(e)?.let { e to it } }

        val texts = LinkedHashSet<String>()
        val buttons = LinkedHashSet<String>()
        val fields = LinkedHashSet<String>()
        val toggles = LinkedHashSet<String>()

        for ((e, label) in labelled) {
            when {
                e.isPassword -> fields += label
                e.isEditable -> fields += label
                e.isCheckable -> toggles += "$label: ${if (e.isChecked) "on" else "off"}"
                e.isClickable || e.isLongClickable -> buttons += label
                else -> texts += label
            }
        }
        // A password field whose label never made it (icon-only) still counts.
        val passwordPresent = elements.any { it.isPassword }
        if (passwordPresent && fields.none { it.contains("password", ignoreCase = true) }) {
            fields += "Password"
        }

        // Headline: the topmost substantial text that is not a button — the
        // screen's own title in most apps. Never a field value.
        val headline = labelled.firstOrNull { (e, label) ->
            !e.isClickable && !e.isEditable && !e.isPassword && label.length >= 3
        }?.second

        return ScreenDescription(
            packageName = packageName,
            appLabel = appLabel,
            headline = headline,
            texts = texts.take(MAX_TEXTS),
            buttons = buttons.take(MAX_BUTTONS),
            fields = fields.take(6),
            toggles = toggles.take(8),
            scrollable = elements.any { it.isScrollable },
            passwordFieldPresent = passwordPresent,
            elementCount = elements.size,
            labelledCount = labelled.size,
            signature = signature(packageName, elements),
            capturedAtMs = capturedAtMs,
        )
    }

    /**
     * Fingerprint of the visible screen: package + every labelled element's
     * label, role and coarse position, plus toggle states. Coarse position
     * (64px buckets) so a one-pixel relayout is not a "change", while a
     * navigation, a dialog or a list refresh is. Password VALUES can never
     * enter it — the extractor masks them before this point, and the label
     * used here is the field's name.
     */
    fun signature(packageName: String, elements: List<UIElementData>): String {
        val parts = elements.mapNotNull { e ->
            val label = (e.text?.takeIf { it.isNotBlank() }
                ?: e.contentDescription?.takeIf { it.isNotBlank() })?.trim()
                ?: return@mapNotNull null
            val role = when {
                e.isPassword -> "pw"
                e.isEditable -> "in"
                e.isCheckable -> if (e.isChecked) "on" else "off"
                e.isClickable -> "tap"
                else -> "txt"
            }
            "$role:$label@${e.bounds.left / 64},${e.bounds.top / 64}"
        }.sorted()
        val raw = packageName + "\n" + parts.joinToString("\n")
        return Integer.toHexString(raw.hashCode()) + ":" + parts.size
    }
}
