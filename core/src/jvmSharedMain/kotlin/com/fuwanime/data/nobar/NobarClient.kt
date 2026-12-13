package com.fuwanime.data.nobar

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

enum class Connection { IDLE, CONNECTING, CONNECTED, RECONNECTING }

/** One room socket: reconnects with 1/2/4/8 s backoff, re-sends hello each time, and feeds ping samples to [clock]. */
class NobarClient(
    http: OkHttpClient,
    private val scope: CoroutineScope,
    private val clock: NobarClock,
    private val now: () -> Long = System::currentTimeMillis,
) {
    // The socket has no read timeout (a quiet room is normal) and no OkHttp ping: this class pings itself and measures the clock.
    private val http = http.newBuilder().readTimeout(0, java.util.concurrent.TimeUnit.MILLISECONDS).pingInterval(0, java.util.concurrent.TimeUnit.MILLISECONDS).build()
    private val _connection = MutableStateFlow(Connection.IDLE)
    val connection: StateFlow<Connection> = _connection
    private val _messages = MutableSharedFlow<ServerMsg>(extraBufferCapacity = 64)
    /** Everything the server sends except pongs, which only feed the clock. */
    val messages: SharedFlow<ServerMsg> = _messages

    @Volatile private var socket: WebSocket? = null
    private var job: Job? = null

    /** [hello] is asked again on every reconnect so the caller can drop `host = true` after the room exists. */
    fun connect(url: String, hello: () -> ClientMsg.Hello) {
        close()
        _connection.value = Connection.CONNECTING
        job = scope.launch { run(url, hello) }
    }

    fun send(m: ClientMsg): Boolean = socket?.send(NobarProtocol.encode(m)) ?: false

    fun close() {
        job?.cancel(); job = null
        socket?.close(1000, null); socket = null
        _connection.value = Connection.IDLE
    }

    private suspend fun run(url: String, hello: () -> ClientMsg.Hello) {
        var failures = 0
        while (scope.isActive) {
            val ended = CompletableDeferred<Unit>()
            var opened = false
            val ws = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    opened = true
                    webSocket.send(NobarProtocol.encode(hello()))
                    _connection.value = Connection.CONNECTED
                }
                override fun onMessage(webSocket: WebSocket, text: String) {
                    when (val m = NobarProtocol.decode(text)) {
                        null -> Unit
                        is ServerMsg.Pong -> clock.addSample(m.clientMs, m.serverMs, now())
                        else -> _messages.tryEmit(m)
                    }
                }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(code, null) } // answer the server's close so onClosed fires and we reconnect
                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { ended.complete(Unit) }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { ended.complete(Unit) }
            })
            socket = ws
            val pinger = scope.launch {
                while (true) {
                    delay(if (clock.count < 5) 2_000 else 30_000)
                    if (_connection.value == Connection.CONNECTED) ws.send(NobarProtocol.encode(ClientMsg.Ping(now())))
                }
            }
            ended.await()
            pinger.cancel()
            socket = null
            failures = if (opened) 0 else failures + 1
            _connection.value = Connection.RECONNECTING
            delay(BACKOFF_MS[(failures - 1).coerceIn(0, BACKOFF_MS.size - 1)])
            _connection.value = Connection.CONNECTING
        }
    }

    companion object { val BACKOFF_MS = longArrayOf(1_000, 2_000, 4_000, 8_000) }
}
