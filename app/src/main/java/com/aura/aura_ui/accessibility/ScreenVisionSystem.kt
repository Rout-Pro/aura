package com.aura.aura_ui.accessibility

import android.graphics.BitmapFactory
import android.util.Base64
import com.aura.aura_ui.data.preferences.ScreenVisionStore
import com.aura.aura_ui.mcp.AppRestrictedApps
import com.aura.aura_ui.utils.AgentLogger
import com.aura.mcp.server.SensitivePolicy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** One OCR line with its centre, in screenshot pixels. */
data class OcrText(val text: String, val centerX: Int, val centerY: Int)

/** Result of one fresh look at the screen. Never a guess: refusal and failure are values. */
sealed interface ScreenVisionResult {
    data class Described(
        val description: ScreenDescription,
        val route: ScreenVisionPolicy.Route,
        /** On-device OCR lines, when a screenshot was taken. Empty otherwise. */
        val ocrTexts: List<OcrText> = emptyList(),
        /**
         * The screenshot itself (base64 JPEG), ONLY when vision was used and
         * the caller needs a vision model to see the picture. Held in memory
         * for the answer, never written to disk by this layer; the caller
         * must drop it after use.
         */
        val imageBase64Jpeg: String? = null,
        /** Honest limitation to relay (vision off, password screen, capture failed…). */
        val note: String? = null,
    ) : ScreenVisionResult

    /** Restricted / banking / password screen: nothing was read. */
    data class Blocked(val userMessage: String, val reason: String) : ScreenVisionResult

    /** Accessibility unavailable or the screen could not be read at all. */
    data class Unavailable(val userMessage: String) : ScreenVisionResult
}

/** Where a named thing is on the current screen, found fresh — or honestly not found. */
sealed interface LocateResult {
    data class Found(
        val x: Int,
        val y: Int,
        val label: String,
        /** "tree" (accessibility element) or "vision" (OCR on a screenshot). */
        val source: String,
        /** Signature of the screen this was found on; verify against it after tapping. */
        val screenSignature: String,
    ) : LocateResult

    data class NotFound(val userMessage: String) : LocateResult
    data class Blocked(val userMessage: String) : LocateResult
}

/**
 * The Screen Vision System facade: one fresh, policy-gated look at the
 * screen for conversation and agent tools.
 *
 * Every call re-reads the screen at that moment — no cached tree, no stale
 * summary — because the whole point ("realtime screen dikhni chahiye") is
 * that the answer describes the screen that exists when the user asks, and
 * a tap target is located on the screen the tap will land on.
 *
 * Sense order is [ScreenVisionPolicy]'s: tree first (cheap, on-device,
 * password-masked); one on-demand screenshot + on-device ML Kit OCR only
 * when the user asked about the picture or the tree is too thin (game /
 * photo / canvas / custom UI). The screenshot is returned in memory only
 * when a vision model must see it, and is never saved by this layer.
 * Restricted, banking/payment and password screens are refused before any
 * reading happens.
 *
 * The agent lane's heavier perception (`read_screen` grid, `perceive_screen`
 * OmniParser) is untouched — this is the conversation/fast-path sense, and
 * the shared capture gate in [AuraAccessibilityService.captureScreenshot]
 * keeps both lanes under the same policy.
 */
object ScreenVisionSystem {

    private const val OCR_TIMEOUT_MS = 5_000L

