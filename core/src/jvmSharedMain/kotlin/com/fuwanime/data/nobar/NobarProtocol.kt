package com.fuwanime.data.nobar

import org.json.JSONArray
import org.json.JSONObject

/**
 * Watch-party wire protocol: one JSON object per WebSocket text frame, discriminated by "t".
 * The Cloudflare room server (server/nobar) mirrors this file. Endpoint: wss://HOST/room/CODE; create = POST https://HOST/room -> {"code":"ABC123"}; public list = GET https://HOST/rooms.
 *
 * client -> server
 *   hello   {"t":"hello","id":deviceId,"name":str(<=16),"border":borderId?,"host":bool,"public":bool?}   first frame; host=true only for the creator; public=true opens a public room
 *   state   {"t":"state","playing":bool,"pos":ms,"ep":episodeId,"anime":animeId,"title":str?,"seq":n}  host (or anyone when everyone=true)
 *   chat    {"t":"chat","text":str(<=150)}
 *   react   {"t":"react","e":index(0..5)}
 *   ping    {"t":"ping","c":clientMs}
 *   control {"t":"control","everyone":bool}                                                host only
 *   public  {"t":"public","on":bool}                                                       host only: list or hide the room
 * server -> client
 *   welcome {"t":"welcome","you":id,"host":id,"everyone":bool,"public":bool,"members":[member],"chat":[chat],"state":state|null,"now":serverMs}
 *   state   {"t":"state","playing":bool,"pos":ms,"ep":str,"anime":str,"title":str|null,"seq":n,"by":id,"at":serverMs}   "at" = server time when pos was true
 *   chat    {"t":"chat","from":id,"name":str,"text":str,"at":serverMs}
 *   react   {"t":"react","from":id,"e":n}
 *   members {"t":"members","members":[{"id","name","border"?,"host":bool}]}
 *   control {"t":"control","everyone":bool}
 *   public  {"t":"public","on":bool}
 *   pong    {"t":"pong","c":clientMs,"s":serverMs}
 *   error   {"t":"error","code":"full|rate|notfound|bad"}
 * chat and react are broadcast to every member including the sender; state goes to the other members (the sender already knows it).
 * GET /rooms -> {"rooms":[{"code","host","members","anime"?,"episode"?,"title"?,"at"}]} (public rooms only).
 */
data class RoomMember(val id: String, val name: String, val border: String?, val host: Boolean)

/** [by] and [at] are set by the server on broadcast; clients leave them default when sending. */
data class RoomState(val playing: Boolean, val posMs: Long, val episodeId: String, val animeId: String, val seq: Long, val by: String? = null, val atMs: Long = 0, val title: String? = null)

data class ChatLine(val from: String, val name: String, val text: String, val atMs: Long)

/** One entry of GET /rooms: a public room anyone may join from the list. */
data class PublicRoom(
    val code: String,
    val host: String,
    val members: Int,
    val animeId: String?,
    val episodeId: String?,
    val title: String?,
    val atMs: Long,
)

sealed interface ClientMsg {
    data class Hello(val id: String, val name: String, val border: String?, val host: Boolean, val public: Boolean = false) : ClientMsg
    data class State(val playing: Boolean, val posMs: Long, val episodeId: String, val animeId: String, val seq: Long, val title: String? = null) : ClientMsg
    data class Chat(val text: String) : ClientMsg
    data class React(val index: Int) : ClientMsg
    data class Ping(val clientMs: Long) : ClientMsg
    data class Control(val everyone: Boolean) : ClientMsg
    data class Public(val on: Boolean) : ClientMsg
}

sealed interface ServerMsg {
    data class Welcome(val you: String, val host: String, val everyone: Boolean, val members: List<RoomMember>, val chat: List<ChatLine>, val state: RoomState?, val now: Long, val isPublic: Boolean = false) : ServerMsg
    data class State(val state: RoomState) : ServerMsg
    data class Chat(val line: ChatLine) : ServerMsg
    data class React(val from: String, val index: Int) : ServerMsg
    data class Members(val members: List<RoomMember>) : ServerMsg
    data class Control(val everyone: Boolean) : ServerMsg
    data class Public(val on: Boolean) : ServerMsg
    data class Pong(val clientMs: Long, val serverMs: Long) : ServerMsg
    data class Error(val code: String) : ServerMsg
}

object NobarProtocol {
    const val MAX_FRAME = 64 * 1024
    const val MAX_CHAT = 150
    const val MAX_NAME = 16
    const val REACTIONS = 6
    const val MAX_PUBLIC_ROOMS = 200
    private val ERROR_CODES = setOf("full", "rate", "notfound", "bad")

