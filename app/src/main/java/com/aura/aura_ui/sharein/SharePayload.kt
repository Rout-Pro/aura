package com.aura.aura_ui.sharein

/**
 * Share-to-Iris payload (v19, Team J): what another app handed Iris through the
 * system share sheet (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`).
 *
 * Parsing is pure and defensive — a share intent is untrusted input from any
 * app on the phone:
 *  - text is capped ([MAX_TEXT_CHARS]) with the truncation flagged, never
 *    silently dropped;
 *  - stream URIs are capped and de-duplicated;
 *  - links are extracted for display, but nothing is fetched at parse time.
 *    Shared content stays on the phone until the user picks an action; it is
 *    never forwarded anywhere by arriving.
 */
enum class SharedKind { TEXT, LINK, IMAGE, IMAGES, MIXED, FILES }

/** Raw fields lifted off an Intent by [ShareIntents] — the testable seam. */
data class RawShare(
    val action: String?,
    val mimeType: String?,
    val text: String? = null,
    val subject: String? = null,
    val streamUris: List<String> = emptyList(),
)

data class SharedItem(
    val kind: SharedKind,
    val mimeType: String?,
    /** Shared text (capped), or null when only streams arrived. */
    val text: String?,
    val subject: String?,
    /** http(s) links found in [text], in order, de-duplicated. */
    val links: List<String>,
    /** Stream URIs as strings (content://…), capped + de-duplicated. */
    val streamUris: List<String>,
    val textTruncated: Boolean = false,
    val receivedAtEpochMs: Long = System.currentTimeMillis(),
) {
    val hasImage: Boolean
        get() = kind == SharedKind.IMAGE || kind == SharedKind.IMAGES ||
            (kind == SharedKind.MIXED && mimeType?.startsWith("image/") == true)

    /** One-line preview for the choice sheet — never the whole payload. */
    fun preview(): String {
        val head = subject?.takeIf { it.isNotBlank() }
            ?: text?.lineSequence()?.firstOrNull { it.isNotBlank() }
            ?: links.firstOrNull()
        return when {
            head != null -> head.trim().take(120)
            streamUris.size == 1 -> "1 photo/file shared"
            streamUris.isNotEmpty() -> "${streamUris.size} photos/files shared"
            else -> "Shared with Iris"
        }
    }

    companion object {
        const val MAX_TEXT_CHARS = 20_000
        const val MAX_STREAMS = 10
    }
}

object SharePayloadParser {

    private val LINK_REGEX = Regex("""https?://[^\s<>"')\]]+""", RegexOption.IGNORE_CASE)

    /** Null when the share carries nothing usable (empty text, no streams). */
    fun parse(raw: RawShare, nowEpochMs: Long = System.currentTimeMillis()): SharedItem? {
        if (raw.action != "android.intent.action.SEND" &&
            raw.action != "android.intent.action.SEND_MULTIPLE"
        ) {
            return null
        }
        val mime = raw.mimeType?.lowercase()?.substringBefore(';')?.trim()
            ?.takeIf { it.isNotEmpty() }
        val fullText = raw.text?.trim()?.takeIf { it.isNotEmpty() }
        val truncated = (fullText?.length ?: 0) > SharedItem.MAX_TEXT_CHARS
        val text = fullText?.take(SharedItem.MAX_TEXT_CHARS)
        val subject = raw.subject?.trim()?.take(300)?.takeIf { it.isNotEmpty() }
        val streams = raw.streamUris
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            // Only content/file URIs the system granted us; a shared
            // http:// "stream" is a link, not a file we may open.
            .filter { it.startsWith("content://") || it.startsWith("file://") }
            .distinct()
            .take(SharedItem.MAX_STREAMS)

        if (text == null && streams.isEmpty()) return null

        val links = text?.let { extractLinks(it) } ?: emptyList()
        val isImageMime = mime?.startsWith("image/") == true
        val kind = when {
            streams.isNotEmpty() && text != null -> SharedKind.MIXED
            streams.size > 1 && isImageMime -> SharedKind.IMAGES
            streams.size == 1 && isImageMime -> SharedKind.IMAGE
            streams.isNotEmpty() -> SharedKind.FILES
            links.isNotEmpty() && isMostlyLink(text.orEmpty(), links) -> SharedKind.LINK
            else -> SharedKind.TEXT
        }
        return SharedItem(
            kind = kind,
            mimeType = mime,
            text = text,
            subject = subject,
            links = links,
            streamUris = streams,
            textTruncated = truncated,
            receivedAtEpochMs = nowEpochMs,
        )
    }

    fun extractLinks(text: String): List<String> =
        LINK_REGEX.findAll(text)
            .map { it.value.trimEnd('.', ',', ';', ':', '!', '?') }
            .distinct()
            .take(10)
            .toList()

    /** A share that is basically just a URL (plus maybe a short caption). */
    private fun isMostlyLink(text: String, links: List<String>): Boolean {
        var rest = text
        links.forEach { rest = rest.replace(it, "") }
        return rest.trim().length <= 80
    }
}