    /**
     * Describe the screen as it is NOW.
     *
     * @param userAskedVision true for "is photo mein kya hai" style asks —
     *   the picture itself is the question, so vision is used when allowed.
     */
    suspend fun describe(
        service: AuraAccessibilityService,
        userAskedVision: Boolean = false,
        /**
         * v18 Screen Commentary: false forces a tree-only look even when
         * policy would allow a screenshot, so a repeated narration loop
         * cannot turn into a screenshot stream. Default keeps the
         * original on-demand behaviour for every existing caller.
         */
        allowVisionCapture: Boolean = true,
    ): ScreenVisionResult {
        val look = freshLook(service) ?: return ScreenVisionResult.Unavailable(
            "Screen abhi padh nahi pa rahi — accessibility service se screen nahi mil rahi. " +
                "Settings mein Iris ki Accessibility on hai ya nahi, ek baar check kar lo.",
        )
        val decision = ScreenVisionPolicy.decide(
            visionEnabled = ScreenVisionStore.enabled.value,
            restrictedApp = look.restricted,
            sensitivePackage = look.sensitive,
            passwordFieldPresent = look.description.passwordFieldPresent,
            elementCount = look.description.elementCount,
            labelledCount = look.description.labelledCount,
            userAskedVision = userAskedVision,
        )
        if (decision.route == ScreenVisionPolicy.Route.BLOCKED) {
            return ScreenVisionResult.Blocked(
                userMessage = decision.userMessage ?: "Ye screen main nahi padhti.",
                reason = decision.reason,
            )
        }
        LiveScreenTracker.onSummary(look.description)

        if (!decision.mayCapture || !allowVisionCapture) {
            return ScreenVisionResult.Described(
                description = look.description,
                route = if (decision.mayCapture) {
                    ScreenVisionPolicy.Route.TREE
                } else {
                    decision.route
                },
                note = decision.userMessage,
            )
        }

        // Vision route: exactly one screenshot, on demand. The capture gate
        // re-checks policy at capture time, so a screen that changed into a
        // banking/password screen since the tree read still refuses.
        return when (val shot = service.captureScreenshot()) {
            is AccessibilityShot.Ok -> {
                val ocr = ocrLines(shot.base64Jpeg)
                ScreenVisionResult.Described(
                    description = look.description,
                    route = decision.route,
                    ocrTexts = ocr,
                    imageBase64Jpeg = shot.base64Jpeg,
                    note = if (ocr.isEmpty() && look.description.thinTree) {
                        "Screenshot le liya, lekin uspar padhne layak text nahi mila — " +
                            "tasveer ka varnan vision model ke bina pakka nahi kar sakti, " +
                            "isliye andaza nahi laga rahi."
                    } else {
                        null
                    },
                )
            }
            is AccessibilityShot.Failed -> ScreenVisionResult.Described(
                description = look.description,
                route = ScreenVisionPolicy.Route.TREE,
                note = "Screenshot nahi le paayi (${shot.message}). " +
                    "Jo screen se padh payi, wahi bata rahi hoon — tasveer ka andaza nahi lagaungi.",
            )
        }
    }

