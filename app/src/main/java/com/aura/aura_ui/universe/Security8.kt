package com.aura.aura_ui.universe

import kotlinx.serialization.Serializable
import java.util.UUID

// ============================================================================
// AURA 8.0 (v9) — Security & Trust helpers.
//
//  - Permission audit: what is granted, how risky it is, what to review.
//    This model only REPORTS; revoking stays in Android Settings / app UI.
//  - Agent boundary check: the last gate before an agent action runs.
//  - Security events log: bounded, local, user-visible.
//  - Session model: expiring, revocable sessions for remote/agent access.
//    No passwords/PINs are ever stored here — sessions are opaque ids with
//    an expiry, created only after the user approves.
// ============================================================================

@Serializable
data class PermissionAuditItem8(
    /** Android permission or app-level capability name. */
    val name: String,
    val granted: Boolean,
    /** "low" | "medium" | "high" — how much damage misuse could do. */
    val risk: String,
    val whyNeeded: String,
    val reviewHint: String = "",
)

data class PermissionAuditReport8(
    val items: List<PermissionAuditItem8>,
    val highRiskGranted: List<PermissionAuditItem8>,
    val summary: String,
)

object Security8 {

    fun auditPermissions(items: List<PermissionAuditItem8>): PermissionAuditReport8 {
        val highRisk = items.filter { it.granted && it.risk.equals("high", ignoreCase = true) }
        val grantedCount = items.count { it.granted }
        val summary = buildString {
            append("$grantedCount of ${items.size} permissions/capabilities granted. ")
            if (highRisk.isEmpty()) {
                append("No high-risk permission is currently granted.")
            } else {
                append("High-risk granted: ")
                append(highRisk.joinToString(", ") { it.name })
                append(". Review each one — revoke anything you do not recognise or no longer use.")
            }
        }
        return PermissionAuditReport8(items, highRisk, summary)
    }

    /**
     * Boundary check before an agent action executes. Denies when the
     * capability was not granted to the agent, when a consequential action
     * lacks explicit user approval for THIS action, or when the session
     * (if any) is expired/revoked.
     */
    fun checkAgentBoundary(
        profile: AgentProfile8,
        capability: AgentCapability8,
        userApprovedThisAction: Boolean,
        session: Session8? = null,
        nowMillis: Long = System.currentTimeMillis(),
    ): ScopeCheck8 {
        val violations = mutableListOf<String>()
        if (capability.consequential && !userApprovedThisAction) {
            violations += "'${capability.label}' needs the user's explicit approval " +
                "for this specific action."
        }
        if (!capability.consequential && capability !in profile.grantedCapabilities) {
            violations += "${profile.displayName} was not granted '${capability.label}'."
        }
        if (capability == AgentCapability8.ChangePermissions) {
            violations += "Agents can never change permissions — only the user can, in settings."
        }
        if (session != null && !session.isValid(nowMillis)) {
            violations += "Session '${session.label}' is expired or revoked."
        }
        return ScopeCheck8(allowed = violations.isEmpty(), violations = violations)
    }
}

@Serializable
enum class SecurityEventKind8(val label: String) {
    PermissionGranted("Permission granted"),
    PermissionRevoked("Permission revoked"),
    ScopeViolationBlocked("Agent scope violation blocked"),
    ConsequentialActionApproved("Consequential action approved by user"),
    ConsequentialActionDenied("Consequential action denied"),
    SessionCreated("Session created"),
    SessionRevoked("Session revoked"),
    SessionExpired("Session expired"),
    ExportShared("Project/data exported or shared"),
}

@Serializable
data class SecurityEvent8(
    val id: String = UUID.randomUUID().toString(),
    val kind: SecurityEventKind8,
    val detail: String = "",
    val atMillis: Long = System.currentTimeMillis(),
)

/** Bounded, local security event log. User-visible; never uploaded by itself. */
class SecurityEventLog8(
    initial: List<SecurityEvent8> = emptyList(),
    private val maxEvents: Int = 500,
) {
    private val events = mutableListOf<SecurityEvent8>()

    init {
        events += initial.takeLast(maxEvents)
    }

    fun record(
        kind: SecurityEventKind8,
        detail: String = "",
        nowMillis: Long = System.currentTimeMillis(),
    ): SecurityEvent8 {
        val event = SecurityEvent8(kind = kind, detail = detail, atMillis = nowMillis)
        events += event
        if (events.size > maxEvents) {
            events.subList(0, events.size - maxEvents).clear()
        }
        return event
    }

    fun all(): List<SecurityEvent8> = events.sortedByDescending { it.atMillis }

    fun ofKind(kind: SecurityEventKind8): List<SecurityEvent8> =
        all().filter { it.kind == kind }
}

/**
 * A revocable, expiring session (e.g. remote command channel, agent run).
 * Holds NO password/PIN/token value — only an opaque id and metadata.
 */
@Serializable
data class Session8(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val expiresAtMillis: Long,
    val revoked: Boolean = false,
    /** Capabilities this session may use; consequential ones still need per-action approval. */
    val capabilities: Set<AgentCapability8> = emptySet(),
) {
    fun isValid(nowMillis: Long = System.currentTimeMillis()): Boolean =
        !revoked && nowMillis < expiresAtMillis

    fun revoke(): Session8 = copy(revoked = true)

    fun statusLabel(nowMillis: Long = System.currentTimeMillis()): String = when {
        revoked -> "Revoked"
        nowMillis >= expiresAtMillis -> "Expired"
        else -> "Active"
    }
}

object SessionManager8 {

    /** Create a session only with a positive, bounded lifetime (max 30 days). */
    fun create(
        label: String,
        lifetimeMillis: Long,
        capabilities: Set<AgentCapability8> = emptySet(),
        nowMillis: Long = System.currentTimeMillis(),
    ): Session8? {
        if (label.isBlank() || lifetimeMillis <= 0) return null
        val bounded = lifetimeMillis.coerceAtMost(MAX_LIFETIME_MILLIS)
        // A session never carries permission-changing capability.
        val safeCapabilities = capabilities - AgentCapability8.ChangePermissions
        return Session8(
            label = label.trim(),
            createdAtMillis = nowMillis,
            expiresAtMillis = nowMillis + bounded,
            capabilities = safeCapabilities,
        )
    }

    fun activeSessions(
        sessions: List<Session8>,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<Session8> = sessions.filter { it.isValid(nowMillis) }

    const val MAX_LIFETIME_MILLIS: Long = 30L * 24 * 60 * 60 * 1000
}