    fun encode(m: ClientMsg): String = JSONObject().apply {
        when (m) {
            is ClientMsg.Hello -> { put("t", "hello"); put("id", m.id); put("name", m.name); m.border?.let { put("border", it) }; put("host", m.host); if (m.public) put("public", true) }
            is ClientMsg.State -> { put("t", "state"); put("playing", m.playing); put("pos", m.posMs); put("ep", m.episodeId); put("anime", m.animeId); m.title?.takeIf { it.isNotBlank() }?.let { put("title", it) }; put("seq", m.seq) }
            is ClientMsg.Chat -> { put("t", "chat"); put("text", m.text) }
            is ClientMsg.React -> { put("t", "react"); put("e", m.index) }
            is ClientMsg.Ping -> { put("t", "ping"); put("c", m.clientMs) }
            is ClientMsg.Control -> { put("t", "control"); put("everyone", m.everyone) }
            is ClientMsg.Public -> { put("t", "public"); put("on", m.on) }
        }
    }.toString()

    /** Null for anything oversize, not a JSON object, of unknown type, or with a missing or wrongly typed field. */
    fun decode(text: String): ServerMsg? {
        if (text.length > MAX_FRAME) return null
        return try {
            val o = JSONObject(text)
            when (o.str("t")) {
                "welcome" -> {
                    val st = o.opt("state")
                    ServerMsg.Welcome(
                        o.str("you")!!, o.str("host")!!, o.bool("everyone")!!,
                        o.list("members") { member(it) }!!, o.list("chat") { chat(it) }!!,
                        if (st == null || st == JSONObject.NULL) null else state(st as? JSONObject ?: return null)!!,
                        o.long("now")!!,
                        // Servers before public rooms omit the flag.
                        isPublic = o.bool("public") ?: false,
                    )
                }
                "state" -> ServerMsg.State(state(o)!!)
                "chat" -> ServerMsg.Chat(chat(o)!!)
                "react" -> ServerMsg.React(o.str("from")!!, o.int("e")!!)
                "members" -> ServerMsg.Members(o.list("members") { member(it) }!!)
                "control" -> ServerMsg.Control(o.bool("everyone")!!)
                "public" -> ServerMsg.Public(o.bool("on")!!)
                "pong" -> ServerMsg.Pong(o.long("c")!!, o.long("s")!!)
                "error" -> ServerMsg.Error(o.str("code")!!.takeIf { it in ERROR_CODES }!!)
                else -> null
            }
        } catch (e: Exception) { // JSONException or a missing field (NPE): malformed input is dropped, never thrown
            null
        }
    }

    /** Parses GET /rooms. Malformed entries are dropped; null/anything unusable yields an empty list. */
    fun decodePublicRooms(text: String): List<PublicRoom> {
        if (text.length > MAX_FRAME) return emptyList()
        return try {
            val arr = JSONObject(text).optJSONArray("rooms") ?: return emptyList()
            if (arr.length() > MAX_PUBLIC_ROOMS) return emptyList()
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val code = RoomCode.normalize(o.str("code").orEmpty()) ?: return@mapNotNull null
                PublicRoom(
                    code = code,
                    host = o.str("host").orEmpty().take(NobarProtocol.MAX_NAME),
                    members = o.int("members") ?: 0,
                    animeId = o.str("anime")?.takeIf { it.isNotBlank() },
                    episodeId = o.str("episode")?.takeIf { it.isNotBlank() },
                    title = o.str("title")?.takeIf { it.isNotBlank() },
                    atMs = o.long("at") ?: 0,
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun state(o: JSONObject) = RoomState(o.bool("playing")!!, o.long("pos")!!, o.str("ep")!!, o.str("anime")!!, o.long("seq")!!, o.str("by"), o.long("at") ?: 0, o.str("title"))
    private fun chat(o: JSONObject) = ChatLine(o.str("from")!!, o.str("name")!!, o.str("text")!!, o.long("at")!!)
    private fun member(o: JSONObject) = RoomMember(o.str("id")!!, o.str("name")!!, o.str("border"), o.bool("host")!!)

    private fun JSONObject.str(k: String) = opt(k) as? String
    private fun JSONObject.bool(k: String) = opt(k) as? Boolean
    private fun JSONObject.long(k: String) = (opt(k) as? Number)?.toLong()
    private fun JSONObject.int(k: String) = (opt(k) as? Number)?.toInt()
    private fun <T> JSONObject.list(k: String, f: (JSONObject) -> T): List<T>? {
        val a = opt(k) as? JSONArray ?: return null
        if (a.length() > 200) return null
        return List(a.length()) { f(a.getJSONObject(it)) }
    }
}
