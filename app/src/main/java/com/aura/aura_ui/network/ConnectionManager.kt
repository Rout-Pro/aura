package com.aura.aura_ui.network

import com.aura.aura_ui.utils.AgentLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.pow

sealed class ConnectionState {
    data object Disconnected : ConnectionState()
    data object Connecting : ConnectionState()
    data class Connected(val serverUrl: String) : ConnectionState()
    data class Reconnecting(val attempt: Int, val delayMs: Long) : ConnectionState()
    data object Stopped : ConnectionState()
}

@Singleton
class ConnectionManager @Inject constructor() {

    companion object {
        private const val WS_PATH = "/ws/device"
        private const val PING_INTERVAL_MS = 20_000L
        private const val PONG_TIMEOUT_MS = 12_000L
        private const val INITIAL_BACKOFF_MS = 1_000L
        private const val MAX_BACKOFF_MS = 30_000L

        /** Offline queue ceiling; beyond it the oldest message is dropped. */
        private const val MAX_QUEUED_MESSAGES = 256

        /**
         * Reconnect ceiling. A permanently-down legacy backend must not keep
         * the radio waking every 30 s forever; after this many attempts the
         * manager parks in Disconnected until start()/updateServerUrl() is
         * called again (unlock, settings change, service restart).
         */
        private const val MAX_RECONNECT_ATTEMPTS = 12

        private const val MAX_MESSAGE_CHARS = 256_000
    }

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    var onMessage: ((String) -> Unit)? = null

    // Bounded, drop-oldest: while the legacy backend is unreachable every
    // send() used to queue forever (UNLIMITED), so a long outage grew memory
    // without limit and then replayed a stale burst on reconnect. 256 recent
    // messages is far beyond any real device-control burst.
    private val messageQueue = Channel<String>(
        capacity = MAX_QUEUED_MESSAGES,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )
    private val reconnectAttempt = AtomicInteger(0)

    private val internalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var serverUrl: String = ""
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null
    private var lastActivityMs: Long = 0L

