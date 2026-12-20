package com.fuwanime

import android.app.Application
import com.fuwanime.data.nobar.ChatLimiter
import com.fuwanime.data.nobar.Connection
import com.fuwanime.data.nobar.NobarSession
import com.fuwanime.data.nobar.PublicRoom
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NobarSessionTest {
    private val server = MockWebServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var session: NobarSession

    /** A minimal room: welcomes the first hello, records every frame it receives. */
    private class Room(val hostId: String = "d1") : WebSocketListener() {
        val received = LinkedBlockingQueue<JSONObject>()
        @Volatile var socket: WebSocket? = null
        override fun onOpen(webSocket: WebSocket, response: Response) { socket = webSocket }
        override fun onMessage(webSocket: WebSocket, text: String) {
            val o = JSONObject(text)
            received.add(o)
            if (o.getString("t") == "hello") webSocket.send(
                """{"t":"welcome","you":"d1","host":"$hostId","everyone":false,"members":[{"id":"d1","name":"Pino","host":true}],"chat":[],"state":null,"now":5000}""",
            )
        }
    }

    @Before fun setUp() {
        server.start()
        session = NobarSession(OkHttpClient(), { "${server.hostName}:${server.port}" }, { "d1" }, { "Pino" to "gold" }, scope, secure = false)
    }

    @After fun tearDown() { session.leave(); scope.cancel(); runCatching { server.shutdown() } }

    private fun enqueueCreate(code: String = "ABC234") = server.enqueue(MockResponse().setBody("""{"code":"$code"}"""))
    private fun <T> wait(block: suspend () -> T): T = runBlocking { withTimeout(10_000) { block() } }

    @Test fun createPostsThenJoinsAsHost() {
        val room = Room(); enqueueCreate(); server.enqueue(MockResponse().withWebSocketUpgrade(room))
        assertEquals("ABC234", wait { session.create() })
        val hello = room.received.poll(5, TimeUnit.SECONDS)!!
        assertEquals(listOf("hello", "d1", "Pino", "gold", true), listOf(hello.getString("t"), hello.getString("id"), hello.getString("name"), hello.getString("border"), hello.getBoolean("host")))
        wait { session.isHost.first { it } }
        assertEquals("ABC234", session.code.value)
        assertEquals(1, session.members.value.size)
        assertEquals("POST", server.takeRequest().method)
        assertEquals("/room/ABC234", server.takeRequest().path)
        assertTrue(session.serverNow() > 0)
    }

    @Test fun joinRejectsBadCodeAndNormalizesGoodOne() {
        assertFalse(wait { session.join("abc") })
        val room = Room(hostId = "d9"); server.enqueue(MockResponse().withWebSocketUpgrade(room))
        assertTrue(wait { session.join(" abc234 ") })
        assertFalse(room.received.poll(5, TimeUnit.SECONDS)!!.getBoolean("host"))
        wait { session.members.first { it.isNotEmpty() } }
        assertFalse(session.isHost.value) // welcome says host is d9
    }

    @Test fun createFailureReturnsNull() {
        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(wait { session.create() })
        assertNull(session.code.value)
    }

    @Test fun serverFramesUpdateFlowsAndChatKeepsLast50() {
        val room = Room(); server.enqueue(MockResponse().withWebSocketUpgrade(room))
        wait { session.join("ABC234") }
        wait { session.me.first { it != null } }
        room.socket!!.send("""{"t":"state","playing":true,"pos":42,"ep":"e1","anime":"a1","seq":1,"by":"d1","at":9}""")
        repeat(60) { room.socket!!.send("""{"t":"chat","from":"d1","name":"Pino","text":"m$it","at":$it}""") }
        room.socket!!.send("""{"t":"control","everyone":true}""")
        room.socket!!.send("garbage")
        wait { session.everyoneCanControl.first { it } }
        assertEquals(42L, session.remoteState.value!!.posMs)
        assertEquals(50, session.chat.value.size)
        assertEquals("m10", session.chat.value.first().text)
        assertEquals("m59", session.chat.value.last().text)
    }

    @Test fun sendsStateChatAndReactions() {
        val room = Room(); server.enqueue(MockResponse().withWebSocketUpgrade(room))
        wait { session.join("ABC234") }
        wait { session.connection.first { it == Connection.CONNECTED } }
        room.received.poll(5, TimeUnit.SECONDS) // hello
        session.sendState(true, 1000, "e1", "a1"); session.sendState(false, 2000, "e1", "a1")
        assertTrue(session.chat("  hi  ")); session.react(2); session.react(9)
        val frames = generateSequence { room.received.poll(2, TimeUnit.SECONDS) }.toList().filter { it.getString("t") != "ping" }
        assertEquals(listOf("state", "state", "chat", "react"), frames.map { it.getString("t") })
        assertEquals(listOf(1, 2), frames.take(2).map { it.getInt("seq") })
        assertEquals("hi", frames[2].getString("text"))
    }

    @Test fun reconnectsAndResendsHello() {
        val first = Room(); val second = Room()
        server.enqueue(MockResponse().withWebSocketUpgrade(first)); server.enqueue(MockResponse().withWebSocketUpgrade(second))
        wait { session.join("ABC234") }
        assertNotNull(first.received.poll(5, TimeUnit.SECONDS))
        first.socket!!.close(1011, "restart")
        assertEquals("hello", second.received.poll(8, TimeUnit.SECONDS)!!.getString("t"))
    }

    @Test fun leaveClearsRoom() {
        val room = Room(); server.enqueue(MockResponse().withWebSocketUpgrade(room))
        wait { session.join("ABC234") }
        wait { session.me.first { it != null } }
        session.leave()
        assertNull(session.code.value); assertTrue(session.members.value.isEmpty())
        assertEquals(Connection.IDLE, session.connection.value)
    }

    @Test fun chatLimiterAllowsFiveEveryTenSeconds() {
        val l = ChatLimiter()
        repeat(5) { assertTrue(l.tryAcquire(1_000L + it)) }
        assertFalse(l.tryAcquire(5_000))
        assertTrue(l.tryAcquire(11_000))
    }

    @Test fun chatRejectsTooLongBlankAndBurst() {
        assertFalse(session.chat("x".repeat(151)))
        assertFalse(session.chat("   "))
    }

    @Test fun createPublicSendsPublicHelloAndHostCanToggle() {
        val room = Room(); enqueueCreate(); server.enqueue(MockResponse().withWebSocketUpgrade(room))
        assertEquals("ABC234", wait { session.create(public = true) })
        val hello = room.received.poll(5, TimeUnit.SECONDS)!!
        assertEquals(true, hello.getBoolean("host")); assertEquals(true, hello.getBoolean("public"))
        wait { session.isHost.first { it } }
        session.setPublic(false)
        val frame = generateSequence { room.received.poll(2, TimeUnit.SECONDS) }.first { it.getString("t") == "public" }
        assertEquals(false, frame.getBoolean("on"))
    }

    @Test fun privateCreateOmitsPublicAndGuestCannotToggle() {
        val room = Room(hostId = "d9"); server.enqueue(MockResponse().withWebSocketUpgrade(room))
        wait { session.join("ABC234") }
        wait { session.me.first { it != null } }
        assertEquals(false, room.received.poll(5, TimeUnit.SECONDS)!!.has("public"))
        assertFalse(session.isHost.value)
        session.setPublic(true) // ignored: not the host
        room.socket!!.send("""{"t":"public","on":true}""")
        wait { session.isPublic.first { it } }
        val frames = generateSequence { room.received.poll(500, TimeUnit.MILLISECONDS) }.toList().filter { it.getString("t") != "ping" }
        assertTrue(frames.none { it.getString("t") == "public" })
    }

    @Test fun publicRoomsParsesListAndToleratesFailure() {
        server.enqueue(MockResponse().setBody("""{"rooms":[{"code":"ABC234","host":"Andra","members":2,"anime":"a1","episode":"e1","title":"One Piece","at":99}]}"""))
        val rooms = wait { session.publicRooms() }
        assertEquals(listOf(PublicRoom("ABC234", "Andra", 2, "a1", "e1", "One Piece", 99)), rooms)
        assertEquals("/rooms", server.takeRequest().path)
        server.enqueue(MockResponse().setResponseCode(500))
        assertEquals(emptyList<PublicRoom>(), wait { session.publicRooms() })
    }
}
