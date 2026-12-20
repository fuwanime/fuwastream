package com.fuwanime.data.nobar

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

/** Sliding window: at most [max] sends per [windowMs]. Mirrors the server limit (5 per 10 s) so the user sees it before the server drops. */
class ChatLimiter(private val max: Int = 5, private val windowMs: Long = 10_000) {
    private val times = ArrayDeque<Long>()
    @Synchronized fun tryAcquire(nowMs: Long): Boolean {
        while (times.isNotEmpty() && nowMs - times.first() >= windowMs) times.removeFirst()
        if (times.size >= max) return false
        times.addLast(nowMs)
        return true
    }
}

data class Reaction(val from: String, val index: Int)

/**
 * The app's single watch-party room. [host] is the bare server host (null = feature off); [profile] gives name and border id.
 * [secure] is false only in tests that talk to a local MockWebServer.
 */
class NobarSession(
    private val http: OkHttpClient,
    private val host: () -> String?,
    private val deviceId: suspend () -> String,
    private val profile: suspend () -> Pair<String, String?>,
    private val scope: CoroutineScope,
    private val secure: Boolean = true,
    private val now: () -> Long = System::currentTimeMillis,
) {
    val clock = NobarClock()
    private val client = NobarClient(http, scope, clock, now)
    private val limiter = ChatLimiter()
    private val seq = AtomicLong()

    val connection: StateFlow<Connection> = client.connection
    private val _code = MutableStateFlow<String?>(null)
    val code: StateFlow<String?> = _code
    private val _members = MutableStateFlow<List<RoomMember>>(emptyList())
    val members: StateFlow<List<RoomMember>> = _members
    private val _chat = MutableStateFlow<List<ChatLine>>(emptyList())
    val chat: StateFlow<List<ChatLine>> = _chat
    private val _state = MutableStateFlow<RoomState?>(null)
    val remoteState: StateFlow<RoomState?> = _state
    private val _isHost = MutableStateFlow(false)
    val isHost: StateFlow<Boolean> = _isHost
    private val _everyone = MutableStateFlow(false)
    val everyoneCanControl: StateFlow<Boolean> = _everyone
    private val _public = MutableStateFlow(false)
    /** True while the host has listed this room in the public room list. */
    val isPublic: StateFlow<Boolean> = _public
    private val _me = MutableStateFlow<String?>(null)
    /** This device's id once the server has welcomed it. */
    val me: StateFlow<String?> = _me
    private val _reactions = MutableSharedFlow<Reaction>(extraBufferCapacity = 16)
    val reactions: SharedFlow<Reaction> = _reactions
    /** Server error codes: full, rate, notfound, bad. */
    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors

    init { scope.launch { client.messages.collect(::onMessage) } }

    fun serverNow(): Long = clock.serverNow(now())

    /** Creates a room on the server and joins it as host. [public] lists it in the public room list right away. Null when the feature is off or the request fails. */
    suspend fun create(public: Boolean = false): String? {
        val h = host() ?: return null
        val code = withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder().url("${if (secure) "https" else "http"}://$h/room").post("".toRequestBody()).build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use null
                    RoomCode.normalize(JSONObject(res.body.string().take(NobarProtocol.MAX_FRAME)).optString("code"))
                }
            } catch (e: Exception) { null }
        } ?: return null
        return if (open(code, create = true, public = public)) code else null
    }

    /** Joins an existing room; false when [code] is not a valid room code or the feature is off. */
    suspend fun join(code: String): Boolean {
        val c = RoomCode.normalize(code) ?: return false
        return open(c, create = false)
    }

    /** Rooms the host opened to the public; empty when the feature is off or the request fails. */
    suspend fun publicRooms(): List<PublicRoom> {
        val h = host() ?: return emptyList()
        return withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder().url("${if (secure) "https" else "http"}://$h/rooms").get().build()
                http.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@use emptyList()
                    NobarProtocol.decodePublicRooms(res.body.string().take(NobarProtocol.MAX_FRAME))
                }
            } catch (e: Exception) { emptyList() }
        }
    }

    private suspend fun open(code: String, create: Boolean, public: Boolean = false): Boolean {
        val h = host() ?: return false
        reset()
        val id = deviceId()
        val (name, border) = profile()
        _code.value = code
        var first = true
        client.connect("${if (secure) "wss" else "ws"}://$h/room/$code") {
            // host/public only on the first hello: a reconnect must not claim the room again.
            val creator = create && first
            first = false
            ClientMsg.Hello(id, name.trim().ifBlank { "Tamu" }.take(NobarProtocol.MAX_NAME), border, host = creator, public = creator && public)
        }
        return true
    }

    fun leave() {
        client.close()
        reset()
    }

    private fun reset() {
        _code.value = null; _members.value = emptyList(); _chat.value = emptyList(); _state.value = null
        _isHost.value = false; _everyone.value = false; _public.value = false; _me.value = null; seq.set(0)
    }

    /** Also stored as the current state (authored by this device), so the sync loop never chases an older state the server did not echo back. */
    fun sendState(playing: Boolean, posMs: Long, episodeId: String, animeId: String, title: String? = null) {
        val n = seq.incrementAndGet()
        if (client.send(ClientMsg.State(playing, posMs, episodeId, animeId, n, title))) _state.value = RoomState(playing, posMs, episodeId, animeId, n, _me.value, serverNow(), title)
    }

    @Volatile private var holdUntil = 0L

    /** Called before the player route is replaced by another episode's route, so that exit does not count as leaving the room. */
    fun holdOnExit() { holdUntil = now() + 3_000 }

    /** Leave when the player closes, unless [holdOnExit] announced a hand-over to the next player route. */
    fun leaveOnExit() { if (now() >= holdUntil) leave() }

    /** False when the text is blank, too long or over the local rate limit (5 per 10 s). Longer text is rejected, not cut. */
    fun chat(text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty() || t.length > NobarProtocol.MAX_CHAT || !limiter.tryAcquire(now())) return false
        return client.send(ClientMsg.Chat(t))
    }

    fun react(index: Int) {
        if (index in 0 until NobarProtocol.REACTIONS) client.send(ClientMsg.React(index))
    }

    fun setEveryoneCanControl(on: Boolean) {
        if (_isHost.value) client.send(ClientMsg.Control(on))
    }

    /** Opens (true) or hides (false) this room in the public room list; the server ignores it for non-hosts. */
    fun setPublic(on: Boolean) {
        if (_isHost.value) client.send(ClientMsg.Public(on))
    }

    private fun onMessage(m: ServerMsg) {
        when (m) {
            is ServerMsg.Welcome -> {
                // Room contents first, host flag last: observers waiting on isHost then see the members too.
                _me.value = m.you; _everyone.value = m.everyone; _public.value = m.isPublic
                _members.value = m.members; _chat.value = m.chat.takeLast(MAX_CHAT_KEPT); _state.value = m.state
                _isHost.value = m.you == m.host
            }
            is ServerMsg.State -> _state.value = m.state
            is ServerMsg.Chat -> _chat.update { (it + m.line).takeLast(MAX_CHAT_KEPT) }
            is ServerMsg.React -> _reactions.tryEmit(Reaction(m.from, m.index))
            is ServerMsg.Members -> { _members.value = m.members; _isHost.value = m.members.any { it.host && it.id == _me.value } }
            is ServerMsg.Control -> _everyone.value = m.everyone
            is ServerMsg.Public -> _public.value = m.on
            is ServerMsg.Error -> {
                _errors.tryEmit(m.code)
                if (m.code == "notfound" || m.code == "full") leave()
            }
            is ServerMsg.Pong -> Unit
        }
    }

    companion object { const val MAX_CHAT_KEPT = 50 }
}