    private val wsClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(PING_INTERVAL_MS, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    fun start(serverUrl: String) {
        if (!isUsableServerUrl(serverUrl)) {
            AgentLogger.Net.w("Refusing to connect: server URL is blank or not http(s)/ws(s)")
            _state.value = ConnectionState.Disconnected
            return
        }
        this.serverUrl = serverUrl.trim()
        reconnectAttempt.set(0)
        if (_state.value == ConnectionState.Stopped) {
            _state.value = ConnectionState.Disconnected
        }
        connect()
    }

    fun updateServerUrl(newUrl: String) {
        if (!isUsableServerUrl(newUrl)) {
            AgentLogger.Net.w("Ignoring unusable server URL update")
            return
        }
        serverUrl = newUrl.trim()
        AgentLogger.Net.i("Server URL updated — reconnecting")
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        webSocket?.close(1001, "URL changed")
        webSocket = null
        if (_state.value != ConnectionState.Stopped) {
            _state.value = ConnectionState.Disconnected
        }
        reconnectAttempt.set(0)
        connect()
    }

    fun send(message: String): Boolean {
        if (message.length > MAX_MESSAGE_CHARS) {
            AgentLogger.Net.w("Refusing oversized WS message (${message.length} chars)")
            return false
        }
        val ws = webSocket
        return if (ws != null && _state.value is ConnectionState.Connected) {
            val ok = ws.send(message)
            if (!ok) messageQueue.trySend(message)
            ok
        } else {
            messageQueue.trySend(message).isSuccess
        }
    }

    fun stop() {
        AgentLogger.Net.i("ConnectionManager stopping")
        reconnectJob?.cancel()
        heartbeatJob?.cancel()
        webSocket?.close(1000, "Service stopped")
        webSocket = null
        _state.value = ConnectionState.Stopped
    }

    private fun connect() {
        if (_state.value == ConnectionState.Stopped) return
        // Duplicate-start guard: start()/updateServerUrl()/reconnect can race
        // (service onStartCommand + pref listener + failure callback), and
        // each unguarded connect() opened another WebSocket whose callbacks
        // then fought over state and scheduled competing reconnects.
        if (webSocket != null &&
            (_state.value == ConnectionState.Connecting ||
                _state.value is ConnectionState.Connected)
        ) {
            return
        }

        val wsUrl = serverUrl
            .replace("http://", "ws://")
            .replace("https://", "wss://")
            .trimEnd('/') + WS_PATH

        val attempt = reconnectAttempt.get()
        AgentLogger.Net.i("Connecting to legacy backend (attempt $attempt)")
        _state.value = ConnectionState.Connecting

        val request = try {
            Request.Builder().url(wsUrl).build()
        } catch (e: IllegalArgumentException) {
            // A malformed stored URL must degrade to Disconnected, not crash
            // whichever thread happened to call start().
            AgentLogger.Net.w("Invalid server URL: ${e.javaClass.simpleName}")
            _state.value = ConnectionState.Disconnected
            return
        }

        webSocket = wsClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                AgentLogger.Net.i("WebSocket connected")
                reconnectAttempt.set(0)
                lastActivityMs = System.currentTimeMillis()
                _state.value = ConnectionState.Connected(serverUrl)
                internalScope.launch { drainQueue(webSocket) }
                startHeartbeatMonitor(webSocket)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                lastActivityMs = System.currentTimeMillis()
                onMessage?.invoke(text)
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                AgentLogger.Net.w("Peer closing: $code $reason")
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                AgentLogger.Net.w("WebSocket closed: $code")
                val wasCurrent = this@ConnectionManager.webSocket === webSocket
                if (wasCurrent) {
                    this@ConnectionManager.webSocket = null
                }
                // A stale socket (replaced by updateServerUrl) closing late
                // must not cancel the live socket's heartbeat or schedule a
                // competing reconnect.
                if (!wasCurrent) return
                heartbeatJob?.cancel()
                if (_state.value == ConnectionState.Stopped) {
                    _state.value = ConnectionState.Stopped
                } else {
                    scheduleReconnect()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                AgentLogger.Net.e("WebSocket failure: ${t.javaClass.simpleName}")
                val wasCurrent = this@ConnectionManager.webSocket === webSocket
                if (wasCurrent) {
                    this@ConnectionManager.webSocket = null
                }
                if (!wasCurrent) return
                heartbeatJob?.cancel()
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (_state.value == ConnectionState.Stopped) return

        val attempt = reconnectAttempt.incrementAndGet()
        if (attempt > MAX_RECONNECT_ATTEMPTS) {
            AgentLogger.Net.w(
                "Legacy backend unreachable after $MAX_RECONNECT_ATTEMPTS attempts — " +
                    "parking until the next explicit start",
            )
            _state.value = ConnectionState.Disconnected
            return
        }
        val baseDelayMs = min(
            (INITIAL_BACKOFF_MS * 2.0.pow((attempt - 1).toDouble())).toLong(),
            MAX_BACKOFF_MS,
        )
        // Jitter so a fleet of installs does not reconnect in lockstep.
        val delayMs = baseDelayMs + (baseDelayMs / 4 * Math.random()).toLong()

        AgentLogger.Net.i("Reconnecting in ${delayMs}ms (attempt $attempt)")
        _state.value = ConnectionState.Reconnecting(attempt, delayMs)

        reconnectJob?.cancel()
        reconnectJob = internalScope.launch {
            delay(delayMs)
            if (isActive && _state.value !is ConnectionState.Stopped) {
                connect()
            }
        }
    }

    private fun startHeartbeatMonitor(ws: WebSocket) {
        // Liveness is OkHttp's job: pingInterval sends protocol pings and a
        // missing pong fails the socket via onFailure. The old monitor
        // killed any connection with no *application* message for 32 s —
        // i.e. every healthy idle connection, forever, in a reconnect loop.
        heartbeatJob?.cancel()
        heartbeatJob = null
    }

    /** http(s)/ws(s) with a host; anything else never reaches OkHttp. Pure. */
    internal fun isUsableServerUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.length > 2_048) return false
        val lower = trimmed.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://") &&
            !lower.startsWith("ws://") && !lower.startsWith("wss://")
        ) {
            return false
        }
        val host = trimmed.substringAfter("://").substringBefore('/').substringBefore('?')
        return host.isNotBlank() && host.none { it.isWhitespace() }
    }

    private suspend fun drainQueue(ws: WebSocket) {
        var msg = messageQueue.tryReceive().getOrNull()
        while (msg != null) {
            ws.send(msg)
            msg = messageQueue.tryReceive().getOrNull()
        }
    }
}
