package com.aura.aura_ui.universal

/**
 * AURA 10.0 — Security & Governance.
 *
 * Central permission registry, per-agent scopes, append-only audit
 * history, and the confirmation policy for consequential actions
 * (send / publish / delete / purchase / account change).
 *
 * Non-negotiable rules:
 *  - An agent can NEVER grant itself (or another agent) permission.
 *    Scope changes require explicit user approval, recorded in audit.
 *  - Consequential actions always need fresh user confirmation,
 *    even if the agent's scope would otherwise allow them.
 *  - Secrets/credentials are never stored or audited here — audit
 *    entries carry labels, never secret values.
 *  - Notification / WhatsApp background reading is refused by policy
 *    and exists in the registry only so the refusal is explicit.
 */

enum class PermissionRisk { LOW, MEDIUM, HIGH, CONSEQUENTIAL }

data class UniversalPermission(
    val id: String,
    val description: String,
    val risk: PermissionRisk,
    /** True when every use needs fresh user confirmation. */
    val alwaysConfirm: Boolean = risk == PermissionRisk.CONSEQUENTIAL,
    val availability: Availability = Availability.AVAILABLE,
)

/** The central registry of every permission id used in the app. */
object PermissionRegistry {
    val permissions: List<UniversalPermission> = listOf(
        UniversalPermission("memory.read", "Read saved memory/knowledge", PermissionRisk.LOW),
        UniversalPermission("memory.write", "Save/update memory/knowledge", PermissionRisk.MEDIUM),
        UniversalPermission("workspace.read", "Read projects/files in workspace", PermissionRisk.LOW),
        UniversalPermission("workspace.write", "Create/edit workspace files", PermissionRisk.MEDIUM),
        UniversalPermission("network.read", "Fetch public web/API data", PermissionRisk.MEDIUM),
        UniversalPermission("device.read", "Read phone state (battery, storage, apps)", PermissionRisk.LOW),
        UniversalPermission("device.control", "Control the phone (tap/type/open apps)", PermissionRisk.HIGH),
        UniversalPermission("message.send", "Send a message/email as the user", PermissionRisk.CONSEQUENTIAL),
        UniversalPermission("content.publish", "Publish/post content publicly", PermissionRisk.CONSEQUENTIAL),
        UniversalPermission("data.delete", "Delete user data/files", PermissionRisk.CONSEQUENTIAL),
        UniversalPermission("purchase.make", "Make a purchase/payment", PermissionRisk.CONSEQUENTIAL),
        UniversalPermission("account.change", "Change account settings/credentials", PermissionRisk.CONSEQUENTIAL),
        UniversalPermission(
            "notifications.read_background",
            "Read other apps' notifications/WhatsApp in background — NOT BUILT, refused by policy",
            PermissionRisk.CONSEQUENTIAL,
            availability = Availability.REFUSED_BY_POLICY,
        ),
        UniversalPermission(
            "cloud.sync",
            "Sync data to a cloud account — NOT CONFIGURED (no backend/account yet)",
            PermissionRisk.HIGH,
            availability = Availability.NOT_CONFIGURED,
        ),
        UniversalPermission(
            "smarthome.control",
            "Control smart-home devices — NOT CONFIGURED (no hub/account yet)",
            PermissionRisk.HIGH,
            availability = Availability.NOT_CONFIGURED,
        ),
    )

    private val byId = permissions.associateBy { it.id }

    fun permission(id: String): UniversalPermission? = byId[id]

    fun consequentialIds(): Set<String> =
        permissions.filter { it.risk == PermissionRisk.CONSEQUENTIAL }
            .map { it.id }.toSet()
}

/** Who is asking, and what exactly they want to do. */
data class PermissionRequest(
    val agentId: String,
    val permissionId: String,
    val actionSummary: String,
    /** True only when the user just confirmed THIS action. */
    val userConfirmedThisAction: Boolean = false,
)

enum class PermissionDecision {
    ALLOWED,
    /** In scope, but consequential: ask the user first. */
    NEEDS_USER_CONFIRMATION,
    /** Outside the agent's scope. Only the user can widen scope. */
    DENIED_OUT_OF_SCOPE,
    /** Permission does not exist in the registry. */
    DENIED_UNKNOWN_PERMISSION,
    /** Refused by policy (e.g. background notification reading). */
    DENIED_BY_POLICY,
    /** Real backend/account not configured yet. */
    NOT_CONFIGURED,
}

data class AuditEntry(
    val agentId: String,
    val permissionId: String,
    val actionSummary: String,
    val decision: PermissionDecision,
    val atEpochMs: Long = 0L,
)

/**
 * Governance gate + audit. Construct with the agent network so scopes
 * come from one place. Every check is audited (labels only, no secrets).
 */
class Governance(private val network: AgentNetwork) {
    private val audit = mutableListOf<AuditEntry>()
    /** User-approved scope additions, per agent. Agents cannot add here. */
    private val userGrantedScopes = mutableMapOf<String, MutableSet<String>>()

    fun auditHistory(): List<AuditEntry> = audit.toList()