    /**
     * Find [query] ("Send button", "search wala icon") on the current
     * screen: tree element first, OCR on one screenshot when the tree has
     * no such label (canvas/custom UI). The caller taps the returned point
     * and then calls [verifyChanged] — locating and verifying are separate
     * so no tap here is ever blind or unverified.
     */
    suspend fun locate(service: AuraAccessibilityService, query: String): LocateResult {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return LocateResult.NotFound("Kya dhundhna hai, naam batao.")
        val look = freshLook(service) ?: return LocateResult.NotFound(
            "Screen abhi padh nahi pa rahi — accessibility on hai ya nahi check kar lo.",
        )
        val decision = ScreenVisionPolicy.decide(
            visionEnabled = ScreenVisionStore.enabled.value,
            restrictedApp = look.restricted,
            sensitivePackage = look.sensitive,
            passwordFieldPresent = look.description.passwordFieldPresent,
            elementCount = look.description.elementCount,
            labelledCount = look.description.labelledCount,
            // The user explicitly asked where a thing is: that IS the
            // on-demand vision request policy allows. Deciding with
            // userAskedVision=false and then capturing anyway made the
            // route a lie.
            userAskedVision = true,
        )
        if (decision.route == ScreenVisionPolicy.Route.BLOCKED) {
            return LocateResult.Blocked(decision.userMessage ?: "Ye screen main nahi padhti.")
        }

        // Tree first: exact label, then containment, tappable preferred.
        val candidates = look.elements.mapNotNull { e ->
            val label = (e.text?.takeIf { it.isNotBlank() }
                ?: e.contentDescription?.takeIf { it.isNotBlank() })?.trim()
                ?: return@mapNotNull null
            val lower = label.lowercase()
            val score = when {
                lower == needle -> 3
                lower.contains(needle) ||
                    (lower.length >= 3 && needle.contains(lower)) -> 2
                else -> return@mapNotNull null
            } + if (e.isClickable || e.isEditable || e.isCheckable) 1 else 0
            Triple(e, label, score)
        }
        candidates.maxByOrNull { it.third }?.let { (e, label, _) ->
            return LocateResult.Found(
                x = e.bounds.centerX,
                y = e.bounds.centerY,
                label = label,
                source = "tree",
                screenSignature = look.description.signature,
            )
        }

        if (!decision.mayCapture && !ScreenVisionStore.enabled.value) {
            return LocateResult.NotFound(
                "\"$query\" screen ke text mein nahi mila, aur Screen Vision Settings " +
                    "mein band hai isliye screenshot se bhi nahi dhundh sakti.",
            )
        }
        if (look.description.passwordFieldPresent) {
            return LocateResult.NotFound(
                "\"$query\" screen ke text mein nahi mila. Password screen par " +
                    "screenshot/vision band hai, isliye tasveer se nahi dhundh sakti.",
            )
        }

        // Tree missed it: one screenshot + OCR. This is the game/canvas path.
        return when (val shot = service.captureScreenshot()) {
            is AccessibilityShot.Ok -> {
                val hit = ocrLines(shot.base64Jpeg).firstOrNull { line ->
                    val lower = line.text.lowercase()
                    lower == needle || lower.contains(needle) ||
                        (lower.length >= 3 && needle.contains(lower))
                }
                if (hit != null) {
                    LocateResult.Found(
                        x = hit.centerX,
                        y = hit.centerY,
                        label = hit.text,
                        source = "vision",
                        screenSignature = look.description.signature,
                    )
                } else {
                    LocateResult.NotFound(
                        "\"$query\" is screen par nahi mila — text mein bhi nahi, " +
                            "screenshot padh kar bhi nahi. Shayad tum kisi aur screen par ho.",
                    )
                }
            }
            is AccessibilityShot.Failed -> LocateResult.NotFound(
                "\"$query\" screen ke text mein nahi mila, aur screenshot bhi nahi " +
                    "le paayi (${shot.message}).",
            )
        }
    }

    /**
     * Did the screen actually change since [beforeSignature] was taken?
     * Fresh extraction, signature compare — the verify half of
     * locate → tap → verify. Null when the screen cannot be read now
     * (unknown is not "changed" and not "unchanged").
     */
    suspend fun verifyChanged(
        service: AuraAccessibilityService,
        beforeSignature: String,
    ): Boolean? {
        val look = freshLook(service) ?: return null
        if (look.restricted || look.sensitive) return null
        return look.description.signature != beforeSignature
    }

    /** Signature of the screen right now, for a later [verifyChanged]. */
    suspend fun currentSignature(service: AuraAccessibilityService): String? =
        freshLook(service)?.description?.signature

    // ── internals ────────────────────────────────────────────────────────────

    private class FreshLook(
        val elements: List<UIElementData>,
        val description: ScreenDescription,
        val restricted: Boolean,
        val sensitive: Boolean,
    )

