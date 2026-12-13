package com.aura.aura_ui.mcp

import android.content.Context
import android.content.Intent
import android.os.Build
import com.aura.aura_ui.services.AssistantForegroundService
import com.aura.mcp.McpServerHealth
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-global mirror of [McpServerHealth].
 *
 * Why a registry and not just reading from [com.aura.mcp.McpServerController]?
 *   - The controller is owned by [AssistantForegroundService], which can die.
 *     When it dies the controller instance is gone but its `health` StateFlow
 *     stops being collected — UI loses its signal at the worst possible time.
 *   - Compose screens live in [com.aura.aura_ui.MainActivity], a different
 *     foreground concern. They have no clean way to reach into another
 *     service's private fields.
 *   - Same pattern is already used by `McpAuditRegistry.INSTANCE` for the
 *     audit log → keeps the architecture consistent.
 *
 * The service writes; screens read. When the service dies it publishes
 * [McpServerHealth.Stopped] in onDestroy so the UI is never lying.
 */
object McpHealthRegistry {

    private val _health = MutableStateFlow<McpServerHealth>(McpServerHealth.Stopped)
    val health: StateFlow<McpServerHealth> = _health.asStateFlow()

    private val _webRtcApprovalRequest = MutableStateFlow<com.aura.mcp.WebRtcApprovalRequest?>(null)
    val webRtcApprovalRequest: StateFlow<com.aura.mcp.WebRtcApprovalRequest?> = _webRtcApprovalRequest.asStateFlow()

    fun publish(state: McpServerHealth) {
        _health.value = state
    }

    fun publishApprovalRequest(request: com.aura.mcp.WebRtcApprovalRequest?) {
        _webRtcApprovalRequest.value = request
    }

    // ── Control intents — UI calls these; the service handles them ──────────
    // Keeping the wiring on this object means screens don't have to know
    // anything about Intent / startForegroundService boilerplate.

    fun requestStartWebRtc(context: Context) {
        sendIntent(context, AssistantForegroundService.ACTION_MCP_START_WEBRTC)
    }

    fun requestStop(context: Context) {
        sendIntent(context, AssistantForegroundService.ACTION_MCP_STOP)
    }

    fun requestRestart(context: Context) {
        sendIntent(context, AssistantForegroundService.ACTION_MCP_RESTART)
    }

    /** MCP Center "New Code": rotate the pairing PIN; the new one arrives via [health]. */
    fun requestNewPin(context: Context) {
        sendIntent(context, AssistantForegroundService.ACTION_MCP_NEW_PIN)
    }

    /**
     * True when this phone currently has a LAN IPv4 address a computer could pair over
     * (Wi-Fi, hotspot, USB tethering, VPN such as Tailscale) — the same test the
     * transport uses for `Listening.reachableAddresses` (`LanNetwork.lanAddresses`):
     * up, non-loopback, non-cellular interfaces with a private IPv4 address.
     *
     * The screen needs this while the server is Stopped, when [health] carries no
     * addresses, so the Wi-Fi warning can show before the user even starts the server.
     * While Listening, prefer `reachableAddresses` — that is the transport's own view.
     */
    fun hasLanAddress(context: Context): Boolean = runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        @Suppress("DEPRECATION") // mirrors LanNetwork.cellularInterfaces
        val cellular = cm?.allNetworks?.mapNotNull { n ->
            val caps = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
            if (!caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return@mapNotNull null
            }
            cm.getLinkProperties(n)?.interfaceName
        }?.toSet().orEmpty()
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && it.name !in cellular }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<java.net.Inet4Address>()
            .mapNotNull { it.hostAddress }
            .any(com.aura.mcp.lan.LanPolicy::isLanIpv4)
    }.getOrDefault(false)

    private fun sendIntent(context: Context, action: String) {
        val intent = Intent(context, AssistantForegroundService::class.java).apply {
            this.action = action
        }
        com.aura.aura_ui.compat.ForegroundServiceCompat.startSafely(context, intent)
    }
}
