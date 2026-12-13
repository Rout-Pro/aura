package com.aura.aura_ui.utils

/**
 * Last-line defence for logcat: callers must never log secrets, but a stray
 * exception message or URL must not turn into a key leak either. Pure and
 * unit-tested; applied by [AndroidLogger] and [AgentLogger] to every message.
 */
object LogRedactor {

    private const val MAX_LOG_CHARS = 2_000

    // key=value / key: value / "key": "value" for secret-shaped names.
    private val SECRET_ASSIGNMENT = Regex(
        """(?i)\b(api[_-]?key|access[_-]?token|refresh[_-]?token|auth[_-]?token|token|password|passphrase|secret|authorization|otp|pin)\b(\s*[:=]\s*"?)([^\s"',}\]]+)""",
    )
    private val BEARER = Regex("""(?i)\bBearer\s+[A-Za-z0-9._\-+/=]{8,}""")
    // Telegram bot tokens: <digits>:<35-ish url-safe chars>. No \b before
    // the digits: in api.telegram.org/bot<token>/... the digits follow
    // "bot" directly, so there is no word boundary to anchor on.
    private val TELEGRAM_TOKEN = Regex("""(?<!\d)\d{6,}:[A-Za-z0-9_\-]{30,}\b""")
    // Well-known provider key shapes (OpenAI/Groq/Google-style prefixes).
    private val PROVIDER_KEY = Regex("""\b(sk|gsk|AIza)[A-Za-z0-9_\-]{16,}\b""")
    // URL query values that commonly carry credentials.
    private val URL_SECRET_QUERY = Regex(
        """(?i)([?&](?:api[_-]?key|access[_-]?token|token|key|password|secret)=)[^&\s"']+""",
    )

    fun redact(message: String): String {
        var out = message
        // Bearer first: "Authorization: Bearer <token>" would otherwise
        // redact only the word Bearer and leave the token behind.
        out = BEARER.replace(out, "Bearer <redacted>")
        out = URL_SECRET_QUERY.replace(out) { it.groupValues[1] + "<redacted>" }
        out = SECRET_ASSIGNMENT.replace(out) {
            it.groupValues[1] + it.groupValues[2] + "<redacted>"
        }
        out = TELEGRAM_TOKEN.replace(out, "<redacted>")
        out = PROVIDER_KEY.replace(out, "<redacted>")
        return if (out.length > MAX_LOG_CHARS) out.take(MAX_LOG_CHARS) + "…<truncated>" else out
    }

    /** True when a context-map key names a secret and its value must not print. */
    fun isSecretKey(key: String): Boolean {
        val k = key.lowercase()
        return listOf("key", "token", "password", "passphrase", "secret", "otp", "pin", "authorization")
            .any { it in k }
    }
}