    /**
     * One fresh extraction + policy inputs. The restricted/sensitive checks
     * run on the package the tree actually came from, so a screen that
     * changed mid-look is judged as what it is now.
     */
    private suspend fun freshLook(service: AuraAccessibilityService): FreshLook? =
        withContext(Dispatchers.Default) {
            ScreenVisionStore.hydrate(service)
            // Judge the foreground package BEFORE walking its tree: a
            // restricted/banking screen must not be read at all, not read
            // and then politely discarded. The post-extract re-check below
            // covers a screen that changed into one mid-walk.
            val (pkgBefore, _) = service.uiTreeExtractor.getCurrentApp()
            val blockedBefore = pkgBefore.isNotBlank() &&
                (AppRestrictedApps.get(service).entryFor(pkgBefore) != null ||
                    SensitivePolicy.screenPackage(pkgBefore) is
                    SensitivePolicy.Decision.Block)
            if (blockedBefore) {
                return@withContext FreshLook(
                    elements = emptyList(),
                    description = ScreenSummary.describe(
                        elements = emptyList(),
                        packageName = pkgBefore,
                        appLabel = null,
                        capturedAtMs = System.currentTimeMillis(),
                    ),
                    restricted = AppRestrictedApps.get(service)
                        .entryFor(pkgBefore) != null,
                    sensitive = SensitivePolicy.screenPackage(pkgBefore) is
                        SensitivePolicy.Decision.Block,
                )
            }
            val extraction = runCatching { service.uiTreeExtractor.extract() }.getOrNull()
                ?: return@withContext null
            val (pkg, _) = service.uiTreeExtractor.getCurrentApp()
            if (pkg.isBlank() && extraction.elements.isEmpty()) return@withContext null
            val restricted = AppRestrictedApps.get(service).entryFor(pkg) != null
            val sensitive = SensitivePolicy.screenPackage(pkg) is SensitivePolicy.Decision.Block
            if (restricted || sensitive) {
                // Screen changed into a restricted app during the walk:
                // drop everything that was read.
                return@withContext FreshLook(
                    elements = emptyList(),
                    description = ScreenSummary.describe(
                        elements = emptyList(),
                        packageName = pkg,
                        appLabel = null,
                        capturedAtMs = System.currentTimeMillis(),
                    ),
                    restricted = restricted,
                    sensitive = sensitive,
                )
            }
            val label = LiveScreenTracker.current().appLabel
                ?.takeIf { LiveScreenTracker.current().packageName == pkg }
            FreshLook(
                elements = extraction.elements,
                description = ScreenSummary.describe(
                    elements = extraction.elements,
                    packageName = pkg,
                    appLabel = label,
                    capturedAtMs = System.currentTimeMillis(),
                ),
                restricted = restricted,
                sensitive = sensitive,
            )
        }

    /**
     * On-device OCR (ML Kit Latin, bundled model — no network, no key).
     * The bitmap is decoded from the in-memory screenshot and recycled;
     * nothing touches disk. Failure is an empty list, never a fake line.
     */
    private suspend fun ocrLines(base64Jpeg: String): List<OcrText> {
        val bitmap = withContext(Dispatchers.Default) {
            runCatching {
                val bytes = Base64.decode(base64Jpeg, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        } ?: return emptyList()
        var completed = false
        return try {
            withTimeoutOrNull(OCR_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    val recognizer = TextRecognition.getClient(
                        TextRecognizerOptions.DEFAULT_OPTIONS,
                    )
                    cont.invokeOnCancellation { runCatching { recognizer.close() } }
                    recognizer.process(InputImage.fromBitmap(bitmap, 0))
                        .addOnSuccessListener { result ->
                            completed = true
                            runCatching { recognizer.close() }
                            val lines = result.textBlocks.flatMap { block ->
                                block.lines.mapNotNull { line ->
                                    val box = line.boundingBox ?: return@mapNotNull null
                                    val text = line.text.trim()
                                    if (text.isEmpty()) {
                                        null
                                    } else {
                                        OcrText(text, box.centerX(), box.centerY())
                                    }
                                }
                            }
                            if (cont.isActive) cont.resume(lines)
                        }
                        .addOnFailureListener { e ->
                            completed = true
                            runCatching { recognizer.close() }
                            AgentLogger.Screen.w("Screen OCR failed: ${e.message}")
                            if (cont.isActive) cont.resume(emptyList())
                        }
                }
            } ?: emptyList()
        } finally {
            // On timeout ML Kit may still be reading the bitmap; recycling
            // under it risks a native crash. Only recycle after completion.
            if (completed) bitmap.recycle()
        }
    }
}
