package com.fuwanime

import android.app.Application
import com.fuwanime.data.nobar.ChatLine
import com.fuwanime.data.nobar.ClientMsg
import com.fuwanime.data.nobar.NobarProtocol
import com.fuwanime.data.nobar.RoomMember
import com.fuwanime.data.nobar.RoomState
import com.fuwanime.data.nobar.ServerMsg
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class NobarProtocolTest {
    private fun enc(m: ClientMsg) = JSONObject(NobarProtocol.encode(m))

    @Test fun encodesEveryClientMessage() {
        val hello = enc(ClientMsg.Hello("d1", "Pino", "gold", host = true))
        assertEquals("hello", hello.getString("t")); assertEquals("d1", hello.getString("id")); assertEquals(true, hello.getBoolean("host"))
        assertEquals("gold", hello.getString("border"))
        assertEquals(false, enc(ClientMsg.Hello("d1", "Pino", null, host = false)).has("border"))
        val st = enc(ClientMsg.State(true, 1234, "e1", "a1", 7))
        assertEquals(listOf("state", true, 1234L, "e1", "a1", 7L), listOf(st.getString("t"), st.getBoolean("playing"), st.getLong("pos"), st.getString("ep"), st.getString("anime"), st.getLong("seq")))
        assertEquals("hi", enc(ClientMsg.Chat("hi")).getString("text"))
        assertEquals(3, enc(ClientMsg.React(3)).getInt("e"))
        assertEquals(99L, enc(ClientMsg.Ping(99)).getLong("c"))
        assertEquals(true, enc(ClientMsg.Control(true)).getBoolean("everyone"))
    }

    @Test fun decodesWelcome() {
        val m = NobarProtocol.decode(
            """{"t":"welcome","you":"d1","host":"d2","everyone":false,"now":5000,
            "members":[{"id":"d1","name":"A","border":"gold","host":false},{"id":"d2","name":"B","host":true}],
            "chat":[{"from":"d2","name":"B","text":"yo","at":4000}],
            "state":{"playing":true,"pos":10,"ep":"e1","anime":"a1","seq":2,"by":"d2","at":4900}}""",
        ) as ServerMsg.Welcome
        assertEquals("d1", m.you); assertEquals("d2", m.host); assertEquals(5000L, m.now)
        assertEquals(listOf(RoomMember("d1", "A", "gold", false), RoomMember("d2", "B", null, true)), m.members)
        assertEquals(listOf(ChatLine("d2", "B", "yo", 4000)), m.chat)
        assertEquals(RoomState(true, 10, "e1", "a1", 2, "d2", 4900), m.state)
        assertNull((NobarProtocol.decode("""{"t":"welcome","you":"d1","host":"d1","everyone":true,"members":[],"chat":[],"state":null,"now":1}""") as ServerMsg.Welcome).state)
    }

    @Test fun decodesTheRest() {
        assertEquals(ServerMsg.State(RoomState(false, 5, "e", "a", 1, "d2", 9)), NobarProtocol.decode("""{"t":"state","playing":false,"pos":5,"ep":"e","anime":"a","seq":1,"by":"d2","at":9}"""))
        assertEquals(ServerMsg.Chat(ChatLine("d", "N", "t", 3)), NobarProtocol.decode("""{"t":"chat","from":"d","name":"N","text":"t","at":3}"""))
        assertEquals(ServerMsg.React("d", 2), NobarProtocol.decode("""{"t":"react","from":"d","e":2}"""))
        assertEquals(ServerMsg.Members(listOf(RoomMember("d", "N", null, true))), NobarProtocol.decode("""{"t":"members","members":[{"id":"d","name":"N","host":true}]}"""))
        assertEquals(ServerMsg.Pong(1, 2), NobarProtocol.decode("""{"t":"pong","c":1,"s":2}"""))
        assertEquals(ServerMsg.Error("full"), NobarProtocol.decode("""{"t":"error","code":"full"}"""))
        assertEquals(ServerMsg.Control(true), NobarProtocol.decode("""{"t":"control","everyone":true}"""))
    }

    @Test fun rejectsMalformedInput() {
        for (bad in listOf(
            "", "not json", "[]", "{}", """{"t":"nope"}""", """{"t":5}""",
            """{"t":"pong","c":"x","s":2}""", """{"t":"pong","c":1}""",
            """{"t":"chat","from":"d","name":"N","at":3}""",
            """{"t":"state","playing":"yes","pos":5,"ep":"e","anime":"a","seq":1}""",
            """{"t":"error","code":"weird"}""",
            """{"t":"members","members":[{"name":"x"}]}""",
        )) assertNull(bad, NobarProtocol.decode(bad))
        assertNull(NobarProtocol.decode("x".repeat(100_000)))
    }
}
