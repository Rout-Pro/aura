package com.aura.aura_ui.services

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.aura.aura_ui.R
import com.aura.aura_ui.overlay.AssistActivity
import com.aura.aura_ui.overlay.AuraOverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings tile: "Aura — Baat karo".
 *
 * Tap behaviour is a plain toggle, like every other QS tile:
 * - No session running → start one. The tap goes through [AssistActivity]
 *   via startActivityAndCollapse (the same bounce the assist gesture and the
 *   launcher shortcut use), so the overlay's foreground-service start is
 *   foreground-eligible on Android 12+ and the microphone FGS type is claimed
 *   from an Activity on Android 14+, instead of a background TileService
 *   start that the system can refuse. AssistActivity also owns the
 *   no-overlay-permission fallback (lands on Home), so a tile tap never
 *   silently does nothing.
 * - Session active (Listening/Thinking/Speaking/Acting/Verifying) → end it,
 *   through the exact same [VoiceSessionControls.endSession] path as the
 *   notification's End button.
 *
 * State comes from [VoiceStatusRegistry.status]: anything but Idle renders
 * STATE_ACTIVE with the phase as the subtitle, Idle renders STATE_INACTIVE
 * with "Baat karo". [VoiceStatusRegistry] calls [requestUpdate] on every
 * phase change, and while the panel is open (onStartListening..
 * onStopListening) the tile also collects the flow directly, so it never
 * shows a stale phase.
 */
class AuraTileService : TileService() {

    private var listenScope: CoroutineScope? = null
    private var collectJob: Job? = null

    override fun onTileAdded() {
        super.onTileAdded()
        refreshTile(VoiceStatusRegistry.status.value)
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshTile(VoiceStatusRegistry.status.value)
        // Panel is open: follow phase changes live until it closes.
        collectJob?.cancel()
        val scope = listenScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Main)
            .also { listenScope = it }
        collectJob = scope.launch {
            VoiceStatusRegistry.status.collect { refreshTile(it) }
        }
    }

    override fun onStopListening() {
        collectJob?.cancel()
        collectJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        collectJob?.cancel()
        listenScope?.cancel()
        listenScope = null
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val status = VoiceStatusRegistry.status.value
        if (status != AuraStatus.Idle) {
            // Active tile tapped = stop, QS-toggle style. No unlock needed:
            // ending a session exposes nothing.
            Log.i(TAG, "Tile tap while $status — ending voice session")
            VoiceSessionControls.endSession()
            // Optimistic inactive render; the registry's Idle transition
            // (via requestUpdate) confirms it a moment later.
            refreshTile(AuraStatus.Idle)
            return
        }
        Log.i(TAG, "Tile tap while idle — starting voice session")
        if (isLocked) {
            // Starting the mic/panel needs the unlocked phone; the system
            // shows the lock prompt and runs this only after unlock.
            unlockAndRun { startSession() }
        } else {
            startSession()
        }
    }

    private fun startSession() {
        val intent = Intent(this, AssistActivity::class.java).apply {
            putExtra("source", "qs_tile")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                // Android 14+: startActivityAndCollapse takes a PendingIntent.
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    REQUEST_CODE,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }.onFailure { Log.w(TAG, "startActivityAndCollapse failed", it) }.isSuccess
        if (!started) {
            // Last resort: the direct overlay path. startSafely inside
            // showAndListen degrades instead of crashing if the background
            // FGS start is refused.
            AuraOverlayService.showAndListen(this, source = "qs_tile")
        }
    }

    private fun refreshTile(status: AuraStatus) {
        val tile = qsTile ?: return
        val active = status != AuraStatus.Idle
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Aura"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_qs_aura)
        val subtitle = when (status) {
            AuraStatus.Idle -> "Baat karo"
            AuraStatus.Listening -> "Sun rahi hai"
            AuraStatus.Thinking -> "Soch rahi hai"
            AuraStatus.Speaking -> "Bol rahi hai"
            AuraStatus.Acting -> "Kaam kar rahi hai"
            AuraStatus.Verifying -> "Check kar rahi hai"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.contentDescription =
                if (active) "Aura, $subtitle. Tap karke band karo"
                else "Aura, baat karo"
            tile.stateDescription = subtitle
        }
        tile.updateTile()
    }

    companion object {
        private const val TAG = "AuraTileService"
        private const val REQUEST_CODE = 7101

        /**
         * Ask the system to rebind the tile so [onStartListening] re-renders
         * the current phase. No-op when the tile is not added to the panel;
         * never throws (called from [VoiceStatusRegistry] on every change).
         */
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(
                    context,
                    ComponentName(context, AuraTileService::class.java),
                )
            }.onFailure { Log.w(TAG, "requestListeningState failed", it) }
        }
    }
}
