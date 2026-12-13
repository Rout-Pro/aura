package com.aura.aura_ui.accessibility

/**
 * Screen Vision System — the pure decision layer (2026-12-13, user: "ushko
 * realtime screen dikhni chahiye ache se" / "screen vision system add krdena").
 *
 * Perception already existed in pieces: `read_screen` (settled UI tree),
 * `perceive_screen` (screenshot + OmniParser YOLO + ML Kit OCR), the
 * foreground gate and the restricted-apps gate. What did NOT exist was one
 * place that decides, for every look at the screen, WHICH sense may be used
 * and which must stay shut — so a direct caller (a voice command, a logger,
 * a future tool) could screenshot a banking or password screen that the
 * agent lane would have refused. This object is that place. Every capture
 * and every describe goes through [decide] (enforced in
 * [AuraAccessibilityService.captureScreenshot] and [ScreenVisionSystem]).
 *
 * Rules, in order — earlier wins:
 *  1. Restricted app (user's list, either tier) or a SensitivePolicy-blocked
 *     package (banking / payment / authenticator): NO reading at all — no
 *     tree describe, no screenshot, no tap target. The user does that screen
 *     themselves.
 *  2. A password field is visible: the tree may be read with the field
 *     masked (see UITreeExtractor), but NO screenshot — a frame of a
 *     password screen is exactly what must never leave the phone.
 *  3. Screen Vision switched off in Settings: tree only, no screenshot.
 *  4. The user explicitly asked about the picture ("is photo mein kya
 *     hai"), or the tree is too thin to describe the screen (game / canvas
 *     / custom UI): screenshot + vision, on demand only — never a stream.
 *  5. Otherwise the tree is enough and cheaper: no screenshot.
 *
 * Pure and Android-free so the safety table unit-tests on the JVM.
 */
object ScreenVisionPolicy {

    /** Which sense a look at the screen may use. */
    enum class Route {
        /** Accessibility tree only. No screenshot is taken. */
        TREE,

        /** Tree first, plus one on-demand screenshot for vision/OCR. */
        TREE_AND_VISION,

        /** Tree cannot describe this screen; vision is the only sense. */
        VISION,

        /** Nothing may be read. [Decision.userMessage] says why, honestly. */
        BLOCKED,
    }

    data class Decision(
        val route: Route,
        /** Machine/model-facing reason, stable enough to log and to show the agent. */
        val reason: String,
        /** Hinglish line for the user when something they asked for is refused or limited. */
        val userMessage: String? = null,
    ) {
        val mayReadTree: Boolean get() = route != Route.BLOCKED
        val mayCapture: Boolean get() = route == Route.TREE_AND_VISION || route == Route.VISION
    }

    /** Below this many labelled elements a tree cannot honestly describe a screen. */
    const val MIN_LABELLED_FOR_TREE = 3

    /** Below this many elements total the screen is a canvas/game/photo, not a UI. */
    const val MIN_ELEMENTS_FOR_TREE = 5

    fun decide(
        visionEnabled: Boolean,
        restrictedApp: Boolean,
        sensitivePackage: Boolean,
        passwordFieldPresent: Boolean,
        elementCount: Int,
        labelledCount: Int,
        userAskedVision: Boolean,
    ): Decision {
        if (restrictedApp || sensitivePackage) {
            return Decision(
                route = Route.BLOCKED,
                reason = if (restrictedApp) "restricted_app_foreground" else "sensitive_app_foreground",
                userMessage = "Ye screen banking/payment ya restricted app ki hai — " +
                    "suraksha ke liye main ise nahi padhti, na screenshot leti hoon. " +
                    "Ye wala kaam tumhe khud karna hoga.",
            )
        }

        val thinTree = elementCount < MIN_ELEMENTS_FOR_TREE || labelledCount < MIN_LABELLED_FOR_TREE
        val wantsVision = userAskedVision || thinTree

        if (passwordFieldPresent) {
            return Decision(
                route = Route.TREE,
                reason = "password_field_present_vision_blocked",
                userMessage = if (wantsVision) {
                    "Is screen par password field hai, isliye screenshot/vision band hai. " +
                        "Jo text aur button dikh rahe hain, woh padh kar bata sakti hoon — " +
                        "password kabhi nahi padhti."
                } else {
                    null
                },
            )
        }

        if (!visionEnabled) {
            return Decision(
                route = Route.TREE,
                reason = "screen_vision_disabled_in_settings",
                userMessage = if (wantsVision) {
                    "Screen Vision Settings mein band hai, isliye screenshot nahi le sakti. " +
                        "Screen ka text padh kar bata rahi hoon; tasveer samajhne ke liye " +
                        "Settings se Screen Vision on karna hoga."
                } else {
                    null
                },
            )
        }

        return when {
            userAskedVision -> Decision(Route.TREE_AND_VISION, "user_asked_about_picture")
            thinTree -> Decision(Route.VISION, "tree_too_thin_for_screen")
            else -> Decision(Route.TREE, "tree_sufficient")
        }
    }

    /**
     * Capture-only gate for callers that already hold a tree (or do not need
     * one): may a screenshot be taken of the CURRENT screen at all? Used by
     * [AuraAccessibilityService.captureScreenshot] so no call site — agent,
     * logger, legacy router — can frame a restricted, sensitive or password
     * screen, or capture while the user has Screen Vision off.
     */
    fun captureBlockReason(
        visionEnabled: Boolean,
        restrictedApp: Boolean,
        sensitivePackage: Boolean,
        passwordFieldPresent: Boolean,
    ): String? = when {
        restrictedApp ->
            "Screenshot refused: a restricted app is on screen. Iris does not capture it."
        sensitivePackage ->
            "Screenshot refused: a banking/payment/authenticator app is on screen. " +
                "Iris does not capture it."
        passwordFieldPresent ->
            "Screenshot refused: this screen has a password field. " +
                "Read the (masked) UI tree instead, or ask the user."
        !visionEnabled ->
            "Screenshot refused: Screen Vision is off in Settings. " +
                "Read the UI tree instead, or ask the user to turn Screen Vision on."
        else -> null
    }
}