    /** Effective scope = declared scope + user-granted additions. */
    fun effectiveScope(agentId: String): Set<String> {
        val declared = network.agent(agentId)?.permissionScope ?: emptySet()
        return declared + (userGrantedScopes[agentId] ?: emptySet())
    }

    /**
     * The one gate every consequential/sensitive action passes through.
     * Order matters: policy refusal and NOT_CONFIGURED beat scope, and
     * consequential permissions need fresh confirmation even in scope.
     */
    fun check(request: PermissionRequest, atEpochMs: Long = 0L): PermissionDecision {
        val permission = PermissionRegistry.permission(request.permissionId)
        val decision = when {
            permission == null -> PermissionDecision.DENIED_UNKNOWN_PERMISSION
            permission.availability == Availability.REFUSED_BY_POLICY ->
                PermissionDecision.DENIED_BY_POLICY
            permission.availability == Availability.NOT_CONFIGURED ->
                PermissionDecision.NOT_CONFIGURED
            request.permissionId !in effectiveScope(request.agentId) &&
                !request.userConfirmedThisAction ->
                // Out of scope: confirmation for one action can still
                // authorize that single consequential action below.
                PermissionDecision.DENIED_OUT_OF_SCOPE
            permission.alwaysConfirm && !request.userConfirmedThisAction ->
                PermissionDecision.NEEDS_USER_CONFIRMATION
            request.permissionId !in effectiveScope(request.agentId) &&
                permission.risk != PermissionRisk.CONSEQUENTIAL ->
                // A one-off confirmation does not widen standing scope
                // for non-consequential permissions either; the user
                // must grant the scope explicitly.
                PermissionDecision.DENIED_OUT_OF_SCOPE
            else -> PermissionDecision.ALLOWED
        }
        audit += AuditEntry(
            agentId = request.agentId,
            permissionId = request.permissionId,
            actionSummary = request.actionSummary,
            decision = decision,
            atEpochMs = atEpochMs,
        )
        return decision
    }

    /**
     * Widen an agent's scope. ONLY callable with explicit user approval;
     * [requestedByAgentId] exists so self-grants are refused in code,
     * not just by convention. Consequential and policy-refused
     * permissions can never become standing scope.
     */
    fun grantScope(
        agentId: String,
        permissionId: String,
        userApproved: Boolean,
        requestedByAgentId: String = "",
        atEpochMs: Long = 0L,
    ): Boolean {
        val permission = PermissionRegistry.permission(permissionId)
        val allowed = userApproved &&
            requestedByAgentId != agentId &&
            permission != null &&
            permission.availability == Availability.AVAILABLE &&
            permission.risk != PermissionRisk.CONSEQUENTIAL &&
            network.agent(agentId) != null
        if (allowed) {
            userGrantedScopes.getOrPut(agentId) { mutableSetOf() } += permissionId
        }
        audit += AuditEntry(
            agentId = agentId,
            permissionId = permissionId,
            actionSummary = "scope grant requested" +
                if (requestedByAgentId.isNotBlank()) " by $requestedByAgentId" else " by user",
            decision = if (allowed) PermissionDecision.ALLOWED
            else PermissionDecision.DENIED_OUT_OF_SCOPE,
            atEpochMs = atEpochMs,
        )
        return allowed
    }

    /** User narrows scope again (revoke a previous grant). */
    fun revokeScope(agentId: String, permissionId: String): Boolean =
        userGrantedScopes[agentId]?.remove(permissionId) == true

    /**
     * Minimum-permissions report: for each agent, its effective scope,
     * flagging any standing consequential permission (should be none)
     * and permissions the agent declares but never used in audit.
     */
    fun minimumPermissionsReport(): List<AgentPermissionReport> {
        val usedByAgent = audit
            .filter { it.decision == PermissionDecision.ALLOWED }
            .groupBy { it.agentId }
            .mapValues { (_, entries) -> entries.map { it.permissionId }.toSet() }
        return network.allAgents().map { agent ->
            val scope = effectiveScope(agent.id)
            AgentPermissionReport(
                agentId = agent.id,
                displayName = agent.displayName,
                effectiveScope = scope.sorted(),
                standingConsequential = scope
                    .intersect(PermissionRegistry.consequentialIds()).sorted(),
                unusedScope = (scope - (usedByAgent[agent.id] ?: emptySet())).sorted(),
            )
        }
    }
}

data class AgentPermissionReport(
    val agentId: String,
    val displayName: String,
    val effectiveScope: List<String>,
    /** Must always be empty; non-empty is a governance bug to surface. */
    val standingConsequential: List<String>,
    /** Scope never exercised — candidates for the user to revoke. */
    val unusedScope: List<String>,
) {
    fun render(): String = buildString {
        append("$displayName: scope=${effectiveScope.joinToString().ifBlank { "none" }}")
        if (standingConsequential.isNotEmpty()) {
            append(" WARNING standing consequential: ${standingConsequential.joinToString()}")
        }
        if (unusedScope.isNotEmpty()) {
            append(" unused: ${unusedScope.joinToString()}")
        }
    }
}
